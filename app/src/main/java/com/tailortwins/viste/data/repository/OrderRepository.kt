package com.tailortwins.viste.data.repository

import android.content.Context
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.ListenerRegistration
import com.tailortwins.viste.R
import com.tailortwins.viste.model.DashboardStats
import com.tailortwins.viste.model.DelayRecord
import com.tailortwins.viste.model.DeliveryStatus
import com.tailortwins.viste.model.OrderItem
import com.tailortwins.viste.model.OrderStatus
import com.tailortwins.viste.model.PaymentRecord
import com.tailortwins.viste.model.StatusHistoryEntry
import com.tailortwins.viste.model.TailoringOrder
import com.tailortwins.viste.util.FirebaseProvider
import com.tailortwins.viste.util.FormatUtils
import com.tailortwins.viste.util.InputValidator
import com.tailortwins.viste.util.SessionManager
import kotlinx.coroutines.tasks.await

class OrderRepository(private val context: Context) {

    private val customerRepository = CustomerRepository(context)

    fun observeAvailableOpenOrders(
        onChanged: (List<TailoringOrder>) -> Unit,
        onError: (String) -> Unit
    ): ListenerRegistration? {
        val db = FirebaseProvider.firestoreOrNull(context) ?: return null
        val uid = FirebaseProvider.authOrNull(context)?.currentUser?.uid ?: return null
        if (uid.isBlank()) return null
        return db.collection(COLLECTION_ORDERS)
            .whereEqualTo("status", OrderStatus.OPEN.label)
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    onError(err.localizedMessage ?: "Failed to listen for open orders.")
                    return@addSnapshotListener
                }
                val items = snap?.documents.orEmpty()
                    .mapNotNull { parseOrder(it) }
                    .filter { it.assignedTailorId.isBlank() && it.tailorId.isBlank() }
                    .sortedByDescending { it.createdAt }
                onChanged(items)
            }
    }

    fun observeCustomerOrders(
        onChanged: (List<TailoringOrder>) -> Unit,
        onError: (String) -> Unit
    ): ListenerRegistration? {
        val db = FirebaseProvider.firestoreOrNull(context) ?: return null
        val uid = FirebaseProvider.authOrNull(context)?.currentUser?.uid ?: return null
        return db.collection(COLLECTION_ORDERS)
            .whereEqualTo("customerId", uid)
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    onError(err.localizedMessage ?: "Failed to observe your orders.")
                    return@addSnapshotListener
                }
                val items = snap?.documents.orEmpty()
                    .mapNotNull { parseOrder(it) }
                    .sortedByDescending { it.createdAt }
                onChanged(items)
            }
    }

    fun observeTailorAssignedOrders(
        onChanged: (List<TailoringOrder>) -> Unit,
        onError: (String) -> Unit
    ): ListenerRegistration? {
        val db = FirebaseProvider.firestoreOrNull(context) ?: return null
        val uid = FirebaseProvider.authOrNull(context)?.currentUser?.uid ?: return null
        return db.collection(COLLECTION_ORDERS)
            .whereEqualTo("tailorId", uid)
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    onError(err.localizedMessage ?: "Failed to observe studio orders.")
                    return@addSnapshotListener
                }
                val items = snap?.documents.orEmpty()
                    .mapNotNull { parseOrder(it) }
                    .sortedByDescending { it.createdAt }
                onChanged(items)
            }
    }

    fun observeOrderById(
        orderId: String,
        onChanged: (TailoringOrder) -> Unit,
        onError: (String) -> Unit
    ): ListenerRegistration? {
        val db = FirebaseProvider.firestoreOrNull(context) ?: return null
        return db.collection(COLLECTION_ORDERS).document(orderId)
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    onError(err.localizedMessage ?: "Failed to sync order updates.")
                    return@addSnapshotListener
                }
                val order = snap?.let { parseOrder(it) }
                if (order != null) onChanged(order)
            }
    }

    suspend fun getOrders(customerId: String? = null): Result<List<TailoringOrder>> {
        val db = FirebaseProvider.firestoreOrNull(context)
            ?: return Result.failure(IllegalStateException(context.getString(R.string.error_firebase_not_configured)))
        val auth = FirebaseProvider.authOrNull(context)
        val uid = auth?.currentUser?.uid
            ?: return Result.failure(IllegalStateException("Please log in to view orders."))
        val profile = SessionManager.getInstance(context).getUserProfile()
        val userEmail = (profile?.email?.takeIf { it.isNotBlank() } ?: auth.currentUser?.email.orEmpty()).trim()
        val isCustomer = profile?.isCustomer() == true

        return try {
            if (!customerId.isNullOrBlank()) {
                val snapshot = if (isCustomer) {
                    db.collection(COLLECTION_ORDERS)
                        .whereEqualTo("customerId", customerId)
                        .get()
                        .await()
                } else {
                    db.collection(COLLECTION_ORDERS)
                        .whereEqualTo("customerId", customerId)
                        .whereEqualTo("ownerId", uid)
                        .get()
                        .await()
                }
                val items = snapshot.documents
                    .mapNotNull { parseOrder(it) }
                    .filter {
                        it.ownerId == uid ||
                            it.tailorId == uid ||
                            it.customerId == uid ||
                            (userEmail.isNotBlank() && it.customerEmail.equals(userEmail, ignoreCase = true))
                    }
                    .sortedByDescending { it.createdAt }
                return Result.success(items)
            }

            if (isCustomer) {
                val merged = LinkedHashMap<String, TailoringOrder>()
                val byCustomerId = db.collection(COLLECTION_ORDERS)
                    .whereEqualTo("customerId", uid)
                    .get()
                    .await()
                val byOwnerId = db.collection(COLLECTION_ORDERS)
                    .whereEqualTo("ownerId", uid)
                    .get()
                    .await()
                (byCustomerId.documents + byOwnerId.documents)
                    .mapNotNull { parseOrder(it) }
                    .forEach { merged[it.orderId] = it }

                if (userEmail.isNotBlank()) {
                    val byEmail = db.collection(COLLECTION_ORDERS)
                        .whereEqualTo("customerEmail", userEmail)
                        .get()
                        .await()
                    byEmail.documents
                        .mapNotNull { parseOrder(it) }
                        .forEach { merged[it.orderId] = it }
                }
                return Result.success(merged.values.sortedByDescending { it.createdAt })
            }

                val byOwnerId = db.collection(COLLECTION_ORDERS)
                    .whereEqualTo("ownerId", uid)
                    .get()
                    .await()
                val byTailorId = db.collection(COLLECTION_ORDERS)
                    .whereEqualTo("tailorId", uid)
                    .get()
                    .await()
                val merged = LinkedHashMap<String, TailoringOrder>()
                (byOwnerId.documents + byTailorId.documents)
                    .mapNotNull { parseOrder(it) }
                    .forEach { merged[it.orderId] = it }
                Result.success(merged.values.sortedByDescending { it.createdAt })
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun getOrderById(orderId: String): Result<TailoringOrder> {
        val db = FirebaseProvider.firestoreOrNull(context)
            ?: return Result.failure(IllegalStateException(context.getString(R.string.error_firebase_not_configured)))
        return try {
            val doc = db.collection(COLLECTION_ORDERS).document(orderId).get().await()
            val order = parseOrder(doc)
                ?: return Result.failure(IllegalStateException("Order not found."))
            Result.success(order)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun saveOrder(order: TailoringOrder): Result<TailoringOrder> {
        val db = FirebaseProvider.firestoreOrNull(context)
            ?: return Result.failure(IllegalStateException(context.getString(R.string.error_firebase_not_configured)))
        val uid = FirebaseProvider.authOrNull(context)?.currentUser?.uid
            ?: return Result.failure(IllegalStateException("Please log in to save order."))

        return try {
            val isEdit = order.orderId.isNotBlank()
            val docRef = if (isEdit) {
                db.collection(COLLECTION_ORDERS).document(order.orderId)
            } else {
                db.collection(COLLECTION_ORDERS).document()
            }

            val now = System.currentTimeMillis()
            val remaining = InputValidator.calculateRemainingBalance(order.totalAmount, order.advanceAmount)
            val record = order.copy(
                orderId = docRef.id,
                remainingAmount = remaining,
                ownerId = uid,
                tailorId = uid,
                createdAt = if (isEdit && order.createdAt > 0L) order.createdAt else now,
                updatedAt = now
            )

            docRef.set(record.toMap()).await()

            if (!isEdit && record.advanceAmount > 0.0) {
                val paymentRef = db.collection(COLLECTION_PAYMENTS).document()
                val payment = PaymentRecord(
                    paymentId = paymentRef.id,
                    orderId = record.orderId,
                    customerId = record.customerId,
                    customerName = record.customerName,
                    customerEmail = record.customerEmail,
                    amount = record.advanceAmount,
                    paymentDate = now,
                    paymentMethod = "Advance",
                    paymentStatus = if (remaining <= 0.0) "Paid" else "Partial",
                    notes = "Initial advance at order creation",
                    ownerId = uid,
                    tailorId = uid
                )
                paymentRef.set(payment.toMap()).await()
            }

            Result.success(record)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun updateOrderStatusAndDelivery(
        orderId: String,
        newStatus: String,
        newDeliveryStatus: String,
        deliveryNotes: String
    ): Result<TailoringOrder> {
        val db = FirebaseProvider.firestoreOrNull(context)
            ?: return Result.failure(IllegalStateException(context.getString(R.string.error_firebase_not_configured)))
        val uid = FirebaseProvider.authOrNull(context)?.currentUser?.uid
            ?: return Result.failure(IllegalStateException("Please log in to update order."))

        return try {
            val existing = getOrderById(orderId).getOrThrow()
            val assignedTailor = existing.assignedTailorId.ifBlank { existing.tailorId }.ifBlank { existing.selectedTailorId }
            if (assignedTailor.isNotBlank() && assignedTailor != uid) {
                return Result.failure(IllegalStateException("Only the assigned tailor can update this order's status."))
            }
            val now = System.currentTimeMillis()
            val nextHistory = existing.statusHistory + StatusHistoryEntry(
                previousStatus = existing.status,
                newStatus = newStatus,
                updatedByUid = uid,
                updatedByRole = "tailor",
                timestamp = now,
                notes = deliveryNotes.trim()
            )
            val updated = existing.copy(
                status = newStatus,
                deliveryStatus = newDeliveryStatus,
                deliveryNotes = deliveryNotes.trim(),
                statusHistory = nextHistory,
                assignedTailorId = existing.assignedTailorId.ifBlank { uid },
                ownerId = existing.ownerId.ifBlank { uid },
                tailorId = existing.tailorId.ifBlank { uid },
                updatedAt = now
            )
            db.collection(COLLECTION_ORDERS).document(orderId).set(updated.toMap()).await()
            // Also persist immutable subcollection record under orders/{orderId}/statusHistory/{historyId}
            runCatching {
                val histRef = db.collection(COLLECTION_ORDERS)
                    .document(orderId)
                    .collection("statusHistory")
                    .document()
                histRef.set(
                    mapOf(
                        "historyId" to histRef.id,
                        "status" to newStatus,
                        "previousStatus" to existing.status,
                        "description" to (deliveryNotes.trim().ifBlank { "Status updated to $newStatus ($newDeliveryStatus)" }),
                        "updatedBy" to uid,
                        "updatedAt" to now,
                        "location" to existing.deliveryAddress,
                        "reason" to deliveryNotes.trim()
                    )
                ).await()
            }
            if (existing.customerId.isNotBlank() && existing.customerId != uid) {
                MarketplaceRepository(context).createUserNotification(
                    targetUserId = existing.customerId,
                    title = "Order Status: ${updated.status}",
                    message = "${updated.garmentType} moved from ${existing.status} to ${updated.status} (${updated.deliveryStatus})${if (deliveryNotes.isNotBlank()) " — $deliveryNotes" else ""}",
                    type = "ORDER_STATUS",
                    referenceId = "st_${orderId}_${updated.updatedAt}",
                    orderId = orderId
                )
            }
            Result.success(updated)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun reportOrderDelay(
        orderId: String,
        revisedDeliveryDate: Long,
        reason: String
    ): Result<TailoringOrder> {
        val db = FirebaseProvider.firestoreOrNull(context)
            ?: return Result.failure(IllegalStateException(context.getString(R.string.error_firebase_not_configured)))
        val uid = FirebaseProvider.authOrNull(context)?.currentUser?.uid
            ?: return Result.failure(IllegalStateException("Please log in."))

        return try {
            val existing = getOrderById(orderId).getOrThrow()
            val assigned = existing.assignedTailorId.ifBlank { existing.tailorId }.ifBlank { existing.selectedTailorId }
            if (assigned.isNotBlank() && assigned != uid) {
                return Result.failure(IllegalStateException("Only the assigned tailor can report a delay."))
            }
            val now = System.currentTimeMillis()
            val prevDate = existing.expectedDeliveryDate
            val cleanReason = reason.trim().ifBlank { "Tailoring workload / material delay" }
            val delayEntry = DelayRecord(
                previousDeliveryDate = prevDate,
                revisedDeliveryDate = revisedDeliveryDate,
                reason = cleanReason,
                updatedByUid = uid,
                timestamp = now
            )
            val delayNote = "Delayed (${FormatUtils.formatDate(prevDate)} → ${FormatUtils.formatDate(revisedDeliveryDate)}): $cleanReason"
            val updated = existing.copy(
                previousDeliveryDate = prevDate,
                expectedDeliveryDate = revisedDeliveryDate,
                delayReason = cleanReason,
                delayHistory = existing.delayHistory + delayEntry,
                deliveryNotes = delayNote,
                statusHistory = existing.statusHistory + StatusHistoryEntry(
                    previousStatus = existing.status,
                    newStatus = existing.status,
                    updatedByUid = uid,
                    updatedByRole = "tailor",
                    timestamp = now,
                    notes = delayNote
                ),
                updatedAt = now
            )
            db.collection(COLLECTION_ORDERS).document(orderId).set(updated.toMap()).await()
            runCatching {
                val histRef = db.collection(COLLECTION_ORDERS).document(orderId).collection("statusHistory").document()
                histRef.set(
                    mapOf(
                        "historyId" to histRef.id,
                        "status" to "DELAYED",
                        "description" to delayNote,
                        "updatedBy" to uid,
                        "updatedAt" to now,
                        "reason" to cleanReason
                    )
                ).await()
            }
            if (existing.customerId.isNotBlank()) {
                MarketplaceRepository(context).createUserNotification(
                    targetUserId = existing.customerId,
                    title = "Delivery Date Revised (${updated.garmentType})",
                    message = "$delayNote",
                    type = "ORDER_DELAY",
                    referenceId = "dly_${orderId}_${now}",
                    orderId = orderId
                )
            }
            Result.success(updated)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun updateDeliveryLocation(
        orderId: String,
        address: String,
        lat: Double,
        lng: Double
    ): Result<TailoringOrder> {
        val db = FirebaseProvider.firestoreOrNull(context)
            ?: return Result.failure(IllegalStateException(context.getString(R.string.error_firebase_not_configured)))
        return try {
            val existing = getOrderById(orderId).getOrThrow()
            val status = OrderStatus.fromLabel(existing.status)
            if (status == OrderStatus.OUT_FOR_DELIVERY || status == OrderStatus.DISPATCHED || status == OrderStatus.DELIVERED || status == OrderStatus.COMPLETED) {
                return Result.failure(IllegalStateException("Delivery location cannot be edited after dispatch."))
            }
            val now = System.currentTimeMillis()
            db.collection(COLLECTION_ORDERS).document(orderId).update(
                mapOf(
                    "deliveryAddress" to address.trim(),
                    "deliveryLat" to lat,
                    "deliveryLng" to lng,
                    "locationConfirmed" to (lat != 0.0 && lng != 0.0),
                    "updatedAt" to now
                )
            ).await()
            Result.success(existing.copy(deliveryAddress = address.trim(), deliveryLat = lat, deliveryLng = lng, locationConfirmed = (lat != 0.0 && lng != 0.0)))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun recordPayment(
        orderId: String,
        amount: Double,
        method: String,
        notes: String
    ): Result<TailoringOrder> {
        val db = FirebaseProvider.firestoreOrNull(context)
            ?: return Result.failure(IllegalStateException(context.getString(R.string.error_firebase_not_configured)))
        val uid = FirebaseProvider.authOrNull(context)?.currentUser?.uid
            ?: return Result.failure(IllegalStateException("Please log in to record payment."))

        return try {
            val existing = getOrderById(orderId).getOrThrow()
            val roundedAmount = kotlin.math.round(amount * 100.0) / 100.0
            if (roundedAmount <= 0.0) {
                return Result.failure(IllegalArgumentException("Enter a valid positive payment amount."))
            }
            if (roundedAmount > existing.remainingAmount + 0.01) {
                return Result.failure(IllegalArgumentException("Payment exceeds remaining balance."))
            }

            // Sum existing successful payments + new payment with 2-decimal precision
            val existingPayments = getPaymentsForOrder(orderId).getOrDefault(emptyList())
            val now = System.currentTimeMillis()
            val isRapidDuplicate = existingPayments.any { p ->
                kotlin.math.abs(p.amount - roundedAmount) < 0.01 &&
                    p.paymentMethod.equals(method, ignoreCase = true) &&
                    (now - p.paymentDate) < 8_000L
            }
            if (isRapidDuplicate) {
                return Result.failure(IllegalArgumentException("Duplicate payment detected. Wait a moment before recording again."))
            }

            val sumExisting = existingPayments
                .filter { !it.paymentStatus.contains("FAIL", true) }
                .sumOf { it.amount }
            val priorPaid = kotlin.math.max(existing.advanceAmount, sumExisting)
            val newPaidTotal = kotlin.math.round((priorPaid + roundedAmount).coerceAtMost(existing.totalAmount) * 100.0) / 100.0
            val newRemaining = kotlin.math.round((existing.totalAmount - newPaidTotal).coerceAtLeast(0.0) * 100.0) / 100.0
            val orderPayStatus = when {
                newRemaining <= 0.0 -> "PAID IN FULL"
                newPaidTotal > 0.0 -> "PARTIALLY PAID (BALANCE DUE)"
                else -> "PENDING"
            }

            val updatedOrder = existing.copy(
                advanceAmount = newPaidTotal,
                remainingAmount = newRemaining,
                paymentStatus = orderPayStatus,
                ownerId = existing.ownerId.ifBlank { uid },
                tailorId = existing.tailorId,
                updatedAt = now
            )

            val paymentRef = db.collection(COLLECTION_PAYMENTS).document()
            val payment = PaymentRecord(
                paymentId = paymentRef.id,
                orderId = orderId,
                customerId = existing.customerId,
                customerName = existing.customerName,
                customerEmail = existing.customerEmail,
                amount = roundedAmount,
                paymentDate = now,
                paymentMethod = method,
                paymentStatus = "SUCCESSFUL (Manually Recorded)",
                verifiedByBackend = false,
                notes = notes.trim().ifBlank { "Manually recorded $method payment" },
                ownerId = existing.ownerId.ifBlank { uid },
                tailorId = existing.assignedTailorId.ifBlank { existing.tailorId }
            )

            db.collection(COLLECTION_ORDERS).document(orderId).set(updatedOrder.toMap()).await()
            paymentRef.set(payment.toMap()).await()

            val mkt = MarketplaceRepository(context)
            if (existing.customerId.isNotBlank() && existing.customerId != uid) {
                mkt.createUserNotification(
                    targetUserId = existing.customerId,
                    title = "Payment Recorded (${FormatUtils.formatCurrency(roundedAmount)})",
                    message = "$method marked Successful. Balance: ${FormatUtils.formatCurrency(newRemaining)} ($orderPayStatus)",
                    type = "PAYMENT_RECORDED",
                    referenceId = "pay_${paymentRef.id}",
                    orderId = orderId
                )
            }
            val tailorTarget = existing.assignedTailorId.ifBlank { existing.tailorId }
            if (tailorTarget.isNotBlank() && tailorTarget != uid) {
                mkt.createUserNotification(
                    targetUserId = tailorTarget,
                    title = "Payment Recorded by ${existing.customerName}",
                    message = "${FormatUtils.formatCurrency(roundedAmount)} via $method • Remaining: ${FormatUtils.formatCurrency(newRemaining)}",
                    type = "PAYMENT_RECORDED",
                    referenceId = "pay_t_${paymentRef.id}",
                    orderId = orderId
                )
            }
            Result.success(updatedOrder)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun getPaymentsForOrder(orderId: String): Result<List<PaymentRecord>> {
        val db = FirebaseProvider.firestoreOrNull(context)
            ?: return Result.failure(IllegalStateException(context.getString(R.string.error_firebase_not_configured)))
        val auth = FirebaseProvider.authOrNull(context)
        val uid = auth?.currentUser?.uid
            ?: return Result.failure(IllegalStateException("Please log in to view payments."))
        val profile = SessionManager.getInstance(context).getUserProfile()
        val userEmail = (profile?.email?.takeIf { it.isNotBlank() } ?: auth.currentUser?.email.orEmpty()).trim()

        return try {
            val snapshot = db.collection(COLLECTION_PAYMENTS)
                .whereEqualTo("orderId", orderId)
                .get()
                .await()
            val payments = snapshot.documents
                .mapNotNull { doc ->
                    if (!doc.exists()) return@mapNotNull null
                    PaymentRecord(
                        paymentId = doc.getString("paymentId") ?: doc.id,
                        orderId = doc.getString("orderId") ?: orderId,
                        customerId = doc.getString("customerId") ?: "",
                        customerEmail = doc.getString("customerEmail") ?: "",
                        amount = (doc.get("amount") as? Number)?.toDouble() ?: 0.0,
                        paymentDate = FormatUtils.parseTimestamp(doc.get("paymentDate")),
                        paymentMethod = doc.getString("paymentMethod") ?: "Cash",
                        paymentStatus = doc.getString("paymentStatus") ?: "Paid",
                        notes = doc.getString("notes") ?: "",
                        ownerId = doc.getString("ownerId") ?: ""
                    )
                }
                .filter {
                    it.ownerId.isBlank() ||
                        it.ownerId == uid ||
                        it.customerId == uid ||
                        (userEmail.isNotBlank() && it.customerEmail.equals(userEmail, ignoreCase = true))
                }
                .sortedByDescending { it.paymentDate }
            Result.success(payments)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun deleteOrder(orderId: String): Result<Unit> {
        val db = FirebaseProvider.firestoreOrNull(context)
            ?: return Result.failure(IllegalStateException(context.getString(R.string.error_firebase_not_configured)))
        return try {
            db.collection(COLLECTION_ORDERS).document(orderId).delete().await()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun getDashboardStats(): Result<DashboardStats> {
        return try {
            val customersResult = customerRepository.getCustomers()
            val ordersResult = getOrders()
            if (customersResult.isFailure) {
                return Result.failure(customersResult.exceptionOrNull()!!)
            }
            if (ordersResult.isFailure) {
                return Result.failure(ordersResult.exceptionOrNull()!!)
            }

            val customers = customersResult.getOrDefault(emptyList())
            val orders = ordersResult.getOrDefault(emptyList())

            val now = System.currentTimeMillis()
            val newOrders = orders.count { OrderStatus.fromLabel(it.status) == OrderStatus.PENDING }
            val inProgress = orders.count { OrderStatus.fromLabel(it.status).isWorkInProgress() }
            val ready = orders.count { OrderStatus.fromLabel(it.status) == OrderStatus.READY }
            val delivered = orders.count { OrderStatus.fromLabel(it.status) == OrderStatus.DELIVERED }
            val cancelled = orders.count { OrderStatus.fromLabel(it.status) == OrderStatus.CANCELLED }
            val nonCancelled = orders.filter { OrderStatus.fromLabel(it.status) != OrderStatus.CANCELLED }
            val pendingPayments = nonCancelled.sumOf { it.remainingAmount }
            val totalRevenue = nonCancelled.sumOf { it.totalAmount }
            val received = nonCancelled.sumOf { it.advanceAmount }
            val overdue = nonCancelled.count {
                OrderStatus.fromLabel(it.status).isOpenOrder() &&
                    it.expectedDeliveryDate in 1 until now
            }

            val studioRepo = StudioRepository(context)
            val inventory = studioRepo.getInventory().getOrDefault(emptyList())
            val lowStockCount = inventory.count { it.isLowStock() }
            val unreadNotifs = studioRepo.getNotifications().getOrDefault(emptyList()).count { !it.isRead }

            Result.success(
                DashboardStats(
                    totalCustomers = customers.size,
                    totalOrders = orders.size,
                    newOrders = newOrders,
                    pendingOrders = newOrders,
                    inProgressOrders = inProgress,
                    readyOrders = ready,
                    deliveredOrders = delivered,
                    cancelledOrders = cancelled,
                    pendingPaymentsAmount = pendingPayments,
                    totalRevenueAmount = totalRevenue,
                    receivedAmount = received,
                    overdueOrdersCount = overdue,
                    lowStockCount = lowStockCount,
                    unreadNotificationsCount = unreadNotifs,
                    recentOrders = orders.take(6)
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    @Suppress("UNCHECKED_CAST")
    fun parseOrderPublic(doc: DocumentSnapshot): TailoringOrder? = parseOrder(doc)

    @Suppress("UNCHECKED_CAST")
    private fun parseOrder(doc: DocumentSnapshot): TailoringOrder? {
        if (!doc.exists()) return null

        val rawSnap = doc.get("measurementSnapshot") as? Map<String, Any?> ?: emptyMap()
        val parsedSnap = rawSnap.mapNotNull { (k, v) ->
            (v as? Number)?.toDouble()?.let { k to it }
        }.toMap()

        val rawAiSnap = doc.get("measurementAiSnapshot") as? Map<String, Any?> ?: emptyMap()
        val parsedAiSnap = rawAiSnap.mapNotNull { (k, v) ->
            (v as? Number)?.toDouble()?.let { k to it }
        }.toMap()

        val rawItems = doc.get("items") as? List<Map<String, Any?>> ?: emptyList()
        val parsedItems = rawItems.mapIndexed { idx, map ->
            OrderItem(
                itemId = map["itemId"] as? String ?: "item_$idx",
                garmentType = map["garmentType"] as? String ?: "",
                quantity = (map["quantity"] as? Number)?.toInt() ?: 1,
                price = (map["price"] as? Number)?.toDouble() ?: 0.0,
                color = map["color"] as? String ?: "",
                fabricNotes = map["fabricNotes"] as? String ?: "",
                measurementId = map["measurementId"] as? String ?: "",
                measurementsSummary = map["measurementsSummary"] as? String ?: "",
                notes = map["notes"] as? String ?: ""
            )
        }
        val rawDesignRefs = doc.get("designRefIds") as? List<*> ?: emptyList<Any>()
        val parsedDesignRefs = rawDesignRefs.mapNotNull { it as? String }
        val rawRefPhotos = doc.get("referencePhotosBase64") as? List<*> ?: emptyList<Any>()
        val parsedRefPhotos = rawRefPhotos.mapNotNull { it as? String }
        val rawConfSnap = doc.get("measurementConfidenceSnapshot") as? Map<String, Any?> ?: emptyMap()
        val parsedConfSnap = rawConfSnap.mapNotNull { (k, v) ->
            (v as? Number)?.toDouble()?.let { k to it }
        }.toMap()
        val rawErrSnap = doc.get("measurementErrorRanges") as? Map<String, Any?> ?: emptyMap()
        val parsedErrSnap = rawErrSnap.mapNotNull { (k, v) ->
            (v as? Number)?.toDouble()?.let { k to it }
        }.toMap()
        val rawHistory = doc.get("statusHistory") as? List<Map<String, Any?>> ?: emptyList()
        val parsedHistory = rawHistory.map { map ->
            StatusHistoryEntry(
                previousStatus = map["previousStatus"] as? String ?: "",
                newStatus = map["newStatus"] as? String ?: "",
                updatedByUid = map["updatedByUid"] as? String ?: "",
                updatedByRole = map["updatedByRole"] as? String ?: "",
                timestamp = FormatUtils.parseTimestamp(map["timestamp"]),
                notes = map["notes"] as? String ?: ""
            )
        }
        val rawDelays = doc.get("delayHistory") as? List<Map<String, Any?>> ?: emptyList()
        val parsedDelays = rawDelays.map { map ->
            DelayRecord(
                previousDeliveryDate = FormatUtils.parseTimestamp(map["previousDeliveryDate"]),
                revisedDeliveryDate = FormatUtils.parseTimestamp(map["revisedDeliveryDate"]),
                reason = map["reason"] as? String ?: "",
                updatedByUid = map["updatedByUid"] as? String ?: "",
                timestamp = FormatUtils.parseTimestamp(map["timestamp"])
            )
        }

        val total = (doc.get("totalAmount") as? Number)?.toDouble() ?: 0.0
        val advance = (doc.get("advanceAmount") as? Number)?.toDouble() ?: 0.0
        val remaining = (doc.get("remainingAmount") as? Number)?.toDouble()
            ?: InputValidator.calculateRemainingBalance(total, advance)

        return TailoringOrder(
            orderId = doc.getString("orderId")?.takeIf { it.isNotBlank() } ?: doc.id,
            customerId = doc.getString("customerId") ?: doc.getString("customerUid") ?: "",
            customerName = doc.getString("customerName") ?: "Walk-in Customer",
            customerPhone = doc.getString("customerPhone") ?: "",
            customerEmail = doc.getString("customerEmail") ?: "",
            assignedTailorId = doc.getString("assignedTailorId") ?: "",
            selectedTailorId = doc.getString("selectedTailorId") ?: "",
            tailorName = doc.getString("tailorName") ?: "",
            shopName = doc.getString("shopName") ?: "",
            tailorContact = doc.getString("tailorContact") ?: "",
            acceptStatus = doc.getString("acceptStatus") ?: "OPEN",
            acceptedAt = FormatUtils.parseTimestamp(doc.get("acceptedAt")),
            garmentType = doc.getString("garmentType") ?: "Custom Garment",
            garmentSection = doc.getString("garmentSection") ?: "Women",
            items = parsedItems,
            fabricSupplyMode = doc.getString("fabricSupplyMode") ?: "Supplied by Tailor",
            fabricName = doc.getString("fabricName") ?: "",
            fabricDetails = doc.getString("fabricDetails") ?: "",
            colorPreference = doc.getString("colorPreference") ?: "",
            neckDesign = doc.getString("neckDesign") ?: "",
            collarDesign = doc.getString("collarDesign") ?: "",
            sleeveStyle = doc.getString("sleeveStyle") ?: "",
            buttonDesign = doc.getString("buttonDesign") ?: "",
            pocketStyle = doc.getString("pocketStyle") ?: "",
            cuffStyle = doc.getString("cuffStyle") ?: "",
            fittingStyle = doc.getString("fittingStyle") ?: "Regular Fit",
            embroideryStyle = doc.getString("embroideryStyle") ?: "",
            borderDesign = doc.getString("borderDesign") ?: "",
            designRequirements = doc.getString("designRequirements") ?: "",
            designRefIds = parsedDesignRefs,
            designRefSummary = doc.getString("designRefSummary") ?: "",
            referencePhotosBase64 = parsedRefPhotos,
            frontPhotoBase64 = doc.getString("frontPhotoBase64") ?: "",
            sidePhotoBase64 = doc.getString("sidePhotoBase64") ?: "",
            frontPhotoUrl = doc.getString("frontPhotoUrl") ?: "",
            sidePhotoUrl = doc.getString("sidePhotoUrl") ?: "",
            patternPdfUrl = doc.getString("patternPdfUrl") ?: "",
            measurementId = doc.getString("measurementId") ?: "",
            measurementsSummary = doc.getString("measurementsSummary") ?: "",
            measurementSnapshot = parsedSnap,
            measurementAiSnapshot = parsedAiSnap,
            measurementConfidenceSnapshot = parsedConfSnap,
            measurementErrorRanges = parsedErrSnap,
            measurementModelVersion = doc.getString("measurementModelVersion") ?: "",
            customerConfirmedMeasurements = doc.getBoolean("customerConfirmedMeasurements") ?: false,
            measurementVerifiedStatus = doc.getString("measurementVerifiedStatus") ?: "Pending Tailor Verification",
            measurementUnit = doc.getString("measurementUnit") ?: "cm",
            specialInstructions = doc.getString("specialInstructions") ?: "",
            deliveryAddress = doc.getString("deliveryAddress") ?: "",
            deliveryInstructions = doc.getString("deliveryInstructions") ?: "",
            deliveryLat = (doc.get("deliveryLat") as? Number)?.toDouble() ?: 0.0,
            deliveryLng = (doc.get("deliveryLng") as? Number)?.toDouble() ?: 0.0,
            locationConfirmed = doc.getBoolean("locationConfirmed") ?: false,
            orderDate = FormatUtils.parseTimestamp(doc.get("orderDate") ?: doc.get("createdAt")),
            trialDate = (doc.get("trialDate") as? Number)?.toLong() ?: 0L,
            previousDeliveryDate = FormatUtils.parseTimestamp(doc.get("previousDeliveryDate")),
            expectedDeliveryDate = FormatUtils.parseTimestamp(doc.get("expectedDeliveryDate") ?: doc.get("createdAt")),
            delayReason = doc.getString("delayReason") ?: "",
            delayHistory = parsedDelays,
            fabricCost = (doc.get("fabricCost") as? Number)?.toDouble() ?: 0.0,
            stitchingCost = (doc.get("stitchingCost") as? Number)?.toDouble() ?: 0.0,
            additionalCharges = (doc.get("additionalCharges") as? Number)?.toDouble() ?: 0.0,
            deliveryFee = (doc.get("deliveryFee") as? Number)?.toDouble() ?: 0.0,
            taxAmount = (doc.get("taxAmount") as? Number)?.toDouble() ?: 0.0,
            discountAmount = (doc.get("discountAmount") as? Number)?.toDouble() ?: 0.0,
            totalAmount = total,
            advanceAmount = advance,
            remainingAmount = remaining,
            paymentStatus = doc.getString("paymentStatus") ?: if (remaining <= 0.0 && total > 0.0) "Paid" else "Pending",
            paymentTransactionId = doc.getString("paymentTransactionId") ?: "",
            paymentGateway = doc.getString("paymentGateway") ?: "",
            status = doc.getString("status") ?: OrderStatus.OPEN.label,
            statusHistory = parsedHistory,
            deliveryStatus = doc.getString("deliveryStatus") ?: DeliveryStatus.SCHEDULED.label,
            deliveryNotes = doc.getString("deliveryNotes") ?: "",
            priority = doc.getString("priority") ?: "Normal",
            assignedStaffName = doc.getString("assignedStaffName") ?: "",
            reviewSubmitted = doc.getBoolean("reviewSubmitted") ?: false,
            ownerId = doc.getString("ownerId") ?: "",
            tailorId = doc.getString("tailorId") ?: "",
            createdAt = FormatUtils.parseTimestamp(doc.get("createdAt")),
            updatedAt = FormatUtils.parseTimestamp(doc.get("updatedAt") ?: doc.get("createdAt"))
        )
    }

    companion object {
        const val COLLECTION_ORDERS = "orders"
        const val COLLECTION_PAYMENTS = "payments"
    }
}
