package com.balgram.pure.ui.theme

import androidx.recyclerview.widget.RecyclerView
import com.balgram.pure.config.BalgramConfig
import org.telegram.messenger.AndroidUtilities
import kotlin.math.abs

/**
 * Scroll-threshold controller for the Minimal Pill floating bottom dock.
 * Requires sustained downward manual scroll (>= 56dp) before hiding the dock,
 * preventing jitter on light touches or micro-scrolls.
 * Respects BalgramConfig.KEY_DOCK_KEEP_VISIBLE_ON_SCROLL and never affects Classic Design.
 */
class PureDockScrollController {

    companion object {
        private const val HIDE_THRESHOLD_DP = 56f
        private const val SHOW_THRESHOLD_DP = 24f
        private const val MICRO_DELTA_DP = 1f
    }

    private var accumDownPx = 0
    private var accumUpPx = 0
    private var hiddenByScroll = false

    fun isHiddenByScroll(): Boolean {
        if (!PureUiStyleHelper.isMinimalPill() || BalgramConfig.isDockKeepVisibleOnScroll()) {
            return false
        }
        return hiddenByScroll
    }

    fun reset() {
        accumDownPx = 0
        accumUpPx = 0
        hiddenByScroll = false
    }

    /**
     * Feeds vertical scroll delta from DialogsActivity's primary RecyclerView.
     * Returns true when visibility state changed and caller should re-sync the dock.
     */
    fun onScrolled(recyclerView: RecyclerView?, dy: Int, manualScroll: Boolean): Boolean {
        if (!PureUiStyleHelper.isMinimalPill() || BalgramConfig.isDockKeepVisibleOnScroll()) {
            if (hiddenByScroll) {
                reset()
                return true
            }
            return false
        }
        if (recyclerView == null) return false

        // Always keep visible when scrolled back to top or list is non-scrollable
        if (!recyclerView.canScrollVertically(-1)) {
            if (hiddenByScroll || accumDownPx != 0) {
                reset()
                return true
            }
            return false
        }

        // Ignore micro-jitter and programmatic jumps
        val minDelta = AndroidUtilities.dp(MICRO_DELTA_DP)
        if (!manualScroll || abs(dy) < minDelta) return false

        val hideThreshold = AndroidUtilities.dp(HIDE_THRESHOLD_DP)
        val showThreshold = AndroidUtilities.dp(SHOW_THRESHOLD_DP)

        if (dy > 0) {
            accumUpPx = 0
            accumDownPx += dy
            if (!hiddenByScroll && accumDownPx >= hideThreshold) {
                hiddenByScroll = true
                accumDownPx = 0
                return true
            }
        } else {
            accumDownPx = 0
            accumUpPx += -dy
            if (hiddenByScroll && accumUpPx >= showThreshold) {
                hiddenByScroll = false
                accumUpPx = 0
                return true
            }
        }
        return false
    }
}
