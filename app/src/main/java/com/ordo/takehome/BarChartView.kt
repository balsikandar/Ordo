package com.ordo.takehome

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import androidx.core.content.ContextCompat
import kotlin.math.ceil
import kotlin.math.max

data class BarEntry(
    val label: String,
    val value: Float,
    val color: Int,
)

class BarChartView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : View(context, attrs, defStyleAttr) {

    var chartTitle: String = ""
        set(value) {
            field = value
            invalidate()
        }
    var unitLabel: String = ""
        set(value) {
            field = value
            invalidate()
        }
    var bars: List<BarEntry> = emptyList()
        set(value) {
            field = value
            invalidate()
        }

    private val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.text_primary)
        textSize = sp(13f)
        isFakeBoldText = true
    }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.text_secondary)
        textSize = sp(9f)
    }
    private val valuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.text_primary)
        textSize = sp(9f)
        textAlign = Paint.Align.CENTER
    }
    private val axisPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.card_border)
        strokeWidth = dp(1f)
    }
    private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val h = dp(220f).toInt()
        super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY))
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (bars.isEmpty()) {
            canvas.drawText("No data yet", dp(16f), dp(40f), titlePaint)
            return
        }
        var y = dp(8f)
        if (chartTitle.isNotBlank()) {
            canvas.drawText(chartTitle, dp(4f), y + titlePaint.textSize, titlePaint)
            y += titlePaint.textSize + dp(10f)
        }
        val chartTop = y
        val chartBottom = height - dp(52f)
        val chartLeft = dp(8f)
        val chartRight = width - dp(8f)
        val maxVal = max(bars.maxOf { it.value }, 0.001f)
        val niceMax = niceCeil(maxVal)
        canvas.drawLine(chartLeft, chartBottom, chartRight, chartBottom, axisPaint)
        if (unitLabel.isNotBlank()) {
            canvas.drawText(unitLabel, chartLeft, chartTop - dp(2f), labelPaint)
        }
        val barCount = bars.size
        val gap = dp(6f)
        val totalGap = gap * (barCount + 1)
        val barWidth = ((chartRight - chartLeft) - totalGap) / barCount
        bars.forEachIndexed { index, bar ->
            val left = chartLeft + gap + index * (barWidth + gap)
            val barHeight = ((bar.value / niceMax) * (chartBottom - chartTop - dp(16f))).coerceAtLeast(dp(2f))
            val top = chartBottom - barHeight
            barPaint.color = bar.color
            canvas.drawRoundRect(RectF(left, top, left + barWidth, chartBottom), dp(4f), dp(4f), barPaint)
            val valueText = if (unitLabel.contains("tok/s", true)) {
                "%.1f".format(bar.value)
            } else {
                "%.1f".format(bar.value)
            }
            canvas.drawText(valueText, left + barWidth / 2f, top - dp(4f), valuePaint)
            drawWrappedLabel(canvas, bar.label, left + barWidth / 2f, chartBottom + dp(12f), barWidth)
        }
    }

    private fun drawWrappedLabel(canvas: Canvas, text: String, cx: Float, cy: Float, maxWidth: Float) {
        val words = text.split(' ')
        var line = ""
        var lineY = cy
        for (word in words) {
            val test = if (line.isEmpty()) word else "$line $word"
            if (labelPaint.measureText(test) <= maxWidth) {
                line = test
            } else {
                if (line.isNotEmpty()) {
                    canvas.drawText(line, cx, lineY, centered(labelPaint, cx))
                    lineY += labelPaint.textSize + dp(2f)
                }
                line = word
            }
        }
        if (line.isNotEmpty()) {
            canvas.drawText(line, cx, lineY, centered(labelPaint, cx))
        }
    }

    private fun centered(paint: Paint, cx: Float): Paint {
        paint.textAlign = Paint.Align.CENTER
        return paint
    }

    private fun niceCeil(v: Float): Float {
        if (v <= 0f) return 1f
        val steps = floatArrayOf(1f, 2f, 5f, 10f, 20f, 30f, 50f, 75f, 100f, 150f, 200f)
        for (s in steps) if (v <= s) return s
        return kotlin.math.ceil(v / 50f) * 50f
    }

    private fun dp(v: Float): Float = v * resources.displayMetrics.density
    private fun sp(v: Float): Float = v * resources.displayMetrics.scaledDensity
}
