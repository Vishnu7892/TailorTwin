package com.tailortwins.viste.ui.dashboard

import android.content.Intent
import android.os.Bundle
import android.view.View
import androidx.appcompat.app.AlertDialog
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.tailortwins.viste.R
import com.tailortwins.viste.data.repository.AuthRepository
import com.tailortwins.viste.data.repository.OrderRepository
import com.tailortwins.viste.databinding.ActivityDashboardBinding
import com.tailortwins.viste.model.OrderStatus
import com.tailortwins.viste.model.UserProfile
import com.tailortwins.viste.ui.auth.LoginActivity
import com.tailortwins.viste.ui.common.BaseActivity
import com.tailortwins.viste.ui.customer.CustomerListActivity
import com.tailortwins.viste.ui.measurement.CameraScanActivity
import com.tailortwins.viste.ui.measurement.MeasurementHistoryActivity
import com.tailortwins.viste.ui.order.CreateOrderActivity
import com.tailortwins.viste.ui.order.OrderAdapter
import com.tailortwins.viste.ui.order.OrderDetailActivity
import com.tailortwins.viste.ui.order.OrderListActivity
import com.tailortwins.viste.ui.pattern.PatternStudioActivity
import kotlinx.coroutines.launch

class DashboardActivity : BaseActivity() {

    private lateinit var binding: ActivityDashboardBinding
    private lateinit var authRepository: AuthRepository
    private lateinit var orderRepository: OrderRepository
    private lateinit var recentAdapter: OrderAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityDashboardBinding.inflate(layoutInflater)
        setContentView(binding.root)

        authRepository = AuthRepository(this)
        orderRepository = OrderRepository(this)

        setupHeader()
        setupRecyclerView()
        setupListeners()
    }

    override fun onResume() {
        super.onResume()
        loadDashboardData()
    }

    private fun setupHeader() {
        val profile = authRepository.getCachedProfile()
        if (profile != null) {
            binding.tvGreeting.text = "Hello, ${profile.fullName.ifBlank { "Tailor" }}"
            binding.tvUserEmail.text = profile.email
            binding.tvRoleBadge.text = if (profile.role.equals(UserProfile.ROLE_CUSTOMER, true)) {
                "CUSTOMER ACCOUNT"
            } else {
                "MASTER TAILOR STUDIO"
            }
        }
    }

    private fun setupRecyclerView() {
        recentAdapter = OrderAdapter { order ->
            startActivity(
                Intent(this, OrderDetailActivity::class.java)
                    .putExtra(OrderDetailActivity.EXTRA_ORDER_ID, order.orderId)
            )
        }
        binding.rvRecentOrders.layoutManager = LinearLayoutManager(this)
        binding.rvRecentOrders.adapter = recentAdapter
    }

    private fun setupListeners() {
        binding.swipeRefresh.setOnRefreshListener { loadDashboardData() }

        binding.btnLogout.setOnClickListener { confirmLogout() }

        binding.cardStatCustomers.setOnClickListener {
            startActivity(Intent(this, CustomerListActivity::class.java))
        }
        binding.cardStatTotalOrders.setOnClickListener { openOrdersWithFilter(null) }
        binding.cardStatPending.setOnClickListener { openOrdersWithFilter(OrderStatus.PENDING.label) }
        binding.cardStatInProgress.setOnClickListener { openOrdersWithFilter(OrderStatus.IN_PROGRESS.label) }
        binding.cardStatReady.setOnClickListener { openOrdersWithFilter(OrderStatus.READY.label) }
        binding.cardStatDelivered.setOnClickListener { openOrdersWithFilter(OrderStatus.DELIVERED.label) }

        binding.cardActionCustomers.setOnClickListener {
            startActivity(Intent(this, CustomerListActivity::class.java))
        }
        binding.cardActionMeasurements.setOnClickListener {
            startActivity(Intent(this, MeasurementHistoryActivity::class.java))
        }
        binding.cardActionCreateOrder.setOnClickListener {
            startActivity(Intent(this, CreateOrderActivity::class.java))
        }
        binding.cardActionOrders.setOnClickListener { openOrdersWithFilter(null) }
        binding.tvViewAllOrders.setOnClickListener { openOrdersWithFilter(null) }

        binding.cardActionCameraScan.setOnClickListener {
            startActivity(
                Intent(this, CameraScanActivity::class.java)
                    .putExtra(CameraScanActivity.EXTRA_RETURN_RESULT, false)
            )
        }
        binding.cardActionPatternStudio.setOnClickListener {
            startActivity(Intent(this, PatternStudioActivity::class.java))
        }
    }

    private fun openOrdersWithFilter(status: String?) {
        val intent = Intent(this, OrderListActivity::class.java)
        if (status != null) {
            intent.putExtra(OrderListActivity.EXTRA_FILTER_STATUS, status)
        }
        startActivity(intent)
    }

    private fun loadDashboardData() {
        binding.progressRecent.visibility = View.VISIBLE
        lifecycleScope.launch {
            val result = orderRepository.getDashboardStats()
            binding.progressRecent.visibility = View.GONE
            binding.swipeRefresh.isRefreshing = false

            result.onSuccess { stats ->
                binding.tvStatCustomers.text = stats.totalCustomers.toString()
                binding.tvStatTotalOrders.text = stats.totalOrders.toString()
                binding.tvStatPending.text = stats.pendingOrders.toString()
                binding.tvStatInProgress.text = stats.inProgressOrders.toString()
                binding.tvStatReady.text = stats.readyOrders.toString()
                binding.tvStatDelivered.text = stats.deliveredOrders.toString()

                recentAdapter.submitList(stats.recentOrders)
                binding.tvRecentEmpty.visibility =
                    if (stats.recentOrders.isEmpty()) View.VISIBLE else View.GONE
            }.onFailure { err ->
                binding.tvRecentEmpty.visibility = View.VISIBLE
                binding.tvRecentEmpty.text =
                    err.localizedMessage ?: "Unable to load studio data from Firestore."
                showSnackbar(err.localizedMessage ?: "Failed to load dashboard data.")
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
