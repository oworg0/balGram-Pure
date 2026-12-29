package com.balgram.pure.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.graphics.SweepGradient
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.balgram.pure.config.BalgramConfig
import com.balgram.pure.config.BalgramConfig.RoundVideoGlowMode
import com.balgram.pure.config.BalgramConfig.VideoMsgCamera
import com.balgram.pure.i18n.BalgramLocale
import com.balgram.pure.media.BalgramNoiseSuppressionHelper
import com.balgram.pure.media.RoundVideoGlowHelper
import com.balgram.pure.ui.common.BalgramSettingsUi
import com.balgram.pure.ui.theme.PureDrawableFactory
import com.balgram.pure.ui.theme.PureThemePalette
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.R
import org.telegram.ui.ActionBar.ActionBar
import org.telegram.ui.ActionBar.AlertDialog
import org.telegram.ui.ActionBar.BaseFragment
import org.telegram.ui.Components.LayoutHelper

/**
 * "Медиа и камера" settings screen:
 * - Фото (HD, плитка камеры)
 * - Видео (перемотка, качество, PiP, звук, автопауза)
 * - Звук и микрофон (шумоподавление микрофона)
 * - Свечение вокруг кружков (тумблер, пресеты цветов, радуга, HEX и живое превью)
 * - Камера (CameraX, кружки, запоминание, зум)
 */
class MediaCameraSettingsActivity : BaseFragment() {

    private var rootScroll: ScrollView? = null
    private var contentLayout: LinearLayout? = null
    private var videoOptionsExpanded = false
    private var glowPreviewRef: RoundVideoGlowPreviewView? = null

    override fun onResume() {
        super.onResume()
        actionBar?.setTitle(BalgramLocale.tr("Медиа и камера", "Media & Camera"))
        parentActivity?.let { rebuildUi(it) }
    }

    override fun createView(context: Context): View {
        actionBar.setBackButtonImage(R.drawable.ic_ab_back)
        actionBar.setAllowOverlayTitle(true)
        actionBar.setTitle(BalgramLocale.tr("Медиа и камера", "Media & Camera"))
        actionBar.setActionBarMenuOnItemClick(object : ActionBar.ActionBarMenuOnItemClick() {
            override fun onItemClick(id: Int) {
                if (id == -1) finishFragment()
            }
        })

        val (scroll, content) = BalgramSettingsUi.createScrollRoot(context, actionBar, bottomExtraDp = 32)
        rootScroll = scroll
        contentLayout = content
        fragmentView = scroll

        rebuildUi(context)
        return scroll
    }

    private fun countVideoToggles(): Int {
        var c = 0
        if (BalgramConfig.isPreferOriginalQuality()) c++
        if (BalgramConfig.isPipOnSwipe()) c++
        if (BalgramConfig.isUnmuteWithVolume()) c++
        if (BalgramConfig.isVideoAutoPause()) c++
        return c
    }

