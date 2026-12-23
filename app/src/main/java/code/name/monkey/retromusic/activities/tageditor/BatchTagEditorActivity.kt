/*
 * Copyright (c) 2020 Hemanth Savarla.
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
 *
 */
package code.name.monkey.retromusic.activities.tageditor

import android.app.Activity
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.CheckBox
import android.widget.Toast
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import code.name.monkey.appthemehelper.util.VersionUtils
import code.name.monkey.retromusic.service.vault.VaultCryptoStore
import code.name.monkey.retromusic.model.AudioTagInfo
import code.name.monkey.retromusic.R
import code.name.monkey.retromusic.util.TitleCleaner
import code.name.monkey.retromusic.databinding.ActivityBatchTagEditorBinding
import code.name.monkey.retromusic.extensions.showToast
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jaudiotagger.audio.AudioFileIO
import org.jaudiotagger.tag.FieldKey as JaudioFieldKey
import org.jaudiotagger.tag.KeyNotFoundException
import java.io.File
import java.util.LinkedHashMap

/**
 * A4 — Editor de tags por lotes.
 *
 * Recibe una lista de rutas (`EXTRA_PATHS`) y permite editar varios archivos a la vez:
 * 1. El usuario elige qué archivos del lote quiere editar (todos seleccionados por defecto).
 * 2. Abre un diálogo con los campos a cambiar (título, artista, álbum, género, año).
 *    Los campos vacíos no se tocan.
 * 3. Muestra un preview del diff antes/aplicar.
 * 4. Al confirmar, escribe con [TagWriter] y guarda un snapshot para [deshacer].
 *
 * Ningún archivo se modifica sin que el usuario vea y confirme el preview.
 */
class BatchTagEditorActivity : AppCompatActivity() {

    private lateinit var binding: ActivityBatchTagEditorBinding
    private lateinit var adapter: BatchFileAdapter

    /** Rutas de los archivos del lote. */
    private lateinit var songPaths: List<String>
    /** Títulos para mostrar (pueden venir del receptor). */
    private lateinit var songTitles: List<String>

    /** Qué archivos del lote están seleccionados. */
    private val selectedPaths = mutableSetOf<String>()

    /** Snapshot para undo: path -> campo -> valor original. */
    private val undoSnapshot = LinkedHashMap<String, LinkedHashMap<JaudioFieldKey, String>>()

    /** A8: URIs del lote (opcionales) para escribir por SAF en Android 11+. */
    private var songUris: List<Uri> = emptyList()
    private val pathToUri = HashMap<String, Uri>()

    /** Estado del flujo SAF: qué acción se está confirmando y qué copias hay que volcar. */
    private enum class BatchSafAction { APPLY, UNDO, CLEAN }
    private var pendingSafAction: BatchSafAction? = null
    private var pendingSafPairs: List<Pair<Uri, File>> = emptyList()
    private var pendingSafPaths: List<String> = emptyList()
    private lateinit var safLauncher: ActivityResultLauncher<IntentSenderRequest>

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityBatchTagEditorBinding.inflate(layoutInflater)
        setContentView(binding.root)

