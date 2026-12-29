package com.tailortwins.viste.ui.marketplace

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.tailortwins.viste.R
import com.tailortwins.viste.databinding.ActivityGarmentCategoriesBinding
import com.tailortwins.viste.databinding.ItemGarmentCatalogBinding
import com.tailortwins.viste.model.GarmentCatalog
import com.tailortwins.viste.model.GarmentCatalogItem
import com.tailortwins.viste.ui.common.BaseActivity
import com.tailortwins.viste.ui.measurement.CameraScanActivity
import com.tailortwins.viste.ui.measurement.MeasurementFormActivity
import com.tailortwins.viste.util.FormatUtils

class GarmentCategoriesActivity : BaseActivity() {

    private lateinit var binding: ActivityGarmentCategoriesBinding
    private lateinit var adapter: CatalogAdapter
    private var selectedSection = "All"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityGarmentCategoriesBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.toolbar.setNavigationOnClickListener { finish() }

        adapter = CatalogAdapter(
            onAiMeasure = { item ->
                startActivity(
                    Intent(this, CameraScanActivity::class.java)
                        .putExtra(CameraScanActivity.EXTRA_RETURN_RESULT, false)
                        .putExtra(MeasurementFormActivity.EXTRA_CUSTOMER_MODE, true)
                )
            },
            onOrderNow = { item ->
                startActivity(
                    Intent(this, CreateMarketplaceOrderActivity::class.java)
                        .putExtra(CreateMarketplaceOrderActivity.EXTRA_GARMENT_ID, item.id)
                )
            }
        )
        binding.rvGarmentCatalog.layoutManager = LinearLayoutManager(this)
        binding.rvGarmentCatalog.adapter = adapter

        binding.chipGroupSection.setOnCheckedStateChangeListener { _, _ ->
            selectedSection = when (binding.chipGroupSection.checkedChipId) {
                R.id.chipSecMen -> "Men"
                R.id.chipSecWomen -> "Women"
                R.id.chipSecChildren -> "Children"
                R.id.chipSecOther -> "Other"
                else -> "All"
            }
            applyFilter()
        }

        binding.etSearchGarment.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                applyFilter()
            }
            override fun afterTextChanged(s: Editable?) = Unit
        })

        applyFilter()
    }

    private fun applyFilter() {
        val q = binding.etSearchGarment.text?.toString().orEmpty()
        adapter.submitList(GarmentCatalog.filter(selectedSection, q))
    }

    class CatalogAdapter(
        private val onAiMeasure: (GarmentCatalogItem) -> Unit,
        private val onOrderNow: (GarmentCatalogItem) -> Unit
    ) : RecyclerView.Adapter<CatalogAdapter.Holder>() {

        private val items = mutableListOf<GarmentCatalogItem>()

        fun submitList(list: List<GarmentCatalogItem>) {
            items.clear()
            items.addAll(list)
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
            val b = ItemGarmentCatalogBinding.inflate(LayoutInflater.from(parent.context), parent, false)
            return Holder(b)
        }

        override fun onBindViewHolder(holder: Holder, position: Int) = holder.bind(items[position])

        override fun getItemCount(): Int = items.size

        inner class Holder(private val b: ItemGarmentCatalogBinding) : RecyclerView.ViewHolder(b.root) {
            fun bind(item: GarmentCatalogItem) {
                b.tvCatalogGarmentName.text = item.name
                b.tvCatalogGarmentMeta.text =
                    "${item.section} • Base Stitching ${FormatUtils.formatCurrency(item.baseStitchingPrice)} • ~${item.estimatedMetres} m"
                b.tvCatalogGarmentDesc.text = item.description
                b.tvGarmentIconBadge.text = item.name.take(2).uppercase()
                runCatching { b.tvGarmentIconBadge.setBackgroundColor(Color.parseColor(item.badgeColorHex)) }
                b.btnGarmentAiMeasure.setOnClickListener { onAiMeasure(item) }
                b.btnGarmentOrderNow.setOnClickListener { onOrderNow(item) }
            }
        }
    }
}
