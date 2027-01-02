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
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.CheckBox
import android.widget.Toast
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.RequiresApi
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.widget.doAfterTextChanged
import code.name.monkey.appthemehelper.util.VersionUtils
import code.name.monkey.retromusic.service.vault.VaultCryptoStore
import code.name.monkey.retromusic.service.tagflow.TagSnapshot
import code.name.monkey.retromusic.service.tagflow.TagSnapshotCapture
import code.name.monkey.retromusic.service.tagflow.TagSnapshotStore
import code.name.monkey.retromusic.model.AudioTagInfo
import code.name.monkey.retromusic.R
import code.name.monkey.retromusic.util.TitleCleaner
import code.name.monkey.retromusic.service.tagclean.TitleCleanEngine
import code.name.monkey.retromusic.databinding.ActivityBatchTagEditorBinding
import code.name.monkey.retromusic.extensions.showToast
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jaudiotagger.audio.AudioFileIO
import org.jaudiotagger.tag.FieldKey as JaudioFieldKey
import org.jaudiotagger.tag.KeyNotFoundException
import org.jaudiotagger.tag.id3.AbstractID3v2Frame
import org.jaudiotagger.tag.id3.framebody.FrameBodyTXXX
import org.koin.android.ext.android.inject
import java.io.File
import java.util.LinkedHashMap

/**
 * A4 — Editor de tags por lotes.
 *
 * Recibe una lista de rutas (`EXTRA_PATHS`) y permite editar varios archivos a la vez:
 * 1. El usuario marca archivos para el lote o toca «Editar» en una fila para editar sólo esa ruta.
 * 2. Abre un diálogo con los campos a cambiar (título, artista, álbum, género, año).
 *    Sólo se escriben campos editados, vaciados manualmente o marcados para limpiar.
 * 3. Muestra un preview del diff antes/aplicar.
 * 4. Al confirmar, escribe con [TagWriter] y guarda un snapshot para [deshacer].
 *
 * Ningún archivo se modifica sin que el usuario vea y confirme el preview.
 */
class BatchTagEditorActivity : AppCompatActivity() {

    private lateinit var binding: ActivityBatchTagEditorBinding
    private lateinit var adapter: BatchFileAdapter
    private val snapshotStore by inject<TagSnapshotStore>()
    private var persistentUndoSnapshots: List<TagSnapshot> = emptyList()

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
                    Log.e(TAG, "SAF: no se pudo copiar el archivo (${e.javaClass.simpleName})")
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
                    persistentUndoSnapshots = emptyList()
                    lifecycleScope.launch { snapshotStore.clear() }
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
        val suppliedTitles = intent.getStringArrayListExtra(EXTRA_TITLES)
        songTitles = songPaths.mapIndexed { index, path ->
            suppliedTitles?.getOrNull(index).orEmpty().ifBlank { File(path).name }
        }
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
        if (songPaths.any { path ->
                path.isNotBlank() && VaultCryptoStore.isVaultPath(this, path)
            }
        ) {
            showToast(R.string.tag_editor_vault_blocked, Toast.LENGTH_LONG)
            finish()
            return
        }

        binding.toolbar.setNavigationOnClickListener { finish() }
        binding.toolbar.title = getString(R.string.batch_tag_title, songPaths.size)

        adapter = BatchFileAdapter(
            paths = songPaths,
            titles = songTitles,
            selected = selectedPaths,
            onSelectionChanged = { updateSelectionSummary() },
            onEdit = { path -> openEditDialog(listOf(path)) }
        )
        binding.listFiles.layoutManager = LinearLayoutManager(this)
        binding.listFiles.adapter = adapter
        updateSelectionSummary()

        binding.btnSelectAll.setOnClickListener {
            if (selectedPaths.size == songPaths.size) {
                selectedPaths.clear()
            } else {
                selectedPaths.clear()
                selectedPaths.addAll(songPaths)
            }
            adapter.notifyDataSetChanged()
            updateSelectionSummary()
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
        binding.btnCleanRules.setOnClickListener { TitleCleanRulesDialog.show(this) }
        loadPersistentUndo()
        updateUndoButton()
    }

