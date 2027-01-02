package com.balgram.pure.data.ayu

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.balgram.pure.config.BalgramConfig
import com.balgram.pure.security.BalgramRedactor
import org.telegram.messenger.FileLog
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Isolated SQLite database for AyuGram features (balgram_ayu.db).
 * Never alters stock Telegram SQLite databases.
 *
 * Security (Stage 2):
 * - Enables `PRAGMA secure_delete = ON` alongside WAL so purged/expired rows are wiped.
 * - Supports optional AndroidKeyStore AES-256-GCM payload encryption for `text`, `caption`,
 *   `revision_text`, and `raw_tl` when `BalgramConfig.isAyuDbEncryptionEnabled()` is true,
 *   plus pluggable [PayloadCipher] hook for future full-DB SQLCipher integration.
 * - Uses explicit versioned migration scaffolding instead of blind `onUpgrade -> onCreate`.
 *
 * TODO(13.5.0, needs-device-verify): Confirm DB schema version and `raw_tl` BLOB compatibility
 * after merging upstream 13.5.0; do not bump DB_VERSION speculatively.
 */
class AyuDatabaseHelper private constructor(context: Context) :
    SQLiteOpenHelper(context.applicationContext, DB_NAME, null, DB_VERSION) {

    /**
     * Extension hook for plugging in an alternative payload cipher (or full-DB SQLCipher wrapper)
     * without adding unbundled third-party native dependencies.
     */
    interface PayloadCipher {
        fun isAvailable(): Boolean
        fun encrypt(plaintext: ByteArray): ByteArray?
        fun decrypt(ciphertext: ByteArray): ByteArray?
    }

    data class PruneResult(
        val deletedRows: Int,
        val editedRows: Int,
        val activityRows: Int,
        val readDateRows: Int,
        val preservedDialogRows: Int,
        val removedMediaPaths: List<String>
    ) {
        val totalRows: Int
            get() = deletedRows + editedRows + activityRows + readDateRows + preservedDialogRows
    }

    data class DeletedMessageRecord(
        val id: Long,
        val account: Int,
        val dialogId: Long,
        val msgId: Int,
        val fromId: Long,
        val text: String,
        val caption: String,
        val mediaPath: String,
        val mediaMime: String,
        val mediaSize: Long,
        val originalDate: Int,
        val deletedAt: Long,
        val rawTl: ByteArray? = null
    )

    data class EditRevisionRecord(
        val id: Long,
        val account: Int,
        val dialogId: Long,
        val msgId: Int,
        val fromId: Long,
        val text: String,
        val revisionDate: Int,
        val savedAt: Long
    )

    data class PreservedDialogRecord(
        val account: Int,
        val dialogId: Long,
        val peerName: String,
        val peerUsername: String,
        val lastMessageId: Int,
        val lastMessageDate: Int,
        val deletedAt: Long,
        val isDeletedByPeer: Boolean
    )

    data class DbStats(
        val deletedCount: Long,
        val editedCount: Long,
        val activityCount: Long,
        val readDatesCount: Long
    )

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TABLE_DELETED (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                account INTEGER NOT NULL,
                dialog_id INTEGER NOT NULL,
                msg_id INTEGER NOT NULL,
                from_id INTEGER NOT NULL DEFAULT 0,
                text TEXT NOT NULL DEFAULT '',
                caption TEXT NOT NULL DEFAULT '',
                media_path TEXT NOT NULL DEFAULT '',
                media_mime TEXT NOT NULL DEFAULT '',
                media_size INTEGER NOT NULL DEFAULT 0,
                original_date INTEGER NOT NULL DEFAULT 0,
                deleted_at INTEGER NOT NULL,
                raw_tl BLOB,
                UNIQUE(account, dialog_id, msg_id) ON CONFLICT REPLACE
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_deleted_lookup ON $TABLE_DELETED(account, dialog_id, msg_id)")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_deleted_at ON $TABLE_DELETED(deleted_at)")

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TABLE_EDITED (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                account INTEGER NOT NULL,
                dialog_id INTEGER NOT NULL,
                msg_id INTEGER NOT NULL,
                from_id INTEGER NOT NULL DEFAULT 0,
                revision_text TEXT NOT NULL DEFAULT '',
                revision_date INTEGER NOT NULL DEFAULT 0,
                saved_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_edited_lookup ON $TABLE_EDITED(account, dialog_id, msg_id)")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_edited_saved_at ON $TABLE_EDITED(saved_at)")

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TABLE_ACTIVITY (
                account INTEGER NOT NULL,
                user_id INTEGER NOT NULL,
                last_seen INTEGER NOT NULL,
                updated_at INTEGER NOT NULL,
                PRIMARY KEY(account, user_id)
            )
            """.trimIndent()
        )

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TABLE_READ_DATES (
                account INTEGER NOT NULL,
                dialog_id INTEGER NOT NULL,
                msg_id INTEGER NOT NULL,
                read_date INTEGER NOT NULL,
                PRIMARY KEY(account, dialog_id, msg_id)
            )
            """.trimIndent()
        )

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TABLE_PRESERVED_DIALOGS (
                account INTEGER NOT NULL,
                dialog_id INTEGER NOT NULL,
                peer_name TEXT NOT NULL DEFAULT '',
                peer_username TEXT NOT NULL DEFAULT '',
                last_message_id INTEGER NOT NULL DEFAULT 0,
                last_message_date INTEGER NOT NULL DEFAULT 0,
                deleted_at INTEGER NOT NULL,
                is_deleted_by_peer INTEGER NOT NULL DEFAULT 1,
                PRIMARY KEY(account, dialog_id)
            )
            """.trimIndent()
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion >= newVersion) return
        db.beginTransaction()
        try {
            var version = oldVersion
            while (version < newVersion) {
                when (version) {
                    1 -> migrateV1ToV2(db)
                    // Add explicit step-by-step ALTER TABLE migrations for future DB versions:
                    // 2 -> migrateV2ToV3(db)
                    else -> throw IllegalStateException(
                        "Missing AyuDB migration step v$version -> v${version + 1} (needs-device-verify)"
                    )
                }
                version++
            }
            db.setTransactionSuccessful()
        } catch (t: Throwable) {
            logError("AyuDB onUpgrade failed ($oldVersion->$newVersion)", t)
            throw t
        } finally {
            db.endTransaction()
        }
    }

    private fun migrateV1ToV2(db: SQLiteDatabase) {
        if (!hasColumn(db, TABLE_DELETED, "raw_tl")) {
            db.execSQL("ALTER TABLE $TABLE_DELETED ADD COLUMN raw_tl BLOB")
        }
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TABLE_PRESERVED_DIALOGS (
                account INTEGER NOT NULL,
                dialog_id INTEGER NOT NULL,
                peer_name TEXT NOT NULL DEFAULT '',
                peer_username TEXT NOT NULL DEFAULT '',
                last_message_id INTEGER NOT NULL DEFAULT 0,
                last_message_date INTEGER NOT NULL DEFAULT 0,
                deleted_at INTEGER NOT NULL,
                is_deleted_by_peer INTEGER NOT NULL DEFAULT 1,
                PRIMARY KEY(account, dialog_id)
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_deleted_lookup ON $TABLE_DELETED(account, dialog_id, msg_id)")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_deleted_at ON $TABLE_DELETED(deleted_at)")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_edited_lookup ON $TABLE_EDITED(account, dialog_id, msg_id)")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_edited_saved_at ON $TABLE_EDITED(saved_at)")
    }

    private fun hasColumn(db: SQLiteDatabase, table: String, column: String): Boolean {
        var cursor: Cursor? = null
        return try {
            cursor = db.rawQuery("PRAGMA table_info($table)", null)
            val nameIdx = cursor.getColumnIndex("name")
            while (cursor.moveToNext()) {
                if (nameIdx >= 0 && column.equals(cursor.getString(nameIdx), ignoreCase = true)) {
                    return true
                }
            }
            false
        } catch (_: Throwable) {
            false
        } finally {
            cursor?.close()
        }
    }

    override fun onConfigure(db: SQLiteDatabase) {
        super.onConfigure(db)
        try {
            db.enableWriteAheadLogging()
        } catch (t: Throwable) {
            logError("AyuDB enableWAL failed", t)
        }
        try {
            db.rawQuery("PRAGMA secure_delete = ON", null).use { it.moveToFirst() }
        } catch (t: Throwable) {
            logError("AyuDB secure_delete failed", t)
        }
    }

    // --- Deleted messages ---

    fun saveDeletedMessage(
        account: Int,
        dialogId: Long,
        msgId: Int,
        fromId: Long,
        text: String,
        caption: String,
        mediaPath: String,
        mediaMime: String,
        mediaSize: Long,
        originalDate: Int,
        deletedAt: Long = System.currentTimeMillis() / 1000L,
        rawTl: ByteArray? = null
    ) {
        try {
            val cv = ContentValues().apply {
                put("account", account)
                put("dialog_id", dialogId)
                put("msg_id", msgId)
                put("from_id", fromId)
                put("text", encryptTextIfEnabled(text))
                put("caption", encryptTextIfEnabled(caption))
                put("media_path", mediaPath)
                put("media_mime", mediaMime)
                put("media_size", mediaSize)
                put("original_date", originalDate)
                put("deleted_at", deletedAt)
                if (rawTl != null) put("raw_tl", encryptBlobIfEnabled(rawTl))
            }
            writableDatabase.insertWithOnConflict(TABLE_DELETED, null, cv, SQLiteDatabase.CONFLICT_REPLACE)
        } catch (t: Throwable) {
            logError("AyuDB saveDeletedMessage error", t)
        }
    }

    fun getDeletedMessage(account: Int, dialogId: Long, msgId: Int): DeletedMessageRecord? {
        var cursor: Cursor? = null
        return try {
            cursor = readableDatabase.rawQuery(
                "SELECT id, account, dialog_id, msg_id, from_id, text, caption, media_path, media_mime, media_size, original_date, deleted_at FROM $TABLE_DELETED WHERE account=? AND dialog_id=? AND msg_id=? LIMIT 1",
                arrayOf(account.toString(), dialogId.toString(), msgId.toString())
            )
            if (cursor.moveToFirst()) readDeletedRecord(cursor) else null
        } catch (t: Throwable) {
            logError("AyuDB getDeletedMessage error", t)
            null
        } finally {
            cursor?.close()
        }
    }

    fun getDeletedMessageIdsForDialog(account: Int, dialogId: Long): Set<Int> {
        val result = HashSet<Int>()
        var cursor: Cursor? = null
        try {
            cursor = readableDatabase.rawQuery(
                "SELECT msg_id FROM $TABLE_DELETED WHERE account=? AND dialog_id=?",
                arrayOf(account.toString(), dialogId.toString())
            )
            while (cursor.moveToNext()) {
                result.add(cursor.getInt(0))
            }
        } catch (t: Throwable) {
            logError("AyuDB getDeletedMessageIdsForDialog error", t)
        } finally {
            cursor?.close()
        }
        return result
    }

    fun getDeletedMessageRawTl(account: Int, dialogId: Long, msgId: Int): ByteArray? {
        var cursor: Cursor? = null
        return try {
            cursor = readableDatabase.rawQuery(
                "SELECT raw_tl FROM $TABLE_DELETED WHERE account=? AND dialog_id=? AND msg_id=? LIMIT 1",
                arrayOf(account.toString(), dialogId.toString(), msgId.toString())
            )
            if (cursor.moveToFirst() && !cursor.isNull(0)) decryptBlobIfNeeded(cursor.getBlob(0)) else null
        } catch (t: Throwable) {
            logError("AyuDB getDeletedMessageRawTl error", t)
            null
        } finally {
            cursor?.close()
        }
    }

    fun getDeletedMessagesForDialog(account: Int, dialogId: Long): List<DeletedMessageRecord> {
        val result = ArrayList<DeletedMessageRecord>()
        var cursor: Cursor? = null
        try {
            cursor = readableDatabase.rawQuery(
                "SELECT id, account, dialog_id, msg_id, from_id, text, caption, media_path, media_mime, media_size, original_date, deleted_at, raw_tl FROM $TABLE_DELETED WHERE account=? AND dialog_id=? ORDER BY msg_id DESC",
                arrayOf(account.toString(), dialogId.toString())
            )
            while (cursor.moveToNext()) {
                result.add(readDeletedRecord(cursor, includeRawTl = true))
            }
        } catch (t: Throwable) {
            logError("AyuDB getDeletedMessagesForDialog error", t)
        } finally {
            cursor?.close()
        }
        return result
    }

    private fun readDeletedRecord(c: Cursor, includeRawTl: Boolean = false): DeletedMessageRecord {
        val rawTl = if (includeRawTl && c.columnCount > 12 && !c.isNull(12)) {
            try {
                decryptBlobIfNeeded(c.getBlob(12))
            } catch (_: Throwable) {
                null
            }
        } else {
            null
        }
        return DeletedMessageRecord(
            id = c.getLong(0),
            account = c.getInt(1),
            dialogId = c.getLong(2),
            msgId = c.getInt(3),
            fromId = c.getLong(4),
            text = decryptTextIfNeeded(c.getString(5) ?: ""),
            caption = decryptTextIfNeeded(c.getString(6) ?: ""),
            mediaPath = c.getString(7) ?: "",
            mediaMime = c.getString(8) ?: "",
            mediaSize = c.getLong(9),
            originalDate = c.getInt(10),
            deletedAt = c.getLong(11),
            rawTl = rawTl
        )
    }

    // --- Edited messages ---

    fun getLatestEditText(account: Int, dialogId: Long, msgId: Int): String? {
        var cursor: Cursor? = null
        return try {
            cursor = readableDatabase.rawQuery(
                "SELECT revision_text FROM $TABLE_EDITED WHERE account=? AND dialog_id=? AND msg_id=? ORDER BY id DESC LIMIT 1",
                arrayOf(account.toString(), dialogId.toString(), msgId.toString())
            )
            if (cursor.moveToFirst()) decryptTextIfNeeded(cursor.getString(0) ?: "") else null
        } catch (t: Throwable) {
            logError("AyuDB getLatestEditText error", t)
            null
        } finally {
            cursor?.close()
        }
    }

    fun getEditHistoryCount(account: Int, dialogId: Long, msgId: Int): Int {
        var cursor: Cursor? = null
        return try {
            cursor = readableDatabase.rawQuery(
                "SELECT COUNT(*) FROM $TABLE_EDITED WHERE account=? AND dialog_id=? AND msg_id=?",
                arrayOf(account.toString(), dialogId.toString(), msgId.toString())
            )
            if (cursor.moveToFirst()) cursor.getInt(0) else 0
        } catch (t: Throwable) {
            0
        } finally {
            cursor?.close()
        }
    }

    fun saveEditRevision(
        account: Int,
        dialogId: Long,
        msgId: Int,
        fromId: Long,
        revisionText: String,
        revisionDate: Int,
        savedAt: Long = System.currentTimeMillis() / 1000L
    ) {
        try {
            val latest = getLatestEditText(account, dialogId, msgId)
            if (latest != null && latest == revisionText) {
                return
            }
            val cv = ContentValues().apply {
                put("account", account)
                put("dialog_id", dialogId)
                put("msg_id", msgId)
                put("from_id", fromId)
                put("revision_text", encryptTextIfEnabled(revisionText))
                put("revision_date", revisionDate)
                put("saved_at", savedAt)
            }
            writableDatabase.insert(TABLE_EDITED, null, cv)
        } catch (t: Throwable) {
            logError("AyuDB saveEditRevision error", t)
        }
    }

    fun getEditHistory(account: Int, dialogId: Long, msgId: Int): List<EditRevisionRecord> {
        val list = ArrayList<EditRevisionRecord>()
        var cursor: Cursor? = null
        try {
            cursor = readableDatabase.rawQuery(
                "SELECT id, account, dialog_id, msg_id, from_id, revision_text, revision_date, saved_at FROM $TABLE_EDITED WHERE account=? AND dialog_id=? AND msg_id=? ORDER BY id ASC",
                arrayOf(account.toString(), dialogId.toString(), msgId.toString())
            )
            while (cursor.moveToNext()) {
                list.add(
                    EditRevisionRecord(
                        id = cursor.getLong(0),
                        account = cursor.getInt(1),
                        dialogId = cursor.getLong(2),
                        msgId = cursor.getInt(3),
                        fromId = cursor.getLong(4),
                        text = decryptTextIfNeeded(cursor.getString(5) ?: ""),
                        revisionDate = cursor.getInt(6),
                        savedAt = cursor.getLong(7)
                    )
                )
            }
        } catch (t: Throwable) {
            logError("AyuDB getEditHistory error", t)
        } finally {
            cursor?.close()
        }
        return list
    }

    // --- User activity (last seen) ---

    fun saveLastSeen(account: Int, userId: Long, lastSeen: Int) {
        if (userId <= 0 || lastSeen <= 0) return
        try {
            val cv = ContentValues().apply {
                put("account", account)
                put("user_id", userId)
                put("last_seen", lastSeen)
                put("updated_at", System.currentTimeMillis() / 1000L)
            }
            writableDatabase.insertWithOnConflict(TABLE_ACTIVITY, null, cv, SQLiteDatabase.CONFLICT_REPLACE)
        } catch (t: Throwable) {
            logError("AyuDB saveLastSeen error", t)
        }
    }

    fun getLastSeen(account: Int, userId: Long): Int {
        var cursor: Cursor? = null
        return try {
            cursor = readableDatabase.rawQuery(
                "SELECT last_seen FROM $TABLE_ACTIVITY WHERE account=? AND user_id=? LIMIT 1",
                arrayOf(account.toString(), userId.toString())
            )
            if (cursor.moveToFirst()) cursor.getInt(0) else 0
        } catch (t: Throwable) {
            0
        } finally {
            cursor?.close()
        }
    }

    // --- Read dates ---

    fun saveReadDate(account: Int, dialogId: Long, msgId: Int, readDate: Int) {
        if (msgId <= 0 || readDate <= 0) return
        try {
            val cv = ContentValues().apply {
                put("account", account)
                put("dialog_id", dialogId)
                put("msg_id", msgId)
                put("read_date", readDate)
            }
            writableDatabase.insertWithOnConflict(TABLE_READ_DATES, null, cv, SQLiteDatabase.CONFLICT_IGNORE)
        } catch (t: Throwable) {
            logError("AyuDB saveReadDate error", t)
        }
    }

    fun getReadDate(account: Int, dialogId: Long, msgId: Int): Int {
        var cursor: Cursor? = null
        return try {
            cursor = readableDatabase.rawQuery(
                "SELECT read_date FROM $TABLE_READ_DATES WHERE account=? AND dialog_id=? AND msg_id=? LIMIT 1",
                arrayOf(account.toString(), dialogId.toString(), msgId.toString())
            )
            if (cursor.moveToFirst()) cursor.getInt(0) else 0
        } catch (t: Throwable) {
            0
        } finally {
            cursor?.close()
        }
    }

    // --- Stats & maintenance ---

    fun getStats(): DbStats {
        return DbStats(
            deletedCount = countTable(TABLE_DELETED),
            editedCount = countTable(TABLE_EDITED),
            activityCount = countTable(TABLE_ACTIVITY),
            readDatesCount = countTable(TABLE_READ_DATES)
        )
    }

    private fun countTable(table: String): Long {
        var cursor: Cursor? = null
        return try {
            cursor = readableDatabase.rawQuery("SELECT COUNT(*) FROM $table", null)
            if (cursor.moveToFirst()) cursor.getLong(0) else 0L
        } catch (t: Throwable) {
            0L
        } finally {
            cursor?.close()
        }
    }

    fun upsertPreservedDialog(
        account: Int,
        dialogId: Long,
        peerName: String,
        peerUsername: String,
        lastMessageId: Int,
        lastMessageDate: Int,
        deletedAt: Long = System.currentTimeMillis() / 1000L,
        isDeletedByPeer: Boolean = true
    ) {
        if (dialogId <= 0L) return
        try {
            val cv = ContentValues().apply {
                put("account", account)
                put("dialog_id", dialogId)
                put("peer_name", peerName)
                put("peer_username", peerUsername)
                put("last_message_id", lastMessageId)
                put("last_message_date", lastMessageDate)
                put("deleted_at", deletedAt)
                put("is_deleted_by_peer", if (isDeletedByPeer) 1 else 0)
            }
            writableDatabase.insertWithOnConflict(
                TABLE_PRESERVED_DIALOGS,
                null,
                cv,
                SQLiteDatabase.CONFLICT_REPLACE
            )
        } catch (t: Throwable) {
            logError("AyuDB upsertPreservedDialog error", t)
        }
    }

    fun removePreservedDialog(account: Int, dialogId: Long) {
        try {
            writableDatabase.delete(
                TABLE_PRESERVED_DIALOGS,
                "account=? AND dialog_id=?",
                arrayOf(account.toString(), dialogId.toString())
            )
        } catch (t: Throwable) {
            logError("AyuDB removePreservedDialog error", t)
        }
    }

    fun getPreservedDialog(account: Int, dialogId: Long): PreservedDialogRecord? {
        var cursor: Cursor? = null
        return try {
            cursor = readableDatabase.rawQuery(
                "SELECT account, dialog_id, peer_name, peer_username, last_message_id, last_message_date, deleted_at, is_deleted_by_peer FROM $TABLE_PRESERVED_DIALOGS WHERE account=? AND dialog_id=?",
                arrayOf(account.toString(), dialogId.toString())
            )
            if (cursor.moveToFirst()) readPreservedDialog(cursor) else null
        } catch (t: Throwable) {
            logError("AyuDB getPreservedDialog error", t)
            null
        } finally {
            cursor?.close()
        }
    }

    fun getPreservedDialogsForAccount(account: Int): List<PreservedDialogRecord> {
        val result = ArrayList<PreservedDialogRecord>()
        var cursor: Cursor? = null
        try {
            cursor = readableDatabase.rawQuery(
                "SELECT account, dialog_id, peer_name, peer_username, last_message_id, last_message_date, deleted_at, is_deleted_by_peer FROM $TABLE_PRESERVED_DIALOGS WHERE account=? AND is_deleted_by_peer=1 ORDER BY last_message_date DESC",
                arrayOf(account.toString())
            )
            while (cursor.moveToNext()) {
                result.add(readPreservedDialog(cursor))
            }
        } catch (t: Throwable) {
            logError("AyuDB getPreservedDialogsForAccount error", t)
        } finally {
            cursor?.close()
        }
        return result
    }

    fun getLatestDeletedMessageForDialog(account: Int, dialogId: Long): DeletedMessageRecord? {
        var cursor: Cursor? = null
        return try {
            cursor = readableDatabase.rawQuery(
                "SELECT id, account, dialog_id, msg_id, from_id, text, caption, media_path, media_mime, media_size, original_date, deleted_at, raw_tl FROM $TABLE_DELETED WHERE account=? AND dialog_id=? ORDER BY original_date DESC, msg_id DESC LIMIT 1",
                arrayOf(account.toString(), dialogId.toString())
            )
            if (cursor.moveToFirst()) {
                DeletedMessageRecord(
                    id = cursor.getLong(0),
                    account = cursor.getInt(1),
                    dialogId = cursor.getLong(2),
                    msgId = cursor.getInt(3),
                    fromId = cursor.getLong(4),
                    text = decryptTextIfNeeded(cursor.getString(5) ?: ""),
                    caption = decryptTextIfNeeded(cursor.getString(6) ?: ""),
                    mediaPath = cursor.getString(7) ?: "",
                    mediaMime = cursor.getString(8) ?: "",
                    mediaSize = cursor.getLong(9),
                    originalDate = cursor.getInt(10),
                    deletedAt = cursor.getLong(11),
                    rawTl = if (cursor.isNull(12)) null else decryptBlobIfNeeded(cursor.getBlob(12))
                )
            } else {
                null
            }
        } catch (t: Throwable) {
            logError("AyuDB getLatestDeletedMessageForDialog error", t)
            null
        } finally {
            cursor?.close()
        }
    }

    fun getPrivateDialogIdsWithDeletedMessages(account: Int): List<Long> {
        val result = ArrayList<Long>()
        var cursor: Cursor? = null
        try {
            cursor = readableDatabase.rawQuery(
                "SELECT DISTINCT dialog_id FROM $TABLE_DELETED WHERE account=? AND dialog_id > 0",
                arrayOf(account.toString())
            )
            while (cursor.moveToNext()) {
                result.add(cursor.getLong(0))
            }
        } catch (t: Throwable) {
            logError("AyuDB getPrivateDialogIdsWithDeletedMessages error", t)
        } finally {
            cursor?.close()
        }
        return result
    }

    private fun readPreservedDialog(cursor: Cursor): PreservedDialogRecord =
        PreservedDialogRecord(
            account = cursor.getInt(0),
            dialogId = cursor.getLong(1),
            peerName = cursor.getString(2) ?: "",
            peerUsername = cursor.getString(3) ?: "",
            lastMessageId = cursor.getInt(4),
            lastMessageDate = cursor.getInt(5),
            deletedAt = cursor.getLong(6),
            isDeletedByPeer = cursor.getInt(7) != 0
        )

    /**
     * Deletes records older than [retentionDays] across all AyuDB tables and returns
     * counts plus cached media paths eligible for removal.
     */
    fun pruneOlderThan(
        retentionDays: Int,
        nowSec: Long = System.currentTimeMillis() / 1000L
    ): PruneResult {
        if (retentionDays <= 0) {
            return PruneResult(0, 0, 0, 0, 0, emptyList())
        }
        val cutoffSec = nowSec - retentionDays.toLong() * 86_400L
        val mediaPaths = ArrayList<String>()
        var deletedCount = 0
        var editedCount = 0
        var activityCount = 0
        var readDatesCount = 0
        var preservedCount = 0
        val cutoffArg = arrayOf(cutoffSec.toString())

        try {
            val db = writableDatabase
            var cursor: Cursor? = null
            try {
                cursor = db.rawQuery(
                    "SELECT media_path FROM $TABLE_DELETED WHERE deleted_at < ? AND media_path != ''",
                    cutoffArg
                )
                while (cursor.moveToNext()) {
                    val p = cursor.getString(0)
                    if (!p.isNullOrBlank()) mediaPaths.add(p)
                }
            } finally {
                cursor?.close()
            }
            db.beginTransaction()
            try {
                deletedCount = db.delete(TABLE_DELETED, "deleted_at < ?", cutoffArg)
                editedCount = db.delete(TABLE_EDITED, "saved_at < ?", cutoffArg)
                activityCount = db.delete(TABLE_ACTIVITY, "updated_at < ?", cutoffArg)
                readDatesCount = db.delete(TABLE_READ_DATES, "read_date < ?", cutoffArg)
                preservedCount = db.delete(TABLE_PRESERVED_DIALOGS, "deleted_at < ?", cutoffArg)
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
            if (deletedCount + editedCount + activityCount + readDatesCount + preservedCount > 0) {
                vacuum()
            }
        } catch (t: Throwable) {
            logError("AyuDB pruneOlderThan error", t)
        }
        return PruneResult(
            deletedRows = deletedCount,
            editedRows = editedCount,
            activityRows = activityCount,
            readDateRows = readDatesCount,
            preservedDialogRows = preservedCount,
            removedMediaPaths = mediaPaths
        )
    }

    fun vacuum() {
        try {
            val db = writableDatabase
            db.rawQuery("PRAGMA wal_checkpoint(TRUNCATE)", null).use { it.moveToFirst() }
            db.execSQL("VACUUM")
        } catch (t: Throwable) {
            logError("AyuDB vacuum error", t)
        }
    }

    fun clearAll() {
        try {
            val db = writableDatabase
            db.delete(TABLE_DELETED, null, null)
            db.delete(TABLE_EDITED, null, null)
            db.delete(TABLE_ACTIVITY, null, null)
            db.delete(TABLE_READ_DATES, null, null)
            db.delete(TABLE_PRESERVED_DIALOGS, null, null)
            vacuum()
        } catch (t: Throwable) {
            logError("AyuDB clearAll error", t)
        }
    }

    fun deleteDeletedMessages(account: Int, dialogId: Long, msgIds: Collection<Int>) {
        if (msgIds.isEmpty()) return
        try {
            val db = writableDatabase
            db.beginTransaction()
            try {
                for (mid in msgIds) {
                    if (mid <= 0) continue
                    if (dialogId != 0L) {
                        db.delete(
                            TABLE_DELETED,
                            "account=? AND dialog_id=? AND msg_id=?",
                            arrayOf(account.toString(), dialogId.toString(), mid.toString())
                        )
                    } else {
                        db.delete(
                            TABLE_DELETED,
                            "account=? AND msg_id=?",
                            arrayOf(account.toString(), mid.toString())
                        )
                    }
                }
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
        } catch (t: Throwable) {
            logError("AyuDB deleteDeletedMessages error", t)
        }
    }

    fun clearDeleted() {
        try {
            writableDatabase.delete(TABLE_DELETED, null, null)
        } catch (t: Throwable) {
            logError("AyuDB clearDeleted error", t)
        }
    }

    fun clearEdited() {
        try {
            writableDatabase.delete(TABLE_EDITED, null, null)
        } catch (t: Throwable) {
            logError("AyuDB clearEdited error", t)
        }
    }

    companion object {
        private val PATH_REGEX = Regex("""(?:/[^\s:;,)'"]+)+""")

        private fun logError(label: String, t: Throwable) {
            val safeMsg = BalgramRedactor.redactExceptionText(t.message).replace(PATH_REGEX, "[PATH]")
            FileLog.e("$label: ${t.javaClass.simpleName}: $safeMsg")
        }
        const val DB_NAME = "balgram_ayu.db"
        // Keep DB_VERSION at 2 until upstream 13.5.0 schema audit is completed on-device.
        private const val DB_VERSION = 2

        private const val TABLE_DELETED = "deleted_messages"
        private const val TABLE_EDITED = "edited_messages"
        private const val TABLE_ACTIVITY = "user_activity"
        private const val TABLE_READ_DATES = "read_dates"
        private const val TABLE_PRESERVED_DIALOGS = "preserved_deleted_dialogs"

        private const val KEY_ALIAS = "balgram_pure_ayu_db_v1"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val CIPHER_TRANSFORM = "AES/GCM/NoPadding"
        private const val GCM_TAG_BITS = 128
        private const val GCM_IV_BYTES = 12
        private const val ENC_TEXT_PREFIX = "enc:v1:"
        private val ENC_BLOB_MAGIC = byteArrayOf('B'.code.toByte(), 'G'.code.toByte(), 'A'.code.toByte(), '1'.code.toByte())

        /** Optional pluggable cipher (e.g. external SQLCipher/key-wrapper provider). */
        @JvmField
        @Volatile
        var encryptionProvider: PayloadCipher? = null

        @Volatile
        private var instance: AyuDatabaseHelper? = null

        @JvmStatic
        fun isEncryptionActive(): Boolean {
            if (!BalgramConfig.isInitialized() || !BalgramConfig.isAyuDbEncryptionEnabled()) {
                return false
            }
            val custom = encryptionProvider
            if (custom != null) return custom.isAvailable()
            return Build.VERSION.SDK_INT >= Build.VERSION_CODES.M
        }

        private fun getOrCreateEncryptionKey(): SecretKey? {
            return try {
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return null
                val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
                val existing = ks.getKey(KEY_ALIAS, null)
                if (existing is SecretKey) return existing
                val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
                val spec = KeyGenParameterSpec.Builder(
                    KEY_ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
                )
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build()
                generator.init(spec)
                generator.generateKey()
            } catch (_: Throwable) {
                null
            }
        }

        private fun encryptBytesRaw(plain: ByteArray): ByteArray? {
            val custom = encryptionProvider
            if (custom != null && custom.isAvailable()) {
                return custom.encrypt(plain)
            }
            val key = getOrCreateEncryptionKey() ?: return null
            return try {
                val cipher = Cipher.getInstance(CIPHER_TRANSFORM)
                cipher.init(Cipher.ENCRYPT_MODE, key)
                val iv = cipher.iv
                val ct = cipher.doFinal(plain)
                if (iv.size != GCM_IV_BYTES) return null
                val out = ByteArray(ENC_BLOB_MAGIC.size + iv.size + ct.size)
                System.arraycopy(ENC_BLOB_MAGIC, 0, out, 0, ENC_BLOB_MAGIC.size)
                System.arraycopy(iv, 0, out, ENC_BLOB_MAGIC.size, iv.size)
                System.arraycopy(ct, 0, out, ENC_BLOB_MAGIC.size + iv.size, ct.size)
                out
            } catch (_: Throwable) {
                null
            }
        }

        private fun decryptBytesRaw(blob: ByteArray): ByteArray? {
            if (blob.size <= ENC_BLOB_MAGIC.size + GCM_IV_BYTES) return null
            val hasMagic = blob[0] == ENC_BLOB_MAGIC[0] &&
                blob[1] == ENC_BLOB_MAGIC[1] &&
                blob[2] == ENC_BLOB_MAGIC[2] &&
                blob[3] == ENC_BLOB_MAGIC[3]
            if (!hasMagic) {
                val custom = encryptionProvider
                return if (custom != null && custom.isAvailable()) custom.decrypt(blob) else null
            }
            val key = getOrCreateEncryptionKey() ?: return null
            return try {
                val cipher = Cipher.getInstance(CIPHER_TRANSFORM)
                val iv = blob.copyOfRange(ENC_BLOB_MAGIC.size, ENC_BLOB_MAGIC.size + GCM_IV_BYTES)
                val ct = blob.copyOfRange(ENC_BLOB_MAGIC.size + GCM_IV_BYTES, blob.size)
                cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
                cipher.doFinal(ct)
            } catch (_: Throwable) {
                null
            }
        }

        private fun encryptTextIfEnabled(plain: String): String {
            if (plain.isEmpty() || !isEncryptionActive()) return plain
            val custom = encryptionProvider
            if (custom != null && custom.isAvailable()) {
                val enc = custom.encrypt(plain.toByteArray(Charsets.UTF_8)) ?: return plain
                return ENC_TEXT_PREFIX + Base64.encodeToString(enc, Base64.NO_WRAP)
            }
            val key = getOrCreateEncryptionKey() ?: return plain
            return try {
                val cipher = Cipher.getInstance(CIPHER_TRANSFORM)
                cipher.init(Cipher.ENCRYPT_MODE, key)
                val ivB64 = Base64.encodeToString(cipher.iv, Base64.NO_WRAP)
                val ctB64 = Base64.encodeToString(cipher.doFinal(plain.toByteArray(Charsets.UTF_8)), Base64.NO_WRAP)
                "$ENC_TEXT_PREFIX$ivB64:$ctB64"
            } catch (_: Throwable) {
                plain
            }
        }

        private fun decryptTextIfNeeded(stored: String): String {
            if (!stored.startsWith(ENC_TEXT_PREFIX)) return stored
            val body = stored.removePrefix(ENC_TEXT_PREFIX)
            return try {
                if (body.contains(':')) {
                    val parts = body.split(':', limit = 2)
                    val iv = Base64.decode(parts[0], Base64.NO_WRAP)
                    val ct = Base64.decode(parts[1], Base64.NO_WRAP)
                    val key = getOrCreateEncryptionKey() ?: return ""
                    val cipher = Cipher.getInstance(CIPHER_TRANSFORM)
                    cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
                    String(cipher.doFinal(ct), Charsets.UTF_8)
                } else {
                    val custom = encryptionProvider ?: return ""
                    if (!custom.isAvailable()) return ""
                    val pt = custom.decrypt(Base64.decode(body, Base64.NO_WRAP)) ?: return ""
                    String(pt, Charsets.UTF_8)
                }
            } catch (_: Throwable) {
                ""
            }
        }

        private fun encryptBlobIfEnabled(plain: ByteArray): ByteArray {
            if (plain.isEmpty() || !isEncryptionActive()) return plain
            return encryptBytesRaw(plain) ?: plain
        }

        private fun decryptBlobIfNeeded(stored: ByteArray): ByteArray {
            if (stored.size > ENC_BLOB_MAGIC.size + GCM_IV_BYTES &&
                stored[0] == ENC_BLOB_MAGIC[0] &&
                stored[1] == ENC_BLOB_MAGIC[1] &&
                stored[2] == ENC_BLOB_MAGIC[2] &&
                stored[3] == ENC_BLOB_MAGIC[3]
            ) {
                return decryptBytesRaw(stored) ?: ByteArray(0)
            }
            return stored
        }

        @JvmStatic
        fun cryptoShredEncryptionKey() {
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
                    if (ks.containsAlias(KEY_ALIAS)) {
                        ks.deleteEntry(KEY_ALIAS)
                    }
                }
            } catch (_: Throwable) {
            }
        }

        @JvmStatic
        fun getInstance(context: Context): AyuDatabaseHelper {
            val current = instance
            if (current != null) return current
            return synchronized(this) {
                instance ?: AyuDatabaseHelper(context).also { instance = it }
            }
        }

        @JvmStatic
        fun deleteDatabaseFiles(context: Context) {
            synchronized(this) {
                try {
                    instance?.close()
                } catch (_: Throwable) {
                }
                instance = null
                cryptoShredEncryptionKey()
                try {
                    val appCtx = context.applicationContext
                    appCtx.deleteDatabase(DB_NAME)
                    val dbFile = appCtx.getDatabasePath(DB_NAME)
                    for (suffix in arrayOf("", "-wal", "-shm", "-journal")) {
                        val f = java.io.File(dbFile.absolutePath + suffix)
                        if (f.exists()) {
                            try {
                                f.delete()
                            } catch (_: Throwable) {
                            }
                        }
                    }
                } catch (t: Throwable) {
                    logError("AyuDB deleteDatabaseFiles error", t)
                }
            }
        }
    }
}
