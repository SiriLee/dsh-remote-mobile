package dev.slev.dshremote

import android.content.Context
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import androidx.appcompat.widget.AppCompatImageView
import kotlin.math.hypot

class EdgeHandle @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : AppCompatImageView(context, attrs, defStyleAttr) {

    var onPositionChanged: ((Float) -> Unit)? = null

    private var fractionY = 0.5f
    private var downRawX = 0f
    private var downRawY = 0f
    private var dragStartTranslationY = 0f
    private var dragging = false
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private val edgeInset = 8f * resources.displayMetrics.density

    fun applyFraction(value: Float) {
        fractionY = value.coerceIn(0f, 1f)
        position()
    }

    fun reapplyPosition() {
        position()
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        position()
    }

    private fun position() {
        val parent = parent as? View ?: return
        if (parent.width == 0 || parent.height == 0 || width == 0) return
        translationX = (parent.width - parent.paddingRight - width - left).toFloat()
        val yRange = verticalBounds(parent)
        translationY = yRange.first + (yRange.second - yRange.first) * fractionY - top
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downRawX = event.rawX
                downRawY = event.rawY
                dragStartTranslationY = translationY
                dragging = false
                isPressed = true
                parent?.requestDisallowInterceptTouchEvent(true)
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                if (!dragging && hypot(event.rawX - downRawX, event.rawY - downRawY) > touchSlop) {
                    dragging = true
                    isPressed = false
                }
                if (dragging) {
                    val parent = parent as? View
                    if (parent != null) {
                        val yRange = verticalBounds(parent)
                        translationY = (dragStartTranslationY + event.rawY - downRawY)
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
                    onPositionChanged?.invoke(fractionY)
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
        val yRange = verticalBounds(parent)
        fractionY = if (yRange.second <= yRange.first) {
            0f
        } else {
            (((top + translationY) - yRange.first) / (yRange.second - yRange.first)).coerceIn(0f, 1f)
        }
    }

    private fun verticalBounds(parent: View): Pair<Float, Float> {
        val min = parent.paddingTop + edgeInset
        val max = parent.height - parent.paddingBottom - height - edgeInset
        return min to maxOf(min, max)
    }
}
