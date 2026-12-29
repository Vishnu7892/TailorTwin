package com.tailortwins.viste.ui.order

import android.content.Intent
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.LinearLayout
import androidx.appcompat.app.AlertDialog
import androidx.lifecycle.lifecycleScope
import com.google.android.material.datepicker.MaterialDatePicker
import com.tailortwins.viste.R
import com.tailortwins.viste.data.repository.CustomerRepository
import com.tailortwins.viste.data.repository.MeasurementRepository
import com.tailortwins.viste.data.repository.OrderRepository
import com.tailortwins.viste.data.repository.StudioRepository
import com.tailortwins.viste.databinding.ActivityCreateOrderBinding
import com.tailortwins.viste.model.BodyMeasurement
import com.tailortwins.viste.model.Customer
import com.tailortwins.viste.model.DesignReference
import com.tailortwins.viste.model.GarmentCategory
import com.tailortwins.viste.model.OrderItem
import com.tailortwins.viste.model.TailoringOrder
import com.tailortwins.viste.model.WorkTask
import com.tailortwins.viste.ui.common.BaseActivity
import com.tailortwins.viste.ui.measurement.MeasurementFormActivity
import com.tailortwins.viste.util.FormatUtils
import com.tailortwins.viste.util.InputValidator
import kotlinx.coroutines.launch

class CreateOrderActivity : BaseActivity() {

    private lateinit var binding: ActivityCreateOrderBinding
    private lateinit var customerRepository: CustomerRepository
    private lateinit var measurementRepository: MeasurementRepository
    private lateinit var orderRepository: OrderRepository
    private lateinit var studioRepository: StudioRepository

    private var customers: List<Customer> = emptyList()
    private var customerMeasurements: List<BodyMeasurement> = emptyList()
    private var studioDesigns: List<DesignReference> = emptyList()
    private var attachedDesignIds: MutableList<String> = mutableListOf()
    private var attachedDesignSummary: String = ""
    private val orderItems = mutableListOf<OrderItem>()

    private var selectedCustomer: Customer? = null
    private var selectedMeasurement: BodyMeasurement? = null
    private var selectedCategory: GarmentCategory = GarmentCategory.BLOUSE
    private var editingOrder: TailoringOrder? = null

    private var orderDateMillis: Long = System.currentTimeMillis()
    private var trialDateMillis: Long = 0L
    private var deliveryDateMillis: Long = System.currentTimeMillis() + 7L * 24 * 60 * 60 * 1000

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityCreateOrderBinding.inflate(layoutInflater)
        setContentView(binding.root)

        customerRepository = CustomerRepository(this)
        measurementRepository = MeasurementRepository(this)
        orderRepository = OrderRepository(this)
        studioRepository = StudioRepository(this)

        binding.toolbar.setNavigationOnClickListener { finish() }

        setupGarmentSelector()
        setupDatePickers()
        setupBillingWatcher()

        binding.btnQuickAddCustomer.setOnClickListener { showQuickAddCustomerDialog() }
        binding.btnAddOrderItem.setOnClickListener { showAddGarmentItemDialog() }
        binding.btnAttachDesignRef.setOnClickListener { showAttachDesignDialog() }

        binding.btnQuickAddMeasurement.setOnClickListener {
            val cust = selectedCustomer
            if (cust == null) {
                showSnackbar("Please select a customer first.")
                return@setOnClickListener
            }
            startActivity(
                Intent(this, MeasurementFormActivity::class.java)
                    .putExtra(MeasurementFormActivity.EXTRA_CUSTOMER_ID, cust.customerId)
            )
        }

