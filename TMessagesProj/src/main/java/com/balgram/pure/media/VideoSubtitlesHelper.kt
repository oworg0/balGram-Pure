@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.balgram.pure.media

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.net.Uri
import android.provider.OpenableColumns
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.TrackGroup
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.text.CueGroup
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorsFactory
import androidx.media3.extractor.text.DefaultSubtitleParserFactory
import androidx.media3.extractor.text.SubtitleExtractor
import com.balgram.pure.i18n.BalgramLocale
import com.balgram.pure.security.BalgramRedactor
import com.balgram.pure.ui.common.BalgramSettingsUi
import com.balgram.pure.ui.theme.PureDrawableFactory
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.FileLog
import org.telegram.messenger.R
import org.telegram.ui.ActionBar.AlertDialog
import org.telegram.ui.Components.VideoPlayer
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.concurrent.Executors

/**
 * Built-in ExoPlayer subtitle track selector, local subtitle loader (.srt / .vtt / .ass / .ssa),
 * and lightweight CueGroup overlay renderer for PhotoViewer / VideoPlayer (no media3-ui dependency).
 */
object VideoSubtitlesHelper {
    private val URI_OR_PATH_REGEX = Regex("""(?:content|file)://[^\s:;,)'"]+|(?:/[^\s:;,)'"]+)+""")

    private fun logError(t: Throwable) {
        val safeMsg = BalgramRedactor.redactExceptionText(t.message).replace(URI_OR_PATH_REGEX, "[PATH]")
        FileLog.e("VideoSubtitlesHelper: ${t.javaClass.simpleName}: $safeMsg")
    }

    const val REQ_CODE_PICK_SUBTITLE = 49217
    private const val SUBTITLE_CACHE_DIR = "subtitles_cache"
    private const val MAX_SUBTITLE_BYTES = 10L * 1024 * 1024 // 10 MB safety limit
    private const val MAX_CACHED_FILES = 20

