package com.tailortwins.viste.ui.order

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.tailortwins.viste.databinding.ItemAvailableOrderBinding
import com.tailortwins.viste.model.TailoringOrder
import com.tailortwins.viste.util.FormatUtils

class AvailableOrderAdapter(
    private val onViewDetails: (TailoringOrder) -> Unit,
    private val onTakeOrder: (TailoringOrder) -> Unit
) : RecyclerView.Adapter<AvailableOrderAdapter.VH>() {

    private val items = mutableListOf<TailoringOrder>()

    fun submitList(newItems: List<TailoringOrder>) {
        items.clear()
        items.addAll(newItems)
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val binding = ItemAvailableOrderBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return VH(binding)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        holder.bind(items[position])
    }

    override fun getItemCount(): Int = items.size

    inner class VH(private val binding: ItemAvailableOrderBinding) : RecyclerView.ViewHolder(binding.root) {
        fun bind(order: TailoringOrder) {
            binding.tvAvailOrderTitle.text = "${order.garmentType} • ${order.customerName}"
            binding.tvAvailStatusBadge.text = order.status
            binding.tvAvailOrderIdAndDate.text =
                "Order #${order.orderId.take(8).uppercase()} • Posted: ${FormatUtils.formatDate(order.createdAt)} • Delivery: ${FormatUtils.formatDate(order.expectedDeliveryDate)}"
            val designInfo = listOfNotNull(
                order.fabricName.takeIf { it.isNotBlank() } ?: order.fabricDetails.takeIf { it.isNotBlank() },
                order.neckDesign.takeIf { it.isNotBlank() },
                order.sleeveStyle.takeIf { it.isNotBlank() },
                order.designRequirements.takeIf { it.isNotBlank() }
            ).joinToString(" • ").ifBlank { "Custom stitched design" }
            val location = order.deliveryAddress.ifBlank { "Location not provided" }
            binding.tvAvailDesignAndLocation.text = "Design: $designInfo\nLocation: $location • Est: ${FormatUtils.formatCurrency(order.totalAmount)}"
            binding.tvAvailMeasSummary.text = order.measurementsSummary.ifBlank { "Body measurements attached with customer order." }

            binding.btnAvailViewDetails.setOnClickListener { onViewDetails(order) }
            binding.btnAvailTakeOrder.setOnClickListener { onTakeOrder(order) }
        }
    }
}
