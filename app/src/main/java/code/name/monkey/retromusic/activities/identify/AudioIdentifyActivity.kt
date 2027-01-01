/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.activities.identify

import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.webkit.MimeTypeMap
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.RecyclerView
import code.name.monkey.retromusic.R
import code.name.monkey.retromusic.activities.tageditor.AbsTagEditorActivity
import code.name.monkey.retromusic.activities.tageditor.SongTagEditorActivity
import code.name.monkey.retromusic.activities.tagflow.ArtistMismatchActivity
import code.name.monkey.retromusic.activities.tagflow.TagAutomationActivity
import code.name.monkey.retromusic.databinding.ActivityAudioIdentifyBinding
import code.name.monkey.retromusic.extensions.applyDjOutlined
import code.name.monkey.retromusic.extensions.applyDjTonal
import code.name.monkey.retromusic.extensions.applyHeroSurface
import code.name.monkey.retromusic.extensions.applyIconBadge
import code.name.monkey.retromusic.extensions.applyInsetPanel
import code.name.monkey.retromusic.extensions.applySectionCard
import code.name.monkey.retromusic.extensions.applyTileSurface
import code.name.monkey.retromusic.extensions.colorButtons
import code.name.monkey.retromusic.extensions.dpToPx
import code.name.monkey.retromusic.extensions.fadeSlideIn
import code.name.monkey.retromusic.extensions.installPressSpring
import code.name.monkey.retromusic.extensions.installUi2ItemAnimator
import code.name.monkey.retromusic.extensions.popIn
import code.name.monkey.retromusic.extensions.retintPrimaryToAccent
import code.name.monkey.retromusic.extensions.roundedBg
import code.name.monkey.retromusic.extensions.setVisibleAnimated
import code.name.monkey.retromusic.extensions.showToast
import code.name.monkey.retromusic.extensions.uiPalette
import code.name.monkey.retromusic.model.Song
import code.name.monkey.retromusic.network.CoverArtService
import code.name.monkey.retromusic.network.OnlineTrackCandidate
import code.name.monkey.retromusic.repository.IdentifyRepository
import code.name.monkey.retromusic.repository.IdentifyResult
import code.name.monkey.retromusic.repository.PendingTagItem
import code.name.monkey.retromusic.repository.PendingTagQueueRepository
import code.name.monkey.retromusic.repository.PendingTagReviewCandidate
import code.name.monkey.retromusic.repository.PendingTagRetryMatch
import code.name.monkey.retromusic.repository.PendingTagRetryPolicy
import code.name.monkey.retromusic.repository.SongRepository
import code.name.monkey.retromusic.service.djia.DjAssistantContextStore
import code.name.monkey.retromusic.service.djia.DjSurface
import code.name.monkey.retromusic.service.tagflow.PreviewPlayer
import code.name.monkey.retromusic.service.vault.VaultCryptoStore
import code.name.monkey.retromusic.service.vault.VaultSong
import code.name.monkey.retromusic.service.vault.isVaultContent
import code.name.monkey.retromusic.service.tagflow.pickPreview
import code.name.monkey.retromusic.util.IdentifyKeyProvider
import code.name.monkey.retromusic.util.PreferenceUtil
import com.bumptech.glide.Glide
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.android.ext.android.inject
import java.io.File

/**
 * C1/C5 — Identificación global y recuperación de archivos con metadatos incompletos.
 * No modifica etiquetas automáticamente: toda coincidencia puede revisarse en el editor.
 */
class AudioIdentifyActivity : AppCompatActivity() {

    private lateinit var binding: ActivityAudioIdentifyBinding
    private val identifyRepository by inject<IdentifyRepository>()
    private val identifyKeys by inject<IdentifyKeyProvider>()
    private val songRepository by inject<SongRepository>()
    private val covers by inject<CoverArtService>()
    private val pendingTags by inject<PendingTagQueueRepository>()
    private val adapter = IdentifyResultAdapter(
        onOpen = { result -> result.songId?.let { openTagEditor(it) } },
        onPreview = { result ->
            if (result.songId != null && VaultSong.isVaultId(result.songId)) {
                showToast(R.string.tag_editor_vault_blocked, Toast.LENGTH_LONG)
            } else {
                previewTrack(result.title, result.artist)
            }
        },
        onDismiss = { result -> confirmRemovePending(result) },
        onRetry = { result -> result.songId?.let(::retryPending) }
    )
    private var scanJob: Job? = null

