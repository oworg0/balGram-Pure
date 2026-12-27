package com.balgram.pure.utils

import android.app.Activity
import android.content.ContentValues
import android.media.MediaScannerConnection
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.widget.Toast
import com.balgram.pure.i18n.BalgramLocale
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.FileLoader
import org.telegram.messenger.MessageObject
import org.telegram.messenger.NotificationCenter
import org.telegram.messenger.R
import org.telegram.tgnet.TLRPC
import org.telegram.ui.Components.BulletinFactory
import org.telegram.ui.LaunchActivity
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * Saves stickers and custom emoji documents to `Downloads/balGram` (and Gallery `Pictures/balGram`
 * for static `.webp`/`.png` images), keeping original `.tgs`/`.webm`/`.webp` formats intact.
 */
object StickerEmojiSaver {

    private const val FOLDER_NAME = "balGram"
    private val pendingDownloads = ConcurrentHashMap<String, PendingSave>()

    private class PendingSave(
        val account: Int,
        val document: TLRPC.Document,
        val isEmoji: Boolean,
        val activity: Activity?,
        val observers: NotificationCenter.ObserversGroup
    )

    @JvmStatic
    fun saveDocument(
        activity: Activity?,
        currentAccount: Int,
        document: TLRPC.Document?,
        parentObject: Any?,
        isEmoji: Boolean
    ) {
        if (document == null) return
        val fileLoader = FileLoader.getInstance(currentAccount)
        val localFile = fileLoader.getPathToAttach(document, true)
        if (localFile != null && localFile.exists() && localFile.length() > 0L) {
            saveFileAsync(activity, localFile, document, isEmoji)
            return
        }

        val attachName = FileLoader.getAttachFileName(document)
        if (attachName.isNullOrEmpty()) return

        if (pendingDownloads.containsKey(attachName)) return
        val nc = NotificationCenter.getInstance(currentAccount)
        val delegate = NotificationCenter.NotificationCenterDelegate { id, _, args ->
            if (id == NotificationCenter.fileLoaded) {
                val loadedName = args.firstOrNull() as? String ?: return@NotificationCenterDelegate
                if (loadedName == attachName) {
                    val saved = pendingDownloads.remove(attachName) ?: return@NotificationCenterDelegate
                    saved.observers.removeAllObservers()
                    val downloaded = fileLoader.getPathToAttach(saved.document, true)
                    if (downloaded != null && downloaded.exists()) {
                        saveFileAsync(saved.activity, downloaded, saved.document, saved.isEmoji)
                    } else {
                        showToastOrBulletin(saved.activity, BalgramLocale.tr("Не удалось сохранить файл", "Failed to save file"), false)
                    }
                }
            } else if (id == NotificationCenter.fileLoadFailed) {
                val failedName = args.firstOrNull() as? String ?: return@NotificationCenterDelegate
                if (failedName == attachName) {
                    val saved = pendingDownloads.remove(attachName) ?: return@NotificationCenterDelegate
                    saved.observers.removeAllObservers()
                    showToastOrBulletin(saved.activity, BalgramLocale.tr("Не удалось загрузить файл", "Failed to download file"), false)
                }
            }
        }
        val observers = nc.createObserversGroup(delegate)
            .add(NotificationCenter.fileLoaded)
            .add(NotificationCenter.fileLoadFailed)
        val pending = PendingSave(currentAccount, document, isEmoji, activity, observers)
        pendingDownloads[attachName] = pending
        fileLoader.loadFile(document, parentObject, FileLoader.PRIORITY_HIGH, 0)
        showToastOrBulletin(
            activity,
            BalgramLocale.tr("Загрузка…", "Downloading…"),
            true
        )
    }

