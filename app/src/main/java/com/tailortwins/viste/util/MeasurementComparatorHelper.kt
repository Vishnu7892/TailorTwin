package com.tailortwins.viste.util

import android.content.Context
import androidx.appcompat.app.AlertDialog
import com.tailortwins.viste.model.BodyMeasurement

object MeasurementComparatorHelper {

    fun showCompareDialog(context: Context, list: List<BodyMeasurement>) {
        if (list.size < 2) {
            AlertDialog.Builder(context)
                .setTitle("Compare Measurements")
                .setMessage("At least 2 saved measurement records are needed to compare old and new sizes.")
                .setPositiveButton("OK", null)
                .show()
            return
        }

        val sorted = list.sortedByDescending { it.updatedAt }
        val latest = sorted[0]
        val previous = sorted[1]

        val unit = latest.unit
        val allKeys = (latest.fields.keys + previous.fields.keys).distinct()
        val message = buildString {
            append("NEW: ${latest.garmentType} (${FormatUtils.formatDate(latest.updatedAt)})\n")
            append("OLD: ${previous.garmentType} (${FormatUtils.formatDate(previous.updatedAt)})\n\n")
            allKeys.forEach { key ->
                val newVal = latest.fields[key]
                val oldVal = previous.fields[key]?.let { FormatUtils.convertValue(it, previous.unit, unit) }
                val newStr = newVal?.let { "${FormatUtils.formatDecimal(it)} $unit" } ?: "-"
                val oldStr = oldVal?.let { "${FormatUtils.formatDecimal(it)} $unit" } ?: "-"
                val diffStr = if (newVal != null && oldVal != null) {
                    val diff = Math.round((newVal - oldVal) * 10.0) / 10.0
                    when {
                        diff > 0 -> " (+${FormatUtils.formatDecimal(diff)})"
                        diff < 0 -> " (${FormatUtils.formatDecimal(diff)})"
                        else -> " (no change)"
                    }
                } else ""
                append("• $key: $oldStr → $newStr$diffStr\n")
            }
        }

        AlertDialog.Builder(context)
            .setTitle("Measurement Comparison (Old vs New)")
            .setMessage(message)
            .setPositiveButton("Close", null)
            .show()
    }
}
