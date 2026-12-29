package com.tailortwins.viste.data.repository

import android.content.Context
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.ListenerRegistration
import com.tailortwins.viste.R
import com.tailortwins.viste.model.BodyMeasurement
import com.tailortwins.viste.model.ChatConversation
import com.tailortwins.viste.model.ChatMessage
import com.tailortwins.viste.model.ComplaintRecord
import com.tailortwins.viste.model.OrderStatus
import com.tailortwins.viste.model.StatusHistoryEntry
import com.tailortwins.viste.model.StudioNotification
import com.tailortwins.viste.model.TailorReview
import com.tailortwins.viste.model.TailorStudioProfile
import com.tailortwins.viste.model.TailoringOrder
import com.tailortwins.viste.model.UserProfile
import com.tailortwins.viste.util.FirebaseProvider
import com.tailortwins.viste.util.FormatUtils
import com.tailortwins.viste.util.SessionManager
import kotlinx.coroutines.tasks.await

class MarketplaceRepository(private val context: Context) {

    private fun requireDbAndUid(): Pair<com.google.firebase.firestore.FirebaseFirestore, String> {
        val db = FirebaseProvider.firestoreOrNull(context)
            ?: throw IllegalStateException(context.getString(R.string.error_firebase_not_configured))
        val uid = FirebaseProvider.authOrNull(context)?.currentUser?.uid
            ?: throw IllegalStateException("Please sign in to continue.")
        return db to uid
    }

    // ---- Tailor Marketplace Directory (Manual Selection Only) ----

    suspend fun getMarketplaceTailors(): Result<List<TailorStudioProfile>> = runCatching {
        val (db, _) = requireDbAndUid()
        val snap = db.collection(StudioRepository.COLLECTION_TAILORS).get().await()
        val tailors = snap.documents.mapNotNull { parseTailorProfile(it) }.toMutableList()

        // Also include registered tailor accounts that haven't customized studio settings yet
        val existingIds = tailors.map { it.tailorId }.toSet()
        runCatching {
            val usersSnap = db.collection(AuthRepository.COLLECTION_USERS)
                .whereEqualTo("role", UserProfile.ROLE_TAILOR)
                .get()
                .await()
            usersSnap.documents.forEach { u ->
                val tid = u.getString("uid") ?: u.id
                if (tid !in existingIds) {
                    val tName = u.getString("fullName") ?: "Master Tailor"
                    tailors.add(
                        TailorStudioProfile(
                            tailorId = tid,
                            tailorName = tName,
                            studioName = u.getString("studioName")?.takeIf { it.isNotBlank() } ?: "$tName Studio",
                            phone = u.getString("phone") ?: "",
                            email = u.getString("email") ?: ""
                        )
                    )
                }
            }
        }
        tailors.sortedWith(
            compareByDescending<TailorStudioProfile> { it.isVerified }
                .thenByDescending { it.averageRating }
                .thenByDescending { it.experienceYears }
        )
    }

    // ---- Order Lifecycle (Customer Open Order -> Atomic Tailor Take Order -> Real-Time Tracking) ----

    suspend fun submitCustomerMarketplaceOrder(
        order: TailoringOrder,
        openToAllTailors: Boolean = true
    ): Result<TailoringOrder> = runCatching {
        val (db, uid) = requireDbAndUid()
        if (!openToAllTailors && order.selectedTailorId.isBlank()) {
            throw IllegalArgumentException("Please select a preferred tailor or choose Open Marketplace.")
        }

        val ref = db.collection(OrderRepository.COLLECTION_ORDERS).document()
        val now = System.currentTimeMillis()
        val targetTailor = if (openToAllTailors) "" else order.selectedTailorId
        val initialHistory = listOf(
            StatusHistoryEntry(
                previousStatus = "",
                newStatus = OrderStatus.OPEN.label,
                updatedByUid = uid,
                updatedByRole = "customer",
                timestamp = now,
                notes = if (openToAllTailors) "Posted as OPEN order to all TailorTwin tailors" else "Submitted to preferred tailor"
            )
        )
        val clean = order.copy(
            orderId = ref.id,
            customerId = uid,
            ownerId = uid,
            assignedTailorId = "",
            tailorId = targetTailor,
            selectedTailorId = targetTailor,
            acceptStatus = if (openToAllTailors) "OPEN" else "Pending Review",
            status = OrderStatus.OPEN.label,
            statusHistory = initialHistory,
            remainingAmount = (order.totalAmount - order.advanceAmount).coerceAtLeast(0.0),
            createdAt = now,
            updatedAt = now
        )
        ref.set(clean.toMap()).await()

        createUserNotification(
            targetUserId = uid,
            title = "Order Posted (${OrderStatus.OPEN.label})",
            message = "Your order #${clean.orderId.take(6).uppercase()} for ${clean.garmentType} is live for tailors.",
            type = "ORDER_CREATED",
            referenceId = "created_${clean.orderId}"
        )
        if (targetTailor.isNotBlank()) {
            createUserNotification(
                targetUserId = targetTailor,
                title = "New Order Request #${clean.orderId.take(6).uppercase()}",
                message = "${clean.customerName} ordered ${clean.garmentType} (${clean.fabricName.ifBlank { clean.fabricDetails }}). Total: ${FormatUtils.formatCurrency(clean.totalAmount)}",
                type = "NEW_ORDER",
                referenceId = "mkt_${clean.orderId}"
            )
        }
        clean
    }

