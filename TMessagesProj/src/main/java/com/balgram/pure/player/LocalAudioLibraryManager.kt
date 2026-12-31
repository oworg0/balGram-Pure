package com.balgram.pure.player

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import android.util.LruCache
import android.webkit.MimeTypeMap
import android.widget.Toast
import com.balgram.pure.config.BalgramConfig
import com.balgram.pure.i18n.BalgramLocale
import org.json.JSONArray
import org.json.JSONObject
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.ApplicationLoader
import org.telegram.messenger.MediaController
import org.telegram.messenger.MessageObject
import org.telegram.messenger.UserConfig
import org.telegram.messenger.Utilities
import org.telegram.tgnet.TLRPC
import org.telegram.ui.ActionBar.BaseFragment
import org.telegram.ui.Components.AudioPlayerAlert
import java.io.File
import java.io.FileOutputStream
import java.util.Collections
import java.util.Locale
import java.util.UUID
import java.util.concurrent.CopyOnWriteArraySet
import kotlin.math.max

/**
 * Native local audio library & importer for balGram Pure.
 * Uses Android ACTION_OPEN_DOCUMENT + MediaMetadataRetriever (zero extra APK deps).
 * Stores lightweight JSON index in filesDir/balgram_local_audio.json and safely
 * caches audio files in filesDir/local_music/ when persistable URI access is unavailable
 * or when MediaController needs a direct local file path.
 */
object LocalAudioLibraryManager {

    const val REQUEST_CODE_IMPORT_AUDIO = 9417

    private const val INDEX_FILE_NAME = "balgram_local_audio.json"
    private const val LOCAL_MUSIC_DIR = "local_music"
    private const val KEY_SEARCH_HISTORY = "pure_music_search_history_json"
    private const val MAX_SEARCH_HISTORY = 10
    private const val MAX_COVER_PX = 160
    private const val COVER_CACHE_KB = 4 * 1024 // 4 MB LRU cache

    data class LocalTrack(
        val id: String,
        val uriString: String,
        val localFilePath: String,
        val title: String,
        val artist: String,
        val album: String,
        val durationSec: Int,
        val sizeBytes: Long,
        val mimeType: String,
        val addedAtMs: Long
    ) {
        fun effectiveFile(): File? {
            if (localFilePath.isBlank()) return null
            val f = File(localFilePath)
            return if (f.exists() && f.length() > 0L) f else null
        }

        fun toJson(): JSONObject = JSONObject().apply {
            put("id", id)
            put("uri", uriString)
            put("path", localFilePath)
            put("title", title)
            put("artist", artist)
            put("album", album)
            put("durationSec", durationSec)
            put("sizeBytes", sizeBytes)
            put("mimeType", mimeType)
            put("addedAtMs", addedAtMs)
        }

        companion object {
            fun fromJson(obj: JSONObject): LocalTrack = LocalTrack(
                id = obj.optString("id", UUID.randomUUID().toString()),
                uriString = obj.optString("uri", ""),
                localFilePath = obj.optString("path", ""),
                title = obj.optString("title", "").ifBlank { "Untitled" },
                artist = obj.optString("artist", "").ifBlank { "Unknown Artist" },
                album = obj.optString("album", ""),
                durationSec = obj.optInt("durationSec", 0).coerceAtLeast(0),
                sizeBytes = obj.optLong("sizeBytes", 0L).coerceAtLeast(0L),
                mimeType = obj.optString("mimeType", "audio/mpeg").ifBlank { "audio/mpeg" },
                addedAtMs = obj.optLong("addedAtMs", System.currentTimeMillis())
            )
        }
    }

    fun interface Listener {
        fun onLocalLibraryChanged()
    }

    private val lock = Any()
    private val listeners = CopyOnWriteArraySet<Listener>()
    private val tracks = ArrayList<LocalTrack>()

    @Volatile
    private var loaded = false

    private val coverCache = object : LruCache<String, Bitmap>(COVER_CACHE_KB) {
        override fun sizeOf(key: String, value: Bitmap): Int = (value.byteCount / 1024).coerceAtLeast(1)
    }

    private fun appContext(): Context = ApplicationLoader.applicationContext
    private fun indexFile(): File = File(appContext().filesDir, INDEX_FILE_NAME)
    private fun musicDir(): File = File(appContext().filesDir, LOCAL_MUSIC_DIR).apply {
        if (!exists()) mkdirs()
    }