        // A8: en Android 11+ los archivos se escriben vía SAF
        // (copia en cache -> MediaStore.createWriteRequest -> copiar al Uri).
        safLauncher = registerForActivityResult(
            ActivityResultContracts.StartIntentSenderForResult()
        ) { result ->
            val action = pendingSafAction
            val pairs = pendingSafPairs
            val paths = pendingSafPaths
            pendingSafAction = null
            pendingSafPairs = emptyList()
            pendingSafPaths = emptyList()
            if (result.resultCode != Activity.RESULT_OK) {
                pairs.forEach { it.second.delete() }
                return@registerForActivityResult
            }
            var copiedAll = pairs.isNotEmpty()
            for ((uri, file) in pairs) {
                val copied = try {
                    contentResolver.openOutputStream(uri, "w")?.use { output ->
                        file.inputStream().use { input -> input.copyTo(output) }
                        true
                    } ?: false
                } catch (e: Exception) {
                    Log.e(TAG, "SAF: no se pudo copiar al Uri $uri", e)
                    false
                }
                copiedAll = copiedAll && copied
                file.delete()
            }
            if (!copiedAll) {
                showToast(R.string.could_not_write_tags_to_file, Toast.LENGTH_LONG)
                return@registerForActivityResult
            }
            when (action) {
                BatchSafAction.APPLY -> {
                    adapter.notifyDataSetChanged()
                    updateUndoButton()
                    showToast(R.string.batch_tag_applied, Toast.LENGTH_SHORT)
                }
                BatchSafAction.UNDO -> {
                    undoSnapshot.clear()
                    adapter.notifyDataSetChanged()
                    updateUndoButton()
                    showToast(R.string.batch_tag_undone, Toast.LENGTH_SHORT)
                }
                BatchSafAction.CLEAN -> {
                    adapter.notifyDataSetChanged()
                    updateUndoButton()
                    showToast(R.string.batch_tag_cleaned, Toast.LENGTH_SHORT)
                }
                null -> {}
            }
            if (paths.isNotEmpty()) {
                lifecycleScope.launch { TagWriter.scan(this@BatchTagEditorActivity, paths) }
            }
        }

        val intent = intent ?: return
        songPaths = intent.getStringArrayListExtra(EXTRA_PATHS) ?: emptyList()
        songTitles = intent.getStringArrayListExtra(EXTRA_TITLES) ?: songPaths.map { File(it).name }
        songUris = intent.getStringArrayListExtra(EXTRA_URIS)
            ?.mapNotNull { runCatching { Uri.parse(it) }.getOrNull() }
            ?: emptyList()
        songPaths.forEachIndexed { index, path ->
            songUris.getOrNull(index)?.let { pathToUri[path] = it }
        }

        if (songPaths.isEmpty()) {
            showToast(R.string.batch_tag_empty, Toast.LENGTH_SHORT)
            finish()
            return
        }

        selectedPaths.addAll(songPaths)

        binding.toolbar.setNavigationOnClickListener { finish() }
        binding.toolbar.title = getString(R.string.batch_tag_title, songPaths.size)

        adapter = BatchFileAdapter(this, songPaths, songTitles, selectedPaths)
        binding.listFiles.adapter = adapter

        binding.btnSelectAll.setOnClickListener {
            selectedPaths.clear()
            selectedPaths.addAll(songPaths)
            adapter.notifyDataSetChanged()
        }

        binding.btnEditTags.setOnClickListener {
            if (selectedPaths.isEmpty()) {
                showToast(R.string.batch_tag_empty_selection, Toast.LENGTH_SHORT)
                return@setOnClickListener
            }
            openEditDialog()
        }

