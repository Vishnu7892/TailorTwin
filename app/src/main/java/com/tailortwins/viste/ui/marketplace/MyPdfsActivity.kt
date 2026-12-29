package com.tailortwins.viste.ui.marketplace

import android.os.Bundle
import androidx.appcompat.app.AlertDialog
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.tailortwins.viste.data.repository.OrderRepository
import com.tailortwins.viste.databinding.ActivityMyPdfsBinding
import com.tailortwins.viste.model.TailoringOrder
import com.tailortwins.viste.ui.common.BaseActivity
import com.tailortwins.viste.ui.common.PdfViewerActivity
import com.tailortwins.viste.ui.order.OrderAdapter
import com.tailortwins.viste.util.BillPdfGenerator
import com.tailortwins.viste.util.PdfDocumentHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MyPdfsActivity : BaseActivity() {

    private lateinit var binding: ActivityMyPdfsBinding
    private lateinit var orderRepository: OrderRepository
    private lateinit var adapter: OrderAdapter
    private var orders: List<TailoringOrder> = emptyList()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMyPdfsBinding.inflate(layoutInflater)
        setContentView(binding.root)

        orderRepository = OrderRepository(this)
        binding.toolbar.setNavigationOnClickListener { finish() }

        adapter = OrderAdapter { order -> showOrderPdfChoices(order) }
        binding.rvPdfOrders.layoutManager = LinearLayoutManager(this)
        binding.rvPdfOrders.adapter = adapter

        binding.btnDownloadAllBillsFromPdfs.setOnClickListener {
            showLoading("Generating All Status Bills PDF…")
            lifecycleScope.launch {
                val saved = withContext(Dispatchers.IO) {
                    val file = BillPdfGenerator.generateAllStatusBillsPdf(this@MyPdfsActivity, orders)
                    PdfDocumentHelper.savePdfToDownloads(this@MyPdfsActivity, file, file.name)
                }
                hideLoading()
                startActivity(
                    PdfViewerActivity.createIntent(
                        this@MyPdfsActivity, saved.internalFile, saved.publicDisplayPath, "All Status Bills PDF"
                    )
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        lifecycleScope.launch {
            orders = orderRepository.getOrders().getOrDefault(emptyList())
            adapter.submitList(orders)
        }
    }

    private fun showOrderPdfChoices(order: TailoringOrder) {
        val options = arrayOf(
            "1. Measurement Report PDF (cm)",
            "2. Final Invoice PDF",
            "3. Payment Receipt / Order Bill PDF",
            "4. Pending Balance Statement PDF"
        )
        AlertDialog.Builder(this)
            .setTitle("Order #${order.orderId.take(8).uppercase()} PDFs")
            .setItems(options) { _, which ->
                generatePdfChoice(order, which)
            }
            .show()
    }

    private fun generatePdfChoice(order: TailoringOrder, choice: Int) {
        showLoading("Generating A4 PDF…")
        lifecycleScope.launch {
            val payments = orderRepository.getPaymentsForOrder(order.orderId).getOrDefault(emptyList())
            val (saved, title) = withContext(Dispatchers.IO) {
                val raw = when (choice) {
                    0 -> BillPdfGenerator.generateMeasurementReportPdf(this@MyPdfsActivity, order)
                    1 -> BillPdfGenerator.generateFinalInvoicePdf(this@MyPdfsActivity, order, payments)
                    3 -> BillPdfGenerator.generatePendingBalanceStatementPdf(this@MyPdfsActivity, order, payments)
                    else -> {
                        val lastPay = payments.firstOrNull()
                        if (lastPay != null) {
                            BillPdfGenerator.generatePaymentReceiptPdf(this@MyPdfsActivity, lastPay, order)
                        } else {
                            BillPdfGenerator.generateOrderBillPdf(this@MyPdfsActivity, order, payments)
                        }
                    }
                }
                val res = PdfDocumentHelper.savePdfToDownloads(this@MyPdfsActivity, raw, raw.name)
                res to when (choice) {
                    0 -> "Measurement Report PDF"
                    1 -> "Final Invoice PDF"
                    3 -> "Pending Balance Statement PDF"
                    else -> "Payment Receipt PDF"
                }
            }
            hideLoading()
            startActivity(
                PdfViewerActivity.createIntent(
                    this@MyPdfsActivity, saved.internalFile, saved.publicDisplayPath, title
                )
            )
        }
    }
}
