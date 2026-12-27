package com.balgram.pure.profile

import android.annotation.SuppressLint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.drawable.Drawable
import android.text.Layout
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.recyclerview.widget.RecyclerView
import com.balgram.pure.i18n.BalgramLocale
import com.balgram.pure.ui.theme.PureThemePalette
import com.balgram.pure.ui.theme.PureUiStyleHelper
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.ApplicationLoader
import org.telegram.messenger.R
import org.telegram.messenger.UserObject
import org.telegram.tgnet.TLRPC
import org.telegram.ui.ActionBar.BaseFragment
import org.telegram.ui.ActionBar.Theme
import org.telegram.ui.Components.LayoutHelper
import org.telegram.ui.Stories.recorder.HintView2
import java.lang.ref.WeakReference
import java.util.WeakHashMap
import kotlin.math.roundToInt

/**
 * Estimates approximate Telegram account registration month & year from user.id
 * using piecewise-linear interpolation over historical ID milestones (2013–2026).
 */
object BalgramRegDateEstimator {

    enum class Bound {
        BEFORE,
        APPROX,
        AFTER
    }

    data class Anchor(
        val id: Long,
        val year: Int,
        val month: Int // 1..12
    ) {
        val totalMonths: Int get() = year * 12 + (month - 1)
    }

    data class Estimate(
        val year: Int,
        val month: Int,
        val bound: Bound
    ) {
        fun formattedMonthYear(): String {
            val idx = (month - 1).coerceIn(0, 11)
            val monthName = if (BalgramLocale.isRussian()) MONTHS_RU[idx] else MONTHS_EN[idx]
            return "$monthName $year"
        }

        fun formattedDate(): String {
            val base = formattedMonthYear()
            return when (bound) {
                Bound.BEFORE -> BalgramLocale.tr("ранее $base", "before $base")
                Bound.AFTER -> BalgramLocale.tr("позднее $base", "after $base")
                Bound.APPROX -> base
            }
        }
    }

    private val MONTHS_RU = arrayOf(
        "Январь", "Февраль", "Март", "Апрель", "Май", "Июнь",
        "Июль", "Август", "Сентябрь", "Октябрь", "Ноябрь", "Декабрь"
    )

    private val MONTHS_EN = arrayOf(
        "January", "February", "March", "April", "May", "June",
        "July", "August", "September", "October", "November", "December"
    )

    // Strictly monotonic Telegram user ID -> (year, month) anchor points
    private val ANCHORS = arrayOf(
        Anchor(2_768_409L, 2013, 10),
        Anchor(7_679_610L, 2013, 11),
        Anchor(11_538_514L, 2013, 12),
        Anchor(15_835_244L, 2014, 1),
        Anchor(23_646_077L, 2014, 2),
        Anchor(38_015_510L, 2014, 3),
        Anchor(44_634_663L, 2014, 4),
        Anchor(46_145_305L, 2014, 5),
        Anchor(54_845_238L, 2014, 6),
        Anchor(63_263_518L, 2014, 8),
        Anchor(101_260_938L, 2015, 1),
        Anchor(124_872_445L, 2015, 5),
        Anchor(146_100_000L, 2015, 10),
        Anchor(173_890_000L, 2016, 1),
        Anchor(212_900_000L, 2016, 5),
        Anchor(276_800_000L, 2016, 10),
        Anchor(318_000_000L, 2017, 1),
        Anchor(402_000_000L, 2017, 7),
        Anchor(476_000_000L, 2018, 1),
        Anchor(590_000_000L, 2018, 7),
        Anchor(750_000_000L, 2019, 1),
        Anchor(920_000_000L, 2019, 7),
        Anchor(1_080_000_000L, 2020, 1),
        Anchor(1_300_000_000L, 2020, 7),
        Anchor(1_580_000_000L, 2021, 1),
        Anchor(1_900_000_000L, 2021, 7),
        Anchor(5_050_000_000L, 2022, 1),
        Anchor(5_450_000_000L, 2022, 7),
        Anchor(5_900_000_000L, 2023, 1),
        Anchor(6_350_000_000L, 2023, 7),
        Anchor(6_850_000_000L, 2024, 1),
        Anchor(7_350_000_000L, 2024, 7),
        Anchor(7_923_377_900L, 2025, 2),
        Anchor(8_280_000_000L, 2025, 8),
        Anchor(8_650_000_000L, 2026, 2),
        Anchor(9_088_022_116L, 2026, 11)
    )

