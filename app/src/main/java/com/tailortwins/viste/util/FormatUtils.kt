package com.tailortwins.viste.util

import com.google.firebase.Timestamp
import com.tailortwins.viste.model.BodyMeasurement
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object FormatUtils {

    private val dateFormatter = SimpleDateFormat("dd MMM yyyy", Locale.getDefault())
    private val dateTimeFormatter = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault())
    private val currencyFormatter = NumberFormat.getCurrencyInstance(
        Locale.Builder().setLanguage("en").setRegion("IN").build()
    )

    fun formatDate(millis: Long): String {
        if (millis <= 0L) return "-"
        return dateFormatter.format(Date(millis))
    }

    fun formatDateTime(millis: Long): String {
        if (millis <= 0L) return "-"
        return dateTimeFormatter.format(Date(millis))
    }

    fun formatCurrency(amount: Double): String {
        return currencyFormatter.format(amount)
    }

    fun formatDecimal(value: Double): String {
        return if (value % 1.0 == 0.0) {
            value.toInt().toString()
        } else {
            String.format(Locale.US, "%.1f", value)
        }
    }

    fun toCm(value: Double, unit: String): Double {
        return if (unit.equals(BodyMeasurement.UNIT_CM, ignoreCase = true)) {
            value
        } else {
            value * 2.54
        }
    }

    fun convertValue(value: Double, fromUnit: String, toUnit: String): Double {
        if (fromUnit.equals(toUnit, ignoreCase = true)) return value
        return if (fromUnit.equals(BodyMeasurement.UNIT_INCHES, ignoreCase = true) &&
            toUnit.equals(BodyMeasurement.UNIT_CM, ignoreCase = true)
        ) {
            Math.round(value * 2.54 * 10.0) / 10.0
        } else {
            Math.round((value / 2.54) * 10.0) / 10.0
        }
    }

    fun parseTimestamp(raw: Any?): Long {
        return when (raw) {
            is Number -> raw.toLong()
            is Timestamp -> raw.toDate().time
            is Date -> raw.time
            else -> System.currentTimeMillis()
        }
    }
}
