package com.balgram.pure.data.ayu

import android.content.Context
import android.os.StatFs
import com.balgram.pure.security.BalgramRedactor
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.FileLoader
import org.telegram.messenger.FileLog
import org.telegram.messenger.MessageObject
import org.telegram.tgnet.TLRPC
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.concurrent.ConcurrentHashMap

/**
 * Safely copies and caches media files of intercepted/deleted messages into
 * context.filesDir/ayu_media/ with disk-space and size safeguards, and resolves
 * cached copies reliably for photos, voice notes, videos, and round video notes.
 */
object AyuMediaManager {
    private const val MEDIA_DIR_NAME = "ayu_media"
    private const val MIN_FREE_BYTES_MARGIN = 64L * 1024L * 1024L // 64 MB safety reserve
    private const val MAX_SINGLE_FILE_BYTES = 64L * 1024L * 1024L // 64 MB per cached file
    private val PATH_REGEX = Regex("""(?:/[^\s:;,)'"]+)+|a\d+_d-?\d+_m\d+(?:\.\w+)?""")

    private fun logError(label: String, t: Throwable) {
        val safeMsg = BalgramRedactor.redactExceptionText(t.message).replace(PATH_REGEX, "[PATH]")
        FileLog.e("$label: ${t.javaClass.simpleName}: $safeMsg")
    }

    @Volatile
    private var mediaDir: File? = null

    // Fast in-memory index: "account:dialogId:msgId" -> absolute path inside ayu_media/
    private val cachedPaths = ConcurrentHashMap<String, String>()
    private val missingKeys = ConcurrentHashMap<String, Long>()

    private fun key(account: Int, dialogId: Long, msgId: Int): String = "$account:$dialogId:$msgId"

    @JvmStatic
    fun init(context: Context) {
        if (mediaDir == null) {
            synchronized(this) {
                if (mediaDir == null) {
                    val dir = File(context.applicationContext.filesDir, MEDIA_DIR_NAME)
                    if (!dir.exists()) {
                        try {
                            dir.mkdirs()
                        } catch (t: Throwable) {
                            logError("AyuMedia mkdirs failed", t)
                        }
                    }
                    mediaDir = dir
                }
            }
        }
    }

    private fun ensureDir(): File? {
        val dir = mediaDir ?: return null
        if (!dir.exists()) {
            try {
                dir.mkdirs()
            } catch (_: Throwable) {
                return null
            }
        }
        return if (dir.exists() && dir.canWrite()) dir else null
    }

    private fun hasEnoughSpace(requiredBytes: Long, targetDir: File): Boolean {
        return try {
            val stat = StatFs(targetDir.absolutePath)
            val available = stat.availableBlocksLong * stat.blockSizeLong
            available > requiredBytes + MIN_FREE_BYTES_MARGIN
        } catch (_: Throwable) {
            try {
                targetDir.usableSpace > requiredBytes + MIN_FREE_BYTES_MARGIN
            } catch (_: Throwable) {
                false
            }
        }
    }

    data class CachedMediaResult(
        val path: String,
        val mime: String,
        val size: Long
    )

    @JvmStatic
    fun registerCachedPath(account: Int, dialogId: Long, msgId: Int, path: String) {
        if (msgId <= 0 || path.isBlank()) return
        val k = key(account, dialogId, msgId)
        cachedPaths[k] = path
        missingKeys.remove(k)
    }

    @JvmStatic
    fun isInsideAyuMediaDir(path: String?): Boolean {
        if (path.isNullOrBlank()) return false
        val dir = mediaDir ?: return path.contains("/$MEDIA_DIR_NAME/")
        return try {
            path.startsWith(dir.absolutePath)
        } catch (_: Throwable) {
            path.contains("/$MEDIA_DIR_NAME/")
        }
    }

