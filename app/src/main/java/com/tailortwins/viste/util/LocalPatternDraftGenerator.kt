package com.tailortwins.viste.util

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.pdf.PdfDocument
import com.tailortwins.viste.data.remote.PatternRequest
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.min
import kotlin.math.round

data class LocalPatternDraft(
    val garment: String,
    val fabricMetres: Double,
    val fabricWidthCm: Double,
    val bustWidthCm: Double,
    val waistWidthCm: Double,
    val hipWidthCm: Double,
    val garmentLengthCm: Double,
    val seamAllowanceCm: Double,
    val shoulderHalfCm: Double,
    val armholeDepthCm: Double,
    val neckWidthCm: Double,
    val sleeveLengthCm: Double,
    val sleeveWidthCm: Double
)

object LocalPatternDraftGenerator {

    fun calculateDraft(request: PatternRequest, fabricWidthCm: Double = 150.0): LocalPatternDraft {
        val garment = request.garment.lowercase()
        val seam = 1.5
        val ease = when (garment) {
            "blouse" -> 2.0
            "kurta" -> 6.0
            else -> 4.0
        }
        val length = when (garment) {
            "blouse" -> (request.height * 0.25).coerceIn(32.0, 50.0)
            "kurta" -> (request.height * 0.75).coerceIn(85.0, 125.0)
            else -> (request.height * 0.56).coerceIn(80.0, 115.0)
        }

        val bustWidth = round2((request.bust + ease) / 4.0)
        val waistWidth = round2((request.waist + ease) / 4.0)
        val hipWidth = round2((request.hip + ease) / 4.0)
        val bodyWidth = maxOf(bustWidth, waistWidth, hipWidth)

        var fabric = when (garment) {
            "blouse" -> 1.0
            "kurta", "salwar" -> 2.5
            else -> 2.2
        }
        if (request.bust > 110.0 || request.hip > 110.0) fabric += 0.25
        if (fabricWidthCm < 115.0) fabric *= 1.35
        fabric += 0.20

        val armholeDepth = max(14.0, min(request.armhole * 0.5 + 1.5, request.bust / 6.0 + 6.0))
            .coerceAtMost(length * 0.55)
        val neckWidth = (request.neck / 6.0).coerceIn(6.0, bodyWidth * 0.42)
        val shoulderHalf = (request.shoulder / 2.0).coerceIn(11.0, bodyWidth * 0.88)

        return LocalPatternDraft(
            garment = garment,
            fabricMetres = round2(fabric),
            fabricWidthCm = round2(fabricWidthCm),
            bustWidthCm = bustWidth,
            waistWidthCm = waistWidth,
            hipWidthCm = hipWidth,
            garmentLengthCm = round2(length),
            seamAllowanceCm = seam,
            shoulderHalfCm = round2(shoulderHalf),
            armholeDepthCm = round2(armholeDepth),
            neckWidthCm = round2(neckWidth),
            sleeveLengthCm = round2(request.sleeve.coerceAtLeast(12.0)),
            sleeveWidthCm = round2(request.upperArm + 8.0)
        )
    }

    fun generatePatternPdfFile(
        context: Context,
        request: PatternRequest,
        fabricWidthCm: Double = 150.0
    ): File {
        val draft = calculateDraft(request, fabricWidthCm)
        val pdf = PdfDocument()

        val pageWidth = 842
        val pageHeight = 595

        // Page 1: Front Piece
        drawBodicePage(pdf, 1, pageWidth, pageHeight, request, draft, isFront = true)
        // Page 2: Back Piece
        drawBodicePage(pdf, 2, pageWidth, pageHeight, request, draft, isFront = false)
        // Page 3: Sleeve Piece
        drawSleevePage(pdf, 3, pageWidth, pageHeight, request, draft)

        val dir = File(context.cacheDir, "patterns").apply { mkdirs() }
        val outFile = File(dir, "TailorTwin_${draft.garment}_pattern_${System.currentTimeMillis()}.pdf")
        FileOutputStream(outFile).use { stream ->
            pdf.writeTo(stream)
        }
        pdf.close()
        return outFile
    }