    /**
     * Atomically claims an OPEN customer order for the currently authenticated tailor.
     * Prevents concurrent duplicate acceptance across multiple tailors via Firestore runTransaction.
     */
    suspend fun takeOpenOrder(orderId: String): Result<TailoringOrder> = runCatching {
        val (db, uid) = requireDbAndUid()
        val sessionProfile = SessionManager.getInstance(context).getUserProfile()
        if (sessionProfile?.isCustomer() == true) {
            throw IllegalStateException("Only registered tailor accounts can accept customer orders.")
        }

        val studioDoc = runCatching {
            db.collection(StudioRepository.COLLECTION_TAILORS).document(uid).get().await()
        }.getOrNull()
        val tName = studioDoc?.getString("tailorName")?.takeIf { it.isNotBlank() }
            ?: sessionProfile?.fullName?.ifBlank { "Master Tailor" }
            ?: "Master Tailor"
        val sName = studioDoc?.getString("studioName")?.takeIf { it.isNotBlank() }
            ?: sessionProfile?.studioName?.ifBlank { "$tName Studio" }
            ?: "$tName Studio"
        val tContact = studioDoc?.getString("phone")?.takeIf { it.isNotBlank() }
            ?: studioDoc?.getString("email")?.takeIf { it.isNotBlank() }
            ?: sessionProfile?.phone?.ifBlank { sessionProfile.email }.orEmpty()

        val orderRef = db.collection(OrderRepository.COLLECTION_ORDERS).document(orderId)

        val resultPair = db.runTransaction { tx ->
            val snap = tx.get(orderRef)
            if (!snap.exists()) throw IllegalStateException("Order not found.")

            val currentStatus = snap.getString("status").orEmpty()
            val currentAccept = snap.getString("acceptStatus").orEmpty()
            val existingTailor = snap.getString("assignedTailorId")?.takeIf { it.isNotBlank() }
                ?: snap.getString("tailorId").orEmpty()

            if (currentStatus.equals(OrderStatus.ACCEPTED.label, true) ||
                currentAccept.equals("Accepted", true) ||
                (existingTailor.isNotBlank() && existingTailor != uid)
            ) {
                throw IllegalStateException("This order has already been accepted by another tailor.")
            }
            if (!currentStatus.equals(OrderStatus.OPEN.label, true) &&
                !currentStatus.equals(OrderStatus.PENDING.label, true)
            ) {
                throw IllegalStateException("This order has already been accepted by another tailor.")
            }

            val now = System.currentTimeMillis()
            @Suppress("UNCHECKED_CAST")
            val prevHistory = (snap.get("statusHistory") as? List<Map<String, Any>>).orEmpty()
            val newEntry = StatusHistoryEntry(
                previousStatus = currentStatus.ifBlank { OrderStatus.OPEN.label },
                newStatus = OrderStatus.ACCEPTED.label,
                updatedByUid = uid,
                updatedByRole = "tailor",
                timestamp = now,
                notes = "Taken by $sName ($tName)"
            ).toMap()

            tx.update(
                orderRef,
                mapOf(
                    "status" to OrderStatus.ACCEPTED.label,
                    "acceptStatus" to "Accepted",
                    "assignedTailorId" to uid,
                    "tailorId" to uid,
                    "selectedTailorId" to uid,
                    "tailorName" to tName,
                    "shopName" to sName,
                    "tailorContact" to tContact,
                    "acceptedAt" to now,
                    "updatedAt" to now,
                    "statusHistory" to (prevHistory + newEntry)
                )
            )
            Triple(
                snap.getString("customerId").orEmpty(),
                snap.getString("garmentType") ?: "Garment",
                snap.getString("measurementId").orEmpty()
            )
        }.await()

        val (custId, garment, measId) = resultPair
        if (measId.isNotBlank()) {
            runCatching {
                db.collection(MeasurementRepository.COLLECTION_MEASUREMENTS)
                    .document(measId)
                    .update(mapOf("tailorId" to uid, "assignedOrderId" to orderId))
                    .await()
            }
        }
        if (custId.isNotBlank()) {
            createUserNotification(
                targetUserId = custId,
                title = "Order Accepted by $sName",
                message = "Your $garment order was accepted by $tName ($sName). Live tracking is now ACCEPTED.",
                type = "ORDER_ACCEPTED",
                referenceId = "acc_${orderId}"
            )
        }
        createUserNotification(
            targetUserId = uid,
            title = "Order Claimed Successfully",
            message = "You accepted Order #${orderId.take(6).uppercase()} ($garment).",
            type = "ORDER_ACCEPTED_SELF",
            referenceId = "claim_${orderId}"
        )

        OrderRepository(context).getOrderById(orderId).getOrThrow()
    }