    private val ioExecutor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "balgram-subtitles-io").apply { isDaemon = true }
    }

    data class SubtitleTrackOption(
        val id: String,
        val label: String,
        val sublabel: String?,
        val trackGroup: TrackGroup,
        val trackIndex: Int,
        val selected: Boolean
    )

    data class LoadedSubtitle(
        val uri: Uri,
        val mimeType: String,
        val language: String,
        val displayName: String
    )

    /**
     * Lightweight subtitle overlay rendered directly over the video inside PhotoViewer.
     */
    class SubtitleOverlayView(context: Context) : View(context) {
        private val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = AndroidUtilities.dpf2(16.5f)
            setShadowLayer(AndroidUtilities.dpf2(1.5f), 0f, AndroidUtilities.dpf2(1f), 0xCC000000.toInt())
        }
        private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xB8000000.toInt()
        }
        private val pillRect = RectF()
        private var cues: List<CharSequence> = emptyList()
        private var bottomAnchorProvider: (() -> Float)? = null

        init {
            isClickable = false
            isFocusable = false
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
            setWillNotDraw(false)
        }

        fun setBottomAnchorProvider(provider: (() -> Float)?) {
            bottomAnchorProvider = provider
        }

        fun setCueGroup(cueGroup: CueGroup?) {
            val next = ArrayList<CharSequence>()
            if (cueGroup != null) {
                for (cue in cueGroup.cues) {
                    val t = cue.text
                    if (t != null && t.isNotEmpty()) {
                        next.add(t)
                    }
                }
            }
            cues = next
            visibility = if (next.isEmpty()) GONE else VISIBLE
            invalidate()
        }

        fun clear() {
            cues = emptyList()
            visibility = GONE
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val items = cues
            if (items.isEmpty() || width <= 0 || height <= 0) return

            val horizMargin = AndroidUtilities.dp(24f)
            val padH = AndroidUtilities.dp(12f)
            val padV = AndroidUtilities.dp(5f)
            val radius = AndroidUtilities.dpf2(8f)
            val maxTextWidth = (width - horizMargin * 2 - padH * 2).coerceAtLeast(AndroidUtilities.dp(120f))

            val layouts = ArrayList<StaticLayout>(items.size)
            var totalH = 0f
            val gap = AndroidUtilities.dp(6f)
            for (text in items) {
                val sl = StaticLayout.Builder.obtain(text, 0, text.length, textPaint, maxTextWidth)
                    .setAlignment(Layout.Alignment.ALIGN_CENTER)
                    .setLineSpacing(AndroidUtilities.dpf2(1.5f), 1f)
                    .setIncludePad(false)
                    .build()
                layouts.add(sl)
                totalH += sl.height + padV * 2 + gap
            }
            if (layouts.isNotEmpty()) totalH -= gap

            val defaultBottom = height - AndroidUtilities.dp(28f).toFloat()
            val anchorY = bottomAnchorProvider?.invoke()?.takeIf { it > 0f } ?: defaultBottom
            var y = (anchorY - AndroidUtilities.dp(12f) - totalH).coerceAtLeast(AndroidUtilities.dp(48f).toFloat())

            for (sl in layouts) {
                var maxLineW = 0f
                for (i in 0 until sl.lineCount) {
                    val lw = sl.getLineWidth(i)
                    if (lw > maxLineW) maxLineW = lw
                }
                val boxW = (maxLineW + padH * 2).coerceAtMost((width - horizMargin * 2).toFloat())
                val boxH = sl.height + padV * 2
                val left = (width - boxW) / 2f
                pillRect.set(left, y, left + boxW, y + boxH)
                canvas.drawRoundRect(pillRect, radius, radius, bgPaint)

                canvas.save()
                val textLeft = (width - sl.width) / 2f
                canvas.translate(textLeft, y + padV)
                sl.draw(canvas)
                canvas.restore()
                y += boxH + gap
            }
        }
    }

    @JvmStatic
    fun getTrackOptions(videoPlayer: VideoPlayer?): List<SubtitleTrackOption> {
        val exo = videoPlayer?.player ?: return emptyList()
        val tracks: Tracks = try {
            exo.currentTracks
        } catch (_: Throwable) {
            return emptyList()
        }
        val result = ArrayList<SubtitleTrackOption>()
        var autoIdx = 1
        for (group in tracks.groups) {
            if (group.type != C.TRACK_TYPE_TEXT) continue
            val mediaGroup = group.mediaTrackGroup
            for (i in 0 until mediaGroup.length) {
                if (!group.isTrackSupported(i, true)) continue
                val fmt = mediaGroup.getFormat(i)
                val label = formatTrackLabel(fmt, autoIdx++)
                val sub = formatTrackBadge(fmt)
                result.add(
                    SubtitleTrackOption(
                        id = fmt.id ?: "${group.hashCode()}_$i",
                        label = label,
                        sublabel = sub,
                        trackGroup = mediaGroup,
                        trackIndex = i,
                        selected = group.isTrackSelected(i)
                    )
                )
            }
        }
        return result
    }

    @JvmStatic
    fun getActiveSubtitleSummary(videoPlayer: VideoPlayer?, externalLabel: String?): String {
        val exo = videoPlayer?.player ?: return BalgramLocale.tr("Выкл.", "Off")
        val disabled = try {
            exo.trackSelectionParameters.disabledTrackTypes.contains(C.TRACK_TYPE_TEXT)
        } catch (_: Throwable) {
            false
        }
        if (disabled) return BalgramLocale.tr("Выкл.", "Off")
        val selected = getTrackOptions(videoPlayer).firstOrNull { it.selected }
        if (selected != null) return selected.label
        if (!externalLabel.isNullOrBlank()) return externalLabel
        return BalgramLocale.tr("Выкл.", "Off")
    }

    @JvmStatic
    fun selectTrack(videoPlayer: VideoPlayer?, option: SubtitleTrackOption) {
        val selector = videoPlayer?.trackSelector ?: return
        val params = selector.parameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
            .clearOverridesOfType(C.TRACK_TYPE_TEXT)
            .setOverrideForType(TrackSelectionOverride(option.trackGroup, option.trackIndex))
            .build()
        selector.setParameters(params)
    }

    @JvmStatic
    fun disableSubtitles(videoPlayer: VideoPlayer?, overlayView: SubtitleOverlayView?) {
        val selector = videoPlayer?.trackSelector ?: return
        val params = selector.parameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
            .clearOverridesOfType(C.TRACK_TYPE_TEXT)
            .build()
        selector.setParameters(params)
        overlayView?.clear()
    }

    @JvmStatic
    fun buildOpenSubtitleIntent(): Intent {
        return Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            putExtra(
                Intent.EXTRA_MIME_TYPES,
                arrayOf(
                    "application/x-subrip",
                    "text/vtt",
                    "text/x-ssa",
                    "text/x-ass",
                    "text/plain",
                    "application/octet-stream"
                )
            )
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    @JvmStatic
    fun handleActivityResult(
        context: Context,
        requestCode: Int,
        resultCode: Int,
        data: Intent?,
        videoPlayer: VideoPlayer?,
        onAttached: (String) -> Unit
    ): Boolean {
        if (requestCode != REQ_CODE_PICK_SUBTITLE) return false
        if (resultCode != Activity.RESULT_OK || data?.data == null) return true
        val pickedUri = data.data ?: return true
        if (videoPlayer == null || videoPlayer.player == null) return true

        val appCtx = context.applicationContext
        ioExecutor.execute {
            val loaded = copySubtitleToCache(appCtx, pickedUri)
            AndroidUtilities.runOnUIThread {
                if (loaded == null) {
                    Toast.makeText(
                        context,
                        BalgramLocale.tr(
                            "Не удалось прочитать файл субтитров (.srt, .vtt, .ass/.ssa)",
                            "Failed to read subtitle file (.srt, .vtt, .ass/.ssa)"
                        ),
                        Toast.LENGTH_SHORT
                    ).show()
                    return@runOnUIThread
                }
                val ok = attachExternalSubtitleToPlayer(appCtx, videoPlayer, loaded)
                if (ok) {
                    onAttached(loaded.displayName)
                    Toast.makeText(
                        context,
                        BalgramLocale.trFmt(
                            "Субтитры подключены: %s",
                            "Subtitles loaded: %s",
                            loaded.displayName
                        ),
                        Toast.LENGTH_SHORT
                    ).show()
                } else {
                    Toast.makeText(
                        context,
                        BalgramLocale.tr(
                            "Не удалось подключить субтитры к этому видео",
                            "Could not attach subtitles to this video"
                        ),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }
        return true
    }

    private fun copySubtitleToCache(context: Context, uri: Uri): LoadedSubtitle? {
        return try {
            val cr = context.contentResolver
            val displayName = resolveDisplayName(context, uri) ?: "subtitles.srt"
            val lowerName = displayName.lowercase(Locale.ROOT)
            val extFromName = when {
                lowerName.endsWith(".vtt") -> "vtt"
                lowerName.endsWith(".ass") -> "ass"
                lowerName.endsWith(".ssa") -> "ssa"
                lowerName.endsWith(".srt") -> "srt"
                else -> ""
            }

            val dir = File(context.cacheDir, SUBTITLE_CACHE_DIR).apply {
                if (!exists()) mkdirs()
            }
            val safeName = "sub_${System.currentTimeMillis()}.${extFromName.ifEmpty { "srt" }}"
            val target = File(dir, safeName)

            val input = cr.openInputStream(uri) ?: return null
            var total = 0L
            val headBytes = ByteArray(512)
            var headLen = 0
            input.use { ins ->
                FileOutputStream(target).use { out ->
                    val buf = ByteArray(8192)
                    while (true) {
                        val n = ins.read(buf)
                        if (n <= 0) break
                        if (headLen < headBytes.size) {
                            val toCopy = minOf(n, headBytes.size - headLen)
                            System.arraycopy(buf, 0, headBytes, headLen, toCopy)
                            headLen += toCopy
                        }
                        total += n
                        if (total > MAX_SUBTITLE_BYTES) {
                            target.delete()
                            return null
                        }
                        out.write(buf, 0, n)
                    }
                }
            }
            if (total == 0L) {
                target.delete()
                return null
            }

            val mime = resolveMimeType(extFromName, String(headBytes, 0, headLen, Charsets.UTF_8))
            pruneCacheDir(dir)

            LoadedSubtitle(
                uri = Uri.fromFile(target),
                mimeType = mime,
                language = "ext",
                displayName = displayName
            )
        } catch (t: Throwable) {
            logError(t)
            null
        }
    }

    private fun resolveDisplayName(context: Context, uri: Uri): String? {
        return try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0)?.takeIf { it.isNotBlank() } else null
            }
        } catch (_: Throwable) {
            uri.lastPathSegment
        }
    }

    private fun resolveMimeType(ext: String, head: String): String {
        return when (ext) {
            "vtt" -> MimeTypes.TEXT_VTT
            "ass", "ssa" -> MimeTypes.TEXT_SSA
            "srt" -> MimeTypes.APPLICATION_SUBRIP
            else -> {
                val cleaned = head.removePrefix("\uFEFF").trimStart()
                when {
                    cleaned.startsWith("WEBVTT", ignoreCase = true) -> MimeTypes.TEXT_VTT
                    cleaned.startsWith("[Script Info]", ignoreCase = true) -> MimeTypes.TEXT_SSA
                    cleaned.contains("-->") -> MimeTypes.APPLICATION_SUBRIP
                    else -> MimeTypes.APPLICATION_SUBRIP
                }
            }
        }
    }

    private fun pruneCacheDir(dir: File) {
        val files = dir.listFiles { f -> f.isFile } ?: return
        if (files.size <= MAX_CACHED_FILES) return
        files.sortBy { it.lastModified() }
        for (i in 0 until files.size - MAX_CACHED_FILES) {
            files[i].delete()
        }
    }

    private fun attachExternalSubtitleToPlayer(
        context: Context,
        videoPlayer: VideoPlayer,
        subtitle: LoadedSubtitle
    ): Boolean {
        return try {
            val baseSource = videoPlayer.baseMediaSource ?: return false
            val parserFactory = DefaultSubtitleParserFactory()
            val subFormat = Format.Builder()
                .setSampleMimeType(subtitle.mimeType)
                .setLanguage(subtitle.language)
                .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
                .setLabel(subtitle.displayName)
                .setId("balgram_ext_sub_${System.currentTimeMillis()}")
                .build()
            if (!parserFactory.supportsFormat(subFormat)) {
                return false
            }
            val extractorsFactory = ExtractorsFactory {
                arrayOf<Extractor>(
                    SubtitleExtractor(parserFactory.create(subFormat), subFormat)
                )
            }
            val dataSourceFactory = DefaultDataSource.Factory(context)
            val subItem = MediaItem.Builder()
                .setUri(subtitle.uri)
                .setSubtitleConfigurations(
                    listOf(
                        MediaItem.SubtitleConfiguration.Builder(subtitle.uri)
                            .setMimeType(subtitle.mimeType)
                            .setLanguage(subtitle.language)
                            .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
                            .setLabel(subtitle.displayName)
                            .build()
                    )
                )
                .build()
            val subSource = ProgressiveMediaSource.Factory(dataSourceFactory, extractorsFactory)
                .createMediaSource(subItem)

            videoPlayer.attachExternalSubtitleSource(subSource, subtitle.language, subtitle.displayName, baseSource)
            true
        } catch (t: Throwable) {
            logError(t)
            false
        }
    }

    private fun formatTrackLabel(fmt: Format, index: Int): String {
        val rawLabel = fmt.label?.trim().orEmpty()
        if (rawLabel.isNotEmpty()) return rawLabel
        val langCode = fmt.language?.trim().orEmpty()
        if (langCode.isNotEmpty() && !langCode.equals("und", ignoreCase = true) && !langCode.equals("ext", ignoreCase = true)) {
            val locale = Locale.forLanguageTag(langCode.replace('_', '-'))
            val display = locale.getDisplayLanguage(Locale.getDefault())
            if (display.isNotBlank() && !display.equals(langCode, ignoreCase = true)) {
                return display.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.getDefault()) else it.toString() }
            }
            return langCode.uppercase(Locale.ROOT)
        }
        return BalgramLocale.trFmt("Дорожка %d", "Track %d", index)
    }

    private fun formatTrackBadge(fmt: Format): String? {
        val mime = fmt.sampleMimeType.orEmpty().lowercase(Locale.ROOT)
        val codecs = fmt.codecs.orEmpty().lowercase(Locale.ROOT)
        val combined = "$mime $codecs"
        return when {
            combined.contains("subrip") -> "SRT"
            combined.contains("vtt") -> "VTT"
            combined.contains("ssa") || combined.contains("ass") -> "ASS/SSA"
            combined.contains("tx3g") -> "TX3G"
            combined.contains("ttml") -> "TTML"
            combined.contains("cea") -> "CC"
            else -> null
        }
    }

    @JvmStatic
    fun showSubtitlesMenuDialog(
        activity: Activity?,
        videoPlayer: VideoPlayer?,
        overlayView: SubtitleOverlayView?,
        onPickFile: () -> Unit,
        onChanged: () -> Unit
    ) {
        if (activity == null) return
        val tracks = getTrackOptions(videoPlayer)
        val textDisabled = try {
            videoPlayer?.player?.trackSelectionParameters?.disabledTrackTypes?.contains(C.TRACK_TYPE_TEXT) == true
        } catch (_: Throwable) {
            false
        }
        val anyTrackSelected = !textDisabled && tracks.any { it.selected }
        val accent = BalgramSettingsUi.accentColor()

        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xFF222222.toInt())
            setPadding(0, AndroidUtilities.dp(8f), 0, AndroidUtilities.dp(8f))
        }

        val scroll = ScrollView(activity).apply {
            isVerticalScrollBarEnabled = false
        }
        val list = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(list)

        var dialogRef: AlertDialog? = null

        fun addOptionRow(title: String, subtitle: String?, checked: Boolean, iconRes: Int = 0, onClick: () -> Unit) {
            val row = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = AndroidUtilities.dp(48f)
                setPadding(AndroidUtilities.dp(16f), AndroidUtilities.dp(8f), AndroidUtilities.dp(16f), AndroidUtilities.dp(8f))
                background = PureDrawableFactory.createRoundedRipple(Color.TRANSPARENT, 0x1AFFFFFF, 0f)
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    dialogRef?.dismiss()
                    onClick()
                }
            }
            if (iconRes != 0) {
                row.addView(
                    ImageView(activity).apply {
                        setImageResource(iconRes)
                        setColorFilter(Color.WHITE)
                        scaleType = ImageView.ScaleType.CENTER_INSIDE
                    },
                    LinearLayout.LayoutParams(AndroidUtilities.dp(22f), AndroidUtilities.dp(22f)).apply {
                        rightMargin = AndroidUtilities.dp(14f)
                    }
                )
            }
            val textCol = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
            textCol.addView(TextView(activity).apply {
                text = title
                setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15.5f)
                setTextColor(Color.WHITE)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            })
            if (!subtitle.isNullOrBlank()) {
                textCol.addView(TextView(activity).apply {
                    text = subtitle
                    setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12.5f)
                    setTextColor(0x99FFFFFF.toInt())
                    maxLines = 1
                })
            }
            row.addView(textCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            if (checked) {
                row.addView(
                    ImageView(activity).apply {
                        setImageResource(R.drawable.ic_ab_done)
                        setColorFilter(accent)
                    },
                    LinearLayout.LayoutParams(AndroidUtilities.dp(22f), AndroidUtilities.dp(22f)).apply {
                        leftMargin = AndroidUtilities.dp(10f)
                    }
                )
            }
            list.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }

        // Off option
        addOptionRow(
            title = BalgramLocale.tr("Выключить", "Off"),
            subtitle = null,
            checked = !anyTrackSelected
        ) {
            disableSubtitles(videoPlayer, overlayView)
            onChanged()
        }

        // Built-in & loaded text tracks
        if (tracks.isNotEmpty()) {
            list.addView(View(activity).apply { setBackgroundColor(0x18FFFFFF) },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, AndroidUtilities.dp(1f)).apply {
                    topMargin = AndroidUtilities.dp(4f)
                    bottomMargin = AndroidUtilities.dp(4f)
                }
            )
            tracks.forEach { track ->
                addOptionRow(
                    title = track.label,
                    subtitle = track.sublabel,
                    checked = !textDisabled && track.selected
                ) {
                    selectTrack(videoPlayer, track)
                    onChanged()
                }
            }
        } else {
            list.addView(TextView(activity).apply {
                text = BalgramLocale.tr("Встроенных субтитров нет", "No embedded subtitle tracks")
                setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13f)
                setTextColor(0x80FFFFFF.toInt())
                setPadding(AndroidUtilities.dp(16f), AndroidUtilities.dp(6f), AndroidUtilities.dp(16f), AndroidUtilities.dp(6f))
            })
        }

        // Divider + Load from file
        list.addView(View(activity).apply { setBackgroundColor(0x18FFFFFF) },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, AndroidUtilities.dp(1f)).apply {
                topMargin = AndroidUtilities.dp(6f)
                bottomMargin = AndroidUtilities.dp(6f)
            }
        )
        addOptionRow(
            title = BalgramLocale.tr("Загрузить субтитры из файла…", "Load subtitles from file…"),
            subtitle = ".srt, .vtt, .ass / .ssa",
            checked = false,
            iconRes = R.drawable.msg_openin
        ) {
            onPickFile()
        }

        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        val builder = AlertDialog.Builder(activity)
            .setTitle(BalgramLocale.tr("Субтитры (CC)", "Subtitles (CC)"))
            .setView(root)
            .setNegativeButton(BalgramLocale.tr("Закрыть", "Close"), null)
        val dialog = builder.create()
        dialogRef = dialog
        dialog.show()
        try {
            dialog.window?.decorView?.background?.let {
                dialog.setBackgroundColor(0xFF222222.toInt())
            }
        } catch (_: Throwable) {
        }
    }
}
