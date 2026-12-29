package com.tailortwins.viste.ui.auth

import android.content.Intent
import android.os.Bundle
import android.view.View
import androidx.appcompat.app.AlertDialog
import androidx.lifecycle.lifecycleScope
import com.tailortwins.viste.R
import com.tailortwins.viste.data.repository.AuthRepository
import com.tailortwins.viste.databinding.ActivityLoginBinding
import com.tailortwins.viste.databinding.DialogForgotPasswordBinding
import com.tailortwins.viste.model.UserProfile
import com.tailortwins.viste.ui.common.BaseActivity
import com.tailortwins.viste.util.InputValidator
import com.tailortwins.viste.util.RoleRouter
import kotlinx.coroutines.launch

class LoginActivity : BaseActivity() {

    private lateinit var binding: ActivityLoginBinding
    private lateinit var authRepository: AuthRepository
    private var selectedRole: String = UserProfile.ROLE_CUSTOMER

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityLoginBinding.inflate(layoutInflater)
        setContentView(binding.root)

        authRepository = AuthRepository(this)
        binding.cardFirebaseWarning.visibility =
            if (authRepository.isFirebaseReady()) View.GONE else View.VISIBLE

        updatePortalSelectionUi()

        binding.cardLoginCustomer.setOnClickListener {
            selectedRole = UserProfile.ROLE_CUSTOMER
            updatePortalSelectionUi()
        }
        binding.cardLoginTailor.setOnClickListener {
            selectedRole = UserProfile.ROLE_TAILOR
            updatePortalSelectionUi()
        }
        binding.tvAdminPortalLogin.setOnClickListener {
            selectedRole = UserProfile.ROLE_ADMIN
            updatePortalSelectionUi()
        }
        binding.btnLogin.setOnClickListener { attemptLogin() }
        binding.tvForgotPassword.setOnClickListener { showForgotPasswordDialog() }
        binding.tvCreateAccount.setOnClickListener {
            startActivity(
                Intent(this, RegisterActivity::class.java)
                    .putExtra(RegisterActivity.EXTRA_PRESELECT_ROLE, selectedRole)
            )
        }
    }

    private fun updatePortalSelectionUi() {
        when (selectedRole) {
            UserProfile.ROLE_ADMIN -> {
                binding.cardLoginCustomer.setBackgroundResource(R.drawable.bg_role_card_unselected)
                binding.cardLoginTailor.setBackgroundResource(R.drawable.bg_role_card_unselected)
                binding.tvLoginSubtitle.text = "Admin Console: Verify tailors, monitor orders, reviews & complaints"
                binding.btnLogin.text = "Login as Admin"
            }
            UserProfile.ROLE_CUSTOMER -> {
                binding.cardLoginCustomer.setBackgroundResource(R.drawable.bg_role_card_selected)
                binding.cardLoginTailor.setBackgroundResource(R.drawable.bg_role_card_unselected)
                binding.tvLoginSubtitle.text = "Customer Portal: AI-measure, choose tailors & track custom orders"
                binding.btnLogin.text = "Login as Customer"
            }
            else -> {
                binding.cardLoginTailor.setBackgroundResource(R.drawable.bg_role_card_selected)
                binding.cardLoginCustomer.setBackgroundResource(R.drawable.bg_role_card_unselected)
                binding.tvLoginSubtitle.text = "Tailor Studio: Accept orders, verify measurements & manage stitching"
                binding.btnLogin.text = "Login as Tailor / Studio"
            }
        }
    }

    private fun attemptLogin() {
        binding.tilEmail.error = null
        binding.tilPassword.error = null

        val email = binding.etEmail.text?.toString()?.trim().orEmpty()
        val password = binding.etPassword.text?.toString().orEmpty()

        var valid = true
        if (!InputValidator.isNotEmpty(email)) {
            binding.tilEmail.error = getString(R.string.error_field_required)
            valid = false
        } else if (!InputValidator.isValidEmail(email)) {
            binding.tilEmail.error = getString(R.string.error_invalid_email)
            valid = false
        }

        if (!InputValidator.isNotEmpty(password)) {
            binding.tilPassword.error = getString(R.string.error_field_required)
            valid = false
        } else if (!InputValidator.isValidPassword(password)) {
            binding.tilPassword.error = getString(R.string.error_password_too_short)
            valid = false
        }

        if (!valid) return

        showLoading("Signing in…")
        lifecycleScope.launch {
            val result = authRepository.login(email, password)
            hideLoading()
            result.onSuccess { profile ->
                val expectedRole = profile.role.lowercase().trim()
                if (!selectedRole.equals(expectedRole, ignoreCase = true)) {
                    authRepository.logout()
                    val expectedLabel = when {
                        profile.isAdmin() -> "Admin Portal Login"
                        profile.isCustomer() -> "Customer Login"
                        else -> "Tailor / Studio Login"
                    }
                    AlertDialog.Builder(this@LoginActivity)
                        .setTitle("Wrong Login Portal")
                        .setMessage("This email is registered under $expectedLabel. Please switch to $expectedLabel to continue.")
                        .setPositiveButton("Switch Now") { _, _ ->
                            selectedRole = when {
                                profile.isAdmin() -> UserProfile.ROLE_ADMIN
                                profile.isCustomer() -> UserProfile.ROLE_CUSTOMER
                                else -> UserProfile.ROLE_TAILOR
                            }
                            updatePortalSelectionUi()
                        }
                        .setNegativeButton(R.string.cancel, null)
                        .show()
                    return@onSuccess
                }

                startActivity(RoleRouter.dashboardIntent(this@LoginActivity, profile).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                })
                finish()
            }.onFailure { error ->
                showSnackbar(error.localizedMessage ?: "Login failed. Please check your credentials.")
            }
        }
    }

    private fun showForgotPasswordDialog() {
        val dialogBinding = DialogForgotPasswordBinding.inflate(layoutInflater)
        val currentEmail = binding.etEmail.text?.toString()?.trim().orEmpty()
        if (currentEmail.isNotEmpty()) {
            dialogBinding.etResetEmail.setText(currentEmail)
        }

        val dialog = AlertDialog.Builder(this)
            .setView(dialogBinding.root)
            .create()

        dialogBinding.btnCancelReset.setOnClickListener { dialog.dismiss() }
        dialogBinding.btnSendReset.setOnClickListener {
            val resetEmail = dialogBinding.etResetEmail.text?.toString()?.trim().orEmpty()
            if (!InputValidator.isValidEmail(resetEmail)) {
                dialogBinding.tilResetEmail.error = getString(R.string.error_invalid_email)
                return@setOnClickListener
            }
            dialogBinding.tilResetEmail.error = null
            dialog.dismiss()

            showLoading("Sending reset email…")
            lifecycleScope.launch {
                val res = authRepository.sendPasswordReset(resetEmail)
                hideLoading()
                res.onSuccess {
                    showSnackbar(getString(R.string.auth_reset_link_sent))
                }.onFailure { err ->
                    showSnackbar(err.localizedMessage ?: "Unable to send reset email.")
                }
            }
        }
        dialog.show()
    }
}
