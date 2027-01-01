package code.name.monkey.retromusic.activities

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.text.InputType
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import androidx.appcompat.app.AlertDialog
import code.name.monkey.appthemehelper.util.ToolbarContentTintHelper
import code.name.monkey.retromusic.activities.base.AbsThemeActivity
import code.name.monkey.retromusic.extensions.retintPrimaryToAccent
import code.name.monkey.retromusic.extensions.uiPalette
import code.name.monkey.retromusic.extensions.withAlphaF
import code.name.monkey.retromusic.extensions.hapticConfirm
import code.name.monkey.retromusic.extensions.shakeNo
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import code.name.monkey.retromusic.R
import code.name.monkey.retromusic.adapter.playlist.PlaylistDraftTrackAdapter
import code.name.monkey.retromusic.databinding.ActivityPlaylistDraftImportBinding
import code.name.monkey.retromusic.db.PlaylistEntity
import code.name.monkey.retromusic.db.toSongEntity
import code.name.monkey.retromusic.extensions.applyHeroGradient
import android.view.View
import code.name.monkey.retromusic.extensions.roundedBg
import code.name.monkey.retromusic.extensions.dpToPx
import code.name.monkey.retromusic.extensions.applyTileSurface
import code.name.monkey.retromusic.extensions.pulseOnce
import code.name.monkey.retromusic.extensions.HeroScrollChoreographer
import code.name.monkey.retromusic.extensions.springCascadeIn
import code.name.monkey.retromusic.extensions.installUi2ItemAnimator
import code.name.monkey.retromusic.extensions.fadeSlideIn
import code.name.monkey.retromusic.extensions.installPressSpring
import code.name.monkey.retromusic.extensions.launchYouTubeDownload
import code.name.monkey.retromusic.extensions.popIn
import code.name.monkey.retromusic.extensions.showToast
import code.name.monkey.retromusic.helper.MusicPlayerRemote
import code.name.monkey.retromusic.model.Song
import code.name.monkey.retromusic.repository.Repository
import code.name.monkey.retromusic.service.djia.PlaylistDraftLibraryAdapter
import code.name.monkey.retromusic.service.djia.PlaylistDraftMatcher
import code.name.monkey.retromusic.service.djia.PlaylistDraftSongCandidate
import code.name.monkey.retromusic.service.staging.PlaylistDraft
import code.name.monkey.retromusic.service.staging.PlaylistDraftImportPolicy
import code.name.monkey.retromusic.service.staging.PlaylistDraftParser
import code.name.monkey.retromusic.service.staging.PlaylistDraftStatus
import code.name.monkey.retromusic.service.staging.PlaylistDraftTrack
import code.name.monkey.retromusic.service.vault.isVaultContent
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.android.ext.android.inject

class PlaylistDraftImportActivity : AbsThemeActivity() {
    private lateinit var binding: ActivityPlaylistDraftImportBinding
    private val repository by inject<Repository>()

    private var draft = PlaylistDraft(name = "")
    private var baseline = draft
    private var librarySongs: List<Song> = emptyList()
    private var candidates: List<PlaylistDraftSongCandidate> = emptyList()
    private var libraryLoaded = false

    private val adapter = PlaylistDraftTrackAdapter(
        onEdit = ::editTrack,
        onMatch = ::showCandidatePicker,
        onExcluded = ::setExcluded
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityPlaylistDraftImportBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        ToolbarContentTintHelper.colorBackButton(binding.toolbar)
        binding.toolbar.setNavigationOnClickListener { onBackPressedDispatcher.onBackPressed() }
        binding.draftList.layoutManager = LinearLayoutManager(this)
        binding.draftList.adapter = adapter

        draft = PlaylistDraft(name = getString(R.string.playlist_draft_default_name))
        baseline = draft
        binding.playlistName.setText(draft.name)
        binding.btnParse.setOnClickListener { parseDraft() }
        binding.btnMatch.setOnClickListener { matchDraft() }
        binding.btnAddTrack.setOnClickListener { showAddTrackDialog() }
        binding.btnConfirm.setOnClickListener { confirmImport() }
        findViewById<Button>(R.id.btnTransferTuneMyMusic).setOnClickListener {
            openExternal(TUNE_MY_MUSIC_URL)
        }
        findViewById<Button>(R.id.btnTransferSoundiiz).setOnClickListener {
            openExternal(SOUNDIIZ_URL)
        }
        findViewById<Button>(R.id.btnTransferYouTubePoc).setOnClickListener {
            val source = binding.playlistInput.text?.toString().orEmpty().trim()
            if (!launchYouTubeDownload(source)) {
                showToast(R.string.transfer_youtube_unavailable)
            }
        }
        setupUiPolish()
        updateView()
    }

