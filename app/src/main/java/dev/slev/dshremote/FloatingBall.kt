package dev.slev.dshremote

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.animation.DecelerateInterpolator
import androidx.appcompat.widget.AppCompatImageView
import kotlin.math.hypot

class FloatingBall @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : AppCompatImageView(context, attrs, defStyleAttr) {

    var onPositionChanged: ((side: Int, fractionY: Float) -> Unit)? = null

    private val handler = Handler(Looper.getMainLooper())
    private val collapseRunnable = Runnable { collapse() }
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private val verticalInset = 8f * resources.displayMetrics.density

    private var side = 1
    private var fractionY = 0.75f
    private var collapsed = false
    private var dragging = false
    private var revealTouch = false
    private var downRawX = 0f
    private var downRawY = 0f
    private var dragStartX = 0f
    private var dragStartY = 0f

    fun applyPosition(newSide: Int, newFractionY: Float) {
        side = if (newSide < 0) -1 else 1
        fractionY = newFractionY.coerceIn(0f, 1f)
        collapsed = false
        if (width > 0) applyTranslation(animate = false)
    }

    fun reapplyPosition() {
        if (!dragging && width > 0) applyTranslation(animate = false)
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        if (!dragging) applyTranslation(animate = false)
    }

    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        handler.removeCallbacks(collapseRunnable)
        collapsed = false
        if (width > 0) applyTranslation(animate = false)
        if (isVisible) scheduleCollapse()
    }

    override fun onDetachedFromWindow() {
        handler.removeCallbacks(collapseRunnable)
        animate().cancel()
        super.onDetachedFromWindow()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                handler.removeCallbacks(collapseRunnable)
                parent?.requestDisallowInterceptTouchEvent(true)
                if (collapsed) {
                    revealTouch = true
                    dragging = false
                    collapsed = false
                    isPressed = true
                    applyTranslation(animate = true)
                    return true
                }
                revealTouch = false
                downRawX = event.rawX
                downRawY = event.rawY
                dragStartX = translationX
                dragStartY = translationY
                dragging = false
                isPressed = true
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                if (revealTouch) return true
                val dx = event.rawX - downRawX
                val dy = event.rawY - downRawY
                if (!dragging && hypot(dx, dy) > touchSlop) {
                    dragging = true
                    isPressed = false
                    animate().cancel()
                }
                if (dragging) {
                    val parent = parent as? View
                    if (parent != null) {
                        val xRange = horizontalBounds(parent)
                        val yRange = verticalBounds(parent)
                        translationX = (dragStartX + dx)
                            .coerceIn(xRange.first - left, xRange.second - left)
                        translationY = (dragStartY + dy)
                            .coerceIn(yRange.first - top, yRange.second - top)
                    }
                }
                return true
            }

            MotionEvent.ACTION_UP -> {
                parent?.requestDisallowInterceptTouchEvent(false)
                isPressed = false
                if (revealTouch) {
                    revealTouch = false
                    isPressed = false
                    scheduleCollapse()
                    return true
                }
                if (dragging) {
                    dragging = false
                    snapToNearestEdge()
                } else {
                    performClick()
                    scheduleCollapse()
                }
                return true
            }

            MotionEvent.ACTION_CANCEL -> {
                parent?.requestDisallowInterceptTouchEvent(false)
                isPressed = false
                revealTouch = false
                if (dragging) {
                    dragging = false
                    snapToNearestEdge()
                } else {
                    scheduleCollapse()
                }
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    private fun snapToNearestEdge() {
        val parent = parent as? View ?: return
        val contentLeft = parent.paddingLeft
        val contentRight = parent.width - parent.paddingRight
        val centerX = left + translationX + width / 2f
        side = if (centerX < (contentLeft + contentRight) / 2f) -1 else 1
        updateFractionFromPosition(parent)
        onPositionChanged?.invoke(side, fractionY)
        collapsed = false
        applyTranslation(animate = true)
        scheduleCollapse()
    }

    private fun updateFractionFromPosition(parent: View) {
        val yRange = verticalBounds(parent)
        fractionY = if (yRange.second <= yRange.first) {
            0f
        } else {
            (((top + translationY) - yRange.first) / (yRange.second - yRange.first))
                .coerceIn(0f, 1f)
        }
    }

    private fun collapse() {
        if (collapsed || dragging || !isShown) return
        collapsed = true
        applyTranslation(animate = true)
    }

    private fun scheduleCollapse() {
        handler.removeCallbacks(collapseRunnable)
        if (!collapsed && !dragging && isShown) {
            handler.postDelayed(collapseRunnable, IDLE_MILLIS)
        }
    }

    private fun applyTranslation(animate: Boolean) {
        val parent = parent as? View ?: return
        if (parent.width == 0 || parent.height == 0) return
        val xRange = horizontalBounds(parent)
        val yRange = verticalBounds(parent)
        val baseX = if (side < 0) xRange.first else xRange.second
        val collapsedOffset = if (collapsed) side * width * COLLAPSED_SHIFT else 0f
        val targetX = baseX + collapsedOffset - left
        val targetY = yRange.first + (yRange.second - yRange.first) * fractionY - top
        val targetAlpha = if (collapsed) COLLAPSED_ALPHA else 1f
        if (animate) {
            animate()
                .translationX(targetX)
                .translationY(targetY)
                .alpha(targetAlpha)
                .setDuration(ANIMATION_MILLIS)
                .setInterpolator(DecelerateInterpolator())
                .start()
        } else {
            animate().cancel()
            translationX = targetX
            translationY = targetY
            alpha = targetAlpha
        }
    }

    private fun horizontalBounds(parent: View): Pair<Float, Float> {
        val min = parent.paddingLeft.toFloat()
        val max = (parent.width - parent.paddingRight - width).toFloat()
        return min to maxOf(min, max)
    }

    private fun verticalBounds(parent: View): Pair<Float, Float> {
        val min = parent.paddingTop + verticalInset
        val max = parent.height - parent.paddingBottom - height - verticalInset
        return min to maxOf(min, max)
    }

    companion object {
        private const val IDLE_MILLIS = 3_000L
        private const val ANIMATION_MILLIS = 220L
        private const val COLLAPSED_ALPHA = 0.55f
        private const val COLLAPSED_SHIFT = 0.45f
    }
}
