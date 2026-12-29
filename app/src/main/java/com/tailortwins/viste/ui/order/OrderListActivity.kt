package com.tailortwins.viste.ui.order

import android.content.Intent
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.tailortwins.viste.R
import com.tailortwins.viste.data.repository.OrderRepository
import com.tailortwins.viste.databinding.ActivityOrderListBinding
import com.tailortwins.viste.model.OrderStatus
import com.tailortwins.viste.model.TailoringOrder
import com.tailortwins.viste.ui.common.BaseActivity
import com.tailortwins.viste.ui.common.PdfViewerActivity
import com.tailortwins.viste.util.BillPdfGenerator
import com.tailortwins.viste.util.PdfDocumentHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class OrderListActivity : BaseActivity() {

    private lateinit var binding: ActivityOrderListBinding
    private lateinit var orderRepository: OrderRepository
    private lateinit var adapter: OrderAdapter
    private var allOrders: List<TailoringOrder> = emptyList()
    private var currentFilteredOrders: List<TailoringOrder> = emptyList()
    private var selectedStatusFilter: String? = null
    private var customerMode: Boolean = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityOrderListBinding.inflate(layoutInflater)
        setContentView(binding.root)

        orderRepository = OrderRepository(this)
        customerMode = intent.getBooleanExtra(EXTRA_CUSTOMER_MODE, false)
        binding.toolbar.setNavigationOnClickListener { finish() }

        if (customerMode) {
            binding.toolbar.title = "My Orders & Status Bills"
            binding.fabNewOrder.visibility = View.GONE
        }

        adapter = OrderAdapter { order ->
            startActivity(
                Intent(this, OrderDetailActivity::class.java)
                    .putExtra(OrderDetailActivity.EXTRA_ORDER_ID, order.orderId)
                    .putExtra(OrderDetailActivity.EXTRA_CUSTOMER_MODE, customerMode)
            )
        }
        binding.rvOrders.layoutManager = LinearLayoutManager(this)
        binding.rvOrders.adapter = adapter

        intent.getStringExtra(EXTRA_FILTER_STATUS)?.let { initialStatus ->
            selectedStatusFilter = initialStatus
            when (OrderStatus.fromLabel(initialStatus)) {
                OrderStatus.PENDING -> binding.chipPending.isChecked = true
                OrderStatus.CONFIRMED -> binding.chipConfirmed.isChecked = true
                OrderStatus.READY -> binding.chipReady.isChecked = true
                OrderStatus.DELIVERED -> binding.chipDelivered.isChecked = true
                OrderStatus.CANCELLED -> binding.chipCancelled.isChecked = true
                else -> binding.chipInProgress.isChecked = true
            }
        }

        binding.chipGroupStatus.setOnCheckedStateChangeListener { _, checkedIds ->
            val id = checkedIds.firstOrNull()
            selectedStatusFilter = when (id) {
                R.id.chipPending -> OrderStatus.PENDING.label
                R.id.chipConfirmed -> OrderStatus.CONFIRMED.label
                R.id.chipInProgress -> OrderStatus.IN_PROGRESS.label
                R.id.chipReady -> OrderStatus.READY.label
                R.id.chipDelivered -> OrderStatus.DELIVERED.label
                R.id.chipCancelled -> OrderStatus.CANCELLED.label
                else -> null
            }
            applyFilters()
        }

        binding.etSearchOrder.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                applyFilters()
            }
            override fun afterTextChanged(s: Editable?) = Unit
        })

        binding.swipeRefresh.setOnRefreshListener { loadOrders() }
        binding.fabNewOrder.setOnClickListener {
            startActivity(Intent(this, CreateOrderActivity::class.java))
        }
        binding.btnDownloadAllBillsPdf.setOnClickListener {
            downloadAllStatusBillsPdf()
        }
    }

    override fun onResume() {
        super.onResume()
        loadOrders()
    }

    private fun loadOrders() {
        binding.progressBar.visibility = View.VISIBLE
        lifecycleScope.launch {
            val res = orderRepository.getOrders()
            binding.progressBar.visibility = View.GONE
            binding.swipeRefresh.isRefreshing = false

            res.onSuccess { list ->
                allOrders = list
                applyFilters()
            }.onFailure { err ->
                allOrders = emptyList()
                adapter.submitList(emptyList())
                binding.tvEmpty.visibility = View.VISIBLE
                binding.tvEmpty.text = err.localizedMessage ?: "Failed to load orders."
                showSnackbar(err.localizedMessage ?: "Failed to load orders.")
            }
        }
    }

    private fun applyFilters() {
        val q = binding.etSearchOrder.text?.toString()?.trim()?.lowercase().orEmpty()
        val status = selectedStatusFilter
        val filtered = allOrders.filter { order ->
            val matchesStatus = status == null ||
                OrderStatus.fromLabel(order.status) == OrderStatus.fromLabel(status)
            val matchesQuery = q.isEmpty() ||
                order.customerName.lowercase().contains(q) ||
                order.garmentType.lowercase().contains(q) ||
                order.orderId.lowercase().contains(q)
            matchesStatus && matchesQuery
        }
        currentFilteredOrders = filtered
        adapter.submitList(filtered)
        binding.tvOrderCount.text = "${filtered.size} order(s)"
        binding.tvEmpty.visibility = if (filtered.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun downloadAllStatusBillsPdf() {
        val ordersToExport = currentFilteredOrders.ifEmpty { allOrders }
        val reportTitle = if (customerMode) {
            "My Order Status & Bills"
        } else if (selectedStatusFilter != null) {
            "Order Status Bills (${selectedStatusFilter})"
        } else {
            "All Order Status & Bills Report"
        }

        showLoading("Generating status & bills PDF…")
        lifecycleScope.launch {
            val saved = withContext(Dispatchers.IO) {
                val file = BillPdfGenerator.generateAllStatusBillsPdf(
                    context = this@OrderListActivity,
                    orders = ordersToExport,
                    reportTitle = reportTitle
                )
                PdfDocumentHelper.savePdfToDownloads(
                    context = this@OrderListActivity,
                    sourceFile = file,
                    displayFileName = file.name
                )
            }
            hideLoading()
            showSnackbar("Bills PDF downloaded to ${saved.publicDisplayPath}")
            startActivity(
                PdfViewerActivity.createIntent(
                    context = this@OrderListActivity,
                    internalFile = saved.internalFile,
                    publicDisplayPath = saved.publicDisplayPath,
                    title = reportTitle
                )
            )
        }
    }

    companion object {
        const val EXTRA_FILTER_STATUS = "extra_filter_status"
        const val EXTRA_CUSTOMER_MODE = "extra_customer_mode"
    }
}
