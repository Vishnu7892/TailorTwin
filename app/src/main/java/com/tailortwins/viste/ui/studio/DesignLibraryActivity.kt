package com.tailortwins.viste.ui.studio

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.tailortwins.viste.R
import com.tailortwins.viste.data.repository.CustomerRepository
import com.tailortwins.viste.data.repository.StudioRepository
import com.tailortwins.viste.databinding.ActivityDesignLibraryBinding
import com.tailortwins.viste.databinding.DialogDesignRefBinding
import com.tailortwins.viste.databinding.ItemDesignRefBinding
import com.tailortwins.viste.model.Customer
import com.tailortwins.viste.model.DesignReference
import com.tailortwins.viste.ui.common.BaseActivity
import com.tailortwins.viste.util.ImageEncodingHelper
import kotlinx.coroutines.launch

class DesignLibraryActivity : BaseActivity() {

    private lateinit var binding: ActivityDesignLibraryBinding
    private lateinit var studioRepository: StudioRepository
    private lateinit var customerRepository: CustomerRepository
    private lateinit var adapter: DesignAdapter

    private var allDesigns: List<DesignReference> = emptyList()
    private var customers: List<Customer> = emptyList()
    private var pendingDialogBinding: DialogDesignRefBinding? = null
    private var pendingImageBase64: String = ""

    private val pickImageLauncher =
        registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            if (uri != null) {
                val base64 = ImageEncodingHelper.uriToCompressedBase64(this, uri, maxDim = 600, quality = 70)
                if (base64 != null) {
                    pendingImageBase64 = base64
                    pendingDialogBinding?.ivDialogDesignPreview?.apply {
                        visibility = View.VISIBLE
                        setImageBitmap(ImageEncodingHelper.base64ToBitmap(base64))
                    }
                } else {
                    showSnackbar("Unable to read selected image.")
                }
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityDesignLibraryBinding.inflate(layoutInflater)
        setContentView(binding.root)

        studioRepository = StudioRepository(this)
        customerRepository = CustomerRepository(this)
        binding.toolbar.setNavigationOnClickListener { finish() }

        adapter = DesignAdapter { design ->
            AlertDialog.Builder(this)
                .setTitle("Delete Design Reference")
                .setMessage("Remove \"${design.title}\" from your library?")
                .setPositiveButton(R.string.delete) { _, _ ->
                    lifecycleScope.launch {
                        studioRepository.deleteDesignReference(design.designId)
                        loadData()
                    }
                }
                .setNegativeButton(R.string.cancel, null)
                .show()
        }
        binding.rvDesignRefs.layoutManager = LinearLayoutManager(this)
        binding.rvDesignRefs.adapter = adapter

        binding.chipGroupDesignCat.setOnCheckedStateChangeListener { _, _ -> applyFilter() }
        binding.fabAddDesign.setOnClickListener { showAddDesignDialog() }
    }

    override fun onResume() {
        super.onResume()
        loadData()
    }

    private fun loadData() {
        lifecycleScope.launch {
            allDesigns = studioRepository.getDesignReferences().getOrDefault(emptyList())
            customers = customerRepository.getCustomers().getOrDefault(emptyList())
            applyFilter()
        }
    }

    private fun applyFilter() {
        val checkedId = binding.chipGroupDesignCat.checkedChipId
        val cat = when (checkedId) {
            R.id.chipDesBlouse -> "Blouse Design"
            R.id.chipDesNeck -> "Neck Design"
            R.id.chipDesSleeve -> "Sleeve Design"
            R.id.chipDesEmbroidery -> "Embroidery"
            R.id.chipDesCustomer -> "Customer Reference"
            else -> null
        }
        val filtered = if (cat == null) allDesigns else allDesigns.filter { it.category.equals(cat, true) }
        adapter.submitList(filtered)
        binding.tvDesignEmpty.visibility = if (filtered.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun showAddDesignDialog() {
        pendingImageBase64 = ""
        val db = DialogDesignRefBinding.inflate(layoutInflater)
        pendingDialogBinding = db

        val categories = listOf(
            "Blouse Design", "Neck Design", "Sleeve Design", "Embroidery", "Customer Reference"
        )
        db.actvDesignCat.setAdapter(
            ArrayAdapter(this, android.R.layout.simple_dropdown_item_1line, categories)
        )
        db.actvDesignCat.setText("Blouse Design", false)

        val custLabels = listOf("General Studio Library") + customers.map { it.fullName }
        db.actvDesignCustomer.setAdapter(
            ArrayAdapter(this, android.R.layout.simple_dropdown_item_1line, custLabels)
        )
        var pickedCustomer: Customer? = null
        db.actvDesignCustomer.setOnItemClickListener { _, _, pos, _ ->
            pickedCustomer = if (pos <= 0) null else customers.getOrNull(pos - 1)
        }

        db.btnPickDesignImage.setOnClickListener { pickImageLauncher.launch("image/*") }

        val dialog = AlertDialog.Builder(this).setView(db.root).create()
        dialog.setOnDismissListener { pendingDialogBinding = null }

        db.btnCancelDesign.setOnClickListener { dialog.dismiss() }
        db.btnSaveDesign.setOnClickListener {
            val title = db.etDesignTitle.text?.toString()?.trim().orEmpty()
            if (title.isEmpty()) {
                showSnackbar("Please enter a design title.")
                return@setOnClickListener
            }
            val design = DesignReference(
                category = db.actvDesignCat.text?.toString()?.trim().orEmpty().ifBlank { "Blouse Design" },
                title = title,
                customerId = pickedCustomer?.customerId.orEmpty(),
                customerName = pickedCustomer?.fullName.orEmpty(),
                notes = db.etDesignNotes.text?.toString()?.trim().orEmpty(),
                imageBase64 = pendingImageBase64
            )
            dialog.dismiss()

            showLoading("Saving design reference…")
            lifecycleScope.launch {
                val res = studioRepository.saveDesignReference(design)
                hideLoading()
                res.onSuccess {
                    showSnackbar("Design saved to library")
                    loadData()
                }.onFailure { err ->
                    showSnackbar(err.localizedMessage ?: "Failed to save design.")
                }
            }
        }
        dialog.show()
    }

    class DesignAdapter(
        private val onDelete: (DesignReference) -> Unit
    ) : RecyclerView.Adapter<DesignAdapter.Holder>() {

        private val items = mutableListOf<DesignReference>()

        fun submitList(list: List<DesignReference>) {
            items.clear()
            items.addAll(list)
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
            val b = ItemDesignRefBinding.inflate(LayoutInflater.from(parent.context), parent, false)
            return Holder(b)
        }

        override fun onBindViewHolder(holder: Holder, position: Int) = holder.bind(items[position])

        override fun getItemCount(): Int = items.size

        inner class Holder(private val b: ItemDesignRefBinding) : RecyclerView.ViewHolder(b.root) {
            fun bind(item: DesignReference) {
                b.tvDesignTitle.text = item.title
                val custTag = if (item.customerName.isNotBlank()) " • Customer: ${item.customerName}" else ""
                b.tvDesignMeta.text = "${item.category}$custTag"
                b.tvDesignNotes.text = item.notes.ifBlank { "No notes added." }

                val bmp = ImageEncodingHelper.base64ToBitmap(item.imageBase64)
                if (bmp != null) {
                    b.ivDesignImage.visibility = View.VISIBLE
                    b.ivDesignImage.setImageBitmap(bmp)
                } else {
                    b.ivDesignImage.visibility = View.GONE
                }
                b.btnDeleteDesign.setOnClickListener { onDelete(item) }
            }
        }
    }
}
