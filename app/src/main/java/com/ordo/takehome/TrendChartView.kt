package com.ordo.takehome

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.util.AttributeSet
import android.view.View
import androidx.core.content.ContextCompat
import kotlin.math.max

data class TrendSeries(
    val label: String,
    val color: Int,
    val values: List<Float>,
)

class TrendChartView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : View(context, attrs, defStyleAttr) {

    var chartTitle: String = ""
        set(value) {
            field = value
            invalidate()
        }
    var yUnit: String = ""
        set(value) {
            field = value
            invalidate()
        }
    var series: List<TrendSeries> = emptyList()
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
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(2f)
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val axisPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.card_border)
        strokeWidth = dp(1f)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val h = dp(220f).toInt()
        super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY))
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (series.isEmpty() || series.all { it.values.isEmpty() }) {
            canvas.drawText("Run “All models” a few times to see trends", dp(16f), dp(40f), titlePaint)
            return
        }
        var y = dp(8f)
        if (chartTitle.isNotBlank()) {
            canvas.drawText(chartTitle, dp(4f), y + titlePaint.textSize, titlePaint)
            y += titlePaint.textSize + dp(6f)
        }
        val legendY = y + labelPaint.textSize
        var legendX = dp(4f)
        for (s in series) {
            dotPaint.color = s.color
            canvas.drawCircle(legendX + dp(4f), legendY - dp(3f), dp(4f), dotPaint)
            canvas.drawText(s.label, legendX + dp(12f), legendY, labelPaint)
            legendX += labelPaint.measureText(s.label) + dp(18f)
        }
        y = legendY + dp(12f)
        val chartTop = y
        val chartBottom = height - dp(28f)
        val chartLeft = dp(28f)
        val chartRight = width - dp(8f)
        val pointCount = series.maxOf { it.values.size }
        if (pointCount < 1) return
        val allValues = series.flatMap { it.values }
        val maxVal = max(allValues.maxOrNull() ?: 1f, 0.001f)
        canvas.drawLine(chartLeft, chartBottom, chartRight, chartBottom, axisPaint)
        canvas.drawLine(chartLeft, chartTop, chartLeft, chartBottom, axisPaint)
        if (yUnit.isNotBlank()) {
            canvas.drawText(yUnit, dp(4f), chartTop + labelPaint.textSize, labelPaint)
        }
        for (s in series) {
            if (s.values.isEmpty()) continue
            linePaint.color = s.color
            dotPaint.color = s.color
            val path = Path()
            s.values.forEachIndexed { i, value ->
                val x = chartLeft + (chartRight - chartLeft) * (i.toFloat() / max(pointCount - 1, 1))
                val yPos = chartBottom - (value / maxVal) * (chartBottom - chartTop - dp(8f))
                if (i == 0) path.moveTo(x, yPos) else path.lineTo(x, yPos)
                canvas.drawCircle(x, yPos, dp(3f), dotPaint)
            }
            canvas.drawPath(path, linePaint)
        }
        for (i in 0 until pointCount) {
            val x = chartLeft + (chartRight - chartLeft) * (i.toFloat() / max(pointCount - 1, 1))
            canvas.drawText("${i + 1}", x, chartBottom + dp(14f), centered(labelPaint))
        }
        canvas.drawText("run →", chartRight - labelPaint.measureText("run →"), chartBottom + dp(14f), labelPaint)
    }

    private fun centered(paint: Paint): Paint {
        paint.textAlign = Paint.Align.CENTER
        return paint
    }

    private fun dp(v: Float): Float = v * resources.displayMetrics.density
    private fun sp(v: Float): Float = v * resources.displayMetrics.scaledDensity
}
