package com.tailortwins.viste.data.repository

import android.content.Context
import com.google.firebase.firestore.DocumentSnapshot
import com.tailortwins.viste.R
import com.tailortwins.viste.model.DeliveryStatus
import com.tailortwins.viste.model.DesignReference
import com.tailortwins.viste.model.FabricInventoryItem
import com.tailortwins.viste.model.OrderStatus
import com.tailortwins.viste.model.PaymentRecord
import com.tailortwins.viste.model.StaffMember
import com.tailortwins.viste.model.StudioAppointment
import com.tailortwins.viste.model.StudioNotification
import com.tailortwins.viste.model.TailorStudioProfile
import com.tailortwins.viste.model.TailoringOrder
import com.tailortwins.viste.model.WorkTask
import com.tailortwins.viste.util.FirebaseProvider
import com.tailortwins.viste.util.FormatUtils
import kotlinx.coroutines.tasks.await
import java.util.Calendar

data class StudioAnalyticsReport(
    val dailyOrders: Int = 0,
    val weeklyOrders: Int = 0,
    val monthlyOrders: Int = 0,
    val deliveredOrders: Int = 0,
    val pendingOrders: Int = 0,
    val cancelledOrders: Int = 0,
    val totalRevenue: Double = 0.0,
    val amountReceived: Double = 0.0,
    val pendingAmount: Double = 0.0,
    val todaysCollections: Double = 0.0,
    val monthlyCollections: Double = 0.0,
    val garmentCounts: List<Pair<String, Int>> = emptyList(),
    val topCustomers: List<Pair<String, Double>> = emptyList()
)

class StudioRepository(private val context: Context) {

    private fun requireDbAndUid(): Pair<com.google.firebase.firestore.FirebaseFirestore, String> {
        val db = FirebaseProvider.firestoreOrNull(context)
            ?: throw IllegalStateException(context.getString(R.string.error_firebase_not_configured))
        val uid = FirebaseProvider.authOrNull(context)?.currentUser?.uid
            ?: throw IllegalStateException("Please log in as a tailor to access studio data.")
        return db to uid
    }

    // ---- Tailor Studio Profile ----

    suspend fun getStudioProfile(): Result<TailorStudioProfile> = runCatching {
        val (db, uid) = requireDbAndUid()
        val authUser = FirebaseProvider.authOrNull(context)?.currentUser
        val doc = db.collection(COLLECTION_TAILORS).document(uid).get().await()
        if (doc.exists()) {
            TailorStudioProfile(
                tailorId = uid,
                tailorName = doc.getString("tailorName") ?: (authUser?.displayName ?: "Master Tailor"),
                studioName = doc.getString("studioName") ?: "TailorTwin Studio",
                phone = doc.getString("phone") ?: "",
                email = doc.getString("email") ?: (authUser?.email ?: ""),
                studioAddress = doc.getString("studioAddress") ?: "",
                logoBase64 = doc.getString("logoBase64") ?: "",
                workingHours = doc.getString("workingHours") ?: "10:00 AM - 8:00 PM (Mon - Sat)",
                servicesOffered = doc.getString("servicesOffered")
                    ?: "Bespoke Stitching, Alterations, Embroidery, Pattern Drafting",
                defaultCurrency = doc.getString("defaultCurrency") ?: "₹",
                measurementUnit = doc.getString("measurementUnit") ?: "in",
                updatedAt = FormatUtils.parseTimestamp(doc.get("updatedAt"))
            )
        } else {
            val userDoc = db.collection(AuthRepository.COLLECTION_USERS).document(uid).get().await()
            TailorStudioProfile(
                tailorId = uid,
                tailorName = userDoc.getString("fullName") ?: (authUser?.displayName ?: "Master Tailor"),
                studioName = userDoc.getString("studioName")?.takeIf { it.isNotBlank() }
                    ?: "${userDoc.getString("fullName") ?: "TailorTwin"} Studio",
                phone = userDoc.getString("phone") ?: "",
                email = userDoc.getString("email") ?: (authUser?.email ?: "")
            )
        }
    }

