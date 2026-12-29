package com.tailortwins.viste.ui.studio

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.datepicker.MaterialDatePicker
import com.tailortwins.viste.R
import com.tailortwins.viste.data.repository.CustomerRepository
import com.tailortwins.viste.data.repository.OrderRepository
import com.tailortwins.viste.data.repository.StudioRepository
import com.tailortwins.viste.databinding.ActivityCalendarAppointmentsBinding
import com.tailortwins.viste.databinding.DialogAppointmentBinding
import com.tailortwins.viste.databinding.ItemAppointmentBinding
import com.tailortwins.viste.model.Customer
import com.tailortwins.viste.model.OrderStatus
import com.tailortwins.viste.model.StudioAppointment
import com.tailortwins.viste.model.TailoringOrder
import com.tailortwins.viste.ui.common.BaseActivity
import com.tailortwins.viste.ui.order.OrderDetailActivity
import com.tailortwins.viste.util.FormatUtils
import com.tailortwins.viste.util.InputValidator
import kotlinx.coroutines.launch
import java.util.Calendar

class CalendarAppointmentsActivity : BaseActivity() {

    private lateinit var binding: ActivityCalendarAppointmentsBinding
    private lateinit var studioRepository: StudioRepository
    private lateinit var orderRepository: OrderRepository
    private lateinit var customerRepository: CustomerRepository
    private lateinit var adapter: CalendarAdapter

    private var appointments: List<StudioAppointment> = emptyList()
    private var orders: List<TailoringOrder> = emptyList()
    private var customers: List<Customer> = emptyList()
    private var selectedDateMillis: Long = System.currentTimeMillis()

    sealed class CalRow {
        data class AppointmentRow(val appt: StudioAppointment) : CalRow()
        data class OrderEventRow(val order: TailoringOrder, val kind: String, val dateMillis: Long, val overdue: Boolean) : CalRow()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityCalendarAppointmentsBinding.inflate(layoutInflater)
        setContentView(binding.root)

        studioRepository = StudioRepository(this)
        orderRepository = OrderRepository(this)
        customerRepository = CustomerRepository(this)

        binding.toolbar.setNavigationOnClickListener { finish() }

        adapter = CalendarAdapter(
            onRowClick = { row ->
                if (row is CalRow.OrderEventRow) {
                    startActivity(
                        Intent(this, OrderDetailActivity::class.java)
                            .putExtra(OrderDetailActivity.EXTRA_ORDER_ID, row.order.orderId)
                    )
                }
            },
            onMarkDone = { appt ->
                lifecycleScope.launch {
                    studioRepository.saveAppointment(appt.copy(status = "Completed"))
                    loadCalendarData()
                }
            },
            onDeleteAppt = { appt ->
                lifecycleScope.launch {
                    studioRepository.deleteAppointment(appt.appointmentId)
                    loadCalendarData()
                }
            }
        )
        binding.rvCalendarEvents.layoutManager = LinearLayoutManager(this)
        binding.rvCalendarEvents.adapter = adapter

        binding.calendarView.setOnDateChangeListener { _, year, month, dayOfMonth ->
            val cal = Calendar.getInstance().apply {
                set(year, month, dayOfMonth, 10, 0, 0)
                set(Calendar.MILLISECOND, 0)
            }
            selectedDateMillis = cal.timeInMillis
            binding.chipCalSelectedDate.isChecked = true
            renderEvents()
        }

        binding.chipGroupCalFilter.setOnCheckedStateChangeListener { _, _ -> renderEvents() }
        binding.fabAddAppointment.setOnClickListener { showAddAppointmentDialog() }
    }

    override fun onResume() {
        super.onResume()
        loadCalendarData()
    }

    private fun loadCalendarData() {
        lifecycleScope.launch {
            appointments = studioRepository.getAppointments().getOrDefault(emptyList())
            orders = orderRepository.getOrders().getOrDefault(emptyList())
            customers = customerRepository.getCustomers().getOrDefault(emptyList())
            renderEvents()
        }
    }

