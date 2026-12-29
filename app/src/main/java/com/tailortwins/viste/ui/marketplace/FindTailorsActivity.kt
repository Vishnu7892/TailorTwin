package com.tailortwins.viste.ui.marketplace

import android.content.Intent
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.tailortwins.viste.R
import com.tailortwins.viste.data.repository.MarketplaceRepository
import com.tailortwins.viste.databinding.ActivityFindTailorsBinding
import com.tailortwins.viste.databinding.ItemTailorMarketplaceBinding
import com.tailortwins.viste.model.TailorStudioProfile
import com.tailortwins.viste.ui.common.BaseActivity
import com.tailortwins.viste.util.FormatUtils
import com.tailortwins.viste.util.ImageEncodingHelper
import kotlinx.coroutines.launch

class FindTailorsActivity : BaseActivity() {

    private lateinit var binding: ActivityFindTailorsBinding
    private lateinit var marketplaceRepository: MarketplaceRepository
    private lateinit var adapter: TailorAdapter
    private var allTailors: List<TailorStudioProfile> = emptyList()
    private var pickerMode: Boolean = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityFindTailorsBinding.inflate(layoutInflater)
        setContentView(binding.root)

        pickerMode = intent.getBooleanExtra(EXTRA_PICKER_MODE, false)
        marketplaceRepository = MarketplaceRepository(this)
        binding.toolbar.setNavigationOnClickListener { finish() }
        if (pickerMode) {
            binding.toolbar.title = "Select Preferred Tailor"
        }

        adapter = TailorAdapter(
            onViewReviews = { tailor -> showTailorReviewsDialog(tailor) },
            onSelectTailor = { tailor ->
                if (pickerMode) {
                    val data = Intent().putExtra(EXTRA_SELECTED_TAILOR, tailor)
                    setResult(RESULT_OK, data)
                    finish()
                } else {
                    startActivity(
                        Intent(this, CreateMarketplaceOrderActivity::class.java)
                            .putExtra(EXTRA_SELECTED_TAILOR, tailor)
                    )
                }
            }
        )
        binding.rvTailors.layoutManager = LinearLayoutManager(this)
        binding.rvTailors.adapter = adapter

