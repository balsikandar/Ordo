package com.ordo.takehome

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import androidx.core.content.ContextCompat
import kotlin.math.min

class A11ySpatialPreviewView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {

    private data class DrawElement(
        val bounds: A11yBounds,
        val label: String,
        val kind: A11yPreviewKind,
    )

    private var sourceFrame: A11yBounds? = null
    private var elements: List<DrawElement> = emptyList()

    private val framePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(1f)
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = dp(9f)
        isFakeBoldText = true
    }
    private val labelBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val screenBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = ContextCompat.getColor(context, R.color.page_bg)
    }

    fun setPreview(rows: List<A11yPreviewRow>, frame: A11yBounds?) {
        sourceFrame = frame
        elements = rows.mapNotNull { row ->
            val bounds = row.bounds?.takeIf { it.isValid() } ?: return@mapNotNull null
            val label = when {
                row.kind == A11yPreviewKind.SWITCH && !row.subtitle.isNullOrBlank() ->
                    "${row.title} (${row.subtitle})"
                row.title.length > 28 -> row.title.take(26) + "…"
                else -> row.title
            }
            DrawElement(bounds, label, row.kind)
        }.sortedByDescending { it.bounds.width * it.bounds.height }
        requestLayout()
        invalidate()
    }

    fun hasContent(): Boolean = elements.isNotEmpty() && sourceFrame != null

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val frame = sourceFrame
        val height = if (frame != null && frame.width > 0) {
            val aspect = frame.height.toFloat() / frame.width.toFloat()
            (width * aspect).toInt().coerceIn(dp(180f).toInt(), dp(420f).toInt())
        } else {
            dp(180f).toInt()
        }
        setMeasuredDimension(width, height)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val frame = sourceFrame ?: return
        if (elements.isEmpty() || frame.width <= 0 || frame.height <= 0) return

        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), screenBgPaint)

        val scale = min(width.toFloat() / frame.width, height.toFloat() / frame.height)
        val offsetX = (width - frame.width * scale) / 2f
        val offsetY = (height - frame.height * scale) / 2f

        framePaint.color = ContextCompat.getColor(context, R.color.card_border)
        canvas.drawRect(
            offsetX,
            offsetY,
            offsetX + frame.width * scale,
            offsetY + frame.height * scale,
            framePaint,
        )

        for (element in elements) {
            drawElement(canvas, element, frame, scale, offsetX, offsetY)
        }
    }

    private fun drawElement(
        canvas: Canvas,
        element: DrawElement,
        frame: A11yBounds,
        scale: Float,
        offsetX: Float,
        offsetY: Float,
    ) {
        val left = offsetX + (element.bounds.left - frame.left) * scale
        val top = offsetY + (element.bounds.top - frame.top) * scale
        val right = offsetX + (element.bounds.right - frame.left) * scale
        val bottom = offsetY + (element.bounds.bottom - frame.top) * scale
        if (right - left < dp(6f) || bottom - top < dp(6f)) return

        val rect = RectF(left, top, right, bottom)
        val strokeColor = colorForKind(element.kind)
        fillPaint.color = (strokeColor and 0x00FFFFFF) or 0x33000000
        framePaint.color = strokeColor
        canvas.drawRoundRect(rect, dp(3f), dp(3f), fillPaint)
        canvas.drawRoundRect(rect, dp(3f), dp(3f), framePaint)

        val boxH = rect.height()
        if (boxH < dp(14f)) return

        labelPaint.color = ContextCompat.getColor(context, R.color.text_primary)
        labelBgPaint.color = ContextCompat.getColor(context, R.color.white)
        val text = element.label
        val textW = labelPaint.measureText(text).coerceAtMost(rect.width() - dp(4f))
        val textX = rect.left + dp(2f)
        val textY = (rect.top + dp(10f)).coerceAtMost(rect.bottom - dp(2f))
        canvas.drawRect(
            textX - dp(1f),
            textY - dp(10f),
            textX + textW + dp(2f),
            textY + dp(2f),
            labelBgPaint,
        )
        canvas.drawText(text, textX, textY, labelPaint)
    }

    private fun colorForKind(kind: A11yPreviewKind): Int = when (kind) {
        A11yPreviewKind.SWITCH -> ContextCompat.getColor(context, R.color.chart_qwen_q8)
        A11yPreviewKind.BUTTON -> ContextCompat.getColor(context, R.color.chart_llama_q4)
        A11yPreviewKind.SECTION -> ContextCompat.getColor(context, R.color.text_secondary)
        A11yPreviewKind.ROW -> ContextCompat.getColor(context, R.color.green)
        A11yPreviewKind.SCREEN_TITLE -> ContextCompat.getColor(context, R.color.text_primary)
        A11yPreviewKind.TEXT -> ContextCompat.getColor(context, R.color.card_border)
    }

    private fun dp(value: Float): Float = value * resources.displayMetrics.density
}
