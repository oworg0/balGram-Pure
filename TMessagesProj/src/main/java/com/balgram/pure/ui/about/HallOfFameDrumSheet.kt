package com.balgram.pure.ui.about

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.balgram.pure.badges.BalgramBadgeManager
import com.balgram.pure.i18n.BalgramLocale
import com.balgram.pure.ui.common.BalgramSettingsUi
import com.balgram.pure.ui.theme.PureDrawableFactory
import com.balgram.pure.ui.theme.PureThemePalette
import org.telegram.messenger.AndroidUtilities
import org.telegram.ui.ActionBar.BaseFragment
import org.telegram.ui.ActionBar.BottomSheet
import org.telegram.ui.Components.LayoutHelper
import kotlin.math.abs

/**
 * Hall of Fame drum/wheel BottomSheet:
 * - Top soft accent gradient card with subtle sparkles and a vertically scrollable list of nicknames
 *   (center item larger & brighter, edges smoothly faded by distance; gentle idle auto-scroll)
 * - Bottom section showing "N человек", short line, and wide accent "Поддержать" button
 */
object HallOfFameDrumSheet {

    fun formatPeopleCount(count: Int): String {
        val mod10 = count % 10
        val mod100 = count % 100
        return if (BalgramLocale.isRussian()) {
            val word = when {
                mod100 in 11..14 -> "человек"
                mod10 in 2..4 -> "человека"
                else -> "человек"
            }
            "$count $word"
        } else {
            val word = if (count == 1) "person" else "people"
            "$count $word"
        }
    }

    @JvmStatic
    fun show(fragment: BaseFragment, onSupportClick: () -> Unit) {
        val context = fragment.parentActivity ?: return
        val accent = BalgramSettingsUi.accentColor()
        val onAccent = BalgramSettingsUi.onAccentColor(accent)
        val textPrimary = BalgramSettingsUi.textPrimary()
        val textSecondary = BalgramSettingsUi.textSecondary()
        val isDark = BalgramSettingsUi.isDark()
        val cardBg = BalgramSettingsUi.cardBackgroundColor()

        val entries = BalgramBadgeManager.getHallOfFameEntries()
        val names = entries
            .map { it.effectiveDisplayName.ifBlank { it.type.title } }
            .filter { it.isNotBlank() }
        val peopleCount = entries.size
        val displayNames = if (names.isNotEmpty()) names else listOf(
            BalgramLocale.tr("balGram Pure", "balGram Pure")
        )

        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(BalgramSettingsUi.screenBackgroundColor())
            setPadding(
                AndroidUtilities.dp(14f),
                AndroidUtilities.dp(14f),
                AndroidUtilities.dp(14f),
                AndroidUtilities.dp(16f)
            )
        }

