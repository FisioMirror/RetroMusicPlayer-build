/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 *
 * This is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by
 *  the Free Software Foundation either version 3 of the License, or (at your option) any later version.
 *
 * This software is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY;
 * without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.
 * See the GNU General Public License for more details.
 *
 * H3 — Renombrado de archivos por patrón.
 * Pantalla de preview y aplicación del renombrado. Nunca se toca sin preview:
 * el usuario elige un patrón, ve qué archivos cambiarían y confirma antes de
 * aplicar. Las canciones del baúl nunca se renombran (regla dura).
 */

package code.name.monkey.retromusic.activities

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.view.MenuItem
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.Toolbar
import androidx.core.os.bundleOf
import java.io.File
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import code.name.monkey.retromusic.R
import code.name.monkey.retromusic.EXTRA_SONG
import code.name.monkey.retromusic.adapter.rename.RenamePreviewAdapter
import code.name.monkey.retromusic.databinding.ActivityRenameFilesBinding
import code.name.monkey.retromusic.extensions.retintPrimaryToAccent
import code.name.monkey.retromusic.extensions.showToast
import code.name.monkey.retromusic.model.Song
import code.name.monkey.retromusic.repository.RenamePatterns
import code.name.monkey.retromusic.repository.RenamePreview
import code.name.monkey.retromusic.repository.RenameResult
import code.name.monkey.retromusic.repository.RenameService
import code.name.monkey.retromusic.repository.RenameStatus
import code.name.monkey.retromusic.util.PreferenceUtil
import code.name.monkey.retromusic.util.logE
import kotlinx.coroutines.launch
import org.koin.android.ext.android.inject

class RenameFilesActivity : AppCompatActivity() {

    private val renameService by inject<RenameService>()

