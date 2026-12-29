package com.tailortwins.viste.ui.measurement

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.tailortwins.viste.R
import com.tailortwins.viste.databinding.ActivityMeasurementResultBinding
import com.tailortwins.viste.ui.common.BaseActivity
import com.tailortwins.viste.util.FormatUtils
import kotlin.math.abs
import kotlin.math.sqrt

class MeasurementResultActivity : BaseActivity() {

    private lateinit var binding: ActivityMeasurementResultBinding
    private val aiMap = linkedMapOf<String, Double>()
    private val confMap = linkedMapOf<String, Double>()
    private val errMap = linkedMapOf<String, Double>()
    private val manualInputs = linkedMapOf<String, EditText>()
    private val finalViews = linkedMapOf<String, TextView>()
    private var unit: String = "cm"
    private var modelVersion: String = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMeasurementResultBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.toolbar.setNavigationOnClickListener { finish() }
        unit = intent.getStringExtra(EXTRA_UNIT) ?: "cm"
        modelVersion = intent.getStringExtra(EXTRA_MODEL_VERSION).orEmpty()

        readSerializableMap(EXTRA_AI_MAP, aiMap)
        readSerializableMap(EXTRA_CONF_MAP, confMap)
        readSerializableMap(EXTRA_ERR_MAP, errMap)
        val initialManual = linkedMapOf<String, Double>()
        readSerializableMap(EXTRA_MANUAL_MAP, initialManual)

        val keys = (aiMap.keys + initialManual.keys).distinct()
        keys.forEach { key ->
            val aiVal = aiMap[key]
            val manualVal = initialManual[key] ?: aiVal ?: 0.0
            val confVal = confMap[key]
            val errVal = errMap[key]

            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(16, 12, 16, 12)
            }

            row.addView(TextView(this).apply {
                text = key
                textSize = 11.5f
                setTextColor(ContextCompat.getColor(this@MeasurementResultActivity, R.color.text_primary))
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.3f)
            })

            row.addView(TextView(this).apply {
                text = aiVal?.let {
                    val base = "${FormatUtils.formatDecimal(it)}$unit"
                    if (errVal != null && errVal > 0) "$base\n±${FormatUtils.formatDecimal(errVal)}" else base
                } ?: "-"
                textSize = 11f
                setTextColor(ContextCompat.getColor(this@MeasurementResultActivity, R.color.text_secondary))
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.0f)
            })

            row.addView(TextView(this).apply {
                text = confVal?.takeIf { it > 0 }?.let { "${(it * 100).toInt()}%" } ?: "-"
                textSize = 11f
                setTextColor(ContextCompat.getColor(this@MeasurementResultActivity, R.color.status_info))
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 0.9f)
            })

            val tvFinal = TextView(this).apply {
                text = "${FormatUtils.formatDecimal(manualVal)}$unit"
                textSize = 11.5f
                setTextColor(ContextCompat.getColor(this@MeasurementResultActivity, R.color.status_success))
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.0f)
            }

            val etManual = EditText(this).apply {
                inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
                textSize = 12f
                setText(FormatUtils.formatDecimal(manualVal))
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.1f)
                addTextChangedListener(object : TextWatcher {
                    override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                    override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                        val v = s?.toString()?.trim()?.toDoubleOrNull()
                        tvFinal.text = if (v != null && v > 0) "${FormatUtils.formatDecimal(v)}$unit" else "-"
                        recalculateMetrics()
                    }
                    override fun afterTextChanged(s: Editable?) = Unit
                })
            }

            row.addView(etManual)
            row.addView(tvFinal)
            binding.containerComparisonRows.addView(row)
            manualInputs[key] = etManual
            finalViews[key] = tvFinal
        }

        recalculateMetrics()

        binding.btnApproveMeasurementsTable.setOnClickListener {
            val outMap = HashMap<String, Double>()
            manualInputs.forEach { (k, et) ->
                et.text?.toString()?.trim()?.toDoubleOrNull()?.takeIf { it > 0 }?.let { outMap[k] = it }
            }
            setResult(RESULT_OK, Intent().putExtra(EXTRA_APPROVED_MAP, outMap))
            finish()
        }
    }

    private fun recalculateMetrics() {
        val diffs = mutableListOf<Double>()
        aiMap.forEach { (k, aiVal) ->
            val manual = manualInputs[k]?.text?.toString()?.trim()?.toDoubleOrNull()
            if (manual != null && manual > 0 && aiVal > 0) {
                diffs.add(abs(manual - aiVal))
            }
        }
        val modelTag = modelVersion.ifBlank { "AI Model" }
        binding.tvAccuracyMetricsBanner.text = if (diffs.isEmpty()) {
            "Model: $modelTag • Review AI estimates alongside manual tape readings and approve final values."
        } else {
            val mae = diffs.average()
            val rmse = sqrt(diffs.map { it * it }.average())
            "Model: $modelTag • Live Comparison vs Manual Tape (${diffs.size} fields): MAE = ${FormatUtils.formatDecimal(mae)} $unit | RMSE = ${FormatUtils.formatDecimal(rmse)} $unit"
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun readSerializableMap(key: String, dest: MutableMap<String, Double>) {
        val raw = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getSerializableExtra(key, HashMap::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getSerializableExtra(key) as? HashMap<*, *>
        } ?: return
        raw.entries.forEach { (k, v) ->
            val ks = k as? String
            val vd = (v as? Number)?.toDouble()
            if (ks != null && vd != null) dest[ks] = vd
        }
    }

    companion object {
        const val EXTRA_AI_MAP = "extra_ai_map"
        const val EXTRA_MANUAL_MAP = "extra_manual_map"
        const val EXTRA_CONF_MAP = "extra_conf_map"
        const val EXTRA_ERR_MAP = "extra_err_map"
        const val EXTRA_UNIT = "extra_unit"
        const val EXTRA_MODEL_VERSION = "extra_model_version"
        const val EXTRA_APPROVED_MAP = "extra_approved_map"
    }
}