    /** Texto de estado con la ranura oculta mientras esté vacío. */
    private var statusText: CharSequence?
        get() = binding.tvStatus.text
        set(value) {
            binding.tvStatus.text = value
            binding.tvStatus.setVisibleAnimated(!value.isNullOrBlank())
        }

    private val selectAudio = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) identifyUri(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityAudioIdentifyBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        setupUiPolish()

        binding.results.adapter = adapter
        binding.btnSelectFile.setOnClickListener {
            selectAudio.launch(arrayOf("audio/*"))
        }
        binding.btnScanMissing.setOnClickListener { startMissingMetadataScan() }
        binding.btnScanArtists.setOnClickListener {
            startActivity(ArtistMismatchActivity.newIntent(this))
        }
        binding.btnTagAutomation.setOnClickListener {
            startActivity(Intent(this, TagAutomationActivity::class.java))
        }
        binding.btnPendingTags.setOnClickListener { showPendingQueue() }
        binding.btnCancelScan.setOnClickListener {
            scanJob?.cancel()
            binding.btnCancelScan.isEnabled = false
            binding.btnScanMissing.isEnabled = true
            statusText = getString(R.string.identify_cancelled)
        }
        binding.toolbar.setNavigationOnClickListener { finish() }
        updateStatus()
        updatePendingButton()
        if (savedInstanceState == null && intent.getBooleanExtra(EXTRA_SCAN_MISSING, false)) {
            binding.btnScanMissing.post { startMissingMetadataScan() }
        }
    }

    /**
     * Pase UI/UX 6: cabecera plana con acento de Retro, panel de acciones con botones
     * táctiles y estado en una ranura sobria. Todo el movimiento respeta "reducir movimiento".
     */
    private fun setupUiPolish() {
        val p = uiPalette()
        binding.identifyHero.applyHeroSurface(24)
        binding.identifyActionsCard.applySectionCard(20, 0.04f)
        binding.identifyHeroIcon.applyIconBadge(0.18f, 14, filled = true)
        binding.tvStatus.applyInsetPanel(14)
        binding.root.retintPrimaryToAccent()
        binding.results.installUi2ItemAnimator()
        listOf(
            binding.btnSelectFile,
            binding.btnScanMissing,
            binding.btnScanArtists,
            binding.btnTagAutomation,
            binding.btnPendingTags,
            binding.btnCancelScan
        ).forEach { it.installPressSpring() }
        binding.identifyHeroIcon.popIn(80L)
        listOf(
            binding.identifyHero,
            binding.identifyActionsCard
        ).forEachIndexed { index, view ->
            view.fadeSlideIn(60L + index * 55L, 14f)
        }
        binding.tvStatus.setTextColor(p.textPrimary)
    }

    override fun onResume() {
        super.onResume()
        DjAssistantContextStore.update {
            it.copy(
                surface = DjSurface.IDENTIFY,
                audioUploadAuthorized = identifyKeys.canUploadAudioForIdentification(),
                networkMetadataAuthorized = PreferenceUtil.networkMetadataEnabled
            )
        }
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean =
        if (item.itemId == android.R.id.home) {
            finish()
            true
        } else {
            super.onOptionsItemSelected(item)
        }

    private fun identifyUri(uri: Uri) {
        if (!PreferenceUtil.networkMetadataEnabled) {
            showToast(R.string.network_metadata_disabled, Toast.LENGTH_LONG)
            return
        }
        lifecycleScope.launch {
            val file = withContext(Dispatchers.IO) { copyToCache(uri) }
            if (file == null) {
                showToast(R.string.identify_file_error, Toast.LENGTH_LONG)
                return@launch
            }
            statusText = getString(R.string.identify_working)
            val result = identifyRepository.identify(file)
            file.delete()
            renderFileResult(result)
        }
    }

    private fun copyToCache(uri: Uri): File? {
        return try {
            val extension = contentResolver.getType(uri)
                ?.let { MimeTypeMap.getSingleton().getExtensionFromMimeType(it) }
                ?.takeIf(String::isNotBlank)
            val suffix = extension?.let { ".$it" }.orEmpty().ifEmpty { ".audio" }
            val name = "identify-${System.currentTimeMillis()}$suffix"
            val target = File(cacheDir, name)
            contentResolver.openInputStream(uri)?.use { input ->
                target.outputStream().use { output -> input.copyTo(output) }
            } ?: return null
            target
        } catch (_: Exception) {
            null
        }
    }

    private fun renderFileResult(result: IdentifyResult) {
        if (!result.ok || result.track == null) {
            adapter.submit(
                listOf(
                    IdentifyListItem(
                        songId = null,
                        title = getString(R.string.identify_no_match),
                        detail = result.error ?: getString(R.string.identify_no_match),
                        artist = null,
                        matched = false
                    )
                )
            )
            statusText = result.error ?: getString(R.string.identify_no_match)
        } else {
            val track = result.track
            adapter.submit(
                listOf(
                    IdentifyListItem(
                        songId = null,
                        title = "${track.title ?: "?"} — ${track.artist ?: "?"}",
                        detail = getString(
                            R.string.identify_match_line,
                            track.album ?: "?",
                            track.genre ?: "?",
                            track.score.toInt()
                        ) + " · ${track.source}",
                        artist = track.artist,
                        matched = true,
                        coverUrl = track.coverUrl
                    )
                )
            )
            statusText = getString(R.string.identify_result_ready)
        }
    }

    private fun startMissingMetadataScan() {
        if (!PreferenceUtil.networkMetadataEnabled) {
            statusText = getString(R.string.network_metadata_disabled)
            return
        }
        adapter.submit(emptyList())
        binding.btnCancelScan.isEnabled = true
        binding.btnScanMissing.isEnabled = false
        scanJob = lifecycleScope.launch(Dispatchers.IO) {
            val candidates = songRepository.songs()
                .filter(::isMissingMetadata)
                .filterNot { song ->
                    song.isVaultContent() || VaultCryptoStore.isVaultPath(
                        this@AudioIdentifyActivity,
                        song.data
                    )
                }
                .take(MAX_SCAN_SONGS)
            if (candidates.isEmpty()) {
                withContext(Dispatchers.Main) {
                    binding.btnCancelScan.isEnabled = false
                    binding.btnScanMissing.isEnabled = true
                    statusText = getString(R.string.identify_no_matches_scan)
                }
                return@launch
            }

            var matched = 0
            var unmatched = 0
            val items = mutableListOf<IdentifyListItem>()
            candidates.forEachIndexed { index, song ->
                if (!isActive) return@forEachIndexed
                withContext(Dispatchers.Main) {
                    statusText = getString(
                        R.string.identify_scan_progress,
                        index + 1,
                        candidates.size
                    )
                }
                val result = try {
                    identifyRepository.identify(File(song.data))
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    null
                }
                val track = result?.track
                if (result?.ok == true && track != null) {
                    matched++
                    pendingTags.remove(song.id)
                    items += IdentifyListItem(
                        songId = song.id,
                        title = "${track.title ?: "?"} — ${track.artist ?: "?"}",
                        detail = getString(
                            R.string.identify_match_line,
                            track.album ?: "?",
                            track.genre ?: "?",
                            track.score.toInt()
                        ) + " · ${track.source}",
                        artist = track.artist,
                        matched = true,
                        coverUrl = track.coverUrl
                    )
                } else {
                    unmatched++
                    val error = result?.error ?: getString(R.string.identify_no_match)
                    pendingTags.enqueue(PendingTagItem.from(song, error))
                    items += IdentifyListItem(
                        songId = song.id,
                        title = song.title,
                        detail = error,
                        artist = song.artistName,
                        matched = false,
                        pending = true
                    )
                }
                withContext(Dispatchers.Main) { adapter.submit(items.toList()) }
            }
            withContext(Dispatchers.Main) {
                binding.btnCancelScan.isEnabled = false
                binding.btnScanMissing.isEnabled = true
                statusText = if (isActive) {
                    getString(R.string.identify_scan_done, matched, unmatched)
                } else {
                    getString(R.string.identify_cancelled)
                }
                updatePendingButton()
            }
        }
    }

    private fun isMissingMetadata(song: Song): Boolean {
        fun incomplete(value: String) =
            value.isBlank() ||
                value.trim().equals("unknown", ignoreCase = true) ||
                value.trim().equals("<unknown>", ignoreCase = true)
        return incomplete(song.title) ||
            incomplete(song.artistName) ||
            incomplete(song.albumName)
    }

    private fun openTagEditor(
        songId: Long,
        suggestedTitle: String? = null,
        suggestedArtist: String? = null,
        suggestedAlbum: String? = null,
        suggestedGenre: String? = null,
        suggestedYear: Int? = null
    ) {
        if (VaultSong.isVaultId(songId)) {
            showToast(R.string.tag_editor_vault_blocked, Toast.LENGTH_LONG)
            return
        }
        val intent = Intent(this, SongTagEditorActivity::class.java).putExtra(
            AbsTagEditorActivity.EXTRA_ID,
            songId
        )
        suggestedTitle?.let { intent.putExtra("extra_suggested_title", it) }
        suggestedArtist?.let { intent.putExtra("extra_suggested_artist", it) }
        suggestedAlbum?.let { intent.putExtra("extra_suggested_album", it) }
        suggestedGenre?.let { intent.putExtra("extra_suggested_genre", it) }
        suggestedYear?.let { intent.putExtra("extra_suggested_year", it) }
        startActivity(intent)
    }

    /**
     * A9 — Previsualiza (30 s) el primer preview de Deezer/iTunes para este título/artista,
     * para confirmar una coincidencia. No descarga nada persistente ni interrumpe la
     * reproducción principal (el preview se superpone).
     */
    private fun previewTrack(title: String?, artist: String?) {
        if (title.isNullOrBlank() && artist.isNullOrBlank()) return
        val t = title ?: ""
        val a = artist ?: ""
        lifecycleScope.launch {
            val url = withContext(Dispatchers.IO) {
                pickPreview(covers.searchTrackCandidates(t, a))
            }
            withContext(Dispatchers.Main) {
                if (url.isNullOrBlank()) {
                    showToast(R.string.audio_preview_none_available, Toast.LENGTH_LONG)
                } else {
                    PreviewPlayer.play(
                        this@AudioIdentifyActivity,
                        url,
                        onStarted = { runOnUiThread { showToast(R.string.audio_preview_playing, Toast.LENGTH_SHORT) } },
                        onError = { err ->
                            runOnUiThread {
                                showToast(
                                    getString(
                                        R.string.audio_preview_error,
                                        err ?: getString(R.string.audio_preview_error_unknown)
                                    ),
                                    Toast.LENGTH_LONG
                                )
                            }
                        }
                    )
                }
            }
        }
    }

    /** Muestra la cola persistente; tocar una fila abre el editor y mantener presionada permite quitarla. */
    private fun showPendingQueue() {
        lifecycleScope.launch {
            try {
                val items = withContext(Dispatchers.IO) { pendingTags.snapshot() }
                if (items.isEmpty()) {
                    adapter.submit(emptyList())
                    statusText = getString(R.string.identify_pending_empty)
                } else {
                    adapter.submit(
                        items.map { item ->
                            IdentifyListItem(
                                songId = item.songId,
                                title = item.title,
                                detail = if (item.awaitingReview) {
                                    getString(
                                        R.string.identify_pending_review_ready,
                                        item.reviewCandidate?.title ?: item.title
                                    )
                                } else {
                                    getString(
                                        R.string.identify_pending_detail,
                                        item.lastError ?: getString(R.string.identify_no_match)
                                    )
                                },
                                artist = item.artist,
                                matched = false,
                                pending = true,
                                awaitingReview = item.awaitingReview,
                                reviewCandidate = item.reviewCandidate
                            )
                        }
                    )
                    statusText = getString(R.string.identify_pending_count, items.size)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                statusText = getString(R.string.identify_pending_error)
            }
        }
    }

    private fun retryPending(songId: Long) {
        if (VaultSong.isVaultId(songId)) {
            showToast(R.string.tag_editor_vault_blocked, Toast.LENGTH_LONG)
            return
        }
        lifecycleScope.launch {
            try {
                val pending = withContext(Dispatchers.IO) {
                    pendingTags.snapshot().firstOrNull { it.songId == songId }
                }
                if (pending == null) {
                    showToast(R.string.identify_pending_removed, Toast.LENGTH_SHORT)
                    showPendingQueue()
                    return@launch
                }
                if (VaultCryptoStore.isVaultPath(this@AudioIdentifyActivity, pending.path)) {
                    showToast(R.string.tag_editor_vault_blocked, Toast.LENGTH_LONG)
                    return@launch
                }
                val storedCandidate = pending.reviewCandidate
                if (pending.awaitingReview && storedCandidate != null) {
                    showRetryCandidates(
                        pending,
                        listOf(storedCandidate.toRetryMatch(pending.durationSeconds))
                    )
                    return@launch
                }
                if (!PreferenceUtil.networkMetadataEnabled) {
                    showToast(R.string.network_metadata_disabled, Toast.LENGTH_LONG)
                    return@launch
                }
                val remainingMs = pending.nextAttemptAt - System.currentTimeMillis()
                if (remainingMs > 0L) {
                    showToast(
                        getString(
                            R.string.identify_pending_retry_wait,
                            (remainingMs + 999L) / 1000L
                        ),
                        Toast.LENGTH_LONG
                    )
                    return@launch
                }
                statusText = getString(
                    R.string.identify_pending_retrying,
                    pending.title
                )
                val matches = withContext(Dispatchers.IO) {
                    val candidates = covers.searchTrackCandidates(pending.title, pending.artist)
                    PendingTagRetryPolicy.rank(
                        title = pending.title,
                        artist = pending.artist,
                        localDurationSeconds = pending.durationSeconds,
                        candidates = candidates
                    )
                }
                if (matches.isEmpty()) {
                    withContext(Dispatchers.IO) {
                        pendingTags.recordFailure(
                            songId,
                            getString(R.string.identify_pending_retry_no_match)
                        )
                    }
                    showPendingQueue()
                    showToast(R.string.identify_pending_retry_no_match, Toast.LENGTH_LONG)
                    return@launch
                }
                withContext(Dispatchers.IO) { pendingTags.resetBackoff(songId) }
                showRetryCandidates(pending, matches)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                withContext(Dispatchers.IO) {
                    pendingTags.recordFailure(
                        songId,
                        getString(R.string.identify_pending_retry_error)
                    )
                }
                showPendingQueue()
                showToast(R.string.identify_pending_retry_error, Toast.LENGTH_LONG)
            }
        }
    }

    private fun PendingTagReviewCandidate.toRetryMatch(
        durationSeconds: Int?
    ): PendingTagRetryMatch = PendingTagRetryMatch(
        candidate = OnlineTrackCandidate(
            title = title,
            artist = artist,
            album = album,
            year = year,
            genre = genre,
            durationSeconds = durationSeconds,
            coverUrl = null,
            source = source
        ),
        score = score
    )

    private fun showRetryCandidates(
        pending: PendingTagItem,
        matches: List<PendingTagRetryMatch>
    ) {
        val labels = matches.map { match ->
            val candidate = match.candidate
            getString(
                R.string.identify_pending_retry_candidate,
                candidate.title ?: pending.title,
                candidate.artist ?: pending.artist,
                match.score.toInt(),
                candidate.source
            )
        }.toTypedArray()
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.identify_pending_retry_candidates)
            .setMessage(R.string.identify_pending_retry_review)
            .setItems(labels) { _, index ->
                val candidate = matches[index].candidate
                openTagEditor(
                    pending.songId,
                    candidate.title,
                    candidate.artist,
                    candidate.album,
                    candidate.genre,
                    candidate.year
                )
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
            .colorButtons()
    }

    private fun confirmRemovePending(item: IdentifyListItem) {
        val songId = item.songId ?: return
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.identify_pending_remove_title)
            .setMessage(getString(R.string.identify_pending_remove_confirm, item.title))
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                lifecycleScope.launch {
                    withContext(Dispatchers.IO) { pendingTags.remove(songId) }
                    showToast(R.string.identify_pending_removed, Toast.LENGTH_SHORT)
                    showPendingQueue()
                    updatePendingButton()
                }
            }
            .show()
            .colorButtons()
    }

    private fun updatePendingButton() {
        lifecycleScope.launch {
            val count = withContext(Dispatchers.IO) { pendingTags.count() }
            DjAssistantContextStore.update { it.copy(pendingTags = count) }
            binding.btnPendingTags.text = getString(R.string.identify_pending_count, count)
        }
    }

    private fun updateStatus() {
        if (!identifyKeys.hasIdentificationConfiguration()) {
            statusText = getString(R.string.identify_not_configured)
        }
    }

    override fun onDestroy() {
        scanJob?.cancel()
        PreviewPlayer.stop()
        DjAssistantContextStore.update {
            it.copy(
                surface = DjSurface.HOME,
                audioUploadAuthorized = false,
                networkMetadataAuthorized = PreferenceUtil.networkMetadataEnabled
            )
        }
        super.onDestroy()
    }

    companion object {
        const val EXTRA_SCAN_MISSING = "scan_missing_metadata"
        private const val MAX_SCAN_SONGS = 100
    }
}

