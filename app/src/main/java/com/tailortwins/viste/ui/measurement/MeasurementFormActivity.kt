package com.tailortwins.viste.ui.measurement

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.view.LayoutInflater
import android.view.View
import android.widget.ArrayAdapter
import android.widget.LinearLayout
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import com.tailortwins.viste.R
import com.tailortwins.viste.data.repository.AuthRepository
import com.tailortwins.viste.data.repository.CustomerRepository
import com.tailortwins.viste.data.repository.MeasurementRepository
import com.tailortwins.viste.util.FirebaseProvider
import com.tailortwins.viste.databinding.ActivityMeasurementFormBinding
import com.tailortwins.viste.databinding.ItemCustomMeasurementRowBinding
import com.tailortwins.viste.model.BodyMeasurement
import com.tailortwins.viste.model.Customer
import com.tailortwins.viste.model.GarmentCategory
import com.tailortwins.viste.model.MeasurementFieldSpec
import com.tailortwins.viste.ui.common.BaseActivity
import com.tailortwins.viste.ui.pattern.PatternStudioActivity
import com.tailortwins.viste.util.FormatUtils
import com.tailortwins.viste.util.InputValidator
import com.tailortwins.viste.util.PoseMeasurementEstimator
import kotlinx.coroutines.launch

class MeasurementFormActivity : BaseActivity() {

    private lateinit var binding: ActivityMeasurementFormBinding
    private lateinit var customerRepository: CustomerRepository
    private lateinit var measurementRepository: MeasurementRepository

    private var customers: List<Customer> = emptyList()
    private var selectedCustomer: Customer? = null
    private var selectedCategory: GarmentCategory = GarmentCategory.BLOUSE
    private var currentUnit: String = BodyMeasurement.UNIT_CM
    private var editingMeasurement: BodyMeasurement? = null
    private var customerMode: Boolean = false

    private var lastExtractedCm: Map<String, Double> = emptyMap()
    private var lastConfidenceMap: Map<String, Double> = emptyMap()
    private var lastErrorRangesMap: Map<String, Double> = emptyMap()
    private var lastModelVersion: String = ""
    private var lastFrontPhotoUri: String = ""
    private var lastSidePhotoUri: String = ""
    private var lastFrontPhotoBase64: String = ""
    private var lastSidePhotoBase64: String = ""
    private var lastCaptureMode: String = "Manual"
    private var lastConfidence: Double = 0.0
    private var lastCalibrationNote: String = ""

    private val dynamicFieldInputs = linkedMapOf<String, Pair<TextInputLayout, TextInputEditText>>()
    private val dynamicFieldValuesCache = mutableMapOf<String, String>()
    private val customRows = mutableListOf<ItemCustomMeasurementRowBinding>()

