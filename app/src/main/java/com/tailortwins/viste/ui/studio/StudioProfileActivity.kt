package com.tailortwins.viste.ui.studio

import android.os.Bundle
import android.widget.ArrayAdapter
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import com.tailortwins.viste.data.repository.StudioRepository
import com.tailortwins.viste.databinding.ActivityStudioProfileBinding
import com.tailortwins.viste.model.BodyMeasurement
import com.tailortwins.viste.model.TailorStudioProfile
import com.tailortwins.viste.ui.common.BaseActivity
import com.tailortwins.viste.util.ImageEncodingHelper
import kotlinx.coroutines.launch

class StudioProfileActivity : BaseActivity() {

    private lateinit var binding: ActivityStudioProfileBinding
    private lateinit var studioRepository: StudioRepository
    private var currentLogoBase64: String = ""

    private val pickLogoLauncher =
        registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            if (uri != null) {
                val base64 = ImageEncodingHelper.uriToCompressedBase64(this, uri, maxDim = 420, quality = 75)
                if (base64 != null) {
                    currentLogoBase64 = base64
                    ImageEncodingHelper.base64ToBitmap(base64)?.let {
                        binding.ivSettingsStudioLogo.setImageBitmap(it)
                    }
                }
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityStudioProfileBinding.inflate(layoutInflater)
        setContentView(binding.root)

        studioRepository = StudioRepository(this)
        binding.toolbar.setNavigationOnClickListener { finish() }

        binding.actvCurrency.setAdapter(
            ArrayAdapter(this, android.R.layout.simple_dropdown_item_1line, listOf("₹", "$", "€", "£"))
        )
        binding.actvDefaultUnit.setAdapter(
            ArrayAdapter(
                this,
                android.R.layout.simple_dropdown_item_1line,
                listOf(BodyMeasurement.UNIT_INCHES, BodyMeasurement.UNIT_CM)
            )
        )

        binding.btnUploadStudioLogo.setOnClickListener { pickLogoLauncher.launch("image/*") }
        binding.btnSaveStudioProfile.setOnClickListener { saveProfile() }

        loadProfile()
    }

    private fun loadProfile() {
        showLoading("Loading studio settings…")
        lifecycleScope.launch {
            val res = studioRepository.getStudioProfile()
            hideLoading()
            res.onSuccess { p ->
                currentLogoBase64 = p.logoBase64
                ImageEncodingHelper.base64ToBitmap(p.logoBase64)?.let {
                    binding.ivSettingsStudioLogo.setImageBitmap(it)
                }
                binding.etTailorName.setText(p.tailorName)
                binding.etStudioName.setText(p.studioName)
                binding.etStudioPhone.setText(p.phone)
                binding.etStudioEmail.setText(p.email)
                binding.etStudioAddress.setText(p.studioAddress)
                binding.etShopLocation.setText(p.shopLocation.ifBlank { p.studioAddress })
                binding.etExperienceYears.setText(p.experienceYears.toString())
                binding.etBaseStitchingCharge.setText(p.baseStitchingCharge.toInt().toString())
                binding.etSpecialization.setText(p.specialization)
                binding.etPortfolioSummary.setText(p.portfolioSummary)
                binding.cbAvailableForOrders.isChecked = p.availableForOrders
                binding.etWorkingHours.setText(p.workingHours)
                binding.etServicesOffered.setText(p.servicesOffered)
                binding.actvCurrency.setText(p.defaultCurrency, false)
                binding.actvDefaultUnit.setText(p.measurementUnit, false)
            }
        }
    }

    private fun saveProfile() {
        val tailorName = binding.etTailorName.text?.toString()?.trim().orEmpty()
        val studioName = binding.etStudioName.text?.toString()?.trim().orEmpty()
        if (tailorName.isEmpty() || studioName.isEmpty()) {
            showSnackbar("Tailor name and Studio name are required.")
            return
        }

        val profile = TailorStudioProfile(
            tailorName = tailorName,
            studioName = studioName,
            phone = binding.etStudioPhone.text?.toString()?.trim().orEmpty(),
            email = binding.etStudioEmail.text?.toString()?.trim().orEmpty(),
            studioAddress = binding.etStudioAddress.text?.toString()?.trim().orEmpty(),
            shopLocation = binding.etShopLocation.text?.toString()?.trim().orEmpty(),
            experienceYears = binding.etExperienceYears.text?.toString()?.trim()?.toIntOrNull() ?: 5,
            baseStitchingCharge = binding.etBaseStitchingCharge.text?.toString()?.trim()?.toDoubleOrNull() ?: 650.0,
            specialization = binding.etSpecialization.text?.toString()?.trim().orEmpty(),
            portfolioSummary = binding.etPortfolioSummary.text?.toString()?.trim().orEmpty(),
            availableForOrders = binding.cbAvailableForOrders.isChecked,
            logoBase64 = currentLogoBase64,
            workingHours = binding.etWorkingHours.text?.toString()?.trim().orEmpty(),
            servicesOffered = binding.etServicesOffered.text?.toString()?.trim().orEmpty(),
            defaultCurrency = binding.actvCurrency.text?.toString()?.trim().orEmpty().ifBlank { "₹" },
            measurementUnit = binding.actvDefaultUnit.text?.toString()?.trim().orEmpty()
                .ifBlank { BodyMeasurement.UNIT_INCHES }
        )

        showLoading("Saving studio profile…")
        lifecycleScope.launch {
            val res = studioRepository.saveStudioProfile(profile)
            hideLoading()
            res.onSuccess {
                showToast("Studio profile saved")
                finish()
            }.onFailure { err ->
                showSnackbar(err.localizedMessage ?: "Failed to save studio profile.")
            }
        }
    }
}
