package com.tailortwins.viste.ui.marketplace

import android.os.Bundle
import android.widget.ArrayAdapter
import androidx.lifecycle.lifecycleScope
import com.tailortwins.viste.data.repository.OrderRepository
import com.tailortwins.viste.databinding.ActivityPaymentCheckoutBinding
import com.tailortwins.viste.model.PaymentRecord
import com.tailortwins.viste.model.TailoringOrder
import com.tailortwins.viste.ui.common.BaseActivity
import com.tailortwins.viste.ui.common.PdfViewerActivity
import com.tailortwins.viste.util.BillPdfGenerator
import com.tailortwins.viste.util.FormatUtils
import com.tailortwins.viste.util.InputValidator
import com.tailortwins.viste.util.PdfDocumentHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class PaymentCheckoutActivity : BaseActivity() {

    private lateinit var binding: ActivityPaymentCheckoutBinding
    private lateinit var orderRepository: OrderRepository
    private var orderId: String = ""
    private var currentOrder: TailoringOrder? = null
    private var payments: List<PaymentRecord> = emptyList()

    private val paymentMethods = listOf("Cash", "UPI", "Google Pay", "PhonePe", "Paytm", "Other")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityPaymentCheckoutBinding.inflate(layoutInflater)
        setContentView(binding.root)

        orderId = intent.getStringExtra(EXTRA_ORDER_ID).orEmpty()
        if (orderId.isBlank()) {
            finish()
            return
        }

        orderRepository = OrderRepository(this)
        binding.toolbar.setNavigationOnClickListener { finish() }

        binding.actvSimplePayMethod.setAdapter(
            ArrayAdapter(this, android.R.layout.simple_dropdown_item_1line, paymentMethods)
        )
        binding.actvSimplePayMethod.setText("UPI", false)

        binding.btnRecordSimplePayment.setOnClickListener { recordSimplePayment() }
        binding.btnViewOrderBillPdf.setOnClickListener {
            openGeneratedPdf("Order Bill PDF") { BillPdfGenerator.generateOrderBillPdf(this, it, payments) }
        }
        binding.btnViewReceiptPdf.setOnClickListener {
            val latest = payments.firstOrNull()
            val ord = currentOrder ?: return@setOnClickListener
            if (latest == null) {
                showSnackbar("No recorded payment yet. Record a payment first to download receipt.")
                return@setOnClickListener
            }
            openGeneratedPdf("Payment Receipt PDF") {
                BillPdfGenerator.generatePaymentReceiptPdf(this, latest, ord)
            }
        }
        binding.btnViewCheckoutReceiptPdf.setOnClickListener {
            openGeneratedPdf("Final Paid Bill PDF") { BillPdfGenerator.generateFinalInvoicePdf(this, it, payments) }
        }
        binding.btnViewPendingStatementPdf.setOnClickListener {
            openGeneratedPdf("Pending Balance Statement PDF") {
                BillPdfGenerator.generatePendingBalanceStatementPdf(this, it, payments)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        loadOrder()
    }

    private fun loadOrder() {
        lifecycleScope.launch {
            orderRepository.getOrderById(orderId).onSuccess { ord ->
                currentOrder = ord
                payments = orderRepository.getPaymentsForOrder(orderId).getOrDefault(emptyList())

                val sumPaid = payments.filter { !it.paymentStatus.contains("FAIL", true) }.sumOf { it.amount }
                val paidDisplay = kotlin.math.max(ord.advanceAmount, sumPaid).coerceAtMost(ord.totalAmount)
                val balDisplay = (ord.totalAmount - paidDisplay).coerceAtLeast(0.0)
                val statusLabel = when {
                    balDisplay <= 0.0 -> "PAID IN FULL"
                    paidDisplay > 0.0 -> "PARTIALLY PAID (BALANCE DUE)"
                    else -> "PENDING (BALANCE DUE)"
                }

                binding.tvCheckoutTitle.text = "${ord.garmentType} • Order #${ord.orderId.take(8).uppercase()}"
                binding.tvCheckoutBreakdown.text = buildString {
                    append("Customer: ${ord.customerName}  |  Tailor: ${ord.shopName.ifBlank { ord.tailorName.ifBlank { "Open" } }}\n")
                    append("Fabric Cost: ${FormatUtils.formatCurrency(ord.fabricCost)}  |  Stitching: ${FormatUtils.formatCurrency(ord.stitchingCost)}\n")
                    append("Additional: ${FormatUtils.formatCurrency(ord.additionalCharges)}  |  Delivery: ${FormatUtils.formatCurrency(ord.deliveryFee)}\n")
                    append("Taxes: ${FormatUtils.formatCurrency(ord.taxAmount)}  |  Discount: -${FormatUtils.formatCurrency(ord.discountAmount)}\n\n")
                    append("Total Amount: ${FormatUtils.formatCurrency(ord.totalAmount)}\n")
                    append("Amount Paid (incl. Advance): ${FormatUtils.formatCurrency(paidDisplay)}\n")
                    append("Remaining Balance: ${FormatUtils.formatCurrency(balDisplay)}\n")
                    append("Payment Status: $statusLabel")
                }

                if (balDisplay > 0.0) {
                    binding.etSimplePayAmount.setText(FormatUtils.formatDecimal(balDisplay))
                    binding.btnRecordSimplePayment.isEnabled = true
                } else {
                    binding.etSimplePayAmount.setText("0")
                    binding.btnRecordSimplePayment.isEnabled = false
                }

                binding.tvCheckoutPayHistory.text = if (payments.isEmpty()) {
                    "Payment History: No payments recorded yet."
                } else {
                    "Payment History:\n" + payments.joinToString("\n") { p ->
                        "• ${FormatUtils.formatCurrency(p.amount)} via ${p.paymentMethod} • ${p.paymentStatus} (${FormatUtils.formatDate(p.paymentDate)})"
                    }
                }
            }.onFailure { err ->
                showSnackbar(err.localizedMessage ?: "Failed to load billing details.")
            }
        }
    }

    private fun recordSimplePayment() {
        val ord = currentOrder ?: return
        val amtStr = binding.etSimplePayAmount.text?.toString()?.trim().orEmpty()
        val amount = amtStr.toDoubleOrNull()
        if (!InputValidator.isPositiveNumber(amtStr) || amount == null) {
            showSnackbar("Enter a valid positive amount.")
            return
        }
        val method = binding.actvSimplePayMethod.text?.toString()?.trim().orEmpty().ifBlank { "UPI" }
        val notes = binding.etSimplePayNotes.text?.toString()?.trim().orEmpty()

        showLoading("Recording payment…")
        lifecycleScope.launch {
            val res = orderRepository.recordPayment(ord.orderId, amount, method, notes)
            hideLoading()
            res.onSuccess {
                showSnackbar("Payment marked Successful (Manually Recorded).")
                binding.etSimplePayNotes.setText("")
                loadOrder()
            }.onFailure { err ->
                showSnackbar(err.localizedMessage ?: "Failed to record payment.")
            }
        }
    }

    private fun openGeneratedPdf(title: String, generator: (TailoringOrder) -> File) {
        val ord = currentOrder ?: return
        showLoading("Generating $title…")
        lifecycleScope.launch {
            val saved = withContext(Dispatchers.IO) {
                val file = generator(ord)
                PdfDocumentHelper.savePdfToDownloads(this@PaymentCheckoutActivity, file, file.name)
            }
            hideLoading()
            showSnackbar("$title saved to ${saved.publicDisplayPath}")
            startActivity(
                PdfViewerActivity.createIntent(
                    this@PaymentCheckoutActivity, saved.internalFile, saved.publicDisplayPath, title
                )
            )
        }
    }

    companion object {
        const val EXTRA_ORDER_ID = "extra_order_id"
    }
}