    @JvmStatic
    fun findCachedMediaFile(account: Int, dialogId: Long, msgId: Int): File? {
        if (msgId <= 0) return null
        val k = key(account, dialogId, msgId)
        val memo = cachedPaths[k]
        if (!memo.isNullOrEmpty()) {
            val f = File(memo)
            if (f.exists() && f.isFile && f.length() > 0L) {
                return f
            }
            cachedPaths.remove(k)
        }
        val missingAt = missingKeys[k]
        if (missingAt != null && System.currentTimeMillis() - missingAt < 10_000L) {
            return null
        }
        val dir = mediaDir ?: return null
        if (!dir.exists()) return null
        val prefix = "a${account}_d${dialogId}_m${msgId}."
        val match = try {
            dir.listFiles()?.firstOrNull { f ->
                f.isFile && !f.name.endsWith(".tmp") && f.name.startsWith(prefix) && f.length() > 0L
            }
        } catch (_: Throwable) {
            null
        }
        if (match != null) {
            cachedPaths[k] = match.absolutePath
            missingKeys.remove(k)
            return match
        }
        missingKeys[k] = System.currentTimeMillis()
        return null
    }

    /**
     * Fast hook for FileLoader.getPathToMessage: returns our protected local copy for
     * deleted messages so photos, voice notes, videos, and round videos remain playable.
     */
    @JvmStatic
    fun resolveCachedMediaFile(account: Int, msg: TLRPC.Message?): File? {
        if (msg == null || msg.id <= 0) return null
        val attach = msg.attachPath
        if (isInsideAyuMediaDir(attach)) {
            val f = File(attach)
            if (f.exists() && f.isFile && f.length() > 0L) return f
        }
        val dialogId = try {
            if (msg.dialog_id != 0L) msg.dialog_id else MessageObject.getDialogId(msg)
        } catch (_: Throwable) {
            msg.dialog_id
        }
        if (dialogId == 0L) return null
        if (!AyuMessageManager.isMessageDeleted(account, dialogId, msg.id)) {
            return null
        }
        return findCachedMediaFile(account, dialogId, msg.id)
    }

    @JvmStatic
    fun applyCachedMediaPath(msg: TLRPC.Message?, path: String?) {
        if (msg == null || path.isNullOrBlank()) return
        msg.attachPath = path
        val media = msg.media
        if (media is TLRPC.TL_messageMediaDocument && media.document != null) {
            media.document.localPath = path
        } else if (media is TLRPC.TL_messageMediaWebPage && media.webpage?.document != null) {
            media.webpage.document.localPath = path
        }
    }

    @JvmStatic
    fun cacheMessageMedia(account: Int, dialogId: Long, msg: TLRPC.Message): CachedMediaResult? {
        val dir = ensureDir() ?: return null
        val k = key(account, dialogId, msg.id)
        val mime = resolveMimeType(msg)

        // Reuse existing valid copy if already saved in ayu_media/
        findCachedMediaFile(account, dialogId, msg.id)?.let { existing ->
            applyCachedMediaPath(msg, existing.absolutePath)
            return CachedMediaResult(existing.absolutePath, mime, existing.length())
        }

        val sourceFile = resolveLocalMediaFile(account, msg) ?: return null
        if (!sourceFile.exists() || !sourceFile.isFile) return null

        val size = try {
            sourceFile.length()
        } catch (_: Throwable) {
            0L
        }
        if (size <= 0L || size > MAX_SINGLE_FILE_BYTES) {
            return null
        }
        if (!hasEnoughSpace(size, dir)) {
            FileLog.e("AyuMedia skipped caching due to low disk space (need=$size)")
            return null
        }

        val ext = guessExtension(sourceFile.name, mime, msg)
        val targetName = "a${account}_d${dialogId}_m${msg.id}$ext"
        val targetFile = File(dir, targetName)
        if (targetFile.exists() && targetFile.length() == size) {
            cachedPaths[k] = targetFile.absolutePath
            missingKeys.remove(k)
            applyCachedMediaPath(msg, targetFile.absolutePath)
            return CachedMediaResult(targetFile.absolutePath, mime, size)
        }

        val tmpFile = File(dir, "$targetName.tmp")
        return try {
            FileInputStream(sourceFile).use { input ->
                FileOutputStream(tmpFile).use { output ->
                    val buffer = ByteArray(16 * 1024)
                    var read: Int
                    while (input.read(buffer).also { read = it } != -1) {
                        output.write(buffer, 0, read)
                    }
                    output.flush()
                }
            }
            if (targetFile.exists()) {
                targetFile.delete()
            }
            if (!tmpFile.renameTo(targetFile)) {
                tmpFile.copyTo(targetFile, overwrite = true)
                tmpFile.delete()
            }
            cachedPaths[k] = targetFile.absolutePath
            missingKeys.remove(k)
            applyCachedMediaPath(msg, targetFile.absolutePath)
            CachedMediaResult(targetFile.absolutePath, mime, targetFile.length())
        } catch (t: Throwable) {
            try {
                if (tmpFile.exists()) tmpFile.delete()
            } catch (_: Throwable) {
            }
            logError("AyuMedia copy failed", t)
            null
        }
    }