    /**
     * A1 — Previsualiza y aplica la limpieza de títulos con las reglas del usuario
     * ([TitleCleaner.cleanForTag]: basura, versiones activadas, frases propias, excepciones y
     * «feat.» → artista). Nada se escribe sin el preview y siempre queda undo persistente.
     */
    private fun previewCleanTitles() {
        if (selectedPaths.isEmpty()) {
            showToast(R.string.batch_tag_empty_selection, Toast.LENGTH_SHORT)
            return
        }

        val rules = TitleCleaner.rules
        val changes = LinkedHashMap<String, Map<JaudioFieldKey, String>>()
        val lines = mutableListOf<String>()
        var protectedCount = 0
        for (path in selectedPaths) {
            val tags = readTags(path)
            val current = tags[JaudioFieldKey.TITLE] ?: ""
            if (current.isBlank()) continue
            val result = TitleCleaner.cleanForTag(current, rules)
            if (result.protectedByException) protectedCount++
            if (!result.changed) continue
            val fields = LinkedHashMap<JaudioFieldKey, String>()
            if (result.title != current) fields[JaudioFieldKey.TITLE] = result.title
            val currentArtist = tags[JaudioFieldKey.ARTIST] ?: ""
            val newArtist = TitleCleanEngine.mergeArtist(currentArtist, result.featuredArtists)
            if (result.featuredArtists.isNotEmpty() && newArtist != currentArtist.trim()) {
                fields[JaudioFieldKey.ARTIST] = newArtist
            }
            if (fields.isEmpty()) continue
            changes[path] = fields
            val line = StringBuilder("• ${File(path).name}\n    $current → ${result.title}")
            fields[JaudioFieldKey.ARTIST]?.let { artist ->
                line.append("\n    ").append(getString(R.string.tag_clean_preview_artist, currentArtist, artist))
            }
            lines += line.toString()
        }

        if (changes.isEmpty()) {
            AlertDialog.Builder(this)
                .setTitle(R.string.batch_tag_clean_preview_title)
                .setMessage(
                    if (protectedCount > 0) getString(R.string.tag_clean_nothing_protected, protectedCount)
                    else getString(R.string.batch_tag_nothing_to_clean)
                )
                .setNegativeButton(android.R.string.ok, null)
                .setNeutralButton(R.string.tag_clean_rules_button) { _, _ ->
                    TitleCleanRulesDialog.show(this) { previewCleanTitles() }
                }
                .show()
            return
        }

        val header = getString(R.string.tag_clean_preview_count, changes.size) +
            if (protectedCount > 0) "\n" + getString(R.string.tag_clean_preview_protected, protectedCount) else ""
        AlertDialog.Builder(this)
            .setTitle(R.string.batch_tag_clean_preview_title)
            .setMessage(header + "\n\n" + lines.joinToString("\n"))
            .setNegativeButton(R.string.action_cancel, null)
            .setNeutralButton(R.string.tag_clean_rules_button) { _, _ ->
                TitleCleanRulesDialog.show(this) { previewCleanTitles() }
            }
            .setPositiveButton(R.string.batch_tag_clean_apply) { _, _ ->
                applyCleanedTitles(changes)
            }
            .show()
    }

    /** Escribe los cambios por archivo; guarda snapshot para que Deshacer siga funcionando. */
    private fun applyCleanedTitles(changes: Map<String, Map<JaudioFieldKey, String>>) {
        lifecycleScope.launch {
            val snapshots = createPersistentUndo(changes.keys.toList())
            if (snapshots == null) {
                showToast(R.string.batch_tag_backup_error, Toast.LENGTH_LONG)
                return@launch
            }
            if (snapshots.isNotEmpty()) installUndoSnapshot(snapshots)
            applyCleanedTitlesWithSnapshots(changes)
        }
    }