    suspend fun saveStudioProfile(profile: TailorStudioProfile): Result<TailorStudioProfile> = runCatching {
        val (db, uid) = requireDbAndUid()
        val now = System.currentTimeMillis()
        val clean = profile.copy(tailorId = uid, updatedAt = now)
        db.collection(COLLECTION_TAILORS).document(uid).set(clean.toMap()).await()
        // Keep top-level user display fields in sync
        runCatching {
            db.collection(AuthRepository.COLLECTION_USERS).document(uid).update(
                mapOf(
                    "fullName" to clean.tailorName,
                    "phone" to clean.phone,
                    "studioName" to clean.studioName,
                    "updatedAt" to now
                )
            ).await()
        }
        clean
    }

    // ---- Fabric & Materials Inventory ----

    suspend fun getInventory(): Result<List<FabricInventoryItem>> = runCatching {
        val (db, uid) = requireDbAndUid()
        val snap = db.collection(COLLECTION_INVENTORY)
            .whereEqualTo("tailorId", uid)
            .get()
            .await()
        snap.documents.mapNotNull { parseInventory(it) }
            .sortedBy { it.availableQuantity }
    }

    suspend fun saveInventoryItem(item: FabricInventoryItem): Result<FabricInventoryItem> = runCatching {
        val (db, uid) = requireDbAndUid()
        val isEdit = item.fabricId.isNotBlank()
        val ref = if (isEdit) {
            db.collection(COLLECTION_INVENTORY).document(item.fabricId)
        } else {
            db.collection(COLLECTION_INVENTORY).document()
        }
        val clean = item.copy(
            fabricId = ref.id,
            tailorId = uid,
            updatedAt = System.currentTimeMillis()
        )
        ref.set(clean.toMap()).await()
        if (clean.isLowStock()) {
            createNotificationIfAbsent(
                db, uid,
                title = "Low Stock Alert: ${clean.fabricName}",
                message = "Only ${FormatUtils.formatDecimal(clean.availableQuantity)} ${clean.unit} left (${clean.itemCategory}).",
                type = "LOW_STOCK",
                referenceId = clean.fabricId
            )
        }
        clean
    }

    suspend fun adjustInventoryQuantity(fabricId: String, delta: Double): Result<FabricInventoryItem> = runCatching {
        val (db, uid) = requireDbAndUid()
        val doc = db.collection(COLLECTION_INVENTORY).document(fabricId).get().await()
        val existing = parseInventory(doc) ?: throw IllegalStateException("Inventory item not found.")
        val nextQty = (existing.availableQuantity + delta).coerceAtLeast(0.0)
        val updated = existing.copy(
            tailorId = uid,
            availableQuantity = Math.round(nextQty * 10.0) / 10.0,
            updatedAt = System.currentTimeMillis()
        )
        db.collection(COLLECTION_INVENTORY).document(fabricId).set(updated.toMap()).await()
        if (updated.isLowStock()) {
            createNotificationIfAbsent(
                db, uid,
                title = "Low Stock Alert: ${updated.fabricName}",
                message = "Stock dropped to ${FormatUtils.formatDecimal(updated.availableQuantity)} ${updated.unit}.",
                type = "LOW_STOCK",
                referenceId = updated.fabricId
            )
        }
        updated
    }

    suspend fun deleteInventoryItem(fabricId: String): Result<Unit> = runCatching {
        val (db, _) = requireDbAndUid()
        db.collection(COLLECTION_INVENTORY).document(fabricId).delete().await()
    }

    // ---- Work Tasks ----

    suspend fun getWorkTasks(): Result<List<WorkTask>> = runCatching {
        val (db, uid) = requireDbAndUid()
        val snap = db.collection(COLLECTION_WORK_TASKS)
            .whereEqualTo("tailorId", uid)
            .get()
            .await()
        snap.documents.mapNotNull { parseWorkTask(it) }
            .sortedWith(compareBy<WorkTask> { it.isCompleted() }.thenBy { it.dueDate })
    }

