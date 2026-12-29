package com.tailortwins.viste.ui.auth

import android.content.Intent
import android.os.Bundle
import androidx.lifecycle.lifecycleScope
import com.tailortwins.viste.R
import com.tailortwins.viste.data.repository.AuthRepository
import com.tailortwins.viste.util.RoleRouter
import com.tailortwins.viste.databinding.ActivityRegisterBinding
import com.tailortwins.viste.model.UserProfile
import com.tailortwins.viste.ui.common.BaseActivity
import com.tailortwins.viste.ui.dashboard.DashboardActivity
import com.tailortwins.viste.util.InputValidator
import kotlinx.coroutines.launch

class RegisterActivity : BaseActivity() {

    private lateinit var binding: ActivityRegisterBinding
    private lateinit var authRepository: AuthRepository
    private var selectedRole: String = UserProfile.ROLE_CUSTOMER

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityRegisterBinding.inflate(layoutInflater)
        setContentView(binding.root)

        authRepository = AuthRepository(this)
        intent.getStringExtra(EXTRA_PRESELECT_ROLE)?.let { preselect ->
            if (preselect.equals(UserProfile.ROLE_TAILOR, true) ||
                preselect.equals(UserProfile.ROLE_CUSTOMER, true)
            ) {
                selectedRole = preselect.lowercase()
            }
        }
        updateRoleSelectionUi()

        binding.cardRoleTailor.setOnClickListener {
            selectedRole = UserProfile.ROLE_TAILOR
            updateRoleSelectionUi()
        }
        binding.cardRoleCustomer.setOnClickListener {
            selectedRole = UserProfile.ROLE_CUSTOMER
            updateRoleSelectionUi()
        }
        binding.btnRegister.setOnClickListener { attemptRegister() }
        binding.tvAlreadyAccount.setOnClickListener { finish() }
    }

    private fun updateRoleSelectionUi() {
        if (selectedRole == UserProfile.ROLE_TAILOR) {
            binding.cardRoleTailor.setBackgroundResource(R.drawable.bg_role_card_selected)
            binding.cardRoleCustomer.setBackgroundResource(R.drawable.bg_role_card_unselected)
            binding.btnRegister.text = "Create Tailor / Studio Account"
        } else {
            binding.cardRoleCustomer.setBackgroundResource(R.drawable.bg_role_card_selected)
            binding.cardRoleTailor.setBackgroundResource(R.drawable.bg_role_card_unselected)
            binding.btnRegister.text = "Create Customer Account"
        }
    }

    private fun attemptRegister() {
        binding.tilName.error = null
        binding.tilEmail.error = null
        binding.tilPhone.error = null
        binding.tilPassword.error = null
        binding.tilConfirmPassword.error = null

        val name = binding.etName.text?.toString()?.trim().orEmpty()
        val email = binding.etEmail.text?.toString()?.trim().orEmpty()
        val phone = binding.etPhone.text?.toString()?.trim().orEmpty()
        val password = binding.etPassword.text?.toString().orEmpty()
        val confirmPassword = binding.etConfirmPassword.text?.toString().orEmpty()

        var valid = true
        if (!InputValidator.isNotEmpty(name)) {
            binding.tilName.error = getString(R.string.error_field_required)
            valid = false
        }
        if (!InputValidator.isValidEmail(email)) {
            binding.tilEmail.error = getString(R.string.error_invalid_email)
            valid = false
        }
        if (!InputValidator.isValidPhone(phone)) {
            binding.tilPhone.error = getString(R.string.error_invalid_phone)
            valid = false
        }
        if (!InputValidator.isValidPassword(password)) {
            binding.tilPassword.error = getString(R.string.error_password_too_short)
            valid = false
        }
        if (!InputValidator.doPasswordsMatch(password, confirmPassword)) {
            binding.tilConfirmPassword.error = getString(R.string.error_passwords_do_not_match)
            valid = false
        }
        if (!valid) return

        showLoading("Creating account…")
        lifecycleScope.launch {
            val result = authRepository.register(
                fullName = name,
                email = email,
                phone = InputValidator.normalizePhone(phone),
                password = password,
                role = selectedRole
            )
            hideLoading()
            result.onSuccess { profile ->
                startActivity(RoleRouter.dashboardIntent(this@RegisterActivity, profile).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                })
                finish()
            }.onFailure { err ->
                showSnackbar(err.localizedMessage ?: "Registration failed.")
            }
        }
    }

    companion object {
        const val EXTRA_PRESELECT_ROLE = "extra_preselect_role"
    }
}