    @JvmStatic
    fun deleteCachedMediaForMessages(account: Int, dialogId: Long, msgIds: Collection<Int>) {
        if (msgIds.isEmpty()) return
        val dir = mediaDir
        for (mid in msgIds) {
            if (mid <= 0) continue
            val k = key(account, dialogId, mid)
            val memo = cachedPaths.remove(k)
            missingKeys.remove(k)
            if (!memo.isNullOrEmpty()) {
                try {
                    val f = File(memo)
                    if (f.exists() && f.isFile) f.delete()
                } catch (_: Throwable) {
                }
            }
            if (dir != null && dir.exists()) {
                val prefix = "a${account}_d${dialogId}_m${mid}."
                try {
                    dir.listFiles()?.forEach { f ->
                        if (f.isFile && f.name.startsWith(prefix)) {
                            f.delete()
                        }
                    }
                } catch (_: Throwable) {
                }
            }
        }
    }

    private fun checkValidFile(file: File?): File? =
        if (file != null && file.exists() && file.isFile && file.length() > 0L) file else null

    private fun resolveLocalMediaFile(account: Int, msg: TLRPC.Message): File? {
        try {
            if (!msg.attachPath.isNullOrEmpty()) {
                checkValidFile(File(msg.attachPath))?.let { return it }
            }
            val loader = FileLoader.getInstance(account)
            // 1. Primary lookup via FileLoader.getPathToMessage (checks filePathDatabase + proper MEDIA_DIR_*)
            checkValidFile(loader.getPathToMessage(msg, false, false))?.let { return it }
            checkValidFile(loader.getPathToMessage(msg, true, false))?.let { return it }

            val media = msg.media ?: return null
            when (media) {
                is TLRPC.TL_messageMediaDocument -> {
                    val doc = media.document ?: return null
                    if (!doc.localPath.isNullOrEmpty()) {
                        checkValidFile(File(doc.localPath))?.let { return it }
                    }
                    checkValidFile(loader.getPathToAttach(doc, false))?.let { return it }
                    checkValidFile(loader.getPathToAttach(doc, true))?.let { return it }
                    val fileName = FileLoader.getAttachFileName(doc)
                    if (!fileName.isNullOrEmpty()) {
                        val dirs = intArrayOf(
                            FileLoader.MEDIA_DIR_AUDIO,
                            FileLoader.MEDIA_DIR_VIDEO,
                            FileLoader.MEDIA_DIR_DOCUMENT,
                            FileLoader.MEDIA_DIR_CACHE
                        )
                        for (d in dirs) {
                            checkValidFile(File(FileLoader.getDirectory(d), fileName))?.let { return it }
                        }
                    }
                }
                is TLRPC.TL_messageMediaPhoto -> {
                    val sizes = media.photo?.sizes ?: return null
                    val best = FileLoader.getClosestPhotoSizeWithSize(sizes, AndroidUtilities.getPhotoSize(true), false, null, true)
                    if (best != null) {
                        checkValidFile(loader.getPathToAttach(best, false))?.let { return it }
                        checkValidFile(loader.getPathToAttach(best, true))?.let { return it }
                    }
                    val sorted = sizes
                        .filter { it.location != null && it !is TLRPC.TL_photoStrippedSize && it !is TLRPC.TL_photoPathSize }
                        .sortedByDescending { maxOf(it.w, it.h) }
                    for (ps in sorted) {
                        checkValidFile(loader.getPathToAttach(ps, false))?.let { return it }
                        checkValidFile(loader.getPathToAttach(ps, true))?.let { return it }
                    }
                }
                is TLRPC.TL_messageMediaWebPage -> {
                    val wp = media.webpage ?: return null
                    wp.document?.let { doc ->
                        checkValidFile(loader.getPathToAttach(doc, false))?.let { return it }
                        checkValidFile(loader.getPathToAttach(doc, true))?.let { return it }
                    }
                    wp.photo?.sizes?.let { sizes ->
                        val best = FileLoader.getClosestPhotoSizeWithSize(sizes, AndroidUtilities.getPhotoSize(true), false, null, true)
                        if (best != null) {
                            checkValidFile(loader.getPathToAttach(best, false))?.let { return it }
                            checkValidFile(loader.getPathToAttach(best, true))?.let { return it }
                        }
                    }
                }
                else -> {}
            }
        } catch (t: Throwable) {
            logError("AyuMedia resolveLocalMediaFile error", t)
        }
        return null
    }