    private val resultTableLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == RESULT_OK && result.data != null) {
                @Suppress("DEPRECATION")
                val approved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    result.data?.getSerializableExtra(MeasurementResultActivity.EXTRA_APPROVED_MAP, HashMap::class.java)
                } else {
                    result.data?.getSerializableExtra(MeasurementResultActivity.EXTRA_APPROVED_MAP) as? HashMap<*, *>
                }
                approved?.entries?.forEach { (k, v) ->
                    val key = k as? String
                    val num = (v as? Number)?.toDouble()
                    if (key != null && num != null) {
                        val txt = FormatUtils.formatDecimal(num)
                        dynamicFieldValuesCache[key] = txt
                        dynamicFieldInputs[key]?.second?.setText(txt)
                    }
                }
                showSnackbar("Approved comparison table values applied!")
            }
        }

    private val cameraScanLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == RESULT_OK && result.data != null) {
                applyScanIntent(result.data!!)
            }
        }

    private val pickImageLauncher =
        registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            if (uri != null) {
                analyzeCustomerPhoto(uri)
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMeasurementFormBinding.inflate(layoutInflater)
        setContentView(binding.root)

        customerRepository = CustomerRepository(this)
        measurementRepository = MeasurementRepository(this)
        customerMode = intent.getBooleanExtra(EXTRA_CUSTOMER_MODE, false)

        binding.toolbar.setNavigationOnClickListener { finish() }
        if (customerMode) {
            binding.toolbar.title = "My Fit Profile & Measurements"
            binding.tilCustomer.visibility = View.GONE
            val cached = AuthRepository(this).getCachedProfile()
            val uid = cached?.uid ?: FirebaseProvider.authOrNull(this)?.currentUser?.uid.orEmpty()
            if (uid.isNotBlank()) {
                selectedCustomer = Customer(
                    customerId = uid,
                    fullName = cached?.fullName?.ifBlank { "My Profile" } ?: "My Profile",
                    phone = cached?.phone.orEmpty(),
                    email = cached?.email.orEmpty(),
                    ownerId = uid
                )
            }
        }

        setupGarmentSelector()
        intent.getStringExtra(EXTRA_GARMENT_NAME)?.takeIf { it.isNotBlank() }?.let { gName ->
            selectedCategory = GarmentCategory.fromNameOrId(gName)
            binding.actvGarmentType.setText(selectedCategory.displayName, false)
            binding.tilCustomGarmentName.visibility =
                if (selectedCategory.supportsCustomName) View.VISIBLE else View.GONE
            if (selectedCategory.supportsCustomName) {
                binding.etCustomGarmentName.setText(gName)
            }
            binding.etProfileName.setText("My $gName Measurements")
            renderGarmentFields(selectedCategory)
        }
        binding.toggleUnit.check(R.id.btnUnitCm)
        setupUnitToggle()
        setupPhotoScanActions()

        binding.btnAddCustomField.setOnClickListener { addCustomFieldRow("", "") }
        binding.btnReviewAccuracyTable.setOnClickListener { openAccuracyComparisonTable() }
        binding.btnSaveMeasurement.setOnClickListener { saveMeasurement(openPatternAfterSave = false) }
        binding.btnSaveAndGeneratePattern.setOnClickListener { saveMeasurement(openPatternAfterSave = true) }

        if (intent.hasExtra(CameraScanActivity.EXTRA_EXTRACTED_CM)) {
            applyScanIntent(intent)
        }

        loadInitialData()
    }

    private fun setupGarmentSelector() {
        val labels = GarmentCategory.displayLabels()
        binding.actvGarmentType.setAdapter(
            ArrayAdapter(this, android.R.layout.simple_dropdown_item_1line, labels)
        )
        binding.actvGarmentType.setText(selectedCategory.displayName, false)
        binding.actvGarmentType.setOnItemClickListener { _, _, position, _ ->
            selectedCategory = GarmentCategory.entries[position]
            binding.tilCustomGarmentName.visibility =
                if (selectedCategory.supportsCustomName) View.VISIBLE else View.GONE
            renderGarmentFields(selectedCategory)
            if (lastExtractedCm.isNotEmpty()) {
                applyExtractedMeasurements(lastExtractedCm)
            }
        }
        renderGarmentFields(selectedCategory)
    }

    private fun setupUnitToggle() {
        binding.toggleUnit.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (!isChecked) return@addOnButtonCheckedListener
            val newUnit = if (checkedId == R.id.btnUnitCm) {
                BodyMeasurement.UNIT_CM
            } else {
                BodyMeasurement.UNIT_INCHES
            }
            if (newUnit != currentUnit) {
                convertDisplayedValues(fromUnit = currentUnit, toUnit = newUnit)
                currentUnit = newUnit
                updateFieldHints()
            }
        }
    }

    private fun setupPhotoScanActions() {
        binding.btnCapturePhoto.setOnClickListener {
            val heightCm = binding.etCustomerHeightCm.text?.toString()?.trim()?.toDoubleOrNull()
            if (heightCm == null || heightCm < 100.0 || heightCm > 230.0) {
                binding.tilCustomerHeight.error = "Please enter your actual height."
                showSnackbar("Please enter your actual height.")
                return@setOnClickListener
            }
            binding.tilCustomerHeight.error = null
            val scanIntent = Intent(this, CameraScanActivity::class.java).apply {
                putExtra(CameraScanActivity.EXTRA_RETURN_RESULT, true)
                putExtra(CameraScanActivity.EXTRA_HEIGHT_CM, heightCm)
            }
            cameraScanLauncher.launch(scanIntent)
        }
        binding.btnPickPhoto.setOnClickListener {
            val heightCm = binding.etCustomerHeightCm.text?.toString()?.trim()?.toDoubleOrNull()
            if (heightCm == null || heightCm < 100.0 || heightCm > 230.0) {
                binding.tilCustomerHeight.error = "Please enter your actual height."
                showSnackbar("Please enter your actual height.")
                return@setOnClickListener
            }
            binding.tilCustomerHeight.error = null
            pickImageLauncher.launch("image/*")
        }
    }

    private fun openAccuracyComparisonTable() {
        val manualMap = HashMap<String, Double>()
        dynamicFieldInputs.forEach { (k, pair) ->
            pair.second.text?.toString()?.trim()?.toDoubleOrNull()?.takeIf { it > 0 }?.let { manualMap[k] = it }
        }
        if (manualMap.isEmpty() && lastExtractedCm.isEmpty()) {
            showSnackbar("Capture photo or enter measurements first to inspect accuracy table.")
            return
        }
        val aiInUnit = HashMap<String, Double>()
        lastExtractedCm.forEach { (k, vCm) ->
            aiInUnit[k] = FormatUtils.convertValue(vCm, BodyMeasurement.UNIT_CM, currentUnit)
        }
        val intent = Intent(this, MeasurementResultActivity::class.java).apply {
            putExtra(MeasurementResultActivity.EXTRA_AI_MAP, aiInUnit)
            putExtra(MeasurementResultActivity.EXTRA_MANUAL_MAP, manualMap)
            putExtra(MeasurementResultActivity.EXTRA_CONF_MAP, HashMap(lastConfidenceMap))
            putExtra(MeasurementResultActivity.EXTRA_ERR_MAP, HashMap(lastErrorRangesMap))
            putExtra(MeasurementResultActivity.EXTRA_UNIT, currentUnit)
            putExtra(MeasurementResultActivity.EXTRA_MODEL_VERSION, lastModelVersion)
        }
        resultTableLauncher.launch(intent)
    }

    @Suppress("UNCHECKED_CAST")
    private fun applyScanIntent(data: Intent) {
        val rawMap = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            data.getSerializableExtra(CameraScanActivity.EXTRA_EXTRACTED_CM, HashMap::class.java)
        } else {
            @Suppress("DEPRECATION")
            data.getSerializableExtra(CameraScanActivity.EXTRA_EXTRACTED_CM) as? HashMap<*, *>
        } ?: return

        val extracted = rawMap.entries.mapNotNull { (k, v) ->
            val key = k as? String
            val value = (v as? Number)?.toDouble()
            if (key != null && value != null) key to value else null
        }.toMap()

        if (extracted.isEmpty()) return

        lastExtractedCm = extracted
        lastCaptureMode = data.getStringExtra(CameraScanActivity.EXTRA_CAPTURE_MODE) ?: "AI Camera Scan"
        lastConfidence = data.getDoubleExtra(CameraScanActivity.EXTRA_CONFIDENCE, 0.75)
        lastModelVersion = data.getStringExtra(CameraScanActivity.EXTRA_MODEL_VERSION) ?: "ondevice-pose-depth-v1"

        val confExtra = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            data.getSerializableExtra(CameraScanActivity.EXTRA_CONFIDENCE_MAP, HashMap::class.java)
        } else {
            @Suppress("DEPRECATION")
            data.getSerializableExtra(CameraScanActivity.EXTRA_CONFIDENCE_MAP) as? HashMap<*, *>
        }
        lastConfidenceMap = confExtra?.entries?.mapNotNull { (k, v) ->
            val ks = k as? String
            val vd = (v as? Number)?.toDouble()
            if (ks != null && vd != null) ks to vd else null
        }?.toMap().orEmpty()

        val errExtra = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            data.getSerializableExtra(CameraScanActivity.EXTRA_ERROR_RANGES_MAP, HashMap::class.java)
        } else {
            @Suppress("DEPRECATION")
            data.getSerializableExtra(CameraScanActivity.EXTRA_ERROR_RANGES_MAP) as? HashMap<*, *>
        }
        lastErrorRangesMap = errExtra?.entries?.mapNotNull { (k, v) ->
            val ks = k as? String
            val vd = (v as? Number)?.toDouble()
            if (ks != null && vd != null) ks to vd else null
        }?.toMap().orEmpty()

        lastFrontPhotoUri = data.getStringExtra(CameraScanActivity.EXTRA_PHOTO_URI).orEmpty()
        lastSidePhotoUri = data.getStringExtra(CameraScanActivity.EXTRA_SIDE_PHOTO_URI).orEmpty()
        if (lastFrontPhotoUri.isNotBlank()) {
            lastFrontPhotoBase64 = com.tailortwins.viste.util.ImageEncodingHelper.uriToCompressedBase64(
                this, Uri.parse(lastFrontPhotoUri), maxDim = 480, quality = 65
            ).orEmpty()
        }
        if (lastSidePhotoUri.isNotBlank()) {
            lastSidePhotoBase64 = com.tailortwins.viste.util.ImageEncodingHelper.uriToCompressedBase64(
                this, Uri.parse(lastSidePhotoUri), maxDim = 480, quality = 65
            ).orEmpty()
        }

        val warnings = data.getStringArrayListExtra(CameraScanActivity.EXTRA_WARNINGS).orEmpty()
        lastCalibrationNote = warnings.joinToString(" | ")
        val heightCm = data.getDoubleExtra(CameraScanActivity.EXTRA_HEIGHT_CM, 0.0)
        if (heightCm in 100.0..230.0) {
            binding.etCustomerHeightCm.setText(FormatUtils.formatDecimal(heightCm))
        }

        if (currentUnit != BodyMeasurement.UNIT_CM) {
            binding.toggleUnit.check(R.id.btnUnitCm)
            currentUnit = BodyMeasurement.UNIT_CM
            updateFieldHints()
        }

        val previewUriStr = data.getStringExtra(CameraScanActivity.EXTRA_ANNOTATED_URI)
            ?: data.getStringExtra(CameraScanActivity.EXTRA_PHOTO_URI)
        if (!previewUriStr.isNullOrBlank()) {
            binding.ivCapturedPhoto.visibility = View.VISIBLE
            binding.ivCapturedPhoto.setImageURI(Uri.parse(previewUriStr))
        }

        val fullBody = data.getBooleanExtra(CameraScanActivity.EXTRA_FULL_BODY, false)
        val lowConfBanner = if (lastConfidence < 0.70) "\n⚠ Low confidence estimate: capture clearer Front + Side photos or verify with tailor tape." else ""
        val errPreview = lastErrorRangesMap.entries.take(4).joinToString(" • ") { "${it.key}: ±${FormatUtils.formatDecimal(it.value)}cm" }
        val errLine = if (errPreview.isNotBlank()) "\nEst. error margins: $errPreview" else ""
        val baseSummary = data.getStringExtra(CameraScanActivity.EXTRA_SUMMARY)
            ?: "AI scan complete. Values in cm are estimates — please verify."
        val warningSuffix = if (warnings.isNotEmpty()) "\nNote: ${warnings.joinToString(" • ")}" else ""
        binding.tvAiScanStatus.text = "$baseSummary$errLine$warningSuffix$lowConfBanner"
        binding.tvAiScanStatus.setBackgroundColor(
            ContextCompat.getColor(
                this,
                if (fullBody && lastConfidence >= 0.70) R.color.status_success_bg else R.color.status_warning_bg
            )
        )
        binding.tvAiScanStatus.setTextColor(
            ContextCompat.getColor(
                this,
                if (fullBody && lastConfidence >= 0.70) R.color.status_success else R.color.accent_gold_dark
            )
        )

        applyExtractedMeasurements(extracted)
        showSnackbar("All measurements auto-filled from camera scan!")
    }

    private fun analyzeCustomerPhoto(uri: Uri) {
        val heightCm = binding.etCustomerHeightCm.text?.toString()?.trim()?.toDoubleOrNull()
        if (heightCm == null || heightCm < 110.0 || heightCm > 220.0) {
            binding.tilCustomerHeight.error = "Enter height between 110 and 220 cm"
            return
        }
        binding.tilCustomerHeight.error = null

        showLoading("Detecting pose & extracting measurements…")
        lifecycleScope.launch {
            val result = PoseMeasurementEstimator.estimateFromImageUri(
                context = this@MeasurementFormActivity,
                imageUri = uri,
                userHeightCm = heightCm
            )
            hideLoading()

            result.onSuccess { estimation ->
                lastExtractedCm = estimation.measurementsCm
                lastConfidenceMap = estimation.confidenceValues
                lastErrorRangesMap = estimation.errorRangesCm
                lastModelVersion = estimation.modelVersion
                lastFrontPhotoUri = uri.toString()
                lastFrontPhotoBase64 = com.tailortwins.viste.util.ImageEncodingHelper.uriToCompressedBase64(
                    this@MeasurementFormActivity, uri, maxDim = 480, quality = 65
                ).orEmpty()
                lastCaptureMode = estimation.captureMode
                lastConfidence = estimation.confidence
                lastCalibrationNote = estimation.warnings.joinToString(" | ")
                if (currentUnit != BodyMeasurement.UNIT_CM) {
                    binding.toggleUnit.check(R.id.btnUnitCm)
                    currentUnit = BodyMeasurement.UNIT_CM
                    updateFieldHints()
                }
                binding.ivCapturedPhoto.visibility = View.VISIBLE
                binding.ivCapturedPhoto.setImageBitmap(estimation.annotatedBitmap)
                val warn = if (estimation.warnings.isNotEmpty()) {
                    "\nNote: ${estimation.warnings.joinToString(" • ")}"
                } else ""
                binding.tvAiScanStatus.text = "${estimation.summaryMessage}$warn"
                binding.tvAiScanStatus.setBackgroundColor(
                    ContextCompat.getColor(
                        this@MeasurementFormActivity,
                        if (estimation.fullBodyDetected) R.color.status_success_bg else R.color.status_warning_bg
                    )
                )
                binding.tvAiScanStatus.setTextColor(
                    ContextCompat.getColor(
                        this@MeasurementFormActivity,
                        if (estimation.fullBodyDetected) R.color.status_success else R.color.accent_gold_dark
                    )
                )
                applyExtractedMeasurements(estimation.measurementsCm)
                showSnackbar("Measurements auto-filled from photo! Tap 'Save & Generate Dress Pattern' to view pattern.")
            }.onFailure { err ->
                binding.ivCapturedPhoto.visibility = View.VISIBLE
                binding.ivCapturedPhoto.setImageURI(uri)
                binding.tvAiScanStatus.text = err.localizedMessage ?: "Could not extract measurements from photo."
                binding.tvAiScanStatus.setBackgroundColor(
                    ContextCompat.getColor(this@MeasurementFormActivity, R.color.status_error_bg)
                )
                binding.tvAiScanStatus.setTextColor(
                    ContextCompat.getColor(this@MeasurementFormActivity, R.color.status_error)
                )
                showSnackbar(err.localizedMessage ?: "Pose detection failed.")
            }
        }
    }

    private fun applyExtractedMeasurements(cmMap: Map<String, Double>) {
        cmMap.forEach { (key, valueCm) ->
            val converted = FormatUtils.convertValue(valueCm, BodyMeasurement.UNIT_CM, currentUnit)
            val formatted = FormatUtils.formatDecimal(converted)
            dynamicFieldValuesCache[key] = formatted
            dynamicFieldInputs[key]?.second?.setText(formatted)
        }
    }

    private fun loadInitialData() {
        val preselectedCustomerId = intent.getStringExtra(EXTRA_CUSTOMER_ID)
        val measurementId = intent.getStringExtra(EXTRA_MEASUREMENT_ID)

        showLoading("Loading…")
        lifecycleScope.launch {
            if (!customerMode) {
                val custResult = customerRepository.getCustomers()
                custResult.onSuccess { list ->
                    customers = list
                    val names = list.map { "${it.fullName} (${it.phone})" }
                    binding.actvCustomer.setAdapter(
                        ArrayAdapter(this@MeasurementFormActivity, android.R.layout.simple_dropdown_item_1line, names)
                    )
                    binding.actvCustomer.setOnItemClickListener { _, _, position, _ ->
                        selectedCustomer = customers.getOrNull(position)
                        binding.tilCustomer.error = null
                    }

                    if (!preselectedCustomerId.isNullOrBlank()) {
                        selectedCustomer = customers.firstOrNull { it.customerId == preselectedCustomerId }
                        selectedCustomer?.let {
                            binding.actvCustomer.setText("${it.fullName} (${it.phone})", false)
                        }
                    }
                }.onFailure { err ->
                    showSnackbar(err.localizedMessage ?: "Failed to load customers.")
                }
            }

            if (!measurementId.isNullOrBlank()) {
                binding.toolbar.title = "Edit Measurements"
                val measResult = measurementRepository.getMeasurementById(measurementId)
                measResult.onSuccess { existing ->
                    populateFromExisting(existing)
                }.onFailure { err ->
                    showSnackbar(err.localizedMessage ?: "Failed to load measurement.")
                }
            }
            hideLoading()
        }
    }

    private fun populateFromExisting(existing: BodyMeasurement) {
        editingMeasurement = existing
        binding.etProfileName.setText(existing.profileName)
        binding.cbConfirmMeasurements.isChecked = existing.customerConfirmed
        if (!customerMode) {
            selectedCustomer = customers.firstOrNull { it.customerId == existing.customerId }
            selectedCustomer?.let {
                binding.actvCustomer.setText("${it.fullName} (${it.phone})", false)
            }
        }

        currentUnit = if (existing.unit.equals(BodyMeasurement.UNIT_CM, true)) {
            binding.toggleUnit.check(R.id.btnUnitCm)
            BodyMeasurement.UNIT_CM
        } else {
            binding.toggleUnit.check(R.id.btnUnitInches)
            BodyMeasurement.UNIT_INCHES
        }

        selectedCategory = GarmentCategory.fromNameOrId(existing.garmentType)
        binding.actvGarmentType.setText(selectedCategory.displayName, false)
        if (selectedCategory.supportsCustomName) {
            binding.tilCustomGarmentName.visibility = View.VISIBLE
            binding.etCustomGarmentName.setText(existing.garmentType)
        }

        dynamicFieldValuesCache.clear()
        existing.fields.forEach { (k, v) ->
            dynamicFieldValuesCache[k] = FormatUtils.formatDecimal(v)
        }
        renderGarmentFields(selectedCategory)

        binding.containerCustomFields.removeAllViews()
        customRows.clear()
        existing.customFields.forEach { (k, v) ->
            addCustomFieldRow(k, FormatUtils.formatDecimal(v))
        }
        binding.etMeasurementNotes.setText(existing.notes)
    }

    private fun renderGarmentFields(category: GarmentCategory) {
        dynamicFieldInputs.forEach { (key, pair) ->
            val currentText = pair.second.text?.toString()?.trim().orEmpty()
            if (currentText.isNotEmpty()) {
                dynamicFieldValuesCache[key] = currentText
            }
        }

        binding.containerDynamicFields.removeAllViews()
        dynamicFieldInputs.clear()

        binding.tvMeasurementSectionTitle.text = "${category.displayName} Measurements"
        category.fields.forEach { spec ->
            addDynamicField(spec)
        }
    }

    private fun addDynamicField(spec: MeasurementFieldSpec) {
        val layout = TextInputLayout(
            this,
            null,
            com.google.android.material.R.style.Widget_Material3_TextInputLayout_OutlinedBox
        ).apply {
            val reqMark = if (spec.required) " *" else " (Optional)"
            hint = "${spec.label} ($currentUnit)$reqMark"
            isErrorEnabled = true
            setBoxCornerRadii(24f, 24f, 24f, 24f)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = 8 }
        }

        val editText = TextInputEditText(layout.context).apply {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            maxLines = 1
            dynamicFieldValuesCache[spec.key]?.let { setText(it) }
        }
        layout.addView(editText)
        binding.containerDynamicFields.addView(layout)
        dynamicFieldInputs[spec.key] = layout to editText
    }

    private fun updateFieldHints() {
        selectedCategory.fields.forEach { spec ->
            val pair = dynamicFieldInputs[spec.key] ?: return@forEach
            val reqMark = if (spec.required) " *" else " (Optional)"
            pair.first.hint = "${spec.label} ($currentUnit)$reqMark"
        }
    }

    private fun convertDisplayedValues(fromUnit: String, toUnit: String) {
        dynamicFieldInputs.values.forEach { (_, et) ->
            val raw = et.text?.toString()?.trim()?.toDoubleOrNull()
            if (raw != null && raw > 0.0) {
                val converted = FormatUtils.convertValue(raw, fromUnit, toUnit)
                et.setText(FormatUtils.formatDecimal(converted))
            }
        }
        customRows.forEach { row ->
            val raw = row.etCustomValue.text?.toString()?.trim()?.toDoubleOrNull()
            if (raw != null && raw > 0.0) {
                val converted = FormatUtils.convertValue(raw, fromUnit, toUnit)
                row.etCustomValue.setText(FormatUtils.formatDecimal(converted))
            }
        }
    }

    private fun addCustomFieldRow(name: String, value: String) {
        val rowBinding = ItemCustomMeasurementRowBinding.inflate(
            LayoutInflater.from(this),
            binding.containerCustomFields,
            false
        )
        rowBinding.etCustomLabel.setText(name)
        rowBinding.etCustomValue.setText(value)
        rowBinding.btnRemoveCustomField.setOnClickListener {
            binding.containerCustomFields.removeView(rowBinding.root)
            customRows.remove(rowBinding)
        }
        binding.containerCustomFields.addView(rowBinding.root)
        customRows.add(rowBinding)
    }

    private fun saveMeasurement(openPatternAfterSave: Boolean) {
        val customer = selectedCustomer
        if (customer == null) {
            binding.tilCustomer.error = "Please select a customer"
            if (!openPatternAfterSave) return
        } else {
            binding.tilCustomer.error = null
        }

        val garmentDisplay = if (selectedCategory.supportsCustomName) {
            val customName = binding.etCustomGarmentName.text?.toString()?.trim().orEmpty()
            if (customName.isEmpty()) {
                binding.tilCustomGarmentName.error = "Enter custom garment name"
                return
            }
            binding.tilCustomGarmentName.error = null
            customName
        } else {
            selectedCategory.displayName
        }

        val collectedFields = linkedMapOf<String, Double>()
        var valid = true

        selectedCategory.fields.forEach { spec ->
            val (til, et) = dynamicFieldInputs[spec.key] ?: return@forEach
            til.error = null
            val rawText = et.text?.toString()?.trim().orEmpty()
            if (rawText.isEmpty()) {
                if (spec.required) {
                    til.error = getString(R.string.error_field_required)
                    valid = false
                }
            } else {
                val numeric = rawText.toDoubleOrNull()
                if (!InputValidator.isValidMeasurementValue(numeric, currentUnit)) {
                    val maxTxt = if (currentUnit == BodyMeasurement.UNIT_CM) "300 cm" else "120 in"
                    til.error = "Enter a valid number (0 - $maxTxt)"
                    valid = false
                } else if (numeric != null) {
                    collectedFields[spec.key] = numeric
                }
            }
        }

        val collectedCustom = linkedMapOf<String, Double>()
        customRows.forEach { row ->
            row.tilCustomLabel.error = null
            row.tilCustomValue.error = null
            val label = row.etCustomLabel.text?.toString()?.trim().orEmpty()
            val valStr = row.etCustomValue.text?.toString()?.trim().orEmpty()
            if (label.isNotEmpty() || valStr.isNotEmpty()) {
                if (label.isEmpty()) {
                    row.tilCustomLabel.error = "Required"
                    valid = false
                }
                val num = valStr.toDoubleOrNull()
                if (!InputValidator.isValidMeasurementValue(num, currentUnit)) {
                    row.tilCustomValue.error = "Invalid"
                    valid = false
                } else if (label.isNotEmpty() && num != null) {
                    collectedCustom[label] = num
                }
            }
        }

        if (collectedFields.isEmpty() && collectedCustom.isEmpty()) {
            showSnackbar("Take/upload a photo or enter at least one valid measurement.")
            return
        }

        if (!valid) return

        if (customerMode && !binding.cbConfirmMeasurements.isChecked) {
            showSnackbar("Please tick confirmation checkbox after reviewing your measurements.")
            return
        }

        // If user wants pattern immediately without selecting a customer yet, open PatternStudio directly
        if (customer == null && openPatternAfterSave) {
            val previewMeasurement = BodyMeasurement(
                profileName = binding.etProfileName.text?.toString()?.trim().orEmpty()
                    .ifBlank { "My $garmentDisplay Measurements" },
                garmentType = garmentDisplay,
                unit = currentUnit,
                fields = collectedFields + buildHeightAndArmExtras(),
                aiEstimatedFields = lastExtractedCm,
                customFields = collectedCustom,
                captureMode = lastCaptureMode,
                aiConfidence = lastConfidence,
                calibrationNote = lastCalibrationNote,
                customerConfirmed = binding.cbConfirmMeasurements.isChecked
            )
            startActivity(
                Intent(this, PatternStudioActivity::class.java)
                    .putExtra(PatternStudioActivity.EXTRA_MEASUREMENT, previewMeasurement)
            )
            return
        }

        val safeCustomer = customer ?: return
        val base = editingMeasurement ?: BodyMeasurement()
        val heightVal = binding.etCustomerHeightCm.text?.toString()?.trim()?.toDoubleOrNull() ?: base.heightCm
        val record = base.copy(
            profileName = binding.etProfileName.text?.toString()?.trim().orEmpty()
                .ifBlank { "My $garmentDisplay Measurements" },
            customerId = safeCustomer.customerId,
            customerName = safeCustomer.fullName,
            garmentType = garmentDisplay,
            unit = currentUnit,
            heightCm = heightVal,
            fields = collectedFields,
            aiEstimatedFields = if (lastExtractedCm.isNotEmpty()) lastExtractedCm else base.aiEstimatedFields,
            confidenceValues = if (lastConfidenceMap.isNotEmpty()) lastConfidenceMap else base.confidenceValues,
            errorRanges = if (lastErrorRangesMap.isNotEmpty()) lastErrorRangesMap else base.errorRanges,
            customFields = collectedCustom,
            captureMode = if (lastExtractedCm.isNotEmpty()) lastCaptureMode else base.captureMode,
            measurementSource = if (lastExtractedCm.isNotEmpty()) "${lastModelVersion.ifBlank { "AI" }} + Customer Confirmed" else "Manual Tape",
            modelVersion = lastModelVersion.ifBlank { base.modelVersion },
            aiConfidence = if (lastConfidence > 0.0) lastConfidence else base.aiConfidence,
            calibrationNote = lastCalibrationNote.ifBlank { base.calibrationNote },
            frontPhotoBase64 = lastFrontPhotoBase64.ifBlank { base.frontPhotoBase64 },
            sidePhotoBase64 = lastSidePhotoBase64.ifBlank { base.sidePhotoBase64 },
            customerConfirmed = binding.cbConfirmMeasurements.isChecked || !customerMode,
            notes = binding.etMeasurementNotes.text?.toString()?.trim().orEmpty()
        )

        showLoading("Saving measurements…")
        lifecycleScope.launch {
            var toSave = record
            if (lastFrontPhotoUri.isNotBlank()) {
                val url = com.tailortwins.viste.util.FirebaseStorageHelper.uploadImageUri(
                    this@MeasurementFormActivity,
                    Uri.parse(lastFrontPhotoUri),
                    "measurements/${safeCustomer.customerId}/front_${System.currentTimeMillis()}.jpg"
                )
                if (!url.isNullOrBlank()) toSave = toSave.copy(frontPhotoUrl = url)
            }
            if (lastSidePhotoUri.isNotBlank()) {
                val url = com.tailortwins.viste.util.FirebaseStorageHelper.uploadImageUri(
                    this@MeasurementFormActivity,
                    Uri.parse(lastSidePhotoUri),
                    "measurements/${safeCustomer.customerId}/side_${System.currentTimeMillis()}.jpg"
                )
                if (!url.isNullOrBlank()) toSave = toSave.copy(sidePhotoUrl = url)
            }
            val res = measurementRepository.saveMeasurement(toSave)
            hideLoading()
            res.onSuccess { saved ->
                showToast("Measurements saved")
                if (openPatternAfterSave) {
                    val enriched = saved.copy(fields = saved.fields + buildHeightAndArmExtras())
                    startActivity(
                        Intent(this@MeasurementFormActivity, PatternStudioActivity::class.java)
                            .putExtra(PatternStudioActivity.EXTRA_MEASUREMENT, enriched)
                    )
                }
                finish()
            }.onFailure { err ->
                showSnackbar(err.localizedMessage ?: "Failed to save measurements.")
            }
        }
    }

    private fun buildHeightAndArmExtras(): Map<String, Double> {
        val extras = mutableMapOf<String, Double>()
        val hCm = binding.etCustomerHeightCm.text?.toString()?.trim()?.toDoubleOrNull()
        if (hCm != null && hCm > 0) {
            extras["height"] = FormatUtils.convertValue(hCm, BodyMeasurement.UNIT_CM, currentUnit)
        }
        lastExtractedCm["upperArm"]?.let { uaCm ->
            extras["upperArm"] = FormatUtils.convertValue(uaCm, BodyMeasurement.UNIT_CM, currentUnit)
        }
        return extras
    }

    companion object {
        const val EXTRA_CUSTOMER_ID = "extra_customer_id"
        const val EXTRA_MEASUREMENT_ID = "extra_measurement_id"
        const val EXTRA_CUSTOMER_MODE = "extra_customer_mode"
        const val EXTRA_GARMENT_NAME = "extra_garment_name"
    }
}
