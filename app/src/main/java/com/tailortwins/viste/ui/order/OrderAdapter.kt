package com.tailortwins.viste.ui.order

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import com.tailortwins.viste.R
import com.tailortwins.viste.databinding.ItemOrderBinding
import com.tailortwins.viste.model.OrderStatus
import com.tailortwins.viste.model.TailoringOrder
import com.tailortwins.viste.util.FormatUtils

class OrderAdapter(
    private val onOrderClick: (TailoringOrder) -> Unit
) : RecyclerView.Adapter<OrderAdapter.OrderViewHolder>() {

    private val items = mutableListOf<TailoringOrder>()

    fun submitList(newItems: List<TailoringOrder>) {
        items.clear()
        items.addAll(newItems)
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): OrderViewHolder {
        val binding = ItemOrderBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return OrderViewHolder(binding)
    }

    override fun onBindViewHolder(holder: OrderViewHolder, position: Int) {
        holder.bind(items[position])
    }

    override fun getItemCount(): Int = items.size

    inner class OrderViewHolder(private val binding: ItemOrderBinding) :
        RecyclerView.ViewHolder(binding.root) {

        fun bind(order: TailoringOrder) {
            val ctx = binding.root.context
            binding.tvOrderTitle.text = "${order.garmentType} • ${order.customerName}"
            binding.tvOrderMeta.text =
                "Due: ${FormatUtils.formatDate(order.expectedDeliveryDate)} • Delivery: ${order.deliveryStatus}"
            binding.tvTotalAmount.text = "Total: ${FormatUtils.formatCurrency(order.totalAmount)}"
            binding.tvBalanceAmount.text = if (order.remainingAmount <= 0.0) {
                "Paid in full"
            } else {
                "Bal: ${FormatUtils.formatCurrency(order.remainingAmount)}"
            }

            val (bgRes, fgRes) = when (OrderStatus.fromLabel(order.status)) {
                OrderStatus.OPEN,
                OrderStatus.PENDING,
                OrderStatus.MEASUREMENTS_PENDING,
                OrderStatus.FABRIC_PENDING -> R.color.status_warning_bg to R.color.status_warning
                OrderStatus.ACCEPTED,
                OrderStatus.MEASUREMENT_CONFIRMED,
                OrderStatus.CONFIRMED,
                OrderStatus.CUTTING -> R.color.status_purple_bg to R.color.status_purple
                OrderStatus.STITCHING,
                OrderStatus.IN_PROGRESS,
                OrderStatus.TRIAL_PENDING,
                OrderStatus.ALTERATION,
                OrderStatus.OUT_FOR_DELIVERY,
                OrderStatus.DISPATCHED -> R.color.status_info_bg to R.color.status_info
                OrderStatus.READY -> R.color.accent_gold_light to R.color.accent_gold_dark
                OrderStatus.DELIVERED,
                OrderStatus.COMPLETED -> R.color.status_success_bg to R.color.status_success
                OrderStatus.CANCELLED -> R.color.status_error_bg to R.color.status_error
            }
            binding.tvOrderStatus.text = order.status.uppercase()
            binding.tvOrderStatus.setBackgroundColor(ContextCompat.getColor(ctx, bgRes))
            binding.tvOrderStatus.setTextColor(ContextCompat.getColor(ctx, fgRes))

            binding.root.setOnClickListener { onOrderClick(order) }
        }
    }
}