    suspend fun saveWorkTask(task: WorkTask): Result<WorkTask> = runCatching {
        val (db, uid) = requireDbAndUid()
        val isEdit = task.taskId.isNotBlank()
        val ref = if (isEdit) {
            db.collection(COLLECTION_WORK_TASKS).document(task.taskId)
        } else {
            db.collection(COLLECTION_WORK_TASKS).document()
        }
        val now = System.currentTimeMillis()
        val clean = task.copy(
            taskId = ref.id,
            tailorId = uid,
            createdAt = if (isEdit && task.createdAt > 0L) task.createdAt else now,
            updatedAt = now
        )
        ref.set(clean.toMap()).await()
        clean
    }

    suspend fun deleteWorkTask(taskId: String): Result<Unit> = runCatching {
        val (db, _) = requireDbAndUid()
        db.collection(COLLECTION_WORK_TASKS).document(taskId).delete().await()
    }

    // ---- Calendar & Appointments ----

    suspend fun getAppointments(): Result<List<StudioAppointment>> = runCatching {
        val (db, uid) = requireDbAndUid()
        val snap = db.collection(COLLECTION_APPOINTMENTS)
            .whereEqualTo("tailorId", uid)
            .get()
            .await()
        snap.documents.mapNotNull { parseAppointment(it) }
            .sortedBy { it.scheduledAt }
    }

    suspend fun saveAppointment(appointment: StudioAppointment): Result<StudioAppointment> = runCatching {
        val (db, uid) = requireDbAndUid()
        val isEdit = appointment.appointmentId.isNotBlank()
        val ref = if (isEdit) {
            db.collection(COLLECTION_APPOINTMENTS).document(appointment.appointmentId)
        } else {
            db.collection(COLLECTION_APPOINTMENTS).document()
        }
        val clean = appointment.copy(
            appointmentId = ref.id,
            tailorId = uid,
            createdAt = if (isEdit && appointment.createdAt > 0L) appointment.createdAt else System.currentTimeMillis()
        )
        ref.set(clean.toMap()).await()
        clean
    }

    suspend fun deleteAppointment(appointmentId: String): Result<Unit> = runCatching {
        val (db, _) = requireDbAndUid()
        db.collection(COLLECTION_APPOINTMENTS).document(appointmentId).delete().await()
    }

    // ---- Design & Style Reference Library ----

    suspend fun getDesignReferences(): Result<List<DesignReference>> = runCatching {
        val (db, uid) = requireDbAndUid()
        val snap = db.collection(COLLECTION_DESIGN_REFS)
            .whereEqualTo("tailorId", uid)
            .get()
            .await()
        snap.documents.mapNotNull { parseDesignRef(it) }
            .sortedByDescending { it.createdAt }
    }

    suspend fun saveDesignReference(design: DesignReference): Result<DesignReference> = runCatching {
        val (db, uid) = requireDbAndUid()
        val isEdit = design.designId.isNotBlank()
        val ref = if (isEdit) {
            db.collection(COLLECTION_DESIGN_REFS).document(design.designId)
        } else {
            db.collection(COLLECTION_DESIGN_REFS).document()
        }
        val clean = design.copy(
            designId = ref.id,
            tailorId = uid,
            createdAt = if (isEdit && design.createdAt > 0L) design.createdAt else System.currentTimeMillis()
        )
        ref.set(clean.toMap()).await()
        clean
    }

    suspend fun deleteDesignReference(designId: String): Result<Unit> = runCatching {
        val (db, _) = requireDbAndUid()
        db.collection(COLLECTION_DESIGN_REFS).document(designId).delete().await()
    }

    // ---- Staff Management (Optional) ----

