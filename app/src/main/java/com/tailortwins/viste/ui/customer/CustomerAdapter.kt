package com.tailortwins.viste.ui.customer

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.tailortwins.viste.databinding.ItemCustomerBinding
import com.tailortwins.viste.model.Customer
import com.tailortwins.viste.util.FormatUtils

class CustomerAdapter(
    private val onClick: (Customer) -> Unit
) : RecyclerView.Adapter<CustomerAdapter.CustomerViewHolder>() {

    private val items = mutableListOf<Customer>()

    fun submitList(newItems: List<Customer>) {
        items.clear()
        items.addAll(newItems)
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): CustomerViewHolder {
        val binding = ItemCustomerBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return CustomerViewHolder(binding)
    }

    override fun onBindViewHolder(holder: CustomerViewHolder, position: Int) {
        holder.bind(items[position])
    }

    override fun getItemCount(): Int = items.size

    inner class CustomerViewHolder(private val binding: ItemCustomerBinding) :
        RecyclerView.ViewHolder(binding.root) {

        fun bind(customer: Customer) {
            val initial = customer.fullName.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "C"
            binding.tvAvatar.text = initial
            binding.tvName.text = customer.fullName
            binding.tvPhone.text = customer.phone.ifBlank { "No phone" }
            binding.tvEmail.text = customer.email.ifBlank { customer.address.ifBlank { "No email" } }
            binding.tvDateCreated.text = FormatUtils.formatDate(customer.createdAt)
            binding.root.setOnClickListener { onClick(customer) }
        }
    }
}
