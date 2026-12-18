package com.lftuner.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import androidx.core.content.ContextCompat

class SensorBarView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private val values = IntArray(8) { 0 }
    private var threshold: Int = 128
    private var position: Float = 0f

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.bg)
        style = Paint.Style.FILL
    }
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.border)
        style = Paint.Style.STROKE
        strokeWidth = dp(1f)
    }
    private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.bar_default)
        style = Paint.Style.FILL
    }
    private val hotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.hot)
        style = Paint.Style.FILL
    }
    private val thrPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.accent)
        style = Paint.Style.STROKE
        strokeWidth = dp(2f)
        pathEffect = DashPathEffect(floatArrayOf(dp(6f), dp(4f)), 0f)
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.text_muted)
        textSize = dp(11f)
        textAlign = Paint.Align.CENTER
    }
    private val centerLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.border)
        strokeWidth = dp(2f)
    }
    private val rect = RectF()
    private val needlePath = Path()

    private fun dp(v: Float): Float = v * resources.displayMetrics.density

    fun updateSensors(newVals: IntArray, pos: Float) {
        for (i in 0 until minOf(8, newVals.size)) {
            values[i] = newVals[i].coerceIn(0, 255)
        }
        position = pos
        invalidate()
    }

    fun setThreshold(thr: Int) {
        threshold = thr.coerceIn(0, 255)
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val needleAreaH = dp(24f)
        val barsH = h - needleAreaH - dp(4f)
        val gap = dp(6f)
        val barW = (w - gap * 7f) / 8f
        val radius = dp(4f)

        for (i in 0 until 8) {
            val left = i * (barW + gap)
            val right = left + barW
            rect.set(left, 0f, right, barsH)
            canvas.drawRoundRect(rect, radius, radius, bgPaint)

            val ratio = values[i] / 255f
            val fillH = barsH * ratio
            if (fillH > 0.5f) {
                rect.set(left, barsH - fillH, right, barsH)
                canvas.drawRoundRect(rect, radius, radius, if (values[i] > threshold) hotPaint else barPaint)
            }

            rect.set(left, 0f, right, barsH)
            canvas.drawRoundRect(rect, radius, radius, borderPaint)
            canvas.drawText(i.toString(), (left + right) / 2f, dp(13f), textPaint)
        }

        // Dashed threshold line
        val thrY = barsH * (1f - threshold / 255f)
        canvas.drawLine(0f, thrY, w, thrY, thrPaint)

        // Position needle bar
        val needleTop = barsH + dp(6f)
        val centerX = w / 2f
        canvas.drawLine(centerX, needleTop, centerX, h, centerLinePaint)

        val norm = ((position + 3.5f) / 7.0f).coerceIn(0f, 1f)
        val nx = norm * w
        val triHalf = dp(8f)
        needlePath.reset()
        needlePath.moveTo(nx, needleTop)
        needlePath.lineTo(nx - triHalf, needleTop + dp(14f))
        needlePath.lineTo(nx + triHalf, needleTop + dp(14f))
        needlePath.close()
        canvas.drawPath(needlePath, hotPaint)
    }
}
