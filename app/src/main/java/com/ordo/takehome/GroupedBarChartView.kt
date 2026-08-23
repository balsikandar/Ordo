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

data class BarGroup(
    val label: String,
    val q4Value: Float?,
    val q8Value: Float?,
    val q4Color: Int,
    val q8Color: Int,
)

class GroupedBarChartView @JvmOverloads constructor(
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
    var groups: List<BarGroup> = emptyList()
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
        textAlign = Paint.Align.CENTER
    }
    private val valuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.text_primary)
        textSize = sp(8f)
        textAlign = Paint.Align.CENTER
    }
    private val axisPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.card_border)
        strokeWidth = dp(1f)
    }
    private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val h = dp(240f).toInt()
        super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY))
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (groups.isEmpty()) {
            canvas.drawText("No comparison data", dp(16f), dp(40f), titlePaint)
            return
        }
        var y = dp(8f)
        if (chartTitle.isNotBlank()) {
            canvas.drawText(chartTitle, dp(4f), y + titlePaint.textSize, titlePaint)
            y += titlePaint.textSize + dp(8f)
        }
        canvas.drawText("■ Q4   ■ Q8", dp(4f), y + labelPaint.textSize, labelPaint.apply { textAlign = Paint.Align.LEFT })
        y += labelPaint.textSize + dp(8f)
        if (unitLabel.isNotBlank()) {
            canvas.drawText(unitLabel, dp(4f), y, labelPaint.apply { textAlign = Paint.Align.LEFT })
            y += labelPaint.textSize + dp(4f)
        }
        val chartTop = y
        val chartBottom = height - dp(48f)
        val chartLeft = dp(8f)
        val chartRight = width - dp(8f)
        val maxVal = groups.flatMap { listOfNotNull(it.q4Value, it.q8Value) }.maxOrNull() ?: 1f
        val niceMax = niceCeil(maxVal)
        canvas.drawLine(chartLeft, chartBottom, chartRight, chartBottom, axisPaint)
        val groupCount = groups.size
        val groupGap = dp(10f)
        val groupWidth = ((chartRight - chartLeft) - groupGap * (groupCount + 1)) / groupCount
        groups.forEachIndexed { index, group ->
            val groupLeft = chartLeft + groupGap + index * (groupWidth + groupGap)
            val barGap = dp(4f)
            val barWidth = (groupWidth - barGap) / 2f
            drawBar(canvas, groupLeft, barWidth, chartTop, chartBottom, niceMax, group.q4Value, group.q4Color)
            drawBar(canvas, groupLeft + barWidth + barGap, barWidth, chartTop, chartBottom, niceMax, group.q8Value, group.q8Color)
            drawWrappedLabel(canvas, group.label, groupLeft + groupWidth / 2f, chartBottom + dp(14f), groupWidth)
        }
    }

    private fun drawBar(
        canvas: Canvas,
        left: Float,
        width: Float,
        top: Float,
        bottom: Float,
        maxVal: Float,
        value: Float?,
        color: Int,
    ) {
        if (value == null) return
        val barHeight = ((value / maxVal) * (bottom - top - dp(14f))).coerceAtLeast(dp(2f))
        val barTop = bottom - barHeight
        barPaint.color = color
        canvas.drawRoundRect(RectF(left, barTop, left + width, bottom), dp(3f), dp(3f), barPaint)
        canvas.drawText("%.1f".format(value), left + width / 2f, barTop - dp(3f), valuePaint)
    }

    private fun drawWrappedLabel(canvas: Canvas, text: String, cx: Float, cy: Float, maxWidth: Float) {
        labelPaint.textAlign = Paint.Align.CENTER
        canvas.drawText(text.replace('\n', ' '), cx, cy, labelPaint)
    }

    private fun niceCeil(v: Float): Float {
        if (v <= 0f) return 1f
        val steps = floatArrayOf(1f, 2f, 5f, 10f, 20f, 30f, 50f, 75f, 100f, 150f, 200f, 500f)
        for (s in steps) if (v <= s) return s
        return ceil(v / 50f) * 50f
    }

    private fun dp(v: Float): Float = v * resources.displayMetrics.density
    private fun sp(v: Float): Float = v * resources.displayMetrics.scaledDensity
}
