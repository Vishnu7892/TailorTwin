package com.tailortwins.viste.ui.pattern

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.ArrayAdapter
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.lifecycleScope
import com.tailortwins.viste.R
import com.tailortwins.viste.data.remote.FabricRequest
import com.tailortwins.viste.data.remote.PatternRequest
import com.tailortwins.viste.data.repository.BackendRepository
import com.tailortwins.viste.databinding.ActivityPatternStudioBinding
import com.tailortwins.viste.model.BodyMeasurement
import com.tailortwins.viste.model.TailoringOrder
import com.tailortwins.viste.ui.common.BaseActivity
import com.tailortwins.viste.ui.common.PdfViewerActivity
import com.tailortwins.viste.ui.measurement.CameraScanActivity
import com.tailortwins.viste.util.FormatUtils
import com.tailortwins.viste.util.InputValidator
import com.tailortwins.viste.util.LocalPatternDraftGenerator
import com.tailortwins.viste.util.PdfDocumentHelper
import com.tailortwins.viste.util.PoseMeasurementEstimator
import com.tailortwins.viste.util.SessionManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class PatternStudioActivity : BaseActivity() {

    private lateinit var binding: ActivityPatternStudioBinding
    private lateinit var backendRepository: BackendRepository
    private val supportedGarments = listOf("blouse", "kurta", "salwar")

    private val cameraScanLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == RESULT_OK && result.data != null) {
                applyScanIntent(result.data!!)
            }
        }

    private val pickImageLauncher =
        registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            if (uri != null) {
                scanPhotoAndDraftPattern(uri)
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityPatternStudioBinding.inflate(layoutInflater)
        setContentView(binding.root)

        backendRepository = BackendRepository(this)
        binding.toolbar.setNavigationOnClickListener { finish() }

        binding.actvGarment.setAdapter(
            ArrayAdapter(this, android.R.layout.simple_dropdown_item_1line, supportedGarments)
        )
        binding.actvGarment.setText("blouse", false)
        binding.actvGarment.setOnItemClickListener { _, _, _, _ ->
            refreshLocalBlueprintAndSpecs()
        }

        prefillFromExtras()
        refreshLocalBlueprintAndSpecs()

        binding.btnStudioTakePhoto.setOnClickListener {
            val heightCm = binding.etHeightCm.text?.toString()?.trim()?.toDoubleOrNull()
            if (heightCm == null || heightCm < 100.0 || heightCm > 230.0) {
                binding.etHeightCm.error = "Please enter your actual height."
                showSnackbar("Please enter your actual height (100 - 230 cm).")
                return@setOnClickListener
            }
            binding.etHeightCm.error = null
            val scanIntent = Intent(this, CameraScanActivity::class.java).apply {
                putExtra(CameraScanActivity.EXTRA_RETURN_RESULT, true)
                putExtra(CameraScanActivity.EXTRA_HEIGHT_CM, heightCm)
            }
            cameraScanLauncher.launch(scanIntent)
        }
        binding.btnStudioPickPhoto.setOnClickListener {
            val heightCm = binding.etHeightCm.text?.toString()?.trim()?.toDoubleOrNull()
            if (heightCm == null || heightCm < 100.0 || heightCm > 230.0) {
                binding.etHeightCm.error = "Please enter your actual height."
                showSnackbar("Please enter your actual height (100 - 230 cm).")
                return@setOnClickListener
            }
            binding.etHeightCm.error = null
            pickImageLauncher.launch("image/*")
        }

        binding.btnCalcFabric.setOnClickListener { runFabricEstimate() }
        binding.btnCalcPattern.setOnClickListener { runPatternGeneration() }
        binding.btnDownloadPdf.setOnClickListener { runPdfDownload() }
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

        val previewUriStr = data.getStringExtra(CameraScanActivity.EXTRA_ANNOTATED_URI)
            ?: data.getStringExtra(CameraScanActivity.EXTRA_PHOTO_URI)
        if (!previewUriStr.isNullOrBlank()) {
            binding.ivStudioScanPreview.visibility = View.VISIBLE
            binding.ivStudioScanPreview.setImageURI(Uri.parse(previewUriStr))
        }

        val fullBody = data.getBooleanExtra(CameraScanActivity.EXTRA_FULL_BODY, false)
        binding.tvStudioScanStatus.text = data.getStringExtra(CameraScanActivity.EXTRA_SUMMARY)
            ?: "AI scan complete. Blueprint updated."
        binding.tvStudioScanStatus.setBackgroundColor(
            ContextCompat.getColor(
                this,
                if (fullBody) R.color.status_success_bg else R.color.status_warning_bg
            )
        )
        binding.tvStudioScanStatus.setTextColor(
            ContextCompat.getColor(
                this,
                if (fullBody) R.color.status_success else R.color.accent_gold_dark
            )
        )

        prefillMeasurementMap(extracted, BodyMeasurement.UNIT_CM)
        runPatternGeneration()
    }

    private fun scanPhotoAndDraftPattern(uri: Uri) {
        val heightCm = binding.etHeightCm.text?.toString()?.trim()?.toDoubleOrNull()
        if (heightCm == null || heightCm < 100.0 || heightCm > 230.0) {
            binding.etHeightCm.error = "Please enter your actual height."
            showSnackbar("Please enter your actual height.")
            return
        }
        val safeHeight = heightCm
        binding.etHeightCm.setText(FormatUtils.formatDecimal(safeHeight))

        showLoading("Detecting body landmarks & drafting dress pattern…")
        lifecycleScope.launch {
            val result = PoseMeasurementEstimator.estimateFromImageUri(
                context = this@PatternStudioActivity,
                imageUri = uri,
                userHeightCm = safeHeight
            )
            hideLoading()

            result.onSuccess { estimation ->
                binding.ivStudioScanPreview.visibility = View.VISIBLE
                binding.ivStudioScanPreview.setImageBitmap(estimation.annotatedBitmap)
                binding.tvStudioScanStatus.text = estimation.summaryMessage
                binding.tvStudioScanStatus.setBackgroundColor(
                    ContextCompat.getColor(
                        this@PatternStudioActivity,
                        if (estimation.fullBodyDetected) R.color.status_success_bg else R.color.status_warning_bg
                    )
                )
                binding.tvStudioScanStatus.setTextColor(
                    ContextCompat.getColor(
                        this@PatternStudioActivity,
                        if (estimation.fullBodyDetected) R.color.status_success else R.color.accent_gold_dark
                    )
                )

                prefillMeasurementMap(estimation.measurementsCm, BodyMeasurement.UNIT_CM)
                runPatternGeneration()
            }.onFailure { err ->
                binding.ivStudioScanPreview.visibility = View.VISIBLE
                binding.ivStudioScanPreview.setImageURI(uri)
                binding.tvStudioScanStatus.text = err.localizedMessage ?: "Pose detection failed."
                binding.tvStudioScanStatus.setBackgroundColor(
                    ContextCompat.getColor(this@PatternStudioActivity, R.color.status_error_bg)
                )
                binding.tvStudioScanStatus.setTextColor(
                    ContextCompat.getColor(this@PatternStudioActivity, R.color.status_error)
                )
                showSnackbar(err.localizedMessage ?: "Could not extract measurements from photo.")
            }
        }
    }

    private fun prefillFromExtras() {
        val measurement = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getSerializableExtra(EXTRA_MEASUREMENT, BodyMeasurement::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getSerializableExtra(EXTRA_MEASUREMENT) as? BodyMeasurement
        }
        val order = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getSerializableExtra(EXTRA_ORDER, TailoringOrder::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getSerializableExtra(EXTRA_ORDER) as? TailoringOrder
        }

        if (measurement != null) {
            val g = mapGarment(measurement.garmentType)
            binding.actvGarment.setText(g, false)
            prefillMeasurementMap(measurement.fields, measurement.unit)
            binding.tvStudioScanStatus.text =
                "Loaded measurements from ${measurement.garmentType} (${measurement.unit}). Blueprint drafted automatically."
        } else if (order != null) {
            val g = mapGarment(order.garmentType)
            binding.actvGarment.setText(g, false)
            prefillMeasurementMap(order.measurementSnapshot, order.measurementUnit)
            binding.tvStudioScanStatus.text =
                "Loaded order measurements for ${order.customerName}. Blueprint drafted automatically."
        }
    }

    private fun mapGarment(raw: String): String {
        val low = raw.lowercase()
        return when {
            low.contains("kurta") -> "kurta"
            low.contains("salwar") || low.contains("churidar") -> "salwar"
            else -> "blouse"
        }
    }

    private fun prefillMeasurementMap(values: Map<String, Double>, unit: String) {
        fun cmOrNull(key: String): String? {
            val v = values[key] ?: return null
            return FormatUtils.formatDecimal(FormatUtils.toCm(v, unit))
        }
        cmOrNull("height")?.let { binding.etHeightCm.setText(it) }
        cmOrNull("bust")?.let { binding.etBustCm.setText(it) }
        cmOrNull("waist")?.let { binding.etWaistCm.setText(it) }
        cmOrNull("hip")?.let { binding.etHipCm.setText(it) }
        cmOrNull("shoulder")?.let { binding.etShoulderCm.setText(it) }
        (cmOrNull("sleeveLength") ?: cmOrNull("sleeve"))?.let { binding.etSleeveCm.setText(it) }
        cmOrNull("armhole")?.let { binding.etArmholeCm.setText(it) }
        cmOrNull("neck")?.let { binding.etNeckCm.setText(it) }
        cmOrNull("upperArm")?.let { binding.etUpperArmCm.setText(it) }
    }

    private fun buildPatternRequest(): PatternRequest? {
        val fields = listOf(
            binding.etHeightCm,
            binding.etBustCm,
            binding.etWaistCm,
            binding.etHipCm,
            binding.etShoulderCm,
            binding.etSleeveCm,
            binding.etArmholeCm,
            binding.etNeckCm,
            binding.etUpperArmCm
        )
        for (field in fields) {
            if (!InputValidator.isPositiveNumber(field.text?.toString())) {
                field.error = "Required > 0"
                return null
            }
            field.error = null
        }

        val garment = binding.actvGarment.text?.toString()?.trim()?.lowercase().orEmpty()
            .takeIf { it in supportedGarments } ?: "blouse"

        return PatternRequest(
            garment = garment,
            height = binding.etHeightCm.text.toString().toDouble(),
            bust = binding.etBustCm.text.toString().toDouble(),
            waist = binding.etWaistCm.text.toString().toDouble(),
            hip = binding.etHipCm.text.toString().toDouble(),
            shoulder = binding.etShoulderCm.text.toString().toDouble(),
            sleeve = binding.etSleeveCm.text.toString().toDouble(),
            armhole = binding.etArmholeCm.text.toString().toDouble(),
            neck = binding.etNeckCm.text.toString().toDouble(),
            upperArm = binding.etUpperArmCm.text.toString().toDouble()
        )
    }

    private fun refreshLocalBlueprintAndSpecs() {
        val req = buildPatternRequest() ?: return
        val fabricWidth = binding.etFabricWidthCm.text?.toString()?.toDoubleOrNull() ?: 150.0
        val draft = LocalPatternDraftGenerator.calculateDraft(req, fabricWidth)
        binding.patternBlueprintView.setPatternDraft(draft)
        binding.tvStudioOutput.text = buildString {
            append("On-Device Pattern Draft (${draft.garment.uppercase()})\n")
            append("• Bust Width (+ease/4): ${draft.bustWidthCm} cm\n")
            append("• Waist Width (+ease/4): ${draft.waistWidthCm} cm\n")
            append("• Hip Width (+ease/4): ${draft.hipWidthCm} cm\n")
            append("• Garment Length: ${draft.garmentLengthCm} cm\n")
            append("• Half Shoulder: ${draft.shoulderHalfCm} cm | Armhole Depth: ${draft.armholeDepthCm} cm\n")
            append("• Sleeve Length: ${draft.sleeveLengthCm} cm | Seam Allowance: ${draft.seamAllowanceCm} cm\n")
            append("• Estimated Fabric (${draft.fabricWidthCm} cm width): ${draft.fabricMetres} metres")
        }
    }

    private fun runFabricEstimate() {
        val req = buildPatternRequest() ?: return
        val fabricWidth = binding.etFabricWidthCm.text?.toString()?.toDoubleOrNull() ?: 150.0
        if (fabricWidth <= 0.0) {
            binding.etFabricWidthCm.error = "Must be > 0"
            return
        }

        val localDraft = LocalPatternDraftGenerator.calculateDraft(req, fabricWidth)
        binding.patternBlueprintView.setPatternDraft(localDraft)

        showLoading("Calculating fabric requirement…")
        lifecycleScope.launch {
            val res = backendRepository.calculateFabric(
                FabricRequest(
                    garment = req.garment,
                    height = req.height,
                    bust = req.bust,
                    waist = req.waist,
                    hip = req.hip,
                    fabricWidth = fabricWidth
                )
            )
            hideLoading()
            res.onSuccess { data ->
                binding.tvStudioOutput.text = buildString {
                    append("Fabric Estimate — FastAPI (${data.garment.uppercase()})\n")
                    append("Fabric Width: ${data.fabricWidthCm} cm\n")
                    append("Estimated Fabric Required: ${data.fabricRequiredMetres} metres")
                }
            }.onFailure {
                binding.tvStudioOutput.text = buildString {
                    append("Fabric Estimate — On-Device Draft (${localDraft.garment.uppercase()})\n")
                    append("Fabric Width: ${localDraft.fabricWidthCm} cm\n")
                    append("Estimated Fabric Required: ${localDraft.fabricMetres} metres\n")
                    append("(FastAPI server offline — calculated locally)")
                }
            }
        }
    }

    private fun runPatternGeneration() {
        val req = buildPatternRequest() ?: return
        val fabricWidth = binding.etFabricWidthCm.text?.toString()?.toDoubleOrNull() ?: 150.0
        val localDraft = LocalPatternDraftGenerator.calculateDraft(req, fabricWidth)
        binding.patternBlueprintView.setPatternDraft(localDraft)

        showLoading("Drafting pattern blueprint…")
        lifecycleScope.launch {
            val res = backendRepository.generatePattern(req)
            hideLoading()
            res.onSuccess { data ->
                binding.tvStudioOutput.text = buildString {
                    append("Pattern Dimensions — FastAPI (${data.garment.uppercase()})\n\n")
                    data.patternDimensionsCm.forEach { (k, v) ->
                        append("• $k: $v cm\n")
                    }
                    append("\n• Estimated Fabric: ${localDraft.fabricMetres} metres")
                }
            }.onFailure {
                refreshLocalBlueprintAndSpecs()
            }
        }
    }

    private fun runPdfDownload() {
        val req = buildPatternRequest() ?: return
        val fabricWidth = binding.etFabricWidthCm.text?.toString()?.toDoubleOrNull() ?: 150.0
        val localDraft = LocalPatternDraftGenerator.calculateDraft(req, fabricWidth)
        binding.patternBlueprintView.setPatternDraft(localDraft)

        showLoading("Generating printable pattern PDF…")
        lifecycleScope.launch {
            val res = backendRepository.downloadPatternPdf(req)
            val generatedFile = withContext(Dispatchers.IO) {
                res.getOrElse {
                    LocalPatternDraftGenerator.generatePatternPdfFile(
                        context = this@PatternStudioActivity,
                        request = req,
                        fabricWidthCm = fabricWidth
                    )
                }
            }
            val saved = withContext(Dispatchers.IO) {
                PdfDocumentHelper.savePdfToDownloads(
                    context = this@PatternStudioActivity,
                    sourceFile = generatedFile,
                    displayFileName = generatedFile.name
                )
            }
            hideLoading()
            val sourceLabel = if (res.isSuccess) "FastAPI Backend" else "On-Device Generator"
            binding.tvStudioOutput.text =
                "Pattern PDF downloaded ($sourceLabel)\nSaved to: ${saved.publicDisplayPath}\nFile size: ${saved.internalFile.length()} bytes\nEstimated Fabric: ${localDraft.fabricMetres} m"
            openPdfFile(saved.internalFile, saved.publicDisplayPath, "${req.garment.uppercase()} Pattern PDF")
        }
    }

    private fun openPdfFile(internalFile: File, publicDisplayPath: String, title: String) {
        showSnackbar("PDF downloaded to $publicDisplayPath")
        startActivity(
            PdfViewerActivity.createIntent(
                context = this,
                internalFile = internalFile,
                publicDisplayPath = publicDisplayPath,
                title = title
            )
        )
    }

    companion object {
        const val EXTRA_MEASUREMENT = "extra_measurement"
        const val EXTRA_ORDER = "extra_order"
    }
}
