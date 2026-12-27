package com.balgram.pure.premium

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.media.MediaMetadataRetriever
import android.os.Build
import android.text.Spanned
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.ApplicationLoader
import org.telegram.messenger.DialogObject
import org.telegram.messenger.DocumentObject
import org.telegram.messenger.FileLoader
import org.telegram.messenger.FileLog
import org.telegram.messenger.ImageLoader
import org.telegram.messenger.MessageObject
import org.telegram.messenger.MessageSuggestionParams
import org.telegram.messenger.NotificationCenter
import org.telegram.messenger.SendMessageChatArguments
import org.telegram.messenger.SendMessagesHelper
import org.telegram.messenger.UserConfig
import org.telegram.tgnet.ConnectionsManager
import org.telegram.tgnet.TLRPC
import org.telegram.tgnet.tl.TL_stories
import org.telegram.ui.ActionBar.Theme
import org.telegram.ui.ChatActivity
import org.telegram.ui.Components.AnimatedEmojiDrawable
import org.telegram.ui.Components.AnimatedEmojiSpan
import org.telegram.ui.Components.AnimatedFileDrawable
import org.telegram.ui.Components.RLottieNative
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.max
import kotlin.math.min

/**
 * Local Premium custom emoji encoder/decoder and single-emoji small WebP sticker sender.
 *
 * Mode A (text + custom emoji, or multiple emojis):
 *  - Encodes TL_messageEntityCustomEmoji as TL_messageEntityTextUrl pointing to
 *    https://t.me/balgramoff?ce=<documentId> for non-Premium accounts so Telegram servers preserve it.
 *  - All balGram Pure clients decode that marker back into TL_messageEntityCustomEmoji
 *    regardless of whether the recipient has Local Premium enabled.
 *
 * Mode B (strictly one custom emoji covering the entire trimmed message):
 *  - Renders the emoji document (.webp, .tgs, .webm, or SVG thumb fallback) into a transparent
 *    512x512 WebP sticker with the emoji drawn compactly (~180x180 px, bottom-centered) and sends
 *    it via SendMessagesHelper, falling back safely to Mode A on any error.
 */
object LocalPremiumEmojiSender {

    const val CE_URL_PREFIX = "https://t.me/balgramoff?ce="

    private const val CANVAS_SIZE = 512
    private const val EMOJI_DRAW_SIZE = 180
    private const val BOTTOM_MARGIN_PX = 20f
    private const val DOWNLOAD_TIMEOUT_MS = 6000L

