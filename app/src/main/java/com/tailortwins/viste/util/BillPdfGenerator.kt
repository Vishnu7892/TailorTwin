package com.tailortwins.viste.util

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import androidx.core.content.ContextCompat
import com.tailortwins.viste.R
import com.tailortwins.viste.data.repository.StudioAnalyticsReport
import com.tailortwins.viste.model.BodyMeasurement
import com.tailortwins.viste.model.OrderStatus
import com.tailortwins.viste.model.PaymentRecord
import com.tailortwins.viste.model.TailoringOrder
import java.io.File
import java.io.FileOutputStream

object BillPdfGenerator {

    private const val PAGE_WIDTH = 595
    private const val PAGE_HEIGHT = 842
    private const val MARGIN = 36f

    private fun drawBrandLogo(context: Context, c: Canvas, left: Int, top: Int, size: Int) {
        val drawable = ContextCompat.getDrawable(context, R.drawable.ic_tailortwin_logo) ?: return
        drawable.setBounds(left, top, left + size, top + size)
        drawable.draw(c)
    }

    fun generateOrderBillPdf(
        context: Context,
        order: TailoringOrder,
        payments: List<PaymentRecord>
    ): File {
        val pdf = PdfDocument()
        val pageInfo = PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, 1).create()
        val page = pdf.startPage(pageInfo)
        val c = page.canvas

