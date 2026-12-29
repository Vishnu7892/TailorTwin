package com.tailortwins.viste.ui.common

import android.app.Dialog
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.view.ViewGroup
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.google.android.material.snackbar.Snackbar
import com.tailortwins.viste.R
import com.tailortwins.viste.model.OrderStatus

abstract class BaseActivity : AppCompatActivity() {

    private var loadingDialog: Dialog? = null

    protected fun showLoading(message: String = getString(R.string.loading)) {
        if (isFinishing || isDestroyed) return
        if (loadingDialog == null) {
            val container = android.widget.LinearLayout(this).apply {
                orientation = android.widget.LinearLayout.HORIZONTAL
                setPadding(48, 36, 48, 36)
                gravity = android.view.Gravity.CENTER_VERTICAL
                setBackgroundColor(ContextCompat.getColor(this@BaseActivity, R.color.surface_light))
                addView(ProgressBar(this@BaseActivity))
                addView(TextView(this@BaseActivity).apply {
                    text = message
                    textSize = 14f
                    setTextColor(ContextCompat.getColor(this@BaseActivity, R.color.text_primary))
                    setPadding(32, 0, 0, 0)
                })
            }
            loadingDialog = Dialog(this).apply {
                setContentView(container)
                setCancelable(false)
                window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
                window?.setLayout(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            }
        }
        loadingDialog?.show()
    }

    protected fun hideLoading() {
        loadingDialog?.takeIf { it.isShowing }?.dismiss()
    }

    protected fun showToast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    protected fun showSnackbar(message: String) {
        val root = findViewById<android.view.View>(android.R.id.content)
        if (root != null) {
            Snackbar.make(root, message, Snackbar.LENGTH_LONG).show()
        } else {
            showToast(message)
        }
    }

    protected fun styleStatusBadge(badge: TextView, status: String) {
        val parsed = OrderStatus.fromLabel(status)
        val (bgRes, fgRes) = when (parsed) {
            OrderStatus.OPEN,
            OrderStatus.PENDING,
            OrderStatus.MEASUREMENTS_PENDING,
            OrderStatus.FABRIC_PENDING -> R.color.status_warning_bg to R.color.status_warning
            OrderStatus.ACCEPTED,
            OrderStatus.MEASUREMENT_CONFIRMED,
            OrderStatus.CONFIRMED,
            OrderStatus.CUTTING -> R.color.status_purple_bg to R.color.status_purple
            OrderStatus.STITCHING,
            OrderStatus.IN_PROGRESS,
            OrderStatus.TRIAL_PENDING,
            OrderStatus.ALTERATION,
            OrderStatus.OUT_FOR_DELIVERY,
            OrderStatus.DISPATCHED -> R.color.status_info_bg to R.color.status_info
            OrderStatus.READY -> R.color.accent_gold_light to R.color.accent_gold_dark
            OrderStatus.DELIVERED,
            OrderStatus.COMPLETED -> R.color.status_success_bg to R.color.status_success
            OrderStatus.CANCELLED -> R.color.status_error_bg to R.color.status_error
        }
        badge.text = status.uppercase()
        badge.setBackgroundColor(ContextCompat.getColor(this, bgRes))
        badge.setTextColor(ContextCompat.getColor(this, fgRes))
    }

    override fun onDestroy() {
        hideLoading()
        loadingDialog = null
        super.onDestroy()
    }
}
