package com.tailortwins.viste.ui.studio

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.tailortwins.viste.R
import com.tailortwins.viste.data.repository.OrderRepository
import com.tailortwins.viste.data.repository.StudioRepository
import com.tailortwins.viste.databinding.ActivityPaymentsLedgerBinding
import com.tailortwins.viste.databinding.ItemPaymentLedgerBinding
import com.tailortwins.viste.model.OrderStatus
import com.tailortwins.viste.model.PaymentRecord
import com.tailortwins.viste.model.TailoringOrder
import com.tailortwins.viste.ui.common.BaseActivity
import com.tailortwins.viste.ui.common.PdfViewerActivity
import com.tailortwins.viste.ui.order.OrderDetailActivity
import com.tailortwins.viste.util.BillPdfGenerator
import com.tailortwins.viste.util.FormatUtils
import com.tailortwins.viste.util.PdfDocumentHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Calendar

class PaymentsLedgerActivity : BaseActivity() {

    private lateinit var binding: ActivityPaymentsLedgerBinding
    private lateinit var orderRepository: OrderRepository
    private lateinit var studioRepository: StudioRepository
    private lateinit var adapter: LedgerAdapter

    private var orders: List<TailoringOrder> = emptyList()
    private var payments: List<PaymentRecord> = emptyList()

    sealed class LedgerRow {
        data class PendingOrderRow(val order: TailoringOrder) : LedgerRow()
        data class ReceiptRow(val payment: PaymentRecord) : LedgerRow()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityPaymentsLedgerBinding.inflate(layoutInflater)
        setContentView(binding.root)

        orderRepository = OrderRepository(this)
        studioRepository = StudioRepository(this)
        binding.toolbar.setNavigationOnClickListener { finish() }

        adapter = LedgerAdapter { row ->
            when (row) {
                is LedgerRow.PendingOrderRow -> {
                    startActivity(
                        Intent(this, OrderDetailActivity::class.java)
                            .putExtra(OrderDetailActivity.EXTRA_ORDER_ID, row.order.orderId)
                    )
                }
                is LedgerRow.ReceiptRow -> generateReceiptPdf(row.payment)
            }
        }
        binding.rvPaymentsLedger.layoutManager = LinearLayoutManager(this)
        binding.rvPaymentsLedger.adapter = adapter

        binding.chipGroupPayFilter.setOnCheckedStateChangeListener { _, _ -> renderCurrentFilter() }
    }

    override fun onResume() {
        super.onResume()
        loadData()
    }

    private fun loadData() {
        showLoading("Loading studio payments…")
        lifecycleScope.launch {
            val ordersRes = orderRepository.getOrders()
            val payRes = studioRepository.getAllPaymentsForStudio()
            hideLoading()

            orders = ordersRes.getOrDefault(emptyList())
            payments = payRes.getOrDefault(emptyList())

            val report = studioRepository.computeAnalyticsReport(orders, payments)
            binding.tvPayTotalRevenue.text = FormatUtils.formatCurrency(report.totalRevenue)
            binding.tvPayReceived.text = FormatUtils.formatCurrency(report.amountReceived)
            binding.tvPayPending.text = FormatUtils.formatCurrency(report.pendingAmount)
            binding.tvCollectionsLine.text =
                "Today's Collections: ${FormatUtils.formatCurrency(report.todaysCollections)}  •  Monthly Collections: ${FormatUtils.formatCurrency(report.monthlyCollections)}"

            renderCurrentFilter()
        }
    }