        binding.btnUndo.setOnClickListener {
            if (undoSnapshot.isEmpty()) {
                showToast(R.string.batch_tag_nothing_to_undo, Toast.LENGTH_SHORT)
                return@setOnClickListener
            }
            confirmUndo()
        }
        binding.btnCleanTitles.setOnClickListener { previewCleanTitles() }
        updateUndoButton()
    }

    /** A1 — Previsualiza y aplica la limpieza de sufijos basura ("Official Video", "320K", "HD"). */
    private fun previewCleanTitles() {
        if (selectedPaths.isEmpty()) {
            showToast(R.string.batch_tag_empty_selection, Toast.LENGTH_SHORT)
            return
        }

        val changes = LinkedHashMap<String, Pair<String, String>>()
        for (path in selectedPaths) {
            val current = readTags(path)[JaudioFieldKey.TITLE] ?: ""
            val cleaned = TitleCleaner.clean(current)
            if (current.isNotBlank() && cleaned != current) {
                changes[path] = current to cleaned
            }
        }

        if (changes.isEmpty()) {
            showToast(R.string.batch_tag_nothing_to_clean, Toast.LENGTH_SHORT)
            return
        }

        val lines = changes.map { (path, pair) ->
            val (old, new) = pair
            "• ${File(path).name}\n    $old → $new"
        }

        AlertDialog.Builder(this)
            .setTitle(R.string.batch_tag_clean_preview_title)
            .setMessage(lines.joinToString("\n"))
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(R.string.batch_tag_clean_apply) { _, _ ->
                applyCleanedTitles(changes)
            }
            .show()
    }

    /** Escribe los títulos limpios por archivo; guarda snapshot para que Deshacer siga funcionando. */
    private fun applyCleanedTitles(changes: Map<String, Pair<String, String>>) {
        undoSnapshot.clear()
        for (path in changes.keys) {
            undoSnapshot[path] = LinkedHashMap(readTags(path))
        }

        val entries = changes.entries.map { (path, pair) ->
            path to (mapOf<JaudioFieldKey, String>(JaudioFieldKey.TITLE to pair.second) as Map<JaudioFieldKey, String>)
        }
        if (VersionUtils.hasR()) {
            writeBatchViaSaf(entries, BatchSafAction.CLEAN)
            return
        }

        lifecycleScope.launch {
            val writeSucceeded = withContext(Dispatchers.IO) {
                var allSucceeded = true
                for ((path, pair) in changes) {
                    if (path.isBlank() || VaultCryptoStore.isVaultFile(this@BatchTagEditorActivity, File(path))) {
                        allSucceeded = false
                        continue
                    }
                    val info = code.name.monkey.retromusic.model.AudioTagInfo(
                        filePaths = listOf(path),
                        fieldKeyValueMap = mapOf(JaudioFieldKey.TITLE to pair.second),
                        artworkInfo = null
                    )
                    val fileSucceeded = TagWriter.writeTagsToFiles(this@BatchTagEditorActivity, info)
                    allSucceeded = fileSucceeded && allSucceeded
                }
                allSucceeded
            }
            withContext(Dispatchers.Main) {
                adapter.notifyDataSetChanged()
                updateUndoButton()
                if (writeSucceeded) {
                    showToast(R.string.batch_tag_cleaned, Toast.LENGTH_SHORT)
                }
            }
        }
    }

    /** Abre el diálogo de edición por lotes. Los campos vacíos no se escriben. */
    private fun openEditDialog() {
        val view = LayoutInflater.from(this).inflate(R.layout.dialog_batch_tag_edit, null, false)
        val etTitle = view.findViewById<android.widget.EditText>(R.id.et_batch_title)
        val etArtist = view.findViewById<android.widget.EditText>(R.id.et_batch_artist)
        val etAlbum = view.findViewById<android.widget.EditText>(R.id.et_batch_album)
        val etGenre = view.findViewById<android.widget.EditText>(R.id.et_batch_genre)
        val etYear = view.findViewById<android.widget.EditText>(R.id.et_batch_year)
        val etBpm = view.findViewById<android.widget.EditText>(R.id.et_batch_bpm)
        val etComment = view.findViewById<android.widget.EditText>(R.id.et_batch_comment)
        val customFields = listOf(
            view.findViewById<android.widget.EditText>(R.id.et_batch_custom1),
            view.findViewById<android.widget.EditText>(R.id.et_batch_custom2),
            view.findViewById<android.widget.EditText>(R.id.et_batch_custom3),
            view.findViewById<android.widget.EditText>(R.id.et_batch_custom4),
            view.findViewById<android.widget.EditText>(R.id.et_batch_custom5)
        )
        val customFieldKeys = listOf(
            JaudioFieldKey.CUSTOM1,
            JaudioFieldKey.CUSTOM2,
            JaudioFieldKey.CUSTOM3,
            JaudioFieldKey.CUSTOM4,
            JaudioFieldKey.CUSTOM5
        )

        // Rellenar con los valores del primer archivo seleccionado (referencia visual).
        val firstPath = selectedPaths.first()
        val firstTags = readTags(firstPath)
        etTitle.setText(firstTags[JaudioFieldKey.TITLE] ?: "")
        etArtist.setText(firstTags[JaudioFieldKey.ARTIST] ?: "")
        etAlbum.setText(firstTags[JaudioFieldKey.ALBUM] ?: "")
        etGenre.setText(firstTags[JaudioFieldKey.GENRE] ?: "")
        etYear.setText(firstTags[JaudioFieldKey.YEAR] ?: "")
        etBpm.setText(firstTags[JaudioFieldKey.BPM] ?: "")
        etComment.setText(firstTags[JaudioFieldKey.COMMENT] ?: "")
        customFields.forEachIndexed { index, editText ->
            editText.setText(firstTags[customFieldKeys[index]] ?: "")
        }

        AlertDialog.Builder(this)
            .setTitle(R.string.batch_tag_edit_title)
            .setView(view)
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(R.string.batch_tag_apply) { _, _ ->
                val changes = mutableMapOf<JaudioFieldKey, String>()
                if (etTitle.text.toString().isNotBlank()) changes[JaudioFieldKey.TITLE] = etTitle.text.toString()
                if (etArtist.text.toString().isNotBlank()) changes[JaudioFieldKey.ARTIST] = etArtist.text.toString()
                if (etAlbum.text.toString().isNotBlank()) changes[JaudioFieldKey.ALBUM] = etAlbum.text.toString()
                if (etGenre.text.toString().isNotBlank()) changes[JaudioFieldKey.GENRE] = etGenre.text.toString()
                if (etYear.text.toString().isNotBlank()) changes[JaudioFieldKey.YEAR] = etYear.text.toString()
                if (etBpm.text.toString().isNotBlank()) changes[JaudioFieldKey.BPM] = etBpm.text.toString()
                if (etComment.text.toString().isNotBlank()) changes[JaudioFieldKey.COMMENT] = etComment.text.toString()
                customFields.forEachIndexed { index, editText ->
                    val value = editText.text.toString()
                    if (value.isNotBlank()) changes[customFieldKeys[index]] = value
                }

                if (changes.isEmpty()) {
                    showToast(R.string.batch_tag_no_changes, Toast.LENGTH_SHORT)
                    return@setPositiveButton
                }

                showPreviewDialog(changes, etTitle.text.toString(), etArtist.text.toString(),
                    etAlbum.text.toString(), etGenre.text.toString(), etYear.text.toString())
            }
            .show()
    }

    /** Muestra el preview del diff para cada archivo seleccionado. */
    private fun showPreviewDialog(
        changes: Map<JaudioFieldKey, String>,
        newTitle: String, newArtist: String, newAlbum: String, newGenre: String, newYear: String
    ) {
        val lines = mutableListOf<String>()
        for (path in selectedPaths) {
            val current = readTags(path)
            val fileName = File(path).name
            val sb = StringBuilder("• $fileName\n")
            var changed = false
            for ((field, newValue) in changes) {
                val currentValue = current[field] ?: ""
                if (currentValue != newValue) {
                    sb.append("    ${fieldName(field)}: \"$currentValue\" → \"$newValue\"\n")
                    changed = true
                }
            }
            if (changed) lines.add(sb.toString())
        }

        if (lines.isEmpty()) {
            showToast(R.string.batch_tag_no_changes_detected, Toast.LENGTH_SHORT)
            return
        }

        AlertDialog.Builder(this)
            .setTitle(R.string.batch_tag_preview_title)
            .setMessage(lines.joinToString("\n"))
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(R.string.batch_tag_apply_preview) { _, _ ->
                applyChanges(changes, newTitle, newArtist, newAlbum, newGenre, newYear)
            }
            .show()
    }

    /** Escribe los cambios en los archivos seleccionados y guarda snapshot para undo. */
    private fun applyChanges(
        changes: Map<JaudioFieldKey, String>,
        newTitle: String, newArtist: String, newAlbum: String, newGenre: String, newYear: String
    ) {
        // Guardar snapshot ANTES de escribir (para el undo).
        undoSnapshot.clear()
        for (path in selectedPaths) {
            undoSnapshot[path] = LinkedHashMap(readTags(path))
        }

        val fieldKeyValueMap = LinkedHashMap<JaudioFieldKey, String>()
        for ((field, value) in changes) {
            fieldKeyValueMap[field] = value
        }

        val entries = selectedPaths.map { path -> path to fieldKeyValueMap.toMap() }

        if (VersionUtils.hasR()) {
            writeBatchViaSaf(entries, BatchSafAction.APPLY)
            return
        }

        val (safeEntries, omitidas) = filtrarNoVault(entries)
        if (safeEntries.isEmpty()) {
            if (entries.isNotEmpty()) {
                withContext(Dispatchers.Main) {
                    showToast(R.string.tag_editor_vault_blocked, Toast.LENGTH_LONG)
                }
            }
            return
        }
        if (omitidas > 0) {
            withContext(Dispatchers.Main) {
                showToast(getString(R.string.tag_editor_vault_mixed, omitidas), Toast.LENGTH_SHORT)
            }
        }

        val info = code.name.monkey.retromusic.model.AudioTagInfo(
            filePaths = safeEntries.map { it.first },
            fieldKeyValueMap = fieldKeyValueMap,
            artworkInfo = null
        )

        lifecycleScope.launch {
            val writeSucceeded = withContext(Dispatchers.IO) {
                TagWriter.writeTagsToFiles(this@BatchTagEditorActivity, info)
            }
            withContext(Dispatchers.Main) {
                // Refresh: re-leer para que el preview siguiente sea correcto.
                adapter.notifyDataSetChanged()
                updateUndoButton()
                if (writeSucceeded) {
                    showToast(R.string.batch_tag_applied, Toast.LENGTH_SHORT)
                }
            }
        }
    }

    /** Resuelve el Uri de MediaStore de un path (primero el que vino del lote, si no consulta). */
    private fun resolveUri(path: String): Uri? {
        pathToUri[path]?.let { return it }
        val collection = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        val projection = arrayOf(MediaStore.Audio.Media._ID)
        return try {
            contentResolver.query(
                collection,
                projection,
                "${MediaStore.Audio.Media.DATA}=?",
                arrayOf(path),
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val uri = ContentUris.withAppendedId(collection, cursor.getLong(0))
                    pathToUri[path] = uri
                    uri
                } else null
            }
        } catch (e: Exception) {
            Log.e(TAG, "No se pudo resolver el Uri de $path", e)
            null
        }
    }

    /**
     * A8: escribe por SAF un lote con cambios (posiblemente distintos por archivo).
     * Prepara copias con tags en cache y pide permiso a MediaStore antes de tocar los originales.
     */
    private fun writeBatchViaSaf(
        entries: List<Pair<String, Map<JaudioFieldKey, String>>>,
        action: BatchSafAction
    ) {
        lifecycleScope.launch {
            val (safeEntries, omitidas) = filtrarNoVault(entries)
            if (safeEntries.isEmpty()) {
                if (entries.isNotEmpty()) {
                    withContext(Dispatchers.Main) {
                        showToast(R.string.tag_editor_vault_blocked, Toast.LENGTH_LONG)
                    }
                }
                return@launch
            }
            if (omitidas > 0) {
                withContext(Dispatchers.Main) {
                    showToast(getString(R.string.tag_editor_vault_mixed, omitidas), Toast.LENGTH_SHORT)
                }
            }
            val pending = withContext(Dispatchers.IO) {
                val pairs = mutableListOf<Pair<Uri, File>>()
                for ((path, changes) in safeEntries) {
                    val uri = resolveUri(path) ?: continue
                    val info = code.name.monkey.retromusic.model.AudioTagInfo(
                        filePaths = listOf(path),
                        fieldKeyValueMap = changes,
                        artworkInfo = null,
                        fileUris = listOf(uri)
                    )
                    val files = TagWriter.writeTagsToFilesR(
                        this@BatchTagEditorActivity,
                        info
                    )
                    val cache = files.firstOrNull() ?: continue
                    pairs.add(uri to cache)
                }
                pairs
            }
            if (pending.isEmpty()) {
                showToast(R.string.could_not_write_tags_to_file, Toast.LENGTH_LONG)
                return@launch
            }
            pendingSafAction = action
            pendingSafPairs = pending
            pendingSafPaths = entries.map { it.first }
            val request = MediaStore.createWriteRequest(
                contentResolver,
                pending.map { it.first }
            )
            safLauncher.launch(IntentSenderRequest.Builder(request).build())
        }
    }

    /** Confirma y ejecuta el undo (re-escribe los valores originales). */
    private fun confirmUndo() {
        AlertDialog.Builder(this)
            .setTitle(R.string.batch_tag_undo_title)
            .setMessage(R.string.batch_tag_undo_confirm)
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(R.string.batch_tag_undo_apply) { _, _ ->
                performUndo()
            }
            .show()
    }

    private fun performUndo() {
        // A7: cada archivo recupera SUS valores originales. Antes se armaba un único
        // mapa con el último archivo del snapshot y se escribía a todos.
        val snapshot = undoSnapshot.mapValues { LinkedHashMap(it.value) }

        lifecycleScope.launch {
            val entries = snapshot.entries.map { (path, originals) ->
                path to (originals as Map<JaudioFieldKey, String>)
            }
            if (VersionUtils.hasR()) {
                writeBatchViaSaf(entries, BatchSafAction.UNDO)
                return@launch
            }
            val (safeEntries, omitidas) = filtrarNoVault(entries)
            if (safeEntries.isEmpty()) {
                if (entries.isNotEmpty()) {
                    withContext(Dispatchers.Main) {
                        showToast(R.string.tag_editor_vault_blocked, Toast.LENGTH_LONG)
                    }
                }
                return@launch
            }
            if (omitidas > 0) {
                withContext(Dispatchers.Main) {
                    showToast(getString(R.string.tag_editor_vault_mixed, omitidas), Toast.LENGTH_SHORT)
                }
            }
            val writeSucceeded = withContext(Dispatchers.IO) {
                var allSucceeded = true
                for ((path, originals) in safeEntries) {
                    val info = code.name.monkey.retromusic.model.AudioTagInfo(
                        filePaths = listOf(path),
                        fieldKeyValueMap = originals,
                        artworkInfo = null
                    )
                    val fileSucceeded = TagWriter.writeTagsToFiles(this@BatchTagEditorActivity, info)
                    allSucceeded = fileSucceeded && allSucceeded
                }
                allSucceeded
            }
            withContext(Dispatchers.Main) {
                if (writeSucceeded) undoSnapshot.clear()
                adapter.notifyDataSetChanged()
                updateUndoButton()
                if (writeSucceeded) {
                    showToast(R.string.batch_tag_undone, Toast.LENGTH_SHORT)
                }
            }
        }
    }

    private fun updateUndoButton() {
        binding.btnUndo.isEnabled = undoSnapshot.isNotEmpty()
    }

    /** Lee los tags actuales de un archivo. */
    private fun readTags(path: String): Map<JaudioFieldKey, String> {
        return try {
            val tag = AudioFileIO.read(File(path)).tagOrCreateAndSetDefault
            batchTagFields.mapNotNull { field ->
                try {
                    field to (tag.getFirst(field) ?: "")
                } catch (_: KeyNotFoundException) {
                    null
                } catch (e: Exception) {
                    Log.e(TAG, "Could not read tag field $field from $path", e)
                    null
                }
            }.toMap()
        } catch (e: Exception) {
            Log.e(TAG, "Could not read tags from $path", e)
            emptyMap()
        }
    }

    private fun fieldName(field: JaudioFieldKey): String = when (field) {
        JaudioFieldKey.TITLE -> "Título"
        JaudioFieldKey.ARTIST -> "Artista"
        JaudioFieldKey.ALBUM -> "Álbum"
        JaudioFieldKey.GENRE -> "Género"
        JaudioFieldKey.YEAR -> "Año"
        JaudioFieldKey.BPM -> "BPM"
        JaudioFieldKey.COMMENT -> "Comentario"
        JaudioFieldKey.CUSTOM1 -> "Campo personalizado 1"
        JaudioFieldKey.CUSTOM2 -> "Campo personalizado 2"
        JaudioFieldKey.CUSTOM3 -> "Campo personalizado 3"
        JaudioFieldKey.CUSTOM4 -> "Campo personalizado 4"
        JaudioFieldKey.CUSTOM5 -> "Campo personalizado 5"
        else -> field.toString()
    }

    /**
     * Separa las entradas entre escribibles (no están en el baúl privado cifrado) y omitidas.
     * Devuelve (entradasSeguras, omitidasDelBaúl).
     */
    private fun filtrarNoVault(
        entries: List<Pair<String, Map<JaudioFieldKey, String>>>
    ): Pair<List<Pair<String, Map<JaudioFieldKey, String>>>, Int> {
        val seguras = mutableListOf<Pair<String, Map<JaudioFieldKey, String>>>()
        var omitidas = 0
        for ((path, cambios) in entries) {
            if (path.isBlank()) continue
            if (VaultCryptoStore.isVaultFile(this, File(path))) {
                omitidas++
                continue
            }
            seguras.add(path to cambios)
        }
        return Pair(seguras, omitidas)
    }

    companion object {
        private const val TAG = "BatchTagEditor"

        private val batchTagFields = listOf(
            JaudioFieldKey.TITLE,
            JaudioFieldKey.ARTIST,
            JaudioFieldKey.ALBUM,
            JaudioFieldKey.GENRE,
            JaudioFieldKey.YEAR,
            JaudioFieldKey.BPM,
            JaudioFieldKey.COMMENT,
            JaudioFieldKey.CUSTOM1,
            JaudioFieldKey.CUSTOM2,
            JaudioFieldKey.CUSTOM3,
            JaudioFieldKey.CUSTOM4,
            JaudioFieldKey.CUSTOM5
        )

        const val EXTRA_PATHS = "batch_tag_paths"
        const val EXTRA_TITLES = "batch_tag_titles"
        const val EXTRA_URIS = "batch_tag_uris"

        fun intent(context: Context, paths: List<String>, titles: List<String>): Intent {
            return Intent(context, BatchTagEditorActivity::class.java).apply {
                putStringArrayListExtra(EXTRA_PATHS, paths.toCollection(ArrayList()))
                putStringArrayListExtra(EXTRA_TITLES, titles.toCollection(ArrayList()))
            }
        }

        /** A8: variante con URIs de MediaStore para poder escribir por SAF en Android 11+. */
        fun intent(
            context: Context,
            paths: List<String>,
            titles: List<String>,
            uris: List<Uri>
        ): Intent = intent(context, paths, titles).apply {
            putStringArrayListExtra(EXTRA_URIS, uris.map { it.toString() }.toCollection(ArrayList()))
        }
    }
}

/** Adaptador simple: lista de archivos con checkbox para seleccionar/deseleccionar del lote. */
private class BatchFileAdapter(
    context: Context,
    private val paths: List<String>,
    private val titles: List<String>,
    private val selected: MutableSet<String>
) : ArrayAdapter<String>(context, 0, paths) {

    override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
        val view = convertView ?: LayoutInflater.from(parent.context)
            .inflate(android.R.layout.simple_list_item_multiple_choice, parent, false)
        val path = paths[position]
        val title = titles[position]
        val cb = view as CheckBox
        cb.text = if (titles[position].isNotEmpty()) title else File(path).name
        cb.isChecked = selected.contains(path)
        cb.setOnCheckedChangeListener { _, isChecked ->
            if (isChecked) selected.add(path) else selected.remove(path)
        }
        return view
    }
}