    private fun rebuildUi(context: Context) {
        val container = contentLayout ?: return
        container.removeAllViews()
        actionBar?.setTitle(BalgramLocale.tr("Медиа и камера", "Media & Camera"))
        BalgramSettingsUi.refreshScaffold(rootScroll, actionBar)

        val accent = BalgramSettingsUi.accentColor()

        // 1. Фото
        container.addView(BalgramSettingsUi.createSectionHeader(context, BalgramLocale.tr("Фото", "Photos"), topDp = 10f))
        val photoCard = BalgramSettingsUi.createCard(context)
        photoCard.addView(
            BalgramSettingsUi.createSwitchRow(
                context = context,
                title = BalgramLocale.tr("Всегда отправлять в HD", "Always send in HD"),
                checked = BalgramConfig.isAlwaysSendHd(),
                showDivider = true
            ) { BalgramConfig.setAlwaysSendHd(it) }
        )
        photoCard.addView(
            BalgramSettingsUi.createSwitchRow(
                context = context,
                title = BalgramLocale.tr("Скрыть плитку камеры", "Hide camera tile"),
                checked = BalgramConfig.isHideCameraTile(),
                showDivider = false
            ) { BalgramConfig.setHideCameraTile(it) }
        )
        BalgramSettingsUi.addCardWithEdges(container, photoCard)

        // 2. Видео
        container.addView(BalgramSettingsUi.createSectionHeader(context, BalgramLocale.tr("Видео", "Video")))
        val videoCard = BalgramSettingsUi.createCard(context)
        videoCard.addView(
            BalgramSettingsUi.createNavRow(
                context = context,
                title = BalgramLocale.tr("Перемотка двойным тапом", "Double-tap seek"),
                value = BalgramLocale.trFmt("%d сек.", "%d sec", BalgramConfig.getDoubleTapSeekSeconds()),
                valueColor = accent,
                showDivider = true
            ) { showDoubleTapSeekDialog(context) }
        )
        var videoCounterRef: TextView? = null
        val (videoGroup, counterTv) = BalgramSettingsUi.createCollapsibleRow(
            context = context,
            title = BalgramLocale.tr("Поведение видео", "Video behavior"),
            counterText = "${countVideoToggles()}/4",
            expandedInitial = videoOptionsExpanded,
            showDivider = false,
            onToggle = { videoOptionsExpanded = it }
        ) { body ->
            body.addView(
                BalgramSettingsUi.createSwitchRow(
                    context = context,
                    title = BalgramLocale.tr("Исходное качество", "Original quality"),
                    checked = BalgramConfig.isPreferOriginalQuality(),
                    showDivider = true
                ) {
                    BalgramConfig.setPreferOriginalQuality(it)
                    videoCounterRef?.text = "${countVideoToggles()}/4"
                }
            )
            body.addView(
                BalgramSettingsUi.createSwitchRow(
                    context = context,
                    title = BalgramLocale.tr("Мини-окно (PiP) свайпом", "Swipe for PiP"),
                    checked = BalgramConfig.isPipOnSwipe(),
                    showDivider = true
                ) {
                    BalgramConfig.setPipOnSwipe(it)
                    videoCounterRef?.text = "${countVideoToggles()}/4"
                }
            )
            body.addView(
                BalgramSettingsUi.createSwitchRow(
                    context = context,
                    title = BalgramLocale.tr("Включать звук кнопками громкости", "Unmute with volume keys"),
                    checked = BalgramConfig.isUnmuteWithVolume(),
                    showDivider = true
                ) {
                    BalgramConfig.setUnmuteWithVolume(it)
                    videoCounterRef?.text = "${countVideoToggles()}/4"
                }
            )
            body.addView(
                BalgramSettingsUi.createSwitchRow(
                    context = context,
                    title = BalgramLocale.tr("Автопауза", "Auto-pause"),
                    subtitle = BalgramLocale.tr("Пауза при выходе из чата", "Pause when leaving a chat"),
                    checked = BalgramConfig.isVideoAutoPause(),
                    showDivider = false
                ) {
                    BalgramConfig.setVideoAutoPause(it)
                    videoCounterRef?.text = "${countVideoToggles()}/4"
                }
            )
        }
        videoCounterRef = counterTv
        videoCard.addView(videoGroup)
        BalgramSettingsUi.addCardWithEdges(container, videoCard)

        // 3. Звук и микрофон
        container.addView(BalgramSettingsUi.createSectionHeader(context, BalgramLocale.tr("Звук и микрофон", "Audio & Microphone")))
        val audioCard = BalgramSettingsUi.createCard(context)
        val nsAvailable = BalgramNoiseSuppressionHelper.isSystemNoiseSuppressorAvailable()
        val nsSubtitle = if (nsAvailable) {
            BalgramLocale.tr(
                "Снижает фоновый шум при записи голосовых, кружков и в звонках",
                "Reduces background noise in voice messages, video notes, and calls"
            )
        } else {
            BalgramLocale.tr(
                "Снижает фоновый шум при записи голосовых, кружков и в звонках (программный режим)",
                "Reduces background noise in voice messages, video notes, and calls (software mode)"
            )
        }
        audioCard.addView(
            BalgramSettingsUi.createSwitchRow(
                context = context,
                title = BalgramLocale.tr("Шумоподавление микрофона", "Microphone noise suppression"),
                subtitle = nsSubtitle,
                checked = BalgramConfig.isNoiseSuppressionEnabled(),
                showDivider = false
            ) { BalgramConfig.setNoiseSuppressionEnabled(it) }
        )
        BalgramSettingsUi.addCardWithEdges(container, audioCard)

        // 4. Свечение вокруг кружков
        container.addView(BalgramSettingsUi.createSectionHeader(context, BalgramLocale.tr("Свечение вокруг кружков", "Round video glow")))
        val glowCard = BalgramSettingsUi.createCard(context)
        val glowEnabled = BalgramConfig.isRoundVideoGlowEnabled()
        val activeMode = BalgramConfig.getRoundVideoGlowColorMode()

        val preview = RoundVideoGlowPreviewView(context).apply {
            glowOn = glowEnabled
            glowMode = activeMode
            customColor = BalgramConfig.getRoundVideoGlowCustomColor()
        }
        glowPreviewRef = preview

        glowCard.addView(
            BalgramSettingsUi.createSwitchRow(
                context = context,
                title = BalgramLocale.tr("Свечение вокруг кружков", "Round video glow"),
                subtitle = BalgramLocale.tr(
                    "Мягкий неоновый ореол в чате и при записи",
                    "Soft neon halo in chats and while recording"
                ),
                checked = glowEnabled,
                showDivider = true
            ) { on ->
                BalgramConfig.setRoundVideoGlowEnabled(on)
                preview.glowOn = on
                preview.invalidate()
                rebuildUi(context)
            }
        )

        val previewBox = FrameLayout(context).apply {
            setPadding(0, AndroidUtilities.dp(10f), 0, AndroidUtilities.dp(6f))
            addView(preview, LayoutHelper.createFrame(116, 116, Gravity.CENTER))
        }
        glowCard.addView(previewBox, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT))