    private lateinit var binding: ActivityRenameFilesBinding
    private val adapter = RenamePreviewAdapter()
    private var songs: List<Song> = emptyList()
    private var lastApplied: List<RenamePreview>? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityRenameFilesBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.root.retintPrimaryToAccent()

        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)

        songs = intent.getParcelableArrayListExtra(EXTRA_SONG) ?: emptyList()
        if (songs.isEmpty()) {
            showToast(R.string.rename_no_songs, Toast.LENGTH_SHORT)
            finish()
            return
        }

        binding.folderEdit.setText(File(songs.first().data).parent)

        binding.previewList.layoutManager = LinearLayoutManager(this)
        binding.previewList.adapter = adapter

        binding.applyButton.setOnClickListener { onApplyClicked() }
        binding.undoButton.setOnClickListener { confirmUndo() }
        binding.savePatternButton.setOnClickListener { saveFavoritePattern() }
        binding.choosePatternButton.setOnClickListener { showPatternPicker() }

        // Regenera el preview cada vez que cambie el patrón.
        binding.patternEdit.doAfterTextChanged {
            lastApplied = null
            binding.undoButton.isEnabled = false
            buildPreview()
        }

        // DJ-D4: precarga el último patrón de renombrado si es simple y seguro.
        precargarUltimoPatron()

        buildPreview()
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId == android.R.id.home) {
            onBackPressed()
            return true
        }
        return super.onOptionsItemSelected(item)
    }

    private fun buildPreview() {
        val pattern = binding.patternEdit.text.toString()
        lifecycleScope.launch {
            val previews = renameService.preview(songs, pattern)
            val okCount = previews.count { it.status is RenameStatus.Ok }
            runOnUiThread {
                adapter.submitList(previews)
                val root = binding.emptyGroup.root
        root.isVisible = previews.isEmpty()
                binding.applyButton.isEnabled = okCount > 0
                binding.applyButton.text = getString(
                    R.string.rename_apply_button,
                    okCount,
                    previews.size
                )
            }
        }
    }

    private fun onApplyClicked() {
        val toApply = adapter.currentList.filter { it.status is RenameStatus.Ok }
        if (toApply.isEmpty()) return

        val confirm = androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle(R.string.rename_confirm_title)
            .setMessage(getString(R.string.rename_confirm_message, toApply.size))
            .setPositiveButton(R.string.action_rename) { _, _ ->
                applyRenames(toApply)
            }
            .setNegativeButton(R.string.action_cancel, null)
            .create()
        confirm.show()
    }

    private fun applyRenames(toApply: List<RenamePreview>) {
        lifecycleScope.launch {
            try {
                val result = renameService.apply(toApply)
                runOnUiThread {
                    showSummary(result)
                    if (result.applied.isNotEmpty()) {
                        // Avisa a quien lanzó esta activity que hubo cambios.
                        setResult(Activity.RESULT_OK)
                        // DJ-D4: guarda el último patrón aplicado para el Modo Cápsula.
                        val pattern = binding.patternEdit.text.toString()
                        if (pattern.isNotBlank()) PreferenceUtil.renameLastPattern = pattern
                        lastApplied = result.applied
                        binding.undoButton.isEnabled = true
                    } else {
                        lastApplied = null
                        binding.undoButton.isEnabled = false
                    }
                    adapter.submitList(emptyList())
                    binding.applyButton.isEnabled = false
                }
            } catch (e: Exception) {
                logE(e)
                runOnUiThread {
                    showToast(R.string.rename_error_general, Toast.LENGTH_LONG)
                }
            }
        }
    }

    private fun saveFavoritePattern() {
        val pattern = binding.patternEdit.text.toString().trim()
        if (!esPatronSimpleySeguro(pattern)) {
            showToast(R.string.rename_pattern_invalid, Toast.LENGTH_LONG)
            return
        }
        val favorites = PreferenceUtil.renameFavoritePatterns.toMutableList()
        if (pattern !in favorites) favorites.add(pattern)
        PreferenceUtil.renameFavoritePatterns = favorites
        showToast(R.string.rename_pattern_saved, Toast.LENGTH_SHORT)
    }

    private fun showPatternPicker() {
        val patterns = (RenamePatterns.presets + PreferenceUtil.renameFavoritePatterns).distinct()
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle(R.string.rename_choose_pattern)
            .setItems(patterns.toTypedArray()) { _, index ->
                binding.patternEdit.setText(patterns[index])
            }
            .setNegativeButton(R.string.action_cancel, null)
            .show()
    }

    private fun confirmUndo() {
        val pending = lastApplied?.takeIf { it.isNotEmpty() } ?: return
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle(R.string.rename_undo_title)
            .setMessage(getString(R.string.rename_undo_message, pending.size))
            .setPositiveButton(R.string.rename_undo) { _, _ -> undoRenames(pending) }
            .setNegativeButton(R.string.action_cancel, null)
            .show()
    }

    private fun undoRenames(pending: List<RenamePreview>) {
        lifecycleScope.launch {
            try {
                val result = renameService.undo(pending)
                runOnUiThread {
                    val failedPaths = result.errors.map { it.currentPath }.toSet()
                    lastApplied = pending.filterNot { it.currentPath in failedPaths }
                    binding.undoButton.isEnabled = !lastApplied.isNullOrEmpty()
                    showSummary(result, undo = true)
                }
            } catch (e: Exception) {
                logE(e)
                runOnUiThread { showToast(R.string.rename_error_general, Toast.LENGTH_LONG) }
            }
        }
    }

    private fun showSummary(result: RenameResult, undo: Boolean = false) {
        val parts = mutableListOf<String>()
        if (result.applied.isNotEmpty()) {
            parts.add(
                getString(
                    if (undo) R.string.rename_result_undone else R.string.rename_result_renamed,
                    result.applied.size
                )
            )
        }
        if (result.skipped.isNotEmpty()) {
            parts.add(getString(R.string.rename_result_skipped, result.skipped.size))
        }
        if (result.errors.isNotEmpty()) {
            parts.add(getString(R.string.rename_result_errors, result.errors.size))
        }
        val message = parts.joinToString(". ")
        if (message.isNotBlank()) {
            showToast(message, Toast.LENGTH_LONG)
        } else {
            showToast(R.string.rename_nothing_to_do, Toast.LENGTH_LONG)
        }
    }

    companion object {
        const val EXTRA_RENAME_SONGS = "extra_rename_songs"

        /** Tope de caracteres para un patrón de renombrado (coincide con CapsuleModel.MAX_PATTERN_CHARS). */
        private const val MAX_PATTERN_CHARS = 120

        /**
         * Crea el intent para lanzar la pantalla de renombrado.
         * @param context contexto para crear el intent.
         * @param songs canciones a renombrar (deben tener `data` con la ruta del archivo).
         */
        fun newIntent(context: android.content.Context, songs: List<Song>): Intent {
            return Intent(context, RenameFilesActivity::class.java).apply {
                putParcelableArrayListExtra(EXTRA_SONG, ArrayList(songs))
                addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
        }
    }

    /**
     * DJ-D4 — Precarga el último patrón de renombrado guardado en [PreferenceUtil.renameLastPattern]
     * solo si es simple y seguro (sin rutas, sin ".." y dentro del tope de caracteres).
     * Si no lo es, se deja el campo tal cual y no se modifica nada.
     */
    private fun precargarUltimoPatron() {
        val guardado = PreferenceUtil.renameLastPattern ?: return
        if (esPatronSimpleySeguro(guardado)) {
            binding.patternEdit.setText(guardado)
            binding.patternEdit.setSelection(guardado.length)
        }
    }

    private fun esPatronSimpleySeguro(patron: String): Boolean {
        return patron.isNotBlank() &&
            patron.length <= MAX_PATTERN_CHARS &&
            !patron.contains("/") &&
            !patron.contains("\\") &&
            !patron.contains("..")
    }
}
