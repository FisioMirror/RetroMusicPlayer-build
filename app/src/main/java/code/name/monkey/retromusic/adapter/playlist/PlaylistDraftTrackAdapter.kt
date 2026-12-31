package code.name.monkey.retromusic.adapter.playlist

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import code.name.monkey.retromusic.R
import code.name.monkey.retromusic.databinding.ItemPlaylistDraftTrackBinding
import code.name.monkey.retromusic.extensions.dpToPx
import code.name.monkey.retromusic.extensions.fadeSlideIn
import code.name.monkey.retromusic.extensions.installPressSpring
import code.name.monkey.retromusic.extensions.roundedBg
import code.name.monkey.retromusic.extensions.themeColorAttr
import code.name.monkey.retromusic.service.staging.PlaylistDraftStatus
import code.name.monkey.retromusic.service.staging.PlaylistDraftTrack
import com.google.android.material.R as MaterialR

class PlaylistDraftTrackAdapter(
    private val onEdit: (PlaylistDraftTrack) -> Unit,
    private val onMatch: (PlaylistDraftTrack) -> Unit,
    private val onExcluded: (PlaylistDraftTrack, Boolean) -> Unit
) : RecyclerView.Adapter<PlaylistDraftTrackAdapter.TrackViewHolder>() {

    var tracks: List<PlaylistDraftTrack> = emptyList()
        set(value) {
            field = value
            animatedPositions.clear()
            animatedPositions.addAll(value.indices)
            notifyDataSetChanged()
        }

    private val animatedPositions = HashSet<Int>()

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): TrackViewHolder {
        val binding = ItemPlaylistDraftTrackBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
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
            binding.trackTitle.text = track.title
            binding.trackSubtitle.text = listOf(track.artist, track.album)
                .filterNot { it.isNullOrBlank() }
                .joinToString(" • ")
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
            val (bgAttr, textAttr) = when (track.status) {
                PlaylistDraftStatus.MATCHED ->
                    MaterialR.attr.colorPrimaryContainer to MaterialR.attr.colorOnPrimaryContainer
                PlaylistDraftStatus.NEEDS_REVIEW ->
                    MaterialR.attr.colorSecondaryContainer to MaterialR.attr.colorOnSecondaryContainer
                PlaylistDraftStatus.UNMATCHED ->
                    MaterialR.attr.colorErrorContainer to MaterialR.attr.colorOnErrorContainer
                else ->
                    MaterialR.attr.colorSurfaceVariant to MaterialR.attr.colorOnSurfaceVariant
            }
            val bg = context.themeColorAttr(bgAttr, MaterialR.attr.colorSurfaceVariant)
            val fg = context.themeColorAttr(textAttr, MaterialR.attr.colorOnSurface)
            binding.trackStatus.background = context.roundedBg(bg, context.dpToPx(10).toFloat())
            binding.trackStatus.setTextColor(fg)
            binding.root.alpha = if (track.status == PlaylistDraftStatus.EXCLUDED) 0.55f else 1f

            binding.trackExcluded.setOnCheckedChangeListener(null)
            binding.trackExcluded.isChecked = track.status == PlaylistDraftStatus.EXCLUDED
            binding.trackExcluded.setOnCheckedChangeListener { _, checked ->
                onExcluded(track, checked)
            }
            binding.btnEditTrack.setOnClickListener { onEdit(track) }
            binding.btnMatchTrack.setOnClickListener { onMatch(track) }
            binding.btnEditTrack.installPressSpring()
            binding.btnMatchTrack.installPressSpring()
            if (animatedPositions.remove(position)) {
                binding.root.fadeSlideIn(
                    delayMs = position.coerceAtMost(8) * 35L,
                    fromDp = 12f,
                    duration = 300L
                )
            }
        }
    }
}
