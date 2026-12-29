package com.tailortwins.viste.ui.customer

import android.content.Intent
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.tailortwins.viste.data.repository.CustomerRepository
import com.tailortwins.viste.databinding.ActivityCustomerListBinding
import com.tailortwins.viste.model.Customer
import com.tailortwins.viste.ui.common.BaseActivity
import kotlinx.coroutines.launch

class CustomerListActivity : BaseActivity() {

    private lateinit var binding: ActivityCustomerListBinding
    private lateinit var customerRepository: CustomerRepository
    private lateinit var adapter: CustomerAdapter
    private var allCustomers: List<Customer> = emptyList()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityCustomerListBinding.inflate(layoutInflater)
        setContentView(binding.root)

        customerRepository = CustomerRepository(this)
        binding.toolbar.setNavigationOnClickListener { finish() }

        adapter = CustomerAdapter { customer ->
            startActivity(
                Intent(this, CustomerDetailActivity::class.java)
                    .putExtra(CustomerDetailActivity.EXTRA_CUSTOMER_ID, customer.customerId)
            )
        }
        binding.rvCustomers.layoutManager = LinearLayoutManager(this)
        binding.rvCustomers.adapter = adapter

        binding.fabAddCustomer.setOnClickListener {
            startActivity(Intent(this, AddEditCustomerActivity::class.java))
        }
        binding.swipeRefresh.setOnClickListener { loadCustomers() }
        binding.swipeRefresh.setOnRefreshListener { loadCustomers() }

        binding.etSearchCustomer.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                filterCustomers(s?.toString().orEmpty())
            }
            override fun afterTextChanged(s: Editable?) = Unit
        })
    }

    override fun onResume() {
        super.onResume()
        loadCustomers()
    }

    private fun loadCustomers() {
        binding.progressBar.visibility = View.VISIBLE
        lifecycleScope.launch {
            val result = customerRepository.getCustomers()
            binding.progressBar.visibility = View.GONE
            binding.swipeRefresh.isRefreshing = false

            result.onSuccess { items ->
                allCustomers = items
                filterCustomers(binding.etSearchCustomer.text?.toString().orEmpty())
            }.onFailure { err ->
                allCustomers = emptyList()
                adapter.submitList(emptyList())
                binding.layoutEmpty.visibility = View.VISIBLE
                binding.tvEmptyMessage.text = err.localizedMessage ?: "Failed to load customers."
                showSnackbar(err.localizedMessage ?: "Failed to load customers.")
            }
        }
    }

    private fun filterCustomers(query: String) {
        val q = query.trim().lowercase()
        val filtered = if (q.isEmpty()) {
            allCustomers
        } else {
            allCustomers.filter {
                it.fullName.lowercase().contains(q) ||
                    it.phone.lowercase().contains(q) ||
                    it.email.lowercase().contains(q)
            }
        }
        adapter.submitList(filtered)
        binding.tvCustomerCount.text = "${filtered.size} customer(s)"
        binding.layoutEmpty.visibility = if (filtered.isEmpty()) View.VISIBLE else View.GONE
        if (filtered.isEmpty() && q.isNotEmpty()) {
            binding.tvEmptyMessage.text = "No customers match \"$query\"."
        } else if (filtered.isEmpty()) {
            binding.tvEmptyMessage.text = "No customers yet.\nTap + Add Customer to register a profile."
        }
    }
}