    @JvmStatic
    fun addListener(listener: Listener) {
        listeners.add(listener)
    }

    @JvmStatic
    fun removeListener(listener: Listener) {
        listeners.remove(listener)
    }

    private fun notifyListeners() {
        AndroidUtilities.runOnUIThread {
            for (l in listeners) {
                try {
                    l.onLocalLibraryChanged()
                } catch (_: Throwable) {
                }
            }
        }
    }

    private fun ensureLoadedLocked() {
        if (loaded) return
        loaded = true
        try {
            val file = indexFile()
            if (!file.exists()) return
            val raw = file.readText(Charsets.UTF_8)
            if (raw.isBlank()) return
            val arr = JSONArray(raw)
            tracks.clear()
            for (i in 0 until arr.length()) {
                arr.optJSONObject(i)?.let { tracks.add(LocalTrack.fromJson(it)) }
            }
        } catch (_: Throwable) {
        }
    }

    private fun saveAsync() {
        val json: String
        synchronized(lock) {
            val arr = JSONArray()
            tracks.forEach { arr.put(it.toJson()) }
            json = arr.toString()
        }
        Utilities.globalQueue.postRunnable {
            try {
                val file = indexFile()
                val tmp = File(file.parentFile, "$INDEX_FILE_NAME.tmp")
                tmp.writeText(json, Charsets.UTF_8)
                if (!tmp.renameTo(file)) {
                    file.writeText(json, Charsets.UTF_8)
                    tmp.delete()
                }
            } catch (_: Throwable) {
            }
        }
    }

    @JvmStatic
    fun getTracks(): List<LocalTrack> {
        synchronized(lock) {
            ensureLoadedLocked()
            return ArrayList(tracks)
        }
    }

    @JvmStatic
    fun getTrackById(id: String): LocalTrack? {
        synchronized(lock) {
            ensureLoadedLocked()
            return tracks.firstOrNull { it.id == id }
        }
    }

