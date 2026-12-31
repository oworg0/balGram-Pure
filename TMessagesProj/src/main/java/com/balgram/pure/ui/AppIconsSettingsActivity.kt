package com.balgram.pure.ui

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.balgram.pure.i18n.BalgramLocale
import com.balgram.pure.icons.BalgramIconManager
import com.balgram.pure.icons.BalgramIconManager.AppIcon
import com.balgram.pure.ui.common.BalgramSettingsUi
import com.balgram.pure.ui.theme.PureDrawableFactory
import com.balgram.pure.ui.theme.PureThemePalette
import com.balgram.pure.ui.theme.PureUiStyleHelper
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.R
import org.telegram.ui.ActionBar.ActionBar
import org.telegram.ui.ActionBar.BaseFragment
import org.telegram.ui.Components.LayoutHelper

/**
 * Dedicated "Иконки приложения" screen:
 * - Soft gradient preview header with large selected icon, title, and short subtitle
 * - Rounded surface 4-column grid of ALL 16 launcher icons (free for everyone, no locks)
 * - Fixed bottom pill button ("Применить" / "Оставить такую")
 */
class AppIconsSettingsActivity : BaseFragment() {

    private var activeIcon: AppIcon = AppIcon.BALGRAM
    private var selectedIcon: AppIcon = AppIcon.BALGRAM

    private var rootFrame: FrameLayout? = null
    private var heroContainer: LinearLayout? = null
    private var heroIconView: ImageView? = null
    private var heroTitleView: TextView? = null
    private var heroSubtitleView: TextView? = null
    private var applyButton: FrameLayout? = null
    private var applyLabelView: TextView? = null
    private val itemRefs = HashMap<AppIcon, GridItemRefs>()

    private data class GridItemRefs(
        val ring: LinearLayout,
        val check: TextView,
        val label: TextView
    )

    override fun createView(context: Context): View {
        activeIcon = BalgramIconManager.getActiveIcon(context)
        selectedIcon = activeIcon

        actionBar.setBackButtonImage(R.drawable.ic_ab_back)
        actionBar.setAllowOverlayTitle(true)
        actionBar.setTitle(BalgramLocale.tr("Иконки приложения", "App icons"))
        actionBar.setOccupyStatusBar(true)
        PureUiStyleHelper.applyActionBarStyle(actionBar)
        actionBar.setActionBarMenuOnItemClick(object : ActionBar.ActionBarMenuOnItemClick() {
            override fun onItemClick(id: Int) {
                if (id == -1) finishFragment()
            }
        })

        val root = FrameLayout(context).apply {
            setBackgroundColor(BalgramSettingsUi.screenBackgroundColor())
        }
        rootFrame = root

        val col = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }

        val scroll = ScrollView(context).apply {
            isVerticalScrollBarEnabled = false
            clipToPadding = false
        }
        val scrollBody = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, 0, AndroidUtilities.dp(92f))
        }

        // Top soft gradient preview area
        val hero = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(
                AndroidUtilities.dp(24f),
                AndroidUtilities.dp(24f),
                AndroidUtilities.dp(24f),
                AndroidUtilities.dp(22f)
            )
        }
        heroContainer = hero

        val heroIconHolder = FrameLayout(context).apply {
            clipToOutline = true
            elevation = AndroidUtilities.dpf2(6f)
            background = PureDrawableFactory.createRoundedRect(BalgramSettingsUi.cardBackgroundColor(), 24f)
            val iv = ImageView(context).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
            }
            heroIconView = iv
            addView(iv, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT.toFloat()))
        }
        hero.addView(heroIconHolder, LinearLayout.LayoutParams(AndroidUtilities.dp(96f), AndroidUtilities.dp(96f)))

        val titleTv = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 20f)
            typeface = AndroidUtilities.bold()
            setTextColor(BalgramSettingsUi.textPrimary())
            gravity = Gravity.CENTER
        }
        heroTitleView = titleTv
        hero.addView(
            titleTv,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = AndroidUtilities.dp(14f)
            }
        )

        val subTv = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13f)
            setTextColor(BalgramSettingsUi.textSecondary())
            gravity = Gravity.CENTER
        }
        heroSubtitleView = subTv
        hero.addView(
            subTv,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = AndroidUtilities.dp(3f)
            }
        )
        scrollBody.addView(hero, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT))

        // Rounded surface panel with 2-column grid of all icons (full names, no truncation)
        val gridCard = BalgramSettingsUi.createSurfaceCard(context, 8f, 10f)
        val icons = AppIcon.values().toList()
        var idx = 0
        while (idx < icons.size) {
            val row = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
            for (c in 0 until 2) {
                val lp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    setMargins(AndroidUtilities.dp(4f), AndroidUtilities.dp(4f), AndroidUtilities.dp(4f), AndroidUtilities.dp(4f))
                }
                if (idx < icons.size) {
                    row.addView(createGridCell(context, icons[idx]), lp)
                } else {
                    row.addView(View(context), lp)
                }
                idx++
            }
            gridCard.addView(row, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT))
        }
        BalgramSettingsUi.addCardWithEdges(scrollBody, gridCard, topDp = 6f, bottomDp = 6f)

        scroll.addView(scrollBody, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT.toFloat()))
        col.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        root.addView(col, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT.toFloat()))

        // Fixed bottom pill button
        val accent = BalgramSettingsUi.accentColor()
        val onAccent = BalgramSettingsUi.onAccentColor(accent)
        val pressed = PureThemePalette.mix(accent, if (BalgramSettingsUi.isDark()) Color.WHITE else Color.BLACK, 0.14f)
        val pillBtn = FrameLayout(context).apply {
            background = PureDrawableFactory.createRoundedRipple(accent, pressed, 26f)
            minimumHeight = AndroidUtilities.dp(50f)
            isClickable = true
            isFocusable = true
            val lbl = TextView(context).apply {
                setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15.5f)
                typeface = AndroidUtilities.bold()
                setTextColor(onAccent)
                gravity = Gravity.CENTER
            }
            applyLabelView = lbl
            addView(lbl, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
            setOnClickListener {
                if (selectedIcon == activeIcon) {
                    finishFragment()
                } else {
                    val ok = BalgramIconManager.setIcon(context, selectedIcon)
                    if (ok) {
                        activeIcon = selectedIcon
                        Toast.makeText(
                            context,
                            BalgramLocale.trFmt("Иконка изменена: %s", "Icon changed: %s", selectedIcon.title),
                            Toast.LENGTH_SHORT
                        ).show()
                        finishFragment()
                    } else {
                        Toast.makeText(
                            context,
                            BalgramLocale.tr("Не удалось сменить иконку", "Failed to change icon"),
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            }
        }
        applyButton = pillBtn

        val bottomBar = FrameLayout(context).apply {
            setPadding(AndroidUtilities.dp(14f), AndroidUtilities.dp(8f), AndroidUtilities.dp(14f), AndroidUtilities.dp(14f))
            addView(pillBtn, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, AndroidUtilities.dp(50f), Gravity.CENTER))
        }
        ViewCompat.setOnApplyWindowInsetsListener(bottomBar) { _, insets ->
            val bottomInset = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom
            bottomBar.setPadding(
                AndroidUtilities.dp(14f),
                AndroidUtilities.dp(8f),
                AndroidUtilities.dp(14f),
                AndroidUtilities.dp(14f) + bottomInset
            )
            scrollBody.setPadding(0, 0, 0, AndroidUtilities.dp(88f) + bottomInset)
            insets
        }
        root.addView(bottomBar, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.BOTTOM))

        refreshSelection()
        fragmentView = root
        return root
    }

    private fun createGridCell(context: Context, icon: AppIcon): LinearLayout {
        val cell = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(AndroidUtilities.dp(10f), AndroidUtilities.dp(10f), AndroidUtilities.dp(10f), AndroidUtilities.dp(10f))
            isClickable = true
            isFocusable = true
            setOnClickListener {
                selectedIcon = icon
                refreshSelection()
            }
        }

        val frame = FrameLayout(context).apply {
            setPadding(AndroidUtilities.dp(2f), AndroidUtilities.dp(2f), AndroidUtilities.dp(2f), AndroidUtilities.dp(2f))
        }
        val imgWrap = FrameLayout(context).apply {
            clipToOutline = true
            background = PureDrawableFactory.createRoundedRect(BalgramSettingsUi.elevatedSurfaceColor(), 13f)
            addView(
                ImageView(context).apply {
                    setImageResource(icon.previewRes)
                    scaleType = ImageView.ScaleType.CENTER_CROP
                },
                LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT.toFloat())
            )
        }
        frame.addView(imgWrap, LayoutHelper.createFrame(48, 48, Gravity.CENTER))

        val check = TextView(context).apply {
            text = "✓"
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 10.5f)
            typeface = AndroidUtilities.bold()
            gravity = Gravity.CENTER
            visibility = View.GONE
        }
        frame.addView(check, FrameLayout.LayoutParams(AndroidUtilities.dp(18f), AndroidUtilities.dp(18f), Gravity.END or Gravity.BOTTOM))
        cell.addView(frame, LinearLayout.LayoutParams(AndroidUtilities.dp(52f), AndroidUtilities.dp(52f)))

        val label = TextView(context).apply {
            text = icon.title
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13.5f)
            gravity = Gravity.START or Gravity.CENTER_VERTICAL
            maxLines = 2
            setLineSpacing(AndroidUtilities.dpf2(1f), 1f)
        }
        cell.addView(label, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            leftMargin = AndroidUtilities.dp(10f)
        })

        itemRefs[icon] = GridItemRefs(cell, check, label)
        return cell
    }

    private fun iconAccentTint(icon: AppIcon): Int = when (icon) {
        AppIcon.BALGRAM -> 0xFF10B981.toInt()
        AppIcon.WINTER -> 0xFF38BDF8.toInt()
        AppIcon.SUMMER -> 0xFFF59E0B.toInt()
        AppIcon.SPRING -> 0xFFEC4899.toInt()
        AppIcon.AUTUMN -> 0xFFF97316.toInt()
        AppIcon.RDR2 -> 0xFFDC2626.toInt()
        AppIcon.GTAVI -> 0xFFEC4899.toInt()
        AppIcon.NASA -> 0xFF2563EB.toInt()
        AppIcon.SUNSET -> 0xFFF97316.toInt()
        AppIcon.AMONG_US -> 0xFFEF4444.toInt()
        AppIcon.CYBERPUNK -> 0xFFEAB308.toInt()
        AppIcon.GITHUB -> 0xFF64748B.toInt()
        AppIcon.AMETHYST -> 0xFF8B5CF6.toInt()
        AppIcon.GOLD -> 0xFFE5B84B.toInt()
        AppIcon.DIAMOND -> 0xFF6AD5FF.toInt()
        AppIcon.EMERALD_HOLO -> 0xFF10B981.toInt()
    }

    private fun iconSubtitle(icon: AppIcon): String = when (icon) {
        AppIcon.BALGRAM -> BalgramLocale.tr("Фирменная иконка balGram Pure", "Signature balGram Pure icon")
        AppIcon.GOLD -> BalgramLocale.tr("Золотой стиль", "Gold edition")
        AppIcon.DIAMOND -> BalgramLocale.tr("Алмазный стиль", "Diamond edition")
        AppIcon.EMERALD_HOLO -> BalgramLocale.tr("Голографический изумруд", "Holographic emerald")
        else -> BalgramLocale.tr("Доступна всем", "Available to everyone")
    }

    private fun refreshSelection() {
        val accent = BalgramSettingsUi.accentColor()
        val onAccent = BalgramSettingsUi.onAccentColor(accent)
        val screenBg = BalgramSettingsUi.screenBackgroundColor()
        val isDark = BalgramSettingsUi.isDark()
        val tint = PureThemePalette.mix(screenBg, iconAccentTint(selectedIcon), if (isDark) 0.24f else 0.16f)

        heroContainer?.background = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(tint, screenBg)
        )
        heroIconView?.setImageResource(selectedIcon.previewRes)
        heroTitleView?.text = selectedIcon.title
        heroSubtitleView?.text = if (selectedIcon == activeIcon) {
            BalgramLocale.tr("Установлена сейчас", "Currently active")
        } else {
            iconSubtitle(selectedIcon)
        }

        val textSecondary = BalgramSettingsUi.textSecondary()
        itemRefs.forEach { (icon, refs) ->
            val isSelected = icon == selectedIcon
            val isActive = icon == activeIcon
            refs.ring.background = PureDrawableFactory.createRoundedRipple(
                if (isSelected) PureThemePalette.withAlpha(accent, if (isDark) 0x24 else 0x12)
                else PureThemePalette.withAlpha(BalgramSettingsUi.textPrimary(), if (isDark) 0x0C else 0x05),
                BalgramSettingsUi.selectorColor(),
                14f
            )
            refs.check.visibility = if (isActive || isSelected) View.VISIBLE else View.GONE
            refs.check.background = PureDrawableFactory.createCircle(accent)
            refs.check.setTextColor(onAccent)
            refs.label.typeface = if (isSelected) AndroidUtilities.bold() else Typeface.DEFAULT
            refs.label.setTextColor(if (isSelected) accent else textSecondary)
        }

        applyLabelView?.text = if (selectedIcon == activeIcon) {
            BalgramLocale.tr("Оставить такую", "Keep current")
        } else {
            BalgramLocale.tr("Применить", "Apply")
        }
    }
}
