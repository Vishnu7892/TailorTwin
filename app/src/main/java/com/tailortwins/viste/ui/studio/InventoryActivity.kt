package com.tailortwins.viste.ui.studio

import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.tailortwins.viste.R
import com.tailortwins.viste.data.repository.StudioRepository
import com.tailortwins.viste.databinding.ActivityInventoryBinding
import com.tailortwins.viste.databinding.DialogInventoryItemBinding
import com.tailortwins.viste.databinding.ItemInventoryBinding
import com.tailortwins.viste.model.FabricInventoryItem
import com.tailortwins.viste.ui.common.BaseActivity
import com.tailortwins.viste.util.FormatUtils
import kotlinx.coroutines.launch

class InventoryActivity : BaseActivity() {

    private lateinit var binding: ActivityInventoryBinding
    private lateinit var studioRepository: StudioRepository
    private lateinit var adapter: InventoryAdapter
    private var allItems: List<FabricInventoryItem> = emptyList()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityInventoryBinding.inflate(layoutInflater)
        setContentView(binding.root)

        studioRepository = StudioRepository(this)
        binding.toolbar.setNavigationOnClickListener { finish() }

        adapter = InventoryAdapter(
            onEdit = { showInventoryDialog(it) },
            onAdjust = { item, delta ->
                lifecycleScope.launch {
                    studioRepository.adjustInventoryQuantity(item.fabricId, delta)
                    loadInventory()
                }
            },
            onDelete = { item ->
                AlertDialog.Builder(this)
                    .setTitle("Delete Stock Item")
                    .setMessage("Delete ${item.fabricName}?")
                    .setPositiveButton(R.string.delete) { _, _ ->
                        lifecycleScope.launch {
                            studioRepository.deleteInventoryItem(item.fabricId)
                            loadInventory()
                        }
                    }
                    .setNegativeButton(R.string.cancel, null)
                    .show()
            }
        )
        binding.rvInventory.layoutManager = LinearLayoutManager(this)
        binding.rvInventory.adapter = adapter