private data class IdentifyListItem(
    val songId: Long?,
    val title: String,
    val detail: String,
    val artist: String?,
    val matched: Boolean,
    val pending: Boolean = false,
    val awaitingReview: Boolean = false,
    val reviewCandidate: PendingTagReviewCandidate? = null,
    val coverUrl: String? = null
)

private class IdentifyResultAdapter(
    private val onOpen: (IdentifyListItem) -> Unit,
    private val onPreview: (IdentifyListItem) -> Unit,
    private val onDismiss: (IdentifyListItem) -> Unit,
    private val onRetry: (IdentifyListItem) -> Unit
) : RecyclerView.Adapter<IdentifyResultAdapter.ViewHolder>() {

    private val items = mutableListOf<IdentifyListItem>()

    fun submit(newItems: List<IdentifyListItem>) {
        items.clear()
        items.addAll(newItems)
        notifyDataSetChanged()
    }

    override fun getItemCount(): Int = items.size

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val context = parent.context
        val view = LayoutInflater.from(context).inflate(
            R.layout.item_identify_result,
            parent,
            false
        )
        val holder = ViewHolder(view)
        (view as MaterialCardView).applyTileSurface(18)
        holder.cover.background = context.roundedBg(
            Color.TRANSPARENT,
            context.dpToPx(12).toFloat()
        )
        holder.cover.clipToOutline = true
        holder.btnPreview.applyDjTonal()
        holder.btnRetry.applyDjOutlined()
        holder.btnPreview.installPressSpring()
        holder.btnRetry.installPressSpring()
        return holder
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val item = items[position]
        holder.title.text = item.title
        holder.detail.text = item.detail
        Glide.with(holder.itemView)
            .load(item.coverUrl)
            .placeholder(R.drawable.default_album_art)
            .error(R.drawable.default_album_art)
            .into(holder.cover)
        holder.itemView.isEnabled = item.songId != null
        holder.itemView.setOnClickListener {
            if (item.songId != null) onOpen(item)
        }
        holder.itemView.setOnLongClickListener {
            if (item.pending && item.songId != null) {
                onDismiss(item)
                true
            } else {
                false
            }
        }
        holder.btnPreview.setOnClickListener { onPreview(item) }
        holder.btnRetry.visibility = if (item.pending && item.songId != null) {
            View.VISIBLE
        } else {
            View.GONE
        }
        holder.btnRetry.setOnClickListener {
            if (item.pending && item.songId != null) onRetry(item)
        }
    }

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val cover: ImageView = view.findViewById(R.id.cover)
        val title: TextView = view.findViewById(R.id.title)
        val detail: TextView = view.findViewById(R.id.detail)
        val btnPreview: MaterialButton = view.findViewById(R.id.btnPreview)
        val btnRetry: MaterialButton = view.findViewById(R.id.btnRetry)
    }
}