    suspend fun getStaffMembers(): Result<List<StaffMember>> = runCatching {
        val (db, uid) = requireDbAndUid()
        val snap = db.collection(COLLECTION_STAFF)
            .whereEqualTo("tailorId", uid)
            .get()
            .await()
        snap.documents.mapNotNull { parseStaff(it) }
            .sortedBy { it.name.lowercase() }
    }

    suspend fun saveStaffMember(staff: StaffMember): Result<StaffMember> = runCatching {
        val (db, uid) = requireDbAndUid()
        val isEdit = staff.staffId.isNotBlank()
        val ref = if (isEdit) {
            db.collection(COLLECTION_STAFF).document(staff.staffId)
        } else {
            db.collection(COLLECTION_STAFF).document()
        }
        val clean = staff.copy(
            staffId = ref.id,
            tailorId = uid,
            createdAt = if (isEdit && staff.createdAt > 0L) staff.createdAt else System.currentTimeMillis()
        )
        ref.set(clean.toMap()).await()
        clean
    }

    suspend fun deleteStaffMember(staffId: String): Result<Unit> = runCatching {
        val (db, _) = requireDbAndUid()
        db.collection(COLLECTION_STAFF).document(staffId).delete().await()
    }

    // ---- Payments & Revenue Ledger ----

    suspend fun getAllPaymentsForStudio(): Result<List<PaymentRecord>> = runCatching {
        val (db, uid) = requireDbAndUid()
        val snap = db.collection(OrderRepository.COLLECTION_PAYMENTS)
            .whereEqualTo("ownerId", uid)
            .get()
            .await()
        snap.documents.mapNotNull { doc ->
            if (!doc.exists()) return@mapNotNull null
            PaymentRecord(
                paymentId = doc.getString("paymentId") ?: doc.id,
                orderId = doc.getString("orderId") ?: "",
                customerId = doc.getString("customerId") ?: "",
                customerName = doc.getString("customerName") ?: "",
                customerEmail = doc.getString("customerEmail") ?: "",
                amount = (doc.get("amount") as? Number)?.toDouble() ?: 0.0,
                paymentDate = FormatUtils.parseTimestamp(doc.get("paymentDate")),
                paymentMethod = doc.getString("paymentMethod") ?: "Cash",
                paymentStatus = doc.getString("paymentStatus") ?: "Paid",
                notes = doc.getString("notes") ?: "",
                ownerId = doc.getString("ownerId") ?: "",
                tailorId = doc.getString("tailorId") ?: (doc.getString("ownerId") ?: "")
            )
        }.sortedByDescending { it.paymentDate }
    }

    fun computeAnalyticsReport(
        orders: List<TailoringOrder>,
        payments: List<PaymentRecord>
    ): StudioAnalyticsReport {
        val now = System.currentTimeMillis()
        val startOfDay = startOfDayMillis(now)
        val startOfWeek = now - 7L * 24 * 60 * 60 * 1000
        val startOfMonth = startOfMonthMillis(now)

        val activeOrders = orders.filter { OrderStatus.fromLabel(it.status) != OrderStatus.CANCELLED }
        val totalRevenue = activeOrders.sumOf { it.totalAmount }
        val received = activeOrders.sumOf { it.advanceAmount }
        val pending = activeOrders.sumOf { it.remainingAmount }

        val todayPay = payments.filter { it.paymentDate >= startOfDay }.sumOf { it.amount }
        val monthPay = payments.filter { it.paymentDate >= startOfMonth }.sumOf { it.amount }

        val garmentCounts = activeOrders.groupBy { it.garmentType.ifBlank { "Custom" } }
            .map { (garment, list) -> garment to list.size }
            .sortedByDescending { it.second }

        val topCustomers = activeOrders.groupBy { it.customerName.ifBlank { "Customer" } }
            .map { (name, list) -> name to list.sumOf { it.totalAmount } }
            .sortedByDescending { it.second }
            .take(5)

        return StudioAnalyticsReport(
            dailyOrders = orders.count { it.orderDate >= startOfDay },
            weeklyOrders = orders.count { it.orderDate >= startOfWeek },
            monthlyOrders = orders.count { it.orderDate >= startOfMonth },
            deliveredOrders = orders.count { OrderStatus.fromLabel(it.status) == OrderStatus.DELIVERED },
            pendingOrders = orders.count { OrderStatus.fromLabel(it.status).isOpenOrder() },
            cancelledOrders = orders.count { OrderStatus.fromLabel(it.status) == OrderStatus.CANCELLED },
            totalRevenue = totalRevenue,
            amountReceived = received,
            pendingAmount = pending,
            todaysCollections = todayPay,
            monthlyCollections = monthPay,
            garmentCounts = garmentCounts,
            topCustomers = topCustomers
        )
    }