        binding.etSearchInventory.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                applyFilters()
            }
            override fun afterTextChanged(s: Editable?) = Unit
        })
        binding.chipGroupInventory.setOnCheckedStateChangeListener { _, _ -> applyFilters() }
        binding.fabAddStock.setOnClickListener { showInventoryDialog(null) }
    }

    override fun onResume() {
        super.onResume()
        loadInventory()
    }

    private fun loadInventory() {
        lifecycleScope.launch {
            val res = studioRepository.getInventory()
            res.onSuccess { list ->
                allItems = list
                val lowCount = list.count { it.isLowStock() }
                if (lowCount > 0) {
                    binding.tvLowStockBanner.visibility = View.VISIBLE
                    binding.tvLowStockBanner.text = "$lowCount inventory item(s) at or below low-stock limit!"
                } else {
                    binding.tvLowStockBanner.visibility = View.GONE
                }
                applyFilters()
            }.onFailure { err ->
                showSnackbar(err.localizedMessage ?: "Failed to load inventory.")
            }
        }
    }

    private fun applyFilters() {
        val q = binding.etSearchInventory.text?.toString()?.trim()?.lowercase().orEmpty()
        val chipId = binding.chipGroupInventory.checkedChipId
        val filtered = allItems.filter { item ->
            val matchesChip = when (chipId) {
                R.id.chipInvLowStock -> item.isLowStock()
                R.id.chipInvFabrics -> item.itemCategory.equals("Fabric", true)
                R.id.chipInvTrims -> !item.itemCategory.equals("Fabric", true)
                else -> true
            }
            val matchesQuery = q.isEmpty() ||
                item.fabricName.lowercase().contains(q) ||
                item.color.lowercase().contains(q) ||
                item.fabricType.lowercase().contains(q) ||
                item.itemCategory.lowercase().contains(q)
            matchesChip && matchesQuery
        }
        adapter.submitList(filtered)
        binding.tvInventoryEmpty.visibility = if (filtered.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun showInventoryDialog(existing: FabricInventoryItem?) {
        val db = DialogInventoryItemBinding.inflate(layoutInflater)
        val categories = listOf("Fabric", "Thread", "Button", "Zipper", "Lining", "Material")
        db.actvInvCategory.setAdapter(
            ArrayAdapter(this, android.R.layout.simple_dropdown_item_1line, categories)
        )
        db.actvInvCategory.setText(existing?.itemCategory ?: "Fabric", false)
        db.tvInvDialogTitle.text = if (existing == null) "Add Fabric / Material Stock" else "Edit Stock Item"

        existing?.let {
            db.etInvName.setText(it.fabricName)
            db.etInvType.setText(it.fabricType)
            db.etInvColor.setText(it.color)
            db.etInvShade.setText(it.shade)
            db.etInvPrice.setText(FormatUtils.formatDecimal(it.pricePerMetre))
            db.etInvQty.setText(FormatUtils.formatDecimal(it.availableQuantity))
            db.etInvUnit.setText(it.unit)
            db.etInvThreshold.setText(FormatUtils.formatDecimal(it.lowStockThreshold))
            db.etInvSupplier.setText(it.supplier)
        }

        val dialog = AlertDialog.Builder(this).setView(db.root).create()
        db.btnCancelInv.setOnClickListener { dialog.dismiss() }
        db.btnSaveInv.setOnClickListener {
            val name = db.etInvName.text?.toString()?.trim().orEmpty()
            val qty = db.etInvQty.text?.toString()?.trim()?.toDoubleOrNull()
            if (name.isEmpty()) {
                showSnackbar("Please enter fabric / item name.")
                return@setOnClickListener
            }
            if (qty == null || qty < 0.0) {
                showSnackbar("Enter a valid non-negative quantity.")
                return@setOnClickListener
            }

            val base = existing ?: FabricInventoryItem()
            val item = base.copy(
                itemCategory = db.actvInvCategory.text?.toString()?.trim().orEmpty().ifBlank { "Fabric" },
                fabricName = name,
                fabricType = db.etInvType.text?.toString()?.trim().orEmpty(),
                material = db.etInvType.text?.toString()?.trim().orEmpty(),
                color = db.etInvColor.text?.toString()?.trim().orEmpty(),
                shade = db.etInvShade.text?.toString()?.trim().orEmpty(),
                pricePerMetre = db.etInvPrice.text?.toString()?.trim()?.toDoubleOrNull() ?: 0.0,
                availableQuantity = qty,
                unit = db.etInvUnit.text?.toString()?.trim().orEmpty().ifBlank { "m" },
                lowStockThreshold = db.etInvThreshold.text?.toString()?.trim()?.toDoubleOrNull() ?: 3.0,
                supplier = db.etInvSupplier.text?.toString()?.trim().orEmpty()
            )
            dialog.dismiss()

            showLoading("Saving stock…")
            lifecycleScope.launch {
                val res = studioRepository.saveInventoryItem(item)
                hideLoading()
                res.onSuccess {
                    showSnackbar("Inventory updated")
                    loadInventory()
                }.onFailure { err ->
                    showSnackbar(err.localizedMessage ?: "Failed to save inventory.")
                }
            }
        }
        dialog.show()
    }

    class InventoryAdapter(
        private val onEdit: (FabricInventoryItem) -> Unit,
        private val onAdjust: (FabricInventoryItem, Double) -> Unit,
        private val onDelete: (FabricInventoryItem) -> Unit
    ) : RecyclerView.Adapter<InventoryAdapter.Holder>() {

        private val items = mutableListOf<FabricInventoryItem>()

        fun submitList(list: List<FabricInventoryItem>) {
            items.clear()
            items.addAll(list)
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
            val b = ItemInventoryBinding.inflate(LayoutInflater.from(parent.context), parent, false)
            return Holder(b)
        }

        override fun onBindViewHolder(holder: Holder, position: Int) = holder.bind(items[position])

        override fun getItemCount(): Int = items.size

        inner class Holder(private val b: ItemInventoryBinding) : RecyclerView.ViewHolder(b.root) {
            fun bind(item: FabricInventoryItem) {
                val ctx = b.root.context
                b.tvInvName.text = "${item.fabricName} (${item.itemCategory})"
                val low = item.isLowStock()
                val qtyText = "${FormatUtils.formatDecimal(item.availableQuantity)} ${item.unit}" +
                    if (low) " LOW" else ""
                b.tvInvQtyBadge.text = qtyText
                b.tvInvQtyBadge.setBackgroundColor(
                    ContextCompat.getColor(ctx, if (low) R.color.status_error_bg else R.color.status_success_bg)
                )
                b.tvInvQtyBadge.setTextColor(
                    ContextCompat.getColor(ctx, if (low) R.color.status_error else R.color.status_success)
                )

                val colorPart = listOf(item.color, item.shade).filter { it.isNotBlank() }.joinToString("/")
                val meta = buildString {
                    if (item.fabricType.isNotBlank()) append("Type: ${item.fabricType} • ")
                    if (colorPart.isNotBlank()) append("Color: $colorPart • ")
                    append("₹${FormatUtils.formatDecimal(item.pricePerMetre)}/${item.unit}")
                    if (item.supplier.isNotBlank()) append("\nSupplier: ${item.supplier}")
                }
                b.tvInvMeta.text = meta

                b.root.setOnClickListener { onEdit(item) }
                b.btnUseStock.setOnClickListener { onAdjust(item, -0.5) }
                b.btnAddMoreStock.setOnClickListener { onAdjust(item, 1.0) }
                b.btnDeleteStock.setOnClickListener { onDelete(item) }
            }
        }
    }
}