    private val renderExecutor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "BalgramCustomEmojiRenderer").apply { isDaemon = true }
    }

    data class SingleCustomEmojiInfo(
        val documentId: Long,
        val document: TLRPC.Document?,
        val alt: String
    )

    @JvmStatic
    fun isEncodedCustomEmojiUrl(url: String?): Boolean {
        if (url.isNullOrEmpty()) return false
        return extractCustomEmojiId(url) != 0L ||
            url.contains("balgramoff?ce=", ignoreCase = true) ||
            url.contains("?ce=", ignoreCase = true)
    }

    @JvmStatic
    fun isEncodedCustomEmojiWebPage(webPage: TLRPC.WebPage?): Boolean {
        if (webPage == null) return false
        return isEncodedCustomEmojiUrl(webPage.url) ||
            isEncodedCustomEmojiUrl(webPage.display_url)
    }

    @JvmStatic
    fun isEncodedCustomEmojiMedia(media: TLRPC.MessageMedia?): Boolean {
        if (media !is TLRPC.TL_messageMediaWebPage) return false
        return isEncodedCustomEmojiWebPage(media.webpage)
    }

    @JvmStatic
    fun hasEncodedCustomEmoji(entities: List<TLRPC.MessageEntity>?): Boolean {
        if (entities.isNullOrEmpty()) return false
        for (e in entities) {
            if (e is TLRPC.TL_messageEntityTextUrl && isEncodedCustomEmojiUrl(e.url)) {
                return true
            }
            if (e is TLRPC.TL_messageEntityCustomEmoji && e.document_id != 0L) {
                return true
            }
        }
        return false
    }

    @JvmStatic
    fun findFirstRealUserUrl(
        text: CharSequence?,
        entities: List<TLRPC.MessageEntity>?
    ): String? {
        if (!entities.isNullOrEmpty()) {
            for (e in entities) {
                if (e is TLRPC.TL_messageEntityTextUrl) {
                    val u = e.url
                    if (!u.isNullOrBlank() && !isEncodedCustomEmojiUrl(u)) {
                        return u
                    }
                } else if (e is TLRPC.TL_messageEntityUrl && text != null) {
                    val start = e.offset
                    val end = e.offset + e.length
                    if (start >= 0 && e.length > 0 && end <= text.length) {
                        val u = text.subSequence(start, end).toString()
                        if (u.isNotBlank() && !isEncodedCustomEmojiUrl(u)) {
                            return u
                        }
                    }
                }
            }
        }
        if (text != null && text.isNotEmpty()) {
            try {
                val m = AndroidUtilities.WEB_URL.matcher(text)
                while (m.find()) {
                    if (m.start() > 0 && text[m.start() - 1] == '@') {
                        continue
                    }
                    val u = text.subSequence(m.start(), m.end()).toString()
                    if (u.isNotBlank() && !isEncodedCustomEmojiUrl(u)) {
                        return u
                    }
                }
            } catch (_: Throwable) {
            }
        }
        return null
    }

    @JvmStatic
    fun shouldSuppressWebPagePreview(
        text: CharSequence?,
        entities: List<TLRPC.MessageEntity>?
    ): Boolean = hasEncodedCustomEmoji(entities) && findFirstRealUserUrl(text, entities) == null

    @JvmStatic
    fun resolveSafeRealUserUrlForPreview(
        text: CharSequence?,
        entities: List<TLRPC.MessageEntity>?
    ): String? = if (hasEncodedCustomEmoji(entities)) findFirstRealUserUrl(text, entities) else null

    @JvmStatic
    fun createOptionalInputWebPage(url: String): TLRPC.TL_inputMediaWebPage =
        TLRPC.TL_inputMediaWebPage().apply {
            this.url = url
            this.optional = true
        }

    @JvmStatic
    fun extractCustomEmojiId(url: String?): Long {
        if (url == null || !url.startsWith(CE_URL_PREFIX)) return 0L
        val raw = url.substring(CE_URL_PREFIX.length).trim()
        if (raw.isEmpty()) return 0L
        var end = raw.length
        for (i in raw.indices) {
            val ch = raw[i]
            if (ch == '&' || ch == '#' || ch == '/' || ch == '?') {
                end = i
                break
            }
        }
        if (end <= 0) return 0L
        return raw.substring(0, end).toLongOrNull()?.takeIf { it != 0L } ?: 0L
    }

    @JvmStatic
    fun encodeEntitiesForSend(
        account: Int,
        entities: ArrayList<TLRPC.MessageEntity>?
    ): ArrayList<TLRPC.MessageEntity>? {
        if (entities == null || entities.isEmpty()) return entities
        if (UserConfig.getInstance(account).isPremium || !BalgramLocalPremium.canUseLocalCustomEmoji(account)) {
            return entities
        }
        var copy: ArrayList<TLRPC.MessageEntity>? = null
        for (i in 0 until entities.size) {
            val e = entities[i]
            if (e is TLRPC.TL_messageEntityCustomEmoji && e.document_id != 0L && e.length > 0 && e.offset >= 0) {
                if (copy == null) {
                    copy = ArrayList(entities)
                }
                val marker = TLRPC.TL_messageEntityTextUrl().apply {
                    offset = e.offset
                    length = e.length
                    url = CE_URL_PREFIX + e.document_id
                }
                copy[i] = marker
            }
        }
        return copy ?: entities
    }

    /**
     * Always decodes encoded custom-emoji markers back to TL_messageEntityCustomEmoji
     * for every balGram Pure user (even when Local Premium is disabled on the receiver).
     */
    @JvmStatic
    fun decodeEntitiesInPlace(entities: ArrayList<TLRPC.MessageEntity>?) {
        if (entities == null || entities.isEmpty()) return
        for (i in 0 until entities.size) {
            val e = entities[i]
            if (e is TLRPC.TL_messageEntityTextUrl) {
                val docId = extractCustomEmojiId(e.url)
                if (docId != 0L && e.length > 0 && e.offset >= 0) {
                    val custom = TLRPC.TL_messageEntityCustomEmoji().apply {
                        offset = e.offset
                        length = e.length
                        document_id = docId
                    }
                    entities[i] = custom
                }
            }
        }
    }

    @JvmStatic
    fun findSingleCustomEmoji(text: CharSequence?): SingleCustomEmojiInfo? {
        if (text == null || text !is Spanned) return null
        val len = text.length
        var start = 0
        var end = len
        while (start < end && Character.isWhitespace(text[start])) start++
        while (end > start && Character.isWhitespace(text[end - 1])) end--
        if (start >= end) return null

        val spans = text.getSpans(0, len, AnimatedEmojiSpan::class.java) ?: return null
        var candidate: AnimatedEmojiSpan? = null
        for (sp in spans) {
            if (sp == null || sp.standard) continue
            val s = text.getSpanStart(sp)
            val e = text.getSpanEnd(sp)
            if (s < e) {
                if (candidate != null) return null
                candidate = sp
            }
        }
        val span = candidate ?: return null
        val spStart = text.getSpanStart(span)
        val spEnd = text.getSpanEnd(span)
        if (spStart > start || spEnd < end) return null
        val docId = span.getDocumentId()
        if (docId == 0L) return null
        val alt = text.subSequence(start, end).toString()
        return SingleCustomEmojiInfo(
            documentId = docId,
            document = span.document,
            alt = alt
        )
    }

    @JvmStatic
    fun trySendSingleCustomEmojiAsSticker(
        currentAccount: Int,
        dialogId: Long,
        text: CharSequence?,
        fallbackEntities: ArrayList<TLRPC.MessageEntity>?,
        replyToMsg: MessageObject?,
        replyToTopMsg: MessageObject?,
        replyQuote: ChatActivity.ReplyQuote?,
        webPage: TLRPC.WebPage?,
        mediaWebPage: TLRPC.TL_messageMediaWebPage?,
        searchLinks: Boolean,
        notify: Boolean,
        scheduleDate: Int,
        scheduleRepeatPeriod: Int,
        effectId: Long,
        payStars: Long,
        monoForumPeerId: Long,
        suggestionParams: MessageSuggestionParams?,
        sendMessageChatArguments: SendMessageChatArguments?,
        sendAnimationData: MessageObject.SendAnimationData?,
        invertMedia: Boolean,
        replyToStoryItem: TL_stories.StoryItem?,
        updateStickersOrder: Boolean
    ): Boolean {
        if (UserConfig.getInstance(currentAccount).isPremium) return false
        if (!BalgramLocalPremium.canUseLocalCustomEmoji(currentAccount)) return false
        val info = findSingleCustomEmoji(text) ?: return false
        val fallbackText = text?.toString() ?: return false

        val fallbackDone = AtomicBoolean(false)
        val sendFallback = Runnable {
            if (!fallbackDone.compareAndSet(false, true)) return@Runnable
            AndroidUtilities.runOnUIThread {
                try {
                    val params = SendMessagesHelper.SendMessageParams.of(
                        fallbackText,
                        dialogId,
                        replyToMsg,
                        replyToTopMsg,
                        webPage,
                        searchLinks,
                        fallbackEntities,
                        null,
                        null,
                        notify,
                        scheduleDate,
                        scheduleRepeatPeriod,
                        sendAnimationData,
                        updateStickersOrder
                    )
                    params.replyQuote = replyQuote
                    params.mediaWebPage = mediaWebPage
                    params.sendMessageChatArguments = sendMessageChatArguments
                    params.effect_id = effectId
                    params.payStars = payStars
                    params.monoForumPeer = monoForumPeerId
                    params.suggestionParams = suggestionParams
                    params.invert_media = invertMedia
                    params.replyToStoryItem = replyToStoryItem
                    SendMessagesHelper.getInstance(currentAccount).sendMessage(params)
                } catch (t: Throwable) {
                    FileLog.e(t)
                }
            }
        }

        val sendStickerFile: (File, TLRPC.Document?) -> Unit = { webpFile, resolvedDoc ->
            if (fallbackDone.compareAndSet(false, true)) {
                AndroidUtilities.runOnUIThread {
                    try {
                        val isEncrypted = DialogObject.isEncryptedDialog(dialogId)
                        val stickerDoc = TLRPC.TL_document().apply {
                            id = 0
                            date = ConnectionsManager.getInstance(currentAccount).currentTime
                            mime_type = "image/webp"
                            size = webpFile.length()
                            dc_id = 0
                            file_reference = ByteArray(0)
                            attributes.add(TLRPC.TL_documentAttributeFilename().apply {
                                file_name = "sticker.webp"
                            })
                            attributes.add(TLRPC.TL_documentAttributeSticker().apply {
                                alt = info.alt
                                stickerset = TLRPC.TL_inputStickerSetEmpty()
                            })
                            attributes.add(TLRPC.TL_documentAttributeImageSize().apply {
                                w = CANVAS_SIZE
                                h = CANVAS_SIZE
                            })
                        }
                        try {
                            val bmp = BitmapFactory.decodeFile(webpFile.absolutePath)
                            if (bmp != null) {
                                val thumb = ImageLoader.scaleAndSaveImage(
                                    null, bmp, Bitmap.CompressFormat.PNG, false,
                                    128f, 128f, 100, isEncrypted, 0, 0, false
                                )
                                if (thumb != null) {
                                    stickerDoc.thumbs.add(thumb)
                                    stickerDoc.flags = stickerDoc.flags or 1
                                }
                                bmp.recycle()
                            }
                        } catch (_: Throwable) {
                        }
                        val params = SendMessagesHelper.SendMessageParams.of(
                            stickerDoc,
                            null,
                            webpFile.absolutePath,
                            dialogId,
                            replyToMsg,
                            replyToTopMsg,
                            "",
                            null,
                            null,
                            null,
                            notify,
                            scheduleDate,
                            scheduleRepeatPeriod,
                            0,
                            null,
                            null,
                            false
                        )
                        params.replyQuote = replyQuote
                        params.sendMessageChatArguments = sendMessageChatArguments
                        params.effect_id = effectId
                        params.payStars = payStars
                        params.monoForumPeer = monoForumPeerId
                        params.suggestionParams = suggestionParams
                        params.sendAnimationData = sendAnimationData
                        params.invert_media = invertMedia
                        params.replyToStoryItem = replyToStoryItem
                        params.updateStickersOrder = updateStickersOrder
                        SendMessagesHelper.getInstance(currentAccount).sendMessage(params)
                    } catch (t: Throwable) {
                        FileLog.e(t)
                        fallbackDone.set(false)
                        sendFallback.run()
                    }
                }
            }
            @Suppress("UNUSED_EXPRESSION")
            resolvedDoc
        }

        val renderAndSend: (TLRPC.Document, File?) -> Unit = { doc, file ->
            renderExecutor.execute {
                val outFile = renderToSmallStickerWebp(currentAccount, doc, file)
                if (outFile != null && outFile.exists() && outFile.length() > 0L) {
                    sendStickerFile(outFile, doc)
                } else {
                    sendFallback.run()
                }
            }
        }

        val proceedWithDoc: (TLRPC.Document?) -> Unit = { doc ->
            if (doc == null) {
                sendFallback.run()
            } else {
                val localFile = findExistingDocumentFile(currentAccount, doc)
                if (localFile != null) {
                    renderAndSend(doc, localFile)
                } else {
                    downloadDocumentThenRender(currentAccount, doc, renderAndSend, sendFallback)
                }
            }
        }

        val cachedDoc = info.document ?: AnimatedEmojiDrawable.findDocument(currentAccount, info.documentId)
        if (cachedDoc != null) {
            proceedWithDoc(cachedDoc)
        } else {
            val fetchTimedOut = AtomicBoolean(false)
            val timeoutRunnable = Runnable {
                if (fetchTimedOut.compareAndSet(false, true)) {
                    sendFallback.run()
                }
            }
            AndroidUtilities.runOnUIThread(timeoutRunnable, DOWNLOAD_TIMEOUT_MS)
            try {
                AnimatedEmojiDrawable.getDocumentFetcher(currentAccount).fetchDocument(info.documentId) { fetched ->
                    if (!fetchTimedOut.compareAndSet(false, true)) return@fetchDocument
                    AndroidUtilities.cancelRunOnUIThread(timeoutRunnable)
                    proceedWithDoc(fetched)
                }
            } catch (t: Throwable) {
                FileLog.e(t)
                AndroidUtilities.cancelRunOnUIThread(timeoutRunnable)
                if (fetchTimedOut.compareAndSet(false, true)) {
                    sendFallback.run()
                }
            }
        }
        return true
    }

    private fun findExistingDocumentFile(account: Int, doc: TLRPC.Document): File? {
        try {
            val f1 = FileLoader.getInstance(account).getPathToAttach(doc, true)
            if (f1 != null && f1.exists() && f1.length() > 0L) return f1
        } catch (_: Throwable) {
        }
        try {
            val f2 = FileLoader.getInstance(account).getPathToAttach(doc, false)
            if (f2 != null && f2.exists() && f2.length() > 0L) return f2
        } catch (_: Throwable) {
        }
        return null
    }

    private fun downloadDocumentThenRender(
        account: Int,
        doc: TLRPC.Document,
        onReady: (TLRPC.Document, File?) -> Unit,
        onFallback: Runnable
    ) {
        val attachName = try {
            FileLoader.getAttachFileName(doc)
        } catch (_: Throwable) {
            ""
        }
        if (attachName.isEmpty()) {
            onReady(doc, null)
            return
        }

        val completed = AtomicBoolean(false)
        val nc = NotificationCenter.getInstance(account)
        var observers: NotificationCenter.ObserversGroup? = null
        val timeoutRunnable = Runnable {
            if (completed.compareAndSet(false, true)) {
                observers?.removeAllObservers()
                val file = findExistingDocumentFile(account, doc)
                if (file != null) {
                    onReady(doc, file)
                } else {
                    onFallback.run()
                }
            }
        }

        val delegate = NotificationCenter.NotificationCenterDelegate { id, _, args ->
            if (args == null || args.isEmpty()) return@NotificationCenterDelegate
            val fileName = args[0] as? String ?: return@NotificationCenterDelegate
            if (fileName != attachName) return@NotificationCenterDelegate
            if (!completed.compareAndSet(false, true)) return@NotificationCenterDelegate
            AndroidUtilities.cancelRunOnUIThread(timeoutRunnable)
            observers?.removeAllObservers()
            if (id == NotificationCenter.fileLoaded) {
                val loadedFile = (if (args.size > 1) args[1] as? File else null)
                    ?.takeIf { it.exists() && it.length() > 0L }
                    ?: findExistingDocumentFile(account, doc)
                onReady(doc, loadedFile)
            } else {
                // Still try SVG thumb fallback if available before falling back to Mode A.
                onReady(doc, null)
            }
        }

        observers = nc.createObserversGroup(delegate)
            .add(NotificationCenter.fileLoaded)
            .add(NotificationCenter.fileLoadFailed)
        AndroidUtilities.runOnUIThread(timeoutRunnable, DOWNLOAD_TIMEOUT_MS)
        try {
            FileLoader.getInstance(account).loadFile(doc, doc, FileLoader.PRIORITY_HIGH, 1)
        } catch (t: Throwable) {
            FileLog.e(t)
            if (completed.compareAndSet(false, true)) {
                AndroidUtilities.cancelRunOnUIThread(timeoutRunnable)
                observers.removeAllObservers()
                onReady(doc, null)
            }
        }
    }

    private fun renderToSmallStickerWebp(account: Int, doc: TLRPC.Document, file: File?): File? {
        var outBmp: Bitmap? = null
        try {
            val canvasBmp = Bitmap.createBitmap(CANVAS_SIZE, CANVAS_SIZE, Bitmap.Config.ARGB_8888)
            outBmp = canvasBmp
            val canvas = Canvas(canvasBmp)
            val srcBmp = if (file != null && file.exists() && file.length() > 0L) {
                decodeEmojiBitmap(account, doc, file)
            } else {
                null
            }

            if (srcBmp != null && srcBmp.width > 0 && srcBmp.height > 0) {
                try {
                    val scale = EMOJI_DRAW_SIZE.toFloat() / max(srcBmp.width, srcBmp.height).toFloat()
                    val drawW = (srcBmp.width * scale).coerceAtLeast(1f)
                    val drawH = (srcBmp.height * scale).coerceAtLeast(1f)
                    val left = (CANVAS_SIZE - drawW) / 2f
                    val top = CANVAS_SIZE - drawH - BOTTOM_MARGIN_PX
                    val dst = RectF(left, top, left + drawW, top + drawH)
                    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
                    canvas.drawBitmap(srcBmp, null, dst, paint)
                } finally {
                    srcBmp.recycle()
                }
            } else {
                val svgThumb = DocumentObject.getSvgThumb(doc, Theme.key_windowBackgroundGray, 1f) ?: return null
                val left = ((CANVAS_SIZE - EMOJI_DRAW_SIZE) / 2f).toInt()
                val top = (CANVAS_SIZE - EMOJI_DRAW_SIZE - BOTTOM_MARGIN_PX).toInt()
                svgThumb.setBounds(left, top, left + EMOJI_DRAW_SIZE, top + EMOJI_DRAW_SIZE)
                svgThumb.draw(canvas)
            }

            val cacheDir = ApplicationLoader.applicationContext?.cacheDir ?: return null
            val outFile = File(cacheDir, "balgram_ce_${doc.id}_${System.nanoTime()}.webp")
            FileOutputStream(outFile).use { fos ->
                val format = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    Bitmap.CompressFormat.WEBP_LOSSLESS
                } else {
                    @Suppress("DEPRECATION")
                    Bitmap.CompressFormat.WEBP
                }
                val quality = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) 100 else 95
                if (!canvasBmp.compress(format, quality, fos)) {
                    outFile.delete()
                    return null
                }
                fos.flush()
            }
            return outFile
        } catch (t: Throwable) {
            FileLog.e(t)
            return null
        } finally {
            outBmp?.recycle()
        }
    }

    private fun decodeEmojiBitmap(account: Int, doc: TLRPC.Document, file: File): Bitmap? {
        val mime = doc.mime_type?.lowercase().orEmpty()
        val path = file.absolutePath
        val lowerPath = path.lowercase()
        return when {
            mime == "application/x-tgsticker" || lowerPath.endsWith(".tgs") -> decodeTgsFrame(path)
            mime == "video/webm" || lowerPath.endsWith(".webm") || MessageObject.isVideoSticker(doc) -> decodeWebmFrame(account, doc, file)
            else -> decodeStaticBitmap(path)
        }
    }

    private fun decodeTgsFrame(path: String): Bitmap? {
        var lottie: RLottieNative? = null
        var bmp: Bitmap? = null
        return try {
            lottie = RLottieNative.createFromFile(path) ?: return null
            val target = Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888)
            bmp = target
            val frameCount = lottie.frameCount
            var rendered = lottie.getFrame(0, target, true)
            if (rendered >= 0 && !hasVisiblePixels(target) && frameCount > 1) {
                val mid = min(frameCount - 1, max(1, frameCount / 3))
                rendered = lottie.getFrame(mid, target, true)
            }
            if (rendered < 0 || !hasVisiblePixels(target)) {
                target.recycle()
                bmp = null
                null
            } else {
                bmp = null
                target
            }
        } catch (t: Throwable) {
            FileLog.e(t)
            bmp?.recycle()
            null
        } finally {
            try {
                lottie?.recycle()
            } catch (_: Throwable) {
            }
        }
    }

    private fun decodeWebmFrame(account: Int, doc: TLRPC.Document, file: File): Bitmap? {
        var afd: AnimatedFileDrawable? = null
        try {
            afd = AnimatedFileDrawable(
                file, true, file.length(), 0, doc, null, null, 0,
                account, false, 256, 256, null
            )
            val frame = afd.getFrameAtTime(0)
            if (frame != null && !frame.isRecycled && frame.width > 0 && frame.height > 0) {
                return frame.copy(Bitmap.Config.ARGB_8888, false)
            }
        } catch (t: Throwable) {
            FileLog.e(t)
        } finally {
            try {
                afd?.recycle()
            } catch (_: Throwable) {
            }
        }

        var retriever: MediaMetadataRetriever? = null
        return try {
            retriever = MediaMetadataRetriever()
            retriever.setDataSource(file.absolutePath)
            val frame = retriever.getFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            if (frame != null && frame.width > 0 && frame.height > 0) {
                if (frame.config != Bitmap.Config.ARGB_8888) {
                    val copy = frame.copy(Bitmap.Config.ARGB_8888, false)
                    frame.recycle()
                    copy
                } else {
                    frame
                }
            } else {
                null
            }
        } catch (t: Throwable) {
            FileLog.e(t)
            null
        } finally {
            try {
                retriever?.release()
            } catch (_: Throwable) {
            }
        }
    }

    private fun decodeStaticBitmap(path: String): Bitmap? {
        return try {
            val opts = BitmapFactory.Options().apply {
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            BitmapFactory.decodeFile(path, opts)
        } catch (t: Throwable) {
            FileLog.e(t)
            null
        }
    }

    private fun hasVisiblePixels(bmp: Bitmap): Boolean {
        val w = bmp.width
        val h = bmp.height
        val stepX = max(1, w / 16)
        val stepY = max(1, h / 16)
        var y = 0
        while (y < h) {
            var x = 0
            while (x < w) {
                if ((bmp.getPixel(x, y) ushr 24) > 16) return true
                x += stepX
            }
            y += stepY
        }
        return false
    }
}
