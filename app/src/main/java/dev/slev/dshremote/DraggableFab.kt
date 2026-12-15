package dev.slev.dshremote

import android.content.Context
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import androidx.appcompat.widget.AppCompatImageView
import kotlin.math.hypot

/**
 * Circular floating menu button that can be dragged inside its parent's
 * padded content area. Its position is expressed as a fraction of the
 * available travel so it survives rotation and keyboard insets.
 */
class DraggableFab @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : AppCompatImageView(context, attrs, defStyleAttr) {

    var onPositionChanged: ((Float, Float) -> Unit)? = null

    private var lastFraction: Pair<Float, Float>? = null
    private var downRawX = 0f
    private var downRawY = 0f
    private var dragStartTranslationX = 0f
    private var dragStartTranslationY = 0f
    private var dragging = false
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private val edgeInset = 8f * resources.displayMetrics.density

    fun applyFraction(fractionX: Float, fractionY: Float) {
        lastFraction = fractionX.coerceIn(0f, 1f) to fractionY.coerceIn(0f, 1f)
        positionFromFraction()
    }

    fun reapplyPosition() {
        positionFromFraction()
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        positionFromFraction()
    }

    private fun positionFromFraction() {
        val parent = parent as? View ?: return
        val fraction = lastFraction ?: return
        if (parent.width == 0 || parent.height == 0 || width == 0) return
        val xRange = horizontalBounds(parent)
        val yRange = verticalBounds(parent)
        val targetX = xRange.first + (xRange.second - xRange.first) * fraction.first
        val targetY = yRange.first + (yRange.second - yRange.first) * fraction.second
        translationX = targetX - left
        translationY = targetY - top
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downRawX = event.rawX
                downRawY = event.rawY
                dragStartTranslationX = translationX
                dragStartTranslationY = translationY
                dragging = false
                isPressed = true
                parent?.requestDisallowInterceptTouchEvent(true)
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                val dx = event.rawX - downRawX
                val dy = event.rawY - downRawY
                if (!dragging && hypot(dx, dy) > touchSlop) {
                    dragging = true
                    isPressed = false
                }
                if (dragging) {
                    val parent = parent as? View
                    if (parent != null) {
                        val xRange = horizontalBounds(parent)
                        val yRange = verticalBounds(parent)
                        translationX = (dragStartTranslationX + dx)
                            .coerceIn(xRange.first - left, xRange.second - left)
                        translationY = (dragStartTranslationY + dy)
                            .coerceIn(yRange.first - top, yRange.second - top)
                    }
                }
                return true
            }

            MotionEvent.ACTION_UP -> {
                parent?.requestDisallowInterceptTouchEvent(false)
                isPressed = false
                if (dragging) {
                    updateFractionFromPosition()
                    lastFraction?.let { onPositionChanged?.invoke(it.first, it.second) }
                } else {
                    performClick()
                }
                dragging = false
                return true
            }

            MotionEvent.ACTION_CANCEL -> {
                parent?.requestDisallowInterceptTouchEvent(false)
                isPressed = false
                dragging = false
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    private fun updateFractionFromPosition() {
        val parent = parent as? View ?: return
        val xRange = horizontalBounds(parent)
        val yRange = verticalBounds(parent)
        val absoluteX = left + translationX
        val absoluteY = top + translationY
        val fractionX = if (xRange.second <= xRange.first) {
            0f
        } else {
            ((absoluteX - xRange.first) / (xRange.second - xRange.first)).coerceIn(0f, 1f)
        }
        val fractionY = if (yRange.second <= yRange.first) {
            0f
        } else {
            ((absoluteY - yRange.first) / (yRange.second - yRange.first)).coerceIn(0f, 1f)
        }
        lastFraction = fractionX to fractionY
    }

    private fun horizontalBounds(parent: View): Pair<Float, Float> {
        val min = parent.paddingLeft + edgeInset
        val max = parent.width - parent.paddingRight - width - edgeInset
        return min to maxOf(min, max)
    }

    private fun verticalBounds(parent: View): Pair<Float, Float> {
        val min = parent.paddingTop + edgeInset
        val max = parent.height - parent.paddingBottom - height - edgeInset
        return min to maxOf(min, max)
    }
}
