package com.tailortwins.viste.ui.measurement

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.view.View
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.lifecycleScope
import com.tailortwins.viste.databinding.ActivityCameraScanBinding
import com.tailortwins.viste.ui.common.BaseActivity
import com.tailortwins.viste.util.FormatUtils
import com.tailortwins.viste.util.PoseMeasurementEstimator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

class CameraScanActivity : BaseActivity() {

    private lateinit var binding: ActivityCameraScanBinding
    private var imageCapture: ImageCapture? = null
    private var cameraProvider: ProcessCameraProvider? = null
    private var lensFacing: Int = CameraSelector.LENS_FACING_BACK
    private var hasBackCamera = false
    private var hasFrontCamera = false
    private var frontPhotoUri: Uri? = null
    private var awaitingSidePhoto: Boolean = false

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) {
                startCamera()
            } else {
                showCameraUnavailable("Camera permission denied. Grant Camera permission or use Gallery.")
            }
        }

    private val galleryLauncher =
        registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            if (uri != null) {
                handleCapturedOrPickedUri(uri)
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityCameraScanBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val initialHeight = intent.getDoubleExtra(EXTRA_HEIGHT_CM, 0.0)
        if (initialHeight in 100.0..230.0) {
            binding.etScanHeightCm.setText(FormatUtils.formatDecimal(initialHeight))
        }

        binding.btnClose.setOnClickListener { finish() }
        binding.btnPickGallery.setOnClickListener {
            if (requireValidHeightCm() != null) {
                galleryLauncher.launch("image/*")
            }
        }
        binding.btnRetryCamera.setOnClickListener { ensurePermissionAndStartCamera() }
        binding.btnFlipCamera.setOnClickListener { toggleCameraLens() }
        binding.btnCapture.setOnClickListener {
            if (requireValidHeightCm() != null) {
                capturePhoto()
            }
        }
        binding.btnSkipSide.setOnClickListener {
            frontPhotoUri?.let { analyzePhotos(it, null) }
        }

        updateStepUi()
        ensurePermissionAndStartCamera()
    }

    private fun updateStepUi() {
        if (!awaitingSidePhoto) {
            binding.tvScanGuide.text = "Step 1/2: Stand straight facing camera (full body in frame)"
            binding.btnCapture.text = "Capture Front"
            binding.btnSkipSide.visibility = View.GONE
        } else {
            binding.tvScanGuide.text = "Step 2/2: Turn 90° sideways for depth calibration (recommended)"
            binding.btnCapture.text = "Capture Side"
            binding.btnSkipSide.visibility = View.VISIBLE
        }
    }

    private fun ensurePermissionAndStartCamera() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED
        ) {
            startCamera()
        } else {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    private fun startCamera() {
        binding.layoutCameraError.visibility = View.GONE
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            try {
                val provider = future.get()
                cameraProvider = provider

                hasBackCamera = runCatching {
                    provider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA)
                }.getOrDefault(false)
                hasFrontCamera = runCatching {
                    provider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA)
                }.getOrDefault(false)

                if (!hasBackCamera && !hasFrontCamera) {
                    showCameraUnavailable("No camera hardware found. Use Gallery to select a customer photo.")
                    return@addListener
                }

                if (lensFacing == CameraSelector.LENS_FACING_BACK && !hasBackCamera && hasFrontCamera) {
                    lensFacing = CameraSelector.LENS_FACING_FRONT
                } else if (lensFacing == CameraSelector.LENS_FACING_FRONT && !hasFrontCamera && hasBackCamera) {
                    lensFacing = CameraSelector.LENS_FACING_BACK
                }

                binding.btnFlipCamera.visibility =
                    if (hasBackCamera && hasFrontCamera) View.VISIBLE else View.GONE

                bindUseCases(provider)
            } catch (e: Exception) {
                showCameraUnavailable("Unable to start camera: ${e.localizedMessage ?: "unknown error"}")
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun bindUseCases(provider: ProcessCameraProvider) {
        val preview = Preview.Builder().build().also {
            it.surfaceProvider = binding.previewView.surfaceProvider
        }

        val capture = ImageCapture.Builder()
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
            .build()
        imageCapture = capture

        val selector = CameraSelector.Builder()
            .requireLensFacing(lensFacing)
            .build()

        provider.unbindAll()
        provider.bindToLifecycle(this, selector, preview, capture)
        binding.btnCapture.isEnabled = true
    }

    private fun toggleCameraLens() {
        val provider = cameraProvider ?: return
        if (!hasBackCamera || !hasFrontCamera) return
        lensFacing = if (lensFacing == CameraSelector.LENS_FACING_BACK) {
            CameraSelector.LENS_FACING_FRONT
        } else {
            CameraSelector.LENS_FACING_BACK
        }
        try {
            bindUseCases(provider)
        } catch (e: Exception) {
            showSnackbar("Failed to switch camera: ${e.localizedMessage}")
        }
    }

    private fun showCameraUnavailable(message: String) {
        binding.layoutCameraError.visibility = View.VISIBLE
        binding.tvCameraError.text = message
        binding.btnCapture.isEnabled = false
    }

    private fun capturePhoto() {
        val capture = imageCapture
        if (capture == null) {
            showSnackbar("Camera not ready yet. You can also use Gallery.")
            return
        }

        val capturesDir = File(cacheDir, "captures").apply { mkdirs() }
        val outFile = File(capturesDir, "cam_${System.currentTimeMillis()}.jpg")
        val outputOptions = ImageCapture.OutputFileOptions.Builder(outFile).build()

        binding.layoutProcessing.visibility = View.VISIBLE
        binding.tvProcessingStatus.text = "Capturing photo…"

        capture.takePicture(
            outputOptions,
            ContextCompat.getMainExecutor(this),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                    binding.layoutProcessing.visibility = View.GONE
                    val uri = FileProvider.getUriForFile(
                        this@CameraScanActivity,
                        "${packageName}.fileprovider",
                        outFile
                    )
                    handleCapturedOrPickedUri(uri)
                }

                override fun onError(exception: ImageCaptureException) {
                    binding.layoutProcessing.visibility = View.GONE
                    showSnackbar("Capture failed: ${exception.localizedMessage ?: "try again or use Gallery"}")
                }
            }
        )
    }

    private fun handleCapturedOrPickedUri(imageUri: Uri) {
        if (!awaitingSidePhoto) {
            frontPhotoUri = imageUri
            awaitingSidePhoto = true
            updateStepUi()
            showSnackbar("Front photo captured! Now capture Side view (Step 2/2) or tap Skip Side.")
        } else {
            val front = frontPhotoUri ?: imageUri
            analyzePhotos(front, imageUri)
        }
    }

    private fun requireValidHeightCm(): Double? {
        val raw = binding.etScanHeightCm.text?.toString()?.trim()?.toDoubleOrNull()
        if (raw == null || raw < 100.0 || raw > 230.0) {
            binding.etScanHeightCm.error = "Please enter your actual height."
            showSnackbar("Please enter your actual height (100 - 230 cm).")
            return null
        }
        binding.etScanHeightCm.error = null
        return raw
    }

    private fun analyzePhotos(frontUri: Uri, sideUri: Uri?) {
        val heightCm = requireValidHeightCm() ?: return

        binding.layoutProcessing.visibility = View.VISIBLE
        binding.tvProcessingStatus.text = if (sideUri != null) {
            "Analyzing Front + Side views & calibrating cm measurements…"
        } else {
            "Analyzing body landmarks & estimating cm measurements…"
        }

        lifecycleScope.launch {
            val result = PoseMeasurementEstimator.estimateFromFrontAndSideUris(
                context = this@CameraScanActivity,
                frontUri = frontUri,
                sideUri = sideUri,
                userHeightCm = heightCm
            )

            result.onSuccess { estimation ->
                val annotatedUri = saveAnnotatedBitmap(estimation.annotatedBitmap)
                binding.layoutProcessing.visibility = View.GONE

                val returnResult = intent.getBooleanExtra(EXTRA_RETURN_RESULT, true)
                val extractedMap = HashMap(estimation.measurementsCm)

                if (returnResult) {
                    val data = Intent().apply {
                        putExtra(EXTRA_PHOTO_URI, frontUri.toString())
                        sideUri?.let { putExtra(EXTRA_SIDE_PHOTO_URI, it.toString()) }
                        putExtra(EXTRA_ANNOTATED_URI, annotatedUri?.toString())
                        putExtra(EXTRA_EXTRACTED_CM, extractedMap)
                        putExtra(EXTRA_CONFIDENCE_MAP, HashMap(estimation.confidenceValues))
                        putExtra(EXTRA_ERROR_RANGES_MAP, HashMap(estimation.errorRangesCm))
                        putExtra(EXTRA_MODEL_VERSION, estimation.modelVersion)
                        putExtra(EXTRA_CONFIDENCE, estimation.confidence)
                        putExtra(EXTRA_FULL_BODY, estimation.fullBodyDetected)
                        putExtra(EXTRA_CAPTURE_MODE, estimation.captureMode)
                        putStringArrayListExtra(EXTRA_WARNINGS, ArrayList(estimation.warnings))
                        putExtra(EXTRA_SUMMARY, estimation.summaryMessage)
                        putExtra(EXTRA_HEIGHT_CM, heightCm)
                    }
                    setResult(RESULT_OK, data)
                    finish()
                } else {
                    val customerMode = intent.getBooleanExtra(MeasurementFormActivity.EXTRA_CUSTOMER_MODE, false)
                    val next = Intent(this@CameraScanActivity, MeasurementFormActivity::class.java).apply {
                        putExtra(EXTRA_PHOTO_URI, frontUri.toString())
                        sideUri?.let { putExtra(EXTRA_SIDE_PHOTO_URI, it.toString()) }
                        putExtra(EXTRA_ANNOTATED_URI, annotatedUri?.toString())
                        putExtra(EXTRA_EXTRACTED_CM, extractedMap)
                        putExtra(EXTRA_CONFIDENCE_MAP, HashMap(estimation.confidenceValues))
                        putExtra(EXTRA_ERROR_RANGES_MAP, HashMap(estimation.errorRangesCm))
                        putExtra(EXTRA_MODEL_VERSION, estimation.modelVersion)
                        putExtra(EXTRA_CONFIDENCE, estimation.confidence)
                        putExtra(EXTRA_FULL_BODY, estimation.fullBodyDetected)
                        putExtra(EXTRA_CAPTURE_MODE, estimation.captureMode)
                        putStringArrayListExtra(EXTRA_WARNINGS, ArrayList(estimation.warnings))
                        putExtra(EXTRA_SUMMARY, estimation.summaryMessage)
                        putExtra(EXTRA_HEIGHT_CM, heightCm)
                        putExtra(MeasurementFormActivity.EXTRA_CUSTOMER_MODE, customerMode)
                    }
                    startActivity(next)
                    finish()
                }
            }.onFailure { err ->
                binding.layoutProcessing.visibility = View.GONE
                awaitingSidePhoto = false
                frontPhotoUri = null
                updateStepUi()
                showSnackbar(
                    err.localizedMessage
                        ?: "No person detected in photo. Aim camera at a person and try again."
                )
            }
        }
    }

    private suspend fun saveAnnotatedBitmap(bitmap: Bitmap): Uri? = withContext(Dispatchers.IO) {
        runCatching {
            val capturesDir = File(cacheDir, "captures").apply { mkdirs() }
            val file = File(capturesDir, "annotated_${System.currentTimeMillis()}.jpg")
            FileOutputStream(file).use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 90, out)
            }
            FileProvider.getUriForFile(this@CameraScanActivity, "${packageName}.fileprovider", file)
        }.getOrNull()
    }

    companion object {
        const val EXTRA_RETURN_RESULT = "extra_return_result"
        const val EXTRA_HEIGHT_CM = "extra_height_cm"
        const val EXTRA_PHOTO_URI = "extra_photo_uri"
        const val EXTRA_SIDE_PHOTO_URI = "extra_side_photo_uri"
        const val EXTRA_ANNOTATED_URI = "extra_annotated_uri"
        const val EXTRA_EXTRACTED_CM = "extra_extracted_cm"
        const val EXTRA_CONFIDENCE_MAP = "extra_confidence_map"
        const val EXTRA_ERROR_RANGES_MAP = "extra_error_ranges_map"
        const val EXTRA_MODEL_VERSION = "extra_model_version"
        const val EXTRA_CONFIDENCE = "extra_confidence"
        const val EXTRA_FULL_BODY = "extra_full_body"
        const val EXTRA_CAPTURE_MODE = "extra_capture_mode"
        const val EXTRA_WARNINGS = "extra_warnings"
        const val EXTRA_SUMMARY = "extra_summary"
    }
}