    @JvmStatic
    fun launchAudioPicker(fragment: BaseFragment) {
        try {
            val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "audio/*"
                putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("audio/mpeg", "audio/mp4", "audio/x-m4a", "audio/flac", "audio/ogg", "audio/wav", "audio/x-wav", "audio/*"))
                putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
            }
            fragment.startActivityForResult(intent, REQUEST_CODE_IMPORT_AUDIO)
        } catch (_: Throwable) {
            val ctx = fragment.parentActivity ?: return
            Toast.makeText(
                ctx,
                BalgramLocale.tr("Не удалось открыть выбор файлов", "Failed to open file picker"),
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    @JvmStatic
    fun handleActivityResult(
        context: Context?,
        requestCode: Int,
        resultCode: Int,
        data: Intent?,
        onFinished: ((importedCount: Int) -> Unit)? = null
    ): Boolean {
        if (requestCode != REQUEST_CODE_IMPORT_AUDIO) return false
        if (resultCode != Activity.RESULT_OK || data == null || context == null) {
            return true
        }
        val uris = ArrayList<Uri>()
        val clip = data.clipData
        if (clip != null && clip.itemCount > 0) {
            for (i in 0 until clip.itemCount) {
                clip.getItemAt(i)?.uri?.let { uris.add(it) }
            }
        } else {
            data.data?.let { uris.add(it) }
        }
        if (uris.isEmpty()) return true

        val flags = data.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION
        importUrisAsync(context.applicationContext, uris, flags, onFinished)
        return true
    }

    private fun importUrisAsync(
        context: Context,
        uris: List<Uri>,
        grantFlags: Int,
        onFinished: ((Int) -> Unit)?
    ) {
        Utilities.globalQueue.postRunnable {
            var imported = 0
            val resolver = context.contentResolver
            for (uri in uris) {
                try {
                    val uriStr = uri.toString()
                    var persistableOk = false
                    try {
                        val takeFlags = if (grantFlags != 0) grantFlags else Intent.FLAG_GRANT_READ_URI_PERMISSION
                        resolver.takePersistableUriPermission(uri, takeFlags)
                        persistableOk = true
                    } catch (_: Throwable) {
                    }

                    // Query display name & size
                    var displayName = ""
                    var sizeBytes = 0L
                    try {
                        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { cursor ->
                            if (cursor.moveToFirst()) {
                                val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                                val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                                if (nameIdx >= 0 && !cursor.isNull(nameIdx)) displayName = cursor.getString(nameIdx).orEmpty()
                                if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) sizeBytes = cursor.getLong(sizeIdx)
                            }
                        }
                    } catch (_: Throwable) {
                    }

                    val mimeType = try {
                        resolver.getType(uri)
                    } catch (_: Throwable) {
                        null
                    } ?: "audio/mpeg"

                    val id = UUID.randomUUID().toString()
                    var copiedPath = ""
                    // Always copy when persistable permission fails, so access is never lost after restart
                    if (!persistableOk) {
                        copiedPath = copyUriToLocalFile(context, uri, displayName, mimeType, id).orEmpty()
                        if (copiedPath.isEmpty()) continue
                        if (sizeBytes <= 0L) sizeBytes = File(copiedPath).length()
                    }

                    // Extract native metadata safely
                    var title = ""
                    var artist = ""
                    var album = ""
                    var durationSec = 0
                    val mmr = MediaMetadataRetriever()
                    try {
                        if (copiedPath.isNotEmpty()) {
                            mmr.setDataSource(copiedPath)
                        } else {
                            mmr.setDataSource(context, uri)
                        }
                        title = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)?.trim().orEmpty()
                        artist = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)?.trim().orEmpty()
                        album = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)?.trim().orEmpty()
                        val durMs = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                        durationSec = (durMs / 1000L).toInt().coerceAtLeast(0)
                        val artBytes = mmr.embeddedPicture
                        if (artBytes != null && artBytes.isNotEmpty()) {
                            decodeSampledBitmap(artBytes, MAX_COVER_PX)?.let { bmp ->
                                coverCache.put(id, bmp)
                            }
                        }
                    } catch (_: Throwable) {
                    } finally {
                        try {
                            mmr.release()
                        } catch (_: Throwable) {
                        }
                    }

                    if (title.isEmpty()) {
                        title = displayName.substringBeforeLast('.').trim()
                            .ifEmpty { BalgramLocale.tr("Аудиофайл", "Audio track") }
                    }
                    if (artist.isEmpty()) {
                        artist = BalgramLocale.tr("Неизвестный исполнитель", "Unknown Artist")
                    }

                    val track = LocalTrack(
                        id = id,
                        uriString = uriStr,
                        localFilePath = copiedPath,
                        title = title,
                        artist = artist,
                        album = album,
                        durationSec = durationSec,
                        sizeBytes = sizeBytes,
                        mimeType = mimeType,
                        addedAtMs = System.currentTimeMillis()
                    )

                    synchronized(lock) {
                        ensureLoadedLocked()
                        val dup = tracks.any {
                            it.uriString == uriStr && it.uriString.isNotEmpty()
                        }
                        if (!dup) {
                            tracks.add(0, track)
                            imported++
                        } else if (copiedPath.isNotEmpty()) {
                            try {
                                File(copiedPath).delete()
                            } catch (_: Throwable) {
                            }
                        }
                    }
                } catch (_: Throwable) {
                }
            }

            if (imported > 0) {
                saveAsync()
                notifyListeners()
            }
            AndroidUtilities.runOnUIThread {
                if (imported > 0) {
                    Toast.makeText(
                        context,
                        BalgramLocale.trFmt("Импортировано треков: %d", "Imported tracks: %d", imported),
                        Toast.LENGTH_SHORT
                    ).show()
                } else {
                    Toast.makeText(
                        context,
                        BalgramLocale.tr("Новых треков не добавлено", "No new tracks added"),
                        Toast.LENGTH_SHORT
                    ).show()
                }
                onFinished?.invoke(imported)
            }
        }
    }

    private fun copyUriToLocalFile(
        context: Context,
        uri: Uri,
        displayName: String,
        mimeType: String,
        id: String
    ): String? {
        return try {
            val extFromName = displayName.substringAfterLast('.', "").lowercase(Locale.ROOT)
                .takeIf { it.isNotEmpty() && it.length <= 5 && it.all { c -> c.isLetterOrDigit() } }
            val ext = extFromName
                ?: MimeTypeMap.getSingleton().getExtensionFromMimeType(mimeType)
                ?: "mp3"
            val dest = File(musicDir(), "$id.$ext")
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(dest).use { out ->
                    val buf = ByteArray(8192)
                    while (true) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        out.write(buf, 0, n)
                    }
                    out.flush()
                }
            } ?: return null
            if (dest.exists() && dest.length() > 0L) dest.absolutePath else null
        } catch (_: Throwable) {
            null
        }
    }

    @JvmStatic
    fun deleteTrack(id: String) {
        var removed: LocalTrack? = null
        synchronized(lock) {
            ensureLoadedLocked()
            val idx = tracks.indexOfFirst { it.id == id }
            if (idx >= 0) {
                removed = tracks.removeAt(idx)
            }
        }
        coverCache.remove(id)
        removed?.let { t ->
            if (t.localFilePath.isNotBlank()) {
                Utilities.globalQueue.postRunnable {
                    try {
                        val f = File(t.localFilePath)
                        if (f.exists() && f.parentFile?.name == LOCAL_MUSIC_DIR) {
                            f.delete()
                        }
                    } catch (_: Throwable) {
                    }
                }
            }
        }
        saveAsync()
        notifyListeners()
    }

    @JvmStatic
    fun getCachedCover(trackId: String): Bitmap? = coverCache.get(trackId)

    @JvmStatic
    fun loadCoverAsync(track: LocalTrack, onLoaded: (Bitmap?) -> Unit) {
        coverCache.get(track.id)?.let {
            onLoaded(it)
            return
        }
        Utilities.globalQueue.postRunnable {
            var bmp: Bitmap? = null
            val mmr = MediaMetadataRetriever()
            try {
                val f = track.effectiveFile()
                if (f != null) {
                    mmr.setDataSource(f.absolutePath)
                } else if (track.uriString.isNotBlank()) {
                    mmr.setDataSource(appContext(), Uri.parse(track.uriString))
                } else {
                    return@postRunnable
                }
                val bytes = mmr.embeddedPicture
                if (bytes != null && bytes.isNotEmpty()) {
                    bmp = decodeSampledBitmap(bytes, MAX_COVER_PX)
                    if (bmp != null) {
                        coverCache.put(track.id, bmp)
                    }
                }
            } catch (_: Throwable) {
            } finally {
                try {
                    mmr.release()
                } catch (_: Throwable) {
                }
            }
            val result = bmp
            AndroidUtilities.runOnUIThread { onLoaded(result) }
        }
    }

    private fun decodeSampledBitmap(bytes: ByteArray, maxPx: Int): Bitmap? {
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            var sample = 1
            val longest = max(bounds.outWidth, bounds.outHeight)
            while (longest / sample > maxPx * 2) {
                sample *= 2
            }
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sample.coerceAtLeast(1)
                inPreferredConfig = Bitmap.Config.RGB_565
            }
            val raw = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts) ?: return null
            if (raw.width > maxPx || raw.height > maxPx) {
                val scale = maxPx.toFloat() / max(raw.width, raw.height).toFloat()
                val scaled = Bitmap.createScaledBitmap(
                    raw,
                    (raw.width * scale).toInt().coerceAtLeast(1),
                    (raw.height * scale).toInt().coerceAtLeast(1),
                    true
                )
                if (scaled !== raw) raw.recycle()
                scaled
            } else {
                raw
            }
        } catch (_: Throwable) {
            null
        }
    }

    /**
     * Ensures the track has a readable local File path on disk (copying from content:// URI
     * on a background thread if needed) so Telegram's MediaController can play it natively.
     */
    private fun ensurePlayableFileBlocking(track: LocalTrack): File? {
        track.effectiveFile()?.let { return it }
        if (track.uriString.isBlank()) return null
        val copied = copyUriToLocalFile(
            appContext(),
            Uri.parse(track.uriString),
            track.title,
            track.mimeType,
            track.id
        ) ?: return null
        synchronized(lock) {
            ensureLoadedLocked()
            val idx = tracks.indexOfFirst { it.id == track.id }
            if (idx >= 0) {
                tracks[idx] = tracks[idx].copy(localFilePath = copied)
            }
        }
        saveAsync()
        return File(copied)
    }

    @JvmStatic
    fun buildMessageObject(track: LocalTrack, file: File): MessageObject {
        val account = UserConfig.selectedAccount
        val doc = TLRPC.TL_document().apply {
            id = track.id.hashCode().toLong() and 0x7FFFFFFFL
            if (id == 0L) id = 1L
            access_hash = 0L
            date = (track.addedAtMs / 1000L).toInt()
            mime_type = track.mimeType.ifBlank { "audio/mpeg" }
            size = file.length()
            attributes.add(TLRPC.TL_documentAttributeAudio().apply {
                title = track.title
                performer = track.artist
                duration = track.durationSec.toDouble()
                voice = false
            })
            attributes.add(TLRPC.TL_documentAttributeFilename().apply {
                file_name = file.name
            })
        }
        val msg = TLRPC.TL_message().apply {
            id = -((track.id.hashCode() and 0x3FFFFFFF) + 1000)
            date = (track.addedAtMs / 1000L).toInt()
            message = ""
            attachPath = file.absolutePath
            peer_id = TLRPC.TL_peerUser().apply { user_id = 0L }
            media = TLRPC.TL_messageMediaDocument().apply {
                document = doc
                flags = 1
            }
        }
        return MessageObject(account, msg, false, false).apply {
            attachPathExists = true
            mediaExists = true
        }
    }

    @JvmStatic
    fun playTracks(
        context: Context,
        list: List<LocalTrack>,
        startTrackId: String? = null,
        shuffle: Boolean = false,
        fragment: BaseFragment? = null
    ) {
        if (list.isEmpty()) return
        Utilities.globalQueue.postRunnable {
            val resolved = ArrayList<Pair<LocalTrack, MessageObject>>(list.size)
            for (t in list) {
                val f = ensurePlayableFileBlocking(t) ?: continue
                resolved.add(t to buildMessageObject(t, f))
            }
            AndroidUtilities.runOnUIThread {
                if (resolved.isEmpty()) {
                    Toast.makeText(
                        context,
                        BalgramLocale.tr("Файл недоступен для воспроизведения", "File is unavailable for playback"),
                        Toast.LENGTH_SHORT
                    ).show()
                    return@runOnUIThread
                }
                val ordered = ArrayList(resolved)
                if (shuffle && ordered.size > 1) {
                    val starter = startTrackId?.let { sid -> ordered.firstOrNull { it.first.id == sid } }
                    Collections.shuffle(ordered)
                    if (starter != null) {
                        ordered.remove(starter)
                        ordered.add(0, starter)
                    }
                }
                val chosen = (if (startTrackId != null && !shuffle) {
                    ordered.firstOrNull { it.first.id == startTrackId }
                } else {
                    ordered.firstOrNull()
                })?.second ?: return@runOnUIThread

                val mc = MediaController.getInstance()
                val mcList = ArrayList(ordered.map { it.second }.reversed())
                mc.setPlaylist(mcList, chosen, 0L, false, null, 0L)
                mc.playMessage(chosen)
                try {
                    AudioPlayerAlert(context, fragment?.resourceProvider).show()
                } catch (_: Throwable) {
                }
            }
        }
    }

    // --- Search history (up to 10 recent queries) ---

    @JvmStatic
    fun getSearchHistory(): List<String> {
        if (!BalgramConfig.isInitialized()) return emptyList()
        val raw = BalgramConfig.getString(KEY_SEARCH_HISTORY, "")
        if (raw.isBlank()) return emptyList()
        return try {
            val arr = JSONArray(raw)
            val list = ArrayList<String>(arr.length())
            for (i in 0 until arr.length()) {
                val s = arr.optString(i, "").trim()
                if (s.isNotEmpty()) list.add(s)
            }
            list
        } catch (_: Throwable) {
            emptyList()
        }
    }

    @JvmStatic
    fun addSearchQuery(query: String) {
        if (!BalgramConfig.isInitialized()) return
        val trimmed = query.trim()
        if (trimmed.length < 2) return
        val current = getSearchHistory().toMutableList()
        current.removeAll { it.equals(trimmed, ignoreCase = true) }
        current.add(0, trimmed)
        val trimmedList = current.take(MAX_SEARCH_HISTORY)
        val arr = JSONArray()
        trimmedList.forEach { arr.put(it) }
        BalgramConfig.setString(KEY_SEARCH_HISTORY, arr.toString())
    }

    @JvmStatic
    fun clearSearchHistory() {
        if (!BalgramConfig.isInitialized()) return
        BalgramConfig.setString(KEY_SEARCH_HISTORY, "[]")
    }
}
