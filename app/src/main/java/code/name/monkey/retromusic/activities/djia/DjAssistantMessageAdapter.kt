package code.name.monkey.retromusic.activities.djia

import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.RecyclerView
import code.name.monkey.retromusic.R
import code.name.monkey.retromusic.databinding.ItemDjAssistantMessageBinding
import code.name.monkey.retromusic.extensions.dpToPx
import code.name.monkey.retromusic.extensions.fadeSlideIn
import code.name.monkey.retromusic.extensions.installPressSpring
import code.name.monkey.retromusic.extensions.themeColorAttr
import code.name.monkey.retromusic.service.djia.DjAssistantMessage
import code.name.monkey.retromusic.service.djia.DjAssistantMessageKind
import com.google.android.material.R as MaterialR

/**
 * Burbujas diferenciadas por tipo (inspiradas en Hilos / Apple Music): el usuario a la
 * derecha con contenedor primario, el asistente a la izquierda con contenedor secundario,
 * comentarios con contenedor terciario y sistema en gris. Cada mensaje nuevo entra animado.
 */
class DjAssistantMessageAdapter(
    private val onDelete: (DjAssistantMessage) -> Unit
) : RecyclerView.Adapter<DjAssistantMessageAdapter.MessageHolder>() {
    private val items = mutableListOf<DjAssistantMessage>()
    private val knownIds = HashSet<String>()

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
            val isUser = message.kind == DjAssistantMessageKind.USER
            binding.kind.text = context.getString(
                when (message.kind) {
                    DjAssistantMessageKind.USER -> R.string.dj_assistant_message_user
                    DjAssistantMessageKind.ASSISTANT -> R.string.dj_assistant_message_assistant
                    DjAssistantMessageKind.COMMENT -> R.string.dj_assistant_message_comment
                    DjAssistantMessageKind.SYSTEM -> R.string.dj_assistant_message_system
                }
            ).trim()
            binding.kindIcon.setImageResource(
                when (message.kind) {
                    DjAssistantMessageKind.USER -> R.drawable.ic_account
                    DjAssistantMessageKind.ASSISTANT -> R.drawable.ic_equalizer
                    DjAssistantMessageKind.COMMENT -> R.drawable.ic_edit
                    DjAssistantMessageKind.SYSTEM -> R.drawable.ic_info_outline
                }
            )

            val (containerAttr, onContainerAttr) = when (message.kind) {
                DjAssistantMessageKind.USER ->
                    MaterialR.attr.colorPrimaryContainer to MaterialR.attr.colorOnPrimaryContainer
                DjAssistantMessageKind.ASSISTANT ->
                    MaterialR.attr.colorSecondaryContainer to MaterialR.attr.colorOnSecondaryContainer
                DjAssistantMessageKind.COMMENT ->
                    MaterialR.attr.colorTertiaryContainer to MaterialR.attr.colorOnTertiaryContainer
                DjAssistantMessageKind.SYSTEM ->
                    MaterialR.attr.colorSurfaceVariant to MaterialR.attr.colorOnSurfaceVariant
            }
            val container = context.themeColorAttr(containerAttr, MaterialR.attr.colorSurfaceVariant)
            val onContainer = context.themeColorAttr(onContainerAttr, MaterialR.attr.colorOnSurface)
            binding.messageCard.setCardBackgroundColor(container)
            binding.kind.setTextColor(onContainer)
            binding.message.setTextColor(onContainer)
            binding.kindIcon.setColorFilter(onContainer)
            binding.track.setTextColor(onContainer)
            binding.track.alpha = 0.78f
            binding.btnDelete.setColorFilter(onContainer)

            // Alineación de burbuja: usuario a la derecha, resto a la izquierda.
            val lp = binding.messageContainer.layoutParams as? LinearLayout.LayoutParams
            if (lp != null) {
                lp.gravity = if (isUser) Gravity.END else Gravity.START
                lp.marginStart = if (isUser) context.dpToPx(48) else 0
                lp.marginEnd = if (isUser) 0 else context.dpToPx(48)
                binding.messageContainer.layoutParams = lp
            }

            val track = if (!message.trackTitle.isNullOrBlank()) {
                listOfNotNull(message.trackTitle, message.trackArtist).joinToString(" — ")
            } else {
                ""
            }
            binding.track.text = track
            binding.track.visibility = if (track.isBlank()) View.GONE else View.VISIBLE
            binding.message.text = message.text
            binding.btnDelete.setOnClickListener { onDelete(message) }
            if (message.kind != DjAssistantMessageKind.SYSTEM) {
                binding.btnDelete.installPressSpring(0.88f)
            }

            if (knownIds.add(message.id)) {
                binding.root.fadeSlideIn(
                    delayMs = 40L,
                    fromDp = if (isUser) 14f else 10f,
                    duration = 300L
                )
            }
        }
    }
}