    private fun applyCleanedTitlesWithSnapshots(changes: Map<String, Map<JaudioFieldKey, String>>) {
        val entries = changes.entries.map { (path, fields) -> path to fields }
        if (VersionUtils.hasR()) {
            writeBatchViaSaf(entries, BatchSafAction.CLEAN)
            return
        }

        lifecycleScope.launch {
            val writeSucceeded = withContext(Dispatchers.IO) {
                var allSucceeded = true
                for ((path, fields) in changes) {
                    if (path.isBlank() || VaultCryptoStore.isVaultPath(this@BatchTagEditorActivity, path)) {
                        allSucceeded = false
                        continue
                    }
                    val info = code.name.monkey.retromusic.model.AudioTagInfo(
                        filePaths = listOf(path),
                        fieldKeyValueMap = fields,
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

    /** Abre el diálogo para los destinos indicados; los campos vacíos no se escriben. */
    private fun openEditDialog(targetPaths: List<String> = selectedPaths.toList()) {
        if (targetPaths.isEmpty()) {
            showToast(R.string.batch_tag_empty_selection, Toast.LENGTH_SHORT)
            return
        }
        val view = LayoutInflater.from(this).inflate(R.layout.dialog_batch_tag_edit, null, false)
        val etTitle = view.findViewById<android.widget.EditText>(R.id.et_batch_title)
        val etArtist = view.findViewById<android.widget.EditText>(R.id.et_batch_artist)
        val etAlbum = view.findViewById<android.widget.EditText>(R.id.et_batch_album)
        val etGenre = view.findViewById<android.widget.EditText>(R.id.et_batch_genre)
        val etYear = view.findViewById<android.widget.EditText>(R.id.et_batch_year)
        val etBpm = view.findViewById<android.widget.EditText>(R.id.et_batch_bpm)
        val etKey = view.findViewById<android.widget.EditText>(R.id.et_batch_key)
        val etTrackTotal = view.findViewById<android.widget.EditText>(R.id.et_batch_track_total)
        val etDiscTotal = view.findViewById<android.widget.EditText>(R.id.et_batch_disc_total)
        val etRecordLabel = view.findViewById<android.widget.EditText>(R.id.et_batch_record_label)
        val etLyricist = view.findViewById<android.widget.EditText>(R.id.et_batch_lyricist)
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
        val fieldInputs = LinkedHashMap<JaudioFieldKey, android.widget.EditText>().apply {
            put(JaudioFieldKey.TITLE, etTitle)
            put(JaudioFieldKey.ARTIST, etArtist)
            put(JaudioFieldKey.ALBUM, etAlbum)
            put(JaudioFieldKey.GENRE, etGenre)
            put(JaudioFieldKey.YEAR, etYear)
            put(JaudioFieldKey.BPM, etBpm)
            put(JaudioFieldKey.KEY, etKey)
            put(JaudioFieldKey.TRACK_TOTAL, etTrackTotal)
            put(JaudioFieldKey.DISC_TOTAL, etDiscTotal)
            put(JaudioFieldKey.RECORD_LABEL, etRecordLabel)
            put(JaudioFieldKey.LYRICIST, etLyricist)
            put(JaudioFieldKey.COMMENT, etComment)
            customFieldKeys.forEachIndexed { index, field -> put(field, customFields[index]) }
        }
        val extraInputs = linkedMapOf(
            "COPYRIGHT" to view.findViewById<android.widget.EditText>(R.id.et_batch_copyright)
        )
        val replayInputs = linkedMapOf(
            "REPLAYGAIN_TRACK_GAIN" to view.findViewById<android.widget.EditText>(R.id.et_batch_replaygain_track_gain),
            "REPLAYGAIN_TRACK_PEAK" to view.findViewById<android.widget.EditText>(R.id.et_batch_replaygain_track_peak),
            "REPLAYGAIN_ALBUM_GAIN" to view.findViewById<android.widget.EditText>(R.id.et_batch_replaygain_album_gain),
            "REPLAYGAIN_ALBUM_PEAK" to view.findViewById<android.widget.EditText>(R.id.et_batch_replaygain_album_peak)
        )
        val clearFields = mutableSetOf<JaudioFieldKey>()
        val clearExtraFields = mutableSetOf<String>()
        val clearReplayFields = mutableSetOf<String>()
        fieldInputs.forEach { (field, input) ->
            input.doAfterTextChanged { text ->
                if (!text.isNullOrBlank()) clearFields.remove(field)
            }
        }
        (extraInputs + replayInputs).forEach { (key, input) ->
            input.doAfterTextChanged { text ->
                if (!text.isNullOrBlank()) {
                    clearExtraFields.remove(key)
                    clearReplayFields.remove(key)
                }
            }
        }
        view.findViewById<android.widget.Button>(R.id.btn_batch_clear_fields).setOnClickListener {
            showClearFieldsDialog(fieldInputs, clearFields)
        }
        view.findViewById<android.widget.Button>(R.id.btn_batch_clear_extra_fields).setOnClickListener {
            showClearLiteralFieldsDialog(extraInputs + replayInputs, clearExtraFields, clearReplayFields)
        }

        val firstPath = targetPaths.first()
        val firstTags = readTags(firstPath)
        val firstSnapshot = TagSnapshotCapture.capture(File(firstPath))
        etTitle.setText(firstTags[JaudioFieldKey.TITLE] ?: "")
        etArtist.setText(firstTags[JaudioFieldKey.ARTIST] ?: "")
        etAlbum.setText(firstTags[JaudioFieldKey.ALBUM] ?: "")
        etGenre.setText(firstTags[JaudioFieldKey.GENRE] ?: "")
        etYear.setText(firstTags[JaudioFieldKey.YEAR] ?: "")
        etBpm.setText(firstTags[JaudioFieldKey.BPM] ?: "")
        etKey.setText(firstTags[JaudioFieldKey.KEY] ?: "")
        etTrackTotal.setText(firstTags[JaudioFieldKey.TRACK_TOTAL] ?: "")
        etDiscTotal.setText(firstTags[JaudioFieldKey.DISC_TOTAL] ?: "")
        etRecordLabel.setText(firstTags[JaudioFieldKey.RECORD_LABEL] ?: "")
        etLyricist.setText(firstTags[JaudioFieldKey.LYRICIST] ?: "")
        etComment.setText(firstTags[JaudioFieldKey.COMMENT] ?: "")
        customFields.forEachIndexed { index, editText ->
            editText.setText(firstTags[customFieldKeys[index]] ?: "")
        }
        extraInputs["COPYRIGHT"]?.setText(firstSnapshot?.extraValues()?.get("COPYRIGHT").orEmpty())
        replayInputs.forEach { (key, input) ->
            input.setText(firstSnapshot?.replayGainValues()?.get(key).orEmpty())
        }

        val initialFieldValues = fieldInputs.mapValues { (_, input) -> input.text.toString() }
        val initialExtraValues = extraInputs.mapValues { (_, input) -> input.text.toString() }
        val initialReplayValues = replayInputs.mapValues { (_, input) -> input.text.toString().trim() }

        AlertDialog.Builder(this)
            .setTitle(
                if (targetPaths.size == 1) R.string.batch_tag_edit_title_single
                else R.string.batch_tag_edit_title
            )
            .setMessage(
                if (targetPaths.size > 1) {
                    getString(R.string.batch_tag_edit_batch_hint, targetPaths.size)
                } else {
                    null
                }
            )
            .setView(view)
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(R.string.batch_tag_apply) { _, _ ->
                val fieldEvaluation = BatchTagEditEvaluator.evaluate(
                    values = fieldInputs.mapValues { (_, input) -> input.text.toString() },
                    initialValues = initialFieldValues,
                    clearFields = clearFields
                )
                val extraEvaluation = BatchTagEditEvaluator.evaluate(
                    values = extraInputs.mapValues { (_, input) -> input.text.toString() },
                    initialValues = initialExtraValues,
                    clearFields = clearExtraFields
                )
                val replayEvaluation = BatchTagEditEvaluator.evaluate(
                    values = replayInputs.mapValues { (_, input) -> input.text.toString().trim() },
                    initialValues = initialReplayValues,
                    clearFields = clearReplayFields,
                    normalize = { key, raw ->
                        if (key.endsWith("GAIN")) {
                            code.name.monkey.retromusic.util.ReplayGainFormatter.normalizarGain(raw)
                        } else {
                            code.name.monkey.retromusic.util.ReplayGainFormatter.normalizarPeak(raw)
                        }
                    }
                )
                val invalidReplayField = replayEvaluation.invalidField
                if (invalidReplayField != null) {
                    val message = if (invalidReplayField.endsWith("GAIN")) {
                        R.string.replaygain_track_gain_invalid
                    } else {
                        R.string.replaygain_track_peak_invalid
                    }
                    showToast(message, Toast.LENGTH_LONG)
                    return@setPositiveButton
                }
                val changes = fieldEvaluation.changes
                val extraChanges = extraEvaluation.changes
                val replayChanges = replayEvaluation.changes
                if (changes.isEmpty() && extraChanges.isEmpty() && replayChanges.isEmpty()) {
                    showToast(R.string.batch_tag_no_changes, Toast.LENGTH_SHORT)
                    return@setPositiveButton
                }
                showPreviewDialog(
                    changes,
                    etTitle.text.toString(),
                    etArtist.text.toString(),
                    etAlbum.text.toString(),
                    etGenre.text.toString(),
                    etYear.text.toString(),
                    extraChanges,
                    replayChanges,
                    targetPaths
                )
            }
            .show()
    }

    private fun showClearLiteralFieldsDialog(
        inputs: Map<String, android.widget.EditText>,
        clearExtraFields: MutableSet<String>,
        clearReplayFields: MutableSet<String>
    ) {
        val fields = inputs.keys.toList()
        val selected = (clearExtraFields + clearReplayFields).toMutableSet()
        val checked = BooleanArray(fields.size) { index -> fields[index] in selected }
        AlertDialog.Builder(this)
            .setTitle(R.string.batch_tag_clear_extra_fields)
            .setMultiChoiceItems(fields.toTypedArray(), checked) { _, index, isChecked ->
                val field = fields[index]
                if (isChecked) selected += field else selected -= field
            }
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(R.string.batch_tag_clear_fields_apply) { _, _ ->
                clearExtraFields.clear()
                clearReplayFields.clear()
                selected.forEach { field ->
                    if (field == "COPYRIGHT") clearExtraFields += field else clearReplayFields += field
                    inputs[field]?.setText("")
                }
            }
            .show()
    }

    private fun showClearFieldsDialog(
        fieldInputs: Map<JaudioFieldKey, android.widget.EditText>,
        clearFields: MutableSet<JaudioFieldKey>
    ) {
        val fields = fieldInputs.keys.toList()
        val selected = clearFields.toMutableSet()
        val checked = BooleanArray(fields.size) { index -> fields[index] in clearFields }
        AlertDialog.Builder(this)
            .setTitle(R.string.batch_tag_clear_fields_title)
            .setMultiChoiceItems(fields.map(::fieldName).toTypedArray(), checked) { _, index, isChecked ->
                val field = fields[index]
                if (isChecked) selected += field else selected -= field
            }
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(R.string.batch_tag_clear_fields_apply) { _, _ ->
                clearFields.clear()
                clearFields.addAll(selected)
                selected.forEach { field -> fieldInputs[field]?.setText("") }
            }
            .show()
    }

    /** Muestra el preview del diff para cada archivo seleccionado. */
    private fun showPreviewDialog(
        changes: Map<JaudioFieldKey, String>,
        newTitle: String, newArtist: String, newAlbum: String, newGenre: String, newYear: String,
        extraChanges: Map<String, String>,
        replayChanges: Map<String, String>,
        targetPaths: List<String>
    ) {
        val lines = mutableListOf<String>()
        for (path in targetPaths) {
            val current = readTags(path)
            val fileName = File(path).name
            val sb = StringBuilder("• $fileName\n")
            var changed = false
            for ((field, newValue) in changes) {
                val currentValue = current[field] ?: ""
                if (currentValue != newValue) {
                    val displayedValue = newValue.ifEmpty { getString(R.string.batch_tag_empty_value) }
                    sb.append("    ${fieldName(field)}: \"$currentValue\" → \"$displayedValue\"\n")
                    changed = true
                }
            }
            for ((field, newValue) in extraChanges + replayChanges) {
                val currentValue = readLiteralTag(path, field).orEmpty()
                if (currentValue != newValue) {
                    val displayedValue = newValue.ifEmpty { getString(R.string.batch_tag_empty_value) }
                    sb.append("    $field: \"$currentValue\" → \"$displayedValue\"\n")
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
                applyChanges(
                    changes,
                    newTitle,
                    newArtist,
                    newAlbum,
                    newGenre,
                    newYear,
                    extraChanges,
                    replayChanges,
                    targetPaths
                )
            }
            .show()
    }

    /** Escribe los cambios en los destinos confirmados y guarda snapshot para undo. */
    private fun applyChanges(
        changes: Map<JaudioFieldKey, String>,
        newTitle: String, newArtist: String, newAlbum: String, newGenre: String, newYear: String,
        extraChanges: Map<String, String>,
        replayChanges: Map<String, String>,
        targetPaths: List<String>
    ) {
        lifecycleScope.launch {
            val snapshots = createPersistentUndo(targetPaths)
            if (snapshots == null) {
                showToast(R.string.batch_tag_backup_error, Toast.LENGTH_LONG)
                return@launch
            }
            if (snapshots.isNotEmpty()) installUndoSnapshot(snapshots)
            applyChangesWithSnapshots(changes, extraChanges, replayChanges, targetPaths)
        }
    }

    private fun applyChangesWithSnapshots(
        changes: Map<JaudioFieldKey, String>,
        extraChanges: Map<String, String>,
        replayChanges: Map<String, String>,
        targetPaths: List<String>
    ) {
        val fieldKeyValueMap = LinkedHashMap<JaudioFieldKey, String>()
        for ((field, value) in changes) {
            fieldKeyValueMap[field] = value
        }

        val entries = BatchTagEditEvaluator.entriesFor(targetPaths, fieldKeyValueMap)

        if (VersionUtils.hasR()) {
            writeBatchViaSaf(entries, BatchSafAction.APPLY, replayChanges, extraChanges)
            return
        }

        val (safeEntries, omitidas) = filtrarNoVault(entries)
        if (safeEntries.isEmpty()) {
            if (entries.isNotEmpty()) {
                showToast(R.string.tag_editor_vault_blocked, Toast.LENGTH_LONG)
            }
            return
        }
        if (omitidas > 0) {
            showToast(getString(R.string.tag_editor_vault_mixed, omitidas), Toast.LENGTH_SHORT)
        }

        lifecycleScope.launch {
            val writeSucceeded = withContext(Dispatchers.IO) {
                var allSucceeded = true
                for ((path, targetChanges) in safeEntries) {
                    val info = code.name.monkey.retromusic.model.AudioTagInfo(
                        filePaths = listOf(path),
                        fieldKeyValueMap = targetChanges,
                        artworkInfo = null,
                        replayGainExtraValues = replayChanges.takeIf { it.isNotEmpty() },
                        replayGainDeleteMissing = replayChanges.values.any { it.isEmpty() },
                        extraFieldValues = extraChanges.takeIf { it.isNotEmpty() },
                        extraFieldDeleteMissing = extraChanges.values.any { it.isEmpty() }
                    )
                    val fileSucceeded = TagWriter.writeTagsToFiles(this@BatchTagEditorActivity, info)
                    allSucceeded = fileSucceeded && allSucceeded
                }
                allSucceeded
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
        if (path.isBlank() || VaultCryptoStore.isVaultPath(this, path)) return null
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
            Log.e(TAG, "No se pudo resolver el Uri del audio (${e.javaClass.simpleName})")
            null
        }
    }

    /**
     * A8: escribe por SAF un lote con cambios (posiblemente distintos por archivo).
     * Prepara copias con tags en cache y pide permiso a MediaStore antes de tocar los originales.
     */
    @RequiresApi(Build.VERSION_CODES.R)
    private fun writeBatchViaSaf(
        entries: List<Pair<String, Map<JaudioFieldKey, String>>>,
        action: BatchSafAction,
        replayChanges: Map<String, String> = emptyMap(),
        extraChanges: Map<String, String> = emptyMap()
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
                        fileUris = listOf(uri),
                        replayGainExtraValues = replayChanges.takeIf { it.isNotEmpty() },
                        replayGainDeleteMissing = replayChanges.values.any { it.isEmpty() },
                        extraFieldValues = extraChanges.takeIf { it.isNotEmpty() },
                        extraFieldDeleteMissing = extraChanges.values.any { it.isEmpty() }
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
        if (persistentUndoSnapshots.isNotEmpty()) {
            performPersistentUndo()
            return
        }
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

    private fun loadPersistentUndo() {
        lifecycleScope.launch {
            val snapshots = withContext(Dispatchers.IO) { snapshotStore.latest() }
            installUndoSnapshot(snapshots)
        }
    }

    private suspend fun createPersistentUndo(paths: List<String>): List<TagSnapshot>? =
        withContext(Dispatchers.IO) {
            val safePaths = paths.filter { path ->
                path.isNotBlank() && !VaultCryptoStore.isVaultPath(
                    this@BatchTagEditorActivity,
                    path
                )
            }
            if (safePaths.isEmpty()) return@withContext emptyList()
            val snapshots = mutableListOf<TagSnapshot>()
            for (path in safePaths) {
                val snapshot = TagSnapshotCapture.capture(File(path))
                    ?: return@withContext null
                snapshots += snapshot
            }
            if (!snapshotStore.save(snapshots)) return@withContext null
            snapshots
        }

    private fun installUndoSnapshot(snapshots: List<TagSnapshot>) {
        persistentUndoSnapshots = snapshots
        undoSnapshot.clear()
        snapshots.forEach { snapshot ->
            undoSnapshot[snapshot.path] = LinkedHashMap(snapshot.standardValues())
        }
        updateUndoButton()
    }

    private fun performPersistentUndo() {
        val snapshots = persistentUndoSnapshots
        lifecycleScope.launch {
            if (VersionUtils.hasR()) {
                writePersistentUndoViaSaf(snapshots)
                return@launch
            }
            val safeSnapshots = snapshots.filterNot { snapshot ->
                VaultCryptoStore.isVaultPath(this@BatchTagEditorActivity, snapshot.path)
            }
            if (safeSnapshots.isEmpty()) {
                showToast(R.string.tag_editor_vault_blocked, Toast.LENGTH_LONG)
                return@launch
            }
            val result = withContext(Dispatchers.IO) {
                val remaining = snapshots.filter { snapshot ->
                    VaultCryptoStore.isVaultPath(this@BatchTagEditorActivity, snapshot.path)
                }.toMutableList()
                var restored = 0
                for (snapshot in safeSnapshots) {
                    if (snapshot.artworkCaptured && snapshot.artworkBytes() == null) {
                        remaining += snapshot
                        continue
                    }
                    val info = AudioTagInfo(
                        filePaths = listOf(snapshot.path),
                        fieldKeyValueMap = snapshot.standardValues(),
                        artworkInfo = null,
                        replayGainExtraValues = snapshot.replayGainValues(),
                        replayGainDeleteMissing = true,
                        extraFieldValues = snapshot.extraValues(),
                        extraFieldDeleteMissing = true,
                        artworkBytes = snapshot.artworkBytes(),
                        artworkMimeTypes = snapshot.artworkMimeTypes(),
                        artworkReplace = snapshot.artworkCaptured
                    )
                    if (TagWriter.writeTagsToFiles(this@BatchTagEditorActivity, info)) {
                        restored++
                    } else {
                        remaining += snapshot
                    }
                }
                restored to remaining
            }
            withContext(Dispatchers.Main) {
                persistentUndoSnapshots = result.second
                undoSnapshot.clear()
                result.second.forEach { snapshot ->
                    undoSnapshot[snapshot.path] = LinkedHashMap(snapshot.standardValues())
                }
                if (result.second.isEmpty()) {
                    snapshotStore.clear()
                } else {
                    snapshotStore.save(result.second)
                }
                adapter.notifyDataSetChanged()
                updateUndoButton()
                if (result.first > 0) {
                    showToast(R.string.batch_tag_undone, Toast.LENGTH_SHORT)
                } else {
                    showToast(R.string.could_not_write_tags_to_file, Toast.LENGTH_LONG)
                }
            }
        }
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private fun writePersistentUndoViaSaf(snapshots: List<TagSnapshot>) {
        lifecycleScope.launch {
            val safeSnapshots = snapshots.filterNot { snapshot ->
                VaultCryptoStore.isVaultPath(this@BatchTagEditorActivity, snapshot.path)
            }
            if (safeSnapshots.isEmpty()) {
                showToast(R.string.tag_editor_vault_blocked, Toast.LENGTH_LONG)
                return@launch
            }
            val pending = withContext(Dispatchers.IO) {
                val pairs = mutableListOf<Pair<Uri, File>>()
                for (snapshot in safeSnapshots) {
                    if (snapshot.artworkCaptured && snapshot.artworkBytes() == null) continue
                    val uri = resolveUri(snapshot.path) ?: continue
                    val info = AudioTagInfo(
                        filePaths = listOf(snapshot.path),
                        fieldKeyValueMap = snapshot.standardValues(),
                        artworkInfo = null,
                        fileUris = listOf(uri),
                        replayGainExtraValues = snapshot.replayGainValues(),
                        replayGainDeleteMissing = true,
                        extraFieldValues = snapshot.extraValues(),
                        extraFieldDeleteMissing = true,
                        artworkBytes = snapshot.artworkBytes(),
                        artworkMimeTypes = snapshot.artworkMimeTypes(),
                        artworkReplace = snapshot.artworkCaptured
                    )
                    val files = TagWriter.writeTagsToFilesR(this@BatchTagEditorActivity, info)
                    val cache = files.firstOrNull() ?: continue
                    pairs += uri to cache
                }
                pairs
            }
            if (pending.size != safeSnapshots.size) {
                pending.forEach { it.second.delete() }
                showToast(R.string.could_not_write_tags_to_file, Toast.LENGTH_LONG)
                return@launch
            }
            pendingSafAction = BatchSafAction.UNDO
            pendingSafPairs = pending
            pendingSafPaths = safeSnapshots.map { it.path }
            val request = MediaStore.createWriteRequest(
                contentResolver,
                pending.map { it.first }
            )
            safLauncher.launch(IntentSenderRequest.Builder(request).build())
        }
    }

    private fun updateSelectionSummary() {
        binding.toolbar.subtitle = getString(
            R.string.batch_tag_selection_count,
            selectedPaths.size,
            songPaths.size
        )
        binding.btnSelectAll.setText(
            if (selectedPaths.size == songPaths.size) {
                R.string.batch_tag_clear_selection
            } else {
                R.string.batch_tag_select_all
            }
        )
    }

    private fun updateUndoButton() {
        binding.btnUndo.isEnabled = undoSnapshot.isNotEmpty() || persistentUndoSnapshots.isNotEmpty()
    }

    private fun readLiteralTag(path: String, key: String): String? {
        return try {
            val tag = AudioFileIO.read(File(path)).tagOrCreateAndSetDefault
            val candidates = if (key == "COPYRIGHT") listOf(key, "TCOP") else listOf(key)
            for (candidate in candidates) {
                val direct = runCatching { tag.getFirst(candidate) }.getOrNull()
                if (direct != null) return direct
            }
            for (field in tag.getFields("TXXX")) {
                val body = (field as? AbstractID3v2Frame)?.body as? FrameBodyTXXX ?: continue
                if (body.description.equals(key, ignoreCase = true)) return body.text
            }
            null
        } catch (e: Exception) {
            null
        }
    }

    /** Lee los tags actuales de un archivo. */
    private fun readTags(path: String): Map<JaudioFieldKey, String> {
        if (path.isBlank() || VaultCryptoStore.isVaultPath(this, path)) return emptyMap()
        return try {
            val tag = AudioFileIO.read(File(path)).tagOrCreateAndSetDefault
            batchTagFields.mapNotNull { field ->
                try {
                    field to (tag.getFirst(field) ?: "")
                } catch (_: KeyNotFoundException) {
                    null
                } catch (e: Exception) {
                    Log.e(TAG, "Could not read tag field (${e.javaClass.simpleName})")
                    null
                }
            }.toMap()
        } catch (e: Exception) {
            Log.e(TAG, "Could not read tags (${e.javaClass.simpleName})")
            emptyMap()
        }
    }

    private fun fieldName(field: JaudioFieldKey): String = when (field) {
        JaudioFieldKey.TITLE -> "Título"
        JaudioFieldKey.ARTIST -> "Artista"
        JaudioFieldKey.ALBUM -> "Álbum"
        JaudioFieldKey.GENRE -> "Género"
        JaudioFieldKey.YEAR -> "Año"
        JaudioFieldKey.TRACK_TOTAL -> "Total de canciones"
        JaudioFieldKey.DISC_TOTAL -> "Total de discos"
        JaudioFieldKey.RECORD_LABEL -> "Compañía discográfica"
        JaudioFieldKey.LYRICIST -> "Letrista"
        JaudioFieldKey.BPM -> "BPM"
        JaudioFieldKey.KEY -> "Tonalidad"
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
            if (VaultCryptoStore.isVaultPath(this, path)) {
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
            JaudioFieldKey.TRACK_TOTAL,
            JaudioFieldKey.DISC_TOTAL,
            JaudioFieldKey.RECORD_LABEL,
            JaudioFieldKey.LYRICIST,
            JaudioFieldKey.BPM,
            JaudioFieldKey.KEY,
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

/** Lista paginada por RecyclerView: selección de lote y edición individual por fila. */
private class BatchFileAdapter(
    private val paths: List<String>,
    private val titles: List<String>,
    private val selected: MutableSet<String>,
    private val onSelectionChanged: () -> Unit,
    private val onEdit: (String) -> Unit
) : RecyclerView.Adapter<BatchFileAdapter.FileViewHolder>() {

    class FileViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        val checkbox: CheckBox = itemView.findViewById(R.id.batch_file_checkbox)
        val editButton: Button = itemView.findViewById(R.id.btn_batch_edit_file)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): FileViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_batch_file, parent, false)
        return FileViewHolder(view)
    }

    override fun onBindViewHolder(holder: FileViewHolder, position: Int) {
        val path = paths[position]
        holder.checkbox.setOnCheckedChangeListener(null)
        holder.checkbox.text = titles[position].ifBlank { File(path).name }
        holder.checkbox.isChecked = selected.contains(path)
        holder.checkbox.setOnCheckedChangeListener { _, isChecked ->
            if (isChecked) selected.add(path) else selected.remove(path)
            onSelectionChanged()
        }
        holder.editButton.setOnClickListener { onEdit(path) }
    }

    override fun getItemCount(): Int = paths.size
}
