package com.tailortwins.viste.ui.studio

import android.os.Bundle
import androidx.lifecycle.lifecycleScope
import com.tailortwins.viste.data.repository.CustomerRepository
import com.tailortwins.viste.data.repository.OrderRepository
import com.tailortwins.viste.data.repository.StudioAnalyticsReport
import com.tailortwins.viste.data.repository.StudioRepository
import com.tailortwins.viste.databinding.ActivityReportsAnalyticsBinding
import com.tailortwins.viste.ui.common.BaseActivity
import com.tailortwins.viste.ui.common.PdfViewerActivity
import com.tailortwins.viste.util.BillPdfGenerator
import com.tailortwins.viste.util.FormatUtils
import com.tailortwins.viste.util.PdfDocumentHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class ReportsAnalyticsActivity : BaseActivity() {

    private lateinit var binding: ActivityReportsAnalyticsBinding
    private lateinit var orderRepository: OrderRepository
    private lateinit var customerRepository: CustomerRepository
    private lateinit var studioRepository: StudioRepository
    private var latestReport: StudioAnalyticsReport? = null
    private var totalCustomersCount: Int = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityReportsAnalyticsBinding.inflate(layoutInflater)
        setContentView(binding.root)

        orderRepository = OrderRepository(this)
        customerRepository = CustomerRepository(this)
        studioRepository = StudioRepository(this)

        binding.toolbar.setNavigationOnClickListener { finish() }
        binding.btnExportReportPdf.setOnClickListener { exportPdf() }
    }

    override fun onResume() {
        super.onResume()
        loadReports()
    }

    private fun loadReports() {
        showLoading("Analyzing studio reports…")
        lifecycleScope.launch {
            val orders = orderRepository.getOrders().getOrDefault(emptyList())
            val payments = studioRepository.getAllPaymentsForStudio().getOrDefault(emptyList())
            val customers = customerRepository.getCustomers().getOrDefault(emptyList())
            hideLoading()

            totalCustomersCount = customers.size
            val report = studioRepository.computeAnalyticsReport(orders, payments)
            latestReport = report

            binding.tvReportOrdersBreakdown.text = buildString {
                append("• Total Registered Customers: $totalCustomersCount\n")
                append("• Daily Orders (Today): ${report.dailyOrders}\n")
                append("• Weekly Orders (7 days): ${report.weeklyOrders}\n")
                append("• Monthly Orders (This month): ${report.monthlyOrders}\n")
                append("• Pending / Active Orders: ${report.pendingOrders}\n")
                append("• Delivered Orders: ${report.deliveredOrders}\n")
                append("• Cancelled Orders: ${report.cancelledOrders}")
            }

            binding.tvReportRevenueBreakdown.text = buildString {
                append("• Total Billed Revenue: ${FormatUtils.formatCurrency(report.totalRevenue)}\n")
                append("• Amount Received: ${FormatUtils.formatCurrency(report.amountReceived)}\n")
                append("• Pending Payment Balance: ${FormatUtils.formatCurrency(report.pendingAmount)}\n")
                append("• Today's Collections: ${FormatUtils.formatCurrency(report.todaysCollections)}\n")
                append("• Monthly Collections: ${FormatUtils.formatCurrency(report.monthlyCollections)}")
            }

            binding.garmentChartView.setData(report.garmentCounts)

            binding.tvReportCustomerHistory.text = if (report.topCustomers.isEmpty()) {
                "No customer order history yet."
            } else {
                report.topCustomers.joinToString("\n") { (name, amt) ->
                    "• $name — Total Orders Value: ${FormatUtils.formatCurrency(amt)}"
                }
            }
        }
    }

    private fun exportPdf() {
        val report = latestReport ?: return
        showLoading("Generating studio analytics PDF…")
        lifecycleScope.launch {
            val saved = withContext(Dispatchers.IO) {
                val file = BillPdfGenerator.generateStudioReportPdf(
                    context = this@ReportsAnalyticsActivity,
                    report = report,
                    totalCustomers = totalCustomersCount
                )
                PdfDocumentHelper.savePdfToDownloads(this@ReportsAnalyticsActivity, file, file.name)
            }
            hideLoading()
            showSnackbar("Studio Report PDF downloaded to ${saved.publicDisplayPath}")
            startActivity(
                PdfViewerActivity.createIntent(
                    context = this@ReportsAnalyticsActivity,
                    internalFile = saved.internalFile,
                    publicDisplayPath = saved.publicDisplayPath,
                    title = "Studio Analytics Report"
                )
            )
        }
    }
}
