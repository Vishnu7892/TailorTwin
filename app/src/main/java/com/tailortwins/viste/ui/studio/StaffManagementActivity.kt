package com.tailortwins.viste.ui.studio

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.app.AlertDialog
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.tailortwins.viste.R
import com.tailortwins.viste.data.repository.StudioRepository
import com.tailortwins.viste.databinding.ActivityStaffManagementBinding
import com.tailortwins.viste.databinding.DialogStaffBinding
import com.tailortwins.viste.databinding.ItemStaffBinding
import com.tailortwins.viste.model.StaffMember
import com.tailortwins.viste.model.WorkTask
import com.tailortwins.viste.ui.common.BaseActivity
import kotlinx.coroutines.launch

class StaffManagementActivity : BaseActivity() {

    private lateinit var binding: ActivityStaffManagementBinding
    private lateinit var studioRepository: StudioRepository
    private lateinit var adapter: StaffAdapter

    private var staffList: List<StaffMember> = emptyList()
    private var workTasks: List<WorkTask> = emptyList()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityStaffManagementBinding.inflate(layoutInflater)
        setContentView(binding.root)

        studioRepository = StudioRepository(this)
        binding.toolbar.setNavigationOnClickListener { finish() }

        adapter = StaffAdapter(
            workloadFor = { staff ->
                val active = workTasks.count {
                    !it.isCompleted() && it.assignedStaffName.equals(staff.name, true)
                }
                val done = workTasks.count {
                    it.isCompleted() && it.assignedStaffName.equals(staff.name, true)
                }
                active to done
            },
            onDelete = { staff ->
                AlertDialog.Builder(this)
                    .setTitle("Remove Staff Member")
                    .setMessage("Remove ${staff.name}?")
                    .setPositiveButton(R.string.delete) { _, _ ->
                        lifecycleScope.launch {
                            studioRepository.deleteStaffMember(staff.staffId)
                            loadStaff()
                        }
                    }
                    .setNegativeButton(R.string.cancel, null)
                    .show()
            }
        )
        binding.rvStaff.layoutManager = LinearLayoutManager(this)
        binding.rvStaff.adapter = adapter
        binding.fabAddStaff.setOnClickListener { showAddStaffDialog() }
    }

    override fun onResume() {
        super.onResume()
        loadStaff()
    }

    private fun loadStaff() {
        lifecycleScope.launch {
            staffList = studioRepository.getStaffMembers().getOrDefault(emptyList())
            workTasks = studioRepository.getWorkTasks().getOrDefault(emptyList())
            adapter.submitList(staffList)
            binding.tvStaffEmpty.visibility = if (staffList.isEmpty()) View.VISIBLE else View.GONE
        }
    }

    private fun showAddStaffDialog() {
        val db = DialogStaffBinding.inflate(layoutInflater)
        val dialog = AlertDialog.Builder(this).setView(db.root).create()
        db.btnCancelStaff.setOnClickListener { dialog.dismiss() }
        db.btnSaveStaff.setOnClickListener {
            val name = db.etStaffName.text?.toString()?.trim().orEmpty()
            if (name.isEmpty()) {
                showSnackbar("Please enter staff member name.")
                return@setOnClickListener
            }
            val member = StaffMember(
                name = name,
                role = db.etStaffRole.text?.toString()?.trim().orEmpty().ifBlank { "Tailor" },
                phone = db.etStaffPhone.text?.toString()?.trim().orEmpty()
            )
            dialog.dismiss()
            showLoading("Saving staff member…")
            lifecycleScope.launch {
                val res = studioRepository.saveStaffMember(member)
                hideLoading()
                res.onSuccess {
                    showSnackbar("Staff member added")
                    loadStaff()
                }.onFailure { err ->
                    showSnackbar(err.localizedMessage ?: "Failed to save staff.")
                }
            }
        }
        dialog.show()
    }

    class StaffAdapter(
        private val workloadFor: (StaffMember) -> Pair<Int, Int>,
        private val onDelete: (StaffMember) -> Unit
    ) : RecyclerView.Adapter<StaffAdapter.Holder>() {

        private val items = mutableListOf<StaffMember>()

        fun submitList(list: List<StaffMember>) {
            items.clear()
            items.addAll(list)
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
            val b = ItemStaffBinding.inflate(LayoutInflater.from(parent.context), parent, false)
            return Holder(b)
        }

        override fun onBindViewHolder(holder: Holder, position: Int) = holder.bind(items[position])

        override fun getItemCount(): Int = items.size

        inner class Holder(private val b: ItemStaffBinding) : RecyclerView.ViewHolder(b.root) {
            fun bind(item: StaffMember) {
                b.tvStaffName.text = item.name
                val phoneSuffix = if (item.phone.isNotBlank()) " • ${item.phone}" else ""
                b.tvStaffMeta.text = "${item.role}$phoneSuffix"
                val (active, done) = workloadFor(item)
                b.tvStaffWorkload.text = "Assigned Tasks: $active active • $done completed"
                b.btnDeleteStaff.setOnClickListener { onDelete(item) }
            }
        }
    }
}
