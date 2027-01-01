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
import androidx.core.graphics.ColorUtils
import code.name.monkey.retromusic.extensions.DjPalette
import code.name.monkey.retromusic.extensions.dpToPx
import com.google.android.material.shape.CornerFamily
import com.google.android.material.shape.ShapeAppearanceModel
import code.name.monkey.retromusic.extensions.DjMotionTokens
import code.name.monkey.retromusic.extensions.motionEnabled
import code.name.monkey.retromusic.extensions.installPressSpring
import code.name.monkey.retromusic.service.djia.DjAssistantMessage
import code.name.monkey.retromusic.service.djia.DjAssistantMessageKind
import com.google.android.material.R as MaterialR

/**
 * Burbujas diferenciadas por tipo (Lovable-UI-DJ, colores del acento de Retro Music): el usuario a la
 * derecha con contenedor primario, el asistente a la izquierda con contenedor secundario,
 * comentarios con contenedor terciario y sistema en gris. Cada mensaje nuevo entra animado.
 */
class DjAssistantMessageAdapter(
    private val onDelete: (DjAssistantMessage) -> Unit,
    /** Pase 3: tocar la línea de canción de una burbuja la reproduce. */
    private val onTrackClick: (DjAssistantMessage) -> Unit = {},
    /** Pase 3: mantener presionada una burbuja abre copiar / escuchar de nuevo / eliminar. */
    private val onLongPress: (View, DjAssistantMessage) -> Unit = { _, _ -> }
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
            ).trim().let { label ->
                // Pase 3: hora discreta junto a la etiqueta ("DJ · 01:32"), como Messages.
                if (message.createdAt > 0L) {
                    label + " · " + android.text.format.DateFormat.getTimeFormat(context)
                        .format(java.util.Date(message.createdAt))
                } else {
                    label
                }
            }
            binding.kindIcon.setImageResource(
                when (message.kind) {
                    DjAssistantMessageKind.USER -> R.drawable.ic_account
                    DjAssistantMessageKind.ASSISTANT -> R.drawable.ic_equalizer
                    DjAssistantMessageKind.COMMENT -> R.drawable.ic_edit
                    DjAssistantMessageKind.SYSTEM -> R.drawable.ic_info_outline
                }
            )

            // Lovable-UI-DJ: colores derivados del acento de Retro Music (sin secundario ni
            // terciario M3, que en la paleta base son morados). Usuario = acento sólido,
            // asistente = superficie teñida, comentario = contorno en acento, sistema = discreto.
            val accent = DjPalette.accent(context)
            val (container, onContainer) = when (message.kind) {
                DjAssistantMessageKind.USER -> accent to DjPalette.onAccent(context)
                DjAssistantMessageKind.ASSISTANT ->
                    DjPalette.tint(context, 0.12f) to DjPalette.onSurface(context)
                DjAssistantMessageKind.COMMENT ->
                    DjPalette.tint(context, 0.04f) to DjPalette.onSurface(context)
                DjAssistantMessageKind.SYSTEM ->
                    DjPalette.tint(context, 0.02f) to DjPalette.onSurfaceVariant(context)
            }
            binding.messageCard.setCardBackgroundColor(container)
            binding.messageCard.strokeWidth = when (message.kind) {
                DjAssistantMessageKind.COMMENT -> context.dpToPx(1)
                DjAssistantMessageKind.SYSTEM -> context.dpToPx(1)
                else -> 0
            }
            binding.messageCard.strokeColor = if (message.kind == DjAssistantMessageKind.COMMENT) {
                ColorUtils.setAlphaComponent(accent, 0x88)
            } else {
                DjPalette.hairline(context)
            }
            // Esquina "de cola" más cerrada del lado del emisor, como iMessage / YouTube Music.
            val big = context.dpToPx(20).toFloat()
            val small = context.dpToPx(6).toFloat()
            binding.messageCard.shapeAppearanceModel = ShapeAppearanceModel.builder()
                .setTopLeftCorner(CornerFamily.ROUNDED, big)
                .setTopRightCorner(CornerFamily.ROUNDED, big)
                .setBottomLeftCorner(CornerFamily.ROUNDED, if (isUser) big else small)
                .setBottomRightCorner(CornerFamily.ROUNDED, if (isUser) small else big)
                .build()
            val labelColor = if (isUser) onContainer else accent
            binding.kind.setTextColor(labelColor)
            binding.kindIcon.setColorFilter(labelColor)
            binding.message.setTextColor(onContainer)
            binding.track.setTextColor(onContainer)
            binding.track.alpha = 0.8f
            binding.track.compoundDrawablesRelative.firstOrNull()?.mutate()?.setTint(labelColor)
            binding.btnDelete.setColorFilter(onContainer)

            // Alineación real: el root es horizontal, así que se usa su gravity.
            binding.messageRow.gravity = if (isUser) Gravity.END else Gravity.START
            val lp = binding.messageContainer.layoutParams as? LinearLayout.LayoutParams
            if (lp != null) {
                lp.marginStart = if (isUser) context.dpToPx(56) else 0
                lp.marginEnd = if (isUser) 0 else context.dpToPx(40)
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
            if (message.trackId != null && track.isNotBlank()) {
                binding.track.isClickable = true
                binding.track.contentDescription =
                    context.getString(R.string.dj_ui_assistant_play_track, track)
                binding.track.setOnClickListener {
                    it.performHapticFeedback(android.view.HapticFeedbackConstants.CONTEXT_CLICK)
                    onTrackClick(message)
                }
                binding.track.installPressSpring(0.96f)
            } else {
                binding.track.setOnClickListener(null)
                binding.track.isClickable = false
                binding.track.contentDescription = null
            }
            binding.messageCard.setOnLongClickListener { v ->
                onLongPress(v, message)
                true
            }
            binding.btnDelete.installPressSpring(0.88f)
            binding.message.setTextAppearance(
                if (message.kind == DjAssistantMessageKind.SYSTEM) {
                    MaterialR.style.TextAppearance_Material3_BodySmall
                } else {
                    MaterialR.style.TextAppearance_Material3_BodyMedium
                }
            )
            binding.message.setTextColor(onContainer)

            if (knownIds.add(message.id)) {
                // Pase 2: la burbuja "brota" desde su esquina de cola (como iMessage):
                // pivote abajo a la derecha para el usuario y abajo a la izquierda para el DJ,
                // con el spring expresivo de M3. Con animaciones reducidas, aparece sin más.
                val bubble = binding.messageContainer
                if (context.motionEnabled()) {
                    bubble.post {
                        bubble.pivotX = if (isUser) bubble.width.toFloat() else 0f
                        bubble.pivotY = bubble.height.toFloat()
                    }
                    bubble.animate().cancel()
                    bubble.alpha = 0f
                    bubble.scaleX = 0.88f
                    bubble.scaleY = 0.88f
                    bubble.translationY = context.dpToPx(8).toFloat()
                    bubble.animate().alpha(1f).scaleX(1f).scaleY(1f).translationY(0f)
                        .setStartDelay(if (isUser) 0L else 60L)
                        .setDuration(DjMotionTokens.SPATIAL_MS)
                        .setInterpolator(DjMotionTokens.spatial)
                        .start()
                } else {
                    bubble.alpha = 1f
                    bubble.scaleX = 1f
                    bubble.scaleY = 1f
                    bubble.translationY = 0f
                }
            }
        }
    }
}
