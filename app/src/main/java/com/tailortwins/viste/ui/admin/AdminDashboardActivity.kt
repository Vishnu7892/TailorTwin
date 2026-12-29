package com.tailortwins.viste.ui.admin

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.app.AlertDialog
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.tailortwins.viste.R
import com.tailortwins.viste.data.repository.AuthRepository
import com.tailortwins.viste.data.repository.MarketplaceRepository
import com.tailortwins.viste.databinding.ActivityAdminDashboardBinding
import com.tailortwins.viste.databinding.ItemAdminRowBinding
import com.tailortwins.viste.model.ComplaintRecord
import com.tailortwins.viste.model.FabricCatalog
import com.tailortwins.viste.model.GarmentCatalog
import com.tailortwins.viste.model.TailorReview
import com.tailortwins.viste.model.TailorStudioProfile
import com.tailortwins.viste.model.TailoringOrder
import com.tailortwins.viste.ui.auth.LoginActivity
import com.tailortwins.viste.ui.common.BaseActivity
import com.tailortwins.viste.util.FormatUtils
import kotlinx.coroutines.launch

class AdminDashboardActivity : BaseActivity() {

    private lateinit var binding: ActivityAdminDashboardBinding
    private lateinit var authRepository: AuthRepository
    private lateinit var marketplaceRepository: MarketplaceRepository
    private lateinit var adapter: AdminAdapter

    private var tailors: List<TailorStudioProfile> = emptyList()
    private var orders: List<TailoringOrder> = emptyList()
    private var reviews: List<TailorReview> = emptyList()
    private var complaints: List<ComplaintRecord> = emptyList()

    data class AdminRow(
        val title: String,
        val subtitle: String,
        val actionLabel: String? = null,
        val onAction: (() -> Unit)? = null
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityAdminDashboardBinding.inflate(layoutInflater)
        setContentView(binding.root)

        authRepository = AuthRepository(this)
        marketplaceRepository = MarketplaceRepository(this)

        adapter = AdminAdapter()
        binding.rvAdminList.layoutManager = LinearLayoutManager(this)
        binding.rvAdminList.adapter = adapter

        binding.btnAdminLogout.setOnClickListener {
            AlertDialog.Builder(this)
                .setTitle(R.string.logout)
                .setMessage("Log out of Admin Portal?")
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

        binding.chipGroupAdminTabs.setOnCheckedStateChangeListener { _, _ -> renderTab() }
    }

    override fun onResume() {
        super.onResume()
        loadPlatformData()
    }

    private fun loadPlatformData() {
        showLoading("Loading platform analytics…")
        lifecycleScope.launch {
            tailors = marketplaceRepository.getMarketplaceTailors().getOrDefault(emptyList())
            orders = marketplaceRepository.getAllOrdersAdmin().getOrDefault(emptyList())
            reviews = marketplaceRepository.getAllReviewsAdmin().getOrDefault(emptyList())
            complaints = marketplaceRepository.getAllComplaintsAdmin().getOrDefault(emptyList())
            hideLoading()

            val totalRev = orders.sumOf { it.totalAmount }
            binding.tvAdminAnalytics.text =
                "Tailors: ${tailors.size} (${tailors.count { it.isVerified }} verified)  •  Orders: ${orders.size}\nRevenue Volume: ${FormatUtils.formatCurrency(totalRev)}  •  Reviews: ${reviews.size}  •  Open Complaints: ${complaints.count { it.status == "Open" }}"
            renderTab()
        }
    }

    private fun renderTab() {
        val rows: List<AdminRow> = when (binding.chipGroupAdminTabs.checkedChipId) {
            R.id.chipAdminOrders -> orders.map { o ->
                AdminRow(
                    title = "Order #${o.orderId.take(8).uppercase()} • ${o.garmentType}",
                    subtitle = "Customer: ${o.customerName} → Tailor: ${o.shopName.ifBlank { o.tailorName.ifBlank { "Studio" } }}\nStatus: ${o.status} | Total: ${FormatUtils.formatCurrency(o.totalAmount)} | Paid: ${FormatUtils.formatCurrency(o.advanceAmount)}"
                )
            }
            R.id.chipAdminGarments -> GarmentCatalog.items.map { g ->
                AdminRow(
                    title = "${g.name} (${g.section})",
                    subtitle = "Base Stitching: ${FormatUtils.formatCurrency(g.baseStitchingPrice)} • Est Fabric: ${g.estimatedMetres} m\n${g.description}"
                )
            } + FabricCatalog.fabrics.map { f ->
                AdminRow(
                    title = "Fabric: ${f.name}",
                    subtitle = "${f.description} • ${FormatUtils.formatCurrency(f.pricePerMetre)}/m"
                )
            }
            R.id.chipAdminReviews -> reviews.map { r ->
                AdminRow(
                    title = "★ ${r.rating} • ${r.garmentType} (${r.customerName})",
                    subtitle = r.comment.ifBlank { "Rated ${r.rating} stars" }
                )
            }
            R.id.chipAdminComplaints -> complaints.map { c ->
                AdminRow(
                    title = "${c.subject} [${c.status}]",
                    subtitle = "Reporter: ${c.reporterName} • Order: ${c.orderId}\n${c.description}",
                    actionLabel = if (c.status == "Open") "Mark Resolved" else null,
                    onAction = {
                        lifecycleScope.launch {
                            marketplaceRepository.updateComplaintStatusAdmin(c.complaintId, "Resolved", "Reviewed by Admin")
                            loadPlatformData()
                        }
                    }
                )
            }
            else -> tailors.map { t ->
                AdminRow(
                    title = "${t.studioName} (${t.tailorName})",
                    subtitle = "Location: ${t.shopLocation.ifBlank { t.studioAddress }} • Verified: ${if (t.isVerified) "YES" else "NO"} • Rating: ${t.averageRating} ★",
                    actionLabel = if (t.isVerified) "Revoke Verification" else "Verify Tailor",
                    onAction = {
                        lifecycleScope.launch {
                            marketplaceRepository.setTailorVerifiedAdmin(t.tailorId, !t.isVerified)
                            loadPlatformData()
                        }
                    }
                )
            }
        }
        adapter.submitList(rows)
    }

    class AdminAdapter : RecyclerView.Adapter<AdminAdapter.Holder>() {
        private val items = mutableListOf<AdminRow>()
        fun submitList(list: List<AdminRow>) {
            items.clear(); items.addAll(list); notifyDataSetChanged()
        }
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder =
            Holder(ItemAdminRowBinding.inflate(LayoutInflater.from(parent.context), parent, false))
        override fun onBindViewHolder(holder: Holder, position: Int) = holder.bind(items[position])
        override fun getItemCount(): Int = items.size

        inner class Holder(private val b: ItemAdminRowBinding) : RecyclerView.ViewHolder(b.root) {
            fun bind(row: AdminRow) {
                b.tvAdminRowTitle.text = row.title
                b.tvAdminRowSub.text = row.subtitle
                if (row.actionLabel != null && row.onAction != null) {
                    b.btnAdminRowAction.visibility = View.VISIBLE
                    b.btnAdminRowAction.text = row.actionLabel
                    b.btnAdminRowAction.setOnClickListener { row.onAction.invoke() }
                } else {
                    b.btnAdminRowAction.visibility = View.GONE
                }
            }
        }
    }
}
