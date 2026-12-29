package com.tailortwins.viste.ui.dashboard

import android.content.Intent
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.widget.ArrayAdapter
import androidx.appcompat.app.AlertDialog
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.datepicker.MaterialDatePicker
import com.google.firebase.firestore.ListenerRegistration
import com.tailortwins.viste.R
import com.tailortwins.viste.data.repository.AuthRepository
import com.tailortwins.viste.data.repository.CustomerRepository
import com.tailortwins.viste.data.repository.MarketplaceRepository
import com.tailortwins.viste.data.repository.OrderRepository
import com.tailortwins.viste.data.repository.StudioRepository
import com.tailortwins.viste.databinding.ActivityTailorStudioDashboardBinding
import com.tailortwins.viste.databinding.DialogWorkTaskBinding
import com.tailortwins.viste.model.Customer
import com.tailortwins.viste.model.OrderStatus
import com.tailortwins.viste.model.StaffMember
import com.tailortwins.viste.model.TailorStudioProfile
import com.tailortwins.viste.model.TailoringOrder
import com.tailortwins.viste.model.WorkTask
import com.tailortwins.viste.ui.auth.LoginActivity
import com.tailortwins.viste.ui.common.BaseActivity
import com.tailortwins.viste.ui.common.PdfViewerActivity
import com.tailortwins.viste.ui.customer.AddEditCustomerActivity
import com.tailortwins.viste.ui.customer.CustomerAdapter
import com.tailortwins.viste.ui.customer.CustomerDetailActivity
import com.tailortwins.viste.ui.customer.CustomerListActivity
import com.tailortwins.viste.ui.marketplace.ConversationsActivity
import com.tailortwins.viste.ui.marketplace.OrderChatActivity
import com.tailortwins.viste.ui.measurement.CameraScanActivity
import com.tailortwins.viste.ui.measurement.MeasurementFormActivity
import com.tailortwins.viste.ui.order.AvailableOrderAdapter
import com.tailortwins.viste.ui.order.CreateOrderActivity
import com.tailortwins.viste.ui.order.OrderAdapter
import com.tailortwins.viste.ui.order.OrderDetailActivity
import com.tailortwins.viste.ui.order.OrderListActivity
import com.tailortwins.viste.ui.pattern.PatternStudioActivity
import com.tailortwins.viste.ui.studio.CalendarAppointmentsActivity
import com.tailortwins.viste.ui.studio.DesignLibraryActivity
import com.tailortwins.viste.ui.studio.InventoryActivity
import com.tailortwins.viste.ui.studio.NotificationsActivity
import com.tailortwins.viste.ui.studio.PaymentsLedgerActivity
import com.tailortwins.viste.ui.studio.ReportsAnalyticsActivity
import com.tailortwins.viste.ui.studio.StaffManagementActivity
import com.tailortwins.viste.ui.studio.StudioProfileActivity
import com.tailortwins.viste.ui.studio.WorkTaskAdapter
import com.tailortwins.viste.util.BillPdfGenerator
import com.tailortwins.viste.util.FormatUtils
import com.tailortwins.viste.util.ImageEncodingHelper
import com.tailortwins.viste.util.PdfDocumentHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Calendar

class TailorStudioDashboardActivity : BaseActivity() {

    private lateinit var binding: ActivityTailorStudioDashboardBinding
    private lateinit var authRepository: AuthRepository
    private lateinit var customerRepository: CustomerRepository
    private lateinit var orderRepository: OrderRepository
    private lateinit var studioRepository: StudioRepository
    private lateinit var marketplaceRepository: MarketplaceRepository

    private lateinit var recentOrderAdapter: OrderAdapter
    private lateinit var customersTabAdapter: CustomerAdapter
    private lateinit var ordersTabAdapter: OrderAdapter
    private lateinit var availableOrderAdapter: AvailableOrderAdapter
    private lateinit var workTaskAdapter: WorkTaskAdapter

    private var allCustomers: List<Customer> = emptyList()
    private var allOrders: List<TailoringOrder> = emptyList()
    private var openMarketplaceOrders: List<TailoringOrder> = emptyList()
    private var allWorkTasks: List<WorkTask> = emptyList()
    private var allStaff: List<StaffMember> = emptyList()
    private var studioProfile: TailorStudioProfile? = null
    private var availableOrdersListener: ListenerRegistration? = null
    private var studioOrdersListener: ListenerRegistration? = null
    private var conversationsListener: ListenerRegistration? = null
    private var notificationsListener: ListenerRegistration? = null
    private val shownAlertIds = mutableSetOf<String>()