    // ---- Notifications ----

    suspend fun getNotifications(): Result<List<StudioNotification>> = runCatching {
        val (db, uid) = requireDbAndUid()
        val snap = db.collection(COLLECTION_NOTIFICATIONS)
            .whereEqualTo("tailorId", uid)
            .get()
            .await()
        snap.documents.mapNotNull { parseNotification(it) }
            .sortedByDescending { it.createdAt }
    }

    suspend fun markNotificationRead(notificationId: String): Result<Unit> = runCatching {
        val (db, _) = requireDbAndUid()
        db.collection(COLLECTION_NOTIFICATIONS).document(notificationId)
            .update("isRead", true)
            .await()
    }

    suspend fun markAllNotificationsRead(): Result<Unit> = runCatching {
        val (db, uid) = requireDbAndUid()
        val snap = db.collection(COLLECTION_NOTIFICATIONS)
            .whereEqualTo("tailorId", uid)
            .whereEqualTo("isRead", false)
            .get()
            .await()
        snap.documents.forEach { it.reference.update("isRead", true).await() }
    }

    suspend fun recordNotification(
        title: String,
        message: String,
        type: String,
        referenceId: String
    ) {
        runCatching {
            val (db, uid) = requireDbAndUid()
            createNotificationIfAbsent(db, uid, title, message, type, referenceId)
        }
    }

    suspend fun syncStudioAlerts(
        orders: List<TailoringOrder>,
        inventory: List<FabricInventoryItem>
    ) {
        runCatching {
            val (db, uid) = requireDbAndUid()
            val now = System.currentTimeMillis()
            val twoDaysMs = 2L * 24 * 60 * 60 * 1000

            orders.filter { OrderStatus.fromLabel(it.status).isOpenOrder() }.forEach { order ->
                if (order.expectedDeliveryDate in 1 until now) {
                    createNotificationIfAbsent(
                        db, uid,
                        title = "Delayed Order: ${order.customerName}",
                        message = "${order.garmentType} delivery was due ${FormatUtils.formatDate(order.expectedDeliveryDate)}.",
                        type = "DELAYED_ORDER",
                        referenceId = "delayed_${order.orderId}"
                    )
                } else if (order.expectedDeliveryDate in now..(now + twoDaysMs)) {
                    createNotificationIfAbsent(
                        db, uid,
                        title = "Delivery Approaching: ${order.customerName}",
                        message = "${order.garmentType} due on ${FormatUtils.formatDate(order.expectedDeliveryDate)}.",
                        type = "DELIVERY_SOON",
                        referenceId = "del_soon_${order.orderId}"
                    )
                }

                if (order.trialDate in now..(now + twoDaysMs)) {
                    createNotificationIfAbsent(
                        db, uid,
                        title = "Trial Approaching: ${order.customerName}",
                        message = "${order.garmentType} trial scheduled for ${FormatUtils.formatDate(order.trialDate)}.",
                        type = "TRIAL_SOON",
                        referenceId = "trial_${order.orderId}"
                    )
                }

                if (order.remainingAmount > 0.0 && OrderStatus.fromLabel(order.status) == OrderStatus.READY) {
                    createNotificationIfAbsent(
                        db, uid,
                        title = "Pending Balance: ${order.customerName}",
                        message = "${FormatUtils.formatCurrency(order.remainingAmount)} pending on ready ${order.garmentType}.",
                        type = "PAYMENT_PENDING",
                        referenceId = "pay_${order.orderId}"
                    )
                }
            }

            inventory.filter { it.isLowStock() }.forEach { item ->
                createNotificationIfAbsent(
                    db, uid,
                    title = "Low Fabric Stock: ${item.fabricName}",
                    message = "Remaining ${FormatUtils.formatDecimal(item.availableQuantity)} ${item.unit} (${item.itemCategory}).",
                    type = "LOW_STOCK",
                    referenceId = "stock_${item.fabricId}"
                )
            }
        }
    }