    private fun resolveMimeType(msg: TLRPC.Message): String {
        val media = msg.media ?: return ""
        return when (media) {
            is TLRPC.TL_messageMediaPhoto -> "image/jpeg"
            is TLRPC.TL_messageMediaDocument -> media.document?.mime_type ?: "application/octet-stream"
            is TLRPC.TL_messageMediaWebPage -> media.webpage?.document?.mime_type ?: "image/jpeg"
            else -> ""
        }
    }

    private fun guessExtension(name: String, mime: String, msg: TLRPC.Message): String {
        val dot = name.lastIndexOf('.')
        if (dot > 0 && dot < name.length - 1 && name.length - dot <= 6) {
            return name.substring(dot)
        }
        val media = msg.media
        if (media is TLRPC.TL_messageMediaDocument && media.document != null) {
            if (MessageObject.isVoiceDocument(media.document)) return ".ogg"
            if (MessageObject.isRoundVideoDocument(media.document) || MessageObject.isVideoDocument(media.document)) {
                return ".mp4"
            }
        }
        return when {
            mime == "image/jpeg" -> ".jpg"
            mime == "image/png" -> ".png"
            mime == "image/webp" -> ".webp"
            mime == "video/mp4" -> ".mp4"
            mime == "audio/ogg" -> ".ogg"
            mime == "audio/mpeg" -> ".mp3"
            else -> ".bin"
        }
    }

    @JvmStatic
    fun getCacheSizeBytes(): Long {
        val dir = mediaDir ?: return 0L
        if (!dir.exists()) return 0L
        return try {
            dir.listFiles()?.sumOf { if (it.isFile) it.length() else 0L } ?: 0L
        } catch (_: Throwable) {
            0L
        }
    }

    @JvmStatic
    fun getCacheFileCount(): Int {
        val dir = mediaDir ?: return 0
        if (!dir.exists()) return 0
        return try {
            dir.listFiles()?.count { it.isFile } ?: 0
        } catch (_: Throwable) {
            0
        }
    }

    @JvmStatic
    fun clearCache() {
        cachedPaths.clear()
        missingKeys.clear()
        val dir = mediaDir ?: return
        if (!dir.exists()) return
        try {
            dir.listFiles()?.forEach { file ->
                try {
                    if (file.isFile) file.delete()
                } catch (_: Throwable) {
                }
            }
        } catch (t: Throwable) {
            logError("AyuMedia clearCache error", t)
        }
    }

    @JvmStatic
    fun deleteAllStorage(context: Context?) {
        cachedPaths.clear()
        missingKeys.clear()
        try {
            val dir = mediaDir ?: context?.applicationContext?.let { File(it.filesDir, MEDIA_DIR_NAME) }
            if (dir != null && dir.exists()) {
                dir.listFiles()?.forEach { file ->
                    try {
                        if (file.isDirectory) file.deleteRecursively() else file.delete()
                    } catch (_: Throwable) {
                    }
                }
                try {
                    dir.delete()
                } catch (_: Throwable) {
                }
            }
            mediaDir = null
        } catch (t: Throwable) {
            logError("AyuMedia deleteAllStorage error", t)
        }
    }
}