    private fun resolveExtensionAndMime(source: File, document: TLRPC.Document): Pair<String, String> {
        val mime = document.mime_type?.lowercase(Locale.ROOT).orEmpty()
        val nameExt = source.extension.lowercase(Locale.ROOT)
        return when {
            MessageObject.isAnimatedStickerDocument(document, false) || mime == "application/x-tgsticker" || nameExt == "tgs" ->
                "tgs" to "application/x-tgsticker"
            MessageObject.isVideoStickerDocument(document) || mime == "video/webm" || nameExt == "webm" ->
                "webm" to "video/webm"
            mime == "image/png" || nameExt == "png" ->
                "png" to "image/png"
            mime == "image/gif" || nameExt == "gif" ->
                "gif" to "image/gif"
            mime == "video/mp4" || nameExt == "mp4" ->
                "mp4" to "video/mp4"
            else ->
                "webp" to "image/webp"
        }
    }

    private fun saveFileAsync(activity: Activity?, source: File, document: TLRPC.Document, isEmoji: Boolean) {
        Thread {
            val (ext, mime) = resolveExtensionAndMime(source, document)
            val prefix = if (isEmoji) "emoji" else "sticker"
            val fileName = "${prefix}_${document.id}.$ext"
            val isImage = mime == "image/webp" || mime == "image/png" || mime == "image/gif"
            val ok = try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && activity != null) {
                    saveWithMediaStore(activity, source, fileName, mime, isImage)
                } else {
                    saveLegacyFile(activity, source, fileName, mime, isImage)
                }
            } catch (_: Throwable) {
                false
            }
            AndroidUtilities.runOnUIThread {
                val msg = if (ok) {
                    BalgramLocale.tr("Сохранено", "Saved")
                } else {
                    BalgramLocale.tr("Не удалось сохранить файл", "Failed to save file")
                }
                showToastOrBulletin(activity, msg, ok)
            }
        }.start()
    }

    private fun saveWithMediaStore(
        activity: Activity,
        source: File,
        fileName: String,
        mime: String,
        isImage: Boolean
    ): Boolean {
        val resolver = activity.contentResolver
        val (collection, relPath) = if (isImage) {
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI to "${Environment.DIRECTORY_PICTURES}/$FOLDER_NAME"
        } else {
            MediaStore.Downloads.EXTERNAL_CONTENT_URI to "${Environment.DIRECTORY_DOWNLOADS}/$FOLDER_NAME"
        }
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.MediaColumns.RELATIVE_PATH, relPath)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
        }
        val uri = resolver.insert(collection, values) ?: return false
        return try {
            resolver.openOutputStream(uri)?.use { out ->
                FileInputStream(source).use { inp -> inp.copyTo(out) }
            } ?: return false
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                values.clear()
                values.put(MediaStore.MediaColumns.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
            }
            true
        } catch (t: Throwable) {
            try {
                resolver.delete(uri, null, null)
            } catch (_: Throwable) {
            }
            false
        }
    }

    @Suppress("DEPRECATION")
    private fun saveLegacyFile(
        activity: Activity?,
        source: File,
        fileName: String,
        mime: String,
        isImage: Boolean
    ): Boolean {
        val baseDir = if (isImage) {
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES)
        } else {
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        }
        val dir = File(baseDir, FOLDER_NAME)
        if (!dir.exists() && !dir.mkdirs()) return false
        val target = File(dir, fileName)
        FileInputStream(source).use { inp ->
            FileOutputStream(target).use { out -> inp.copyTo(out) }
        }
        if (activity != null) {
            MediaScannerConnection.scanFile(activity, arrayOf(target.absolutePath), arrayOf(mime), null)
        }
        return true
    }

    private fun showToastOrBulletin(activity: Activity?, message: String, success: Boolean) {
        val run = Runnable {
            try {
                val frag = LaunchActivity.getLastFragment()
                if (frag != null && frag.fragmentView != null) {
                    val factory = BulletinFactory.of(frag)
                    val bulletin = if (success) {
                        factory.createSimpleBulletin(R.raw.ic_download, message)
                    } else {
                        factory.createSimpleBulletin(R.raw.error, message)
                    }
                    bulletin.show(true)
                    return@Runnable
                }
            } catch (_: Throwable) {
            }
            if (activity != null) {
                Toast.makeText(activity, message, Toast.LENGTH_SHORT).show()
            }
        }
        AndroidUtilities.runOnUIThread(run)
    }
}
