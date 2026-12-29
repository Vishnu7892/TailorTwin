package com.tailortwins.viste.ui.marketplace

import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.firebase.firestore.ListenerRegistration
import com.tailortwins.viste.R
import com.tailortwins.viste.data.repository.AuthRepository
import com.tailortwins.viste.data.repository.MarketplaceRepository
import com.tailortwins.viste.data.repository.OrderRepository
import com.tailortwins.viste.databinding.ActivityOrderChatBinding
import com.tailortwins.viste.databinding.ItemChatMessageBinding
import com.tailortwins.viste.model.ChatMessage
import com.tailortwins.viste.model.TailoringOrder
import com.tailortwins.viste.ui.common.BaseActivity
import com.tailortwins.viste.util.FormatUtils
import com.tailortwins.viste.util.ImageEncodingHelper
import kotlinx.coroutines.launch

class OrderChatActivity : BaseActivity() {

    private lateinit var binding: ActivityOrderChatBinding
    private lateinit var marketplaceRepository: MarketplaceRepository
    private lateinit var orderRepository: OrderRepository
    private lateinit var adapter: ChatAdapter
    private var orderId: String = ""
    private var conversationId: String = ""
    private var currentOrder: TailoringOrder? = null
    private var currentUid: String = ""
    private var replyingTo: ChatMessage? = null
    private var messagesListener: ListenerRegistration? = null
    private var isSending = false
    private var firstUnreadIdCaptured: String? = null

    private val pickPhotoLauncher =
        registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            val ord = currentOrder ?: return@registerForActivityResult
            if (uri != null) {
                val b64 = ImageEncodingHelper.uriToCompressedBase64(this, uri, maxDim = 540, quality = 68)
                if (b64 != null) {
                    sendMessageInternal(ord, "Shared an image", b64)
                }
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityOrderChatBinding.inflate(layoutInflater)
        setContentView(binding.root)

        orderId = intent.getStringExtra(EXTRA_ORDER_ID).orEmpty()
        conversationId = intent.getStringExtra(EXTRA_CONVERSATION_ID).orEmpty()
        if (orderId.isBlank()) {
            finish()
            return
        }

        marketplaceRepository = MarketplaceRepository(this)
        orderRepository = OrderRepository(this)
        currentUid = AuthRepository(this).getCurrentUid().orEmpty()

        binding.toolbar.setNavigationOnClickListener { finish() }
        val lm = LinearLayoutManager(this).apply { stackFromEnd = true }
        adapter = ChatAdapter(currentUid) { msg ->
            replyingTo = msg
            binding.layoutReplyPreview.visibility = View.VISIBLE
            binding.tvReplyPreviewText.text = "Replying to ${msg.senderName}: ${msg.text.ifBlank { "Image" }}"
        }
        binding.rvMessages.layoutManager = lm
        binding.rvMessages.adapter = adapter

        binding.btnCancelReply.setOnClickListener { clearReply() }
        binding.btnChatAttachPhoto.setOnClickListener { pickPhotoLauncher.launch("image/*") }
        binding.btnSendMessage.setOnClickListener {
            val text = binding.etChatInput.text?.toString()?.trim().orEmpty()
            val ord = currentOrder ?: return@setOnClickListener
            if (text.isEmpty() || isSending) return@setOnClickListener
            sendMessageInternal(ord, text, "")
        }
    }

    private fun clearReply() {
        replyingTo = null
        binding.layoutReplyPreview.visibility = View.GONE
    }

    private fun sendMessageInternal(ord: TailoringOrder, text: String, imageBase64: String) {
        if (isSending) return
        isSending = true
        binding.btnSendMessage.isEnabled = false
        val replyMsg = replyingTo
        val backupText = binding.etChatInput.text?.toString().orEmpty()
        if (imageBase64.isEmpty()) binding.etChatInput.setText("")

        lifecycleScope.launch {
            val res = marketplaceRepository.sendOrderMessage(
                order = ord,
                text = text,
                imageBase64 = imageBase64,
                replyToMessageId = replyMsg?.messageId.orEmpty(),
                replyPreviewText = replyMsg?.let { "${it.senderName}: ${it.text.ifBlank { "Image" }}" }.orEmpty()
            )
            isSending = false
            binding.btnSendMessage.isEnabled = true
            res.onSuccess {
                clearReply()
                if (adapter.itemCount > 0) {
                    binding.rvMessages.smoothScrollToPosition(adapter.itemCount - 1)
                }
            }.onFailure { err ->
                if (imageBase64.isEmpty() && binding.etChatInput.text.isNullOrBlank()) {
                    binding.etChatInput.setText(backupText)
                }
                showSnackbar(err.localizedMessage ?: "Failed to send message.")
            }
        }
    }

    override fun onStart() {
        super.onStart()
        loadOrderAndAttachRealtimeListener()
    }

    override fun onStop() {
        super.onStop()
        messagesListener?.remove()
        messagesListener = null
    }

