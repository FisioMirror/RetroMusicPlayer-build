package code.name.monkey.retromusic.adapter.playlist

import android.content.res.ColorStateList
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import code.name.monkey.retromusic.R
import code.name.monkey.retromusic.databinding.ItemPlaylistDraftTrackBinding
import code.name.monkey.retromusic.extensions.UiTones
import code.name.monkey.retromusic.extensions.applyStatusChip
import code.name.monkey.retromusic.extensions.applyTileSurface
import code.name.monkey.retromusic.extensions.dpToPx
import code.name.monkey.retromusic.extensions.Ui2Spring
import code.name.monkey.retromusic.extensions.motionEnabled
import code.name.monkey.retromusic.extensions.springAnimate
import code.name.monkey.retromusic.extensions.hapticTick
import code.name.monkey.retromusic.extensions.installPressSpring
import code.name.monkey.retromusic.extensions.pulseOnce
import code.name.monkey.retromusic.extensions.roundedBg
import code.name.monkey.retromusic.extensions.uiPalette
import code.name.monkey.retromusic.service.staging.PlaylistDraftStatus
import code.name.monkey.retromusic.service.staging.PlaylistDraftTrack

/**
 * Filas del borrador de playlist (UI Parte 2): carril y chip de estado con colores semánticos
 * sobrios, posición numerada, acciones de ícono con press spring y entrada escalonada.
 * Al cambiar el estado de una pista ya visible, su chip late una vez.
 */
class PlaylistDraftTrackAdapter(
    private val onEdit: (PlaylistDraftTrack) -> Unit,
    private val onMatch: (PlaylistDraftTrack) -> Unit,
    private val onExcluded: (PlaylistDraftTrack, Boolean) -> Unit
) : RecyclerView.Adapter<PlaylistDraftTrackAdapter.TrackViewHolder>() {

    var tracks: List<PlaylistDraftTrack> = emptyList()
        set(value) {
            val previous = field.associateBy { it.position }
            changedPositions.clear()
            value.forEach { t ->
                val old = previous[t.position]
                if (old != null && old.status != t.status) changedPositions += t.position
            }
            val fresh = previous.isEmpty() || value.size != field.size
            field = value
            animatedPositions.clear()
            if (fresh) animatedPositions.addAll(value.indices)
            notifyDataSetChanged()
        }

    private val animatedPositions = HashSet<Int>()
    private val changedPositions = HashSet<Int>()

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): TrackViewHolder {
        val binding = ItemPlaylistDraftTrackBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        binding.btnEditTrack.installPressSpring()
        binding.btnMatchTrack.installPressSpring()
        return TrackViewHolder(binding)
    }

    override fun onBindViewHolder(holder: TrackViewHolder, position: Int) {
        holder.bind(tracks[position], position)
    }

    override fun getItemCount(): Int = tracks.size

    inner class TrackViewHolder(
        private val binding: ItemPlaylistDraftTrackBinding
    ) : RecyclerView.ViewHolder(binding.root) {
        fun bind(track: PlaylistDraftTrack, position: Int) {
            val context = binding.root.context
            val p = context.uiPalette()
            binding.trackRoot.applyTileSurface(16)
            binding.trackPosition.text = (track.position + 1).toString()
            binding.trackTitle.text = track.title
            val subtitle = listOf(track.artist, track.album)
                .filterNot { it.isNullOrBlank() }
                .joinToString(" · ")
            binding.trackSubtitle.text = subtitle
            binding.trackSubtitle.visibility = if (subtitle.isBlank()) android.view.View.GONE else android.view.View.VISIBLE
            binding.trackStatus.text = when (track.status) {
                PlaylistDraftStatus.PENDING -> context.getString(R.string.playlist_draft_status_pending)
                PlaylistDraftStatus.MATCHED -> context.getString(
                    R.string.playlist_draft_status_matched,
                    track.score.toInt()
                )
                PlaylistDraftStatus.NEEDS_REVIEW -> context.getString(
                    R.string.playlist_draft_status_review,
                    track.score.toInt()
                )
                PlaylistDraftStatus.UNMATCHED -> context.getString(R.string.playlist_draft_status_unmatched)
                PlaylistDraftStatus.EXCLUDED -> context.getString(R.string.playlist_draft_status_excluded)
            }
            val tone = statusColor(track.status, p.accent, p.textSecondary)
            binding.trackStatus.applyStatusChip(tone)
            binding.trackRail.background = context.roundedBg(tone, context.dpToPx(2).toFloat())
            val excluded = track.status == PlaylistDraftStatus.EXCLUDED
            val targetAlpha = if (excluded) 0.55f else 1f
            if (!animatedPositions.contains(position)) {
                binding.root.springAnimate(Ui2Spring.DEFAULT_EFFECTS) { alpha(targetAlpha) }
            } else {
                binding.root.alpha = targetAlpha
            }
            binding.trackTitle.paintFlags = if (excluded) {
                binding.trackTitle.paintFlags or android.graphics.Paint.STRIKE_THRU_TEXT_FLAG
            } else {
                binding.trackTitle.paintFlags and android.graphics.Paint.STRIKE_THRU_TEXT_FLAG.inv()
            }
            val icon = ColorStateList.valueOf(p.textSecondary)
            binding.btnEditTrack.iconTint = icon
            binding.btnMatchTrack.iconTint = ColorStateList.valueOf(
                if (track.status == PlaylistDraftStatus.NEEDS_REVIEW || track.status == PlaylistDraftStatus.UNMATCHED) p.accent
                else p.textSecondary
            )
            binding.trackExcluded.buttonTintList = ColorStateList.valueOf(p.accent)
            binding.root.contentDescription = "${track.position + 1}. ${track.title}. $subtitle. ${binding.trackStatus.text}"

            binding.trackExcluded.setOnCheckedChangeListener(null)
            binding.trackExcluded.isChecked = excluded
            binding.trackExcluded.setOnCheckedChangeListener { v, checked ->
                v.hapticTick()
                onExcluded(track, checked)
            }
            binding.btnEditTrack.setOnClickListener { onEdit(track) }
            binding.btnMatchTrack.setOnClickListener { onMatch(track) }
            if (animatedPositions.remove(position) && context.motionEnabled()) {
                val v = binding.root
                v.alpha = 0f
                v.translationY = 16f * v.resources.displayMetrics.density
                v.springAnimate(Ui2Spring.DEFAULT_SPATIAL, position.coerceAtMost(10) * 32L) {
                    alpha(targetAlpha); translationY(0f)
                }
            }
            if (changedPositions.remove(track.position)) binding.trackStatus.pulseOnce(1.1f)
        }
    }

    companion object {
        /** Color semántico por estado; compartido con la barra de resumen de la pantalla. */
        fun statusColor(status: PlaylistDraftStatus, accent: Int, neutral: Int): Int = when (status) {
            PlaylistDraftStatus.MATCHED -> UiTones.OK
            PlaylistDraftStatus.NEEDS_REVIEW -> UiTones.WARN
            PlaylistDraftStatus.UNMATCHED -> UiTones.ERROR
            PlaylistDraftStatus.PENDING -> accent
            PlaylistDraftStatus.EXCLUDED -> neutral
        }
    }
}