    private suspend fun createNotificationIfAbsent(
        db: com.google.firebase.firestore.FirebaseFirestore,
        uid: String,
        title: String,
        message: String,
        type: String,
        referenceId: String
    ) {
        val docId = "${uid}_${referenceId}".replace("/", "_")
        val ref = db.collection(COLLECTION_NOTIFICATIONS).document(docId)
        val existing = ref.get().await()
        if (existing.exists()) return
        val notif = StudioNotification(
            notificationId = docId,
            tailorId = uid,
            title = title,
            message = message,
            type = type,
            referenceId = referenceId,
            isRead = false,
            createdAt = System.currentTimeMillis()
        )
        ref.set(notif.toMap()).await()
    }

    // ---- Parsers & Helpers ----

    private fun parseInventory(doc: DocumentSnapshot): FabricInventoryItem? {
        if (!doc.exists()) return null
        return FabricInventoryItem(
            fabricId = doc.getString("fabricId")?.takeIf { it.isNotBlank() } ?: doc.id,
            tailorId = doc.getString("tailorId") ?: (doc.getString("ownerId") ?: ""),
            itemCategory = doc.getString("itemCategory") ?: "Fabric",
            fabricName = doc.getString("fabricName") ?: "",
            fabricType = doc.getString("fabricType") ?: "",
            color = doc.getString("color") ?: "",
            shade = doc.getString("shade") ?: "",
            material = doc.getString("material") ?: "",
            pricePerMetre = (doc.get("pricePerMetre") as? Number)?.toDouble() ?: 0.0,
            availableQuantity = (doc.get("availableQuantity") as? Number)?.toDouble() ?: 0.0,
            lowStockThreshold = (doc.get("lowStockThreshold") as? Number)?.toDouble() ?: 3.0,
            unit = doc.getString("unit") ?: "m",
            supplier = doc.getString("supplier") ?: "",
            purchaseDate = FormatUtils.parseTimestamp(doc.get("purchaseDate")),
            updatedAt = FormatUtils.parseTimestamp(doc.get("updatedAt"))
        )
    }

    private fun parseWorkTask(doc: DocumentSnapshot): WorkTask? {
        if (!doc.exists()) return null
        return WorkTask(
            taskId = doc.getString("taskId")?.takeIf { it.isNotBlank() } ?: doc.id,
            tailorId = doc.getString("tailorId") ?: (doc.getString("ownerId") ?: ""),
            orderId = doc.getString("orderId") ?: "",
            customerId = doc.getString("customerId") ?: "",
            customerName = doc.getString("customerName") ?: "",
            garmentType = doc.getString("garmentType") ?: "",
            stage = doc.getString("stage") ?: "Stitching",
            priority = doc.getString("priority") ?: "Medium",
            dueDate = FormatUtils.parseTimestamp(doc.get("dueDate")),
            status = doc.getString("status") ?: "Pending",
            assignedStaffId = doc.getString("assignedStaffId") ?: "",
            assignedStaffName = doc.getString("assignedStaffName") ?: "",
            notes = doc.getString("notes") ?: "",
            createdAt = FormatUtils.parseTimestamp(doc.get("createdAt")),
            updatedAt = FormatUtils.parseTimestamp(doc.get("updatedAt"))
        )
    }

