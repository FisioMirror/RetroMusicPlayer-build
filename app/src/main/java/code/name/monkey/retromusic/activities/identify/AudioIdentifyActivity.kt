/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.activities.identify

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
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
import code.name.monkey.retromusic.databinding.ActivityAudioIdentifyBinding
import code.name.monkey.retromusic.extensions.colorButtons
import code.name.monkey.retromusic.extensions.showToast
import code.name.monkey.retromusic.model.Song
import code.name.monkey.retromusic.network.CoverArtService
import code.name.monkey.retromusic.repository.IdentifyRepository
import code.name.monkey.retromusic.repository.IdentifyResult
import code.name.monkey.retromusic.repository.SongRepository
import code.name.monkey.retromusic.service.tagflow.PreviewPlayer
import code.name.monkey.retromusic.service.tagflow.pickPreview
import code.name.monkey.retromusic.util.IdentifyKeyProvider
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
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
    private val adapter = IdentifyResultAdapter(
        onOpen = { result -> result.songId?.let { openTagEditor(it) } },
        onPreview = { result -> previewTrack(result.title, result.artist) }
    )
    private var scanJob: Job? = null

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

        binding.results.adapter = adapter
        binding.btnSelectFile.setOnClickListener {
            if (!ensureKeysConfigured()) return@setOnClickListener
            selectAudio.launch(arrayOf("audio/*"))
        }
        binding.btnScanMissing.setOnClickListener { startMissingMetadataScan() }
        binding.btnScanArtists.setOnClickListener {
            if (ensureKeysConfigured()) {
                startActivity(ArtistMismatchActivity.newIntent(this))
            }
        }
        binding.btnCancelScan.setOnClickListener {
            scanJob?.cancel()
            binding.btnCancelScan.isEnabled = false
            binding.btnScanMissing.isEnabled = true
            binding.tvStatus.text = getString(R.string.identify_cancelled)
        }
        binding.toolbar.setNavigationOnClickListener { finish() }
        updateStatus()
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean =
        if (item.itemId == android.R.id.home) {
            finish()
            true
        } else {
            super.onOptionsItemSelected(item)
        }

    private fun ensureKeysConfigured(): Boolean {
        if (identifyKeys.appKey.isNotBlank()) return true
        showKeyDialog()
        return false
    }

    private fun showKeyDialog() {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val pad = resources.getDimensionPixelSize(R.dimen.pref_title_padding)
            setPadding(pad, pad, pad, pad)
        }
        val appInput = EditText(this).apply { hint = getString(R.string.identify_app_key) }
        val userInput = EditText(this).apply { hint = getString(R.string.identify_user_key) }
        appInput.setText(identifyKeys.appKey)
        userInput.setText(identifyKeys.userKey)
        container.addView(appInput)
        container.addView(userInput)
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.identify_configure_title)
            .setMessage(R.string.identify_configure_note)
            .setView(container)
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                identifyKeys.appKey = appInput.text.toString()
                identifyKeys.userKey = userInput.text.toString()
                showToast(R.string.identify_keys_saved, Toast.LENGTH_LONG)
            }
            .show()
            .colorButtons()
    }

    private fun identifyUri(uri: Uri) {
        lifecycleScope.launch {
            val file = withContext(Dispatchers.IO) { copyToCache(uri) }
            if (file == null) {
                showToast(R.string.identify_file_error, Toast.LENGTH_LONG)
                return@launch
            }
            binding.tvStatus.text = getString(R.string.identify_working)
            val result = identifyRepository.identify(file)
            file.delete()
            renderFileResult(result)
        }
    }

    private fun copyToCache(uri: Uri): File? {
        return try {
            val name = "identify-${System.currentTimeMillis()}.audio"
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
            binding.tvStatus.text = result.error ?: getString(R.string.identify_no_match)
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
                        ),
                        artist = track.artist,
                        matched = true
                    )
                )
            )
            binding.tvStatus.text = getString(R.string.identify_result_ready)
        }
    }

    private fun startMissingMetadataScan() {
        if (!ensureKeysConfigured()) return
        val candidates = songRepository.songs()
            .filter(::isMissingMetadata)
            .take(MAX_SCAN_SONGS)
        if (candidates.isEmpty()) {
            adapter.submit(emptyList())
            binding.tvStatus.text = getString(R.string.identify_no_matches_scan)
            return
        }

        adapter.submit(emptyList())
        binding.btnCancelScan.isEnabled = true
        binding.btnScanMissing.isEnabled = false
        scanJob = lifecycleScope.launch(Dispatchers.IO) {
            var matched = 0
            var unmatched = 0
            val items = mutableListOf<IdentifyListItem>()
            candidates.forEachIndexed { index, song ->
                if (!isActive) return@forEachIndexed
                withContext(Dispatchers.Main) {
                    binding.tvStatus.text = getString(
                        R.string.identify_scan_progress,
                        index + 1,
                        candidates.size
                    )
                }
                val result = identifyRepository.identify(File(song.data))
                if (result.ok && result.track != null) {
                    matched++
                    items += IdentifyListItem(
                        songId = song.id,
                        title = "${result.track.title ?: "?"} — ${result.track.artist ?: "?"}",
                        detail = getString(
                            R.string.identify_match_line,
                            result.track.album ?: "?",
                            result.track.genre ?: "?",
                            result.track.score.toInt()
                        ),
                        artist = result.track.artist,
                        matched = true
                    )
                } else {
                    unmatched++
                    items += IdentifyListItem(
                        songId = song.id,
                        title = song.title,
                        detail = result.error ?: getString(R.string.identify_no_match),
                        artist = song.artistName,
                        matched = false
                    )
                }
                withContext(Dispatchers.Main) { adapter.submit(items.toList()) }
            }
            withContext(Dispatchers.Main) {
                binding.btnCancelScan.isEnabled = false
                binding.btnScanMissing.isEnabled = true
                binding.tvStatus.text = if (isActive) {
                    getString(R.string.identify_scan_done, matched, unmatched)
                } else {
                    getString(R.string.identify_cancelled)
                }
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

    private fun openTagEditor(songId: Long) {
        startActivity(
            Intent(this, SongTagEditorActivity::class.java).putExtra(
                AbsTagEditorActivity.EXTRA_ID,
                songId
            )
        )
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

    private fun updateStatus() {
        if (identifyKeys.appKey.isBlank()) {
            binding.tvStatus.text = getString(R.string.identify_not_configured)
        }
    }

    override fun onDestroy() {
        scanJob?.cancel()
        PreviewPlayer.stop()
        super.onDestroy()
    }

    companion object {
        private const val MAX_SCAN_SONGS = 100
    }
}

private data class IdentifyListItem(
    val songId: Long?,
    val title: String,
    val detail: String,
    val artist: String?,
    val matched: Boolean
)

private class IdentifyResultAdapter(
    private val onOpen: (IdentifyListItem) -> Unit,
    private val onPreview: (IdentifyListItem) -> Unit
) : RecyclerView.Adapter<IdentifyResultAdapter.ViewHolder>() {

    private val items = mutableListOf<IdentifyListItem>()

    fun submit(newItems: List<IdentifyListItem>) {
        items.clear()
        items.addAll(newItems)
        notifyDataSetChanged()
    }

    override fun getItemCount(): Int = items.size

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder =
        ViewHolder(LayoutInflater.from(parent.context).inflate(
            R.layout.item_identify_result,
            parent,
            false
        ))

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val item = items[position]
        holder.title.text = item.title
        holder.detail.text = item.detail
        holder.itemView.isEnabled = item.songId != null
        holder.itemView.setOnClickListener {
            if (item.songId != null) onOpen(item)
        }
        holder.btnPreview.setOnClickListener { onPreview(item) }
    }

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val title: TextView = view.findViewById(R.id.title)
        val detail: TextView = view.findViewById(R.id.detail)
        val btnPreview: MaterialButton = view.findViewById(R.id.btnPreview)
    }
}
