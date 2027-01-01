/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 *
 * This is free software: you can redistribute it and/or modify it
 * under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This software is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY;
 * without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.
 * See the GNU General Public License for more details.
 */
package code.name.monkey.retromusic.activities.tagflow

import android.content.Intent
import android.content.res.ColorStateList
import android.os.Bundle
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import code.name.monkey.retromusic.R
import code.name.monkey.retromusic.databinding.ActivityArtistMismatchBinding
import code.name.monkey.retromusic.extensions.applyDjOutlined
import code.name.monkey.retromusic.extensions.applyDjPrimary
import code.name.monkey.retromusic.extensions.applyHeroSurface
import code.name.monkey.retromusic.extensions.applyIconBadge
import code.name.monkey.retromusic.extensions.applyInsetPanel
import code.name.monkey.retromusic.extensions.applySectionCard
import code.name.monkey.retromusic.extensions.applyStatusChip
import code.name.monkey.retromusic.extensions.applyTileSurface
import code.name.monkey.retromusic.extensions.fadeSlideIn
import code.name.monkey.retromusic.extensions.installPressSpring
import code.name.monkey.retromusic.extensions.installUi2ItemAnimator
import code.name.monkey.retromusic.extensions.popIn
import code.name.monkey.retromusic.extensions.retintPrimaryToAccent
import code.name.monkey.retromusic.extensions.showToast
import code.name.monkey.retromusic.extensions.uiPalette
import code.name.monkey.retromusic.model.Song
import code.name.monkey.retromusic.repository.AppActivityKind
import code.name.monkey.retromusic.repository.AppActivityRepository
import code.name.monkey.retromusic.repository.ArtistMismatchScanRepository
import code.name.monkey.retromusic.service.tagflow.ArtistMismatch
import code.name.monkey.retromusic.repository.Repository
import code.name.monkey.retromusic.repository.SongRepository
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import code.name.monkey.retromusic.activities.tageditor.TagWriter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jaudiotagger.tag.FieldKey
import org.koin.android.ext.android.inject
import java.io.File

/**
 * A2 — Pantalla de revisión en lote de discrepancias de artista.
 *
 * Escanea la biblioteca (o los IDs recibidos en [EXTRA_SONG_IDS]) con
 * [ArtistMismatchScanRepository] y muestra cada posible artista incorrecto para que el
 * usuario decida fila a fila: [Aplicar artista] escribe el tag (nunca automático) y
 * [Descartar] persiste el rechazo para no volver a mostrarla en escaneos posteriores.
 *
 * Regla del inventario: NUNCA se escriben etiquetas sin un toque explícito del usuario.
 */
class ArtistMismatchActivity : AppCompatActivity() {

    private lateinit var binding: ActivityArtistMismatchBinding
    private val scanRepository by inject<ArtistMismatchScanRepository>()
    private val repository by inject<Repository>()
    private val appActivityRepository by inject<AppActivityRepository>()
    private val songRepository by inject<SongRepository>()

    private val adapter = ArtistMismatchAdapter()
    private var scanJob: kotlinx.coroutines.Job? = null
    private var scanning = false
    private var appliedCount = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityArtistMismatchBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        supportActionBar?.title = getString(R.string.artist_mismatch_title)
        setupUiPolish()

        binding.list.adapter = adapter
        binding.list.layoutManager = LinearLayoutManager(this)
        adapter.onApply = ::onApplyArtist
        adapter.onDismiss = ::onDismissArtist

