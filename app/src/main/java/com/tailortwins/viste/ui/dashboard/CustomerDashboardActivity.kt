package com.tailortwins.viste.ui.dashboard

import android.content.Intent
import android.os.Bundle
import android.view.View
import androidx.appcompat.app.AlertDialog
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.firebase.firestore.ListenerRegistration
import com.tailortwins.viste.R
import com.tailortwins.viste.data.repository.AuthRepository
import com.tailortwins.viste.data.repository.MarketplaceRepository
import com.tailortwins.viste.data.repository.MeasurementRepository
import com.tailortwins.viste.data.repository.OrderRepository
import com.tailortwins.viste.databinding.ActivityCustomerDashboardBinding
import com.tailortwins.viste.model.OrderStatus
import com.tailortwins.viste.model.TailoringOrder
import com.tailortwins.viste.ui.auth.LoginActivity
import com.tailortwins.viste.ui.common.BaseActivity
import com.tailortwins.viste.ui.common.PdfViewerActivity
import com.tailortwins.viste.ui.customer.CustomerProfileActivity
import com.tailortwins.viste.ui.marketplace.ConversationsActivity
import com.tailortwins.viste.ui.marketplace.CreateMarketplaceOrderActivity
import com.tailortwins.viste.ui.marketplace.FindTailorsActivity
import com.tailortwins.viste.ui.marketplace.GarmentCategoriesActivity
import com.tailortwins.viste.ui.marketplace.MyPdfsActivity
import com.tailortwins.viste.ui.marketplace.OrderChatActivity
import com.tailortwins.viste.ui.measurement.CameraScanActivity
import com.tailortwins.viste.ui.measurement.MeasurementFormActivity
import com.tailortwins.viste.ui.measurement.MeasurementHistoryActivity
import com.tailortwins.viste.ui.order.OrderAdapter
import com.tailortwins.viste.ui.order.OrderDetailActivity
import com.tailortwins.viste.ui.order.OrderListActivity
import com.tailortwins.viste.ui.pattern.PatternStudioActivity
import com.tailortwins.viste.ui.studio.NotificationsActivity
import com.tailortwins.viste.util.BillPdfGenerator
import com.tailortwins.viste.util.PdfDocumentHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class CustomerDashboardActivity : BaseActivity() {

    private lateinit var binding: ActivityCustomerDashboardBinding
    private lateinit var authRepository: AuthRepository
    private lateinit var orderRepository: OrderRepository
    private lateinit var measurementRepository: MeasurementRepository
    private lateinit var marketplaceRepository: MarketplaceRepository
    private lateinit var orderAdapter: OrderAdapter
    private var customerOrders: List<TailoringOrder> = emptyList()
    private var ordersListener: ListenerRegistration? = null
    private var conversationsListener: ListenerRegistration? = null
    private var notificationsListener: ListenerRegistration? = null
    private val shownAlertIds = mutableSetOf<String>()

    private val notifPermLauncher = registerForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
    ) { /* optional notification consent */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityCustomerDashboardBinding.inflate(layoutInflater)
        setContentView(binding.root)

        authRepository = AuthRepository(this)
        orderRepository = OrderRepository(this)
        measurementRepository = MeasurementRepository(this)
        marketplaceRepository = MarketplaceRepository(this)

        setupHeader()
        setupRecyclerView()
        setupListeners()
        requestNotificationPermissionIfNeeded()
        lifecycleScope.launch {
            com.tailortwins.viste.util.TailorTwinMessagingService.syncFcmToken(this@CustomerDashboardActivity)
        }
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            val granted = androidx.core.content.ContextCompat.checkSelfPermission(
                this, android.Manifest.permission.POST_NOTIFICATIONS
            ) == android.content.pm.PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notifPermLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    override fun onStart() {
        super.onStart()
        startLiveOrdersListener()
        startLiveChatAndNotifListeners()
    }

    override fun onStop() {
        super.onStop()
        ordersListener?.remove()
        ordersListener = null
        conversationsListener?.remove()
        conversationsListener = null
        notificationsListener?.remove()
        notificationsListener = null
    }

    override fun onResume() {
        super.onResume()
        loadCustomerData()
    }

    private fun startLiveOrdersListener() {
        ordersListener?.remove()
        ordersListener = orderRepository.observeCustomerOrders(
            onChanged = { list -> bindCustomerOrders(list) },
            onError = { /* handled on explicit refresh */ }
        )
    }

    private fun startLiveChatAndNotifListeners() {
        val myUid = authRepository.getCurrentUid().orEmpty()
        conversationsListener?.remove()
        conversationsListener = marketplaceRepository.observeMyConversations(
            onChanged = { list ->
                val totalUnread = list.sumOf { it.unreadFor(myUid) }
                binding.tvCustomerMessagesTitle.text = if (totalUnread > 0) {
                    "Messages ($totalUnread unread)"
                } else {
                    "Messages"
                }
                list.filter { it.unreadFor(myUid) > 0 }.forEach { conv ->
                    lifecycleScope.launch { marketplaceRepository.acknowledgeDeliveredMessages(conv.conversationId) }
                }
            },
            onError = { }
        )

        notificationsListener?.remove()
        notificationsListener = marketplaceRepository.observeUnreadNotifications { alerts ->
            alerts.take(3).forEach { notif ->
                if (shownAlertIds.add(notif.notificationId)) {
                    com.tailortwins.viste.util.TailorTwinMessagingService.showDeepLinkedNotification(
                        context = this,
                        title = notif.title,
                        body = notif.message,
                        type = notif.type,
                        orderId = notif.orderId,
                        conversationId = notif.conversationId,
                        dedupeKey = notif.notificationId
                    )
                }
            }
        }
    }

    private fun bindCustomerOrders(list: List<TailoringOrder>) {
        customerOrders = list
        binding.tvMyTotalOrders.text = list.size.toString()
        binding.tvMyActiveOrders.text = list.count {
            val st = OrderStatus.fromLabel(it.status)
            st.isOpenOrder()
        }.toString()
        binding.tvMyReadyOrders.text = list.count {
            val st = OrderStatus.fromLabel(it.status)
            st == OrderStatus.READY || st == OrderStatus.OUT_FOR_DELIVERY || st == OrderStatus.DELIVERED || st == OrderStatus.COMPLETED
        }.toString()

        orderAdapter.submitList(list.take(6))
        binding.tvCustomerOrdersEmpty.visibility =
            if (list.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun setupHeader() {
        val profile = authRepository.getCachedProfile()
        if (profile != null) {
            binding.tvCustomerGreeting.text = "Hello, ${profile.fullName.ifBlank { "Customer" }}"
            val phonePart = if (profile.phone.isNotBlank()) " • ${profile.phone}" else ""
            binding.tvCustomerContact.text = "${profile.email}$phonePart"
        }
    }

    private fun setupRecyclerView() {
        orderAdapter = OrderAdapter { order ->
            startActivity(
                Intent(this, OrderDetailActivity::class.java)
                    .putExtra(OrderDetailActivity.EXTRA_ORDER_ID, order.orderId)
                    .putExtra(OrderDetailActivity.EXTRA_CUSTOMER_MODE, true)
            )
        }
        binding.rvCustomerOrders.layoutManager = LinearLayoutManager(this)
        binding.rvCustomerOrders.adapter = orderAdapter
    }

    private fun setupListeners() {
        binding.swipeRefresh.setOnRefreshListener { loadCustomerData() }
        binding.btnCustomerLogout.setOnClickListener { confirmLogout() }

        binding.cardCustomerCameraScan.setOnClickListener {
            startActivity(
                Intent(this, CameraScanActivity::class.java)
                    .putExtra(CameraScanActivity.EXTRA_RETURN_RESULT, false)
                    .putExtra(MeasurementFormActivity.EXTRA_CUSTOMER_MODE, true)
            )
        }

        binding.cardMyMeasurements.setOnClickListener {
            val uid = authRepository.getCurrentUid().orEmpty()
            startActivity(
                Intent(this, MeasurementHistoryActivity::class.java)
                    .putExtra(MeasurementHistoryActivity.EXTRA_CUSTOMER_ID, uid)
                    .putExtra(MeasurementFormActivity.EXTRA_CUSTOMER_MODE, true)
            )
        }

        binding.cardMyPatternPdf.setOnClickListener { openLatestMeasurementInPatternStudio() }

        binding.cardTrackMyOrders.setOnClickListener { openCustomerOrders() }
        binding.cardMyTotalOrders.setOnClickListener { openCustomerOrders() }
        binding.cardMyActiveOrders.setOnClickListener { openCustomerOrders(OrderStatus.IN_PROGRESS.label) }
        binding.cardMyReadyOrders.setOnClickListener { openCustomerOrders(OrderStatus.READY.label) }
        binding.tvViewAllMyOrders.setOnClickListener { openCustomerOrders() }

        binding.cardDownloadMyBills.setOnClickListener { downloadAllCustomerBillsPdf() }

        binding.cardCreateMarketplaceOrder.setOnClickListener {
            startActivity(Intent(this, CreateMarketplaceOrderActivity::class.java))
        }
        binding.cardFindTailors.setOnClickListener {
            startActivity(Intent(this, FindTailorsActivity::class.java))
        }
        binding.cardGarmentCategories.setOnClickListener {
            startActivity(Intent(this, GarmentCategoriesActivity::class.java))
        }
        binding.cardCustomerPdfs.setOnClickListener {
            startActivity(Intent(this, MyPdfsActivity::class.java))
        }
        binding.cardCustomerNotifications.setOnClickListener {
            startActivity(
                Intent(this, NotificationsActivity::class.java)
                    .putExtra(NotificationsActivity.EXTRA_CUSTOMER_MODE, true)
            )
        }
        binding.cardCustomerProfile.setOnClickListener {
            startActivity(Intent(this, CustomerProfileActivity::class.java))
        }
        binding.cardCustomerMessages.setOnClickListener {
            startActivity(Intent(this, ConversationsActivity::class.java))
        }
    }

    private fun openCustomerOrders(statusFilter: String? = null) {
        val intent = Intent(this, OrderListActivity::class.java)
            .putExtra(OrderListActivity.EXTRA_CUSTOMER_MODE, true)
        if (statusFilter != null) {
            intent.putExtra(OrderListActivity.EXTRA_FILTER_STATUS, statusFilter)
        }
        startActivity(intent)
    }

    private fun openLatestMeasurementInPatternStudio() {
        showLoading("Loading your measurements…")
        lifecycleScope.launch {
            val res = measurementRepository.getMeasurementsForCurrentUser()
            hideLoading()
            val latest = res.getOrDefault(emptyList()).firstOrNull()
            val intent = Intent(this@CustomerDashboardActivity, PatternStudioActivity::class.java)
            if (latest != null) {
                intent.putExtra(PatternStudioActivity.EXTRA_MEASUREMENT, latest)
            }
            startActivity(intent)
        }
    }

    private fun downloadAllCustomerBillsPdf() {
        showLoading("Generating status & bills PDF…")
        lifecycleScope.launch {
            val orders = if (customerOrders.isNotEmpty()) {
                customerOrders
            } else {
                orderRepository.getOrders().getOrDefault(emptyList())
            }
            val saved = withContext(Dispatchers.IO) {
                val file = BillPdfGenerator.generateAllStatusBillsPdf(
                    context = this@CustomerDashboardActivity,
                    orders = orders,
                    reportTitle = "My Order Status & Bills"
                )
                PdfDocumentHelper.savePdfToDownloads(
                    context = this@CustomerDashboardActivity,
                    sourceFile = file,
                    displayFileName = file.name
                )
            }
            hideLoading()
            startActivity(
                PdfViewerActivity.createIntent(
                    context = this@CustomerDashboardActivity,
                    internalFile = saved.internalFile,
                    publicDisplayPath = saved.publicDisplayPath,
                    title = "My Status & Bills PDF"
                )
            )
        }
    }

    private fun loadCustomerData() {
        binding.progressCustomerOrders.visibility = View.VISIBLE
        lifecycleScope.launch {
            val res = orderRepository.getOrders()
            binding.progressCustomerOrders.visibility = View.GONE
            binding.swipeRefresh.isRefreshing = false

            res.onSuccess { list ->
                bindCustomerOrders(list)
            }.onFailure { err ->
                binding.tvCustomerOrdersEmpty.visibility = View.VISIBLE
                binding.tvCustomerOrdersEmpty.text =
                    err.localizedMessage ?: "Unable to load your orders."
            }
        }
    }

    private fun confirmLogout() {
        AlertDialog.Builder(this)
            .setTitle(R.string.logout)
            .setMessage("Are you sure you want to log out of TailorTwin?")
            .setPositiveButton(R.string.logout) { _, _ ->
                authRepository.logout()
                startActivity(Intent(this, LoginActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                })
                finish()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }
}