    private const val TOOLTIP_DURATION_MS = 3800L
    private val activeTooltips = WeakHashMap<FrameLayout, TooltipHolder>()

    private class TooltipHolder(
        val hintView: HintView2,
        val touchCatcher: View,
        val listViewRef: WeakReference<RecyclerView>?,
        val scrollListener: RecyclerView.OnScrollListener?,
        val attachListener: View.OnAttachStateChangeListener
    )

    @JvmStatic
    fun estimate(userId: Long): Estimate {
        val first = ANCHORS.first()
        val last = ANCHORS.last()
        if (userId <= first.id) {
            return Estimate(first.year, first.month, Bound.BEFORE)
        }
        if (userId >= last.id) {
            return Estimate(last.year, last.month, Bound.AFTER)
        }
        for (i in 0 until ANCHORS.lastIndex) {
            val a = ANCHORS[i]
            val b = ANCHORS[i + 1]
            if (userId in a.id..b.id) {
                val span = (b.id - a.id).toDouble()
                val ratio = if (span > 0.0) (userId - a.id).toDouble() / span else 0.0
                val interpolated = a.totalMonths + ratio * (b.totalMonths - a.totalMonths)
                val rounded = interpolated.roundToInt().coerceIn(a.totalMonths, b.totalMonths)
                val year = rounded / 12
                val month = (rounded % 12) + 1
                return Estimate(year, month, Bound.APPROX)
            }
        }
        return Estimate(last.year, last.month, Bound.AFTER)
    }

    @JvmStatic
    fun formatTooltipText(user: TLRPC.User?, isSelf: Boolean): String {
        val userId = user?.id ?: 0L
        val est = estimate(userId)
        val dateStr = est.formattedDate()
        val selfAccount = isSelf || (user != null && (user.self || UserObject.isUserSelf(user)))
        if (selfAccount) {
            return when (est.bound) {
                Bound.APPROX -> BalgramLocale.tr(
                    "Вы создали свой аккаунт примерно $dateStr.",
                    "You created your account around $dateStr."
                )
                Bound.BEFORE, Bound.AFTER -> BalgramLocale.tr(
                    "Вы создали свой аккаунт $dateStr.",
                    "You created your account $dateStr."
                )
            }
        }
        val firstName = user?.first_name?.trim().orEmpty()
        val displayName = when {
            firstName.isNotEmpty() -> firstName
            user != null -> UserObject.getUserName(user).trim().ifEmpty { BalgramLocale.tr("Пользователь", "User") }
            else -> BalgramLocale.tr("Пользователь", "User")
        }
        return when (est.bound) {
            Bound.APPROX -> BalgramLocale.tr(
                "$displayName создал(а) свой аккаунт примерно $dateStr.",
                "$displayName created their account around $dateStr."
            )
            Bound.BEFORE, Bound.AFTER -> BalgramLocale.tr(
                "$displayName создал(а) свой аккаунт $dateStr.",
                "$displayName created their account $dateStr."
            )
        }
    }

    @JvmStatic
    fun createCalendarDrawable(accentColor: Int): Drawable? {
        val ctx = ApplicationLoader.applicationContext ?: return null
        val drawable = ContextCompat.getDrawable(ctx, R.drawable.msg_calendar2)?.mutate() ?: return null
        drawable.colorFilter = PorterDuffColorFilter(accentColor, PorterDuff.Mode.SRC_IN)
        return drawable
    }

    @JvmStatic
    fun dismissTooltip(parentFrame: FrameLayout?) {
        if (parentFrame == null) return
        val holder = activeTooltips.remove(parentFrame) ?: return
        try {
            holder.hintView.hide(true)
            holder.listViewRef?.get()?.let { lv ->
                holder.scrollListener?.let { lv.removeOnScrollListener(it) }
            }
            parentFrame.removeOnAttachStateChangeListener(holder.attachListener)
            parentFrame.removeView(holder.touchCatcher)
            AndroidUtilities.runOnUIThread({
                try {
                    parentFrame.removeView(holder.hintView)
                } catch (_: Throwable) {
                }
            }, 380L)
        } catch (_: Throwable) {
        }
    }

    private fun resolveTooltipBgColor(resourcesProvider: Theme.ResourcesProvider?): Int {
        val undoBg = Theme.getColor(Theme.key_undo_background, resourcesProvider)
        if (PureUiStyleHelper.isMinimalPill()) {
            val surface = PureUiStyleHelper.getElevatedSurfaceColor()
            if (surface != 0) return surface
        }
        return if (undoBg != 0) undoBg else 0xF0222226.toInt()
    }

