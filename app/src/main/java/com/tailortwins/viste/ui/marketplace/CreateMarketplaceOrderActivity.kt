package com.tailortwins.viste.ui.marketplace

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.ArrayAdapter
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.google.android.material.datepicker.MaterialDatePicker
import com.tailortwins.viste.R
import com.tailortwins.viste.data.repository.AuthRepository
import com.tailortwins.viste.data.repository.MarketplaceRepository
import com.tailortwins.viste.data.repository.MeasurementRepository
import com.tailortwins.viste.databinding.ActivityCreateMarketplaceOrderBinding
import com.tailortwins.viste.model.BodyMeasurement
import com.tailortwins.viste.model.FabricCatalog
import com.tailortwins.viste.model.FabricCatalogItem
import com.tailortwins.viste.model.GarmentCatalog
import com.tailortwins.viste.model.GarmentCatalogItem
import com.tailortwins.viste.model.GarmentCustomizationOptions
import com.tailortwins.viste.model.TailorStudioProfile
import com.tailortwins.viste.model.TailoringOrder
import com.tailortwins.viste.ui.common.BaseActivity
import com.tailortwins.viste.ui.common.PdfViewerActivity
import com.tailortwins.viste.ui.measurement.CameraScanActivity
import com.tailortwins.viste.ui.measurement.MeasurementFormActivity
import com.tailortwins.viste.util.BillPdfGenerator
import com.tailortwins.viste.util.FormatUtils
import com.tailortwins.viste.util.ImageEncodingHelper
import com.tailortwins.viste.util.PdfDocumentHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class CreateMarketplaceOrderActivity : BaseActivity() {

    private lateinit var binding: ActivityCreateMarketplaceOrderBinding
    private lateinit var authRepository: AuthRepository
    private lateinit var measurementRepository: MeasurementRepository
    private lateinit var marketplaceRepository: MarketplaceRepository

    private var measurements: List<BodyMeasurement> = emptyList()
    private var selectedMeasurement: BodyMeasurement? = null
    private var selectedGarment: GarmentCatalogItem = GarmentCatalog.items.first()
    private var selectedFabric: FabricCatalogItem = FabricCatalog.fabrics.first()
    private var selectedSupplyMode: String = FabricCatalog.supplyModes.first()
    private var selectedTailor: TailorStudioProfile? = null
    private var refPhotoBase64: String = ""
    private var deliveryDateMillis: Long = System.currentTimeMillis() + 7L * 24 * 60 * 60 * 1000
    private var pinnedLat: Double = 0.0
    private var pinnedLng: Double = 0.0

    private val locationPermLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { perms ->
            val granted = perms.values.any { it }
            if (granted) captureLocationPin() else geocodeAddressFallback()
        }

    private val tailorPickerLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == RESULT_OK && result.data != null) {
                @Suppress("DEPRECATION")
                val picked = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    result.data?.getSerializableExtra(FindTailorsActivity.EXTRA_SELECTED_TAILOR, TailorStudioProfile::class.java)
                } else {
                    result.data?.getSerializableExtra(FindTailorsActivity.EXTRA_SELECTED_TAILOR) as? TailorStudioProfile
                }
                picked?.let { applySelectedTailor(it) }
            }
        }

    private val pickDesignPhotoLauncher =
        registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            if (uri != null) {
                val b64 = ImageEncodingHelper.uriToCompressedBase64(this, uri, maxDim = 600, quality = 70)
                if (b64 != null) {
                    refPhotoBase64 = b64
                    binding.ivMktRefPhoto.visibility = View.VISIBLE
                    binding.ivMktRefPhoto.setImageBitmap(ImageEncodingHelper.base64ToBitmap(b64))
                }
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityCreateMarketplaceOrderBinding.inflate(layoutInflater)
        setContentView(binding.root)

        authRepository = AuthRepository(this)
        measurementRepository = MeasurementRepository(this)
        marketplaceRepository = MarketplaceRepository(this)

        binding.toolbar.setNavigationOnClickListener { finish() }

        intent.getStringExtra(EXTRA_GARMENT_ID)?.let { gid ->
            GarmentCatalog.items.firstOrNull { it.id == gid }?.let { selectedGarment = it }
        }
        @Suppress("DEPRECATION")
        val preTailor = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getSerializableExtra(FindTailorsActivity.EXTRA_SELECTED_TAILOR, TailorStudioProfile::class.java)
        } else {
            intent.getSerializableExtra(FindTailorsActivity.EXTRA_SELECTED_TAILOR) as? TailorStudioProfile
        }
        preTailor?.let { applySelectedTailor(it) }

        setupGarmentAndFabricDropdowns()
        setupCustomizationDropdowns()
        setupDeliverySection()

        binding.btnMktAiMeasure.setOnClickListener {
            startActivity(
                Intent(this, CameraScanActivity::class.java)
                    .putExtra(CameraScanActivity.EXTRA_RETURN_RESULT, false)
                    .putExtra(MeasurementFormActivity.EXTRA_CUSTOMER_MODE, true)
            )
        }
        binding.btnUploadDesignPhoto.setOnClickListener { pickDesignPhotoLauncher.launch("image/*") }
        binding.btnChooseTailor.setOnClickListener {
            tailorPickerLauncher.launch(
                Intent(this, FindTailorsActivity::class.java)
                    .putExtra(FindTailorsActivity.EXTRA_PICKER_MODE, true)
            )
        }
        binding.btnPostOpenOrderMode.setOnClickListener {
            clearSelectedTailor()
        }
        binding.btnSubmitMarketplaceOrder.setOnClickListener { submitOrder() }
        binding.btnPinGpsLocation.setOnClickListener { requestAndPinLocation() }
        binding.btnPreviewMapLocation.setOnClickListener { previewPinnedLocationInMaps() }
    }

    private fun requestAndPinLocation() {
        val fine = ContextCompat.checkSelfPermission(this, android.Manifest.permission.ACCESS_FINE_LOCATION)
        val coarse = ContextCompat.checkSelfPermission(this, android.Manifest.permission.ACCESS_COARSE_LOCATION)
        if (fine == android.content.pm.PackageManager.PERMISSION_GRANTED ||
            coarse == android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            captureLocationPin()
        } else {
            locationPermLauncher.launch(
                arrayOf(
                    android.Manifest.permission.ACCESS_FINE_LOCATION,
                    android.Manifest.permission.ACCESS_COARSE_LOCATION
                )
            )
        }
    }

    @Suppress("MissingPermission")
    private fun captureLocationPin() {
        val lm = getSystemService(LOCATION_SERVICE) as? android.location.LocationManager
        val loc = runCatching {
            lm?.getLastKnownLocation(android.location.LocationManager.GPS_PROVIDER)
                ?: lm?.getLastKnownLocation(android.location.LocationManager.NETWORK_PROVIDER)
        }.getOrNull()
        if (loc != null) {
            pinnedLat = loc.latitude
            pinnedLng = loc.longitude
            binding.tvMktPinnedCoords.text = "Pinned Coordinates: ${"%.5f".format(pinnedLat)}, ${"%.5f".format(pinnedLng)} (GPS Confirmed)"
            if (binding.etMktDeliveryAddress.text.isNullOrBlank()) {
                lifecycleScope.launch(Dispatchers.IO) {
                    @Suppress("DEPRECATION")
                    val addrs = runCatching { android.location.Geocoder(this@CreateMarketplaceOrderActivity).getFromLocation(pinnedLat, pinnedLng, 1) }.getOrNull()
                    val line = addrs?.firstOrNull()?.getAddressLine(0)
                    if (!line.isNullOrBlank()) {
                        withContext(Dispatchers.Main) { binding.etMktDeliveryAddress.setText(line) }
                    }
                }
            }
        } else {
            geocodeAddressFallback()
        }
    }

    private fun geocodeAddressFallback() {
        val addrText = binding.etMktDeliveryAddress.text?.toString()?.trim().orEmpty()
        if (addrText.isBlank()) {
            showSnackbar("Enter delivery address first or grant GPS permission to pin location.")
            return
        }
        lifecycleScope.launch(Dispatchers.IO) {
            @Suppress("DEPRECATION")
            val results = runCatching { android.location.Geocoder(this@CreateMarketplaceOrderActivity).getFromLocationName(addrText, 1) }.getOrNull()
            val first = results?.firstOrNull()
            withContext(Dispatchers.Main) {
                if (first != null) {
                    pinnedLat = first.latitude
                    pinnedLng = first.longitude
                    binding.tvMktPinnedCoords.text = "Pinned Coordinates: ${"%.5f".format(pinnedLat)}, ${"%.5f".format(pinnedLng)} (Geocoded)"
                } else {
                    binding.tvMktPinnedCoords.text = "Address saved (offline / unable to geocode exact coordinates)"
                }
            }
        }
    }

    private fun previewPinnedLocationInMaps() {
        val addrText = binding.etMktDeliveryAddress.text?.toString()?.trim().orEmpty()
        if (pinnedLat == 0.0 && addrText.isBlank()) {
            showSnackbar("Enter address or tap Pin GPS first.")
            return
        }
        val uri = if (pinnedLat != 0.0 && pinnedLng != 0.0) {
            android.net.Uri.parse("geo:$pinnedLat,$pinnedLng?q=$pinnedLat,$pinnedLng(${android.net.Uri.encode(addrText)})")
        } else {
            android.net.Uri.parse("geo:0,0?q=${android.net.Uri.encode(addrText)}")
        }
        startActivity(Intent(Intent.ACTION_VIEW, uri))
    }

    override fun onResume() {
        super.onResume()
        loadMeasurements()
    }

    private fun setupGarmentAndFabricDropdowns() {
        val garmentLabels = GarmentCatalog.items.map { "${it.name} (${it.section})" }
        binding.actvMktGarment.setAdapter(
            ArrayAdapter(this, android.R.layout.simple_dropdown_item_1line, garmentLabels)
        )
        binding.actvMktGarment.setText("${selectedGarment.name} (${selectedGarment.section})", false)
        binding.actvMktGarment.setOnItemClickListener { _, _, pos, _ ->
            selectedGarment = GarmentCatalog.items[pos]
            updateCostBreakdown()
        }

        binding.actvFabricSupplyMode.setAdapter(
            ArrayAdapter(this, android.R.layout.simple_dropdown_item_1line, FabricCatalog.supplyModes)
        )
        binding.actvFabricSupplyMode.setText(selectedSupplyMode, false)
        binding.actvFabricSupplyMode.setOnItemClickListener { _, _, pos, _ ->
            selectedSupplyMode = FabricCatalog.supplyModes[pos]
            updateCostBreakdown()
        }

        val fabricLabels = FabricCatalog.fabrics.map {
            if (it.pricePerMetre > 0) "${it.name} (₹${FormatUtils.formatDecimal(it.pricePerMetre)}/m)" else it.name
        }
        binding.actvFabricCatalog.setAdapter(
            ArrayAdapter(this, android.R.layout.simple_dropdown_item_1line, fabricLabels)
        )
        binding.actvFabricCatalog.setText(fabricLabels.first(), false)
        binding.tvFabricCatalogInfo.text =
            "${selectedFabric.description} • Colours: ${selectedFabric.colors.joinToString(", ")}"
        binding.actvFabricCatalog.setOnItemClickListener { _, _, pos, _ ->
            selectedFabric = FabricCatalog.fabrics[pos]
            binding.tvFabricCatalogInfo.text =
                "${selectedFabric.description} • Colours: ${selectedFabric.colors.joinToString(", ")}"
            updateCostBreakdown()
        }
    }

    private fun setupCustomizationDropdowns() {
        binding.actvNeckDesign.setAdapter(ArrayAdapter(this, android.R.layout.simple_dropdown_item_1line, GarmentCustomizationOptions.neckDesigns))
        binding.actvNeckDesign.setText(GarmentCustomizationOptions.neckDesigns.first(), false)

        binding.actvCollarDesign.setAdapter(ArrayAdapter(this, android.R.layout.simple_dropdown_item_1line, GarmentCustomizationOptions.collarDesigns))
        binding.actvCollarDesign.setText(GarmentCustomizationOptions.collarDesigns.first(), false)

        binding.actvSleeveStyle.setAdapter(ArrayAdapter(this, android.R.layout.simple_dropdown_item_1line, GarmentCustomizationOptions.sleeveStyles))
        binding.actvSleeveStyle.setText(GarmentCustomizationOptions.sleeveStyles.first(), false)

        binding.actvButtonDesign.setAdapter(ArrayAdapter(this, android.R.layout.simple_dropdown_item_1line, GarmentCustomizationOptions.buttonDesigns))
        binding.actvButtonDesign.setText(GarmentCustomizationOptions.buttonDesigns.first(), false)

        val pocketCuff = GarmentCustomizationOptions.pocketStyles.map { p -> "$p • Standard Cuff" }
        binding.actvPocketCuff.setAdapter(ArrayAdapter(this, android.R.layout.simple_dropdown_item_1line, pocketCuff))
        binding.actvPocketCuff.setText(pocketCuff.first(), false)

        val fitEmb = GarmentCustomizationOptions.fittingStyles.flatMap { fit ->
            listOf("$fit • None", "$fit • Piping / Lace", "$fit • Hand Embroidery")
        }
        binding.actvFittingEmbroidery.setAdapter(ArrayAdapter(this, android.R.layout.simple_dropdown_item_1line, fitEmb))
        binding.actvFittingEmbroidery.setText(fitEmb.first(), false)
    }

    private fun setupDeliverySection() {
        val profile = authRepository.getCachedProfile()
        val firstAddr = profile?.savedAddresses?.firstOrNull().orEmpty()
        if (firstAddr.isNotBlank() && binding.etMktDeliveryAddress.text.isNullOrBlank()) {
            binding.etMktDeliveryAddress.setText(firstAddr)
        }
        binding.etMktDeliveryDate.setText(FormatUtils.formatDate(deliveryDateMillis))
        binding.etMktDeliveryDate.setOnClickListener {
            val picker = MaterialDatePicker.Builder.datePicker()
                .setTitleText("Preferred Delivery Date")
                .setSelection(deliveryDateMillis)
                .build()
            picker.addOnPositiveButtonClickListener { millis ->
                deliveryDateMillis = millis
                binding.etMktDeliveryDate.setText(FormatUtils.formatDate(millis))
            }
            picker.show(supportFragmentManager, "mkt_delivery")
        }
        updateCostBreakdown()
    }

    private fun loadMeasurements() {
        lifecycleScope.launch {
            val res = measurementRepository.getMeasurementsForCurrentUser()
            res.onSuccess { list ->
                measurements = list
                if (list.isEmpty()) {
                    binding.tvMktMeasPreview.text = "No saved measurement profiles yet. Tap AI Camera Measurement below."
                    return@onSuccess
                }
                val labels = list.map { m ->
                    val name = m.profileName.ifBlank { m.garmentType }
                    val tag = if (m.customerConfirmed) "Confirmed" else "Review"
                    "$name ($tag • ${m.unit})"
                }
                binding.actvMktMeasurement.setAdapter(
                    ArrayAdapter(this@CreateMarketplaceOrderActivity, android.R.layout.simple_dropdown_item_1line, labels)
                )
                binding.actvMktMeasurement.setOnItemClickListener { _, _, pos, _ ->
                    selectedMeasurement = measurements.getOrNull(pos)
                    binding.tvMktMeasPreview.text = selectedMeasurement?.toSummaryString().orEmpty()
                }
                if (selectedMeasurement == null) {
                    selectedMeasurement = list.first()
                    binding.actvMktMeasurement.setText(labels.first(), false)
                    binding.tvMktMeasPreview.text = selectedMeasurement?.toSummaryString().orEmpty()
                }
            }
        }
    }

    private fun applySelectedTailor(tailor: TailorStudioProfile) {
        selectedTailor = tailor
        binding.tvSelectedTailorBanner.setBackgroundColor(ContextCompat.getColor(this, R.color.status_success_bg))
        binding.tvSelectedTailorBanner.setTextColor(ContextCompat.getColor(this, R.color.status_success))
        binding.tvSelectedTailorBanner.text =
            "Preferred Tailor: ${tailor.studioName} (${tailor.tailorName})\n★ ${tailor.averageRating} • ${tailor.shopLocation.ifBlank { tailor.studioAddress }}"
        updateCostBreakdown()
    }

    private fun clearSelectedTailor() {
        selectedTailor = null
        binding.tvSelectedTailorBanner.setBackgroundColor(ContextCompat.getColor(this, R.color.status_info_bg))
        binding.tvSelectedTailorBanner.setTextColor(ContextCompat.getColor(this, R.color.status_info))
        binding.tvSelectedTailorBanner.text =
            "OPEN Marketplace Order (Recommended): Posted live to ALL registered tailors so the first available studio can take your order."
        updateCostBreakdown()
    }

    private fun computeCosts(): List<Double> {
        val fabricCost = if (selectedSupplyMode.contains("Customer", true)) {
            0.0
        } else {
            Math.round(selectedFabric.pricePerMetre * selectedGarment.estimatedMetres * 100.0) / 100.0
        }
        val stitchingCost = selectedTailor?.baseStitchingCharge?.coerceAtLeast(selectedGarment.baseStitchingPrice * 0.7)
            ?: selectedGarment.baseStitchingPrice
        val deliveryFee = 60.0
        val tax = Math.round((fabricCost + stitchingCost) * 0.05 * 100.0) / 100.0
        val total = fabricCost + stitchingCost + deliveryFee + tax
        return listOf(fabricCost, stitchingCost, deliveryFee, tax, total)
    }

    private fun updateCostBreakdown() {
        val (fabricCost, stitchCost, delFee, tax, total) = computeCosts()
        binding.tvMktCostBreakdown.text = buildString {
            append("Fabric Cost ($selectedSupplyMode): ${FormatUtils.formatCurrency(fabricCost)}\n")
            append("Stitching Charge (${selectedGarment.name}): ${FormatUtils.formatCurrency(stitchCost)}\n")
            append("Delivery Fee: ${FormatUtils.formatCurrency(delFee)}   |   GST (5%): ${FormatUtils.formatCurrency(tax)}\n")
            append("Estimated Order Total: ${FormatUtils.formatCurrency(total)}")
        }
    }

    private fun submitOrder() {
        val tailor = selectedTailor
        val openToAll = tailor == null
        val meas = selectedMeasurement
        if (meas == null) {
            showSnackbar("Please create or select a measurement profile first.")
            return
        }
        val address = binding.etMktDeliveryAddress.text?.toString()?.trim().orEmpty()
        if (address.isEmpty()) {
            showSnackbar("Please enter a delivery address.")
            return
        }

        val profile = authRepository.getCachedProfile()
        val (fabricCost, stitchCost, delFee, tax, total) = computeCosts()
        val fitParts = binding.actvFittingEmbroidery.text?.toString().orEmpty().split(" • ")
        val pocketParts = binding.actvPocketCuff.text?.toString().orEmpty().split(" • ")

        val order = TailoringOrder(
            customerId = profile?.uid.orEmpty(),
            customerName = profile?.fullName?.ifBlank { "Customer" } ?: "Customer",
            customerPhone = profile?.phone.orEmpty(),
            customerEmail = profile?.email.orEmpty(),
            assignedTailorId = "",
            selectedTailorId = tailor?.tailorId.orEmpty(),
            tailorName = tailor?.tailorName.orEmpty(),
            shopName = tailor?.studioName.orEmpty(),
            tailorContact = tailor?.let { it.phone.ifBlank { it.email } }.orEmpty(),
            garmentType = selectedGarment.name,
            garmentSection = selectedGarment.section,
            fabricSupplyMode = selectedSupplyMode,
            fabricName = selectedFabric.name,
            fabricDetails = "${selectedFabric.name} (${selectedSupplyMode})",
            colorPreference = binding.etMktColor.text?.toString()?.trim().orEmpty(),
            neckDesign = binding.actvNeckDesign.text?.toString().orEmpty(),
            collarDesign = binding.actvCollarDesign.text?.toString().orEmpty(),
            sleeveStyle = binding.actvSleeveStyle.text?.toString().orEmpty(),
            buttonDesign = binding.actvButtonDesign.text?.toString().orEmpty(),
            pocketStyle = pocketParts.getOrNull(0).orEmpty(),
            cuffStyle = pocketParts.getOrNull(1).orEmpty(),
            fittingStyle = fitParts.getOrNull(0).orEmpty().ifBlank { "Regular Fit" },
            embroideryStyle = fitParts.getOrNull(1).orEmpty(),
            designRequirements = binding.etMktInstructions.text?.toString()?.trim().orEmpty(),
            referencePhotosBase64 = if (refPhotoBase64.isNotBlank()) listOf(refPhotoBase64) else emptyList(),
            frontPhotoBase64 = meas.frontPhotoBase64,
            sidePhotoBase64 = meas.sidePhotoBase64,
            frontPhotoUrl = meas.frontPhotoUrl,
            sidePhotoUrl = meas.sidePhotoUrl,
            measurementId = meas.measurementId,
            measurementsSummary = meas.toSummaryString(),
            measurementSnapshot = meas.fields + meas.customFields,
            measurementAiSnapshot = meas.aiEstimatedFields,
            measurementConfidenceSnapshot = meas.confidenceValues,
            measurementErrorRanges = meas.errorRanges,
            measurementModelVersion = meas.modelVersion,
            customerConfirmedMeasurements = meas.customerConfirmed,
            measurementUnit = meas.unit,
            specialInstructions = binding.etMktInstructions.text?.toString()?.trim().orEmpty(),
            deliveryAddress = address,
            deliveryLat = pinnedLat,
            deliveryLng = pinnedLng,
            locationConfirmed = (pinnedLat != 0.0 && pinnedLng != 0.0),
            expectedDeliveryDate = deliveryDateMillis,
            fabricCost = fabricCost,
            stitchingCost = stitchCost,
            deliveryFee = delFee,
            taxAmount = tax,
            totalAmount = total,
            remainingAmount = total
        )

        showLoading(if (openToAll) "Posting OPEN order to all tailors…" else "Submitting order to ${tailor?.studioName}…")
        lifecycleScope.launch {
            val res = marketplaceRepository.submitCustomerMarketplaceOrder(order, openToAllTailors = openToAll)
            res.onSuccess { savedOrder ->
                val savedPdf = withContext(Dispatchers.IO) {
                    val file = BillPdfGenerator.generateMeasurementReportPdf(
                        this@CreateMarketplaceOrderActivity, savedOrder
                    )
                    val remoteUrl = com.tailortwins.viste.util.FirebaseStorageHelper.uploadFile(
                        this@CreateMarketplaceOrderActivity,
                        file,
                        "orders/${savedOrder.orderId}/${file.name}"
                    )
                    if (!remoteUrl.isNullOrBlank()) {
                        com.tailortwins.viste.util.FirebaseProvider.firestoreOrNull(this@CreateMarketplaceOrderActivity)
                            ?.collection(com.tailortwins.viste.data.repository.OrderRepository.COLLECTION_ORDERS)
                            ?.document(savedOrder.orderId)
                            ?.update("patternPdfUrl", remoteUrl)
                    }
                    PdfDocumentHelper.savePdfToDownloads(this@CreateMarketplaceOrderActivity, file, file.name)
                }
                hideLoading()
                showToast("Your order has been posted successfully.")
                startActivity(
                    PdfViewerActivity.createIntent(
                        context = this@CreateMarketplaceOrderActivity,
                        internalFile = savedPdf.internalFile,
                        publicDisplayPath = savedPdf.publicDisplayPath,
                        title = "Measurement Report PDF"
                    )
                )
                finish()
            }.onFailure { err ->
                hideLoading()
                showSnackbar(err.localizedMessage ?: "Failed to submit order.")
            }
        }
    }

    companion object {
        const val EXTRA_GARMENT_ID = "extra_garment_id"
    }
}