    private fun renderCurrentFilter() {
        val checkedId = binding.chipGroupPayFilter.checkedChipId
        val now = System.currentTimeMillis()
        val cal = Calendar.getInstance().apply {
            timeInMillis = now
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val startOfDay = cal.timeInMillis
        cal.set(Calendar.DAY_OF_MONTH, 1)
        val startOfMonth = cal.timeInMillis

        val rows: List<LedgerRow> = when (checkedId) {
            R.id.chipPayPendingOrders -> orders
                .filter { OrderStatus.fromLabel(it.status) != OrderStatus.CANCELLED && it.remainingAmount > 0.0 }
                .map { LedgerRow.PendingOrderRow(it) }
            R.id.chipPayHistoryToday -> payments
                .filter { it.paymentDate >= startOfDay }
                .map { LedgerRow.ReceiptRow(it) }
            R.id.chipPayHistoryMonth -> payments
                .filter { it.paymentDate >= startOfMonth }
                .map { LedgerRow.ReceiptRow(it) }
            else -> payments.map { LedgerRow.ReceiptRow(it) }
        }

        adapter.submitList(rows)
        binding.tvPaymentsEmpty.visibility = if (rows.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun generateReceiptPdf(payment: PaymentRecord) {
        val linkedOrder = orders.firstOrNull { it.orderId == payment.orderId }
        showLoading("Generating payment receipt PDF…")
        lifecycleScope.launch {
            val saved = withContext(Dispatchers.IO) {
                val pdf = BillPdfGenerator.generatePaymentReceiptPdf(
                    context = this@PaymentsLedgerActivity,
                    payment = payment,
                    order = linkedOrder
                )
                PdfDocumentHelper.savePdfToDownloads(this@PaymentsLedgerActivity, pdf, pdf.name)
            }
            hideLoading()
            showSnackbar("Receipt downloaded to ${saved.publicDisplayPath}")
            startActivity(
                PdfViewerActivity.createIntent(
                    context = this@PaymentsLedgerActivity,
                    internalFile = saved.internalFile,
                    publicDisplayPath = saved.publicDisplayPath,
                    title = "Payment Receipt"
                )
            )
        }
    }

    class LedgerAdapter(
        private val onActionClick: (LedgerRow) -> Unit
    ) : RecyclerView.Adapter<LedgerAdapter.Holder>() {

        private val rows = mutableListOf<LedgerRow>()

        fun submitList(list: List<LedgerRow>) {
            rows.clear()
            rows.addAll(list)
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
            val b = ItemPaymentLedgerBinding.inflate(LayoutInflater.from(parent.context), parent, false)
            return Holder(b)
        }

        override fun onBindViewHolder(holder: Holder, position: Int) = holder.bind(rows[position])

        override fun getItemCount(): Int = rows.size

        inner class Holder(private val b: ItemPaymentLedgerBinding) : RecyclerView.ViewHolder(b.root) {
            fun bind(row: LedgerRow) {
                when (row) {
                    is LedgerRow.PendingOrderRow -> {
                        val o = row.order
                        b.tvPayRowTitle.text = "${o.customerName} • ${o.garmentType}"
                        b.tvPayRowAmount.text = FormatUtils.formatCurrency(o.remainingAmount)
                        b.tvPayRowSubtitle.text =
                            "Total: ${FormatUtils.formatCurrency(o.totalAmount)} | Paid: ${FormatUtils.formatCurrency(o.advanceAmount)} | Status: ${o.status}"
                        b.btnPayRowAction.text = "Collect Balance Payment"
                    }
                    is LedgerRow.ReceiptRow -> {
                        val p = row.payment
                        val namePart = if (p.customerName.isNotBlank()) p.customerName else "Order #${p.orderId.take(8)}"
                        b.tvPayRowTitle.text = "$namePart • ${p.paymentMethod}"
                        b.tvPayRowAmount.text = FormatUtils.formatCurrency(p.amount)
                        b.tvPayRowSubtitle.text =
                            "Paid ${FormatUtils.formatDateTime(p.paymentDate)} • ${p.paymentStatus}${if (p.notes.isNotBlank()) " • ${p.notes}" else ""}"
                        b.btnPayRowAction.text = "Download Payment Receipt PDF"
                    }
                }
                b.btnPayRowAction.setOnClickListener { onActionClick(row) }
            }
        }
    }
}
