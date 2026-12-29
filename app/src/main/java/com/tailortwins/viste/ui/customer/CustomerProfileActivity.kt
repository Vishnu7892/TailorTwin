package com.tailortwins.viste.ui.customer

import android.os.Bundle
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import com.tailortwins.viste.data.repository.AuthRepository
import com.tailortwins.viste.databinding.ActivityCustomerProfileBinding
import com.tailortwins.viste.ui.common.BaseActivity
import com.tailortwins.viste.util.ImageEncodingHelper
import kotlinx.coroutines.launch

class CustomerProfileActivity : BaseActivity() {

    private lateinit var binding: ActivityCustomerProfileBinding
    private lateinit var authRepository: AuthRepository
    private var photoBase64: String = ""

    private val pickPhotoLauncher =
        registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            if (uri != null) {
                val b64 = ImageEncodingHelper.uriToCompressedBase64(this, uri, maxDim = 420, quality = 72)
                if (b64 != null) {
                    photoBase64 = b64
                    ImageEncodingHelper.base64ToBitmap(b64)?.let {
                        binding.ivCustProfilePhoto.setImageBitmap(it)
                    }
                }
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityCustomerProfileBinding.inflate(layoutInflater)
        setContentView(binding.root)

        authRepository = AuthRepository(this)
        binding.toolbar.setNavigationOnClickListener { finish() }
        binding.btnChangeCustPhoto.setOnClickListener { pickPhotoLauncher.launch("image/*") }
        binding.btnSaveCustProfile.setOnClickListener { saveProfile() }

        loadProfile()
    }

    private fun loadProfile() {
        lifecycleScope.launch {
            val profile = authRepository.refreshCurrentProfile().getOrNull() ?: authRepository.getCachedProfile()
            profile?.let {
                photoBase64 = it.photoBase64
                ImageEncodingHelper.base64ToBitmap(it.photoBase64)?.let { bmp ->
                    binding.ivCustProfilePhoto.setImageBitmap(bmp)
                }
                binding.etCustName.setText(it.fullName)
                binding.etCustPhone.setText(it.phone)
                binding.etCustAddresses.setText(it.savedAddresses.joinToString("\n"))
            }
        }
    }

    private fun saveProfile() {
        val name = binding.etCustName.text?.toString()?.trim().orEmpty()
        if (name.isEmpty()) {
            showSnackbar("Full name is required.")
            return
        }
        val phone = binding.etCustPhone.text?.toString()?.trim().orEmpty()
        val addresses = binding.etCustAddresses.text?.toString()
            ?.lines()
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            ?: emptyList()

        showLoading("Saving profile…")
        lifecycleScope.launch {
            val res = authRepository.updateCurrentUserProfile(name, phone, photoBase64, addresses)
            hideLoading()
            res.onSuccess {
                showToast("Profile & addresses saved")
                finish()
            }.onFailure { err ->
                showSnackbar(err.localizedMessage ?: "Failed to save profile.")
            }
        }
    }
}