    private fun renderEvents() {
        val now = System.currentTimeMillis()
        val checkedId = binding.chipGroupCalFilter.checkedChipId

        val openOrders = orders.filter { OrderStatus.fromLabel(it.status).isOpenOrder() }
        val orderEvents = buildList {
            openOrders.forEach { order ->
                if (order.trialDate > 0L) {
                    add(CalRow.OrderEventRow(order, "Trial", order.trialDate, order.trialDate < now))
                }
                add(
                    CalRow.OrderEventRow(
                        order,
                        "Delivery",
                        order.expectedDeliveryDate,
                        order.expectedDeliveryDate < now
                    )
                )
            }
        }
        val apptRows = appointments.map { CalRow.AppointmentRow(it) }

        val rows: List<CalRow> = when (checkedId) {
            R.id.chipCalSelectedDate -> {
                binding.tvCalSectionInfo.text = "Schedule for ${FormatUtils.formatDate(selectedDateMillis)}"
                val dayAppts = apptRows.filter { isSameDay(it.appt.scheduledAt, selectedDateMillis) }
                val dayOrders = orderEvents.filter { isSameDay(it.dateMillis, selectedDateMillis) }
                dayAppts + dayOrders
            }
            R.id.chipCalOverdue -> {
                binding.tvCalSectionInfo.text = "Overdue Orders"
                orderEvents.filter { it.kind == "Delivery" && it.overdue }
                    .sortedBy { it.dateMillis }
            }
            else -> {
                binding.tvCalSectionInfo.text = "Upcoming Appointments, Trials & Deliveries"
                val upcomingAppts = apptRows.filter { !it.appt.status.equals("Completed", true) }
                val upcomingOrders = orderEvents.filter { !it.overdue || it.kind == "Delivery" }
                (upcomingAppts + upcomingOrders).sortedBy {
                    when (it) {
                        is CalRow.AppointmentRow -> it.appt.scheduledAt
                        is CalRow.OrderEventRow -> it.dateMillis
                    }
                }
            }
        }

        adapter.submitList(rows)
        binding.tvCalEmpty.visibility = if (rows.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun isSameDay(t1: Long, t2: Long): Boolean {
        val c1 = Calendar.getInstance().apply { timeInMillis = t1 }
        val c2 = Calendar.getInstance().apply { timeInMillis = t2 }
        return c1.get(Calendar.YEAR) == c2.get(Calendar.YEAR) &&
            c1.get(Calendar.DAY_OF_YEAR) == c2.get(Calendar.DAY_OF_YEAR)
    }

    private fun showAddAppointmentDialog() {
        val db = DialogAppointmentBinding.inflate(layoutInflater)
        var pickedCustomer: Customer? = null
        var apptDate = selectedDateMillis

        val custLabels = customers.map { "${it.fullName} (${it.phone})" }
        db.actvApptCustomer.setAdapter(
            ArrayAdapter(this, android.R.layout.simple_dropdown_item_1line, custLabels)
        )
        db.actvApptCustomer.setOnItemClickListener { _, _, pos, _ ->
            pickedCustomer = customers.getOrNull(pos)
            pickedCustomer?.let {
                db.etApptCustomerName.setText(it.fullName)
                db.etApptCustomerPhone.setText(it.phone)
            }
        }

        val types = listOf("Measurement", "Trial", "Delivery", "Consultation")
        db.actvApptType.setAdapter(ArrayAdapter(this, android.R.layout.simple_dropdown_item_1line, types))
        db.actvApptType.setText("Trial", false)
        db.etApptDate.setText(FormatUtils.formatDate(apptDate))
        db.etApptDate.setOnClickListener {
            val picker = MaterialDatePicker.Builder.datePicker()
                .setTitleText("Select Appointment Date")
                .setSelection(apptDate)
                .build()
            picker.addOnPositiveButtonClickListener { millis ->
                apptDate = millis
                db.etApptDate.setText(FormatUtils.formatDate(millis))
            }
            picker.show(supportFragmentManager, "appt_date")
        }

        val dialog = AlertDialog.Builder(this).setView(db.root).create()
        db.btnCancelAppt.setOnClickListener { dialog.dismiss() }
        db.btnSaveAppt.setOnClickListener {
            val name = db.etApptCustomerName.text?.toString()?.trim().orEmpty()
            val phone = db.etApptCustomerPhone.text?.toString()?.trim().orEmpty()
            if (name.isEmpty()) {
                showSnackbar("Please enter or pick a customer.")
                return@setOnClickListener
            }
            if (!InputValidator.isValidPhone(phone)) {
                showSnackbar("Please enter a valid 10-digit customer phone.")
                return@setOnClickListener
            }
            val type = db.actvApptType.text?.toString()?.trim().orEmpty().ifBlank { "Trial" }
            val notes = db.etApptNotes.text?.toString()?.trim().orEmpty()
            dialog.dismiss()

            showLoading("Saving appointment…")
            lifecycleScope.launch {
                val res = studioRepository.saveAppointment(
                    StudioAppointment(
                        customerId = pickedCustomer?.customerId.orEmpty(),
                        customerName = name,
                        customerPhone = InputValidator.normalizePhone(phone),
                        type = type,
                        scheduledAt = apptDate,
                        notes = notes
                    )
                )
                hideLoading()
                res.onSuccess {
                    showSnackbar("Appointment scheduled")
                    loadCalendarData()
                }.onFailure { err ->
                    showSnackbar(err.localizedMessage ?: "Failed to save appointment.")
                }
            }
        }
        dialog.show()
    }

    class CalendarAdapter(
        private val onRowClick: (CalRow) -> Unit,
        private val onMarkDone: (StudioAppointment) -> Unit,
        private val onDeleteAppt: (StudioAppointment) -> Unit
    ) : RecyclerView.Adapter<CalendarAdapter.Holder>() {

        private val items = mutableListOf<CalRow>()

        fun submitList(list: List<CalRow>) {
            items.clear()
            items.addAll(list)
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
            val b = ItemAppointmentBinding.inflate(LayoutInflater.from(parent.context), parent, false)
            return Holder(b)
        }

        override fun onBindViewHolder(holder: Holder, position: Int) = holder.bind(items[position])

        override fun getItemCount(): Int = items.size

        inner class Holder(private val b: ItemAppointmentBinding) : RecyclerView.ViewHolder(b.root) {
            fun bind(row: CalRow) {
                val ctx = b.root.context
                when (row) {
                    is CalRow.AppointmentRow -> {
                        val a = row.appt
                        b.tvCalItemTitle.text = "${a.type} • ${a.customerName}"
                        b.tvCalItemMeta.text =
                            "Phone: ${a.customerPhone} • Date: ${FormatUtils.formatDate(a.scheduledAt)}${if (a.notes.isNotBlank()) "\n${a.notes}" else ""}"
                        b.tvCalItemBadge.text = a.status.uppercase()
                        val done = a.status.equals("Completed", true)
                        b.tvCalItemBadge.setBackgroundColor(
                            ContextCompat.getColor(ctx, if (done) R.color.status_success_bg else R.color.status_info_bg)
                        )
                        b.tvCalItemBadge.setTextColor(
                            ContextCompat.getColor(ctx, if (done) R.color.status_success else R.color.status_info)
                        )
                        b.layoutCalActions.visibility = View.VISIBLE
                        b.btnCalActionComplete.isEnabled = !done
                        b.btnCalActionComplete.setOnClickListener { onMarkDone(a) }
                        b.btnCalDelete.setOnClickListener { onDeleteAppt(a) }
                    }
                    is CalRow.OrderEventRow -> {
                        val o = row.order
                        b.tvCalItemTitle.text = "${row.kind} • ${o.customerName} (${o.garmentType})"
                        b.tvCalItemMeta.text =
                            "Phone: ${o.customerPhone.ifBlank { "-" }} • Date: ${FormatUtils.formatDate(row.dateMillis)} • Status: ${o.status}"
                        b.tvCalItemBadge.text = if (row.overdue) "OVERDUE" else row.kind.uppercase()
                        b.tvCalItemBadge.setBackgroundColor(
                            ContextCompat.getColor(
                                ctx,
                                if (row.overdue) R.color.status_error_bg else R.color.accent_gold_light
                            )
                        )
                        b.tvCalItemBadge.setTextColor(
                            ContextCompat.getColor(
                                ctx,
                                if (row.overdue) R.color.status_error else R.color.accent_gold_dark
                            )
                        )
                        b.layoutCalActions.visibility = View.GONE
                    }
                }
                b.root.setOnClickListener { onRowClick(row) }
            }
        }
    }
}