    /**
     * Rediseño UI Parte 2: cabecera plana tintada con el acento (sin degradados), tarjetas
     * planas, colores del tema Retro en lugar del primario Material, entrada escalonada.
     */
    private fun setupUiPolish() {
        val p = uiPalette()
        binding.playlistHero.applyHeroGradient(24)
        binding.planACard.applyTileSurface(22)
        binding.statusCard.applyTileSurface(22)
        binding.planBCard.applyTileSurface(22)
        binding.root.retintPrimaryToAccent()
        binding.playlistHeroIcon.background = roundedBg(p.accent, dpToPx(22).toFloat())
        binding.playlistHeroIcon.setColorFilter(p.onAccent)
        binding.matchingEq.setColors(p.accent.withAlphaF(0.55f), p.accent)
        binding.playlistHeroIcon.popIn(80L)
        // Cabecera con coreografía de scroll (parallax + título en la toolbar) y entrada en
        // cascada con resortes M3 de todo el contenido.
        HeroScrollChoreographer(binding.playlistHero, binding.toolbar, getString(R.string.playlist_draft_title))
            .attach(binding.draftScroll)
        binding.draftContent.springCascadeIn(stepMs = 50L)
        binding.draftList.installUi2ItemAnimator()
        listOf(
            binding.btnParse,
            binding.btnMatch,
            binding.btnAddTrack,
            binding.btnConfirm,
            findViewById<Button>(R.id.btnTransferTuneMyMusic),
            findViewById<Button>(R.id.btnTransferSoundiiz),
            findViewById<Button>(R.id.btnTransferYouTubePoc)
        ).forEach { it.installPressSpring() }
    }

    private fun parseDraft() {
        val name = binding.playlistName.text.toString().trim()
            .ifBlank { getString(R.string.playlist_draft_default_name) }
        val input = binding.playlistInput.text.toString()
        lifecycleScope.launch {
            val parsed = withContext(Dispatchers.IO) { PlaylistDraftParser.parse(input, name) }
            draft = parsed
            baseline = parsed
            binding.playlistName.setText(parsed.name)
            updateView()
        }
    }

    private fun matchDraft() {
        if (draft.tracks.isEmpty()) {
            showToast(R.string.playlist_draft_empty)
            binding.playlistInput.shakeNo()
            return
        }
        binding.draftStatus.text = getString(R.string.playlist_draft_matching)
        setMatching(true)
        lifecycleScope.launch {
            try {
                ensureLibrary()
                draft = withContext(Dispatchers.IO) {
                    PlaylistDraftMatcher.match(draft, candidates)
                }
                setMatching(false)
                updateView()
                binding.statusCard.pulseOnce(1.02f)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                setMatching(false)
                showToast(R.string.playlist_draft_load_error)
                binding.statusCard.shakeNo()
                updateView()
            }
        }
    }

    private suspend fun ensureLibrary() {
        if (libraryLoaded) return
        val songs = withContext(Dispatchers.IO) { repository.allSongs() }
        librarySongs = songs.filterNot { it.isVaultContent(applicationContext) }
        candidates = withContext(Dispatchers.IO) {
            PlaylistDraftLibraryAdapter.fromSongs(librarySongs)
        }
        libraryLoaded = true
    }

