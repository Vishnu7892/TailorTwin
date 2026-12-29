package com.tailortwins.viste.ui.order

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.google.android.material.card.MaterialCardView
import com.google.firebase.firestore.ListenerRegistration
import com.tailortwins.viste.R
import com.tailortwins.viste.data.repository.OrderRepository
import com.tailortwins.viste.databinding.ActivityOrderTrackingBinding
import com.tailortwins.viste.model.OrderStatus
import com.tailortwins.viste.model.TailoringOrder
import com.tailortwins.viste.ui.common.BaseActivity
import com.tailortwins.viste.util.FormatUtils

class OrderTrackingActivity : BaseActivity() {

    private lateinit var binding: ActivityOrderTrackingBinding
    private lateinit var orderRepository: OrderRepository
    private var orderId: String = ""
    private var currentOrder: TailoringOrder? = null
    private var listener: ListenerRegistration? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityOrderTrackingBinding.inflate(layoutInflater)
        setContentView(binding.root)

        orderId = intent.getStringExtra(EXTRA_ORDER_ID).orEmpty()
        if (orderId.isBlank()) {
            finish()
            return
        }

        orderRepository = OrderRepository(this)
        binding.toolbar.setNavigationOnClickListener { finish() }
        binding.btnTrackOpenMaps.setOnClickListener { openGoogleMaps() }
    }

    override fun onStart() {
        super.onStart()
        listener?.remove()
        listener = orderRepository.observeOrderById(
            orderId = orderId,
            onChanged = { ord ->
                currentOrder = ord
                bindTracking(ord)
            },
            onError = { err -> showSnackbar(err) }
        )
    }

    override fun onStop() {
        super.onStop()
        listener?.remove()
        listener = null
    }

    private fun bindTracking(ord: TailoringOrder) {
        binding.tvTrackOrderHeader.text = "Order #${ord.orderId.take(10).uppercase()} • ${ord.garmentType}"
        val tailorText = if (ord.shopName.isNotBlank() || ord.tailorName.isNotBlank()) {
            "${ord.shopName.ifBlank { ord.tailorName }} (${ord.tailorContact.ifBlank { "No contact listed" }})"
        } else {
            "Waiting for a tailor to accept (OPEN)"
        }
        val coordsNote = if (ord.deliveryLat != 0.0 && ord.deliveryLng != 0.0) {
            "\nPinned Location: ${"%.5f".format(ord.deliveryLat)}, ${"%.5f".format(ord.deliveryLng)}"
        } else ""

        binding.tvTrackMeta.text = buildString {
            append("Current Status: ${ord.status} (${ord.deliveryStatus})\n")
            append("Tailor: $tailorText\n")
            append("Order Date: ${FormatUtils.formatDateTime(ord.orderDate)}\n")
            append("Expected Delivery: ${FormatUtils.formatDate(ord.expectedDeliveryDate)}\n")
            append("Total: ${FormatUtils.formatCurrency(ord.totalAmount)} • Payment: ${ord.paymentStatus}\n")
            append("Delivery Address: ${ord.deliveryAddress.ifBlank { "Studio Pickup" }}$coordsNote")
        }

        if (ord.delayReason.isNotBlank() || ord.delayHistory.isNotEmpty()) {
            val latest = ord.delayHistory.lastOrNull()
            binding.tvTrackDelayBanner.visibility = View.VISIBLE
            binding.tvTrackDelayBanner.text = if (latest != null) {
                "⚠ Delivery Delayed: ${latest.reason}\nPrevious Date: ${FormatUtils.formatDate(latest.previousDeliveryDate)} → Revised Date: ${FormatUtils.formatDate(latest.revisedDeliveryDate)}"
            } else {
                "⚠ Delivery Delay Notice: ${ord.delayReason}"
            }
        } else {
            binding.tvTrackDelayBanner.visibility = View.GONE
        }

        binding.btnTrackOpenMaps.visibility =
            if (ord.deliveryAddress.isNotBlank() || (ord.deliveryLat != 0.0 && ord.deliveryLng != 0.0)) View.VISIBLE else View.GONE

        render10Steps(ord)

        val historyLines = mutableListOf<String>()
        ord.statusHistory.forEach { h ->
            val from = if (h.previousStatus.isNotBlank()) "${h.previousStatus} → " else ""
            val note = if (h.notes.isNotBlank()) " • ${h.notes}" else ""
            historyLines.add("• $from${h.newStatus} (${FormatUtils.formatDateTime(h.timestamp)})$note")
        }
        ord.delayHistory.forEach { d ->
            historyLines.add("• DELAY: ${FormatUtils.formatDate(d.previousDeliveryDate)} → ${FormatUtils.formatDate(d.revisedDeliveryDate)} — ${d.reason} (${FormatUtils.formatDateTime(d.timestamp)})")
        }
        binding.tvTrackHistoryList.text = if (historyLines.isEmpty()) {
            "• Order Placed as ${ord.status} (${FormatUtils.formatDateTime(ord.createdAt)})"
        } else {
            historyLines.joinToString("\n")
        }
    }

    private fun render10Steps(ord: TailoringOrder) {
        binding.containerTimelineSteps.removeAllViews()
        val parsed = OrderStatus.fromLabel(ord.status)
        val currentStepIndex = when (parsed) {
            OrderStatus.OPEN, OrderStatus.PENDING -> 0
            OrderStatus.ACCEPTED, OrderStatus.CONFIRMED -> 1
            OrderStatus.MEASUREMENT_CONFIRMED, OrderStatus.MEASUREMENTS_PENDING -> 2
            OrderStatus.FABRIC_PENDING -> if (ord.patternPdfUrl.isNotBlank()) 3 else 2
            OrderStatus.CUTTING -> 4
            OrderStatus.STITCHING, OrderStatus.IN_PROGRESS -> 5
            OrderStatus.TRIAL_PENDING, OrderStatus.ALTERATION -> 6
            OrderStatus.READY -> 7
            OrderStatus.OUT_FOR_DELIVERY, OrderStatus.DISPATCHED -> 8
            OrderStatus.DELIVERED, OrderStatus.COMPLETED -> 9
            OrderStatus.CANCELLED -> -1
        }
        val effectiveIdx = if (currentStepIndex in 0..2 && ord.patternPdfUrl.isNotBlank()) 3 else currentStepIndex

        val steps = OrderStatus.timeline10Steps()
        steps.forEachIndexed { idx, (title, desc) ->
            val completed = effectiveIdx > idx || (effectiveIdx == 9 && idx == 9)
            val current = effectiveIdx == idx && !(effectiveIdx == 9 && idx == 9)

            val card = MaterialCardView(this).apply {
                radius = 20f
                cardElevation = 0f
                setCardBackgroundColor(
                    ContextCompat.getColor(
                        this@OrderTrackingActivity,
                        when {
                            completed -> R.color.status_success_bg
                            current -> R.color.status_info_bg
                            else -> R.color.surface_light
                        }
                    )
                )
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = 10 }
            }

            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(24, 18, 24, 18)
            }

            val iconView = ImageView(this).apply {
                layoutParams = LinearLayout.LayoutParams(56, 56).apply { marginEnd = 20 }
                setImageResource(
                    when {
                        idx >= 8 -> R.drawable.ic_delivery
                        idx == 3 -> R.drawable.ic_pattern
                        idx == 2 -> R.drawable.ic_ruler
                        else -> R.drawable.ic_orders
                    }
                )
                setColorFilter(
                    ContextCompat.getColor(
                        this@OrderTrackingActivity,
                        when {
                            completed -> R.color.status_success
                            current -> R.color.status_info
                            else -> R.color.text_hint
                        }
                    )
                )
            }

            val textCol = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }

            val stateTag = when {
                completed -> "✓ COMPLETED"
                current -> "● IN PROGRESS"
                else -> "○ PENDING"
            }

            textCol.addView(TextView(this).apply {
                text = "${idx + 1}. $title   [$stateTag]"
                textSize = 13.5f
                paint.isFakeBoldText = true
                setTextColor(
                    ContextCompat.getColor(
                        this@OrderTrackingActivity,
                        when {
                            completed -> R.color.status_success
                            current -> R.color.status_info
                            else -> R.color.text_secondary
                        }
                    )
                )
            })

            val matchingHist = ord.statusHistory.lastOrNull {
                it.newStatus.contains(title, true) ||
                    (idx == 0 && it.newStatus.equals("OPEN", true)) ||
                    (idx == 1 && it.newStatus.equals("ACCEPTED", true)) ||
                    (idx == 2 && it.newStatus.contains("MEASUREMENT", true)) ||
                    (idx == 4 && (it.newStatus.contains("CUT", true) || it.newStatus.contains("STARTED", true))) ||
                    (idx == 5 && it.newStatus.contains("STITCHING", true)) ||
                    (idx == 7 && it.newStatus.contains("READY", true)) ||
                    (idx == 8 && it.newStatus.contains("DELIVERY", true)) ||
                    (idx == 9 && it.newStatus.equals("DELIVERED", true))
            }
            val timeNote = matchingHist?.let { FormatUtils.formatDateTime(it.timestamp) }
                ?: if (idx == 0) FormatUtils.formatDateTime(ord.createdAt) else "Awaiting update"

            textCol.addView(TextView(this).apply {
                text = "$desc\nTime: $timeNote"
                textSize = 11.5f
                setTextColor(ContextCompat.getColor(this@OrderTrackingActivity, R.color.text_secondary))
            })

            row.addView(iconView)
            row.addView(textCol)
            card.addView(row)
            binding.containerTimelineSteps.addView(card)
        }
    }

    private fun openGoogleMaps() {
        val ord = currentOrder ?: return
        val uri = if (ord.deliveryLat != 0.0 && ord.deliveryLng != 0.0) {
            val label = Uri.encode(ord.deliveryAddress.ifBlank { "Delivery Location" })
            Uri.parse("geo:${ord.deliveryLat},${ord.deliveryLng}?q=${ord.deliveryLat},${ord.deliveryLng}($label)")
        } else {
            val q = Uri.encode(ord.deliveryAddress)
            Uri.parse("geo:0,0?q=$q")
        }
        val mapIntent = Intent(Intent.ACTION_VIEW, uri).apply { setPackage("com.google.android.apps.maps") }
        if (mapIntent.resolveActivity(packageManager) != null) {
            startActivity(mapIntent)
        } else {
            val browserIntent = Intent(
                Intent.ACTION_VIEW,
                if (ord.deliveryLat != 0.0 && ord.deliveryLng != 0.0) {
                    Uri.parse("https://maps.google.com/?q=${ord.deliveryLat},${ord.deliveryLng}")
                } else {
                    Uri.parse("https://maps.google.com/?q=${Uri.encode(ord.deliveryAddress)}")
                }
            )
            startActivity(browserIntent)
        }
    }

    companion object {
        const val EXTRA_ORDER_ID = "extra_order_id"
    }
}
