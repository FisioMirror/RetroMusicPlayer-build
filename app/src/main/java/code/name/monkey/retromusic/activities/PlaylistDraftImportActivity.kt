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
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import code.name.monkey.retromusic.R
import code.name.monkey.retromusic.adapter.playlist.PlaylistDraftTrackAdapter
import code.name.monkey.retromusic.databinding.ActivityPlaylistDraftImportBinding
import code.name.monkey.retromusic.db.PlaylistEntity
import code.name.monkey.retromusic.db.toSongEntity
import code.name.monkey.retromusic.extensions.applyHeroGradient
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

class PlaylistDraftImportActivity : AppCompatActivity() {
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

    /** Rediseño UI/UX: cabecera con gradiente del tema, entrada escalonada y press spring. */
    private fun setupUiPolish() {
        binding.playlistHero.applyHeroGradient(24)
        binding.playlistHeroIcon.popIn(80L)
        listOf(binding.planACard, binding.statusCard, binding.planBCard)
            .forEachIndexed { index, card ->
                card.fadeSlideIn(110L + index * 60L, 14f)
            }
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
            return
        }
        binding.draftStatus.text = getString(R.string.playlist_draft_matching)
        lifecycleScope.launch {
            try {
                ensureLibrary()
                draft = withContext(Dispatchers.IO) {
                    PlaylistDraftMatcher.match(draft, candidates)
                }
                updateView()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                showToast(R.string.playlist_draft_load_error)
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