    private fun resolveTooltipTextColor(bgColor: Int, resourcesProvider: Theme.ResourcesProvider?): Int {
        if (PureUiStyleHelper.isMinimalPill()) {
            return PureThemePalette.contrastOnColor(bgColor)
        }
        val infoColor = Theme.getColor(Theme.key_undo_infoColor, resourcesProvider)
        return if (infoColor != 0 && ColorUtils.calculateContrast(infoColor or 0xFF000000.toInt(), bgColor or 0xFF000000.toInt()) >= 3.2) {
            infoColor
        } else {
            PureThemePalette.contrastOnColor(bgColor)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    @JvmStatic
    fun showRegDateTooltip(
        fragment: BaseFragment?,
        anchorView: View?,
        parentFrame: FrameLayout?,
        listView: RecyclerView?,
        user: TLRPC.User?,
        isSelf: Boolean,
        resourcesProvider: Theme.ResourcesProvider?
    ) {
        val context = fragment?.parentActivity ?: return
        if (anchorView == null || parentFrame == null || user == null || user.id <= 0L) return

        // Re-tapping while visible toggles it off cleanly
        val existing = activeTooltips[parentFrame]
        if (existing != null && existing.hintView.isShowing) {
            dismissTooltip(parentFrame)
            return
        }
        dismissTooltip(parentFrame)

        val bgColor = resolveTooltipBgColor(resourcesProvider)
        val textColor = resolveTooltipTextColor(bgColor, resourcesProvider)
        val message = formatTooltipText(user, isSelf)

        val touchCatcher = View(context).apply {
            isClickable = false
            isFocusable = false
            setOnTouchListener { _, ev ->
                if (ev.action == MotionEvent.ACTION_DOWN) {
                    dismissTooltip(parentFrame)
                }
                // Never swallow touches so scrolling/tapping other rows keeps working immediately
                false
            }
        }

        val hint = HintView2(context, HintView2.DIRECTION_TOP)
            .setMultilineText(true)
            .setTextAlign(Layout.Alignment.ALIGN_NORMAL)
            .setMaxWidth(280f)
            .setDuration(TOOLTIP_DURATION_MS)
            .setHideByTouch(true)
            .useScale(true)
            .setRounding(12f)
            .setInnerPadding(13f, 8f, 13f, 9f)
            .setAnchorGap(AndroidUtilities.dp(2f).toFloat())
            .setTextSize(13.5f)
            .setBgColor(bgColor)
            .setTextColor(textColor)
            .setShadow(AndroidUtilities.dp(6f).toFloat(), 0f, AndroidUtilities.dp(2f).toFloat(), 0x33000000)
            .setText(message)
        hint.setPadding(AndroidUtilities.dp(12f), AndroidUtilities.dp(4f), AndroidUtilities.dp(12f), AndroidUtilities.dp(8f))
        hint.setOnHiddenListener {
            val cur = activeTooltips[parentFrame]
            if (cur != null && cur.hintView === hint) {
                dismissTooltip(parentFrame)
            }
        }

        val scrollListener = if (listView != null) {
            object : RecyclerView.OnScrollListener() {
                override fun onScrollStateChanged(recyclerView: RecyclerView, newState: Int) {
                    if (newState != RecyclerView.SCROLL_STATE_IDLE) {
                        dismissTooltip(parentFrame)
                    }
                }
            }
        } else {
            null
        }

        val attachListener = object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {}
            override fun onViewDetachedFromWindow(v: View) {
                dismissTooltip(parentFrame)
            }
        }

        val holder = TooltipHolder(
            hintView = hint,
            touchCatcher = touchCatcher,
            listViewRef = listView?.let { WeakReference(it) },
            scrollListener = scrollListener,
            attachListener = attachListener
        )
        activeTooltips[parentFrame] = holder
        parentFrame.addOnAttachStateChangeListener(attachListener)
        scrollListener?.let { listView?.addOnScrollListener(it) }

        parentFrame.addView(
            touchCatcher,
            LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT.toFloat())
        )
        parentFrame.addView(
            hint,
            LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, 150, Gravity.TOP or Gravity.FILL_HORIZONTAL)
        )
        hint.bringToFront()
        hint.showForView(anchorView, true)
    }
}
