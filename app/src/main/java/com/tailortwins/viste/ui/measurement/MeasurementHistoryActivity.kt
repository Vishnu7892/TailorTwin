package com.tailortwins.viste.ui.measurement

import android.content.Intent
import android.os.Bundle
import android.view.View
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.tailortwins.viste.data.repository.MeasurementRepository
import com.tailortwins.viste.databinding.ActivityMeasurementHistoryBinding
import com.tailortwins.viste.model.BodyMeasurement
import com.tailortwins.viste.ui.common.BaseActivity
import com.tailortwins.viste.ui.pattern.PatternStudioActivity
import com.tailortwins.viste.util.MeasurementComparatorHelper
import kotlinx.coroutines.launch

class MeasurementHistoryActivity : BaseActivity() {

    private lateinit var binding: ActivityMeasurementHistoryBinding
    private lateinit var measurementRepository: MeasurementRepository
    private lateinit var adapter: MeasurementAdapter
    private var customerIdFilter: String? = null
    private var customerMode: Boolean = false
    private var loadedMeasurements: List<BodyMeasurement> = emptyList()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMeasurementHistoryBinding.inflate(layoutInflater)
        setContentView(binding.root)

        customerIdFilter = intent.getStringExtra(EXTRA_CUSTOMER_ID)
        customerMode = intent.getBooleanExtra(MeasurementFormActivity.EXTRA_CUSTOMER_MODE, false)
        measurementRepository = MeasurementRepository(this)

        binding.toolbar.setNavigationOnClickListener { finish() }
        if (customerMode) {
            binding.toolbar.title = "My Saved Measurements"
        }

        adapter = MeasurementAdapter(
            onEditClick = { item ->
                startActivity(
                    Intent(this, MeasurementFormActivity::class.java)
                        .putExtra(MeasurementFormActivity.EXTRA_MEASUREMENT_ID, item.measurementId)
                        .putExtra(MeasurementFormActivity.EXTRA_CUSTOMER_ID, item.customerId)
                        .putExtra(MeasurementFormActivity.EXTRA_CUSTOMER_MODE, customerMode)
                )
            },
            onPatternStudioClick = { item ->
                startActivity(
                    Intent(this, PatternStudioActivity::class.java)
                        .putExtra(PatternStudioActivity.EXTRA_MEASUREMENT, item)
                )
            }
        )
        binding.rvMeasurements.layoutManager = LinearLayoutManager(this)
        binding.rvMeasurements.adapter = adapter

        binding.swipeRefresh.setOnRefreshListener { loadMeasurements() }
        binding.btnCompareMeasurementsHistory.setOnClickListener {
            MeasurementComparatorHelper.showCompareDialog(this, loadedMeasurements)
        }
        binding.fabAddMeasurement.setOnClickListener {
            val intent = Intent(this, MeasurementFormActivity::class.java)
                .putExtra(MeasurementFormActivity.EXTRA_CUSTOMER_MODE, customerMode)
            if (!customerIdFilter.isNullOrBlank()) {
                intent.putExtra(MeasurementFormActivity.EXTRA_CUSTOMER_ID, customerIdFilter)
            }
            startActivity(intent)
        }
    }

    override fun onResume() {
        super.onResume()
        loadMeasurements()
    }

    private fun loadMeasurements() {
        binding.progressBar.visibility = View.VISIBLE
        lifecycleScope.launch {
            val res = if (customerMode) {
                measurementRepository.getMeasurementsForCurrentUser()
            } else {
                measurementRepository.getMeasurements(customerIdFilter)
            }
            binding.progressBar.visibility = View.GONE
            binding.swipeRefresh.isRefreshing = false

            res.onSuccess { list ->
                loadedMeasurements = list
                adapter.submitList(list)
                binding.tvEmpty.visibility = if (list.isEmpty()) View.VISIBLE else View.GONE
            }.onFailure { err ->
                binding.tvEmpty.visibility = View.VISIBLE
                binding.tvEmpty.text = err.localizedMessage ?: "Failed to load measurements."
                showSnackbar(err.localizedMessage ?: "Failed to load measurements.")
            }
        }
    }

    companion object {
        const val EXTRA_CUSTOMER_ID = "extra_customer_id"
    }
}
