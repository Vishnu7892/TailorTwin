package com.tailortwins.viste.ui.customer

import android.os.Bundle
import androidx.lifecycle.lifecycleScope
import com.tailortwins.viste.R
import com.tailortwins.viste.data.repository.CustomerRepository
import com.tailortwins.viste.databinding.ActivityAddEditCustomerBinding
import com.tailortwins.viste.model.Customer
import com.tailortwins.viste.ui.common.BaseActivity
import com.tailortwins.viste.util.InputValidator
import kotlinx.coroutines.launch

class AddEditCustomerActivity : BaseActivity() {

    private lateinit var binding: ActivityAddEditCustomerBinding
    private lateinit var customerRepository: CustomerRepository
    private var editingCustomer: Customer? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityAddEditCustomerBinding.inflate(layoutInflater)
        setContentView(binding.root)

        customerRepository = CustomerRepository(this)
        binding.toolbar.setNavigationOnClickListener { finish() }

        val customerId = intent.getStringExtra(EXTRA_CUSTOMER_ID)
        if (!customerId.isNullOrBlank()) {
            binding.toolbar.title = getString(R.string.title_edit_customer)
            loadCustomer(customerId)
        } else {
            binding.toolbar.title = getString(R.string.title_add_customer)
        }

        binding.btnSaveCustomer.setOnClickListener { saveCustomer() }
    }

    private fun loadCustomer(customerId: String) {
        showLoading("Loading customer…")
        lifecycleScope.launch {
            val res = customerRepository.getCustomerById(customerId)
            hideLoading()
            res.onSuccess { customer ->
                editingCustomer = customer
                binding.etName.setText(customer.fullName)
                binding.etPhone.setText(customer.phone)
                binding.etEmail.setText(customer.email)
                binding.etAddress.setText(customer.address)
                binding.etNotes.setText(customer.notes)
            }.onFailure { err ->
                showSnackbar(err.localizedMessage ?: "Failed to load customer.")
            }
        }
    }

    private fun saveCustomer() {
        binding.tilName.error = null
        binding.tilPhone.error = null
        binding.tilEmail.error = null
        binding.tilAddress.error = null

        val name = binding.etName.text?.toString()?.trim().orEmpty()
        val phone = binding.etPhone.text?.toString()?.trim().orEmpty()
        val email = binding.etEmail.text?.toString()?.trim().orEmpty()
        val address = binding.etAddress.text?.toString()?.trim().orEmpty()
        val notes = binding.etNotes.text?.toString()?.trim().orEmpty()

        var valid = true
        if (!InputValidator.isNotEmpty(name)) {
            binding.tilName.error = getString(R.string.error_field_required)
            valid = false
        }
        if (!InputValidator.isValidPhone(phone)) {
            binding.tilPhone.error = getString(R.string.error_invalid_phone)
            valid = false
        }
        if (email.isNotEmpty() && !InputValidator.isValidEmail(email)) {
            binding.tilEmail.error = getString(R.string.error_invalid_email)
            valid = false
        }
        if (!InputValidator.isNotEmpty(address)) {
            binding.tilAddress.error = getString(R.string.error_field_required)
            valid = false
        }
        if (!valid) return

        val base = editingCustomer ?: Customer()
        val toSave = base.copy(
            fullName = name,
            phone = InputValidator.normalizePhone(phone),
            email = email,
            address = address,
            notes = notes
        )

        showLoading("Saving customer…")
        lifecycleScope.launch {
            val res = customerRepository.saveCustomer(toSave)
            hideLoading()
            res.onSuccess {
                showToast("Customer saved")
                finish()
            }.onFailure { err ->
                showSnackbar(err.localizedMessage ?: "Unable to save customer.")
            }
        }
    }

    companion object {
        const val EXTRA_CUSTOMER_ID = "extra_customer_id"
    }
}