        // Top soft gradient drum card with sparkles
        val topBgStart = PureThemePalette.mix(cardBg, accent, if (isDark) 0.34f else 0.22f)
        val topBgEnd = PureThemePalette.mix(cardBg, accent, if (isDark) 0.14f else 0.08f)
        val drumFrame = FrameLayout(context).apply {
            clipToOutline = true
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(topBgStart, topBgEnd)
            ).apply {
                cornerRadius = AndroidUtilities.dpf2(20f)
            }
        }

        // Background sparkles layer
        drumFrame.addView(
            SparklesOverlayView(context, if (isDark) Color.WHITE else accent),
            LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT.toFloat())
        )

        val itemHeightPx = AndroidUtilities.dp(42f)
        val drumHeightPx = AndroidUtilities.dp(210f)
        val sidePadPx = (drumHeightPx - itemHeightPx) / 2
        val loopMode = displayNames.size > 1

        val lm = LinearLayoutManager(context, LinearLayoutManager.VERTICAL, false)
        val rv = RecyclerView(context).apply {
            layoutManager = lm
            overScrollMode = View.OVER_SCROLL_NEVER
            clipToPadding = false
            setPadding(AndroidUtilities.dp(20f), sidePadPx, AndroidUtilities.dp(20f), sidePadPx)
            adapter = object : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
                override fun getItemCount(): Int = if (loopMode) Int.MAX_VALUE else displayNames.size

                override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
                    val tv = TextView(context).apply {
                        gravity = Gravity.CENTER_HORIZONTAL or Gravity.CENTER_VERTICAL
                        textAlignment = View.TEXT_ALIGNMENT_CENTER
                        isSingleLine = true
                        maxLines = 1
                        ellipsize = TextUtils.TruncateAt.END
                        setTextColor(textPrimary)
                        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                        setTextSize(TypedValue.COMPLEX_UNIT_DIP, 19f)
                        layoutParams = RecyclerView.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            itemHeightPx
                        )
                    }
                    return object : RecyclerView.ViewHolder(tv) {}
                }

                override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
                    val tv = holder.itemView as TextView
                    val realIdx = if (loopMode) position % displayNames.size else position
                    tv.gravity = Gravity.CENTER_HORIZONTAL or Gravity.CENTER_VERTICAL
                    tv.textAlignment = View.TEXT_ALIGNMENT_CENTER
                    tv.layoutParams = (tv.layoutParams ?: RecyclerView.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        itemHeightPx
                    )).apply {
                        width = ViewGroup.LayoutParams.MATCH_PARENT
                        height = itemHeightPx
                    }
                    tv.text = displayNames[realIdx]
                }
            }
        }

        val applyWheelTransform: () -> Unit = {
            val centerY = rv.height / 2f
            if (centerY > 0f) {
                for (i in 0 until rv.childCount) {
                    val child = rv.getChildAt(i) ?: continue
                    val childW = if (child.width > 0) child.width else (rv.width - rv.paddingLeft - rv.paddingRight)
                    if (childW > 0) {
                        child.pivotX = childW / 2f
                    }
                    child.pivotY = (if (child.height > 0) child.height else itemHeightPx) / 2f
                    val childCenter = (child.top + child.bottom) / 2f
                    val norm = (abs(childCenter - centerY) / (centerY * 0.92f)).coerceIn(0f, 1f)
                    val scale = 1.12f - 0.28f * norm
                    val alpha = (1.0f - 0.80f * norm * norm).coerceIn(0.14f, 1f)
                    child.scaleX = scale
                    child.scaleY = scale
                    child.alpha = alpha
                }
            }
        }

        rv.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> applyWheelTransform() }

        rv.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                applyWheelTransform()
            }
        })

        // Gentle idle auto-scroll paused while user touches the drum
        val handler = Handler(Looper.getMainLooper())
        var userInteracting = false
        var dismissed = false
        val autoScrollTick = object : Runnable {
            override fun run() {
                if (dismissed) return
                if (!userInteracting && loopMode) {
                    rv.scrollBy(0, AndroidUtilities.dp(1f).coerceAtLeast(1))
                    applyWheelTransform()
                }
                handler.postDelayed(this, 24L)
            }
        }

        rv.addOnItemTouchListener(object : RecyclerView.SimpleOnItemTouchListener() {
            override fun onInterceptTouchEvent(eRv: RecyclerView, e: MotionEvent): Boolean {
                when (e.actionMasked) {
                    MotionEvent.ACTION_DOWN -> userInteracting = true
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        handler.postDelayed({ userInteracting = false }, 2200L)
                    }
                }
                return false
            }
        })

        if (loopMode) {
            val startPos = (Int.MAX_VALUE / 2) - ((Int.MAX_VALUE / 2) % displayNames.size)
            lm.scrollToPositionWithOffset(startPos, 0)
        }
        rv.post { applyWheelTransform() }

        drumFrame.addView(rv, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, 210f))
        root.addView(drumFrame, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, drumHeightPx))

        // Bottom summary + wide Support button
        val summaryCol = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(
                AndroidUtilities.dp(12f),
                AndroidUtilities.dp(18f),
                AndroidUtilities.dp(12f),
                AndroidUtilities.dp(14f)
            )
        }
        summaryCol.addView(TextView(context).apply {
            text = formatPeopleCount(peopleCount)
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 24f)
            typeface = AndroidUtilities.bold()
            setTextColor(textPrimary)
            gravity = Gravity.CENTER
        })
        summaryCol.addView(TextView(context).apply {
            text = BalgramLocale.tr("Поддерживают развитие balGram Pure", "Support balGram Pure development")
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13.5f)
            setTextColor(textSecondary)
            gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = AndroidUtilities.dp(4f)
        })
        root.addView(summaryCol)

        val sheetRef = arrayOfNulls<BottomSheet>(1)
        val supportBtn = BalgramSettingsUi.createPrimaryButton(
            context = context,
            label = BalgramLocale.tr("Поддержать", "Support"),
            bgColor = accent,
            fgColor = onAccent
        ) {
            sheetRef[0]?.dismiss()
            onSupportClick()
        }
        root.addView(supportBtn, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, AndroidUtilities.dp(48f)))

        val sheet = BottomSheet.Builder(context).setCustomView(root).create()
        sheet.setOnDismissListener(android.content.DialogInterface.OnDismissListener {
            dismissed = true
            handler.removeCallbacksAndMessages(null)
        })
        sheetRef[0] = sheet
        fragment.showDialog(sheet)

        if (loopMode) {
            handler.postDelayed(autoScrollTick, 450L)
        }
    }

    private class SparklesOverlayView(
        context: Context,
        private val color: Int
    ) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        private val path = Path()

        private fun star(canvas: Canvas, x: Float, y: Float, r: Float, alpha: Int) {
            val inner = r * 0.28f
            path.reset()
            path.moveTo(x, y - r)
            path.lineTo(x + inner, y - inner)
            path.lineTo(x + r, y)
            path.lineTo(x + inner, y + inner)
            path.lineTo(x, y + r)
            path.lineTo(x - inner, y + inner)
            path.lineTo(x - r, y)
            path.lineTo(x - inner, y - inner)
            path.close()
            paint.color = PureThemePalette.withAlpha(color, alpha)
            canvas.drawPath(path, paint)
        }

        override fun onDraw(canvas: Canvas) {
            val w = width.toFloat()
            val h = height.toFloat()
            if (w <= 0f || h <= 0f) return
            star(canvas, w * 0.14f, h * 0.24f, AndroidUtilities.dpf2(5.5f), 0x45)
            star(canvas, w * 0.86f, h * 0.22f, AndroidUtilities.dpf2(6.5f), 0x52)
            star(canvas, w * 0.20f, h * 0.78f, AndroidUtilities.dpf2(4.5f), 0x38)
            star(canvas, w * 0.84f, h * 0.74f, AndroidUtilities.dpf2(5f), 0x42)
            paint.color = PureThemePalette.withAlpha(color, 0x34)
            canvas.drawCircle(w * 0.10f, h * 0.56f, AndroidUtilities.dpf2(2f), paint)
            canvas.drawCircle(w * 0.90f, h * 0.48f, AndroidUtilities.dpf2(2.2f), paint)
            canvas.drawCircle(w * 0.76f, h * 0.16f, AndroidUtilities.dpf2(1.8f), paint)
            canvas.drawCircle(w * 0.28f, h * 0.15f, AndroidUtilities.dpf2(1.6f), paint)
        }
    }
}
