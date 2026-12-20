package org.lmhprep.clinicalvoice

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import org.lmhprep.clinicalvoice.data.ClinicalQueryEntity
import org.lmhprep.clinicalvoice.databinding.ItemChatTurnBinding
import java.io.File

class ChatAdapter(
    private val onPlayClick: (ClinicalQueryEntity) -> Unit,
) : ListAdapter<ClinicalQueryEntity, ChatAdapter.ChatViewHolder>(DiffCallback) {

    var playingKey: String? = null
        set(value) {
            if (field == value) return
            field = value
            notifyDataSetChanged()
        }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ChatViewHolder {
        val binding = ItemChatTurnBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return ChatViewHolder(binding, onPlayClick) { playingKey }
    }

    override fun onBindViewHolder(holder: ChatViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    class ChatViewHolder(
        private val binding: ItemChatTurnBinding,
        private val onPlayClick: (ClinicalQueryEntity) -> Unit,
        private val currentPlayingKey: () -> String?,
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(item: ClinicalQueryEntity) {
            val ctx = binding.root.context
            binding.tvUserBubble.text = item.queryText

            val (badgeText, bgColor, fgColor) = when {
                item.status == "pending" && item.urgency == "urgent_referral" -> Triple(
                    "OFFLINE · URGENT REFERRAL · ${item.language.uppercase()}",
                    R.color.urgent_bg,
                    R.color.urgent_fg,
                )
                item.status == "pending" && item.answer != null -> Triple(
                    "OFFLINE · ${(item.urgency ?: "routine").replace('_', ' ').uppercase()} · ${item.language.uppercase()}",
                    R.color.routine_bg,
                    R.color.routine_fg,
                )
                item.status == "pending" -> Triple(
                    "SYNCING · ${item.language.uppercase()}",
                    R.color.pending_bg,
                    R.color.pending_fg,
                )
                item.status == "failed" -> Triple(
                    "ERROR",
                    R.color.urgent_bg,
                    R.color.urgent_fg,
                )
                item.urgency == "urgent_referral" -> Triple(
                    "URGENT REFERRAL · ${item.language.uppercase()}",
                    R.color.urgent_bg,
                    R.color.urgent_fg,
                )
                else -> Triple(
                    "${(item.urgency ?: "routine").replace('_', ' ').uppercase()} · ${item.language.uppercase()}",
                    R.color.routine_bg,
                    R.color.routine_fg,
                )
            }

            binding.tvBadge.text = badgeText
            binding.tvBadge.backgroundTintList = ContextCompat.getColorStateList(ctx, bgColor)
            binding.tvBadge.setTextColor(ContextCompat.getColor(ctx, fgColor))

            binding.tvAssistantBody.text = (item.answer
                ?: "Queued offline — will sync automatically when connected.")
                .replace("**", "")

            val cites = item.citations?.takeIf { it.isNotBlank() }
            if (cites != null) {
                binding.tvCitations.visibility = View.VISIBLE
                binding.tvCitations.text = "Sources: $cites"
            } else {
                binding.tvCitations.visibility = View.GONE
            }

            val ttsPath = item.ttsAudioPath?.takeIf { File(it).exists() }
            val hasText = !item.answer.isNullOrBlank()
            if (ttsPath != null || hasText) {
                val key = ttsPath ?: "tts_${item.id}"
                binding.btnPlayItem.visibility = View.VISIBLE
                val isPlaying = key == currentPlayingKey()
                binding.btnPlayItem.text = if (isPlaying) "Stop" else "Play Audio"
                binding.btnPlayItem.setOnClickListener { onPlayClick(item) }
            } else {
                binding.btnPlayItem.visibility = View.GONE
            }
        }
    }

    private object DiffCallback : DiffUtil.ItemCallback<ClinicalQueryEntity>() {
        override fun areItemsTheSame(oldItem: ClinicalQueryEntity, newItem: ClinicalQueryEntity): Boolean =
            oldItem.id == newItem.id

        override fun areContentsTheSame(oldItem: ClinicalQueryEntity, newItem: ClinicalQueryEntity): Boolean =
            oldItem == newItem
    }
}