    suspend fun respondToMarketplaceOrder(orderId: String, accept: Boolean, reason: String = ""): Result<TailoringOrder> {
        if (accept) return takeOpenOrder(orderId)
        return runCatching {
            val (db, uid) = requireDbAndUid()
            val orderRef = db.collection(OrderRepository.COLLECTION_ORDERS).document(orderId)

            val updated = db.runTransaction { tx ->
                val snap = tx.get(orderRef)
                if (!snap.exists()) throw IllegalStateException("Order not found.")
                val currentAccept = snap.getString("acceptStatus") ?: "OPEN"
                if (currentAccept.equals("Accepted", true)) {
                    throw IllegalStateException("This order has already been accepted by another tailor.")
                }
                val now = System.currentTimeMillis()
                @Suppress("UNCHECKED_CAST")
                val prevHistory = (snap.get("statusHistory") as? List<Map<String, Any>>).orEmpty()
                val newEntry = StatusHistoryEntry(
                    previousStatus = snap.getString("status") ?: OrderStatus.OPEN.label,
                    newStatus = OrderStatus.CANCELLED.label,
                    updatedByUid = uid,
                    updatedByRole = "tailor",
                    timestamp = now,
                    notes = reason.ifBlank { "Declined by tailor" }
                ).toMap()

                tx.update(
                    orderRef,
                    mapOf(
                        "acceptStatus" to "Declined",
                        "status" to OrderStatus.CANCELLED.label,
                        "deliveryNotes" to reason,
                        "updatedAt" to now,
                        "statusHistory" to (prevHistory + newEntry)
                    )
                )
                snap.getString("customerId").orEmpty() to (snap.getString("garmentType") ?: "Garment")
            }.await()

            val (custId, garment) = updated
            if (custId.isNotBlank()) {
                createUserNotification(
                    targetUserId = custId,
                    title = "Order Declined",
                    message = "Your $garment order was declined. ${reason.ifBlank { "Please post as OPEN order to all tailors." }}",
                    type = "ORDER_DECLINED",
                    referenceId = "resp_${orderId}"
                )
            }
            OrderRepository(context).getOrderById(orderId).getOrThrow()
        }
    }

    suspend fun verifyOrderMeasurements(orderId: String, measurementId: String, verified: Boolean, feedback: String): Result<Unit> {
        return verifyAndCorrectOrderMeasurements(orderId, measurementId, emptyMap(), verified, feedback)
    }

    suspend fun verifyAndCorrectOrderMeasurements(
        orderId: String,
        measurementId: String,
        correctedMeasurements: Map<String, Double>,
        verified: Boolean,
        feedback: String
    ): Result<Unit> = runCatching {
        val (db, uid) = requireDbAndUid()
        val now = System.currentTimeMillis()
        val statusLabel = if (verified) "Verified by Tailor" else "Correction Requested"

        val orderRef = db.collection(OrderRepository.COLLECTION_ORDERS).document(orderId)
        val orderSnap = orderRef.get().await()
        val prevOrderStatus = orderSnap.getString("status") ?: OrderStatus.ACCEPTED.label
        val custId = orderSnap.getString("customerId").orEmpty()
        @Suppress("UNCHECKED_CAST")
        val prevHistory = (orderSnap.get("statusHistory") as? List<Map<String, Any>>).orEmpty()
        @Suppress("UNCHECKED_CAST")
        val existingSnap = (orderSnap.get("measurementSnapshot") as? Map<String, Any?>).orEmpty()
            .mapNotNull { (k, v) -> (v as? Number)?.toDouble()?.let { k to it } }
            .toMap()
        @Suppress("UNCHECKED_CAST")
        val existingAi = (orderSnap.get("measurementAiSnapshot") as? Map<String, Any?>).orEmpty()
            .mapNotNull { (k, v) -> (v as? Number)?.toDouble()?.let { k to it } }
            .toMap()

        val mergedFinal = existingSnap.toMutableMap().apply { putAll(correctedMeasurements) }
        val nextOrderStatus = if (verified) OrderStatus.MEASUREMENT_CONFIRMED.label else OrderStatus.MEASUREMENTS_PENDING.label

        val orderUpdates = mutableMapOf<String, Any>(
            "measurementVerifiedStatus" to statusLabel,
            "measurementSnapshot" to mergedFinal,
            "status" to nextOrderStatus,
            "updatedAt" to now,
            "statusHistory" to (prevHistory + StatusHistoryEntry(
                previousStatus = prevOrderStatus,
                newStatus = nextOrderStatus,
                updatedByUid = uid,
                updatedByRole = "tailor",
                timestamp = now,
                notes = feedback.ifBlank { statusLabel }
            ).toMap())
        )
        if (correctedMeasurements.isNotEmpty()) {
            orderUpdates["measurementsSummary"] = mergedFinal.entries.joinToString(" • ") {
                "${it.key}: ${FormatUtils.formatDecimal(it.value)} cm"
            }
        }
        if (!verified && feedback.isNotBlank()) {
            orderUpdates["deliveryNotes"] = "Measurement feedback: $feedback"
        }
        orderRef.update(orderUpdates).await()

        if (measurementId.isNotBlank()) {
            runCatching {
                val measUpdates = mutableMapOf<String, Any>(
                    "tailorVerificationStatus" to statusLabel,
                    "verificationStatus" to statusLabel,
                    "tailorFeedback" to feedback,
                    "updatedAt" to now
                )
                if (correctedMeasurements.isNotEmpty()) {
                    measUpdates["correctedMeasurements"] = correctedMeasurements
                    measUpdates["fields"] = mergedFinal
                }
                db.collection(MeasurementRepository.COLLECTION_MEASUREMENTS).document(measurementId)
                    .update(measUpdates)
                    .await()
            }
        }

        // Preserve separate original AI vs tailor correction record in FastAPI backend if reachable
        if (correctedMeasurements.isNotEmpty()) {
            runCatching {
                BackendRepository(context).reportTailorCorrection(
                    com.tailortwins.viste.data.remote.VerifyCorrectionApiRequest(
                        measurementId = measurementId,
                        customerId = custId,
                        tailorId = uid,
                        orderId = orderId,
                        originalAiCm = existingAi,
                        correctedTapeCm = correctedMeasurements,
                        verificationStatus = statusLabel,
                        notes = feedback
                    )
                )
            }
        }

        if (custId.isNotBlank()) {
            createUserNotification(
                targetUserId = custId,
                title = statusLabel,
                message = if (verified) {
                    "Your tailor verified & confirmed measurements for Order #${orderId.take(6).uppercase()}."
                } else {
                    "Tailor requested new measurement check: $feedback"
                },
                type = "MEASUREMENT_CHECK",
                referenceId = "mver_${orderId}_${now}"
            )
        }
    }