    private fun drawBodicePage(
        pdf: PdfDocument,
        pageNumber: Int,
        pageWidth: Int,
        pageHeight: Int,
        request: PatternRequest,
        draft: LocalPatternDraft,
        isFront: Boolean
    ) {
        val pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create()
        val page = pdf.startPage(pageInfo)
        val canvas = page.canvas

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0F172A")
            textSize = 20f
            isFakeBoldText = true
        }
        val subtitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#475569")
            textSize = 11f
        }
        val cutPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0F172A")
            strokeWidth = 2.4f
            style = Paint.Style.STROKE
        }
        val stitchPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#2563EB")
            strokeWidth = 1.6f
            style = Paint.Style.STROKE
            pathEffect = DashPathEffect(floatArrayOf(8f, 5f), 0f)
        }
        val dartPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#D97706")
            strokeWidth = 1.5f
            style = Paint.Style.STROKE
            pathEffect = DashPathEffect(floatArrayOf(5f, 4f), 0f)
        }

        val pieceTitle = if (isFront) "${draft.garment.uppercase()} — FRONT PANEL" else "${draft.garment.uppercase()} — BACK PANEL"
        canvas.drawText("TailorTwin — Printable Pattern Draft", 36f, 40f, titlePaint)
        canvas.drawText(
            "$pieceTitle | Bust: ${request.bust} cm | Waist: ${request.waist} cm | Hip: ${request.hip} cm | Fabric Est: ${draft.fabricMetres} m",
            36f,
            60f,
            subtitlePaint
        )

        val panelWidthCm = maxOf(draft.bustWidthCm, draft.waistWidthCm, draft.hipWidthCm)
        val cutW = panelWidthCm + draft.seamAllowanceCm
        val cutH = draft.garmentLengthCm + draft.seamAllowanceCm

        val drawAreaLeft = 40f
        val drawAreaTop = 85f
        val drawAreaW = 500f
        val drawAreaH = 445f
        val scale = min(drawAreaW / cutW.toFloat(), drawAreaH / cutH.toFloat())

        val originX = drawAreaLeft + (drawAreaW - cutW.toFloat() * scale) / 2f
        val originY = drawAreaTop + (drawAreaH - cutH.toFloat() * scale) / 2f

        val neckDepthCm = if (isFront) min(request.neck / 5.0, 10.0) else min(request.neck / 15.0, 3.5)
        val seam = draft.seamAllowanceCm.toFloat()
        val length = draft.garmentLengthCm.toFloat()
        val bustW = draft.bustWidthCm.toFloat()
        val waistW = draft.waistWidthCm.toFloat()
        val neckW = draft.neckWidthCm.toFloat()
        val neckD = neckDepthCm.toFloat()
        val shoulderX = draft.shoulderHalfCm.toFloat()
        val armDepth = draft.armholeDepthCm.toFloat()

        fun px(cmX: Float) = originX + cmX * scale
        fun py(cmY: Float) = originY + cmY * scale

        // Cutting boundary
        val cutPath = Path().apply {
            moveTo(px(0f), py(neckD))
            quadTo(px(neckW * 0.45f), py(neckD), px(neckW + seam * 0.3f), py(0f))
            lineTo(px(shoulderX + seam), py(2.2f))
            quadTo(px(shoulderX * 0.96f + seam), py(armDepth * 0.65f), px(bustW + seam), py(armDepth))
            lineTo(px(waistW + seam), py(length * 0.72f))
            lineTo(px(panelWidthCm.toFloat() + seam), py(length + seam))
            lineTo(px(0f), py(length + seam))
            close()
        }
        canvas.drawPath(cutPath, cutPaint)

        // Stitching boundary
        val stitchPath = Path().apply {
            moveTo(px(0f), py(neckD + seam * 0.4f))
            quadTo(px(neckW * 0.42f), py(neckD + seam * 0.4f), px(neckW), py(seam))
            lineTo(px(shoulderX), py(2.2f + seam))
            quadTo(px(shoulderX * 0.94f), py(armDepth * 0.65f), px(bustW), py(armDepth))
            lineTo(px(waistW), py(length * 0.72f))
            lineTo(px(panelWidthCm.toFloat()), py(length))
            lineTo(px(0f), py(length))
            close()
        }
        canvas.drawPath(stitchPath, stitchPaint)

        // Waist dart
        val dartX = waistW * 0.48f
        val dartApexY = length * 0.56f
        canvas.drawLine(px(dartX - 1.2f), py(length), px(dartX), py(dartApexY), dartPaint)
        canvas.drawLine(px(dartX + 1.2f), py(length), px(dartX), py(dartApexY), dartPaint)

        // Right side specification panel
        val infoX = 570f
        var infoY = 120f
        val infoPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#1E293B")
            textSize = 12f
        }
        val lines = listOf(
            "Pattern Specifications (cm)",
            "• Garment: ${draft.garment.uppercase()}",
            "• Bust Quarter + Ease: ${draft.bustWidthCm} cm",
            "• Waist Quarter + Ease: ${draft.waistWidthCm} cm",
            "• Hip Quarter + Ease: ${draft.hipWidthCm} cm",
            "• Garment Length: ${draft.garmentLengthCm} cm",
            "• Half Shoulder: ${draft.shoulderHalfCm} cm",
            "• Armhole Depth: ${draft.armholeDepthCm} cm",
            "• Neck Width: ${draft.neckWidthCm} cm",
            "• Seam Allowance: ${draft.seamAllowanceCm} cm",
            "• Est. Fabric (${draft.fabricWidthCm}cm): ${draft.fabricMetres} m",
            "",
            "Legend:",
            "— Solid Black: Cutting Line",
            "-- Dashed Blue: Stitching Line",
            "-- Dashed Gold: Dart Guide",
            "Left Edge = CUT 1 ON FOLD"
        )
        lines.forEachIndexed { idx, line ->
            infoPaint.isFakeBoldText = idx == 0 || idx == 12
            canvas.drawText(line, infoX, infoY, infoPaint)
            infoY += 22f
        }

        pdf.finishPage(page)
    }

    private fun drawSleevePage(
        pdf: PdfDocument,
        pageNumber: Int,
        pageWidth: Int,
        pageHeight: Int,
        request: PatternRequest,
        draft: LocalPatternDraft
    ) {
        val pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create()
        val page = pdf.startPage(pageInfo)
        val canvas = page.canvas

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0F172A")
            textSize = 20f
            isFakeBoldText = true
        }
        val subtitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#475569")
            textSize = 11f
        }
        val cutPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0F172A")
            strokeWidth = 2.4f
            style = Paint.Style.STROKE
        }
        val stitchPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#2563EB")
            strokeWidth = 1.6f
            style = Paint.Style.STROKE
            pathEffect = DashPathEffect(floatArrayOf(8f, 5f), 0f)
        }

        canvas.drawText("TailorTwin — Sleeve Pattern Draft (CUT 2)", 36f, 40f, titlePaint)
        canvas.drawText(
            "Sleeve Length: ${draft.sleeveLengthCm} cm | Upper Arm: ${request.upperArm} cm | Sleeve Width: ${draft.sleeveWidthCm} cm",
            36f,
            60f,
            subtitlePaint
        )

        val seam = draft.seamAllowanceCm.toFloat()
        val w = draft.sleeveWidthCm.toFloat()
        val l = draft.sleeveLengthCm.toFloat()
        val cap = min(draft.armholeDepthCm.toFloat() * 0.65f, l * 0.45f)
        val opening = max(request.upperArm.toFloat() * 0.65f, 20f)

        val cutW = w + 2 * seam
        val cutH = l + 2 * seam
        val scale = min(560f / cutW, 420f / cutH)
        val originX = (pageWidth - cutW * scale) / 2f
        val originY = 95f

        fun px(cmX: Float) = originX + cmX * scale
        fun py(cmY: Float) = originY + cmY * scale

        val cutPath = Path().apply {
            moveTo(px(seam), py(cap))
            quadTo(px(cutW * 0.25f), py(0f), px(cutW / 2f), py(0f))
            quadTo(px(cutW * 0.75f), py(0f), px(cutW - seam), py(cap))
            lineTo(px((cutW + opening) / 2f), py(cutH))
            lineTo(px((cutW - opening) / 2f), py(cutH))
            close()
        }
        canvas.drawPath(cutPath, cutPaint)

        val stitchPath = Path().apply {
            moveTo(px(seam * 1.4f), py(cap + seam * 0.4f))
            quadTo(px(cutW * 0.26f), py(seam), px(cutW / 2f), py(seam))
            quadTo(px(cutW * 0.74f), py(seam), px(cutW - seam * 1.4f), py(cap + seam * 0.4f))
            lineTo(px((cutW + opening) / 2f - seam * 0.6f), py(cutH - seam))
            lineTo(px((cutW - opening) / 2f + seam * 0.6f), py(cutH - seam))
            close()
        }
        canvas.drawPath(stitchPath, stitchPaint)

        pdf.finishPage(page)
    }

    private fun round2(v: Double): Double = round(v * 100.0) / 100.0
}
