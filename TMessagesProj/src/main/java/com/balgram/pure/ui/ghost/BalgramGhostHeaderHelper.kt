package com.balgram.pure.ui.ghost

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.drawable.Drawable
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.DynamicDrawableSpan
import android.util.TypedValue
import android.view.Gravity
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import com.balgram.pure.config.BalgramConfig
import com.balgram.pure.i18n.BalgramLocale
import com.balgram.pure.ui.AyuGramSettingsActivity
import com.balgram.pure.ui.common.BalgramSettingsUi
import com.balgram.pure.ui.theme.PureDrawableFactory
import com.balgram.pure.ui.theme.PureGraphicsHelper
import com.balgram.pure.ui.theme.PureThemeManager
import com.balgram.pure.ui.theme.PureThemePalette
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.LocaleController
import org.telegram.messenger.R
import org.telegram.ui.ActionBar.ActionBar
import org.telegram.ui.ActionBar.BaseFragment
import org.telegram.ui.ActionBar.BottomSheet
import org.telegram.ui.ActionBar.Theme

/**
 * Displays a compact accent-tinted Ghost Mode vector icon next to the DialogsActivity header title
 * (works seamlessly across Classic, Old Classic, and Minimal Pill with zero button overlap and
 * preserved centering), plus a quick status / toggle bottom sheet on tap.
 */
object BalgramGhostHeaderHelper {

    @JvmStatic
    fun shouldRefreshForKey(key: String?): Boolean {
        return key == BalgramConfig.KEY_AYU_GHOST_ENABLED ||
            key == BalgramConfig.KEY_PRIVACY_SUBSYSTEM_DISABLED ||
            key == BalgramConfig.KEY_PRIVACY_ENGINE_ENABLED ||
            key == BalgramConfig.KEY_DIALOGS_HEADER_TITLE ||
            key == BalgramConfig.KEY_ACCENT_COLOR ||
            key == BalgramConfig.KEY_PURE_THEME_MODE ||
            key == BalgramConfig.KEY_DESIGN_STYLE
    }

    @JvmStatic
    fun handleConfigChange(
        key: String?,
        onUpdateHeaderTitle: Runnable,
        onUpdatePillStack: Runnable,
        onApplyPureStyle: Runnable,
        onUpdateExtraThemeColors: Runnable,
        onCheckHeaderItems: Runnable
    ) {
        if (shouldRefreshForKey(key)) {
            AndroidUtilities.runOnUIThread(onUpdateHeaderTitle)
        }
        if (BalgramConfig.KEY_PILL_STACK_PLACEMENT == key ||
            BalgramConfig.KEY_HIDE_SEARCH_BAR == key ||
            BalgramConfig.KEY_DESIGN_STYLE == key
        ) {
            AndroidUtilities.runOnUIThread {
                onUpdatePillStack.run()
                if (BalgramConfig.KEY_DESIGN_STYLE == key) {
                    onApplyPureStyle.run()
                    onUpdateExtraThemeColors.run()
                }
            }
        }
        if (BalgramConfig.KEY_DIALOGS_MENU_ORDER == key) {
            AndroidUtilities.runOnUIThread(onCheckHeaderItems)
        }
    }

    @JvmStatic
    fun resolveGhostTint(): Int {
        val headerBg = Theme.getColor(Theme.key_actionBarDefault)
        val titleColor = Theme.getColor(Theme.key_actionBarDefaultTitle)
        val accent = PureThemeManager.getEffectiveAccentColor()
        val contrast = ColorUtils.calculateContrast(accent, headerBg)
        return if (contrast >= 3.0) accent else titleColor
    }

