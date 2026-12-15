package dev.slev.dshremote

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import android.view.animation.LinearInterpolator
import androidx.core.content.ContextCompat
import kotlin.math.min

/** Dims the camera preview outside a square viewfinder and animates a scan line. */
class ScannerOverlayView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {

    private val density = resources.displayMetrics.density
    private val dimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.scanner_dim)
        style = Paint.Style.FILL
    }
    private val bracketPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.scanner_accent)
        style = Paint.Style.STROKE
        strokeWidth = 4f * density
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.scanner_accent)
        alpha = 190
        strokeWidth = 2f * density
    }
    private val frame = RectF()
    private var progress = 0f
    private val animator = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 2_400L
        repeatCount = ValueAnimator.INFINITE
        repeatMode = ValueAnimator.RESTART
        interpolator = LinearInterpolator()
        addUpdateListener {
            progress = it.animatedValue as Float
            invalidate()
        }
    }

    override fun onSizeChanged(width: Int, height: Int, oldWidth: Int, oldHeight: Int) {
        super.onSizeChanged(width, height, oldWidth, oldHeight)
        val size = min(width, height) * 0.68f
        val left = (width - size) / 2f
        val top = (height - size) / 2f - height * 0.02f
        frame.set(left, top, left + size, top + size)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (frame.isEmpty) return
        val canvasWidth = width.toFloat()
        val canvasHeight = height.toFloat()

        canvas.drawRect(0f, 0f, canvasWidth, frame.top, dimPaint)
        canvas.drawRect(0f, frame.bottom, canvasWidth, canvasHeight, dimPaint)
        canvas.drawRect(0f, frame.top, frame.left, frame.bottom, dimPaint)
        canvas.drawRect(frame.right, frame.top, canvasWidth, frame.bottom, dimPaint)

        val corner = 28f * density
        drawCorner(canvas, frame.left, frame.top, corner, 1f, 1f)
        drawCorner(canvas, frame.right, frame.top, corner, -1f, 1f)
        drawCorner(canvas, frame.left, frame.bottom, corner, 1f, -1f)
        drawCorner(canvas, frame.right, frame.bottom, corner, -1f, -1f)

        val lineY = frame.top + frame.height() * progress
        canvas.drawLine(frame.left + 12f * density, lineY, frame.right - 12f * density, lineY, linePaint)
    }

    private fun drawCorner(canvas: Canvas, x: Float, y: Float, length: Float, dx: Float, dy: Float) {
        canvas.drawLine(x, y, x + length * dx, y, bracketPaint)
        canvas.drawLine(x, y, x, y + length * dy, bracketPaint)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        animator.start()
    }

    override fun onDetachedFromWindow() {
        animator.cancel()
        super.onDetachedFromWindow()
    }
}
