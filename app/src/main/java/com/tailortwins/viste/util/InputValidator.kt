package com.tailortwins.viste.util

import java.util.regex.Pattern

object InputValidator {

    private val EMAIL_PATTERN = Pattern.compile(
        "^[a-zA-Z0-9_+&*-]+(?:\\.[a-zA-Z0-9_+&*-]+)*@(?:[a-zA-Z0-9-]+\\.)+[a-zA-Z]{2,7}$"
    )

    const val MIN_PASSWORD_LENGTH = 6
    const val PHONE_LENGTH = 10

    fun isNotEmpty(text: String?): Boolean {
        return !text.isNullOrBlank()
    }

    fun isValidEmail(email: String?): Boolean {
        if (email.isNullOrBlank()) return false
        return EMAIL_PATTERN.matcher(email.trim()).matches()
    }

    fun isValidPassword(password: String?): Boolean {
        return password != null && password.length >= MIN_PASSWORD_LENGTH
    }

    fun doPasswordsMatch(password: String?, confirmPassword: String?): Boolean {
        return password != null && password == confirmPassword
    }

    fun normalizePhone(phone: String?): String {
        if (phone.isNullOrBlank()) return ""
        var digits = phone.replace(Regex("[^0-9]"), "")
        if (digits.length == 12 && digits.startsWith("91")) {
            digits = digits.substring(2)
        }
        return digits
    }

    fun isValidPhone(phone: String?): Boolean {
        return normalizePhone(phone).length == PHONE_LENGTH
    }

    fun isPositiveNumber(text: String?): Boolean {
        val value = text?.trim()?.toDoubleOrNull() ?: return false
        return value > 0.0 && value.isFinite()
    }

    fun isNonNegativeNumber(text: String?): Boolean {
        if (text.isNullOrBlank()) return true
        val value = text.trim().toDoubleOrNull() ?: return false
        return value >= 0.0 && value.isFinite()
    }

    fun isValidMeasurementValue(value: Double?, unit: String): Boolean {
        if (value == null || !value.isFinite() || value <= 0.0) return false
        val maxLimit = if (unit.equals("cm", ignoreCase = true)) 300.0 else 120.0
        return value <= maxLimit
    }

    fun calculateRemainingBalance(total: Double, advance: Double): Double {
        return (total - advance).coerceAtLeast(0.0)
    }

    fun isAdvanceValid(total: Double, advance: Double): Boolean {
        return total >= 0.0 && advance >= 0.0 && advance <= total
    }
}
