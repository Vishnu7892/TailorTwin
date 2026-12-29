package com.tailortwins.viste.ui.studio

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View

class GarmentChartView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private var entries: List<Pair<String, Int>> = emptyList()

    private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#2563EB")
    }
    private val barAccentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#D97706")
    }
    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#E2E8F0")
    }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#0F172A")
        textSize = 32f
        isFakeBoldText = true
    }
    private val valuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#475569")
        textSize = 30f
    }

    fun setData(data: List<Pair<String, Int>>) {
        entries = data.take(6)
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (entries.isEmpty()) {
            canvas.drawText("No order data yet to chart.", 24f, height / 2f, valuePaint)
            return
        }

        val maxVal = (entries.maxOfOrNull { it.second } ?: 1).coerceAtLeast(1)
        val rowHeight = (height - 24f) / entries.size.coerceAtLeast(1)
        val barStartX = width * 0.42f
        val barEndX = width - 90f
        val maxBarWidth = (barEndX - barStartX).coerceAtLeast(40f)

        entries.forEachIndexed { idx, (label, count) ->
            val top = 12f + idx * rowHeight
            val centerY = top + rowHeight / 2f + 10f
            val shortLabel = if (label.length > 18) "${label.take(16)}.." else label
            canvas.drawText(shortLabel, 12f, centerY, labelPaint)

            val trackRect = RectF(barStartX, top + rowHeight * 0.25f, barEndX, top + rowHeight * 0.72f)
            canvas.drawRoundRect(trackRect, 12f, 12f, trackPaint)

            val fillWidth = (count.toFloat() / maxVal.toFloat()) * maxBarWidth
            val barRect = RectF(barStartX, trackRect.top, barStartX + fillWidth.coerceAtLeast(14f), trackRect.bottom)
            canvas.drawRoundRect(barRect, 12f, 12f, if (idx % 2 == 0) barPaint else barAccentPaint)

            canvas.drawText(count.toString(), barEndX + 16f, centerY, labelPaint)
        }
    }
}
