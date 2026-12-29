package com.tailortwins.viste.ui.customer

import android.content.Intent
import android.os.Bundle
import android.view.View
import androidx.appcompat.app.AlertDialog
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.tailortwins.viste.data.repository.CustomerRepository
import com.tailortwins.viste.data.repository.MeasurementRepository
import com.tailortwins.viste.data.repository.OrderRepository
import com.tailortwins.viste.databinding.ActivityCustomerDetailBinding
import com.tailortwins.viste.model.BodyMeasurement
import com.tailortwins.viste.model.Customer
import com.tailortwins.viste.ui.common.BaseActivity
import com.tailortwins.viste.ui.measurement.MeasurementAdapter
import com.tailortwins.viste.ui.measurement.MeasurementFormActivity
import com.tailortwins.viste.ui.order.CreateOrderActivity
import com.tailortwins.viste.ui.order.OrderAdapter
import com.tailortwins.viste.ui.order.OrderDetailActivity
import com.tailortwins.viste.ui.pattern.PatternStudioActivity
import com.tailortwins.viste.util.FormatUtils
import com.tailortwins.viste.util.MeasurementComparatorHelper
import kotlinx.coroutines.launch

class CustomerDetailActivity : BaseActivity() {

    private lateinit var binding: ActivityCustomerDetailBinding
    private lateinit var customerRepository: CustomerRepository
    private lateinit var measurementRepository: MeasurementRepository
    private lateinit var orderRepository: OrderRepository
    private lateinit var measurementAdapter: MeasurementAdapter
    private lateinit var orderAdapter: OrderAdapter

    private var customerId: String = ""
    private var currentCustomer: Customer? = null
    private var customerMeasurements: List<BodyMeasurement> = emptyList()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityCustomerDetailBinding.inflate(layoutInflater)
        setContentView(binding.root)

        customerId = intent.getStringExtra(EXTRA_CUSTOMER_ID).orEmpty()
        if (customerId.isBlank()) {
            showToast("Invalid customer reference")
            finish()
            return
        }

        customerRepository = CustomerRepository(this)
        measurementRepository = MeasurementRepository(this)
        orderRepository = OrderRepository(this)

        binding.toolbar.setNavigationOnClickListener { finish() }

        measurementAdapter = MeasurementAdapter(
            onEditClick = { measurement ->
                startActivity(
                    Intent(this, MeasurementFormActivity::class.java)
                        .putExtra(MeasurementFormActivity.EXTRA_MEASUREMENT_ID, measurement.measurementId)
                        .putExtra(MeasurementFormActivity.EXTRA_CUSTOMER_ID, customerId)
                )
            },
            onPatternStudioClick = { measurement ->
                startActivity(
                    Intent(this, PatternStudioActivity::class.java)
                        .putExtra(PatternStudioActivity.EXTRA_MEASUREMENT, measurement)
                )
            }
        )
        binding.rvMeasurements.layoutManager = LinearLayoutManager(this)
        binding.rvMeasurements.adapter = measurementAdapter

        orderAdapter = OrderAdapter { order ->
            startActivity(
                Intent(this, OrderDetailActivity::class.java)
                    .putExtra(OrderDetailActivity.EXTRA_ORDER_ID, order.orderId)
            )
        }
        binding.rvOrders.layoutManager = LinearLayoutManager(this)
        binding.rvOrders.adapter = orderAdapter

        binding.btnEditCustomer.setOnClickListener {
            startActivity(
                Intent(this, AddEditCustomerActivity::class.java)
                    .putExtra(AddEditCustomerActivity.EXTRA_CUSTOMER_ID, customerId)
            )
        }

        binding.btnDeleteCustomer.setOnClickListener { confirmDeleteCustomer() }

        binding.btnAddMeasurement.setOnClickListener {
            startActivity(
                Intent(this, MeasurementFormActivity::class.java)
                    .putExtra(MeasurementFormActivity.EXTRA_CUSTOMER_ID, customerId)
            )
        }

        binding.btnCreateOrder.setOnClickListener {
            startActivity(
                Intent(this, CreateOrderActivity::class.java)
                    .putExtra(CreateOrderActivity.EXTRA_CUSTOMER_ID, customerId)
            )
        }
        binding.btnCompareMeasurements.setOnClickListener {
            MeasurementComparatorHelper.showCompareDialog(this, customerMeasurements)
        }
    }

    override fun onResume() {
        super.onResume()
        loadDetails()
    }

    private fun loadDetails() {
        lifecycleScope.launch {
            val custRes = customerRepository.getCustomerById(customerId)
            custRes.onSuccess { customer ->
                currentCustomer = customer
                binding.tvCustomerName.text = customer.fullName
                binding.tvCustomerId.text = "ID: ${customer.customerId}"
                binding.tvCustomerPhone.text = "Phone: ${customer.phone.ifBlank { "-" }}"
                binding.tvCustomerEmail.text = "Email: ${customer.email.ifBlank { "-" }}"
                binding.tvCustomerAddress.text = "Address: ${customer.address.ifBlank { "-" }}"
                binding.tvCustomerCreated.text =
                    "Created: ${FormatUtils.formatDate(customer.createdAt)}"
            }.onFailure { err ->
                showSnackbar(err.localizedMessage ?: "Failed to load customer profile.")
            }

            val measRes = measurementRepository.getMeasurements(customerId)
            measRes.onSuccess { list ->
                customerMeasurements = list
                measurementAdapter.submitList(list)
                binding.tvEmptyMeasurements.visibility = if (list.isEmpty()) View.VISIBLE else View.GONE
            }

            val orderRes = orderRepository.getOrders(customerId)
            orderRes.onSuccess { list ->
                orderAdapter.submitList(list)
                binding.tvEmptyOrders.visibility = if (list.isEmpty()) View.VISIBLE else View.GONE
            }
        }
    }

    private fun confirmDeleteCustomer() {
        val name = currentCustomer?.fullName ?: "this customer"
        AlertDialog.Builder(this)
            .setTitle("Delete Customer")
            .setMessage("Are you sure you want to delete $name? Existing orders will remain in order history.")
            .setPositiveButton("Delete") { _, _ ->
                showLoading("Deleting customer…")
                lifecycleScope.launch {
                    val res = customerRepository.deleteCustomer(customerId)
                    hideLoading()
                    res.onSuccess {
                        showToast("Customer deleted")
                        finish()
                    }.onFailure { err ->
                        showSnackbar(err.localizedMessage ?: "Failed to delete customer.")
                    }
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    companion object {
        const val EXTRA_CUSTOMER_ID = "extra_customer_id"
    }
}