        val swatchScroll = HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            clipToPadding = false
            setPadding(AndroidUtilities.dp(12f), AndroidUtilities.dp(6f), AndroidUtilities.dp(12f), AndroidUtilities.dp(14f))
        }
        val swatchRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        for (mode in RoundVideoGlowMode.values()) {
            swatchRow.addView(createGlowSwatch(context, mode, mode == activeMode))
        }
        swatchScroll.addView(swatchRow, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        glowCard.addView(swatchScroll, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT))
        BalgramSettingsUi.setSectionEnabled(previewBox, glowEnabled)
        BalgramSettingsUi.setSectionEnabled(swatchScroll, glowEnabled)
        BalgramSettingsUi.addCardWithEdges(container, glowCard)

        // 5. Камера
        container.addView(BalgramSettingsUi.createSectionHeader(context, BalgramLocale.tr("Камера", "Camera")))
        val cameraCard = BalgramSettingsUi.createCard(context)
        cameraCard.addView(
            BalgramSettingsUi.createSwitchRow(
                context = context,
                title = BalgramLocale.tr("Использовать CameraX", "Use CameraX"),
                subtitle = BalgramLocale.tr("Улучшенный движок камеры", "Improved camera engine"),
                checked = BalgramConfig.isUseCameraX(),
                showDivider = true
            ) { BalgramConfig.setUseCameraX(it) }
        )
        cameraCard.addView(
            BalgramSettingsUi.createNavRow(
                context = context,
                title = BalgramLocale.tr("Стартовая камера кружков", "Default video note camera"),
                value = BalgramConfig.getVideoMsgCamera().title,
                valueColor = accent,
                showDivider = true
            ) { showVideoMsgCameraDialog(context) }
        )
        cameraCard.addView(
            BalgramSettingsUi.createSwitchRow(
                context = context,
                title = BalgramLocale.tr("Запоминать последнюю камеру", "Remember last camera"),
                checked = BalgramConfig.isRememberLastCamera(),
                showDivider = true
            ) { BalgramConfig.setRememberLastCamera(it) }
        )
        cameraCard.addView(
            BalgramSettingsUi.createSwitchRow(
                context = context,
                title = BalgramLocale.tr("Слайдер зума", "Zoom slider"),
                checked = BalgramConfig.isShowZoomSlider(),
                showDivider = true
            ) { BalgramConfig.setShowZoomSlider(it) }
        )
        cameraCard.addView(
            BalgramSettingsUi.createSwitchRow(
                context = context,
                title = BalgramLocale.tr("Статичный зум", "Static zoom"),
                subtitle = BalgramLocale.tr("Фиксированное приближение при съёмке", "Fixed zoom level while recording"),
                checked = BalgramConfig.isStaticZoom(),
                showDivider = false
            ) { BalgramConfig.setStaticZoom(it) }
        )
        BalgramSettingsUi.addCardWithEdges(container, cameraCard)
    }

    private fun createGlowSwatch(context: Context, mode: RoundVideoGlowMode, selected: Boolean): LinearLayout {
        val textSecondary = BalgramSettingsUi.textSecondary()
        val accent = BalgramSettingsUi.accentColor()
        val wrap = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(AndroidUtilities.dp(6f), AndroidUtilities.dp(4f), AndroidUtilities.dp(6f), AndroidUtilities.dp(4f))
            background = BalgramSettingsUi.createRowRipple()
            setOnClickListener {
                if (mode == RoundVideoGlowMode.CUSTOM) {
                    showCustomHexDialog(context)
                } else {
                    BalgramConfig.setRoundVideoGlowColorMode(mode)
                    if (!BalgramConfig.isRoundVideoGlowEnabled()) {
                        BalgramConfig.setRoundVideoGlowEnabled(true)
                    }
                    rebuildUi(context)
                }
            }
        }

        val ring = FrameLayout(context).apply {
            val ringStroke = if (selected) accent else Color.TRANSPARENT
            background = PureDrawableFactory.createStrokeRoundedRect(Color.TRANSPARENT, ringStroke, if (selected) 2f else 0f, 18f)
            setPadding(AndroidUtilities.dp(3f), AndroidUtilities.dp(3f), AndroidUtilities.dp(3f), AndroidUtilities.dp(3f))
        }
        val dot = object : View(context) {
            private val p = Paint(Paint.ANTI_ALIAS_FLAG)
            private val rainbowColors = intArrayOf(
                0xFFFF4D6D.toInt(), 0xFFFFBE0B.toInt(), 0xFF10B981.toInt(),
                0xFF06B6D4.toInt(), 0xFF6366F1.toInt(), 0xFFEC4899.toInt(), 0xFFFF4D6D.toInt()
            )
            override fun onDraw(canvas: Canvas) {
                val r = Math.min(width, height) * 0.5f
                if (mode == RoundVideoGlowMode.RAINBOW) {
                    p.shader = SweepGradient(width * 0.5f, height * 0.5f, rainbowColors, null)
                } else {
                    p.shader = null
                    p.color = RoundVideoGlowHelper.resolveBaseColor(mode)
                }
                canvas.drawCircle(width * 0.5f, height * 0.5f, r, p)
                if (mode == RoundVideoGlowMode.CUSTOM) {
                    p.shader = null
                    p.color = PureThemePalette.contrastOnColor(RoundVideoGlowHelper.resolveBaseColor(mode))
                    p.textSize = AndroidUtilities.dpf2(11f)
                    p.textAlign = Paint.Align.CENTER
                    p.typeface = AndroidUtilities.bold()
                    val fm = p.fontMetrics
                    canvas.drawText("#", width * 0.5f, height * 0.5f - (fm.ascent + fm.descent) * 0.5f, p)
                }
            }
        }
        ring.addView(dot, LayoutHelper.createFrame(28, 28, Gravity.CENTER))
        wrap.addView(ring, LinearLayout.LayoutParams(AndroidUtilities.dp(36f), AndroidUtilities.dp(36f)))

        val label = TextView(context).apply {
            text = mode.title
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 10.5f)
            setTextColor(if (selected) accent else textSecondary)
            typeface = if (selected) AndroidUtilities.bold() else android.graphics.Typeface.DEFAULT
            maxLines = 1
            gravity = Gravity.CENTER
        }
        wrap.addView(
            label,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = AndroidUtilities.dp(4f)
            }
        )
        return wrap
    }

    private fun showCustomHexDialog(context: Context) {
        val currentHex = PureThemePalette.formatHexColor(BalgramConfig.getRoundVideoGlowCustomColor())
        val input = EditText(context).apply {
            setText(currentHex)
            setSelection(text.length)
            hint = "#22C58B"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            setTextColor(BalgramSettingsUi.textPrimary())
            setHintTextColor(BalgramSettingsUi.textSecondary())
            setSingleLine(true)
        }
        val wrap = FrameLayout(context).apply {
            setPadding(AndroidUtilities.dp(24f), AndroidUtilities.dp(12f), AndroidUtilities.dp(24f), 0)
            addView(input, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT.toFloat()))
        }
        AlertDialog.Builder(context)
            .setTitle(BalgramLocale.tr("Свой цвет свечения (HEX)", "Custom glow color (HEX)"))
            .setView(wrap)
            .setPositiveButton(BalgramLocale.tr("Применить", "Apply")) { _, _ ->
                val parsed = PureThemePalette.parseHexColor(input.text.toString())
                if (parsed == null) {
                    Toast.makeText(
                        context,
                        BalgramLocale.tr("Введите корректный HEX, например #10B981", "Enter a valid HEX color, e.g. #10B981"),
                        Toast.LENGTH_SHORT
                    ).show()
                } else {
                    BalgramConfig.setRoundVideoGlowCustomColor(parsed)
                    BalgramConfig.setRoundVideoGlowColorMode(RoundVideoGlowMode.CUSTOM)
                    if (!BalgramConfig.isRoundVideoGlowEnabled()) {
                        BalgramConfig.setRoundVideoGlowEnabled(true)
                    }
                    rebuildUi(context)
                }
            }
            .setNegativeButton(BalgramLocale.tr("Отмена", "Cancel"), null)
            .show()
    }

    private class RoundVideoGlowPreviewView(context: Context) : View(context) {
        var glowOn: Boolean = false
        var glowMode: RoundVideoGlowMode = RoundVideoGlowMode.ACCENT
        var customColor: Int = BalgramConfig.DEFAULT_ROUND_VIDEO_GLOW_CUSTOM_COLOR

        private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
        private val pillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x66000000 }
        private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = AndroidUtilities.dpf2(9.5f)
            typeface = AndroidUtilities.bold()
            textAlign = Paint.Align.CENTER
        }
        private val playPath = Path()

        override fun onDraw(canvas: Canvas) {
            val cx = width * 0.5f
            val cy = height * 0.5f
            val radius = AndroidUtilities.dpf2(40f)

            if (glowOn) {
                RoundVideoGlowHelper.drawGlow(
                    canvas = canvas,
                    cx = cx,
                    cy = cy,
                    innerRadiusPx = radius,
                    alphaFactor = 1f,
                    hostView = this,
                    forceShow = true,
                    overrideMode = glowMode,
                    overrideCustomColor = customColor
                )
            }

            bgPaint.shader = LinearGradient(
                cx - radius, cy - radius, cx + radius, cy + radius,
                0xFF1F2937.toInt(), 0xFF0F172A.toInt(),
                Shader.TileMode.CLAMP
            )
            canvas.drawCircle(cx, cy, radius, bgPaint)

            val s = AndroidUtilities.dpf2(10f)
            playPath.rewind()
            playPath.moveTo(cx - s * 0.45f, cy - s * 0.72f)
            playPath.lineTo(cx + s * 0.78f, cy)
            playPath.lineTo(cx - s * 0.45f, cy + s * 0.72f)
            playPath.close()
            canvas.drawPath(playPath, iconPaint)

            val pw = AndroidUtilities.dpf2(30f)
            val ph = AndroidUtilities.dpf2(14f)
            val px = cx - pw * 0.5f
            val py = cy + radius - ph - AndroidUtilities.dpf2(5f)
            canvas.drawRoundRect(px, py, px + pw, py + ph, ph * 0.5f, ph * 0.5f, pillPaint)
            val fm = textPaint.fontMetrics
            canvas.drawText("0:12", cx, py + ph * 0.5f - (fm.ascent + fm.descent) * 0.5f, textPaint)
        }
    }

    private fun showVideoMsgCameraDialog(context: Context) {
        val items = VideoMsgCamera.values()
        val labels = items.map { it.title }.toTypedArray()
        val currentIdx = items.indexOf(BalgramConfig.getVideoMsgCamera()).coerceAtLeast(0)
        BalgramSettingsUi.showSingleChoiceDialog(
            context,
            BalgramLocale.tr("Камера в кружках", "Video message camera"),
            labels,
            currentIdx
        ) { which ->
            BalgramConfig.setVideoMsgCamera(items[which])
            rebuildUi(context)
        }
    }

    private fun showDoubleTapSeekDialog(context: Context) {
        val values = intArrayOf(5, 10, 15)
        val labels = Array(values.size) { BalgramLocale.trFmt("%d сек.", "%d sec", values[it]) }
        val currentIdx = values.indexOf(BalgramConfig.getDoubleTapSeekSeconds()).coerceAtLeast(1)
        BalgramSettingsUi.showSingleChoiceDialog(
            context,
            BalgramLocale.tr("Перемотка двойным тапом", "Double-tap seek"),
            labels,
            currentIdx
        ) { which ->
            BalgramConfig.setDoubleTapSeekSeconds(values[which])
            rebuildUi(context)
        }
    }
}