    // ---- In-App Per-Order Chat & Conversations (Real-Time + Delivery/Read Ticks) ----

    fun resolveOrderParticipants(order: TailoringOrder): Pair<String, String> {
        val custId = order.customerId.ifBlank { order.ownerId }
        val tailId = order.assignedTailorId.ifBlank { order.selectedTailorId }.ifBlank { order.tailorId }
        return custId to tailId
    }

    fun conversationIdFor(order: TailoringOrder): String {
        val (custId, tailId) = resolveOrderParticipants(order)
        if (custId.isBlank() || tailId.isBlank() || tailId == custId) {
            throw IllegalStateException("A tailor must be assigned to this order before starting chat.")
        }
        return "${custId}_${tailId}_${order.orderId}"
    }

    fun observeMyConversations(
        onChanged: (List<ChatConversation>) -> Unit,
        onError: (String) -> Unit
    ): ListenerRegistration? {
        val db = FirebaseProvider.firestoreOrNull(context) ?: return null
        val uid = FirebaseProvider.authOrNull(context)?.currentUser?.uid ?: return null
        return db.collection(COLLECTION_CONVERSATIONS)
            .whereArrayContains("participants", uid)
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    onError(err.localizedMessage ?: "Failed to listen for conversations.")
                    return@addSnapshotListener
                }
                val items = snap?.documents.orEmpty().mapNotNull { doc ->
                    if (!doc.exists()) return@mapNotNull null
                    @Suppress("UNCHECKED_CAST")
                    val rawUnread = doc.get("unreadCounts") as? Map<String, Any?> ?: emptyMap()
                    val unreadMap = rawUnread.mapNotNull { (k, v) ->
                        (v as? Number)?.toInt()?.let { k to it }
                    }.toMap()
                    @Suppress("UNCHECKED_CAST")
                    val parts = (doc.get("participants") as? List<*>)?.mapNotNull { it as? String } ?: emptyList()
                    ChatConversation(
                        conversationId = doc.getString("conversationId") ?: doc.id,
                        customerId = doc.getString("customerId") ?: "",
                        customerName = doc.getString("customerName") ?: "Customer",
                        tailorId = doc.getString("tailorId") ?: "",
                        tailorName = doc.getString("tailorName") ?: "Tailor",
                        orderId = doc.getString("orderId") ?: "",
                        garmentType = doc.getString("garmentType") ?: "Order",
                        lastMessage = doc.getString("lastMessage") ?: "",
                        lastMessageAt = FormatUtils.parseTimestamp(doc.get("lastMessageAt")),
                        lastSenderId = doc.getString("lastSenderId") ?: "",
                        participants = parts,
                        unreadCounts = unreadMap,
                        createdAt = FormatUtils.parseTimestamp(doc.get("createdAt"))
                    )
                }.sortedByDescending { it.lastMessageAt }
                onChanged(items)
            }
    }

    fun observeConversationMessages(
        conversationId: String,
        onChanged: (List<ChatMessage>) -> Unit,
        onError: (String) -> Unit
    ): ListenerRegistration? {
        val db = FirebaseProvider.firestoreOrNull(context) ?: return null
        return db.collection(COLLECTION_CONVERSATIONS)
            .document(conversationId)
            .collection(COLLECTION_MESSAGES)
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    onError(err.localizedMessage ?: "Failed to sync messages.")
                    return@addSnapshotListener
                }
                val items = snap?.documents.orEmpty().mapNotNull { doc ->
                    if (!doc.exists()) return@mapNotNull null
                    val sent = FormatUtils.parseTimestamp(doc.get("sentAt") ?: doc.get("createdAt"))
                    val del = (doc.get("deliveredAt") as? Number)?.toLong() ?: 0L
                    val rd = (doc.get("readAt") as? Number)?.toLong() ?: 0L
                    val legacyRead = doc.getBoolean("isRead") ?: false
                    val status = doc.getString("messageStatus")?.takeIf { it.isNotBlank() }
                        ?: when {
                            rd > 0L || legacyRead -> ChatMessage.STATUS_READ
                            del > 0L -> ChatMessage.STATUS_DELIVERED
                            else -> ChatMessage.STATUS_SENT
                        }
                    ChatMessage(
                        messageId = doc.getString("messageId") ?: doc.id,
                        conversationId = doc.getString("conversationId") ?: conversationId,
                        orderId = doc.getString("orderId") ?: "",
                        customerId = doc.getString("customerId") ?: "",
                        tailorId = doc.getString("tailorId") ?: "",
                        senderId = doc.getString("senderId") ?: "",
                        senderName = doc.getString("senderName") ?: "",
                        senderRole = doc.getString("senderRole") ?: "",
                        receiverId = doc.getString("receiverId") ?: "",
                        text = doc.getString("text") ?: doc.getString("messageText") ?: "",
                        messageType = doc.getString("messageType") ?: "TEXT",
                        imageBase64 = doc.getString("imageBase64") ?: "",
                        sentAt = sent,
                        deliveredAt = del,
                        readAt = rd,
                        messageStatus = status,
                        replyToMessageId = doc.getString("replyToMessageId") ?: "",
                        replyPreviewText = doc.getString("replyPreviewText") ?: "",
                        isRead = status == ChatMessage.STATUS_READ,
                        createdAt = sent
                    )
                }.sortedBy { it.sentAt }
                onChanged(items)
            }
    }

    suspend fun acknowledgeDeliveredMessages(conversationId: String) {
        runCatching {
            val (db, uid) = requireDbAndUid()
            val msgsRef = db.collection(COLLECTION_CONVERSATIONS)
                .document(conversationId)
                .collection(COLLECTION_MESSAGES)
            val snap = msgsRef.whereEqualTo("receiverId", uid)
                .whereEqualTo("messageStatus", ChatMessage.STATUS_SENT)
                .get()
                .await()
            if (snap.isEmpty) return
            val now = System.currentTimeMillis()
            val batch = db.batch()
            snap.documents.forEach { doc ->
                batch.update(
                    doc.reference,
                    mapOf("messageStatus" to ChatMessage.STATUS_DELIVERED, "deliveredAt" to now)
                )
            }
            batch.commit().await()
        }
    }

    suspend fun markConversationMessagesRead(conversationId: String) {
        runCatching {
            val (db, uid) = requireDbAndUid()
            val convRef = db.collection(COLLECTION_CONVERSATIONS).document(conversationId)
            val msgsRef = convRef.collection(COLLECTION_MESSAGES)
            val snap = msgsRef.whereEqualTo("receiverId", uid).get().await()
            val now = System.currentTimeMillis()
            val batch = db.batch()
            var updatesCount = 0
            snap.documents.forEach { doc ->
                val curStatus = doc.getString("messageStatus") ?: ChatMessage.STATUS_SENT
                if (curStatus != ChatMessage.STATUS_READ) {
                    val prevDel = (doc.get("deliveredAt") as? Number)?.toLong() ?: 0L
                    batch.update(
                        doc.reference,
                        mapOf(
                            "messageStatus" to ChatMessage.STATUS_READ,
                            "deliveredAt" to if (prevDel > 0L) prevDel else now,
                            "readAt" to now,
                            "isRead" to true
                        )
                    )
                    updatesCount++
                }
            }
            batch.update(convRef, mapOf("unreadCounts.$uid" to 0))
            if (updatesCount > 0 || true) {
                batch.commit().await()
            }
        }
    }

    suspend fun getOrderMessages(orderId: String): Result<List<ChatMessage>> = runCatching {
        val (db, uid) = requireDbAndUid()
        val convSnap = db.collection(COLLECTION_CONVERSATIONS)
            .whereEqualTo("orderId", orderId)
            .get()
            .await()
        val convDoc = convSnap.documents.firstOrNull {
            @Suppress("UNCHECKED_CAST")
            val parts = (it.get("participants") as? List<*>) ?: emptyList<Any>()
            uid in parts
        } ?: return@runCatching emptyList()

        val msgSnap = convDoc.reference.collection(COLLECTION_MESSAGES).get().await()
        msgSnap.documents.mapNotNull { doc ->
            if (!doc.exists()) return@mapNotNull null
            val sent = FormatUtils.parseTimestamp(doc.get("sentAt") ?: doc.get("createdAt"))
            ChatMessage(
                messageId = doc.getString("messageId") ?: doc.id,
                conversationId = convDoc.id,
                orderId = doc.getString("orderId") ?: orderId,
                customerId = doc.getString("customerId") ?: "",
                tailorId = doc.getString("tailorId") ?: "",
                senderId = doc.getString("senderId") ?: "",
                senderName = doc.getString("senderName") ?: "",
                senderRole = doc.getString("senderRole") ?: "",
                receiverId = doc.getString("receiverId") ?: "",
                text = doc.getString("text") ?: "",
                imageBase64 = doc.getString("imageBase64") ?: "",
                sentAt = sent,
                deliveredAt = (doc.get("deliveredAt") as? Number)?.toLong() ?: 0L,
                readAt = (doc.get("readAt") as? Number)?.toLong() ?: 0L,
                messageStatus = doc.getString("messageStatus") ?: ChatMessage.STATUS_SENT,
                replyToMessageId = doc.getString("replyToMessageId") ?: "",
                replyPreviewText = doc.getString("replyPreviewText") ?: "",
                isRead = doc.getBoolean("isRead") ?: false,
                createdAt = sent
            )
        }.sortedBy { it.sentAt }
    }

    suspend fun sendOrderMessage(
        order: TailoringOrder,
        text: String,
        imageBase64: String = "",
        replyToMessageId: String = "",
        replyPreviewText: String = ""
    ): Result<ChatMessage> = runCatching {
        val (db, uid) = requireDbAndUid()
        val (custId, tailId) = resolveOrderParticipants(order)
        if (tailId.isBlank() || tailId == custId) {
            throw IllegalStateException("Wait for a tailor to accept this order before messaging.")
        }
        val conversationId = "${custId}_${tailId}_${order.orderId}"
        val receiverId = if (uid == custId) tailId else custId
        val profile = SessionManager.getInstance(context).getUserProfile()
        val senderDisplay = profile?.fullName?.ifBlank { "TailorTwin User" } ?: "TailorTwin User"
        val now = System.currentTimeMillis()
        val cleanText = text.trim()

        val convRef = db.collection(COLLECTION_CONVERSATIONS).document(conversationId)
        val msgRef = convRef.collection(COLLECTION_MESSAGES).document()
        val msg = ChatMessage(
            messageId = msgRef.id,
            conversationId = conversationId,
            orderId = order.orderId,
            customerId = custId,
            tailorId = tailId,
            senderId = uid,
            senderName = senderDisplay,
            senderRole = profile?.role ?: UserProfile.ROLE_CUSTOMER,
            receiverId = receiverId,
            text = cleanText,
            messageType = if (imageBase64.isNotBlank() && cleanText == "Shared an image") "IMAGE" else "TEXT",
            imageBase64 = imageBase64,
            sentAt = now,
            deliveredAt = 0L,
            readAt = 0L,
            messageStatus = ChatMessage.STATUS_SENT,
            replyToMessageId = replyToMessageId,
            replyPreviewText = replyPreviewText,
            isRead = false,
            createdAt = now
        )

        val preview = cleanText.ifBlank { "Photo reference" }.take(80)
        db.runTransaction { tx ->
            val convSnap = tx.get(convRef)
            if (!convSnap.exists()) {
                val initialConv = ChatConversation(
                    conversationId = conversationId,
                    customerId = custId,
                    customerName = order.customerName.ifBlank { "Customer" },
                    tailorId = tailId,
                    tailorName = order.shopName.ifBlank { order.tailorName }.ifBlank { "Tailor Studio" },
                    orderId = order.orderId,
                    garmentType = order.garmentType,
                    lastMessage = preview,
                    lastMessageAt = now,
                    lastSenderId = uid,
                    participants = listOf(custId, tailId),
                    unreadCounts = mapOf(custId to (if (receiverId == custId) 1 else 0), tailId to (if (receiverId == tailId) 1 else 0)),
                    createdAt = now
                )
                tx.set(convRef, initialConv.toMap())
            } else {
                tx.update(
                    convRef,
                    mapOf(
                        "lastMessage" to preview,
                        "lastMessageAt" to now,
                        "lastSenderId" to uid,
                        "unreadCounts.$receiverId" to FieldValue.increment(1)
                    )
                )
            }
            tx.set(msgRef, msg.toMap())
        }.await()

        if (receiverId.isNotBlank() && receiverId != uid) {
            createUserNotification(
                targetUserId = receiverId,
                title = "Message from $senderDisplay",
                message = preview,
                type = "CHAT_MESSAGE",
                referenceId = "msg_${msgRef.id}",
                orderId = order.orderId,
                conversationId = conversationId
            )
        }
        msg
    }

    // ---- Reviews & Ratings ----

    suspend fun submitReview(review: TailorReview): Result<TailorReview> = runCatching {
        val (db, uid) = requireDbAndUid()
        val ref = db.collection(COLLECTION_REVIEWS).document()
        val clean = review.copy(
            reviewId = ref.id,
            customerId = uid,
            createdAt = System.currentTimeMillis()
        )
        ref.set(clean.toMap()).await()

        if (clean.orderId.isNotBlank()) {
            runCatching {
                db.collection(OrderRepository.COLLECTION_ORDERS).document(clean.orderId)
                    .update("reviewSubmitted", true)
                    .await()
            }
        }

        // Recalculate tailor average rating & reviewCount
        if (clean.tailorId.isNotBlank()) {
            runCatching {
                val all = db.collection(COLLECTION_REVIEWS)
                    .whereEqualTo("tailorId", clean.tailorId)
                    .get()
                    .await()
                val scores = all.documents.mapNotNull { (it.get("rating") as? Number)?.toDouble() }
                if (scores.isNotEmpty()) {
                    val avg = Math.round(scores.average() * 10.0) / 10.0
                    db.collection(StudioRepository.COLLECTION_TAILORS).document(clean.tailorId)
                        .update(mapOf("averageRating" to avg, "reviewCount" to scores.size))
                        .await()
                }
            }
        }
        clean
    }

    suspend fun getReviewsForTailor(tailorId: String): Result<List<TailorReview>> = runCatching {
        val (db, _) = requireDbAndUid()
        val snap = db.collection(COLLECTION_REVIEWS)
            .whereEqualTo("tailorId", tailorId)
            .get()
            .await()
        snap.documents.mapNotNull { doc ->
            if (!doc.exists()) return@mapNotNull null
            TailorReview(
                reviewId = doc.getString("reviewId") ?: doc.id,
                orderId = doc.getString("orderId") ?: "",
                tailorId = doc.getString("tailorId") ?: "",
                customerId = doc.getString("customerId") ?: "",
                customerName = doc.getString("customerName") ?: "Customer",
                garmentType = doc.getString("garmentType") ?: "",
                rating = (doc.get("rating") as? Number)?.toFloat() ?: 5f,
                comment = doc.getString("comment") ?: "",
                photoBase64 = doc.getString("photoBase64") ?: "",
                createdAt = FormatUtils.parseTimestamp(doc.get("createdAt"))
            )
        }.sortedByDescending { it.createdAt }
    }

    // ---- Notifications (Shared for Customer & Tailor) ----

    suspend fun createUserNotification(
        targetUserId: String,
        title: String,
        message: String,
        type: String,
        referenceId: String,
        orderId: String = "",
        conversationId: String = ""
    ) {
        if (targetUserId.isBlank()) return
        runCatching {
            val db = FirebaseProvider.firestoreOrNull(context) ?: return
            val docId = "${targetUserId}_${referenceId}".replace("/", "_")
            val notif = StudioNotification(
                notificationId = docId,
                tailorId = targetUserId,
                userId = targetUserId,
                title = title,
                message = message,
                type = type,
                referenceId = referenceId,
                orderId = orderId,
                conversationId = conversationId,
                isRead = false,
                createdAt = System.currentTimeMillis()
            )
            db.collection(StudioRepository.COLLECTION_NOTIFICATIONS).document(docId).set(notif.toMap()).await()
        }
    }

    fun observeUnreadNotifications(
        onUnreadAlerts: (List<StudioNotification>) -> Unit
    ): ListenerRegistration? {
        val db = FirebaseProvider.firestoreOrNull(context) ?: return null
        val uid = FirebaseProvider.authOrNull(context)?.currentUser?.uid ?: return null
        return db.collection(StudioRepository.COLLECTION_NOTIFICATIONS)
            .whereEqualTo("tailorId", uid)
            .addSnapshotListener { snap, _ ->
                val list = snap?.documents.orEmpty().mapNotNull { doc ->
                    if (!doc.exists()) return@mapNotNull null
                    StudioNotification(
                        notificationId = doc.getString("notificationId") ?: doc.id,
                        tailorId = doc.getString("tailorId") ?: "",
                        userId = doc.getString("userId") ?: "",
                        title = doc.getString("title") ?: "",
                        message = doc.getString("message") ?: "",
                        type = doc.getString("type") ?: "INFO",
                        referenceId = doc.getString("referenceId") ?: "",
                        orderId = doc.getString("orderId") ?: "",
                        conversationId = doc.getString("conversationId") ?: "",
                        isRead = doc.getBoolean("isRead") ?: false,
                        createdAt = FormatUtils.parseTimestamp(doc.get("createdAt"))
                    )
                }.filter { !it.isRead }.sortedByDescending { it.createdAt }
                onUnreadAlerts(list)
            }
    }

    suspend fun getMyNotifications(): Result<List<StudioNotification>> = runCatching {
        val (db, uid) = requireDbAndUid()
        val snap = db.collection(StudioRepository.COLLECTION_NOTIFICATIONS)
            .whereEqualTo("tailorId", uid)
            .get()
            .await()
        snap.documents.mapNotNull { doc ->
            if (!doc.exists()) return@mapNotNull null
            StudioNotification(
                notificationId = doc.getString("notificationId") ?: doc.id,
                tailorId = doc.getString("tailorId") ?: "",
                userId = doc.getString("userId") ?: "",
                title = doc.getString("title") ?: "",
                message = doc.getString("message") ?: "",
                type = doc.getString("type") ?: "INFO",
                referenceId = doc.getString("referenceId") ?: "",
                orderId = doc.getString("orderId") ?: "",
                conversationId = doc.getString("conversationId") ?: "",
                isRead = doc.getBoolean("isRead") ?: false,
                createdAt = FormatUtils.parseTimestamp(doc.get("createdAt"))
            )
        }.sortedByDescending { it.createdAt }
    }

    // ---- Admin Operations & Complaints ----

    suspend fun submitComplaint(complaint: ComplaintRecord): Result<ComplaintRecord> = runCatching {
        val (db, uid) = requireDbAndUid()
        val ref = db.collection(COLLECTION_COMPLAINTS).document()
        val clean = complaint.copy(
            complaintId = ref.id,
            reporterId = uid,
            createdAt = System.currentTimeMillis()
        )
        ref.set(clean.toMap()).await()
        clean
    }

    suspend fun getAllComplaintsAdmin(): Result<List<ComplaintRecord>> = runCatching {
        val (db, _) = requireDbAndUid()
        val snap = db.collection(COLLECTION_COMPLAINTS).get().await()
        snap.documents.mapNotNull { doc ->
            if (!doc.exists()) return@mapNotNull null
            ComplaintRecord(
                complaintId = doc.getString("complaintId") ?: doc.id,
                reporterId = doc.getString("reporterId") ?: "",
                reporterName = doc.getString("reporterName") ?: "User",
                orderId = doc.getString("orderId") ?: "",
                targetTailorId = doc.getString("targetTailorId") ?: "",
                subject = doc.getString("subject") ?: "",
                description = doc.getString("description") ?: "",
                status = doc.getString("status") ?: "Open",
                adminNotes = doc.getString("adminNotes") ?: "",
                createdAt = FormatUtils.parseTimestamp(doc.get("createdAt"))
            )
        }.sortedByDescending { it.createdAt }
    }

    suspend fun updateComplaintStatusAdmin(complaintId: String, status: String, notes: String): Result<Unit> = runCatching {
        val (db, _) = requireDbAndUid()
        db.collection(COLLECTION_COMPLAINTS).document(complaintId)
            .update(mapOf("status" to status, "adminNotes" to notes))
            .await()
    }

    suspend fun setTailorVerifiedAdmin(tailorId: String, verified: Boolean): Result<Unit> = runCatching {
        val (db, _) = requireDbAndUid()
        db.collection(StudioRepository.COLLECTION_TAILORS).document(tailorId)
            .update("isVerified", verified)
            .await()
    }

    suspend fun getAllOrdersAdmin(): Result<List<TailoringOrder>> = runCatching {
        val (db, _) = requireDbAndUid()
        val snap = db.collection(OrderRepository.COLLECTION_ORDERS).get().await()
        val orderRepo = OrderRepository(context)
        snap.documents.mapNotNull { orderRepo.parseOrderPublic(it) }
            .sortedByDescending { it.createdAt }
    }

    suspend fun getAllReviewsAdmin(): Result<List<TailorReview>> = runCatching {
        val (db, _) = requireDbAndUid()
        val snap = db.collection(COLLECTION_REVIEWS).get().await()
        snap.documents.mapNotNull { doc ->
            if (!doc.exists()) return@mapNotNull null
            TailorReview(
                reviewId = doc.getString("reviewId") ?: doc.id,
                orderId = doc.getString("orderId") ?: "",
                tailorId = doc.getString("tailorId") ?: "",
                customerId = doc.getString("customerId") ?: "",
                customerName = doc.getString("customerName") ?: "Customer",
                garmentType = doc.getString("garmentType") ?: "",
                rating = (doc.get("rating") as? Number)?.toFloat() ?: 5f,
                comment = doc.getString("comment") ?: "",
                photoBase64 = doc.getString("photoBase64") ?: "",
                createdAt = FormatUtils.parseTimestamp(doc.get("createdAt"))
            )
        }.sortedByDescending { it.createdAt }
    }

    @Suppress("UNCHECKED_CAST")
    private fun parseTailorProfile(doc: DocumentSnapshot): TailorStudioProfile? {
        if (!doc.exists()) return null
        val rawCats = doc.get("garmentCategories") as? List<*> ?: emptyList<Any>()
        val parsedCats = rawCats.mapNotNull { it as? String }
        return TailorStudioProfile(
            tailorId = doc.getString("tailorId")?.takeIf { it.isNotBlank() } ?: doc.id,
            tailorName = doc.getString("tailorName") ?: "Master Tailor",
            studioName = doc.getString("studioName") ?: "TailorTwin Studio",
            phone = doc.getString("phone") ?: "",
            email = doc.getString("email") ?: "",
            studioAddress = doc.getString("studioAddress") ?: "",
            shopLocation = doc.getString("shopLocation") ?: (doc.getString("studioAddress") ?: ""),
            experienceYears = (doc.get("experienceYears") as? Number)?.toInt() ?: 5,
            specialization = doc.getString("specialization") ?: "Bespoke Tailoring",
            garmentCategories = parsedCats.ifEmpty { listOf("Blouse", "Salwar", "Kurta", "Shirt", "Trousers") },
            baseStitchingCharge = (doc.get("baseStitchingCharge") as? Number)?.toDouble() ?: 650.0,
            availableForOrders = doc.getBoolean("availableForOrders") ?: true,
            isVerified = doc.getBoolean("isVerified") ?: false,
            averageRating = (doc.get("averageRating") as? Number)?.toDouble() ?: 0.0,
            reviewCount = (doc.get("reviewCount") as? Number)?.toInt() ?: 0,
            portfolioSummary = doc.getString("portfolioSummary") ?: "",
            logoBase64 = doc.getString("logoBase64") ?: "",
            workingHours = doc.getString("workingHours") ?: "10:00 AM - 8:00 PM",
            servicesOffered = doc.getString("servicesOffered") ?: "Custom Stitching & Alterations",
            defaultCurrency = doc.getString("defaultCurrency") ?: "₹",
            measurementUnit = doc.getString("measurementUnit") ?: BodyMeasurement.UNIT_CM,
            updatedAt = FormatUtils.parseTimestamp(doc.get("updatedAt"))
        )
    }

    companion object {
        const val COLLECTION_CONVERSATIONS = "conversations"
        const val COLLECTION_MESSAGES = "messages"
        const val COLLECTION_REVIEWS = "reviews"
        const val COLLECTION_COMPLAINTS = "complaints"
    }
}