        binding.btnSubmitOrder.setOnClickListener { submitOrder() }
        loadInitialData()
    }

    override fun onResume() {
        super.onResume()
        selectedCustomer?.let { loadMeasurementsForCustomer(it.customerId) }
    }

    private fun setupGarmentSelector() {
        val labels = GarmentCategory.displayLabels()
        binding.actvGarmentType.setAdapter(
            ArrayAdapter(this, android.R.layout.simple_dropdown_item_1line, labels)
        )
        binding.actvGarmentType.setText(selectedCategory.displayName, false)
        binding.actvGarmentType.setOnItemClickListener { _, _, pos, _ ->
            selectedCategory = GarmentCategory.entries[pos]
            binding.tilCustomGarment.visibility =
                if (selectedCategory.supportsCustomName) View.VISIBLE else View.GONE
        }
    }

    private fun setupDatePickers() {
        binding.etOrderDate.setText(FormatUtils.formatDate(orderDateMillis))
        binding.etDeliveryDate.setText(FormatUtils.formatDate(deliveryDateMillis))

        binding.etOrderDate.setOnClickListener {
            val picker = MaterialDatePicker.Builder.datePicker()
                .setTitleText("Select Order Date")
                .setSelection(orderDateMillis)
                .build()
            picker.addOnPositiveButtonClickListener { millis ->
                orderDateMillis = millis
                binding.etOrderDate.setText(FormatUtils.formatDate(millis))
            }
            picker.show(supportFragmentManager, "order_date_picker")
        }

        binding.etDeliveryDate.setOnClickListener {
            val picker = MaterialDatePicker.Builder.datePicker()
                .setTitleText("Select Expected Delivery Date")
                .setSelection(deliveryDateMillis)
                .build()
            picker.addOnPositiveButtonClickListener { millis ->
                deliveryDateMillis = millis
                binding.etDeliveryDate.setText(FormatUtils.formatDate(millis))
            }
            picker.show(supportFragmentManager, "delivery_date_picker")
        }

        binding.etTrialDate.setOnClickListener {
            val picker = MaterialDatePicker.Builder.datePicker()
                .setTitleText("Select Trial Date")
                .setSelection(if (trialDateMillis > 0L) trialDateMillis else System.currentTimeMillis() + 3L * 24 * 60 * 60 * 1000)
                .build()
            picker.addOnPositiveButtonClickListener { millis ->
                trialDateMillis = millis
                binding.etTrialDate.setText(FormatUtils.formatDate(millis))
            }
            picker.show(supportFragmentManager, "trial_date_picker")
        }
    }

    private fun setupBillingWatcher() {
        val watcher = object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                updateRemainingBalance()
            }
            override fun afterTextChanged(s: Editable?) = Unit
        }
        binding.etTotalAmount.addTextChangedListener(watcher)
        binding.etAdvanceAmount.addTextChangedListener(watcher)
    }

    private fun updateRemainingBalance() {
        val total = binding.etTotalAmount.text?.toString()?.trim()?.toDoubleOrNull() ?: 0.0
        val advance = binding.etAdvanceAmount.text?.toString()?.trim()?.toDoubleOrNull() ?: 0.0
        val remaining = InputValidator.calculateRemainingBalance(total, advance)
        binding.tvRemainingBalance.text =
            "Remaining Balance: ${FormatUtils.formatCurrency(remaining)}"
    }

    private fun loadInitialData() {
        val preCustomerId = intent.getStringExtra(EXTRA_CUSTOMER_ID)
        val editOrderId = intent.getStringExtra(EXTRA_ORDER_ID)

        showLoading("Loading…")
        lifecycleScope.launch {
            val custRes = customerRepository.getCustomers()
            custRes.onSuccess { list ->
                customers = list
                val labels = list.map { "${it.fullName} (${it.phone})" }
                binding.actvCustomer.setAdapter(
                    ArrayAdapter(this@CreateOrderActivity, android.R.layout.simple_dropdown_item_1line, labels)
                )
                binding.actvCustomer.setOnItemClickListener { _, _, position, _ ->
                    val chosen = customers.getOrNull(position) ?: return@setOnItemClickListener
                    selectedCustomer = chosen
                    binding.tilCustomer.error = null
                    if (binding.etDeliveryAddress.text.isNullOrBlank()) {
                        binding.etDeliveryAddress.setText(chosen.address)
                    }
                    loadMeasurementsForCustomer(chosen.customerId)
                }

                if (!preCustomerId.isNullOrBlank()) {
                    val chosen = customers.firstOrNull { it.customerId == preCustomerId }
                    if (chosen != null) {
                        selectedCustomer = chosen
                        binding.actvCustomer.setText("${chosen.fullName} (${chosen.phone})", false)
                        binding.etDeliveryAddress.setText(chosen.address)
                        loadMeasurementsForCustomer(chosen.customerId)
                    }
                }
            }.onFailure { err ->
                showSnackbar(err.localizedMessage ?: "Failed to load customers.")
            }

            if (!editOrderId.isNullOrBlank()) {
                binding.toolbar.title = "Edit Order"
                binding.btnSubmitOrder.text = "Update Order"
                orderRepository.getOrderById(editOrderId).onSuccess { order ->
                    populateForEdit(order)
                }
            }
            studioDesigns = studioRepository.getDesignReferences().getOrDefault(emptyList())
            hideLoading()
        }
    }

    private fun populateForEdit(order: TailoringOrder) {
        editingOrder = order
        selectedCustomer = customers.firstOrNull { it.customerId == order.customerId }
        selectedCustomer?.let {
            binding.actvCustomer.setText("${it.fullName} (${it.phone})", false)
        } ?: binding.actvCustomer.setText(order.customerName, false)

        selectedCategory = GarmentCategory.fromNameOrId(order.garmentType)
        binding.actvGarmentType.setText(selectedCategory.displayName, false)
        if (selectedCategory.supportsCustomName) {
            binding.tilCustomGarment.visibility = View.VISIBLE
            binding.etCustomGarment.setText(order.garmentType)
        }

        binding.etFabricDetails.setText(order.fabricDetails)
        binding.etColorPreference.setText(order.colorPreference)
        binding.etDesignRequirements.setText(order.designRequirements)
        binding.etSpecialInstructions.setText(order.specialInstructions)
        binding.etDeliveryAddress.setText(order.deliveryAddress)

        orderItems.clear()
        orderItems.addAll(order.items)
        renderOrderItemsSummary()

        attachedDesignIds.clear()
        attachedDesignIds.addAll(order.designRefIds)
        attachedDesignSummary = order.designRefSummary
        if (attachedDesignSummary.isNotBlank()) {
            binding.tvAttachedDesigns.visibility = View.VISIBLE
            binding.tvAttachedDesigns.text = "Attached Designs: $attachedDesignSummary"
        }

        orderDateMillis = order.orderDate
        trialDateMillis = order.trialDate
        deliveryDateMillis = order.expectedDeliveryDate
        binding.etOrderDate.setText(FormatUtils.formatDate(orderDateMillis))
        if (trialDateMillis > 0L) binding.etTrialDate.setText(FormatUtils.formatDate(trialDateMillis))
        binding.etDeliveryDate.setText(FormatUtils.formatDate(deliveryDateMillis))

        binding.etTotalAmount.setText(FormatUtils.formatDecimal(order.totalAmount))
        binding.etAdvanceAmount.setText(FormatUtils.formatDecimal(order.advanceAmount))
        updateRemainingBalance()

        if (order.measurementsSummary.isNotBlank()) {
            binding.tvMeasurementPreview.text = order.measurementsSummary
        }
        if (order.customerId.isNotBlank()) {
            loadMeasurementsForCustomer(order.customerId, order.measurementId)
        }
    }

    private fun loadMeasurementsForCustomer(customerId: String, preselectMeasurementId: String? = null) {
        lifecycleScope.launch {
            val res = measurementRepository.getMeasurements(customerId)
            res.onSuccess { list ->
                customerMeasurements = list
                if (list.isEmpty()) {
                    selectedMeasurement = null
                    binding.actvMeasurement.setText("", false)
                    binding.actvMeasurement.setAdapter(
                        ArrayAdapter(this@CreateOrderActivity, android.R.layout.simple_dropdown_item_1line, emptyList<String>())
                    )
                    if (editingOrder == null) {
                        binding.tvMeasurementPreview.text =
                            "No saved measurements for this customer yet. You can record one above."
                    }
                    return@onSuccess
                }

                val labels = list.map {
                    "${it.garmentType} (${FormatUtils.formatDate(it.updatedAt)})"
                }
                binding.actvMeasurement.setAdapter(
                    ArrayAdapter(this@CreateOrderActivity, android.R.layout.simple_dropdown_item_1line, labels)
                )
                binding.actvMeasurement.setOnItemClickListener { _, _, position, _ ->
                    val chosen = customerMeasurements.getOrNull(position)
                    selectedMeasurement = chosen
                    binding.tvMeasurementPreview.text =
                        chosen?.toSummaryString() ?: "No measurement selected."
                }

                val target = if (!preselectMeasurementId.isNullOrBlank()) {
                    list.firstOrNull { it.measurementId == preselectMeasurementId }
                } else {
                    list.firstOrNull()
                }
                if (target != null) {
                    val idx = list.indexOf(target)
                    selectedMeasurement = target
                    binding.actvMeasurement.setText(labels[idx], false)
                    binding.tvMeasurementPreview.text = target.toSummaryString()
                }
            }
        }
    }

    private fun submitOrder() {
        val customer = selectedCustomer
        if (customer == null && editingOrder == null) {
            binding.tilCustomer.error = "Please select a customer"
            return
        }
        binding.tilCustomer.error = null

        val garmentName = if (selectedCategory.supportsCustomName) {
            val custom = binding.etCustomGarment.text?.toString()?.trim().orEmpty()
            if (custom.isEmpty()) {
                binding.tilCustomGarment.error = getString(R.string.error_field_required)
                return
            }
            binding.tilCustomGarment.error = null
            custom
        } else {
            selectedCategory.displayName
        }

        val fabric = binding.etFabricDetails.text?.toString()?.trim().orEmpty()
        val design = binding.etDesignRequirements.text?.toString()?.trim().orEmpty()
        val instructions = binding.etSpecialInstructions.text?.toString()?.trim().orEmpty()
        val address = binding.etDeliveryAddress.text?.toString()?.trim().orEmpty()
        val totalStr = binding.etTotalAmount.text?.toString()?.trim().orEmpty()
        val advanceStr = binding.etAdvanceAmount.text?.toString()?.trim().orEmpty()

        var valid = true
        binding.tilFabricDetails.error = null
        binding.tilDeliveryAddress.error = null
        binding.tilTotalAmount.error = null
        binding.tilAdvanceAmount.error = null

        if (!InputValidator.isNotEmpty(fabric)) {
            binding.tilFabricDetails.error = getString(R.string.error_field_required)
            valid = false
        }
        if (!InputValidator.isNotEmpty(address)) {
            binding.tilDeliveryAddress.error = getString(R.string.error_field_required)
            valid = false
        }
        if (!InputValidator.isPositiveNumber(totalStr)) {
            binding.tilTotalAmount.error = getString(R.string.error_invalid_number)
            valid = false
        }
        if (!InputValidator.isNonNegativeNumber(advanceStr)) {
            binding.tilAdvanceAmount.error = "Enter 0 or a positive amount"
            valid = false
        }

        val total = totalStr.toDoubleOrNull() ?: 0.0
        val advance = advanceStr.toDoubleOrNull() ?: 0.0
        if (valid && !InputValidator.isAdvanceValid(total, advance)) {
            binding.tilAdvanceAmount.error = "Advance cannot exceed total amount"
            valid = false
        }

        if (deliveryDateMillis < orderDateMillis) {
            showSnackbar("Expected delivery date cannot be before order date.")
            valid = false
        }

        if (!valid) return

        val meas = selectedMeasurement
        val snap = meas?.let { it.fields + it.customFields }
            ?: editingOrder?.measurementSnapshot.orEmpty()
        val summary = meas?.toSummaryString()
            ?: editingOrder?.measurementsSummary.orEmpty()
        val unit = meas?.unit ?: (editingOrder?.measurementUnit ?: BodyMeasurement.UNIT_INCHES)

        val colorPref = binding.etColorPreference.text?.toString()?.trim().orEmpty()
        val combinedGarmentTitle = if (orderItems.isNotEmpty()) {
            val allNames = (listOf(garmentName) + orderItems.map { "${it.quantity}x ${it.garmentType}" })
            allNames.joinToString(", ")
        } else {
            garmentName
        }

        val base = editingOrder ?: TailoringOrder()
        val order = base.copy(
            customerId = customer?.customerId ?: base.customerId,
            customerName = customer?.fullName ?: base.customerName,
            customerPhone = customer?.phone ?: base.customerPhone,
            customerEmail = customer?.email ?: base.customerEmail,
            garmentType = combinedGarmentTitle,
            items = orderItems.toList(),
            fabricDetails = fabric,
            colorPreference = colorPref,
            designRequirements = design,
            designRefIds = attachedDesignIds.toList(),
            designRefSummary = attachedDesignSummary,
            measurementId = meas?.measurementId ?: base.measurementId,
            measurementsSummary = summary,
            measurementSnapshot = snap,
            measurementUnit = unit,
            specialInstructions = instructions,
            deliveryAddress = address,
            orderDate = orderDateMillis,
            trialDate = trialDateMillis,
            expectedDeliveryDate = deliveryDateMillis,
            totalAmount = total,
            advanceAmount = advance,
            remainingAmount = InputValidator.calculateRemainingBalance(total, advance)
        )

        showLoading("Saving order…")
        lifecycleScope.launch {
            val isNewOrder = editingOrder == null
            val res = orderRepository.saveOrder(order)
            res.onSuccess { savedOrder ->
                if (isNewOrder) {
                    studioRepository.saveWorkTask(
                        WorkTask(
                            orderId = savedOrder.orderId,
                            customerId = savedOrder.customerId,
                            customerName = savedOrder.customerName,
                            garmentType = savedOrder.garmentType,
                            stage = "Cutting",
                            priority = "Medium",
                            dueDate = savedOrder.expectedDeliveryDate,
                            status = "Pending",
                            notes = savedOrder.specialInstructions
                        )
                    )
                    studioRepository.recordNotification(
                        title = "New Order: ${savedOrder.customerName}",
                        message = "${savedOrder.garmentType} • Due ${FormatUtils.formatDate(savedOrder.expectedDeliveryDate)}",
                        type = "NEW_ORDER",
                        referenceId = "order_${savedOrder.orderId}"
                    )
                }
                hideLoading()
                showToast("Order saved")
                finish()
            }.onFailure { err ->
                hideLoading()
                showSnackbar(err.localizedMessage ?: "Failed to save order.")
            }
        }
    }

    private fun showQuickAddCustomerDialog() {
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 24, 48, 12)
        }
        val etName = EditText(this).apply { hint = "Customer Full Name *" }
        val etPhone = EditText(this).apply {
            hint = "Phone Number (10 digits) *"
            inputType = android.text.InputType.TYPE_CLASS_PHONE
        }
        val etAddress = EditText(this).apply { hint = "Address *" }
        layout.addView(etName)
        layout.addView(etPhone)
        layout.addView(etAddress)

        AlertDialog.Builder(this)
            .setTitle("Add New Customer")
            .setView(layout)
            .setPositiveButton("Save") { _, _ ->
                val n = etName.text.toString().trim()
                val p = etPhone.text.toString().trim()
                val a = etAddress.text.toString().trim()
                if (n.isEmpty() || !InputValidator.isValidPhone(p) || a.isEmpty()) {
                    showSnackbar("Enter valid name, 10-digit phone, and address.")
                    return@setPositiveButton
                }
                lifecycleScope.launch {
                    val res = customerRepository.saveCustomer(
                        Customer(fullName = n, phone = InputValidator.normalizePhone(p), address = a)
                    )
                    res.onSuccess { created ->
                        customers = listOf(created) + customers
                        val labels = customers.map { "${it.fullName} (${it.phone})" }
                        binding.actvCustomer.setAdapter(
                            ArrayAdapter(this@CreateOrderActivity, android.R.layout.simple_dropdown_item_1line, labels)
                        )
                        selectedCustomer = created
                        binding.actvCustomer.setText("${created.fullName} (${created.phone})", false)
                        binding.etDeliveryAddress.setText(created.address)
                        showSnackbar("Customer added & selected!")
                    }.onFailure { err ->
                        showSnackbar(err.localizedMessage ?: "Failed to add customer.")
                    }
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun showAddGarmentItemDialog() {
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 24, 48, 12)
        }
        val etGarment = EditText(this).apply { hint = "Garment Name (e.g., Blouse, Kurti, Trousers) *" }
        val etQty = EditText(this).apply {
            hint = "Quantity"
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
            setText("1")
        }
        val etPrice = EditText(this).apply {
            hint = "Price (₹) *"
            inputType = android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL
        }
        layout.addView(etGarment)
        layout.addView(etQty)
        layout.addView(etPrice)

        AlertDialog.Builder(this)
            .setTitle("Add Garment to Order")
            .setView(layout)
            .setPositiveButton("Add") { _, _ ->
                val g = etGarment.text.toString().trim()
                val q = etQty.text.toString().trim().toIntOrNull()?.coerceAtLeast(1) ?: 1
                val p = etPrice.text.toString().trim().toDoubleOrNull() ?: 0.0
                if (g.isEmpty()) {
                    showSnackbar("Enter a garment name.")
                    return@setPositiveButton
                }
                orderItems.add(
                    OrderItem(
                        itemId = "item_${orderItems.size + 1}",
                        garmentType = g,
                        quantity = q,
                        price = p
                    )
                )
                renderOrderItemsSummary()
                val currentTotal = binding.etTotalAmount.text?.toString()?.toDoubleOrNull() ?: 0.0
                if (p > 0.0) {
                    binding.etTotalAmount.setText(FormatUtils.formatDecimal(currentTotal + p * q))
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun renderOrderItemsSummary() {
        if (orderItems.isEmpty()) {
            binding.tvAddedGarmentsSummary.visibility = View.GONE
            return
        }
        binding.tvAddedGarmentsSummary.visibility = View.VISIBLE
        binding.tvAddedGarmentsSummary.text = "Extra Garments:\n" + orderItems.joinToString("\n") {
            "• ${it.quantity}x ${it.garmentType} (${FormatUtils.formatCurrency(it.price)})"
        }
    }

    private fun showAttachDesignDialog() {
        if (studioDesigns.isEmpty()) {
            showSnackbar("No saved designs in Design Library yet.")
            return
        }
        val titles = studioDesigns.map { "${it.title} (${it.category})" }.toTypedArray()
        val checked = studioDesigns.map { it.designId in attachedDesignIds }.toBooleanArray()
        AlertDialog.Builder(this)
            .setTitle("Attach Design References")
            .setMultiChoiceItems(titles, checked) { _, idx, isChecked ->
                checked[idx] = isChecked
            }
            .setPositiveButton("Attach") { _, _ ->
                attachedDesignIds.clear()
                val names = mutableListOf<String>()
                studioDesigns.forEachIndexed { idx, ref ->
                    if (checked[idx]) {
                        attachedDesignIds.add(ref.designId)
                        names.add(ref.title)
                    }
                }
                attachedDesignSummary = names.joinToString(", ")
                if (attachedDesignSummary.isNotBlank()) {
                    binding.tvAttachedDesigns.visibility = View.VISIBLE
                    binding.tvAttachedDesigns.text = "Attached Designs: $attachedDesignSummary"
                } else {
                    binding.tvAttachedDesigns.visibility = View.GONE
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    companion object {
        const val EXTRA_CUSTOMER_ID = "extra_customer_id"
        const val EXTRA_ORDER_ID = "extra_order_id"
    }
}