    private fun loadOrderAndAttachRealtimeListener() {
        lifecycleScope.launch {
            orderRepository.getOrderById(orderId).onSuccess { ord ->
                currentOrder = ord
                val partnerName = if (currentUid == ord.customerId) {
                    ord.shopName.ifBlank { ord.tailorName }.ifBlank { "Tailor Pending Assignment" }
                } else {
                    ord.customerName.ifBlank { "Customer" }
                }
                binding.toolbar.title = partnerName
                binding.tvChatOrderBanner.text =
                    "Order #${ord.orderId.take(8).uppercase()} • ${ord.garmentType} (${ord.status})"

                if (conversationId.isBlank()) {
                    conversationId = runCatching { marketplaceRepository.conversationIdFor(ord) }.getOrDefault("")
                }
                if (conversationId.isBlank()) {
                    binding.tvChatEmpty.visibility = View.VISIBLE
                    binding.tvChatEmpty.text = "A tailor must take this OPEN order before two-way chat starts."
                    binding.btnSendMessage.isEnabled = false
                    return@onSuccess
                }
                binding.btnSendMessage.isEnabled = true
                attachMessagesListener(conversationId)
            }.onFailure { err ->
                showSnackbar(err.localizedMessage ?: "Unable to load order conversation.")
            }
        }
    }

    private fun attachMessagesListener(cid: String) {
        messagesListener?.remove()
        val lm = binding.rvMessages.layoutManager as LinearLayoutManager
        messagesListener = marketplaceRepository.observeConversationMessages(
            conversationId = cid,
            onChanged = { msgs ->
                if (firstUnreadIdCaptured == null) {
                    firstUnreadIdCaptured = msgs.firstOrNull {
                        it.receiverId == currentUid && it.messageStatus != ChatMessage.STATUS_READ
                    }?.messageId ?: ""
                }

                val wasAtBottom = adapter.itemCount == 0 ||
                    lm.findLastVisibleItemPosition() >= adapter.itemCount - 2

                adapter.submitList(msgs, firstUnreadIdCaptured.orEmpty())
                binding.tvChatEmpty.visibility = if (msgs.isEmpty()) View.VISIBLE else View.GONE

                if (wasAtBottom && msgs.isNotEmpty()) {
                    binding.rvMessages.scrollToPosition(msgs.size - 1)
                }

                val hasUnreadIncoming = msgs.any {
                    it.receiverId == currentUid && it.messageStatus != ChatMessage.STATUS_READ
                }
                if (hasUnreadIncoming) {
                    lifecycleScope.launch {
                        marketplaceRepository.markConversationMessagesRead(cid)
                    }
                }
            },
            onError = { err -> showSnackbar(err) }
        )
    }

    class ChatAdapter(
        private val myUid: String,
        private val onReplyClick: (ChatMessage) -> Unit
    ) : RecyclerView.Adapter<ChatAdapter.Holder>() {

        private val items = mutableListOf<ChatMessage>()
        private var firstUnreadId: String = ""

        fun submitList(list: List<ChatMessage>, firstUnreadMessageId: String) {
            items.clear()
            items.addAll(list)
            firstUnreadId = firstUnreadMessageId
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
            val b = ItemChatMessageBinding.inflate(LayoutInflater.from(parent.context), parent, false)
            return Holder(b)
        }

        override fun onBindViewHolder(holder: Holder, position: Int) = holder.bind(items[position])
        override fun getItemCount(): Int = items.size

        inner class Holder(private val b: ItemChatMessageBinding) : RecyclerView.ViewHolder(b.root) {
            fun bind(msg: ChatMessage) {
                val ctx = b.root.context
                val isMine = msg.senderId == myUid

                b.tvUnreadDivider.visibility =
                    if (firstUnreadId.isNotBlank() && msg.messageId == firstUnreadId) View.VISIBLE else View.GONE

                b.rootMsgContainer.gravity = if (isMine) Gravity.END else Gravity.START
                (b.cardMessage.layoutParams as? LinearLayout.LayoutParams)?.gravity =
                    if (isMine) Gravity.END else Gravity.START
                b.cardMessage.setCardBackgroundColor(
                    ContextCompat.getColor(ctx, if (isMine) R.color.status_info_bg else R.color.surface_light)
                )

                b.tvMsgSender.text = if (isMine) "You" else "${msg.senderName} (${msg.senderRole})"
                b.tvMsgText.text = msg.text
                b.tvMsgTime.text = FormatUtils.formatDateTime(msg.sentAt)

                if (msg.replyPreviewText.isNotBlank()) {
                    b.tvMsgReplyQuote.visibility = View.VISIBLE
                    b.tvMsgReplyQuote.text = "↩ ${msg.replyPreviewText}"
                } else {
                    b.tvMsgReplyQuote.visibility = View.GONE
                }

                if (isMine) {
                    b.tvMsgTicks.visibility = View.VISIBLE
                    when (msg.messageStatus) {
                        ChatMessage.STATUS_READ -> {
                            b.tvMsgTicks.text = "✓✓"
                            b.tvMsgTicks.setTextColor(Color.parseColor("#0284C7"))
                        }
                        ChatMessage.STATUS_DELIVERED -> {
                            b.tvMsgTicks.text = "✓✓"
                            b.tvMsgTicks.setTextColor(ContextCompat.getColor(ctx, R.color.text_hint))
                        }
                        else -> {
                            b.tvMsgTicks.text = "✓"
                            b.tvMsgTicks.setTextColor(ContextCompat.getColor(ctx, R.color.text_hint))
                        }
                    }
                } else {
                    b.tvMsgTicks.visibility = View.GONE
                }

                val bmp = ImageEncodingHelper.base64ToBitmap(msg.imageBase64)
                if (bmp != null) {
                    b.ivMsgImage.visibility = View.VISIBLE
                    b.ivMsgImage.setImageBitmap(bmp)
                } else {
                    b.ivMsgImage.visibility = View.GONE
                }

                b.btnReplyMsg.setOnClickListener { onReplyClick(msg) }
            }
        }
    }

    companion object {
        const val EXTRA_ORDER_ID = "extra_order_id"
        const val EXTRA_CONVERSATION_ID = "extra_conversation_id"
    }
}