        binding.etSearchTailor.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                applyFilter()
            }
            override fun afterTextChanged(s: Editable?) = Unit
        })
        binding.chipGroupTailorFilter.setOnCheckedStateChangeListener { _, _ -> applyFilter() }
    }

    override fun onResume() {
        super.onResume()
        loadTailors()
    }

    private fun loadTailors() {
        showLoading("Finding registered tailors…")
        lifecycleScope.launch {
            val res = marketplaceRepository.getMarketplaceTailors()
            hideLoading()
            res.onSuccess { list ->
                allTailors = list
                applyFilter()
            }.onFailure { err ->
                showSnackbar(err.localizedMessage ?: "Failed to load tailors.")
            }
        }
    }

    private fun applyFilter() {
        val q = binding.etSearchTailor.text?.toString()?.trim()?.lowercase().orEmpty()
        val checkedId = binding.chipGroupTailorFilter.checkedChipId
        val filtered = allTailors.filter { t ->
            val matchChip = when (checkedId) {
                R.id.chipTailorVerified -> t.isVerified
                R.id.chipTailorAvailable -> t.availableForOrders
                else -> true
            }
            val matchQuery = q.isEmpty() ||
                t.studioName.lowercase().contains(q) ||
                t.tailorName.lowercase().contains(q) ||
                t.shopLocation.lowercase().contains(q) ||
                t.specialization.lowercase().contains(q)
            matchChip && matchQuery
        }
        adapter.submitList(filtered)
        binding.tvTailorsEmpty.visibility = if (filtered.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun showTailorReviewsDialog(tailor: TailorStudioProfile) {
        lifecycleScope.launch {
            val res = marketplaceRepository.getReviewsForTailor(tailor.tailorId)
            val reviews = res.getOrDefault(emptyList())
            val msg = if (reviews.isEmpty()) {
                "No customer reviews yet for ${tailor.studioName}.\n\nExperience: ${tailor.experienceYears} years\nServices: ${tailor.servicesOffered}\nPortfolio: ${tailor.portfolioSummary.ifBlank { "Custom bespoke stitching" }}"
            } else {
                reviews.take(6).joinToString("\n\n") { r ->
                    "★ ${r.rating} — ${r.customerName} (${r.garmentType})\n\"${r.comment}\""
                }
            }
            AlertDialog.Builder(this@FindTailorsActivity)
                .setTitle("${tailor.studioName} (${tailor.averageRating} ★)")
                .setMessage(msg)
                .setPositiveButton("Select Tailor") { _, _ ->
                    if (pickerMode) {
                        setResult(RESULT_OK, Intent().putExtra(EXTRA_SELECTED_TAILOR, tailor))
                        finish()
                    } else {
                        startActivity(
                            Intent(this@FindTailorsActivity, CreateMarketplaceOrderActivity::class.java)
                                .putExtra(EXTRA_SELECTED_TAILOR, tailor)
                        )
                    }
                }
                .setNegativeButton("Close", null)
                .show()
        }
    }

    class TailorAdapter(
        private val onViewReviews: (TailorStudioProfile) -> Unit,
        private val onSelectTailor: (TailorStudioProfile) -> Unit
    ) : RecyclerView.Adapter<TailorAdapter.Holder>() {

        private val items = mutableListOf<TailorStudioProfile>()

        fun submitList(list: List<TailorStudioProfile>) {
            items.clear()
            items.addAll(list)
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
            val b = ItemTailorMarketplaceBinding.inflate(LayoutInflater.from(parent.context), parent, false)
            return Holder(b)
        }

        override fun onBindViewHolder(holder: Holder, position: Int) = holder.bind(items[position])

        override fun getItemCount(): Int = items.size

        inner class Holder(private val b: ItemTailorMarketplaceBinding) : RecyclerView.ViewHolder(b.root) {
            fun bind(t: TailorStudioProfile) {
                val ctx = b.root.context
                b.tvTailorShopName.text = t.studioName
                b.tvTailorPersonMeta.text =
                    "${t.tailorName} • ${t.experienceYears} yrs exp • ★ ${t.averageRating} (${t.reviewCount})"
                ImageEncodingHelper.base64ToBitmap(t.logoBase64)?.let {
                    b.ivTailorAvatar.setImageBitmap(it)
                }

                if (t.isVerified) {
                    b.tvTailorVerifiedBadge.text = "VERIFIED"
                    b.tvTailorVerifiedBadge.setBackgroundColor(ContextCompat.getColor(ctx, R.color.status_success_bg))
                    b.tvTailorVerifiedBadge.setTextColor(ContextCompat.getColor(ctx, R.color.status_success))
                } else {
                    b.tvTailorVerifiedBadge.text = if (t.availableForOrders) "OPEN" else "BUSY"
                    b.tvTailorVerifiedBadge.setBackgroundColor(ContextCompat.getColor(ctx, R.color.status_info_bg))
                    b.tvTailorVerifiedBadge.setTextColor(ContextCompat.getColor(ctx, R.color.status_info))
                }

                b.tvTailorDetails.text = buildString {
                    append("Location: ${t.shopLocation.ifBlank { t.studioAddress.ifBlank { "Verified Studio" } }}\n")
                    append("Specialization: ${t.specialization}\n")
                    append("Stitching Starts: ${FormatUtils.formatCurrency(t.baseStitchingCharge)}  •  ${t.workingHours}")
                }
                b.btnViewTailorReviews.setOnClickListener { onViewReviews(t) }
                b.btnSelectTailor.setOnClickListener { onSelectTailor(t) }
            }
        }
    }

    companion object {
        const val EXTRA_PICKER_MODE = "extra_picker_mode"
        const val EXTRA_SELECTED_TAILOR = "extra_selected_tailor"
    }
}