        binding.btnCancel.setOnClickListener {
            if (scanning) {
                scanRepository.cancel()
                scanJob?.cancel()
                setScanning(false)
                binding.tvStatus.text = getString(R.string.artist_mismatch_cancelled)
                binding.btnCancel.text = getString(android.R.string.ok)
                binding.btnCancel.setOnClickListener { finish() }
            } else {
                finish()
            }
        }
        binding.toolbar.setNavigationOnClickListener { finishWithSummary() }
        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    finishWithSummary()
                }
            }
        )

        startScan()
    }

    /** Pase UI/UX 6: superficies planas, acento de Retro, filas en tarjeta y feedback táctil. */
    private fun setupUiPolish() {
        val p = uiPalette()
        binding.root.retintPrimaryToAccent()
        binding.mismatchHero.applyHeroSurface(24)
        binding.mismatchHeroIcon.applyIconBadge(0.18f, 14, filled = true)
        binding.mismatchStatusCard.applySectionCard(20, 0.04f)
        binding.progress.indeterminateTintList = ColorStateList.valueOf(p.accent)
        binding.tvEmpty.applyInsetPanel(16)
        binding.tvEmpty.setTextColor(p.textSecondary)
        binding.btnCancel.installPressSpring()
        binding.list.installUi2ItemAnimator()
        binding.mismatchHero.fadeSlideIn(50L, 14f)
        binding.mismatchStatusCard.fadeSlideIn(110L, 12f)
        binding.mismatchHeroIcon.popIn(80L)
    }

    private fun startScan() {
        setScanning(true)
        binding.tvStatus.text = getString(R.string.artist_mismatch_scanning, 0, 0)
        binding.list.visibility = View.GONE
        binding.tvEmpty.visibility = View.GONE

        val requestedIds = intent.getLongArrayExtra(EXTRA_SONG_IDS)

        scanJob = lifecycleScope.launch {
            try {
                val allSongs = repository.allSongs()
                val songs = if (requestedIds != null && requestedIds.isNotEmpty()) {
                    val wanted = requestedIds.toSet()
                    allSongs.filter { it.id in wanted }.sortedBy { it.id }
                } else {
                    allSongs.sortedBy { it.id }
                }

                val mismatches = scanRepository.scan(songs) { done, total ->
                    runOnUiThread {
                        binding.tvStatus.text = getString(
                            R.string.artist_mismatch_scanning, done, total
                        )
                    }
                }

                runOnUiThread {
                    setScanning(false)
                    showResults(mismatches)
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                runOnUiThread {
                    setScanning(false)
                    binding.tvStatus.text = getString(R.string.artist_mismatch_cancelled)
                    binding.btnCancel.text = getString(android.R.string.ok)
                    binding.btnCancel.setOnClickListener { finish() }
                }
                throw e
            } catch (e: Exception) {
                runOnUiThread {
                    setScanning(false)
                    binding.tvStatus.text = getString(
                        R.string.artist_mismatch_error, e.message ?: getString(R.string.artist_mismatch_error_unknown)
                    )
                    binding.btnCancel.text = getString(android.R.string.ok)
                    binding.btnCancel.setOnClickListener { finish() }
                }
            }
        }
    }

    private fun showResults(mismatches: List<ArtistMismatch>) {
        adapter.submit(mismatches)
        if (mismatches.isEmpty()) {
            binding.tvEmpty.text = getString(R.string.artist_mismatch_empty)
            binding.tvEmpty.visibility = View.VISIBLE
            binding.list.visibility = View.GONE
            binding.tvStatus.text = getString(R.string.artist_mismatch_none_found)
        } else {
            binding.tvEmpty.visibility = View.GONE
            binding.list.visibility = View.VISIBLE
            binding.tvStatus.text = getString(
                R.string.artist_mismatch_found, mismatches.size
            )
        }
    }

    private fun updateEmptyState() {
        if (adapter.itemCount == 0) {
            binding.tvEmpty.text = getString(R.string.artist_mismatch_empty)
            binding.tvEmpty.visibility = View.VISIBLE
            binding.list.visibility = View.GONE
        }
    }

    /** Usuario tocó [Aplicar artista]: escribe el tag y registra la actividad. Nunca es automático. */
    private fun onApplyArtist(mismatch: ArtistMismatch) {
        val file = File(mismatch.path)
        lifecycleScope.launch {
            val ok = withContext(Dispatchers.IO) {
                TagWriter.writeTagFields(
                    this@ArtistMismatchActivity,
                    file,
                    mapOf(FieldKey.ARTIST to mismatch.suggestedArtist)
                )
            }
            if (ok) {
                runOnUiThread {
                    adapter.removeBySongId(mismatch.songId)
                    appliedCount++
                    showToast(R.string.artist_mismatch_applied, Toast.LENGTH_SHORT)
                    updateEmptyState()
                }
                // Registro de actividad dentro de la coroutine (es suspend); nunca bloquea la UI.
                recordActivity(AppActivityKind.ARTIST_MISMATCH_SUGGESTED)
            } else {
                runOnUiThread {
                    showToast(R.string.artist_mismatch_apply_failed, Toast.LENGTH_LONG)
                }
            }
        }
    }

    /** Usuario tocó [Descartar]: persiste el rechazo y quita la fila de la revisión actual. */
    private fun onDismissArtist(mismatch: ArtistMismatch) {
        scanRepository.dismiss(mismatch.songId)
        adapter.removeBySongId(mismatch.songId)
        updateEmptyState()
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menu.add(Menu.NONE, MENU_DISMISSED, Menu.NONE, R.string.artist_mismatch_dismissed_menu)
            .setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId == MENU_DISMISSED) {
            showDismissed()
            return true
        }
        return super.onOptionsItemSelected(item)
    }

    /**
     * A2 — Vista «Descartadas»: lista los rechazos persistidos y permite deshacerlos para que
     * vuelvan a aparecer en el próximo escaneo. No escribe tags.
     */
    private fun showDismissed() {
        lifecycleScope.launch {
            val entries = withContext(Dispatchers.IO) {
                scanRepository.dismissedIds().map { id ->
                    val song = runCatching { songRepository.song(id) }.getOrNull()
                    val label = if (song != null && song.id == id) {
                        "${song.title} — ${song.artistName}"
                    } else {
                        getString(R.string.artist_mismatch_dismissed_missing, id)
                    }
                    id to label
                }.sortedBy { it.second.lowercase() }
            }
            if (entries.isEmpty()) {
                showToast(R.string.artist_mismatch_dismissed_empty)
                return@launch
            }
            val checked = BooleanArray(entries.size)
            MaterialAlertDialogBuilder(this@ArtistMismatchActivity)
                .setTitle(getString(R.string.artist_mismatch_dismissed_title, entries.size))
                .setMultiChoiceItems(entries.map { it.second }.toTypedArray(), checked) { _, which, isChecked ->
                    checked[which] = isChecked
                }
                .setNegativeButton(R.string.action_cancel, null)
                .setNeutralButton(R.string.artist_mismatch_dismissed_restore_all) { _, _ ->
                    entries.forEach { scanRepository.undismiss(it.first) }
                    showToast(getString(R.string.artist_mismatch_dismissed_restored, entries.size))
                }
                .setPositiveButton(R.string.artist_mismatch_dismissed_restore) { _, _ ->
                    val selected = entries.filterIndexed { index, _ -> checked[index] }
                    selected.forEach { scanRepository.undismiss(it.first) }
                    showToast(getString(R.string.artist_mismatch_dismissed_restored, selected.size))
                }
                .show()
        }
    }

    private fun finishWithSummary() {
        if (appliedCount > 0) {
            showToast(getString(R.string.artist_mismatch_summary, appliedCount), Toast.LENGTH_LONG)
        }
        finish()
    }

    private fun setScanning(value: Boolean) {
        scanning = value
        binding.progress.isIndeterminate = value
        binding.progress.visibility = if (value) View.VISIBLE else View.GONE
        binding.btnCancel.isEnabled = true
        binding.btnCancel.text = if (value) getString(R.string.action_cancel) else getString(android.R.string.ok)
    }

    private suspend fun recordActivity(kind: AppActivityKind) {
        try {
            appActivityRepository.record(kind)
        } catch (e: Exception) {
            android.util.Log.w(TAG, "No se pudo registrar la actividad en la app", e)
        }
    }

    companion object {
        const val TAG = "ArtistMismatchActivity"
        private const val MENU_DISMISSED = 0x41D1

        /** IDs de canciones a revisar; si falta o está vacía, se escanea toda la biblioteca. */
        internal const val EXTRA_SONG_IDS = "code.name.monkey.retromusic.EXTRA_SONG_IDS"

        fun newIntent(context: android.content.Context, songIds: LongArray? = null): Intent =
            Intent(context, ArtistMismatchActivity::class.java).apply {
                songIds?.let { putExtra(EXTRA_SONG_IDS, it) }
            }
    }

    /** Adaptador de filas: una fila por discrepancia con título, detalle, score y dos acciones. */
    private class ArtistMismatchAdapter :
        RecyclerView.Adapter<ArtistMismatchAdapter.ViewHolder>() {

        private val items = mutableListOf<ArtistMismatch>()
        var onApply: ((ArtistMismatch) -> Unit)? = null
        var onDismiss: ((ArtistMismatch) -> Unit)? = null

        fun submit(newItems: List<ArtistMismatch>) {
            items.clear()
            items.addAll(newItems)
            notifyDataSetChanged()
        }

        /** Quita la fila de [songId] (solo en memoria). */
        fun removeBySongId(songId: Long) {
            val index = items.indexOfFirst { it.songId == songId }
            if (index >= 0) {
                items.removeAt(index)
                notifyItemRemoved(index)
            }
        }

        override fun getItemCount(): Int = items.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            val context = parent.context
            val view = LayoutInflater.from(context).inflate(
                R.layout.item_artist_mismatch, parent, false
            )
            (view as MaterialCardView).applyTileSurface(18)
            val holder = ViewHolder(view)
            val p = context.uiPalette()
            holder.score.applyStatusChip(p.accent)
            holder.btnApply.applyDjPrimary()
            holder.btnDismiss.applyDjOutlined()
            holder.btnApply.installPressSpring()
            holder.btnDismiss.installPressSpring()
            return holder
        }

        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            val mismatch = items[position]
            holder.bind(mismatch)
        }

        inner class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
            private val title: TextView = view.findViewById(R.id.tvTitle)
            private val detail: TextView = view.findViewById(R.id.tvDetail)
            val score: TextView = view.findViewById(R.id.tvScore)
            val btnApply: MaterialButton = view.findViewById(R.id.btnApply)
            val btnDismiss: MaterialButton = view.findViewById(R.id.btnDismiss)

            fun bind(mismatch: ArtistMismatch) {
                val context = itemView.context
                title.text = mismatch.title
                detail.text = context.getString(
                    R.string.artist_mismatch_row_detail,
                    mismatch.currentArtist,
                    mismatch.suggestedArtist
                )
                score.text = context.getString(
                    R.string.artist_mismatch_row_score,
                    mismatch.score.toInt()
                )

                btnApply.setOnClickListener { onApply?.invoke(mismatch) }
                btnDismiss.setOnClickListener { onDismiss?.invoke(mismatch) }
            }
        }
    }
}