    private fun updateView() {
        adapter.tracks = draft.tracks
        val matched = draft.tracks.count { it.status == PlaylistDraftStatus.MATCHED }
        val review = draft.tracks.count { it.status == PlaylistDraftStatus.NEEDS_REVIEW }
        val unmatched = draft.tracks.count { it.status == PlaylistDraftStatus.UNMATCHED }
        val excluded = draft.tracks.count { it.status == PlaylistDraftStatus.EXCLUDED }
        val summary = if (draft.tracks.isEmpty() && draft.errors.isEmpty()) {
            getString(R.string.playlist_draft_empty)
        } else {
            getString(R.string.playlist_draft_summary, matched, review, unmatched, excluded)
        }
        binding.draftStatus.text = buildString {
            append(summary)
            draft.errors.forEach { error ->
                append('\n')
                append(error)
            }
        }
        val changes = baseline.diff(draft)
        binding.draftDiff.text = if (changes.isEmpty()) {
            getString(R.string.playlist_draft_diff_none)
        } else {
            buildString {
                append(getString(R.string.playlist_draft_diff_count, changes.size))
                changes.take(3).forEach { change ->
                    append('\n')
                    append(
                        getString(
                            R.string.playlist_draft_diff_entry,
                            change.position,
                            change.before?.title ?: "—",
                            change.after?.title ?: "—"
                        )
                    )
                }
                if (changes.size > 3) append("\n…")
            }
        }
        binding.btnConfirm.isEnabled = matchedTracks().isNotEmpty()
        binding.btnConfirm.alpha = if (binding.btnConfirm.isEnabled) 1f else 0.5f
        bindStack(matched, review, unmatched, excluded)
    }

    /** Barra apilada con el reparto de estados del borrador (mismos colores que las filas). */
    private fun bindStack(matched: Int, review: Int, unmatched: Int, excluded: Int) {
        val pending = draft.tracks.count { it.status == PlaylistDraftStatus.PENDING }
        val total = matched + review + unmatched + excluded + pending
        binding.draftStack.visibility = if (total == 0) View.GONE else View.VISIBLE
        if (total == 0) return
        val p = uiPalette()
        val order = listOf(
            PlaylistDraftStatus.MATCHED to matched,
            PlaylistDraftStatus.NEEDS_REVIEW to review,
            PlaylistDraftStatus.UNMATCHED to unmatched,
            PlaylistDraftStatus.PENDING to pending,
            PlaylistDraftStatus.EXCLUDED to excluded
        )
        binding.draftStack.setSegments(
            order.map { it.second }.toIntArray(),
            order.map { PlaylistDraftTrackAdapter.statusColor(it.first, p.accent, p.textSecondary.withAlphaF(0.5f)) }.toIntArray()
        )
    }

    private fun setMatching(matching: Boolean) {
        binding.matchingEq.visibility = if (matching) View.VISIBLE else View.GONE
        binding.matchingEq.setActive(matching)
        binding.btnMatch.isEnabled = !matching
        binding.btnParse.isEnabled = !matching
    }

    private fun setExcluded(track: PlaylistDraftTrack, excluded: Boolean) {
        draft = draft.setExcluded(track.position, excluded)
        updateView()
    }

