package com.tailortwins.viste.ui.marketplace

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.firebase.firestore.ListenerRegistration
import com.tailortwins.viste.data.repository.AuthRepository
import com.tailortwins.viste.data.repository.MarketplaceRepository
import com.tailortwins.viste.databinding.ActivityConversationsBinding
import com.tailortwins.viste.databinding.ItemConversationBinding
import com.tailortwins.viste.model.ChatConversation
import com.tailortwins.viste.ui.common.BaseActivity
import com.tailortwins.viste.util.FormatUtils
import kotlinx.coroutines.launch

class ConversationsActivity : BaseActivity() {

    private lateinit var binding: ActivityConversationsBinding
    private lateinit var marketplaceRepository: MarketplaceRepository
    private lateinit var adapter: ConvAdapter
    private var currentUid: String = ""
    private var listener: ListenerRegistration? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityConversationsBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.toolbar.setNavigationOnClickListener { finish() }
        marketplaceRepository = MarketplaceRepository(this)
        currentUid = AuthRepository(this).getCurrentUid().orEmpty()

        adapter = ConvAdapter(currentUid) { conv ->
            startActivity(
                Intent(this, OrderChatActivity::class.java)
                    .putExtra(OrderChatActivity.EXTRA_ORDER_ID, conv.orderId)
                    .putExtra(OrderChatActivity.EXTRA_CONVERSATION_ID, conv.conversationId)
            )
        }
        binding.rvConversations.layoutManager = LinearLayoutManager(this)
        binding.rvConversations.adapter = adapter
    }

    override fun onStart() {
        super.onStart()
        listener?.remove()
        listener = marketplaceRepository.observeMyConversations(
            onChanged = { list ->
                adapter.submitList(list)
                binding.tvConversationsEmpty.visibility = if (list.isEmpty()) View.VISIBLE else View.GONE
                list.filter { it.unreadFor(currentUid) > 0 }.forEach { conv ->
                    lifecycleScope.launch {
                        marketplaceRepository.acknowledgeDeliveredMessages(conv.conversationId)
                    }
                }
            },
            onError = { err -> showSnackbar(err) }
        )
    }

    override fun onStop() {
        super.onStop()
        listener?.remove()
        listener = null
    }

    class ConvAdapter(
        private val myUid: String,
        private val onClick: (ChatConversation) -> Unit
    ) : RecyclerView.Adapter<ConvAdapter.VH>() {

        private val items = mutableListOf<ChatConversation>()

        fun submitList(list: List<ChatConversation>) {
            items.clear()
            items.addAll(list)
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val b = ItemConversationBinding.inflate(LayoutInflater.from(parent.context), parent, false)
            return VH(b)
        }

        override fun onBindViewHolder(holder: VH, position: Int) = holder.bind(items[position])
        override fun getItemCount(): Int = items.size

        inner class VH(private val b: ItemConversationBinding) : RecyclerView.ViewHolder(b.root) {
            fun bind(conv: ChatConversation) {
                val partner = if (myUid == conv.customerId) conv.tailorName else conv.customerName
                val words = partner.trim().split(" ").filter { it.isNotBlank() }
                val initials = when {
                    words.size >= 2 -> "${words[0].first()}${words[1].first()}"
                    words.isNotEmpty() -> words[0].take(2)
                    else -> "TT"
                }.uppercase()
                b.tvConvInitials.text = initials
                b.tvConvPartnerName.text = partner.ifBlank { "TailorTwin User" }
                b.tvConvOrderTag.text = "Order #${conv.orderId.take(8).uppercase()} • ${conv.garmentType}"
                b.tvConvLastMsg.text = conv.lastMessage.ifBlank { "Tap to start chatting" }
                b.tvConvTime.text = if (conv.lastMessageAt > 0L) FormatUtils.formatDateTime(conv.lastMessageAt) else ""

                val unread = conv.unreadFor(myUid)
                if (unread > 0) {
                    b.tvConvUnreadBadge.visibility = View.VISIBLE
                    b.tvConvUnreadBadge.text = "$unread"
                } else {
                    b.tvConvUnreadBadge.visibility = View.GONE
                }
                b.root.setOnClickListener { onClick(conv) }
            }
        }
    }
}