        val headerBg = Paint().apply { color = Color.parseColor("#0F172A") }
        val cardBg = Paint().apply { color = Color.parseColor("#F8FAFC") }
        val divider = Paint().apply {
            color = Color.parseColor("#CBD5E1")
            strokeWidth = 1f
        }
        val whiteBold = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 18f
            isFakeBoldText = true
        }
        val whiteSub = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#FDE68A")
            textSize = 10.5f
        }
        val sectionPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0F172A")
            textSize = 12.5f
            isFakeBoldText = true
        }
        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#334155")
            textSize = 10.5f
        }
        val boldBodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0F172A")
            textSize = 11f
            isFakeBoldText = true
        }
        val accentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#D97706")
            textSize = 11.5f
            isFakeBoldText = true
        }

        val computedTotal = if (order.fabricCost + order.stitchingCost + order.additionalCharges + order.deliveryFee + order.taxAmount > 0.0) {
            kotlin.math.round((order.fabricCost + order.stitchingCost + order.additionalCharges + order.deliveryFee + order.taxAmount - order.discountAmount).coerceAtLeast(0.0) * 100.0) / 100.0
        } else {
            order.totalAmount
        }
        val paidFromHistory = payments.filter { !it.paymentStatus.contains("FAIL", true) }.sumOf { it.amount }
        val totalPaid = kotlin.math.round(kotlin.math.max(order.advanceAmount, paidFromHistory).coerceAtMost(computedTotal) * 100.0) / 100.0
        val remaining = kotlin.math.round((computedTotal - totalPaid).coerceAtLeast(0.0) * 100.0) / 100.0
        val paidState = when {
            remaining <= 0.0 -> "PAID IN FULL"
            totalPaid > 0.0 -> "PARTIALLY PAID • BALANCE DUE"
            else -> "PENDING • BALANCE DUE"
        }

        // Top Banner with TailorTwin Brand Logo
        c.drawRect(0f, 0f, PAGE_WIDTH.toFloat(), 92f, headerBg)
        drawBrandLogo(context, c, MARGIN.toInt(), 18, 52)
        c.drawText("TailorTwin — Official Order Bill", MARGIN + 64f, 40f, whiteBold)
        c.drawText(
            "Invoice #INV-${order.orderId.take(8).uppercase()}  •  Order #${order.orderId.take(10).uppercase()}  •  ${FormatUtils.formatDate(System.currentTimeMillis())}",
            MARGIN + 64f,
            62f,
            whiteSub
        )

        var y = 114f
        c.drawText("CUSTOMER & TAILOR DETAILS", MARGIN, y, sectionPaint); y += 16f
        c.drawText("Customer: ${order.customerName} (${order.customerPhone.ifBlank { "-" }})", MARGIN, y, boldBodyPaint)
        c.drawText("Order Date: ${FormatUtils.formatDate(order.orderDate)}", 345f, y, bodyPaint); y += 15f
        c.drawText("Tailor: ${order.shopName.ifBlank { order.tailorName.ifBlank { "Assigned Tailor" } }} (${order.tailorContact.ifBlank { "-" }})", MARGIN, y, bodyPaint)
        c.drawText("Due Delivery: ${FormatUtils.formatDate(order.expectedDeliveryDate)}", 345f, y, bodyPaint); y += 15f
        y = drawWrappedText(c, "Address: ${order.deliveryAddress.ifBlank { "Studio Pickup" }}  |  Order Status: ${order.status}", MARGIN, y, PAGE_WIDTH - 2 * MARGIN, bodyPaint)
        y += 6f; c.drawLine(MARGIN, y, PAGE_WIDTH - MARGIN, y, divider); y += 16f

        c.drawText("GARMENT, FABRIC & APPROVED MEASUREMENTS", MARGIN, y, sectionPaint); y += 16f
        c.drawText("Garment: ${order.garmentType} (${order.garmentSection})  •  Fabric: ${order.fabricName.ifBlank { order.fabricDetails.ifBlank { "-" } }}", MARGIN, y, boldBodyPaint); y += 15f
        if (order.measurementsSummary.isNotBlank()) {
            y = drawWrappedText(c, "Approved Measurements: ${order.measurementsSummary}", MARGIN, y, PAGE_WIDTH - 2 * MARGIN, bodyPaint)
        }
        if (order.designRequirements.isNotBlank() || order.specialInstructions.isNotBlank()) {
            y = drawWrappedText(c, "Instructions: ${order.designRequirements} ${order.specialInstructions}".trim(), MARGIN, y, PAGE_WIDTH - 2 * MARGIN, bodyPaint)
        }

        y += 8f
        c.drawRect(MARGIN, y, PAGE_WIDTH - MARGIN, y + 112f, cardBg)
        val bx = MARGIN + 12f
        var by = y + 18f
        c.drawText("ITEMIZED BILL SUMMARY", bx, by, sectionPaint); by += 18f
        c.drawText("Fabric: ${FormatUtils.formatCurrency(order.fabricCost)}   |   Stitching: ${FormatUtils.formatCurrency(order.stitchingCost)}   |   Additional: ${FormatUtils.formatCurrency(order.additionalCharges)}", bx, by, bodyPaint); by += 16f
        c.drawText("Delivery: ${FormatUtils.formatCurrency(order.deliveryFee)}   |   Taxes: ${FormatUtils.formatCurrency(order.taxAmount)}   |   Discount: -${FormatUtils.formatCurrency(order.discountAmount)}", bx, by, bodyPaint); by += 18f
        c.drawText("Total Amount: ${FormatUtils.formatCurrency(computedTotal)}", bx, by, boldBodyPaint)
        c.drawText("Total Paid (incl. Advance): ${FormatUtils.formatCurrency(totalPaid)}", 255f, by, boldBodyPaint); by += 18f
        c.drawText("Remaining Balance: ${FormatUtils.formatCurrency(remaining)}", bx, by, accentPaint)
        c.drawText("Status: $paidState", 255f, by, boldBodyPaint)

        y += 128f
        c.drawText("PAYMENT TRANSACTIONS (${payments.size})", MARGIN, y, sectionPaint); y += 16f
        if (payments.isEmpty()) {
            c.drawText("No payment transactions recorded yet.", MARGIN, y, bodyPaint)
        } else {
            c.drawText("Date", MARGIN, y, boldBodyPaint)
            c.drawText("Method", 165f, y, boldBodyPaint)
            c.drawText("Status", 275f, y, boldBodyPaint)
            c.drawText("Amount", 460f, y, boldBodyPaint)
            y += 6f; c.drawLine(MARGIN, y, PAGE_WIDTH - MARGIN, y, divider); y += 15f
            for (pay in payments.take(10)) {
                c.drawText(FormatUtils.formatDate(pay.paymentDate), MARGIN, y, bodyPaint)
                c.drawText(pay.paymentMethod, 165f, y, bodyPaint)
                c.drawText(pay.paymentStatus.take(26), 275f, y, bodyPaint)
                c.drawText(FormatUtils.formatCurrency(pay.amount), 460f, y, boldBodyPaint)
                y += 15f
            }
        }

        c.drawLine(MARGIN, PAGE_HEIGHT - 44f, PAGE_WIDTH - MARGIN, PAGE_HEIGHT - 44f, divider)
        c.drawText("TailorTwin Verified Billing Record  •  ${FormatUtils.formatDateTime(System.currentTimeMillis())}", MARGIN, PAGE_HEIGHT - 24f, bodyPaint)

        pdf.finishPage(page)
        val dir = File(context.cacheDir, "patterns").apply { mkdirs() }
        val outFile = File(dir, "TailorTwin_Bill_${order.orderId.take(10)}.pdf")
        FileOutputStream(outFile).use { pdf.writeTo(it) }
        pdf.close()
        return outFile
    }

    fun generatePendingBalanceStatementPdf(
        context: Context,
        order: TailoringOrder,
        payments: List<PaymentRecord>
    ): File {
        val pdf = PdfDocument()
        val page = pdf.startPage(PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, 1).create())
        val c = page.canvas

        val headerBg = Paint().apply { color = Color.parseColor("#92400E") }
        val whiteBold = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = 18f; isFakeBoldText = true }
        val whiteSub = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#FDE68A"); textSize = 10.5f }
        val secPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#0F172A"); textSize = 13f; isFakeBoldText = true }
        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#334155"); textSize = 11.5f }
        val boldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#0F172A"); textSize = 12f; isFakeBoldText = true }

        val paidFromHistory = payments.filter { !it.paymentStatus.contains("FAIL", true) }.sumOf { it.amount }
        val totalPaid = kotlin.math.max(order.advanceAmount, paidFromHistory).coerceAtMost(order.totalAmount)
        val balance = (order.totalAmount - totalPaid).coerceAtLeast(0.0)

        c.drawRect(0f, 0f, PAGE_WIDTH.toFloat(), 90f, headerBg)
        drawBrandLogo(context, c, MARGIN.toInt(), 18, 52)
        c.drawText("PENDING BALANCE STATEMENT", MARGIN + 64f, 40f, whiteBold)
        c.drawText("Order #${order.orderId.take(10).uppercase()}  •  As of ${FormatUtils.formatDateTime(System.currentTimeMillis())}", MARGIN + 64f, 62f, whiteSub)

        var y = 124f
        c.drawText("Customer: ${order.customerName} (${order.customerPhone.ifBlank { "-" }})", MARGIN, y, boldPaint); y += 20f
        c.drawText("Tailor Studio: ${order.shopName.ifBlank { order.tailorName.ifBlank { "Assigned Tailor" } }}", MARGIN, y, bodyPaint); y += 20f
        c.drawText("Garment: ${order.garmentType}  •  Order Status: ${order.status}", MARGIN, y, bodyPaint); y += 28f

        c.drawText("BALANCE SUMMARY", MARGIN, y, secPaint); y += 20f
        c.drawText("Total Order Billed: ${FormatUtils.formatCurrency(order.totalAmount)}", MARGIN, y, bodyPaint); y += 20f
        c.drawText("Total Amount Paid: ${FormatUtils.formatCurrency(totalPaid)}", MARGIN, y, bodyPaint); y += 20f
        c.drawText("Outstanding Balance Due: ${FormatUtils.formatCurrency(balance)}", MARGIN, y, boldPaint); y += 26f
        c.drawText("Account Status: ${if (balance <= 0.0) "PAID IN FULL" else "BALANCE DUE"}", MARGIN, y, boldPaint)

        pdf.finishPage(page)
        val dir = File(context.cacheDir, "patterns").apply { mkdirs() }
        val outFile = File(dir, "TailorTwin_Balance_${order.orderId.take(8)}.pdf")
        FileOutputStream(outFile).use { pdf.writeTo(it) }
        pdf.close()
        return outFile
    }

    fun generateAllStatusBillsPdf(
        context: Context,
        orders: List<TailoringOrder>,
        reportTitle: String = "All Order Status & Bills Report"
    ): File {
        val pdf = PdfDocument()

        val headerBg = Paint().apply { color = Color.parseColor("#1E293B") }
        val rowBg = Paint().apply { color = Color.parseColor("#F8FAFC") }
        val divider = Paint().apply {
            color = Color.parseColor("#CBD5E1")
            strokeWidth = 1f
        }
        val whiteBold = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 18f
            isFakeBoldText = true
        }
        val whiteSub = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#FDE68A")
            textSize = 10.5f
        }
        val sectionPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0F172A")
            textSize = 12.5f
            isFakeBoldText = true
        }
        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#334155")
            textSize = 10f
        }
        val boldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0F172A")
            textSize = 10.5f
            isFakeBoldText = true
        }

        val totalAmount = orders.sumOf { it.totalAmount }
        val totalPaid = orders.sumOf { it.advanceAmount }
        val totalBalance = orders.sumOf { it.remainingAmount }
        val pendingCount = orders.count {
            it.status.equals(OrderStatus.PENDING.label, true) ||
                it.status.equals(OrderStatus.CONFIRMED.label, true)
        }
        val inProgressCount = orders.count { it.status.equals(OrderStatus.IN_PROGRESS.label, true) }
        val readyCount = orders.count { it.status.equals(OrderStatus.READY.label, true) }
        val deliveredCount = orders.count { it.status.equals(OrderStatus.DELIVERED.label, true) }

        var pageNumber = 1
        var page = pdf.startPage(PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create())
        var c = page.canvas

        // Header on Page 1
        c.drawRect(0f, 0f, PAGE_WIDTH.toFloat(), 84f, headerBg)
        c.drawText("TailorTwin — $reportTitle", MARGIN, 38f, whiteBold)
        c.drawText(
            "Generated: ${FormatUtils.formatDateTime(System.currentTimeMillis())}  |  Total Orders: ${orders.size}",
            MARGIN,
            60f,
            whiteSub
        )

        var y = 108f
        c.drawRect(MARGIN, y, PAGE_WIDTH - MARGIN, y + 66f, rowBg)
        c.drawText(
            "Status Summary:  Pending: $pendingCount  |  In Progress: $inProgressCount  |  Ready: $readyCount  |  Delivered: $deliveredCount",
            MARGIN + 10f,
            y + 22f,
            boldPaint
        )
        c.drawText(
            "Total Billed: ${FormatUtils.formatCurrency(totalAmount)}   |   Paid: ${FormatUtils.formatCurrency(totalPaid)}   |   Balance Due: ${FormatUtils.formatCurrency(totalBalance)}",
            MARGIN + 10f,
            y + 46f,
            boldPaint
        )
        y += 88f

        fun drawTableHeader(canvas: Canvas, startY: Float): Float {
            canvas.drawText("Customer / Garment", MARGIN, startY, sectionPaint)
            canvas.drawText("Order Status", 220f, startY, sectionPaint)
            canvas.drawText("Delivery", 315f, startY, sectionPaint)
            canvas.drawText("Total", 410f, startY, sectionPaint)
            canvas.drawText("Balance", 490f, startY, sectionPaint)
            canvas.drawLine(MARGIN, startY + 6f, PAGE_WIDTH - MARGIN, startY + 6f, divider)
            return startY + 22f
        }

        if (orders.isEmpty()) {
            c.drawText("No orders available to include in this bill report.", MARGIN, y, bodyPaint)
        } else {
            y = drawTableHeader(c, y)
            orders.forEachIndexed { idx, order ->
                if (y > PAGE_HEIGHT - 80f) {
                    pdf.finishPage(page)
                    pageNumber += 1
                    page = pdf.startPage(PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create())
                    c = page.canvas
                    c.drawText("TailorTwin — $reportTitle (Page $pageNumber)", MARGIN, 40f, sectionPaint)
                    y = drawTableHeader(c, 64f)
                }

                if (idx % 2 == 0) {
                    c.drawRect(MARGIN, y - 12f, PAGE_WIDTH - MARGIN, y + 24f, rowBg)
                }

                val title = "${order.customerName.take(18)} • ${order.garmentType.take(16)}"
                c.drawText(title, MARGIN + 4f, y, boldPaint)
                c.drawText(order.status, 220f, y, bodyPaint)
                c.drawText(order.deliveryStatus, 315f, y, bodyPaint)
                c.drawText(FormatUtils.formatCurrency(order.totalAmount), 410f, y, bodyPaint)
                c.drawText(FormatUtils.formatCurrency(order.remainingAmount), 490f, y, boldPaint)

                val sub = "ID: #${order.orderId.take(10)}  |  Paid: ${FormatUtils.formatCurrency(order.advanceAmount)}  |  Due: ${FormatUtils.formatDate(order.expectedDeliveryDate)}"
                c.drawText(sub, MARGIN + 4f, y + 14f, bodyPaint)
                y += 38f
            }
        }

        pdf.finishPage(page)

        val dir = File(context.cacheDir, "patterns").apply { mkdirs() }
        val outFile = File(dir, "TailorTwin_All_Status_Bills_${System.currentTimeMillis()}.pdf")
        FileOutputStream(outFile).use { pdf.writeTo(it) }
        pdf.close()
        return outFile
    }

    fun generatePaymentReceiptPdf(
        context: Context,
        payment: PaymentRecord,
        order: TailoringOrder?
    ): File {
        val pdf = PdfDocument()
        val page = pdf.startPage(PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, 1).create())
        val c = page.canvas

        val headerBg = Paint().apply { color = Color.parseColor("#1E293B") }
        val whiteBold = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 19f
            isFakeBoldText = true
        }
        val whiteSub = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#FDE68A")
            textSize = 11f
        }
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0F172A")
            textSize = 14f
            isFakeBoldText = true
        }
        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#334155")
            textSize = 12f
        }

        c.drawRect(0f, 0f, PAGE_WIDTH.toFloat(), 90f, headerBg)
        c.drawText("TAILORTWIN PAYMENT RECEIPT", MARGIN, 42f, whiteBold)
        c.drawText("Receipt #${payment.paymentId.take(10).uppercase()}   •   ${FormatUtils.formatDateTime(payment.paymentDate)}", MARGIN, 66f, whiteSub)

        var y = 126f
        val custName = payment.customerName.ifBlank { order?.customerName ?: "Customer" }
        c.drawText("Received From: $custName", MARGIN, y, titlePaint)
        y += 22f
        c.drawText("Order ID: #${payment.orderId.take(12).uppercase()}", MARGIN, y, bodyPaint)
        y += 20f
        if (order != null) {
            c.drawText("Garment: ${order.garmentType}  |  Status: ${order.status}", MARGIN, y, bodyPaint)
            y += 20f
        }
        c.drawText("Payment Method: ${payment.paymentMethod}  (${payment.paymentStatus})", MARGIN, y, bodyPaint)
        y += 26f
        c.drawText("Amount Received: ${FormatUtils.formatCurrency(payment.amount)}", MARGIN, y, titlePaint)
        y += 22f
        if (order != null) {
            c.drawText("Remaining Order Balance: ${FormatUtils.formatCurrency(order.remainingAmount)}", MARGIN, y, bodyPaint)
            y += 20f
        }
        if (payment.notes.isNotBlank()) {
            y = drawWrappedText(c, "Notes: ${payment.notes}", MARGIN, y + 6f, PAGE_WIDTH - 2 * MARGIN, bodyPaint)
        }

        pdf.finishPage(page)
        val dir = File(context.cacheDir, "patterns").apply { mkdirs() }
        val outFile = File(dir, "TailorTwin_Receipt_${payment.paymentId.take(8)}.pdf")
        FileOutputStream(outFile).use { pdf.writeTo(it) }
        pdf.close()
        return outFile
    }

    fun generateStudioReportPdf(
        context: Context,
        report: StudioAnalyticsReport,
        totalCustomers: Int
    ): File {
        val pdf = PdfDocument()
        val page = pdf.startPage(PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, 1).create())
        val c = page.canvas

        val headerBg = Paint().apply { color = Color.parseColor("#1E293B") }
        val whiteBold = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 19f
            isFakeBoldText = true
        }
        val whiteSub = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#FDE68A")
            textSize = 11f
        }
        val sectionPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0F172A")
            textSize = 13f
            isFakeBoldText = true
        }
        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#334155")
            textSize = 11.5f
        }

        c.drawRect(0f, 0f, PAGE_WIDTH.toFloat(), 90f, headerBg)
        c.drawText("TAILORTWIN STUDIO ANALYTICS REPORT", MARGIN, 42f, whiteBold)
        c.drawText("Generated on ${FormatUtils.formatDateTime(System.currentTimeMillis())}", MARGIN, 66f, whiteSub)

        var y = 124f
        c.drawText("ORDERS & CUSTOMERS SUMMARY", MARGIN, y, sectionPaint)
        y += 20f
        listOf(
            "Total Registered Customers: $totalCustomers",
            "Daily Orders (Today): ${report.dailyOrders}",
            "Weekly Orders (7 Days): ${report.weeklyOrders}",
            "Monthly Orders (This Month): ${report.monthlyOrders}",
            "Pending / Active Orders: ${report.pendingOrders}",
            "Delivered Orders: ${report.deliveredOrders}",
            "Cancelled Orders: ${report.cancelledOrders}"
        ).forEach { line ->
            c.drawText("• $line", MARGIN, y, bodyPaint)
            y += 18f
        }

        y += 14f
        c.drawText("REVENUE & COLLECTIONS SUMMARY", MARGIN, y, sectionPaint)
        y += 20f
        listOf(
            "Total Revenue: ${FormatUtils.formatCurrency(report.totalRevenue)}",
            "Amount Received: ${FormatUtils.formatCurrency(report.amountReceived)}",
            "Pending Payments: ${FormatUtils.formatCurrency(report.pendingAmount)}",
            "Today's Collections: ${FormatUtils.formatCurrency(report.todaysCollections)}",
            "Monthly Collections: ${FormatUtils.formatCurrency(report.monthlyCollections)}"
        ).forEach { line ->
            c.drawText("• $line", MARGIN, y, bodyPaint)
            y += 18f
        }

        y += 14f
        c.drawText("MOST ORDERED GARMENTS", MARGIN, y, sectionPaint)
        y += 20f
        if (report.garmentCounts.isEmpty()) {
            c.drawText("No garment breakdown yet.", MARGIN, y, bodyPaint)
            y += 18f
        } else {
            report.garmentCounts.forEach { (garment, count) ->
                c.drawText("• $garment: $count order(s)", MARGIN, y, bodyPaint)
                y += 18f
            }
        }

        y += 14f
        c.drawText("TOP CUSTOMERS BY ORDER VALUE", MARGIN, y, sectionPaint)
        y += 20f
        report.topCustomers.forEach { (name, amt) ->
            c.drawText("• $name: ${FormatUtils.formatCurrency(amt)}", MARGIN, y, bodyPaint)
            y += 18f
        }

        pdf.finishPage(page)
        val dir = File(context.cacheDir, "patterns").apply { mkdirs() }
        val outFile = File(dir, "TailorTwin_Studio_Report_${System.currentTimeMillis()}.pdf")
        FileOutputStream(outFile).use { pdf.writeTo(it) }
        pdf.close()
        return outFile
    }

    fun generateMeasurementReportPdf(
        context: Context,
        order: TailoringOrder
    ): File {
        val pdf = PdfDocument()
        var pageNo = 1
        var page = pdf.startPage(PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNo).create())
        var c = page.canvas

        val headerBg = Paint().apply { color = Color.parseColor("#1E293B") }
        val rowBg = Paint().apply { color = Color.parseColor("#F8FAFC") }
        val borderPaint = Paint().apply {
            color = Color.parseColor("#CBD5E1")
            strokeWidth = 1f
            style = Paint.Style.STROKE
        }
        val whiteBold = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = 18f; isFakeBoldText = true }
        val whiteSub = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#FDE68A"); textSize = 10.5f }
        val secPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#0F172A"); textSize = 12f; isFakeBoldText = true }
        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#334155"); textSize = 10.5f }
        val boldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#0F172A"); textSize = 10.5f; isFakeBoldText = true }

        fun drawHeaderAndFooter(canvas: Canvas, pNum: Int) {
            canvas.drawRect(0f, 0f, PAGE_WIDTH.toFloat(), 76f, headerBg)
            canvas.drawText("TAILORTWIN — MEASUREMENT REPORT", MARGIN, 36f, whiteBold)
            canvas.drawText("Order #${order.orderId.take(12).uppercase()}  •  Date: ${FormatUtils.formatDate(order.orderDate)}", MARGIN, 56f, whiteSub)
            canvas.drawLine(MARGIN, PAGE_HEIGHT - 38f, PAGE_WIDTH - MARGIN, PAGE_HEIGHT - 38f, borderPaint)
            canvas.drawText("TailorTwin Smart Tailoring  •  Page $pNum", MARGIN, PAGE_HEIGHT - 20f, bodyPaint)
        }

        drawHeaderAndFooter(c, pageNo)
        var y = 98f

        c.drawText("CUSTOMER & ORDER DETAILS", MARGIN, y, secPaint); y += 16f
        y = drawWrappedText(c, "Customer: ${order.customerName}  (ID: ${order.customerId.take(10)})  |  Phone: ${order.customerPhone.ifBlank { "-" }}  |  Email: ${order.customerEmail.ifBlank { "-" }}", MARGIN, y, PAGE_WIDTH - 2 * MARGIN, bodyPaint)
        y = drawWrappedText(c, "Delivery Address: ${order.deliveryAddress.ifBlank { "-" }}", MARGIN, y, PAGE_WIDTH - 2 * MARGIN, bodyPaint)
        y += 8f

        c.drawText("TAILOR STUDIO", MARGIN, y, secPaint); y += 16f
        val tailorIdDisplay = order.assignedTailorId.ifBlank { order.selectedTailorId }.take(10).ifBlank { "OPEN" }
        y = drawWrappedText(c, "Tailor: ${order.tailorName.ifBlank { "Unassigned (OPEN)" }}  |  Shop: ${order.shopName.ifBlank { "-" }}  |  ID: $tailorIdDisplay  |  Contact: ${order.tailorContact.ifBlank { "-" }}", MARGIN, y, PAGE_WIDTH - 2 * MARGIN, bodyPaint)
        y += 8f

        // Front & Side customer body photographs (if captured)
        val frontBmp = ImageEncodingHelper.base64ToBitmap(order.frontPhotoBase64)
        val sideBmp = ImageEncodingHelper.base64ToBitmap(order.sidePhotoBase64)
        if (frontBmp != null || sideBmp != null) {
            c.drawText("CAPTURED BODY REFERENCE PHOTOS (Model: ${order.measurementModelVersion.ifBlank { "Standard AI" }})", MARGIN, y, secPaint)
            y += 10f
            val boxH = 110f
            val boxW = 90f
            if (frontBmp != null) {
                val rectF = android.graphics.RectF(MARGIN, y, MARGIN + boxW, y + boxH)
                c.drawBitmap(frontBmp, null, rectF, null)
                c.drawRect(rectF, borderPaint)
                c.drawText("Front View", MARGIN + 18f, y + boxH + 12f, bodyPaint)
            }
            if (sideBmp != null) {
                val sx = MARGIN + boxW + 20f
                val rectS = android.graphics.RectF(sx, y, sx + boxW, y + boxH)
                c.drawBitmap(sideBmp, null, rectS, null)
                c.drawRect(rectS, borderPaint)
                c.drawText("Side View", sx + 20f, y + boxH + 12f, bodyPaint)
            }
            y += boxH + 26f
        }

        c.drawText("GARMENT & CUSTOMIZATION", MARGIN, y, secPaint); y += 16f
        y = drawWrappedText(c, "Garment: ${order.garmentType} (${order.garmentSection})  |  Fabric (${order.fabricSupplyMode}): ${order.fabricName.ifBlank { order.fabricDetails }}  |  Colour: ${order.colorPreference.ifBlank { "-" }}", MARGIN, y, PAGE_WIDTH - 2 * MARGIN, bodyPaint)
        y = drawWrappedText(c, "Neck: ${order.neckDesign.ifBlank { "-" }}  |  Collar: ${order.collarDesign.ifBlank { "-" }}  |  Sleeves: ${order.sleeveStyle.ifBlank { "-" }}  |  Fitting: ${order.fittingStyle}", MARGIN, y, PAGE_WIDTH - 2 * MARGIN, bodyPaint)
        if (order.buttonDesign.isNotBlank() || order.pocketStyle.isNotBlank() || order.embroideryStyle.isNotBlank()) {
            y = drawWrappedText(c, "Buttons/Pocket/Embroidery: ${order.buttonDesign} • ${order.pocketStyle} • ${order.embroideryStyle}", MARGIN, y, PAGE_WIDTH - 2 * MARGIN, bodyPaint)
        }
        y += 10f

        c.drawText("MEASUREMENTS (IN ${order.measurementUnit.uppercase()})  —  Status: ${order.measurementVerifiedStatus}", MARGIN, y, secPaint)
        y += 18f

        // Table Header
        c.drawRect(MARGIN, y - 12f, PAGE_WIDTH - MARGIN, y + 6f, rowBg)
        c.drawText("Measurement Field", MARGIN + 6f, y, boldPaint)
        c.drawText("AI Estimate", 195f, y, boldPaint)
        c.drawText("Conf / ±Err", 290f, y, boldPaint)
        c.drawText("Final Verified", 405f, y, boldPaint)
        c.drawText("Status", 495f, y, boldPaint)
        y += 18f

        val entries = order.measurementSnapshot.entries.toList()
        if (entries.isEmpty()) {
            c.drawText("No structured measurements attached.", MARGIN + 6f, y, bodyPaint)
            y += 18f
        } else {
            entries.forEach { (key, confirmedVal) ->
                if (y > PAGE_HEIGHT - 120f) {
                    pdf.finishPage(page)
                    pageNo += 1
                    page = pdf.startPage(PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNo).create())
                    c = page.canvas
                    drawHeaderAndFooter(c, pageNo)
                    y = 98f
                }
                val confirmedCm = FormatUtils.convertValue(confirmedVal, order.measurementUnit, BodyMeasurement.UNIT_CM)
                val aiCm = order.measurementAiSnapshot[key]?.let {
                    FormatUtils.convertValue(it, order.measurementUnit, BodyMeasurement.UNIT_CM)
                }
                val confVal = order.measurementConfidenceSnapshot[key]
                val errVal = order.measurementErrorRanges[key]
                val confErrStr = buildString {
                    if (confVal != null && confVal > 0) append("${(confVal * 100).toInt()}%")
                    if (errVal != null && errVal > 0) {
                        if (isNotEmpty()) append(" ")
                        append("±${FormatUtils.formatDecimal(errVal)}")
                    }
                    if (isEmpty()) append("-")
                }
                c.drawText(key, MARGIN + 6f, y, bodyPaint)
                c.drawText(aiCm?.let { "${FormatUtils.formatDecimal(it)} cm" } ?: "-", 195f, y, bodyPaint)
                c.drawText(confErrStr, 290f, y, bodyPaint)
                c.drawText("${FormatUtils.formatDecimal(confirmedCm)} cm", 405f, y, boldPaint)
                c.drawText(if (order.measurementVerifiedStatus.contains("Verified", true)) "Tailor OK" else if (order.customerConfirmedMeasurements) "Cust OK" else "Pending", 495f, y, bodyPaint)
                c.drawLine(MARGIN, y + 5f, PAGE_WIDTH - MARGIN, y + 5f, borderPaint)
                y += 18f
            }
        }

        if (y > PAGE_HEIGHT - 140f) {
            pdf.finishPage(page)
            pageNo += 1
            page = pdf.startPage(PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNo).create())
            c = page.canvas
            drawHeaderAndFooter(c, pageNo)
            y = 98f
        }
        y += 12f
        c.drawText("PAYMENT ESTIMATE SUMMARY", MARGIN, y, secPaint); y += 16f
        c.drawText("Fabric Cost: ${FormatUtils.formatCurrency(order.fabricCost)}   |   Stitching: ${FormatUtils.formatCurrency(order.stitchingCost)}   |   Additional: ${FormatUtils.formatCurrency(order.additionalCharges)}", MARGIN, y, bodyPaint); y += 16f
        c.drawText("Delivery: ${FormatUtils.formatCurrency(order.deliveryFee)}   |   Discount: -${FormatUtils.formatCurrency(order.discountAmount)}   |   Estimated Total: ${FormatUtils.formatCurrency(order.totalAmount)}", MARGIN, y, boldPaint); y += 22f

        c.drawRect(MARGIN, y, PAGE_WIDTH - MARGIN, y + 36f, borderPaint)
        c.drawText("Customer Confirmed: ${if (order.customerConfirmedMeasurements) "YES" else "NO"}    |    Tailor Verification: ${order.measurementVerifiedStatus}", MARGIN + 10f, y + 22f, boldPaint)

        pdf.finishPage(page)
        val dir = File(context.cacheDir, "patterns").apply { mkdirs() }
        val outFile = File(dir, "TailorTwin_Measurement_Report_${order.orderId.take(8)}.pdf")
        FileOutputStream(outFile).use { pdf.writeTo(it) }
        pdf.close()
        return outFile
    }

    fun generateFinalInvoicePdf(
        context: Context,
        order: TailoringOrder,
        payments: List<PaymentRecord>
    ): File {
        val pdf = PdfDocument()
        val page = pdf.startPage(PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, 1).create())
        val c = page.canvas

        val headerBg = Paint().apply { color = Color.parseColor("#0F172A") }
        val boxBg = Paint().apply { color = Color.parseColor("#F8FAFC") }
        val borderPaint = Paint().apply { color = Color.parseColor("#CBD5E1"); strokeWidth = 1f; style = Paint.Style.STROKE }
        val whiteBold = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = 19f; isFakeBoldText = true }
        val whiteSub = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#FDE68A"); textSize = 11f }
        val secPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#0F172A"); textSize = 12.5f; isFakeBoldText = true }
        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#334155"); textSize = 11f }
        val boldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#0F172A"); textSize = 11.5f; isFakeBoldText = true }

        c.drawRect(0f, 0f, PAGE_WIDTH.toFloat(), 84f, headerBg)
        c.drawText("TAILORTWIN FINAL INVOICE", MARGIN, 38f, whiteBold)
        c.drawText("Invoice #INV-${order.orderId.take(8).uppercase()}   •   Issued ${FormatUtils.formatDate(System.currentTimeMillis())}", MARGIN, 62f, whiteSub)

        var y = 112f
        c.drawText("BILLED TO (CUSTOMER)", MARGIN, y, secPaint)
        c.drawText("PROVIDED BY (TAILOR)", 310f, y, secPaint)
        y += 16f
        c.drawText(order.customerName, MARGIN, y, boldPaint)
        c.drawText(order.shopName.ifBlank { order.tailorName.ifBlank { "TailorTwin Studio" } }, 310f, y, boldPaint)
        y += 15f
        c.drawText(order.customerPhone.ifBlank { order.customerEmail }, MARGIN, y, bodyPaint)
        c.drawText(order.tailorContact.ifBlank { order.tailorName }, 310f, y, bodyPaint)
        y += 15f
        y = drawWrappedText(c, "Delivery Address: ${order.deliveryAddress.ifBlank { "Studio Pickup" }}  (${order.deliveryStatus})", MARGIN, y, PAGE_WIDTH - 2 * MARGIN, bodyPaint)

        y += 12f
        c.drawRect(MARGIN, y, PAGE_WIDTH - MARGIN, y + 150f, boxBg)
        c.drawRect(MARGIN, y, PAGE_WIDTH - MARGIN, y + 150f, borderPaint)
        val innerX = MARGIN + 12f
        var by = y + 20f
        c.drawText("ITEMIZED CHARGES — ${order.garmentType}", innerX, by, secPaint); by += 20f
        c.drawText("Fabric (${order.fabricName.ifBlank { order.fabricDetails }}): ${FormatUtils.formatCurrency(order.fabricCost)}", innerX, by, bodyPaint); by += 18f
        c.drawText("Stitching Charges: ${FormatUtils.formatCurrency(order.stitchingCost)}   |   Additional: ${FormatUtils.formatCurrency(order.additionalCharges)}", innerX, by, bodyPaint); by += 18f
        c.drawText("Delivery Fee: ${FormatUtils.formatCurrency(order.deliveryFee)}   |   Taxes: ${FormatUtils.formatCurrency(order.taxAmount)}   |   Discount: -${FormatUtils.formatCurrency(order.discountAmount)}", innerX, by, bodyPaint); by += 22f
        c.drawText("FINAL INVOICE TOTAL: ${FormatUtils.formatCurrency(order.totalAmount)}", innerX, by, boldPaint); by += 18f
        c.drawText("Amount Paid: ${FormatUtils.formatCurrency(order.advanceAmount)}   |   Balance Due: ${FormatUtils.formatCurrency(order.remainingAmount)}   |   Status: ${order.paymentStatus}", innerX, by, boldPaint)

        y += 174f
        c.drawText("PAYMENT TRANSACTIONS", MARGIN, y, secPaint); y += 18f
        if (payments.isEmpty()) {
            c.drawText("No payment transactions recorded yet.", MARGIN, y, bodyPaint)
        } else {
            payments.take(8).forEach { p ->
                val tx = if (p.transactionId.isNotBlank()) " • Txn: ${p.transactionId}" else ""
                c.drawText("• ${FormatUtils.formatCurrency(p.amount)} via ${p.paymentMethod} (${FormatUtils.formatDate(p.paymentDate)})$tx", MARGIN, y, bodyPaint)
                y += 16f
            }
        }

        c.drawLine(MARGIN, PAGE_HEIGHT - 40f, PAGE_WIDTH - MARGIN, PAGE_HEIGHT - 40f, borderPaint)
        c.drawText("TailorTwin AI-Powered Smart Tailoring Marketplace  •  Page 1 of 1", MARGIN, PAGE_HEIGHT - 20f, bodyPaint)

        pdf.finishPage(page)
        val dir = File(context.cacheDir, "patterns").apply { mkdirs() }
        val outFile = File(dir, "TailorTwin_Invoice_${order.orderId.take(8)}.pdf")
        FileOutputStream(outFile).use { pdf.writeTo(it) }
        pdf.close()
        return outFile
    }

    private fun drawWrappedText(
        canvas: Canvas,
        text: String,
        x: Float,
        startY: Float,
        maxWidth: Float,
        paint: Paint
    ): Float {
        val words = text.split(" ")
        var line = StringBuilder()
        var y = startY
        for (word in words) {
            val candidate = if (line.isEmpty()) word else "$line $word"
            if (paint.measureText(candidate) > maxWidth && line.isNotEmpty()) {
                canvas.drawText(line.toString(), x, y, paint)
                y += 15f
                line = StringBuilder(word)
            } else {
                line = StringBuilder(candidate)
            }
        }
        if (line.isNotEmpty()) {
            canvas.drawText(line.toString(), x, y, paint)
            y += 15f
        }
        return y
    }
}