    private fun editTrack(track: PlaylistDraftTrack) {
        val container = trackFields(track.title, track.artist)
        val dialog = MaterialAlertDialogBuilder(this)
            .setTitle(R.string.playlist_draft_edit_title)
            .setView(container)
            .setPositiveButton(android.R.string.ok, null)
            .setNegativeButton(R.string.playlist_draft_remove) { _, _ ->
                draft = draft.removeTrack(track.position)
                updateView()
            }
            .setNeutralButton(R.string.action_cancel, null)
            .show()
        val titleInput = container.getChildAt(0) as EditText
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val title = titleInput.text.toString().trim()
            if (title.isBlank()) {
                titleInput.error = getString(R.string.playlist_draft_required)
                return@setOnClickListener
            }
            val artistInput = container.getChildAt(1) as EditText
            draft = draft.editTrack(track.position) { current ->
                current.copy(title = title, artist = artistInput.text.toString().trim())
            }
            updateView()
            dialog.dismiss()
        }
    }

    private fun showAddTrackDialog() {
        val container = trackFields("", "")
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.playlist_draft_add_track)
            .setView(container)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                val titleInput = container.getChildAt(0) as EditText
                val artistInput = container.getChildAt(1) as EditText
                val title = titleInput.text.toString().trim()
                if (title.isBlank()) {
                    showToast(R.string.playlist_draft_required)
                } else {
                    draft = draft.addTrack(
                        PlaylistDraftTrack(
                            position = 0,
                            title = title,
                            artist = artistInput.text.toString().trim()
                        )
                    )
                    updateView()
                }
            }
            .setNegativeButton(R.string.action_cancel, null)
            .show()
    }

    private fun trackFields(title: String, artist: String): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val padding = (16 * resources.displayMetrics.density).toInt()
            setPadding(padding, padding, padding, 0)
            addView(EditText(this@PlaylistDraftImportActivity).apply {
                hint = this@PlaylistDraftImportActivity.getString(R.string.playlist_draft_title_hint)
                inputType = InputType.TYPE_CLASS_TEXT
                setText(title)
            })
            addView(EditText(this@PlaylistDraftImportActivity).apply {
                hint = this@PlaylistDraftImportActivity.getString(R.string.playlist_draft_artist_hint)
                inputType = InputType.TYPE_CLASS_TEXT
                setText(artist)
            })
        }
    }

    private fun showCandidatePicker(track: PlaylistDraftTrack) {
        lifecycleScope.launch {
            try {
                ensureLibrary()
                if (candidates.isEmpty()) {
                    showToast(R.string.playlist_draft_no_candidates)
                    return@launch
                }
                val ranked = candidates.map { candidate ->
                    candidate to PlaylistDraftMatcher.score(track, candidate)
                }.sortedByDescending { it.second }
                val labels = ranked.map { (candidate, score) ->
                    getString(
                        R.string.playlist_draft_match_item,
                        candidate.title,
                        candidate.artist,
                        score.toInt()
                    )
                }.toTypedArray()
                MaterialAlertDialogBuilder(this@PlaylistDraftImportActivity)
                    .setTitle(R.string.playlist_draft_choose_match_title)
                    .setItems(labels) { _, which ->
                        val (candidate, score) = ranked[which]
                        draft = draft.matchTrack(track.position, candidate.songId, score)
                        updateView()
                    }
                    .setNegativeButton(R.string.action_cancel, null)
                    .show()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                showToast(R.string.playlist_draft_load_error)
            }
        }
    }

    private fun matchedTracks(): List<PlaylistDraftTrack> = draft.tracks.filter {
        it.status == PlaylistDraftStatus.MATCHED && it.matchedSongId != null
    }

    private fun confirmImport() {
        val selected = matchedTracks()
        if (selected.isEmpty()) {
            showToast(R.string.playlist_draft_no_matches)
            return
        }
        val name = binding.playlistName.text.toString().trim()
            .ifBlank { getString(R.string.playlist_draft_default_name) }
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.playlist_draft_confirm_title)
            .setMessage(getString(R.string.playlist_draft_confirm_message, name, selected.size))
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(R.string.playlist_draft_confirm) { _, _ ->
                savePlaylist(name, selected)
            }
            .show()
    }

    private fun openExternal(url: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (_: ActivityNotFoundException) {
            showToast(R.string.transfer_external_error)
        }
    }

    private fun savePlaylist(name: String, selected: List<PlaylistDraftTrack>) {
        lifecycleScope.launch {
            try {
                val songs = withContext(Dispatchers.IO) {
                    PlaylistDraftImportPolicy.resolveSongs(
                        selected = selected,
                        librarySongs = librarySongs,
                        isVault = { it.isVaultContent(applicationContext) }
                    )
                }
                if (songs == null) {
                    showToast(R.string.playlist_draft_no_matches)
                    return@launch
                }
                val playlistId = withContext(Dispatchers.IO) {
                    val existing = repository.checkPlaylistExists(name)
                    if (existing.isEmpty()) {
                        repository.createPlaylist(PlaylistEntity(playlistName = name))
                    } else {
                        existing.first().playListId
                    }
                }
                withContext(Dispatchers.IO) {
                    repository.insertSongs(songs.map { it.toSongEntity(playlistId) })
                }
                baseline = draft
                showToast(getString(R.string.playlist_draft_saved, name))
                if (binding.cbPlayAfterSave.isChecked && songs.isNotEmpty()) {
                    MusicPlayerRemote.openQueue(songs, 0, true)
                }
                finish()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                showToast(R.string.playlist_draft_write_error)
            }
        }
    }

    private companion object {
        const val TUNE_MY_MUSIC_URL = "https://www.tunemymusic.com/"
        const val SOUNDIIZ_URL = "https://soundiiz.com/"
    }
}
