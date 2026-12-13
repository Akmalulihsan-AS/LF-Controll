package com.lftuner.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.util.AttributeSet
import android.view.View
import androidx.core.content.ContextCompat

class PositionGraphView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private val maxPoints = 200
    private val history = ArrayDeque<Float>(maxPoints)

    private val zeroPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.border)
        strokeWidth = resources.displayMetrics.density
    }
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.accent)
        style = Paint.Style.STROKE
        strokeWidth = 2f * resources.displayMetrics.density
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
    }
    private val path = Path()

    fun addPoint(pos: Float) {
        if (history.size >= maxPoints) history.removeFirst()
        history.addLast(pos.coerceIn(-4.5f, 4.5f))
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val midY = h / 2f
        canvas.drawLine(0f, midY, w, midY, zeroPaint)

        if (history.size < 2) return
        path.reset()
        val pad = 4f * resources.displayMetrics.density
        val scaleY = (midY - pad) / 4.5f
        val stepX = w / (maxPoints - 1).toFloat()

        history.forEachIndexed { idx, p ->
            val x = idx * stepX
            val y = midY - p * scaleY
            if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        canvas.drawPath(path, linePaint)
    }
}