    private fun parseAppointment(doc: DocumentSnapshot): StudioAppointment? {
        if (!doc.exists()) return null
        return StudioAppointment(
            appointmentId = doc.getString("appointmentId")?.takeIf { it.isNotBlank() } ?: doc.id,
            tailorId = doc.getString("tailorId") ?: (doc.getString("ownerId") ?: ""),
            customerId = doc.getString("customerId") ?: "",
            customerName = doc.getString("customerName") ?: "",
            customerPhone = doc.getString("customerPhone") ?: "",
            orderId = doc.getString("orderId") ?: "",
            type = doc.getString("type") ?: "Trial",
            scheduledAt = FormatUtils.parseTimestamp(doc.get("scheduledAt")),
            status = doc.getString("status") ?: "Scheduled",
            notes = doc.getString("notes") ?: "",
            createdAt = FormatUtils.parseTimestamp(doc.get("createdAt"))
        )
    }

    private fun parseDesignRef(doc: DocumentSnapshot): DesignReference? {
        if (!doc.exists()) return null
        return DesignReference(
            designId = doc.getString("designId")?.takeIf { it.isNotBlank() } ?: doc.id,
            tailorId = doc.getString("tailorId") ?: (doc.getString("ownerId") ?: ""),
            customerId = doc.getString("customerId") ?: "",
            customerName = doc.getString("customerName") ?: "",
            category = doc.getString("category") ?: "Blouse Design",
            title = doc.getString("title") ?: "",
            notes = doc.getString("notes") ?: "",
            imageBase64 = doc.getString("imageBase64") ?: "",
            createdAt = FormatUtils.parseTimestamp(doc.get("createdAt"))
        )
    }

    private fun parseStaff(doc: DocumentSnapshot): StaffMember? {
        if (!doc.exists()) return null
        return StaffMember(
            staffId = doc.getString("staffId")?.takeIf { it.isNotBlank() } ?: doc.id,
            tailorId = doc.getString("tailorId") ?: (doc.getString("ownerId") ?: ""),
            name = doc.getString("name") ?: "",
            role = doc.getString("role") ?: "Tailor",
            phone = doc.getString("phone") ?: "",
            active = doc.getBoolean("active") ?: true,
            createdAt = FormatUtils.parseTimestamp(doc.get("createdAt"))
        )
    }

    private fun parseNotification(doc: DocumentSnapshot): StudioNotification? {
        if (!doc.exists()) return null
        return StudioNotification(
            notificationId = doc.getString("notificationId")?.takeIf { it.isNotBlank() } ?: doc.id,
            tailorId = doc.getString("tailorId") ?: (doc.getString("ownerId") ?: ""),
            title = doc.getString("title") ?: "",
            message = doc.getString("message") ?: "",
            type = doc.getString("type") ?: "INFO",
            referenceId = doc.getString("referenceId") ?: "",
            isRead = doc.getBoolean("isRead") ?: false,
            createdAt = FormatUtils.parseTimestamp(doc.get("createdAt"))
        )
    }

    private fun startOfDayMillis(now: Long): Long {
        val cal = Calendar.getInstance().apply {
            timeInMillis = now
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return cal.timeInMillis
    }

    private fun startOfMonthMillis(now: Long): Long {
        val cal = Calendar.getInstance().apply {
            timeInMillis = now
            set(Calendar.DAY_OF_MONTH, 1)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return cal.timeInMillis
    }

    companion object {
        const val COLLECTION_TAILORS = "tailors"
        const val COLLECTION_INVENTORY = "inventory"
        const val COLLECTION_WORK_TASKS = "work_tasks"
        const val COLLECTION_APPOINTMENTS = "appointments"
        const val COLLECTION_DESIGN_REFS = "design_references"
        const val COLLECTION_STAFF = "staff_members"
        const val COLLECTION_NOTIFICATIONS = "notifications"
    }
}
