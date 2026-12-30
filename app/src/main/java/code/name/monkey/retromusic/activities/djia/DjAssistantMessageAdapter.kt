package code.name.monkey.retromusic.activities.djia

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.RecyclerView
import code.name.monkey.retromusic.R
import code.name.monkey.retromusic.databinding.ItemDjAssistantMessageBinding
import code.name.monkey.retromusic.service.djia.DjAssistantMessage
import code.name.monkey.retromusic.service.djia.DjAssistantMessageKind

class DjAssistantMessageAdapter(
    private val onDelete: (DjAssistantMessage) -> Unit
) : RecyclerView.Adapter<DjAssistantMessageAdapter.MessageHolder>() {
    private val items = mutableListOf<DjAssistantMessage>()

    fun submit(newItems: List<DjAssistantMessage>) {
        val oldItems = items.toList()
        val diff = DiffUtil.calculateDiff(object : DiffUtil.Callback() {
            override fun getOldListSize(): Int = oldItems.size
            override fun getNewListSize(): Int = newItems.size
            override fun areItemsTheSame(oldItemPosition: Int, newItemPosition: Int): Boolean =
                oldItems[oldItemPosition].id == newItems[newItemPosition].id

            override fun areContentsTheSame(oldItemPosition: Int, newItemPosition: Int): Boolean =
                oldItems[oldItemPosition] == newItems[newItemPosition]
        })
        items.clear()
        items.addAll(newItems)
        diff.dispatchUpdatesTo(this)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): MessageHolder =
        MessageHolder(
            ItemDjAssistantMessageBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        )

    override fun onBindViewHolder(holder: MessageHolder, position: Int) {
        holder.bind(items[position])
    }

    override fun getItemCount(): Int = items.size

    inner class MessageHolder(
        private val binding: ItemDjAssistantMessageBinding
    ) : RecyclerView.ViewHolder(binding.root) {
        fun bind(message: DjAssistantMessage) {
            val context = binding.root.context
            binding.kind.text = context.getString(
                when (message.kind) {
                    DjAssistantMessageKind.USER -> R.string.dj_assistant_message_user
                    DjAssistantMessageKind.ASSISTANT -> R.string.dj_assistant_message_assistant
                    DjAssistantMessageKind.COMMENT -> R.string.dj_assistant_message_comment
                    DjAssistantMessageKind.SYSTEM -> R.string.dj_assistant_message_system
                }
            )
            val track = if (!message.trackTitle.isNullOrBlank()) {
                listOfNotNull(message.trackTitle, message.trackArtist).joinToString(" — ")
            } else {
                ""
            }
            binding.track.text = track
            binding.track.visibility = if (track.isBlank()) View.GONE else View.VISIBLE
            binding.message.text = message.text
            binding.btnDelete.setOnClickListener { onDelete(message) }
        }
    }
}