    private val notifPermLauncher = registerForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
    ) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityTailorStudioDashboardBinding.inflate(layoutInflater)
        setContentView(binding.root)

        authRepository = AuthRepository(this)
        customerRepository = CustomerRepository(this)
        orderRepository = OrderRepository(this)
        studioRepository = StudioRepository(this)
        marketplaceRepository = MarketplaceRepository(this)

        setupBottomNavigation()
        setupHomeTab()
        setupCustomersTab()
        setupOrdersTab()
        setupWorkTab()
        setupProfileTab()
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            val granted = androidx.core.content.ContextCompat.checkSelfPermission(
                this, android.Manifest.permission.POST_NOTIFICATIONS
            ) == android.content.pm.PackageManager.PERMISSION_GRANTED
            if (!granted) notifPermLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        }
        lifecycleScope.launch {
            com.tailortwins.viste.util.TailorTwinMessagingService.syncFcmToken(this@TailorStudioDashboardActivity)
        }
    }

    override fun onStart() {
        super.onStart()
        startLiveMarketplaceListeners()
        startLiveChatAndNotifListeners()
    }

    override fun onStop() {
        super.onStop()
        availableOrdersListener?.remove()
        availableOrdersListener = null
        studioOrdersListener?.remove()
        studioOrdersListener = null
        conversationsListener?.remove()
        conversationsListener = null
        notificationsListener?.remove()
        notificationsListener = null
    }

    override fun onResume() {
        super.onResume()
        loadAllStudioData()
    }

    private fun setupBottomNavigation() {
        binding.bottomNav.setOnItemSelectedListener { item ->
            val targetId = item.itemId
            binding.tabHome.root.visibility = if (targetId == R.id.nav_tailor_home) View.VISIBLE else View.GONE
            binding.tabCustomers.root.visibility = if (targetId == R.id.nav_tailor_customers) View.VISIBLE else View.GONE
            binding.tabOrders.root.visibility = if (targetId == R.id.nav_tailor_orders) View.VISIBLE else View.GONE
            binding.tabWork.root.visibility = if (targetId == R.id.nav_tailor_work) View.VISIBLE else View.GONE
            binding.tabProfile.root.visibility = if (targetId == R.id.nav_tailor_profile) View.VISIBLE else View.GONE
            true
        }
    }

    private fun setupHomeTab() {
        val h = binding.tabHome
        h.tvCurrentDate.text = FormatUtils.formatDate(System.currentTimeMillis())

        recentOrderAdapter = OrderAdapter { order ->
            startActivity(
                Intent(this, OrderDetailActivity::class.java)
                    .putExtra(OrderDetailActivity.EXTRA_ORDER_ID, order.orderId)
            )
        }
        h.rvRecentOrders.layoutManager = LinearLayoutManager(this)
        h.rvRecentOrders.adapter = recentOrderAdapter

        h.swipeHome.setOnRefreshListener { loadAllStudioData() }
        h.btnNotifications.setOnClickListener {
            startActivity(Intent(this, NotificationsActivity::class.java))
        }
        h.btnStudioSettings.setOnClickListener {
            startActivity(Intent(this, StudioProfileActivity::class.java))
        }
        h.cardStudioAlertBanner.setOnClickListener {
            startActivity(Intent(this, NotificationsActivity::class.java))
        }

        // 8 Metric Cards
        h.cardStatCustomers.setOnClickListener { binding.bottomNav.selectedItemId = R.id.nav_tailor_customers }
        h.cardStatTotalOrders.setOnClickListener { binding.bottomNav.selectedItemId = R.id.nav_tailor_orders }
        h.cardStatNewOrders.setOnClickListener { openOrdersActivity(OrderStatus.PENDING.label) }
        h.cardStatInProgress.setOnClickListener { binding.bottomNav.selectedItemId = R.id.nav_tailor_work }
        h.cardStatReady.setOnClickListener { openOrdersActivity(OrderStatus.READY.label) }
        h.cardStatDelivered.setOnClickListener { openOrdersActivity(OrderStatus.DELIVERED.label) }
        h.cardStatPendingPayments.setOnClickListener {
            startActivity(Intent(this, PaymentsLedgerActivity::class.java))
        }
        h.cardStatTotalRevenue.setOnClickListener {
            startActivity(Intent(this, ReportsAnalyticsActivity::class.java))
        }

        // Quick Actions
        h.cardQuickAddCustomer.setOnClickListener {
            startActivity(Intent(this, AddEditCustomerActivity::class.java))
        }
        h.cardQuickCreateOrder.setOnClickListener {
            startActivity(Intent(this, CreateOrderActivity::class.java))
        }
        h.cardQuickAddMeasurements.setOnClickListener {
            startActivity(Intent(this, MeasurementFormActivity::class.java))
        }
        h.cardQuickViewOrders.setOnClickListener {
            startActivity(Intent(this, OrderListActivity::class.java))
        }
        h.cardQuickCalendar.setOnClickListener {
            startActivity(Intent(this, CalendarAppointmentsActivity::class.java))
        }
        h.cardQuickInventory.setOnClickListener {
            startActivity(Intent(this, InventoryActivity::class.java))
        }
        h.cardQuickPayments.setOnClickListener {
            startActivity(Intent(this, PaymentsLedgerActivity::class.java))
        }
        h.cardQuickReports.setOnClickListener {
            startActivity(Intent(this, ReportsAnalyticsActivity::class.java))
        }
        h.cardQuickDesigns.setOnClickListener {
            startActivity(Intent(this, DesignLibraryActivity::class.java))
        }
        h.cardQuickCameraScan.setOnClickListener {
            startActivity(
                Intent(this, CameraScanActivity::class.java)
                    .putExtra(CameraScanActivity.EXTRA_RETURN_RESULT, false)
            )
        }
        h.tvViewAllHomeOrders.setOnClickListener {
            binding.bottomNav.selectedItemId = R.id.nav_tailor_orders
        }
    }

    private fun setupCustomersTab() {
        val c = binding.tabCustomers
        customersTabAdapter = CustomerAdapter { customer ->
            startActivity(
                Intent(this, CustomerDetailActivity::class.java)
                    .putExtra(CustomerDetailActivity.EXTRA_CUSTOMER_ID, customer.customerId)
            )
        }
        c.rvCustomersTab.layoutManager = LinearLayoutManager(this)
        c.rvCustomersTab.adapter = customersTabAdapter

        c.fabAddCustomerTab.setOnClickListener {
            startActivity(Intent(this, AddEditCustomerActivity::class.java))
        }
        c.etSearchCustomer.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                applyCustomerTabFilter()
            }
            override fun afterTextChanged(s: Editable?) = Unit
        })
        c.chipGroupCustomerFilter.setOnCheckedStateChangeListener { _, _ -> applyCustomerTabFilter() }
    }

    private fun setupOrdersTab() {
        val o = binding.tabOrders
        availableOrderAdapter = AvailableOrderAdapter(
            onViewDetails = { order ->
                startActivity(
                    Intent(this, OrderDetailActivity::class.java)
                        .putExtra(OrderDetailActivity.EXTRA_ORDER_ID, order.orderId)
                )
            },
            onTakeOrder = { order -> claimAvailableOrder(order) }
        )
        o.rvAvailableOrdersTab.layoutManager = LinearLayoutManager(this)
        o.rvAvailableOrdersTab.adapter = availableOrderAdapter

        ordersTabAdapter = OrderAdapter { order ->
            startActivity(
                Intent(this, OrderDetailActivity::class.java)
                    .putExtra(OrderDetailActivity.EXTRA_ORDER_ID, order.orderId)
            )
        }
        o.rvOrdersTab.layoutManager = LinearLayoutManager(this)
        o.rvOrdersTab.adapter = ordersTabAdapter

        o.fabNewOrderTab.setOnClickListener {
            startActivity(Intent(this, CreateOrderActivity::class.java))
        }
        o.etSearchOrderTab.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                applyOrderTabFilter()
            }
            override fun afterTextChanged(s: Editable?) = Unit
        })
        o.chipGroupOrderTabStatus.setOnCheckedStateChangeListener { _, _ -> applyOrderTabFilter() }
        o.btnDownloadOrdersTabPdf.setOnClickListener { downloadAllBillsPdf() }
    }

    private fun setupWorkTab() {
        val w = binding.tabWork
        workTaskAdapter = WorkTaskAdapter(
            onEditTask = { showWorkTaskDialog(it) },
            onAdvanceStage = { task -> advanceWorkTaskStage(task) },
            onMarkComplete = { task ->
                lifecycleScope.launch {
                    studioRepository.saveWorkTask(task.copy(stage = "Ready", status = "Completed"))
                    loadAllStudioData()
                    showSnackbar("Work task marked completed.")
                }
            }
        )
        w.rvWorkTasksTab.layoutManager = LinearLayoutManager(this)
        w.rvWorkTasksTab.adapter = workTaskAdapter

        w.chipGroupWorkFilter.setOnCheckedStateChangeListener { _, _ -> applyWorkTabFilter() }
        w.fabAddWorkTask.setOnClickListener { showWorkTaskDialog(null) }
    }

    private fun setupProfileTab() {
        val p = binding.tabProfile
        p.btnMenuStudioSettings.setOnClickListener {
            startActivity(Intent(this, StudioProfileActivity::class.java))
        }
        p.btnMenuPayments.setOnClickListener {
            startActivity(Intent(this, PaymentsLedgerActivity::class.java))
        }
        p.btnMenuInventory.setOnClickListener {
            startActivity(Intent(this, InventoryActivity::class.java))
        }
        p.btnMenuCalendar.setOnClickListener {
            startActivity(Intent(this, CalendarAppointmentsActivity::class.java))
        }
        p.btnMenuDesignLibrary.setOnClickListener {
            startActivity(Intent(this, DesignLibraryActivity::class.java))
        }
        p.btnMenuPatternStudio.setOnClickListener {
            startActivity(Intent(this, PatternStudioActivity::class.java))
        }
        p.btnMenuStaff.setOnClickListener {
            startActivity(Intent(this, StaffManagementActivity::class.java))
        }
        p.btnMenuReports.setOnClickListener {
            startActivity(Intent(this, ReportsAnalyticsActivity::class.java))
        }
        p.btnMenuNotifications.setOnClickListener {
            startActivity(Intent(this, NotificationsActivity::class.java))
        }
        p.btnMenuTailorMessages.setOnClickListener {
            openLatestOrderMessages()
        }
        p.btnMenuTailorReviews.setOnClickListener {
            showTailorReviewsDialog()
        }
        p.btnMenuLogout.setOnClickListener { confirmLogout() }
    }

    private fun loadAllStudioData() {
        binding.tabHome.progressHome.visibility = View.VISIBLE
        lifecycleScope.launch {
            val profileRes = studioRepository.getStudioProfile()
            val statsRes = orderRepository.getDashboardStats()
            val custRes = customerRepository.getCustomers()
            val ordersRes = orderRepository.getOrders()
            val tasksRes = studioRepository.getWorkTasks()
            val staffRes = studioRepository.getStaffMembers()

            binding.tabHome.progressHome.visibility = View.GONE
            binding.tabHome.swipeHome.isRefreshing = false

            profileRes.onSuccess { p ->
                studioProfile = p
                val h = binding.tabHome
                h.tvStudioName.text = p.studioName.ifBlank { "TailorTwin Studio" }
                h.tvTailorWelcome.text = "Welcome, ${p.tailorName.ifBlank { "Master Tailor" }}"
                ImageEncodingHelper.base64ToBitmap(p.logoBase64)?.let { bmp ->
                    h.ivStudioLogo.setImageBitmap(bmp)
                    binding.tabProfile.ivProfileStudioLogo.setImageBitmap(bmp)
                }

                binding.tabProfile.tvProfileStudioName.text = p.studioName.ifBlank { "TailorTwin Studio" }
                binding.tabProfile.tvProfileOwnerName.text = p.tailorName.ifBlank { "Master Tailor" }
                val phoneSuffix = if (p.phone.isNotBlank()) " • ${p.phone}" else ""
                binding.tabProfile.tvProfileContact.text = "${p.email}$phoneSuffix"
            }

            statsRes.onSuccess { stats ->
                val h = binding.tabHome
                h.tvStatCustomers.text = stats.totalCustomers.toString()
                h.tvStatTotalOrders.text = stats.totalOrders.toString()
                h.tvStatNewOrders.text = stats.newOrders.toString()
                h.tvStatInProgress.text = stats.inProgressOrders.toString()
                h.tvStatReady.text = stats.readyOrders.toString()
                h.tvStatDelivered.text = stats.deliveredOrders.toString()
                h.tvStatPendingPayments.text = FormatUtils.formatCurrency(stats.pendingPaymentsAmount)
                h.tvStatTotalRevenue.text = FormatUtils.formatCurrency(stats.totalRevenueAmount)

                if (stats.unreadNotificationsCount > 0) {
                    h.tvNotificationBadge.visibility = View.VISIBLE
                    h.tvNotificationBadge.text = stats.unreadNotificationsCount.coerceAtMost(99).toString()
                } else {
                    h.tvNotificationBadge.visibility = View.GONE
                }

                val alerts = mutableListOf<String>()
                if (stats.overdueOrdersCount > 0) alerts.add("${stats.overdueOrdersCount} overdue order(s)")
                if (stats.lowStockCount > 0) alerts.add("${stats.lowStockCount} low-stock material(s)")
                if (alerts.isNotEmpty()) {
                    h.cardStudioAlertBanner.visibility = View.VISIBLE
                    h.tvStudioAlertSummary.text = "Attention Needed: ${alerts.joinToString(" • ")} (Tap to view)"
                } else {
                    h.cardStudioAlertBanner.visibility = View.GONE
                }

                recentOrderAdapter.submitList(stats.recentOrders)
                h.tvRecentEmpty.visibility = if (stats.recentOrders.isEmpty()) View.VISIBLE else View.GONE
            }

            allCustomers = custRes.getOrDefault(emptyList())
            allOrders = ordersRes.getOrDefault(emptyList())
            allWorkTasks = tasksRes.getOrDefault(emptyList())
            allStaff = staffRes.getOrDefault(emptyList())

            applyCustomerTabFilter()
            applyOrderTabFilter()
            applyWorkTabFilter()
        }
    }

    private fun applyCustomerTabFilter() {
        val c = binding.tabCustomers
        val q = c.etSearchCustomer.text?.toString()?.trim()?.lowercase().orEmpty()
        val now = System.currentTimeMillis()
        val thirtyDaysAgo = now - 30L * 24 * 60 * 60 * 1000
        val chipId = c.chipGroupCustomerFilter.checkedChipId

        val filtered = allCustomers.filter { item ->
            val matchesChip = when (chipId) {
                R.id.chipCustRecent -> item.createdAt >= thirtyDaysAgo
                R.id.chipCustHasEmail -> item.email.isNotBlank()
                R.id.chipCustWithNotes -> item.notes.isNotBlank()
                else -> true
            }
            val matchesQ = q.isEmpty() ||
                item.fullName.lowercase().contains(q) ||
                item.phone.lowercase().contains(q) ||
                item.email.lowercase().contains(q)
            matchesChip && matchesQ
        }
        customersTabAdapter.submitList(filtered)
        c.tvCustomerCount.text = "${filtered.size} customer(s)"
        c.tvCustomersEmpty.visibility = if (filtered.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun startLiveMarketplaceListeners() {
        availableOrdersListener?.remove()
        availableOrdersListener = orderRepository.observeAvailableOpenOrders(
            onChanged = { list ->
                openMarketplaceOrders = list
                availableOrderAdapter.submitList(list)
                binding.tabOrders.tvAvailableOrdersHeader.text =
                    "Available Customer Orders (${list.size} OPEN — Live)"
                binding.tabOrders.tvAvailableOrdersEmpty.visibility =
                    if (list.isEmpty()) View.VISIBLE else View.GONE
            },
            onError = { /* handled on reload */ }
        )

        studioOrdersListener?.remove()
        studioOrdersListener = orderRepository.observeTailorAssignedOrders(
            onChanged = { assigned ->
                allOrders = assigned
                applyOrderTabFilter()
                recentOrderAdapter.submitList(assigned.take(6))
                binding.tabHome.tvRecentEmpty.visibility =
                    if (assigned.isEmpty()) View.VISIBLE else View.GONE
            },
            onError = { /* handled on reload */ }
        )
    }

    private fun startLiveChatAndNotifListeners() {
        val myUid = com.tailortwins.viste.util.FirebaseProvider.authOrNull(this)?.currentUser?.uid.orEmpty()
        conversationsListener?.remove()
        conversationsListener = marketplaceRepository.observeMyConversations(
            onChanged = { list ->
                val unread = list.sumOf { it.unreadFor(myUid) }
                binding.tabProfile.btnMenuTailorMessages.text = if (unread > 0) {
                    "Customer Order Messages ($unread unread)"
                } else {
                    "Customer Order Messages"
                }
                list.filter { it.unreadFor(myUid) > 0 }.forEach { conv ->
                    lifecycleScope.launch { marketplaceRepository.acknowledgeDeliveredMessages(conv.conversationId) }
                }
            },
            onError = { }
        )

        notificationsListener?.remove()
        notificationsListener = marketplaceRepository.observeUnreadNotifications { alerts ->
            if (alerts.isNotEmpty()) {
                binding.tabHome.tvNotificationBadge.visibility = View.VISIBLE
                binding.tabHome.tvNotificationBadge.text = alerts.size.coerceAtMost(99).toString()
            }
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

    private fun claimAvailableOrder(order: TailoringOrder) {
        showLoading("Claiming order #${order.orderId.take(6).uppercase()}…")
        lifecycleScope.launch {
            val res = marketplaceRepository.takeOpenOrder(order.orderId)
            hideLoading()
            res.onSuccess { claimed ->
                showSnackbar("Order accepted! #${claimed.orderId.take(6).uppercase()} moved to your Studio Orders.")
                loadAllStudioData()
            }.onFailure { err ->
                AlertDialog.Builder(this@TailorStudioDashboardActivity)
                    .setTitle("Order Unavailable")
                    .setMessage(err.localizedMessage ?: "This order has already been accepted by another tailor.")
                    .setPositiveButton("OK", null)
                    .show()
            }
        }
    }

    private fun applyOrderTabFilter() {
        val o = binding.tabOrders
        val q = o.etSearchOrderTab.text?.toString()?.trim()?.lowercase().orEmpty()
        val statusFilter = when (o.chipGroupOrderTabStatus.checkedChipId) {
            R.id.chipOrderNew -> OrderStatus.PENDING
            R.id.chipOrderConfirmed -> OrderStatus.CONFIRMED
            R.id.chipOrderCutting -> OrderStatus.CUTTING
            R.id.chipOrderStitching -> OrderStatus.IN_PROGRESS
            R.id.chipOrderTrial -> OrderStatus.TRIAL_PENDING
            R.id.chipOrderAlteration -> OrderStatus.ALTERATION
            R.id.chipOrderReady -> OrderStatus.READY
            R.id.chipOrderDelivered -> OrderStatus.DELIVERED
            else -> null
        }

        val filtered = allOrders.filter { order ->
            val parsed = OrderStatus.fromLabel(order.status)
            val matchesStatus = when (statusFilter) {
                OrderStatus.PENDING -> parsed == OrderStatus.PENDING || parsed == OrderStatus.OPEN
                OrderStatus.CONFIRMED -> parsed == OrderStatus.CONFIRMED || parsed == OrderStatus.ACCEPTED || parsed == OrderStatus.MEASUREMENT_CONFIRMED
                OrderStatus.IN_PROGRESS -> parsed == OrderStatus.IN_PROGRESS || parsed == OrderStatus.STITCHING
                OrderStatus.READY -> parsed == OrderStatus.READY || parsed == OrderStatus.OUT_FOR_DELIVERY || parsed == OrderStatus.DISPATCHED
                null -> true
                else -> parsed == statusFilter
            }
            val matchesQ = q.isEmpty() ||
                order.customerName.lowercase().contains(q) ||
                order.garmentType.lowercase().contains(q) ||
                order.orderId.lowercase().contains(q)
            matchesStatus && matchesQ
        }
        ordersTabAdapter.submitList(filtered)
        o.tvOrderCountTab.text = "${filtered.size} order(s)"
        o.tvOrdersTabEmpty.visibility = if (filtered.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun applyWorkTabFilter() {
        val w = binding.tabWork
        val now = System.currentTimeMillis()
        val endOfToday = Calendar.getInstance().apply {
            timeInMillis = now
            set(Calendar.HOUR_OF_DAY, 23)
            set(Calendar.MINUTE, 59)
            set(Calendar.SECOND, 59)
        }.timeInMillis

        // Combine explicit WorkTasks + open orders without a dedicated task for seamless work tracking
        val explicitOrderIds = allWorkTasks.map { it.orderId }.filter { it.isNotBlank() }.toSet()
        val autoOrderTasks = allOrders
            .filter { OrderStatus.fromLabel(it.status).isOpenOrder() && it.orderId !in explicitOrderIds }
            .map { order ->
                val stageName = when (OrderStatus.fromLabel(order.status)) {
                    OrderStatus.CUTTING -> "Cutting"
                    OrderStatus.TRIAL_PENDING -> "Trial"
                    OrderStatus.ALTERATION -> "Alteration"
                    OrderStatus.READY -> "Ready"
                    else -> "Stitching"
                }
                WorkTask(
                    taskId = "",
                    orderId = order.orderId,
                    customerId = order.customerId,
                    customerName = order.customerName,
                    garmentType = order.garmentType,
                    stage = stageName,
                    priority = order.priority.ifBlank { "Normal" },
                    dueDate = order.expectedDeliveryDate,
                    status = "In Progress",
                    assignedStaffName = order.assignedStaffName,
                    notes = order.specialInstructions
                )
            }
        val combined = allWorkTasks + autoOrderTasks

        val chipId = w.chipGroupWorkFilter.checkedChipId
        val filtered = combined.filter { task ->
            when (chipId) {
                R.id.chipWorkToday -> !task.isCompleted() && task.dueDate <= endOfToday
                R.id.chipWorkUpcoming -> !task.isCompleted() && task.dueDate > endOfToday
                R.id.chipWorkCutting -> !task.isCompleted() && task.stage.equals("Cutting", true)
                R.id.chipWorkStitching -> !task.isCompleted() && task.stage.equals("Stitching", true)
                R.id.chipWorkTrials -> !task.isCompleted() && task.stage.equals("Trial", true)
                R.id.chipWorkAlteration -> !task.isCompleted() && task.stage.equals("Alteration", true)
                R.id.chipWorkReady -> !task.isCompleted() && task.stage.equals("Ready", true)
                R.id.chipWorkDelayed -> !task.isCompleted() && task.dueDate in 1 until now
                R.id.chipWorkDone -> task.isCompleted()
                else -> !task.isCompleted()
            }
        }

        workTaskAdapter.submitList(filtered)
        w.tvWorkSummary.text = "${filtered.size} task(s)"
        w.tvWorkEmpty.visibility = if (filtered.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun advanceWorkTaskStage(task: WorkTask) {
        val nextStage = when (task.stage.lowercase()) {
            "cutting" -> "Stitching"
            "stitching" -> "Trial"
            "trial" -> "Alteration"
            "alteration" -> "Finishing"
            "finishing" -> "Ready"
            else -> "Ready"
        }
        val updated = task.copy(stage = nextStage, status = "In Progress")
        lifecycleScope.launch {
            studioRepository.saveWorkTask(updated)
            if (task.orderId.isNotBlank()) {
                val mappedOrderStatus = when (nextStage) {
                    "Cutting" -> OrderStatus.CUTTING.label
                    "Stitching" -> OrderStatus.IN_PROGRESS.label
                    "Trial" -> OrderStatus.TRIAL_PENDING.label
                    "Alteration" -> OrderStatus.ALTERATION.label
                    "Ready" -> OrderStatus.READY.label
                    else -> OrderStatus.IN_PROGRESS.label
                }
                orderRepository.getOrderById(task.orderId).onSuccess { ord ->
                    orderRepository.updateOrderStatusAndDelivery(
                        ord.orderId, mappedOrderStatus, ord.deliveryStatus, ord.deliveryNotes
                    )
                }
            }
            loadAllStudioData()
            showSnackbar("Moved work stage to $nextStage")
        }
    }

    private fun showWorkTaskDialog(existing: WorkTask?) {
        val db = DialogWorkTaskBinding.inflate(layoutInflater)
        db.tvWorkDialogTitle.text = if (existing == null) "Add Work Task" else "Update Work Task"

        val stages = listOf("Cutting", "Stitching", "Trial", "Alteration", "Finishing", "Ready")
        db.actvTaskStage.setAdapter(ArrayAdapter(this, android.R.layout.simple_dropdown_item_1line, stages))
        db.actvTaskStage.setText(existing?.stage ?: "Stitching", false)

        val priorities = listOf("High", "Medium", "Low")
        db.actvTaskPriority.setAdapter(ArrayAdapter(this, android.R.layout.simple_dropdown_item_1line, priorities))
        db.actvTaskPriority.setText(existing?.priority ?: "Medium", false)

        val staffOptions = listOf("Self (Studio Owner)") + allStaff.map { it.name }
        db.actvTaskStaff.setAdapter(ArrayAdapter(this, android.R.layout.simple_dropdown_item_1line, staffOptions))
        db.actvTaskStaff.setText(existing?.assignedStaffName?.ifBlank { "Self (Studio Owner)" } ?: "Self (Studio Owner)", false)

        var dueDate = existing?.dueDate ?: (System.currentTimeMillis() + 2L * 24 * 60 * 60 * 1000)
        db.etTaskDueDate.setText(FormatUtils.formatDate(dueDate))
        db.etTaskDueDate.setOnClickListener {
            val picker = MaterialDatePicker.Builder.datePicker()
                .setTitleText("Select Due Date")
                .setSelection(dueDate)
                .build()
            picker.addOnPositiveButtonClickListener { millis ->
                dueDate = millis
                db.etTaskDueDate.setText(FormatUtils.formatDate(millis))
            }
            picker.show(supportFragmentManager, "task_due")
        }

        existing?.let {
            db.etTaskCustomer.setText(it.customerName)
            db.etTaskGarment.setText(it.garmentType)
            db.etTaskNotes.setText(it.notes)
        }

        val dialog = AlertDialog.Builder(this).setView(db.root).create()
        db.btnCancelTask.setOnClickListener { dialog.dismiss() }
        db.btnSaveTask.setOnClickListener {
            val cust = db.etTaskCustomer.text?.toString()?.trim().orEmpty()
            val garment = db.etTaskGarment.text?.toString()?.trim().orEmpty()
            if (cust.isEmpty() || garment.isEmpty()) {
                showSnackbar("Customer name and garment title are required.")
                return@setOnClickListener
            }
            val staffText = db.actvTaskStaff.text?.toString()?.trim().orEmpty()
            val assignedStaff = if (staffText.startsWith("Self")) "" else staffText

            val base = existing ?: WorkTask()
            val task = base.copy(
                customerName = cust,
                garmentType = garment,
                stage = db.actvTaskStage.text?.toString()?.trim().orEmpty().ifBlank { "Stitching" },
                priority = db.actvTaskPriority.text?.toString()?.trim().orEmpty().ifBlank { "Medium" },
                assignedStaffName = assignedStaff,
                dueDate = dueDate,
                notes = db.etTaskNotes.text?.toString()?.trim().orEmpty()
            )
            dialog.dismiss()
            lifecycleScope.launch {
                studioRepository.saveWorkTask(task)
                loadAllStudioData()
                showSnackbar("Work task saved")
            }
        }
        dialog.show()
    }

    private fun downloadAllBillsPdf() {
        showLoading("Generating status & bills PDF…")
        lifecycleScope.launch {
            val saved = withContext(Dispatchers.IO) {
                val file = BillPdfGenerator.generateAllStatusBillsPdf(
                    context = this@TailorStudioDashboardActivity,
                    orders = allOrders,
                    reportTitle = "Studio Order Status & Bills Report"
                )
                PdfDocumentHelper.savePdfToDownloads(this@TailorStudioDashboardActivity, file, file.name)
            }
            hideLoading()
            showSnackbar("Bills PDF downloaded to ${saved.publicDisplayPath}")
            startActivity(
                PdfViewerActivity.createIntent(
                    context = this@TailorStudioDashboardActivity,
                    internalFile = saved.internalFile,
                    publicDisplayPath = saved.publicDisplayPath,
                    title = "Studio Status & Bills PDF"
                )
            )
        }
    }

    private fun openOrdersActivity(statusFilter: String) {
        startActivity(
            Intent(this, OrderListActivity::class.java)
                .putExtra(OrderListActivity.EXTRA_FILTER_STATUS, statusFilter)
        )
    }

    private fun openLatestOrderMessages() {
        startActivity(Intent(this, ConversationsActivity::class.java))
    }

    private fun showTailorReviewsDialog() {
        val uid = com.tailortwins.viste.util.FirebaseProvider.authOrNull(this)?.currentUser?.uid.orEmpty()
        if (uid.isBlank()) {
            showSnackbar("Sign in required to load studio reviews.")
            return
        }
        showLoading("Loading customer reviews…")
        lifecycleScope.launch {
            val res = marketplaceRepository.getReviewsForTailor(uid)
            hideLoading()
            res.onSuccess { reviews ->
                val msg = if (reviews.isEmpty()) {
                    "No customer reviews submitted yet. Completed orders allow verified customers to rate your studio."
                } else {
                    reviews.joinToString("\n\n") { rev ->
                        "★ ${"%.1f".format(rev.rating)} — ${rev.customerName} (${rev.garmentType})\n${rev.comment.ifBlank { "Rated without comment" }}"
                    }
                }
                AlertDialog.Builder(this@TailorStudioDashboardActivity)
                    .setTitle("Customer Ratings & Reviews (${reviews.size})")
                    .setMessage(msg)
                    .setPositiveButton("Close", null)
                    .show()
            }.onFailure { err ->
                showSnackbar(err.localizedMessage ?: "Failed to load reviews")
            }
        }
    }

    private fun confirmLogout() {
        AlertDialog.Builder(this)
            .setTitle(R.string.logout)
            .setMessage("Are you sure you want to log out of TailorTwin Studio?")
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
