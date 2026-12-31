package com.balgram.pure.ui

import android.content.Context
import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import androidx.dynamicanimation.animation.DynamicAnimation
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce
import androidx.recyclerview.widget.RecyclerView
import com.balgram.pure.config.BalgramConfig
import org.telegram.messenger.AndroidUtilities

/**
 * Two-finger pinch-to-resize helper for EmojiView's emoji, stickers, and GIF grids.
 * - Never intercepts single-finger gestures so vertical scroll & tab swiping stay untouched.
 * - Spread fingers -> fewer columns (larger items); pinch in -> more columns (smaller items).
 * - Light haptic feedback and subtle spring settle on every column step change.
 * - Persists column counts directly in BalgramConfig (no extra settings toggles).
 */
class EmojiGridPinchHelper(
    context: Context,
    private val targetView: View,
    private val minCols: Int,
    private val maxCols: Int,
    private val currentColsProvider: () -> Int,
    private val onColsChanged: (Int) -> Unit
) {

    fun interface IntProvider {
        fun get(): Int
    }

    fun interface IntConsumer {
        fun accept(value: Int)
    }

    companion object {
        const val MIN_EMOJI_COLS = 4
        const val MAX_EMOJI_COLS = 9
        const val MIN_STICKERS_COLS = 4
        const val MAX_STICKERS_COLS = 9
        const val MIN_GIF_COLS = 2
        const val MAX_GIF_COLS = 5

        private const val SPREAD_STEP_FACTOR = 1.17f
        private const val PINCH_STEP_FACTOR = 0.85f

        @JvmStatic
        fun createForEmoji(view: View, currentCols: IntProvider, onChanged: IntConsumer): EmojiGridPinchHelper =
            EmojiGridPinchHelper(
                view.context,
                view,
                MIN_EMOJI_COLS,
                MAX_EMOJI_COLS,
                { currentCols.get() },
                { onChanged.accept(it) }
            )

        @JvmStatic
        fun createForStickers(view: View, currentCols: IntProvider, onChanged: IntConsumer): EmojiGridPinchHelper =
            EmojiGridPinchHelper(
                view.context,
                view,
                MIN_STICKERS_COLS,
                MAX_STICKERS_COLS,
                { currentCols.get() },
                { onChanged.accept(it) }
            )

        @JvmStatic
        fun createForGifs(view: View, currentCols: IntProvider, onChanged: IntConsumer): EmojiGridPinchHelper =
            EmojiGridPinchHelper(
                view.context,
                view,
                MIN_GIF_COLS,
                MAX_GIF_COLS,
                { currentCols.get() },
                { onChanged.accept(it) }
            )

        @JvmStatic
        fun resolveEmojiSpanCount(widthPx: Int): Int {
            val saved = BalgramConfig.getEmojiGridCols()
            if (saved in MIN_EMOJI_COLS..MAX_EMOJI_COLS) return saved
            return Math.max(1, widthPx / AndroidUtilities.dp(if (AndroidUtilities.isTablet()) 60f else 45f))
        }

        @JvmStatic
        fun resolveStickersSpanCount(widthPx: Int): Int {
            val saved = BalgramConfig.getStickersGridCols()
            if (saved in MIN_STICKERS_COLS..MAX_STICKERS_COLS) return saved
            return Math.max(1, widthPx / AndroidUtilities.dp(72f))
        }

        @JvmStatic
        fun resolveGifPreferredRowSize(viewPortWidthPx: Float, defaultSizePx: Int): Int {
            val saved = BalgramConfig.getGifsGridCols()
            if (saved !in MIN_GIF_COLS..MAX_GIF_COLS || viewPortWidthPx <= 0f) {
                return defaultSizePx
            }
            // Average GIF aspect ratio ~1.25; compute row height so roughly `saved` GIFs fill each row
            val targetWidth = viewPortWidthPx / saved.toFloat()
            return (targetWidth / 1.25f).toInt().coerceIn(AndroidUtilities.dp(44f), AndroidUtilities.dp(240f))
        }

        @JvmStatic
        fun currentGifColsFallback(viewPortWidthPx: Int): Int {
            val saved = BalgramConfig.getGifsGridCols()
            if (saved in MIN_GIF_COLS..MAX_GIF_COLS) return saved
            val est = (viewPortWidthPx / AndroidUtilities.dp(125f).toFloat()).toInt()
            return est.coerceIn(MIN_GIF_COLS, MAX_GIF_COLS)
        }
    }

    private var cumulativeScale = 1f
    private var pinchInProgress = false
    private var scaleSpringX: SpringAnimation? = null
    private var scaleSpringY: SpringAnimation? = null

    private val detector = ScaleGestureDetector(context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScaleBegin(detector: ScaleGestureDetector): Boolean {
            cumulativeScale = 1f
            pinchInProgress = true
            targetView.parent?.requestDisallowInterceptTouchEvent(true)
            return true
        }

        override fun onScale(detector: ScaleGestureDetector): Boolean {
            val factor = detector.scaleFactor
            if (!factor.isFinite() || factor <= 0f) return false
            cumulativeScale *= factor

            val current = currentColsProvider().coerceIn(minCols, maxCols)
            var next = current
            var zoomIn = false

            if (cumulativeScale >= SPREAD_STEP_FACTOR) {
                // Spreading fingers -> larger items -> fewer columns
                next = (current - 1).coerceAtLeast(minCols)
                cumulativeScale = 1f
                zoomIn = true
            } else if (cumulativeScale <= PINCH_STEP_FACTOR) {
                // Pinching in -> smaller items -> more columns
                next = (current + 1).coerceAtMost(maxCols)
                cumulativeScale = 1f
                zoomIn = false
            }

            if (next != current) {
                triggerStepFeedback(zoomIn)
                onColsChanged(next)
            }
            return true
        }

        override fun onScaleEnd(detector: ScaleGestureDetector) {
            cumulativeScale = 1f
            pinchInProgress = false
            targetView.parent?.requestDisallowInterceptTouchEvent(false)
        }
    })

    init {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.KITKAT) {
            detector.isQuickScaleEnabled = false
        }
    }

    /**
     * Call from RecyclerView.onInterceptTouchEvent (always before super).
     * Returns true ONLY while an active 2-finger pinch is consuming the gesture.
     */
    fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        if (ev.pointerCount >= 2 || pinchInProgress) {
            targetView.parent?.requestDisallowInterceptTouchEvent(true)
            detector.onTouchEvent(ev)
            if (ev.actionMasked == MotionEvent.ACTION_UP || ev.actionMasked == MotionEvent.ACTION_CANCEL) {
                pinchInProgress = false
                cumulativeScale = 1f
                targetView.parent?.requestDisallowInterceptTouchEvent(false)
            }
            return pinchInProgress || ev.pointerCount >= 2
        }
        return false
    }

    /**
     * Call from RecyclerView.onTouchEvent when onInterceptTouchEvent claimed the gesture.
     */
    fun onTouchEvent(ev: MotionEvent): Boolean {
        if (ev.pointerCount >= 2 || pinchInProgress) {
            targetView.parent?.requestDisallowInterceptTouchEvent(true)
            detector.onTouchEvent(ev)
            if (ev.actionMasked == MotionEvent.ACTION_UP ||
                ev.actionMasked == MotionEvent.ACTION_CANCEL ||
                ev.actionMasked == MotionEvent.ACTION_POINTER_UP && ev.pointerCount <= 2
            ) {
                if (ev.actionMasked != MotionEvent.ACTION_POINTER_UP) {
                    pinchInProgress = false
                    cumulativeScale = 1f
                    targetView.parent?.requestDisallowInterceptTouchEvent(false)
                }
            }
            return true
        }
        return false
    }

    fun isPinching(): Boolean = pinchInProgress

    private fun triggerStepFeedback(zoomIn: Boolean) {
        val constant = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            HapticFeedbackConstants.CLOCK_TICK
        } else {
            HapticFeedbackConstants.VIRTUAL_KEY
        }
        try {
            targetView.performHapticFeedback(constant, HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING)
        } catch (_: Throwable) {
            try {
                targetView.performHapticFeedback(constant)
            } catch (_: Throwable) {
            }
        }
        // Smooth subtle spring pulse so column change feels elastic instead of abrupt
        if (targetView is RecyclerView) {
            val startScale = if (zoomIn) 0.965f else 1.035f
            targetView.scaleX = startScale
            targetView.scaleY = startScale
            scaleSpringX?.cancel()
            scaleSpringY?.cancel()
            scaleSpringX = SpringAnimation(targetView, DynamicAnimation.SCALE_X, 1f).apply {
                spring = SpringForce(1f).setDampingRatio(0.76f).setStiffness(420f)
                start()
            }
            scaleSpringY = SpringAnimation(targetView, DynamicAnimation.SCALE_Y, 1f).apply {
                spring = SpringForce(1f).setDampingRatio(0.76f).setStiffness(420f)
                start()
            }
        }
    }
}
