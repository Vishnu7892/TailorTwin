package com.tailortwins.viste.ui.pattern

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.util.AttributeSet
import android.view.View
import com.tailortwins.viste.util.LocalPatternDraft
import kotlin.math.max
import kotlin.math.min

class PatternBlueprintView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private var draft: LocalPatternDraft? = null

    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#E2E8F0")
        strokeWidth = 1.5f
    }
    private val cutPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#0F172A")
        strokeWidth = 4f
        style = Paint.Style.STROKE
    }
    private val stitchPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#2563EB")
        strokeWidth = 2.6f
        style = Paint.Style.STROKE
        pathEffect = DashPathEffect(floatArrayOf(12f, 8f), 0f)
    }
    private val dartPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#D97706")
        strokeWidth = 2.4f
        style = Paint.Style.STROKE
        pathEffect = DashPathEffect(floatArrayOf(7f, 6f), 0f)
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#EFF6FF")
        style = Paint.Style.FILL
    }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#1E293B")
        textSize = 26f
        isFakeBoldText = true
    }
    private val subLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#64748B")
        textSize = 21f
    }

    fun setPatternDraft(newDraft: LocalPatternDraft) {
        draft = newDraft
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val d = draft ?: return
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        // Subtle drafting grid
        val step = 36f
        var gx = 0f
        while (gx < w) {
            canvas.drawLine(gx, 0f, gx, h, gridPaint)
            gx += step
        }
        var gy = 0f
        while (gy < h) {
            canvas.drawLine(0f, gy, w, gy, gridPaint)
            gy += step
        }

        // Split canvas into Front Bodice (left) & Sleeve (right)
        val padding = 28f
        val leftPaneW = w * 0.56f - padding * 1.5f
        val rightPaneX = w * 0.58f
        val rightPaneW = w - rightPaneX - padding
        val paneTop = 64f
        val paneH = h - paneTop - 54f

        drawFrontBlock(canvas, d, padding, paneTop, leftPaneW, paneH)
        drawSleeveBlock(canvas, d, rightPaneX, paneTop, rightPaneW, paneH)

        canvas.drawText(
            "Solid: Cutting Line  |  Dashed Blue: Stitching (${d.seamAllowanceCm} cm seam)  |  Gold: Dart",
            padding,
            h - 18f,
            subLabelPaint
        )
    }

    private fun drawFrontBlock(
        canvas: Canvas,
        d: LocalPatternDraft,
        left: Float,
        top: Float,
        availW: Float,
        availH: Float
    ) {
        canvas.drawText("FRONT BLOCK (${d.garment.uppercase()})", left, 38f, labelPaint)

        val panelW = maxOf(d.bustWidthCm, d.waistWidthCm, d.hipWidthCm).toFloat()
        val seam = d.seamAllowanceCm.toFloat()
        val len = d.garmentLengthCm.toFloat()
        val cutW = panelW + seam
        val cutH = len + seam

        val scale = min(availW / cutW, availH / cutH)
        val ox = left + (availW - cutW * scale) / 2f
        val oy = top + (availH - cutH * scale) / 2f

        fun px(cmX: Float) = ox + cmX * scale
        fun py(cmY: Float) = oy + cmY * scale

        val neckW = d.neckWidthCm.toFloat()
        val neckD = min(neckW * 1.15f, len * 0.25f)
        val shoulderX = d.shoulderHalfCm.toFloat()
        val armD = d.armholeDepthCm.toFloat()
        val bustW = d.bustWidthCm.toFloat()
        val waistW = d.waistWidthCm.toFloat()

        val cutPath = Path().apply {
            moveTo(px(0f), py(neckD))
            quadTo(px(neckW * 0.45f), py(neckD), px(neckW + seam * 0.3f), py(0f))
            lineTo(px(shoulderX + seam), py(2.0f))
            quadTo(px(shoulderX * 0.96f + seam), py(armD * 0.65f), px(bustW + seam), py(armD))
            lineTo(px(waistW + seam), py(len * 0.7f))
            lineTo(px(panelW + seam), py(len + seam))
            lineTo(px(0f), py(len + seam))
            close()
        }
        canvas.drawPath(cutPath, fillPaint)
        canvas.drawPath(cutPath, cutPaint)

        val stitchPath = Path().apply {
            moveTo(px(0f), py(neckD + seam * 0.4f))
            quadTo(px(neckW * 0.42f), py(neckD + seam * 0.4f), px(neckW), py(seam))
            lineTo(px(shoulderX), py(2.0f + seam))
            quadTo(px(shoulderX * 0.94f), py(armD * 0.65f), px(bustW), py(armD))
            lineTo(px(waistW), py(len * 0.7f))
            lineTo(px(panelW), py(len))
            lineTo(px(0f), py(len))
            close()
        }
        canvas.drawPath(stitchPath, stitchPaint)

        val dartX = waistW * 0.48f
        canvas.drawLine(px(dartX - 1.1f), py(len), px(dartX), py(len * 0.56f), dartPaint)
        canvas.drawLine(px(dartX + 1.1f), py(len), px(dartX), py(len * 0.56f), dartPaint)
    }

    private fun drawSleeveBlock(
        canvas: Canvas,
        d: LocalPatternDraft,
        left: Float,
        top: Float,
        availW: Float,
        availH: Float
    ) {
        canvas.drawText("SLEEVE (CUT 2)", left, 38f, labelPaint)

        val seam = d.seamAllowanceCm.toFloat()
        val w = d.sleeveWidthCm.toFloat()
        val l = d.sleeveLengthCm.toFloat()
        val cap = min(d.armholeDepthCm.toFloat() * 0.65f, l * 0.45f)
        val opening = max(w * 0.62f, 20f)
        val cutW = w + 2 * seam
        val cutH = l + 2 * seam

        val scale = min(availW / cutW, availH / cutH)
        val ox = left + (availW - cutW * scale) / 2f
        val oy = top + (availH - cutH * scale) / 2f

        fun px(cmX: Float) = ox + cmX * scale
        fun py(cmY: Float) = oy + cmY * scale

        val cutPath = Path().apply {
            moveTo(px(seam), py(cap))
            quadTo(px(cutW * 0.25f), py(0f), px(cutW / 2f), py(0f))
            quadTo(px(cutW * 0.75f), py(0f), px(cutW - seam), py(cap))
            lineTo(px((cutW + opening) / 2f), py(cutH))
            lineTo(px((cutW - opening) / 2f), py(cutH))
            close()
        }
        canvas.drawPath(cutPath, fillPaint)
        canvas.drawPath(cutPath, cutPaint)
    }
}
