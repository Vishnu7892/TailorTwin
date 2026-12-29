package com.tailortwins.viste.ui.measurement

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.tailortwins.viste.databinding.ItemMeasurementBinding
import com.tailortwins.viste.model.BodyMeasurement
import com.tailortwins.viste.util.FormatUtils

class MeasurementAdapter(
    private val onEditClick: (BodyMeasurement) -> Unit,
    private val onPatternStudioClick: (BodyMeasurement) -> Unit
) : RecyclerView.Adapter<MeasurementAdapter.MeasurementViewHolder>() {

    private val items = mutableListOf<BodyMeasurement>()

    fun submitList(newItems: List<BodyMeasurement>) {
        items.clear()
        items.addAll(newItems)
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): MeasurementViewHolder {
        val binding = ItemMeasurementBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return MeasurementViewHolder(binding)
    }

    override fun onBindViewHolder(holder: MeasurementViewHolder, position: Int) {
        holder.bind(items[position])
    }

    override fun getItemCount(): Int = items.size

    inner class MeasurementViewHolder(private val binding: ItemMeasurementBinding) :
        RecyclerView.ViewHolder(binding.root) {

        fun bind(item: BodyMeasurement) {
            binding.tvGarmentType.text = item.garmentType
            binding.tvUnitBadge.text = item.unit.uppercase()
            binding.tvCustomerName.text = item.customerName.ifBlank { "Customer ID: ${item.customerId}" }
            binding.tvSummary.text = item.toSummaryString()
            binding.tvUpdatedAt.text = "Updated ${FormatUtils.formatDateTime(item.updatedAt)}"

            binding.root.setOnClickListener { onEditClick(item) }
            binding.tvOpenPattern.setOnClickListener { onPatternStudioClick(item) }
        }
    }
}
