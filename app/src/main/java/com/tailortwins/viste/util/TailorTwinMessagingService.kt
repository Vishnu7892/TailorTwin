package com.tailortwins.viste.util

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.google.firebase.firestore.FieldValue
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import com.tailortwins.viste.R
import com.tailortwins.viste.data.repository.AuthRepository
import com.tailortwins.viste.ui.auth.SplashActivity
import com.tailortwins.viste.ui.marketplace.OrderChatActivity
import com.tailortwins.viste.ui.order.OrderDetailActivity
import kotlinx.coroutines.tasks.await

class TailorTwinMessagingService : FirebaseMessagingService() {

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        val uid = FirebaseProvider.authOrNull(applicationContext)?.currentUser?.uid ?: return
        val db = FirebaseProvider.firestoreOrNull(applicationContext) ?: return
        db.collection(AuthRepository.COLLECTION_USERS)
            .document(uid)
            .update(
                mapOf(
                    "fcmToken" to token,
                    "fcmTokens" to FieldValue.arrayUnion(token)
                )
            )
    }

    override fun onMessageReceived(message: RemoteMessage) {
        super.onMessageReceived(message)
        val title = message.notification?.title ?: message.data["title"] ?: "TailorTwin Update"
        val body = message.notification?.body ?: message.data["body"] ?: "Tap to view details"
        val type = message.data["type"] ?: ""
        val orderId = message.data["orderId"] ?: ""
        val conversationId = message.data["conversationId"] ?: ""
        showDeepLinkedNotification(applicationContext, title, body, type, orderId, conversationId)
    }

    companion object {
        private const val CHANNEL_ID = "tailortwin_orders"

        fun showLocalNotification(context: Context, title: String, body: String) {
            showDeepLinkedNotification(context, title, body, "", "", "")
        }

        fun showDeepLinkedNotification(
            context: Context,
            title: String,
            body: String,
            type: String,
            orderId: String,
            conversationId: String,
            dedupeKey: String = ""
        ) {
            val mgr = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val ch = NotificationChannel(
                    CHANNEL_ID,
                    "TailorTwin Messages & Orders",
                    NotificationManager.IMPORTANCE_HIGH
                )
                mgr.createNotificationChannel(ch)
            }

            val profile = SessionManager.getInstance(context).getUserProfile()
            val targetIntent = when {
                type.equals("CHAT_MESSAGE", true) && orderId.isNotBlank() -> {
                    Intent(context, OrderChatActivity::class.java).apply {
                        putExtra(OrderChatActivity.EXTRA_ORDER_ID, orderId)
                        if (conversationId.isNotBlank()) putExtra(OrderChatActivity.EXTRA_CONVERSATION_ID, conversationId)
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                    }
                }
                orderId.isNotBlank() -> {
                    Intent(context, OrderDetailActivity::class.java).apply {
                        putExtra(OrderDetailActivity.EXTRA_ORDER_ID, orderId)
                        putExtra(OrderDetailActivity.EXTRA_CUSTOMER_MODE, profile?.isCustomer() == true)
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                    }
                }
                else -> Intent(context, SplashActivity::class.java)
            }

            val reqCode = (dedupeKey.ifBlank { "${type}_${orderId}_${title}" }).hashCode()
            val pi = PendingIntent.getActivity(
                context,
                reqCode,
                targetIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_bell)
                .setContentTitle(title)
                .setContentText(body)
                .setAutoCancel(true)
                .setContentIntent(pi)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .build()
            mgr.notify(reqCode, notification)
        }

        suspend fun syncFcmToken(context: Context) {
            runCatching {
                val uid = FirebaseProvider.authOrNull(context)?.currentUser?.uid ?: return
                val db = FirebaseProvider.firestoreOrNull(context) ?: return
                val token = FirebaseMessaging.getInstance().token.await()
                if (token.isNotBlank()) {
                    db.collection(AuthRepository.COLLECTION_USERS)
                        .document(uid)
                        .update(
                            mapOf(
                                "fcmToken" to token,
                                "fcmTokens" to FieldValue.arrayUnion(token)
                            )
                        )
                        .await()
                }
            }
        }
    }
}
