package com.balgram.pure.icons

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import com.balgram.pure.i18n.BalgramLocale
import com.balgram.pure.ui.common.BalgramSettingsUi
import com.balgram.pure.ui.theme.PureDrawableFactory
import org.telegram.messenger.AndroidUtilities
import org.telegram.ui.ActionBar.Theme
import org.telegram.ui.Components.LayoutHelper

/**
 * Shared 16-icon launcher selector for balGram Pure (all icons free for everyone, no locks).
 * Used in both AppearanceSettingsActivity (4-column grid) and ThemeActivity (horizontal carousel).
 * Synchronized live via [BalgramIconManager.Listener].
 */
class BalgramIconPickerView(
    context: Context,
    private val mode: Mode
) : FrameLayout(context), BalgramIconManager.Listener {

    enum class Mode {
        GRID,
        HORIZONTAL
    }

    private val itemsMap = HashMap<BalgramIconManager.AppIcon, ItemRefs>()
    private var horizontalScroll: HorizontalScrollView? = null
    private var rootContainer: LinearLayout? = null

    private data class ItemRefs(
        val ringView: FrameLayout,
        val checkView: TextView,
        val lockView: TextView,
        val labelView: TextView
    )

    init {
        build()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        BalgramIconManager.addListener(this)
        updateSelection(scrollIntoView = false)
    }

    override fun onDetachedFromWindow() {
        BalgramIconManager.removeListener(this)
        super.onDetachedFromWindow()
    }

    override fun onActiveIconChanged(icon: BalgramIconManager.AppIcon) {
        updateSelection(scrollIntoView = mode == Mode.HORIZONTAL)
    }

    fun updateColors() {
        if (mode == Mode.HORIZONTAL) {
            setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundWhite))
        }
        updateSelection(scrollIntoView = false)
    }

    private fun build() {
        removeAllViews()
        itemsMap.clear()

        val icons = BalgramIconManager.AppIcon.values().toList()
        if (mode == Mode.HORIZONTAL) {
            setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundWhite))
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(
                    AndroidUtilities.dp(12f),
                    AndroidUtilities.dp(12f),
                    AndroidUtilities.dp(12f),
                    AndroidUtilities.dp(12f)
                )
            }
            icons.forEach { icon ->
                row.addView(
                    createIconItem(icon),
                    LinearLayout.LayoutParams(AndroidUtilities.dp(74f), ViewGroup.LayoutParams.WRAP_CONTENT)
                )
            }
            val scroll = HorizontalScrollView(context).apply {
                isHorizontalScrollBarEnabled = false
                clipToPadding = false
                addView(row, LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            }
            horizontalScroll = scroll
            rootContainer = row
            addView(scroll, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT.toFloat()))
            updateSelection(scrollIntoView = true)
        } else {
            val grid = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(
                    AndroidUtilities.dp(10f),
                    AndroidUtilities.dp(12f),
                    AndroidUtilities.dp(10f),
                    AndroidUtilities.dp(10f)
                )
            }
            val columns = 4
            var index = 0
            while (index < icons.size) {
                val row = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                }
                for (c in 0 until columns) {
                    val cellWeight = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                    if (index < icons.size) {
                        row.addView(createIconItem(icons[index]), cellWeight)
                    } else {
                        row.addView(View(context), cellWeight)
                    }
                    index++
                }
                grid.addView(row, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT))
            }
            rootContainer = grid
            addView(grid, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT.toFloat()))
            updateSelection(scrollIntoView = false)
        }
    }

    private fun createIconItem(icon: BalgramIconManager.AppIcon): LinearLayout {
        val item = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(
                AndroidUtilities.dp(4f),
                AndroidUtilities.dp(6f),
                AndroidUtilities.dp(4f),
                AndroidUtilities.dp(8f)
            )
            background = BalgramSettingsUi.createRowRipple()
            setOnClickListener {
                if (BalgramIconManager.getActiveIcon(context) == icon) return@setOnClickListener
                val ok = BalgramIconManager.setIcon(context, icon)
                if (ok) {
                    Toast.makeText(
                        context,
                        BalgramLocale.tr(
                            "Иконка изменена на «${icon.title}»",
                            "Icon changed to “${icon.title}”"
                        ),
                        Toast.LENGTH_SHORT
                    ).show()
                } else {
                    Toast.makeText(
                        context,
                        BalgramLocale.tr("Не удалось сменить иконку", "Failed to change icon"),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }

        val frame = FrameLayout(context).apply {
            setPadding(
                AndroidUtilities.dp(3f),
                AndroidUtilities.dp(3f),
                AndroidUtilities.dp(3f),
                AndroidUtilities.dp(3f)
            )
        }
        val imgHolder = FrameLayout(context).apply {
            clipToOutline = true
            background = PureDrawableFactory.createRoundedRect(
                com.balgram.pure.ui.theme.PureUiStyleHelper.getElevatedSurfaceColor(),
                13f
            )
            addView(
                ImageView(context).apply {
                    setImageResource(icon.previewRes)
                    scaleType = ImageView.ScaleType.CENTER_CROP
                },
                LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT.toFloat())
            )
        }
        frame.addView(imgHolder, LayoutHelper.createFrame(54, 54, Gravity.CENTER))

        val badge = TextView(context).apply {
            text = "✓"
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 10.5f)
            typeface = AndroidUtilities.bold()
            gravity = Gravity.CENTER
            visibility = View.GONE
        }
        frame.addView(
            badge,
            LayoutParams(AndroidUtilities.dp(18f), AndroidUtilities.dp(18f), Gravity.END or Gravity.BOTTOM)
        )
        val lockBadge = TextView(context).apply {
            text = "★"
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 10f)
            typeface = AndroidUtilities.bold()
            gravity = Gravity.CENTER
            visibility = View.GONE
        }
        frame.addView(
            lockBadge,
            LayoutParams(AndroidUtilities.dp(18f), AndroidUtilities.dp(18f), Gravity.END or Gravity.TOP)
        )
        item.addView(frame, LinearLayout.LayoutParams(AndroidUtilities.dp(60f), AndroidUtilities.dp(60f)))

        val label = TextView(context).apply {
            text = icon.title
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 11.5f)
            gravity = Gravity.CENTER
            maxLines = 1
        }
        item.addView(
            label,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = AndroidUtilities.dp(5f)
            }
        )

        itemsMap[icon] = ItemRefs(frame, badge, lockBadge, label)
        return item
    }

    private fun updateSelection(scrollIntoView: Boolean) {
        val activeIcon = BalgramIconManager.getActiveIcon(context)
        val accent = BalgramSettingsUi.accentColor()
        val onAccent = BalgramSettingsUi.onAccentColor(accent)
        val textSecondary = if (mode == Mode.HORIZONTAL) {
            Theme.getColor(Theme.key_windowBackgroundWhiteGrayText)
        } else {
            BalgramSettingsUi.textSecondary()
        }

        itemsMap.forEach { (icon, refs) ->
            val selected = icon == activeIcon
            val ringColor = if (selected) accent else Color.TRANSPARENT
            refs.ringView.background = PureDrawableFactory.createStrokeRoundedRect(
                Color.TRANSPARENT,
                ringColor,
                if (selected) 2.5f else 0f,
                16f
            )
            refs.ringView.alpha = 1f
            refs.checkView.visibility = if (selected) View.VISIBLE else View.GONE
            refs.checkView.background = PureDrawableFactory.createCircle(accent)
            refs.checkView.setTextColor(onAccent)
            refs.lockView.visibility = View.GONE
            refs.labelView.typeface = if (selected) AndroidUtilities.bold() else Typeface.DEFAULT
            refs.labelView.setTextColor(if (selected) accent else textSecondary)
        }

        if (scrollIntoView && mode == Mode.HORIZONTAL) {
            val scroll = horizontalScroll ?: return
            val row = rootContainer ?: return
            val idx = BalgramIconManager.AppIcon.values().indexOf(activeIcon)
            if (idx >= 0) {
                scroll.post {
                    val target = row.getChildAt(idx) ?: return@post
                    val targetX = (target.left - AndroidUtilities.dp(16f)).coerceAtLeast(0)
                    scroll.smoothScrollTo(targetX, 0)
                }
            }
        }
    }

    companion object {
        @JvmStatic
        fun createHorizontalForThemeActivity(context: Context): BalgramIconPickerView {
            return BalgramIconPickerView(context, Mode.HORIZONTAL).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            }
        }

        @JvmStatic
        fun createGridCard(context: Context): LinearLayout {
            val card = BalgramSettingsUi.createSurfaceCard(context, 0f, 0f)
            card.addView(
                BalgramIconPickerView(context, Mode.GRID),
                LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT)
            )
            return card
        }
    }
}
