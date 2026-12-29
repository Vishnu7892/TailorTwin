package com.tailortwins.viste.ui.order

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RatingBar
import androidx.appcompat.app.AlertDialog
import androidx.lifecycle.lifecycleScope
import com.google.firebase.firestore.ListenerRegistration
import com.tailortwins.viste.data.repository.AuthRepository
import com.tailortwins.viste.data.repository.MarketplaceRepository
import com.tailortwins.viste.data.repository.OrderRepository
import com.tailortwins.viste.databinding.ActivityOrderDetailBinding
import com.tailortwins.viste.databinding.DialogRecordPaymentBinding
import com.tailortwins.viste.model.ComplaintRecord
import com.tailortwins.viste.model.DeliveryStatus
import com.tailortwins.viste.model.OrderStatus
import com.tailortwins.viste.model.PaymentRecord
import com.tailortwins.viste.model.TailorReview
import com.tailortwins.viste.model.TailoringOrder
import com.tailortwins.viste.ui.common.BaseActivity
import com.tailortwins.viste.ui.common.PdfViewerActivity
import com.tailortwins.viste.ui.customer.CustomerDetailActivity
import com.tailortwins.viste.ui.marketplace.OrderChatActivity
import com.tailortwins.viste.ui.marketplace.PaymentCheckoutActivity
import com.tailortwins.viste.ui.pattern.PatternStudioActivity
import com.tailortwins.viste.util.BillPdfGenerator
import com.tailortwins.viste.util.FormatUtils
import com.tailortwins.viste.util.InputValidator
import com.tailortwins.viste.util.PdfDocumentHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class OrderDetailActivity : BaseActivity() {

    private lateinit var binding: ActivityOrderDetailBinding
    private lateinit var orderRepository: OrderRepository
    private lateinit var marketplaceRepository: MarketplaceRepository
    private var orderId: String = ""
    private var currentOrder: TailoringOrder? = null
    private var loadedPayments: List<PaymentRecord> = emptyList()
    private var customerMode: Boolean = false
    private var orderListener: ListenerRegistration? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityOrderDetailBinding.inflate(layoutInflater)
        setContentView(binding.root)

        orderId = intent.getStringExtra(EXTRA_ORDER_ID).orEmpty()
        customerMode = intent.getBooleanExtra(EXTRA_CUSTOMER_MODE, false)
        if (orderId.isBlank()) {
            showToast("Invalid order ID")
            finish()
            return
        }

        orderRepository = OrderRepository(this)
        marketplaceRepository = MarketplaceRepository(this)
        binding.toolbar.setNavigationOnClickListener { finish() }

        if (customerMode) {
            binding.toolbar.title = "Order Status & Bill"
            binding.cardTrackingUpdate.visibility = View.GONE
            binding.btnRecordPayment.visibility = View.GONE
            binding.layoutTailorActions.visibility = View.GONE
            binding.btnViewCustomer.visibility = View.GONE
            binding.layoutTailorAcceptReject.visibility = View.GONE
            binding.layoutTailorVerifyMeas.visibility = View.GONE
            binding.btnCustomerPayOnline.visibility = View.VISIBLE
            binding.btnReportComplaint.visibility = View.VISIBLE
        } else {
            binding.layoutTailorVerifyMeas.visibility = View.VISIBLE
        }

        binding.actvOrderStatus.setAdapter(
            ArrayAdapter(this, android.R.layout.simple_dropdown_item_1line, OrderStatus.allLabels())
        )
        binding.actvDeliveryStatus.setAdapter(
            ArrayAdapter(this, android.R.layout.simple_dropdown_item_1line, DeliveryStatus.allLabels())
        )

        binding.btnUpdateTracking.setOnClickListener { updateTracking() }
        binding.btnReportDelay.setOnClickListener { showReportDelayDialog() }
        binding.btnOpenOrderTracking.setOnClickListener {
            startActivity(
                Intent(this, OrderTrackingActivity::class.java)
                    .putExtra(OrderTrackingActivity.EXTRA_ORDER_ID, orderId)
            )
        }
        binding.btnOpenDeliveryMap.setOnClickListener { openDeliveryLocationInMaps() }
        binding.btnEditDeliveryLocation.setOnClickListener { showEditDeliveryLocationDialog() }
        binding.btnRecordPayment.setOnClickListener { showRecordPaymentDialog() }
        binding.btnEditOrder.setOnClickListener {
            startActivity(
                Intent(this, CreateOrderActivity::class.java)
                    .putExtra(CreateOrderActivity.EXTRA_ORDER_ID, orderId)
            )
        }
        binding.btnDeleteOrder.setOnClickListener { confirmDeleteOrder() }
        binding.btnOpenPatternStudio.setOnClickListener {
            val order = currentOrder ?: return@setOnClickListener
            startActivity(
                Intent(this, PatternStudioActivity::class.java)
                    .putExtra(PatternStudioActivity.EXTRA_ORDER, order)
            )
        }
        binding.btnDownloadBillPdf.setOnClickListener {
            downloadAndOpenBillPdf()
        }
        binding.btnMeasurementPdf.setOnClickListener { downloadMeasurementReportPdf() }
        binding.btnFinalInvoicePdf.setOnClickListener { downloadFinalInvoicePdf() }
        binding.btnDownloadPhotos.setOnClickListener { downloadOrderPhotos() }
        binding.btnDownloadAllDocs.setOnClickListener { downloadAllOrderBundle() }
        binding.btnOrderChat.setOnClickListener {
            startActivity(
                Intent(this, OrderChatActivity::class.java)
                    .putExtra(OrderChatActivity.EXTRA_ORDER_ID, orderId)
            )
        }
        binding.btnAcceptOrder.setOnClickListener { respondMarketplaceOrder(accept = true) }
        binding.btnDeclineOrder.setOnClickListener { respondMarketplaceOrder(accept = false) }
        binding.btnVerifyMeasurements.setOnClickListener { verifyMeasurementsDialog(verified = true) }
        binding.btnRequestMeasCorrection.setOnClickListener { verifyMeasurementsDialog(verified = false) }
        binding.btnCustomerPayOnline.setOnClickListener {
            startActivity(
                Intent(this, PaymentCheckoutActivity::class.java)
                    .putExtra(PaymentCheckoutActivity.EXTRA_ORDER_ID, orderId)
            )
        }
        binding.btnRateReviewTailor.setOnClickListener { showReviewDialog() }
        binding.btnReportComplaint.setOnClickListener { showComplaintDialog() }
        binding.btnViewCustomer.setOnClickListener {
            val order = currentOrder ?: return@setOnClickListener
            if (order.customerId.isNotBlank()) {
                startActivity(
                    Intent(this, CustomerDetailActivity::class.java)
                        .putExtra(CustomerDetailActivity.EXTRA_CUSTOMER_ID, order.customerId)
                )
            } else {
                showSnackbar("No customer profile linked to this order.")
            }
        }
        binding.btnShareOrderDetails.setOnClickListener {
            val order = currentOrder ?: return@setOnClickListener
            val shareText = buildString {
                append("TailorTwin Order #${order.orderId}\n")
                append("Customer: ${order.customerName}\n")
                append("Garment: ${order.garmentType}\n")
                append("Status: ${order.status} (${order.deliveryStatus})\n")
                append("Expected Delivery: ${FormatUtils.formatDate(order.expectedDeliveryDate)}\n")
                append("Total: ${FormatUtils.formatCurrency(order.totalAmount)} | Balance: ${FormatUtils.formatCurrency(order.remainingAmount)}")
            }
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, "TailorTwin Order #${order.orderId}")
                putExtra(Intent.EXTRA_TEXT, shareText)
            }
            startActivity(Intent.createChooser(intent, "Share Order Details"))
        }
    }

    override fun onStart() {
        super.onStart()
        orderListener?.remove()
        orderListener = orderRepository.observeOrderById(
            orderId = orderId,
            onChanged = { liveOrder ->
                currentOrder = liveOrder
                bindOrder(liveOrder)
                loadPayments()
            },
            onError = { /* handled via loadOrder */ }
        )
    }

    override fun onStop() {
        super.onStop()
        orderListener?.remove()
        orderListener = null
    }

    override fun onResume() {
        super.onResume()
        loadOrder()
    }

    private fun loadOrder() {
        lifecycleScope.launch {
            val res = orderRepository.getOrderById(orderId)
            res.onSuccess { order ->
                currentOrder = order
                bindOrder(order)
                loadPayments()
            }.onFailure { err ->
                showSnackbar(err.localizedMessage ?: "Failed to load order.")
            }
        }
    }

    private fun bindOrder(order: TailoringOrder) {
        binding.tvGarmentTitle.text = order.garmentType
        binding.tvOrderId.text = "Order #${order.orderId}"
        styleStatusBadge(binding.tvStatusBadge, order.status)

        val phoneSuffix = if (order.customerPhone.isNotBlank()) " (${order.customerPhone})" else ""
        binding.tvCustomerInfo.text = "Customer: ${order.customerName}$phoneSuffix"
        val trialPart = if (order.trialDate > 0L) " • Trial: ${FormatUtils.formatDate(order.trialDate)}" else ""
        binding.tvDatesInfo.text =
            "Ordered: ${FormatUtils.formatDate(order.orderDate)}$trialPart • Expected Delivery: ${FormatUtils.formatDate(order.expectedDeliveryDate)}"

        val details = buildString {
            if (order.shopName.isNotBlank() || order.tailorName.isNotBlank()) {
                val acceptedTime = if (order.acceptedAt > 0L) " • Accepted: ${FormatUtils.formatDate(order.acceptedAt)}" else ""
                val contactPart = if (order.tailorContact.isNotBlank()) " • Contact: ${order.tailorContact}" else ""
                append("Assigned Tailor: ${order.shopName.ifBlank { order.tailorName }} (${order.tailorName})$contactPart$acceptedTime\n")
            } else {
                append("Marketplace Status: OPEN (Waiting for a registered tailor to accept)\n")
            }
            append("Fabric (${order.fabricSupplyMode}): ${order.fabricDetails.ifBlank { order.fabricName.ifBlank { "-" } }}")
            if (order.colorPreference.isNotBlank()) {
                append("\nColour: ${order.colorPreference}")
            }
            if (order.neckDesign.isNotBlank() || order.collarDesign.isNotBlank() || order.sleeveStyle.isNotBlank()) {
                append("\nStyle: ${order.neckDesign} • ${order.collarDesign} • ${order.sleeveStyle} • ${order.fittingStyle}")
            }
            if (order.items.isNotEmpty()) {
                append("\nAdditional Items: " + order.items.joinToString(", ") { "${it.quantity}x ${it.garmentType}" })
            }
            if (order.designRequirements.isNotBlank()) {
                append("\nDesign: ${order.designRequirements}")
            }
            if (order.designRefSummary.isNotBlank()) {
                append("\nDesign Refs: ${order.designRefSummary}")
            }
            if (order.specialInstructions.isNotBlank()) {
                append("\nInstructions: ${order.specialInstructions}")
            }
        }
        binding.tvFabricDesign.text = details
        binding.tvOrderProgressLabel.text = "Order Progress: ${order.status}  •  Measurements: ${order.measurementVerifiedStatus}"
        binding.progressOrderTracker.progress = when (OrderStatus.fromLabel(order.status)) {
            OrderStatus.OPEN,
            OrderStatus.PENDING -> 10
            OrderStatus.ACCEPTED,
            OrderStatus.CONFIRMED -> 24
            OrderStatus.MEASUREMENT_CONFIRMED,
            OrderStatus.MEASUREMENTS_PENDING -> 38
            OrderStatus.FABRIC_PENDING -> 45
            OrderStatus.CUTTING -> 52
            OrderStatus.STITCHING,
            OrderStatus.IN_PROGRESS -> 66
            OrderStatus.TRIAL_PENDING -> 74
            OrderStatus.ALTERATION -> 78
            OrderStatus.READY -> 82
            OrderStatus.OUT_FOR_DELIVERY,
            OrderStatus.DISPATCHED -> 92
            OrderStatus.DELIVERED,
            OrderStatus.COMPLETED -> 100
            OrderStatus.CANCELLED -> 0
        }
        val historyText = if (order.statusHistory.isEmpty()) {
            "Status History: Created as ${order.status} on ${FormatUtils.formatDate(order.createdAt)}"
        } else {
            "Status History:\n" + order.statusHistory.joinToString("\n") { h ->
                val fromPart = if (h.previousStatus.isNotBlank()) "${h.previousStatus} → " else ""
                val notePart = if (h.notes.isNotBlank()) " (${h.notes})" else ""
                "• $fromPart${h.newStatus} • ${FormatUtils.formatDate(h.timestamp)}$notePart"
            }
        }
        binding.tvOrderStatusHistory.text = historyText

        val currentUid = com.tailortwins.viste.util.FirebaseProvider.authOrNull(this)?.currentUser?.uid.orEmpty()
        val assignedTailor = order.assignedTailorId.ifBlank { order.tailorId }.ifBlank { order.selectedTailorId }
        val isOpenOrder = order.status.equals(OrderStatus.OPEN.label, true) ||
            order.acceptStatus.equals("OPEN", true) ||
            order.acceptStatus.equals("Pending Review", true)

        if (!customerMode) {
            val isMyAssignedOrder = assignedTailor.isNotBlank() && assignedTailor == currentUid
            binding.layoutTailorAcceptReject.visibility =
                if (isOpenOrder && (assignedTailor.isBlank() || assignedTailor == currentUid)) View.VISIBLE else View.GONE
            binding.btnAcceptOrder.text = if (order.assignedTailorId.isBlank() && order.tailorId.isBlank()) "TAKE ORDER" else "Accept Order"
            binding.cardTrackingUpdate.visibility = if (isMyAssignedOrder) View.VISIBLE else View.GONE
            binding.layoutTailorVerifyMeas.visibility = if (isMyAssignedOrder) View.VISIBLE else View.GONE
        } else {
            val canReview = OrderStatus.fromLabel(order.status).isCompletedForReview() && !order.reviewSubmitted
            binding.btnRateReviewTailor.visibility = if (canReview) View.VISIBLE else View.GONE
            binding.btnCustomerPayOnline.visibility = if (order.remainingAmount > 0.0) View.VISIBLE else View.GONE
            val currentEnum = OrderStatus.fromLabel(order.status)
            val preDispatch = currentEnum !in setOf(
                OrderStatus.OUT_FOR_DELIVERY,
                OrderStatus.DISPATCHED,
                OrderStatus.DELIVERED,
                OrderStatus.COMPLETED,
                OrderStatus.CANCELLED
            )
            binding.btnEditDeliveryLocation.visibility = if (preDispatch) View.VISIBLE else View.GONE
        }
        binding.tvMeasurementsSummary.text =
            order.measurementsSummary.ifBlank { "No measurement snapshot attached." }

        binding.tvDeliveryAddress.text =
            "Delivery Address: ${order.deliveryAddress.ifBlank { "Studio Pickup / Not Specified" }}"
        binding.actvOrderStatus.setText(order.status, false)
        binding.actvDeliveryStatus.setText(order.deliveryStatus, false)
        binding.etDeliveryNotes.setText(order.deliveryNotes)

        binding.tvPaymentSummary.text =
            "Total: ${FormatUtils.formatCurrency(order.totalAmount)}  |  Paid: ${FormatUtils.formatCurrency(order.advanceAmount)}\nRemaining Balance: ${FormatUtils.formatCurrency(order.remainingAmount)}"
    }

    private fun loadPayments() {
        lifecycleScope.launch {
            orderRepository.getPaymentsForOrder(orderId).onSuccess { list ->
                loadedPayments = list
                if (list.isEmpty()) {
                    binding.tvPaymentHistory.text = "No individual payment records yet."
                } else {
                    binding.tvPaymentHistory.text = list.joinToString("\n") { pay ->
                        "• ${FormatUtils.formatCurrency(pay.amount)} via ${pay.paymentMethod} (${FormatUtils.formatDate(pay.paymentDate)})"
                    }
                }
            }
        }
    }

    private fun updateTracking() {
        val status = binding.actvOrderStatus.text?.toString()?.trim().orEmpty()
        val delivery = binding.actvDeliveryStatus.text?.toString()?.trim().orEmpty()
        val notes = binding.etDeliveryNotes.text?.toString()?.trim().orEmpty()

        val finalDelivery = if (status.equals(OrderStatus.DELIVERED.label, true) &&
            !delivery.equals(DeliveryStatus.DELIVERED.label, true)
        ) {
            DeliveryStatus.DELIVERED.label
        } else if (status.equals(OrderStatus.CANCELLED.label, true)) {
            DeliveryStatus.CANCELLED.label
        } else {
            delivery
        }

        showLoading("Updating order status…")
        lifecycleScope.launch {
            val res = orderRepository.updateOrderStatusAndDelivery(
                orderId = orderId,
                newStatus = status,
                newDeliveryStatus = finalDelivery,
                deliveryNotes = notes
            )
            hideLoading()
            res.onSuccess { updated ->
                currentOrder = updated
                bindOrder(updated)
                showSnackbar("Order status and delivery tracking updated.")
            }.onFailure { err ->
                showSnackbar(err.localizedMessage ?: "Failed to update order.")
            }
        }
    }

    private fun showReportDelayDialog() {
        val ord = currentOrder ?: return
        var revisedMillis = ord.expectedDeliveryDate + 2L * 24 * 60 * 60 * 1000
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(44, 24, 44, 12)
        }
        val etReason = EditText(this).apply { hint = "Reason for delay (e.g. fabric / embroidery work)" }
        val btnPickDate = com.google.android.material.button.MaterialButton(this).apply {
            text = "Revised Date: ${FormatUtils.formatDate(revisedMillis)} (Tap to change)"
            setOnClickListener {
                val picker = com.google.android.material.datepicker.MaterialDatePicker.Builder.datePicker()
                    .setTitleText("Select Revised Delivery Date")
                    .setSelection(revisedMillis)
                    .build()
                picker.addOnPositiveButtonClickListener { m ->
                    revisedMillis = m
                    text = "Revised Date: ${FormatUtils.formatDate(m)}"
                }
                picker.show(supportFragmentManager, "delay_date")
            }
        }
        layout.addView(etReason)
        layout.addView(btnPickDate)

        AlertDialog.Builder(this)
            .setTitle("Report Delivery Delay")
            .setMessage("Previous date: ${FormatUtils.formatDate(ord.expectedDeliveryDate)}")
            .setView(layout)
            .setPositiveButton("Submit Delay Update") { _, _ ->
                lifecycleScope.launch {
                    val res = orderRepository.reportOrderDelay(ord.orderId, revisedMillis, etReason.text.toString())
                    res.onSuccess {
                        showSnackbar("Delay recorded & customer notified with revised date.")
                        loadOrder()
                    }.onFailure { err ->
                        showSnackbar(err.localizedMessage ?: "Failed to record delay.")
                    }
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun openDeliveryLocationInMaps() {
        val ord = currentOrder ?: return
        if (ord.deliveryAddress.isBlank() && ord.deliveryLat == 0.0) {
            showSnackbar("No delivery location saved for this order.")
            return
        }
        val uri = if (ord.deliveryLat != 0.0 && ord.deliveryLng != 0.0) {
            android.net.Uri.parse("geo:${ord.deliveryLat},${ord.deliveryLng}?q=${ord.deliveryLat},${ord.deliveryLng}(${android.net.Uri.encode(ord.deliveryAddress)})")
        } else {
            android.net.Uri.parse("geo:0,0?q=${android.net.Uri.encode(ord.deliveryAddress)}")
        }
        val mapIntent = Intent(Intent.ACTION_VIEW, uri).apply { setPackage("com.google.android.apps.maps") }
        if (mapIntent.resolveActivity(packageManager) != null) {
            startActivity(mapIntent)
        } else {
            val webUrl = if (ord.deliveryLat != 0.0 && ord.deliveryLng != 0.0) {
                "https://maps.google.com/?q=${ord.deliveryLat},${ord.deliveryLng}"
            } else {
                "https://maps.google.com/?q=${android.net.Uri.encode(ord.deliveryAddress)}"
            }
            startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(webUrl)))
        }
    }

    private fun showEditDeliveryLocationDialog() {
        val ord = currentOrder ?: return
        val etAddress = EditText(this).apply {
            hint = "Updated full delivery address"
            setText(ord.deliveryAddress)
        }
        AlertDialog.Builder(this)
            .setTitle("Update Delivery Location")
            .setMessage("You can update your delivery address before the order is dispatched.")
            .setView(etAddress)
            .setPositiveButton("Save Location") { _, _ ->
                val newAddress = etAddress.text?.toString()?.trim().orEmpty()
                if (newAddress.length < 5) {
                    showSnackbar("Please enter a complete delivery address.")
                    return@setPositiveButton
                }
                showLoading("Updating delivery location…")
                lifecycleScope.launch {
                    val coords = withContext(Dispatchers.IO) {
                        try {
                            @Suppress("DEPRECATION")
                            val matches = android.location.Geocoder(
                                this@OrderDetailActivity,
                                java.util.Locale.getDefault()
                            ).getFromLocationName(newAddress, 1)
                            val first = matches?.firstOrNull()
                            if (first != null) Pair(first.latitude, first.longitude) else Pair(ord.deliveryLat, ord.deliveryLng)
                        } catch (_: Exception) {
                            Pair(ord.deliveryLat, ord.deliveryLng)
                        }
                    }
                    val res = orderRepository.updateDeliveryLocation(
                        orderId = ord.orderId,
                        address = newAddress,
                        lat = coords.first,
                        lng = coords.second
                    )
                    hideLoading()
                    res.onSuccess { updated ->
                        currentOrder = updated
                        bindOrder(updated)
                        showSnackbar("Delivery location updated.")
                    }.onFailure { err ->
                        showSnackbar(err.localizedMessage ?: "Failed to update location.")
                    }
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showRecordPaymentDialog() {
        val order = currentOrder ?: return
        if (order.remainingAmount <= 0.0) {
            showSnackbar("This order is already paid in full.")
            return
        }

        val dialogBinding = DialogRecordPaymentBinding.inflate(layoutInflater)
        val methods = listOf("Cash", "UPI", "Google Pay", "PhonePe", "Paytm", "Other")
        dialogBinding.actvPayMethod.setAdapter(
            ArrayAdapter(this, android.R.layout.simple_dropdown_item_1line, methods)
        )
        dialogBinding.actvPayMethod.setText("UPI", false)
        dialogBinding.etPayAmount.setText(FormatUtils.formatDecimal(order.remainingAmount))

        val dialog = AlertDialog.Builder(this)
            .setView(dialogBinding.root)
            .create()

        dialogBinding.btnCancelPay.setOnClickListener { dialog.dismiss() }
        dialogBinding.btnConfirmPay.setOnClickListener {
            val amountStr = dialogBinding.etPayAmount.text?.toString()?.trim().orEmpty()
            val amount = amountStr.toDoubleOrNull()
            if (!InputValidator.isPositiveNumber(amountStr) || amount == null) {
                dialogBinding.tilPayAmount.error = "Enter a valid positive amount"
                return@setOnClickListener
            }
            if (amount > order.remainingAmount + 0.01) {
                dialogBinding.tilPayAmount.error =
                    "Amount exceeds remaining balance (${FormatUtils.formatCurrency(order.remainingAmount)})"
                return@setOnClickListener
            }
            dialogBinding.tilPayAmount.error = null
            val method = dialogBinding.actvPayMethod.text?.toString()?.trim().orEmpty().ifBlank { "Cash" }
            val notes = dialogBinding.etPayNotes.text?.toString()?.trim().orEmpty()
            dialog.dismiss()

            showLoading("Recording payment…")
            lifecycleScope.launch {
                val res = orderRepository.recordPayment(orderId, amount, method, notes)
                hideLoading()
                res.onSuccess { updated ->
                    currentOrder = updated
                    bindOrder(updated)
                    loadPayments()
                    showSnackbar("Payment recorded.")
                }.onFailure { err ->
                    showSnackbar(err.localizedMessage ?: "Failed to record payment.")
                }
            }
        }
        dialog.show()
    }

    private fun confirmDeleteOrder() {
        AlertDialog.Builder(this)
            .setTitle("Delete Order")
            .setMessage("Are you sure you want to permanently delete this order?")
            .setPositiveButton("Delete") { _, _ ->
                showLoading("Deleting order…")
                lifecycleScope.launch {
                    val res = orderRepository.deleteOrder(orderId)
                    hideLoading()
                    res.onSuccess {
                        showToast("Order deleted")
                        finish()
                    }.onFailure { err ->
                        showSnackbar(err.localizedMessage ?: "Failed to delete order.")
                    }
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun downloadAndOpenBillPdf() {
        val order = currentOrder ?: return
        showLoading("Generating bill PDF…")
        lifecycleScope.launch {
            val saved = withContext(Dispatchers.IO) {
                val pdfFile = BillPdfGenerator.generateOrderBillPdf(
                    context = this@OrderDetailActivity,
                    order = order,
                    payments = loadedPayments
                )
                PdfDocumentHelper.savePdfToDownloads(
                    context = this@OrderDetailActivity,
                    sourceFile = pdfFile,
                    displayFileName = pdfFile.name
                )
            }
            hideLoading()
            showSnackbar("Bill PDF downloaded to ${saved.publicDisplayPath}")
            startActivity(
                PdfViewerActivity.createIntent(
                    context = this@OrderDetailActivity,
                    internalFile = saved.internalFile,
                    publicDisplayPath = saved.publicDisplayPath,
                    title = "Order Bill #${order.orderId.take(8).uppercase()}"
                )
            )
        }
    }

    private fun downloadMeasurementReportPdf() {
        val order = currentOrder ?: return
        showLoading("Generating Measurement Report PDF…")
        lifecycleScope.launch {
            val saved = withContext(Dispatchers.IO) {
                val file = BillPdfGenerator.generateMeasurementReportPdf(this@OrderDetailActivity, order)
                PdfDocumentHelper.savePdfToDownloads(this@OrderDetailActivity, file, file.name)
            }
            hideLoading()
            startActivity(
                PdfViewerActivity.createIntent(
                    this@OrderDetailActivity, saved.internalFile, saved.publicDisplayPath, "Measurement Report PDF"
                )
            )
        }
    }

    private fun downloadFinalInvoicePdf() {
        val order = currentOrder ?: return
        showLoading("Generating Final Invoice PDF…")
        lifecycleScope.launch {
            val saved = withContext(Dispatchers.IO) {
                val file = BillPdfGenerator.generateFinalInvoicePdf(this@OrderDetailActivity, order, loadedPayments)
                PdfDocumentHelper.savePdfToDownloads(this@OrderDetailActivity, file, file.name)
            }
            hideLoading()
            startActivity(
                PdfViewerActivity.createIntent(
                    this@OrderDetailActivity, saved.internalFile, saved.publicDisplayPath, "Final Invoice PDF"
                )
            )
        }
    }

    private fun respondMarketplaceOrder(accept: Boolean) {
        if (accept) {
            showLoading("Accepting order…")
            lifecycleScope.launch {
                val res = marketplaceRepository.respondToMarketplaceOrder(orderId, true)
                hideLoading()
                res.onSuccess {
                    currentOrder = it
                    bindOrder(it)
                    showSnackbar("Order accepted! Move to Measurement Verification.")
                }.onFailure { err ->
                    showSnackbar(err.localizedMessage ?: "Failed to accept order.")
                }
            }
        } else {
            val et = EditText(this).apply { hint = "Reason for declining (optional)" }
            AlertDialog.Builder(this)
                .setTitle("Decline Order")
                .setView(et)
                .setPositiveButton("Decline Order") { _, _ ->
                    lifecycleScope.launch {
                        val res = marketplaceRepository.respondToMarketplaceOrder(
                            orderId, false, et.text.toString().trim()
                        )
                        res.onSuccess {
                            currentOrder = it
                            bindOrder(it)
                            showSnackbar("Order declined.")
                        }.onFailure { err ->
                            showSnackbar(err.localizedMessage ?: "Unable to decline order.")
                        }
                    }
                }
                .setNegativeButton("Cancel", null)
                .show()
        }
    }

    private fun verifyMeasurementsDialog(verified: Boolean) {
        val order = currentOrder ?: return
        if (verified) {
            val container = android.widget.ScrollView(this)
            val inner = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(44, 24, 44, 16)
            }
            val inputs = linkedMapOf<String, EditText>()
            order.measurementSnapshot.forEach { (key, curVal) ->
                val aiVal = order.measurementAiSnapshot[key]
                val errRange = order.measurementErrorRanges[key]
                val labelHint = buildString {
                    append("$key (${order.measurementUnit})")
                    if (aiVal != null) append(" [AI: ${FormatUtils.formatDecimal(aiVal)}")
                    if (errRange != null && errRange > 0) append(" ±${FormatUtils.formatDecimal(errRange)}cm")
                    if (aiVal != null) append("]")
                }
                val et = EditText(this).apply {
                    hint = labelHint
                    setText(FormatUtils.formatDecimal(curVal))
                    inputType = android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL
                }
                inner.addView(android.widget.TextView(this).apply {
                    text = labelHint
                    textSize = 12f
                })
                inner.addView(et)
                inputs[key] = et
            }
            val etNote = EditText(this).apply { hint = "Tailor tape verification notes (optional)" }
            inner.addView(etNote)
            container.addView(inner)

            AlertDialog.Builder(this)
                .setTitle("Verify / Tape-Correct Measurements")
                .setView(container)
                .setPositiveButton("Approve & Confirm") { _, _ ->
                    val corrected = linkedMapOf<String, Double>()
                    inputs.forEach { (k, et) ->
                        et.text?.toString()?.trim()?.toDoubleOrNull()?.let { v ->
                            if (v > 0.0) corrected[k] = v
                        }
                    }
                    lifecycleScope.launch {
                        val res = marketplaceRepository.verifyAndCorrectOrderMeasurements(
                            orderId = order.orderId,
                            measurementId = order.measurementId,
                            correctedMeasurements = corrected,
                            verified = true,
                            feedback = etNote.text.toString().trim()
                        )
                        res.onSuccess {
                            showSnackbar("Measurements verified & status moved to MEASUREMENT CONFIRMED.")
                            loadOrder()
                        }.onFailure { err ->
                            showSnackbar(err.localizedMessage ?: "Failed to verify measurements.")
                        }
                    }
                }
                .setNegativeButton("Cancel", null)
                .show()
        } else {
            val et = EditText(this).apply { hint = "Which measurement needs correction or new Front/Side photos?" }
            AlertDialog.Builder(this)
                .setTitle("Request New Photos / Correction")
                .setView(et)
                .setPositiveButton("Send Request") { _, _ ->
                    lifecycleScope.launch {
                        marketplaceRepository.verifyOrderMeasurements(
                            order.orderId, order.measurementId, false, et.text.toString().trim()
                        )
                        loadOrder()
                        showSnackbar("Correction / photo recapture request sent to customer.")
                    }
                }
                .setNegativeButton("Cancel", null)
                .show()
        }
    }

    private fun downloadOrderPhotos() {
        val order = currentOrder ?: return
        val front = com.tailortwins.viste.util.ImageEncodingHelper.base64ToBitmap(order.frontPhotoBase64)
        val side = com.tailortwins.viste.util.ImageEncodingHelper.base64ToBitmap(order.sidePhotoBase64)
        if (front == null && side == null) {
            showSnackbar("No front/side body photos attached to this order.")
            return
        }
        showLoading("Saving body reference photos…")
        lifecycleScope.launch {
            val savedPaths = withContext(Dispatchers.IO) {
                val paths = mutableListOf<String>()
                front?.let {
                    paths.add(PdfDocumentHelper.saveBitmapToDownloads(this@OrderDetailActivity, it, "TailorTwin_${order.orderId.take(6)}_front.jpg"))
                }
                side?.let {
                    paths.add(PdfDocumentHelper.saveBitmapToDownloads(this@OrderDetailActivity, it, "TailorTwin_${order.orderId.take(6)}_side.jpg"))
                }
                paths
            }
            hideLoading()
            showSnackbar("Saved photos: ${savedPaths.joinToString(", ")}")
        }
    }

    private fun downloadAllOrderBundle() {
        val order = currentOrder ?: return
        showLoading("Saving PDFs & reference photos…")
        lifecycleScope.launch {
            val summary = withContext(Dispatchers.IO) {
                val measPdf = BillPdfGenerator.generateMeasurementReportPdf(this@OrderDetailActivity, order)
                val invPdf = BillPdfGenerator.generateFinalInvoicePdf(this@OrderDetailActivity, order, loadedPayments)
                val s1 = PdfDocumentHelper.savePdfToDownloads(this@OrderDetailActivity, measPdf, measPdf.name)
                val s2 = PdfDocumentHelper.savePdfToDownloads(this@OrderDetailActivity, invPdf, invPdf.name)
                var photoCount = 0
                com.tailortwins.viste.util.ImageEncodingHelper.base64ToBitmap(order.frontPhotoBase64)?.let {
                    PdfDocumentHelper.saveBitmapToDownloads(this@OrderDetailActivity, it, "TailorTwin_${order.orderId.take(6)}_front.jpg")
                    photoCount++
                }
                com.tailortwins.viste.util.ImageEncodingHelper.base64ToBitmap(order.sidePhotoBase64)?.let {
                    PdfDocumentHelper.saveBitmapToDownloads(this@OrderDetailActivity, it, "TailorTwin_${order.orderId.take(6)}_side.jpg")
                    photoCount++
                }
                Pair(s1, "Saved Measurement PDF, Final Invoice PDF ($s2.publicDisplayPath), and $photoCount photo(s) to ${s1.publicDisplayPath}")
            }
            hideLoading()
            showSnackbar(summary.second)
            startActivity(
                PdfViewerActivity.createIntent(
                    this@OrderDetailActivity,
                    summary.first.internalFile,
                    summary.first.publicDisplayPath,
                    "Measurement Report PDF"
                )
            )
        }
    }

    private fun showReviewDialog() {
        val order = currentOrder ?: return
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 24, 48, 12)
        }
        val ratingBar = RatingBar(this).apply {
            numStars = 5
            stepSize = 1f
            rating = 5f
        }
        val etComment = EditText(this).apply { hint = "Write your review about stitching & fit…" }
        layout.addView(ratingBar)
        layout.addView(etComment)

        AlertDialog.Builder(this)
            .setTitle("Rate & Review ${order.shopName.ifBlank { order.tailorName }}")
            .setView(layout)
            .setPositiveButton("Submit Review") { _, _ ->
                lifecycleScope.launch {
                    val res = marketplaceRepository.submitReview(
                        TailorReview(
                            orderId = order.orderId,
                            tailorId = order.selectedTailorId.ifBlank { order.tailorId },
                            customerName = order.customerName,
                            garmentType = order.garmentType,
                            rating = ratingBar.rating,
                            comment = etComment.text.toString().trim()
                        )
                    )
                    res.onSuccess {
                        showSnackbar("Thank you for your review!")
                        loadOrder()
                    }.onFailure { err ->
                        showSnackbar(err.localizedMessage ?: "Unable to submit review.")
                    }
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showComplaintDialog() {
        val order = currentOrder ?: return
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 24, 48, 12)
        }
        val etSubject = EditText(this).apply { hint = "Issue subject *" }
        val etDesc = EditText(this).apply { hint = "Describe the issue…" }
        layout.addView(etSubject)
        layout.addView(etDesc)

        AlertDialog.Builder(this)
            .setTitle("Report Issue / Complaint")
            .setView(layout)
            .setPositiveButton("Submit") { _, _ ->
                val subj = etSubject.text.toString().trim()
                if (subj.isEmpty()) return@setPositiveButton
                val p = AuthRepository(this).getCachedProfile()
                lifecycleScope.launch {
                    marketplaceRepository.submitComplaint(
                        ComplaintRecord(
                            reporterName = p?.fullName ?: order.customerName,
                            orderId = order.orderId,
                            targetTailorId = order.selectedTailorId.ifBlank { order.tailorId },
                            subject = subj,
                            description = etDesc.text.toString().trim()
                        )
                    )
                    showSnackbar("Complaint logged for Admin review.")
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    companion object {
        const val EXTRA_ORDER_ID = "extra_order_id"
        const val EXTRA_CUSTOMER_MODE = "extra_customer_mode"
    }
}