    @JvmStatic
    fun applyDialogsTitle(
        context: Context?,
        actionBar: ActionBar?,
        currentAccount: Int,
        stockLogoDrawable: Drawable?,
        statusDrawable: Drawable?
    ) {
        if (context == null || actionBar == null) return
        val customTitle = PureGraphicsHelper.resolveDialogsHeaderTitle(currentAccount)
        val baseTitle: CharSequence = if (customTitle != null) {
            customTitle
        } else if (stockLogoDrawable != null) {
            val ssb = SpannableStringBuilder(LocaleController.getString(R.string.AppName))
            ssb.setSpan(android.text.style.ImageSpan(stockLogoDrawable), 0, ssb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            ssb
        } else {
            LocaleController.getString(R.string.AppName)
        }

        if (!BalgramConfig.isInitialized() || BalgramConfig.isPrivacySubsystemDisabled() || !BalgramConfig.isAyuGhostEnabled()) {
            actionBar.setTitle(baseTitle, statusDrawable)
            return
        }

        val ghostDrawable = ContextCompat.getDrawable(context, R.drawable.ic_balgram_ghost)?.mutate()
        if (ghostDrawable == null) {
            actionBar.setTitle(baseTitle, statusDrawable)
            return
        }
        val sizePx = AndroidUtilities.dp(17f)
        ghostDrawable.setBounds(0, 0, sizePx, sizePx)
        ghostDrawable.colorFilter = PorterDuffColorFilter(resolveGhostTint(), PorterDuff.Mode.SRC_IN)

        val ssb = SpannableStringBuilder(baseTitle)
        ssb.append("  ")
        val start = ssb.length
        ssb.append("g")
        ssb.setSpan(CenteredDrawableSpan(ghostDrawable), start, ssb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        actionBar.setTitle(ssb, statusDrawable)
    }

    @JvmStatic
    fun onTitleClicked(
        fragment: BaseFragment?,
        onScrollToTop: Runnable,
        onGhostChanged: Runnable
    ): Boolean {
        if (fragment == null || !BalgramConfig.isInitialized() || BalgramConfig.isPrivacySubsystemDisabled() || !BalgramConfig.isAyuGhostEnabled()) {
            return false
        }
        val context = fragment.parentActivity ?: return false
        showGhostStatusSheet(context, fragment, onScrollToTop, onGhostChanged)
        return true
    }

    private fun showGhostStatusSheet(
        context: Context,
        fragment: BaseFragment,
        onScrollToTop: Runnable,
        onGhostChanged: Runnable
    ) {
        val accent = BalgramSettingsUi.accentColor()
        val success = BalgramSettingsUi.successColor()
        val cardBg = BalgramSettingsUi.cardBackgroundColor()
        val textPrimary = BalgramSettingsUi.textPrimary()
        val textSecondary = BalgramSettingsUi.textSecondary()

        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(cardBg)
            setPadding(
                AndroidUtilities.dp(20f),
                AndroidUtilities.dp(20f),
                AndroidUtilities.dp(20f),
                AndroidUtilities.dp(18f)
            )
        }

        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val iconCircle = FrameLayout(context).apply {
            background = PureDrawableFactory.createCircle(
                PureThemePalette.withAlpha(accent, if (BalgramSettingsUi.isDark()) 0x26 else 0x16)
            )
            addView(ImageView(context).apply {
                setImageResource(R.drawable.ic_balgram_ghost)
                colorFilter = PorterDuffColorFilter(accent, PorterDuff.Mode.SRC_IN)
                scaleType = ImageView.ScaleType.CENTER_INSIDE
            }, FrameLayout.LayoutParams(AndroidUtilities.dp(22f), AndroidUtilities.dp(22f), Gravity.CENTER))
        }
        header.addView(iconCircle, LinearLayout.LayoutParams(AndroidUtilities.dp(44f), AndroidUtilities.dp(44f)).apply {
            rightMargin = AndroidUtilities.dp(14f)
        })

        val titleCol = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        titleCol.addView(TextView(context).apply {
            text = BalgramLocale.tr("Режим призрака", "Ghost mode")
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 18f)
            typeface = AndroidUtilities.bold()
            setTextColor(textPrimary)
        })
        titleCol.addView(TextView(context).apply {
            text = buildActiveFlagsSummary()
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13f)
            setTextColor(textSecondary)
            maxLines = 2
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = AndroidUtilities.dp(2f)
        })
        header.addView(titleCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        header.addView(
            BalgramSettingsUi.createTag(
                context = context,
                text = BalgramLocale.tr("Вкл.", "On"),
                bgColor = PureThemePalette.withAlpha(success, if (BalgramSettingsUi.isDark()) 0x2A else 0x1A),
                textColor = success
            )
        )
        root.addView(header, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        val sheet = BottomSheet.Builder(context).setCustomView(root).create()

        val disableBtn = BalgramSettingsUi.createPrimaryButton(
            context = context,
            label = BalgramLocale.tr("Выключить режим призрака", "Turn off ghost mode"),
            bgColor = accent,
            fgColor = BalgramSettingsUi.onAccentColor(accent)
        ) {
            BalgramConfig.setAyuGhostEnabled(false)
            com.balgram.pure.data.ayu.AyuGhostManager.onGhostModeStateChanged(false)
            onGhostChanged.run()
            sheet.dismiss()
            Toast.makeText(
                context,
                BalgramLocale.tr("Режим призрака выключен", "Ghost mode disabled"),
                Toast.LENGTH_SHORT
            ).show()
        }
        root.addView(disableBtn, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = AndroidUtilities.dp(18f)
        })

        val actionsRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        actionsRow.addView(
            BalgramSettingsUi.createSecondaryButton(context, BalgramLocale.tr("Настроить", "Configure"), accent) {
                sheet.dismiss()
                fragment.presentFragment(AyuGramSettingsActivity())
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                rightMargin = AndroidUtilities.dp(8f)
            }
        )
        actionsRow.addView(
            BalgramSettingsUi.createSecondaryButton(context, BalgramLocale.tr("Наверх", "Scroll up"), textSecondary) {
                sheet.dismiss()
                onScrollToTop.run()
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        root.addView(actionsRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = AndroidUtilities.dp(8f)
        })

        fragment.showDialog(sheet)
    }

    private fun buildActiveFlagsSummary(): String {
        val parts = ArrayList<String>(4)
        if (BalgramConfig.isAyuGhostDontReadMessages()) parts.add(BalgramLocale.tr("без прочтения", "no read"))
        if (BalgramConfig.isAyuGhostDontSendTyping()) parts.add(BalgramLocale.tr("без набора", "no typing"))
        if (BalgramConfig.isAyuGhostDontSendOnline()) parts.add(BalgramLocale.tr("скрыт онлайн", "hide online"))
        if (BalgramConfig.isAyuGhostDontReadStories()) parts.add(BalgramLocale.tr("скрыты истории", "hide stories"))
        return if (parts.isEmpty()) {
            BalgramLocale.tr("Активен · правила можно выбрать в настройках", "Active · customize rules in settings")
        } else {
            parts.joinToString(" · ").replaceFirstChar { it.uppercaseChar() }
        }
    }

    private class CenteredDrawableSpan(private val drawable: Drawable) : DynamicDrawableSpan(ALIGN_BASELINE) {
        override fun getDrawable(): Drawable = drawable

        override fun draw(
            canvas: Canvas,
            text: CharSequence?,
            start: Int,
            end: Int,
            x: Float,
            top: Int,
            y: Int,
            bottom: Int,
            paint: Paint
        ) {
            val b = drawable.bounds
            canvas.save()
            val fm = paint.fontMetricsInt
            val lineCenter = y + (fm.ascent + fm.descent) / 2f
            val transY = lineCenter - b.height() / 2f
            canvas.translate(x, transY)
            drawable.draw(canvas)
            canvas.restore()
        }

        override fun getSize(
            paint: Paint,
            text: CharSequence?,
            start: Int,
            end: Int,
            fm: Paint.FontMetricsInt?
        ): Int = drawable.bounds.right
    }
}
