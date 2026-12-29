package com.tailortwins.viste.ui.studio

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.tailortwins.viste.R
import com.tailortwins.viste.data.repository.MarketplaceRepository
import com.tailortwins.viste.data.repository.OrderRepository
import com.tailortwins.viste.data.repository.StudioRepository
import com.tailortwins.viste.databinding.ActivityNotificationsBinding
import com.tailortwins.viste.databinding.ItemNotificationBinding
import com.tailortwins.viste.model.StudioNotification
import com.tailortwins.viste.ui.common.BaseActivity
import com.tailortwins.viste.util.FormatUtils
import kotlinx.coroutines.launch

class NotificationsActivity : BaseActivity() {

    private lateinit var binding: ActivityNotificationsBinding
    private lateinit var studioRepository: StudioRepository
    private lateinit var orderRepository: OrderRepository
    private lateinit var marketplaceRepository: MarketplaceRepository
    private lateinit var adapter: NotifAdapter
    private var customerMode: Boolean = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityNotificationsBinding.inflate(layoutInflater)
        setContentView(binding.root)

        customerMode = intent.getBooleanExtra(EXTRA_CUSTOMER_MODE, false)
        studioRepository = StudioRepository(this)
        orderRepository = OrderRepository(this)
        marketplaceRepository = MarketplaceRepository(this)
        binding.toolbar.setNavigationOnClickListener { finish() }
        if (customerMode) {
            binding.toolbar.title = "My Order Notifications"
        }

        adapter = NotifAdapter { notif ->
            lifecycleScope.launch {
                if (!notif.isRead) {
                    studioRepository.markNotificationRead(notif.notificationId)
                }
                if (notif.type.equals("CHAT_MESSAGE", true) && notif.orderId.isNotBlank()) {
                    startActivity(
                        android.content.Intent(
                            this@NotificationsActivity,
                            com.tailortwins.viste.ui.marketplace.OrderChatActivity::class.java
                        )
                            .putExtra(com.tailortwins.viste.ui.marketplace.OrderChatActivity.EXTRA_ORDER_ID, notif.orderId)
                            .putExtra(com.tailortwins.viste.ui.marketplace.OrderChatActivity.EXTRA_CONVERSATION_ID, notif.conversationId)
                    )
                } else if (notif.orderId.isNotBlank()) {
                    startActivity(
                        android.content.Intent(
                            this@NotificationsActivity,
                            com.tailortwins.viste.ui.order.OrderDetailActivity::class.java
                        )
                            .putExtra(com.tailortwins.viste.ui.order.OrderDetailActivity.EXTRA_ORDER_ID, notif.orderId)
                            .putExtra(com.tailortwins.viste.ui.order.OrderDetailActivity.EXTRA_CUSTOMER_MODE, customerMode)
                    )
                } else if (!notif.isRead) {
                    loadNotifications()
                }
            }
        }
        binding.rvNotifications.layoutManager = LinearLayoutManager(this)
        binding.rvNotifications.adapter = adapter

        binding.btnMarkAllRead.setOnClickListener {
            lifecycleScope.launch {
                studioRepository.markAllNotificationsRead()
                loadNotifications()
                showSnackbar("All notifications marked read.")
            }
        }
    }

    override fun onResume() {
        super.onResume()
        loadNotifications()
    }

    private fun loadNotifications() {
        lifecycleScope.launch {
            if (!customerMode) {
                val orders = orderRepository.getOrders().getOrDefault(emptyList())
                val inventory = studioRepository.getInventory().getOrDefault(emptyList())
                studioRepository.syncStudioAlerts(orders, inventory)
            }
            val list = if (customerMode) {
                marketplaceRepository.getMyNotifications().getOrDefault(emptyList())
            } else {
                studioRepository.getNotifications().getOrDefault(emptyList())
            }
            adapter.submitList(list)
            binding.tvNotifEmpty.visibility = if (list.isEmpty()) View.VISIBLE else View.GONE
        }
    }

    companion object {
        const val EXTRA_CUSTOMER_MODE = "extra_customer_mode"
    }

    class NotifAdapter(
        private val onClick: (StudioNotification) -> Unit
    ) : RecyclerView.Adapter<NotifAdapter.Holder>() {

        private val items = mutableListOf<StudioNotification>()

        fun submitList(list: List<StudioNotification>) {
            items.clear()
            items.addAll(list)
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
            val b = ItemNotificationBinding.inflate(LayoutInflater.from(parent.context), parent, false)
            return Holder(b)
        }

        override fun onBindViewHolder(holder: Holder, position: Int) = holder.bind(items[position])

        override fun getItemCount(): Int = items.size

        inner class Holder(private val b: ItemNotificationBinding) : RecyclerView.ViewHolder(b.root) {
            fun bind(item: StudioNotification) {
                val ctx = b.root.context
                b.tvNotifTitle.text = item.title
                b.tvNotifMessage.text = item.message
                b.tvNotifTime.text = FormatUtils.formatDateTime(item.createdAt)
                if (item.isRead) {
                    b.tvNotifStatus.text = "READ"
                    b.tvNotifStatus.setBackgroundColor(ContextCompat.getColor(ctx, R.color.status_neutral_bg))
                    b.tvNotifStatus.setTextColor(ContextCompat.getColor(ctx, R.color.status_neutral))
                } else {
                    b.tvNotifStatus.text = "NEW"
                    b.tvNotifStatus.setBackgroundColor(ContextCompat.getColor(ctx, R.color.status_warning_bg))
                    b.tvNotifStatus.setTextColor(ContextCompat.getColor(ctx, R.color.status_warning))
                }
                b.root.setOnClickListener { onClick(item) }
            }
        }
    }
}
