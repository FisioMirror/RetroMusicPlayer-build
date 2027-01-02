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
import android.app.SearchManager
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import android.text.InputType
import android.util.Log
import android.view.LayoutInflater
import android.view.MenuItem
import android.view.animation.OvershootInterpolator
import android.widget.EditText
import android.widget.ImageView
import android.widget.Toast
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.lifecycle.lifecycleScope
import androidx.viewbinding.ViewBinding
import code.name.monkey.appthemehelper.util.VersionUtils
import code.name.monkey.retromusic.R
import code.name.monkey.retromusic.R.drawable
import code.name.monkey.retromusic.activities.base.AbsBaseActivity
import code.name.monkey.retromusic.extensions.accentColor
import code.name.monkey.retromusic.extensions.colorButtons
import code.name.monkey.retromusic.extensions.hideSoftKeyboard
import code.name.monkey.retromusic.extensions.setTaskDescriptionColorAuto
import code.name.monkey.retromusic.extensions.showToast
import code.name.monkey.retromusic.model.ArtworkInfo
import code.name.monkey.retromusic.model.AudioTagInfo
import code.name.monkey.retromusic.repository.Repository
import code.name.monkey.retromusic.service.tagflow.TagSnapshot
import code.name.monkey.retromusic.service.tagflow.TagSnapshotCapture
import code.name.monkey.retromusic.service.tagflow.TagSnapshotStore
import code.name.monkey.retromusic.service.vault.VaultCryptoStore
import code.name.monkey.retromusic.service.vault.VaultSong
import code.name.monkey.retromusic.util.logD
import code.name.monkey.retromusic.util.logE
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jaudiotagger.audio.AudioFile
import org.jaudiotagger.audio.AudioFileIO
import org.jaudiotagger.tag.FieldKey
import org.jaudiotagger.tag.id3.AbstractID3v2Frame
import org.jaudiotagger.tag.id3.framebody.FrameBodyTXXX
import org.koin.android.ext.android.inject
import java.io.File

abstract class AbsTagEditorActivity<VB : ViewBinding> : AbsBaseActivity() {
    abstract val editorImage: ImageView
    val repository by inject<Repository>()

    lateinit var saveFab: MaterialButton
    protected var id: Long = 0
        private set
    private var paletteColorPrimary: Int = 0
    private var songPaths: List<String>? = null
    private var savedSongPaths: List<String>? = null
    private val currentSongPath: String? = null
    private var savedTags: Map<FieldKey, String>? = null
    private var savedArtworkInfo: ArtworkInfo? = null
    private var _binding: VB? = null
    protected val binding: VB get() = _binding!!
    private var cacheFiles = listOf<File>()
    private var individualTagUndoSnapshot: Map<FieldKey, String>? = null
    private var individualExtraUndoSnapshot: Map<String, String>? = null
    private var individualReplayGainUndoSnapshot: Map<String, String>? = null
    private var individualPersistentSnapshot: TagSnapshot? = null
    private val snapshotStore by inject<TagSnapshotStore>()

    /** Marca que el próximo [writeToFiles] exitoso viene del undo individual (SAF, Android R+). */
    private var safUndoPending = false

    abstract val bindingInflater: (LayoutInflater) -> VB

    private lateinit var launcher: ActivityResultLauncher<IntentSenderRequest>

    protected abstract fun loadImageFromFile(selectedFile: Uri?)

    protected val show: AlertDialog
        get() =
            MaterialAlertDialogBuilder(this)
                .setTitle(R.string.update_image)
                .setItems(items.toTypedArray()) { _, position ->
                    when (position) {
                        0 -> startImagePicker()
                        1 -> searchImageOnWeb()
                        2 -> deleteImage()
                        3 -> showPasteArtworkUrl()
                        4 -> confirmClearTags()
                    }
                }
                .setNegativeButton(R.string.action_cancel, null)
                .show()
                .colorButtons()

    internal val albumArtist: String?
        get() {
            return try {
                getAudioFile(songPaths!![0]).tagOrCreateAndSetDefault.getFirst(FieldKey.ALBUM_ARTIST)
            } catch (e: Exception) {
                logE(e)
                null
            }
        }

    protected val songTitle: String?
        get() {
            return try {
                getAudioFile(songPaths!![0]).tagOrCreateAndSetDefault.getFirst(FieldKey.TITLE)
            } catch (e: Exception) {
                logE(e)
                null
            }
        }
    protected val composer: String?
        get() {
            return try {
                getAudioFile(songPaths!![0]).tagOrCreateAndSetDefault.getFirst(FieldKey.COMPOSER)
            } catch (e: Exception) {
                logE(e)
                null
            }
        }

    protected val albumTitle: String?
        get() {
            return try {
                getAudioFile(songPaths!![0]).tagOrCreateAndSetDefault.getFirst(FieldKey.ALBUM)
            } catch (e: Exception) {
                logE(e)
                null
            }
        }

    protected val artistName: String?
        get() {
            return try {
                getAudioFile(songPaths!![0]).tagOrCreateAndSetDefault.getFirst(FieldKey.ARTIST)
            } catch (e: Exception) {
                logE(e)
                null
            }
        }

    protected val albumArtistName: String?
        get() {
            return try {
                getAudioFile(songPaths!![0]).tagOrCreateAndSetDefault.getFirst(FieldKey.ALBUM_ARTIST)
            } catch (e: Exception) {
                logE(e)
                null
            }
        }

    protected val genreName: String?
        get() {
            return try {
                getAudioFile(songPaths!![0]).tagOrCreateAndSetDefault.getFirst(FieldKey.GENRE)
            } catch (e: Exception) {
                logE(e)
                null
            }
        }

    protected val songYear: String?
        get() {
            return try {
                getAudioFile(songPaths!![0]).tagOrCreateAndSetDefault.getFirst(FieldKey.YEAR)
            } catch (e: Exception) {
                logE(e)
                null
            }
        }

    protected val trackNumber: String?
        get() {
            return try {
                getAudioFile(songPaths!![0]).tagOrCreateAndSetDefault.getFirst(FieldKey.TRACK)
            } catch (e: Exception) {
                logE(e)
                null
            }
        }

    protected val discNumber: String?
        get() {
            return try {
                getAudioFile(songPaths!![0]).tagOrCreateAndSetDefault.getFirst(FieldKey.DISC_NO)
            } catch (e: Exception) {
                logE(e)
                null
            }
        }

    protected val trackTotal: String?
        get() = readTagField(FieldKey.TRACK_TOTAL)

    protected val discTotal: String?
        get() = readTagField(FieldKey.DISC_TOTAL)

    protected val recordLabel: String?
        get() = readTagField(FieldKey.RECORD_LABEL)

    protected val lyricist: String?
        get() = readTagField(FieldKey.LYRICIST)

    protected val copyright: String?
        get() = readTagFieldString("COPYRIGHT") ?: readTagFieldString("TCOP")

    protected val lyrics: String?
        get() {
            return try {
                getAudioFile(songPaths!![0]).tagOrCreateAndSetDefault.getFirst(FieldKey.LYRICS)
            } catch (e: Exception) {
                logE(e)
                null
            }
        }

    protected val bpm: String?
        get() = readTagField(FieldKey.BPM)

    protected val comment: String?
        get() = readTagField(FieldKey.COMMENT)

    protected val customTag1: String?
        get() = readTagField(FieldKey.CUSTOM1)

    protected val customTag2: String?
        get() = readTagField(FieldKey.CUSTOM2)

    protected val customTag3: String?
        get() = readTagField(FieldKey.CUSTOM3)

    protected val customTag4: String?
        get() = readTagField(FieldKey.CUSTOM4)

    protected val customTag5: String?
        get() = readTagField(FieldKey.CUSTOM5)

    /** Ganancia ReplayGain del track (ej. "-7.25 dB"). */
    protected val replayGainTrackGain: String?
        get() = readTagFieldString("REPLAYGAIN_TRACK_GAIN")

    /** Pico ReplayGain del track (ej. "0.98"). */
    protected val replayGainTrackPeak: String?
        get() = readTagFieldString("REPLAYGAIN_TRACK_PEAK")

    private fun readTagField(fieldKey: FieldKey): String? {
        return try {
            getAudioFile(songPaths!![0]).tagOrCreateAndSetDefault.getFirst(fieldKey)
        } catch (e: Exception) {
            logE(e)
            null
        }
    }

    /**
     * Lee un campo de tag por su clave literal (útil para campos no estándar como
     * ReplayGain que no tienen [FieldKey] asociado).
     *
     * - En Vorbis comment (FLAC/OGG) la clave es plana y `getFirst(clave)` la encuentra.
     * - En ID3v2 (MP3) los ReplayGain viven en frames `TXXX` con descripción = clave, y
     *   `getFirst(String)` de jaudiotagger no los resuelve por descripción: se recorren los
     *   frames `TXXX` y se compara `description` sin distinguir mayúsculas.
     */
    protected fun readTagFieldString(clave: String): String? {
        return try {
            val tag = getAudioFile(songPaths!![0]).tagOrCreateAndSetDefault
            val directo = try {
                tag.getFirst(clave)
            } catch (_: Exception) {
                null
            }
            if (!directo.isNullOrBlank()) return directo
            for (field in tag.getFields("TXXX")) {
                val body = (field as? AbstractID3v2Frame)?.body as? FrameBodyTXXX ?: continue
                if (body.description.equals(clave, ignoreCase = true)) {
                    val valor = body.text
                    if (!valor.isNullOrBlank()) return valor
                }
            }
            null
        } catch (e: Exception) {
            logE(e)
            null
        }
    }

    protected fun readEmbeddedArtwork(): List<Pair<ByteArray, String>> {
        val path = songPaths?.firstOrNull() ?: return emptyList()
        return try {
            getAudioFile(path).tagOrCreateAndSetDefault.artworkList.mapNotNull { artwork ->
                val bytes = artwork.binaryData
                if (bytes.isEmpty()) null else bytes to artwork.mimeType.orEmpty()
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    protected val albumArt: Bitmap?
        get() {
            try {
                val artworkTag = getAudioFile(songPaths!![0]).tagOrCreateAndSetDefault.firstArtwork
                if (artworkTag != null) {
                    val artworkBinaryData = artworkTag.binaryData
                    return BitmapFactory.decodeByteArray(
                        artworkBinaryData,
                        0,
                        artworkBinaryData.size
                    )
                }
                return null
            } catch (e: Exception) {
                logE(e)
                return null
            }
        }

    private val pickArtworkImage =
        registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            loadImageFromFile(uri)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        _binding = bindingInflater.invoke(layoutInflater)
        setContentView(binding.root)
        setTaskDescriptionColorAuto()

        saveFab = findViewById(R.id.saveTags)
        getIntentExtras()

        songPaths = getSongPaths()
        loadPersistentUndo()
        logD(songPaths?.size)
        if (songPaths!!.isEmpty()) {
            finish()
        }
        setUpViews()
        launcher = registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
            if (it.resultCode == Activity.RESULT_OK) {
                writeToFiles(getSongUris(), cacheFiles)
            }
        }
    }

    private fun setUpViews() {
        setUpFab()
        setUpImageView()
    }

    private lateinit var items: List<String>

    private fun setUpImageView() {
        loadCurrentImage()
        items = listOf(
            getString(R.string.pick_from_local_storage),
            getString(R.string.web_search),
            getString(R.string.remove_cover),
            getString(R.string.tag_editor_paste_artwork_url),
            getString(R.string.tag_editor_remove_tag)
        )
        editorImage.setOnClickListener { show }
    }

    private fun startImagePicker() {
        pickArtworkImage.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    }

    private fun showPasteArtworkUrl() {
        val input = EditText(this).apply {
            hint = getString(R.string.tag_editor_artwork_url_hint)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            setSingleLine(true)
        }
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.tag_editor_paste_artwork_url)
            .setView(input)
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                val uri = Uri.parse(input.text.toString().trim())
                val validScheme = uri.scheme.equals("http", true) || uri.scheme.equals("https", true)
                if (!validScheme || uri.host.isNullOrBlank()) {
                    showToast(R.string.tag_editor_artwork_url_invalid, Toast.LENGTH_LONG)
                } else {
                    loadImageFromFile(uri)
                }
            }
            .show()
            .colorButtons()
    }

    protected abstract fun loadCurrentImage()

    protected abstract fun searchImageOnWeb()

    protected abstract fun deleteImage()

    private fun confirmClearTags() {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.tag_editor_remove_tag)
            .setMessage(R.string.tag_editor_remove_tag_confirm)
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(R.string.tag_editor_remove_tag) { _, _ ->
                val fields = TagSnapshotCapture.standardFields.associateWith { "" }
                val replayGain = TagSnapshotCapture.replayGainFields.associateWith { "" }
                writeValuesToFiles(
                    fields,
                    artworkInfo = null,
                    replayGainExtraValues = replayGain,
                    extraFieldValues = mapOf("COPYRIGHT" to "")
                )
            }
            .show()
            .colorButtons()
    }

    private fun setUpFab() {
        saveFab.accentColor()
        saveFab.apply {
            scaleX = 0f
            scaleY = 0f
            isEnabled = false
            setOnClickListener { save() }
        }
    }

    protected abstract fun save()

    private fun getIntentExtras() {
        val intentExtras = intent.extras
        if (intentExtras != null) {
            id = intentExtras.getLong(EXTRA_ID)
        }
    }

    protected abstract fun getSongPaths(): List<String>

    protected abstract fun getSongUris(): List<Uri>

    /** C1: path del primer archivo del editor, para la identificación por huella. */
    protected fun currentSongPath(): String? = songPaths?.firstOrNull()

    protected fun isVaultEditor(): Boolean {
        if (VaultSong.isVaultId(id)) return true
        val path = currentSongPath() ?: return false
        return path.isNotBlank() && VaultCryptoStore.isVaultPath(this, path)
    }

    protected fun searchWebFor(vararg keys: String) {
        if (isVaultEditor()) {
            showToast(R.string.tag_editor_vault_blocked, Toast.LENGTH_LONG)
            return
        }
        val stringBuilder = StringBuilder()
        for (key in keys) {
            stringBuilder.append(key)
            stringBuilder.append(" ")
        }
        val intent = Intent(Intent.ACTION_WEB_SEARCH)
        intent.putExtra(SearchManager.QUERY, stringBuilder.toString())
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

        startActivity(intent)
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            android.R.id.home -> {
                onBackPressedDispatcher.onBackPressed()
                return true
            }
        }
        return super.onOptionsItemSelected(item)
    }

    protected fun dataChanged() {
        showFab()
    }

    private fun showFab() {
        saveFab.animate().setDuration(500).setInterpolator(OvershootInterpolator()).scaleX(1f)
            .scaleY(1f).start()
        saveFab.isEnabled = true
    }

    private fun hideFab() {
        saveFab.animate().setDuration(500).setInterpolator(OvershootInterpolator()).scaleX(0.0f)
            .scaleY(0.0f).start()
        saveFab.isEnabled = false
    }

    protected fun setImageBitmap(bitmap: Bitmap?, bgColor: Int) {
        if (bitmap == null) {
            editorImage.setImageResource(drawable.default_audio_art)
        } else {
            editorImage.setImageBitmap(bitmap)
        }
        setColors(bgColor)
    }

    protected open fun setColors(color: Int) {
        paletteColorPrimary = color
        saveFab.backgroundTintList = ColorStateList.valueOf(if (color == 0) Color.GRAY else color)
    }

    /**
     * Separa las rutas entre escribibles (no están en el baúl privado cifrado) y omitidas (baúl o ruta
     * nula/vacía). Los URIs se alinean con las rutas seguras por índice, para no romper SAF en Android R+.
     * Devuelve (rutasSeguras, urisAlineadas, omitidasDelBaúl).
     */
    private fun filtrarNoVault(paths: List<String>, uris: List<Uri>): Triple<List<String>, List<Uri>, Int> {
        val seguras = mutableListOf<String>()
        val urisSeguras = mutableListOf<Uri>()
        var omitidas = 0
        for (i in paths.indices) {
            val path = paths[i] ?: continue
            if (path.isBlank()) continue
            if (VaultCryptoStore.isVaultPath(this, path)) {
                omitidas++
                continue
            }
            val uri = uris.getOrNull(i) ?: continue
            seguras.add(path)
            urisSeguras.add(uri)
        }
        return Triple(seguras, urisSeguras, omitidas)
    }

    protected fun writeValuesToFiles(
        fieldKeyValueMap: Map<FieldKey, String>,
        artworkInfo: ArtworkInfo?,
        replayGainExtraValues: Map<String, String>? = null,
        extraFieldValues: Map<String, String>? = null,
        artworkBytes: List<ByteArray>? = null,
        artworkMimeTypes: List<String> = emptyList()
    ) {
        individualTagUndoSnapshot = readIndividualTagSnapshot()
        individualExtraUndoSnapshot = readIndividualExtraSnapshot()
        hideSoftKeyboard()

        hideFab()
        logD(fieldKeyValueMap)

        val paths = songPaths ?: emptyList()
        val uris = getSongUris()
        val (safePaths, safeUris, vaultOmitidas) = filtrarNoVault(paths, uris)
        if (safePaths.isEmpty()) {
            if (paths.isNotEmpty()) {
                showToast(R.string.tag_editor_vault_blocked, Toast.LENGTH_LONG)
            }
            return
        }
        if (vaultOmitidas > 0) {
            showToast(getString(R.string.tag_editor_vault_mixed, vaultOmitidas), Toast.LENGTH_SHORT)
        }

        lifecycleScope.launch {
            val snapshot = withContext(Dispatchers.IO) {
                TagSnapshotCapture.capture(File(safePaths.first()))
            }
            if (snapshot == null) {
                withContext(Dispatchers.Main) {
                    showToast(R.string.tag_automation_backup_error, Toast.LENGTH_LONG)
                    showFab()
                }
                return@launch
            }
            val backupSaved = withContext(Dispatchers.IO) { snapshotStore.save(listOf(snapshot)) }
            if (!backupSaved) {
                withContext(Dispatchers.Main) {
                    showToast(R.string.tag_automation_backup_error, Toast.LENGTH_LONG)
                    showFab()
                }
                return@launch
            }
            individualPersistentSnapshot = snapshot
            individualTagUndoSnapshot = snapshot.standardValues()
            individualExtraUndoSnapshot = snapshot.extraValues()
            individualReplayGainUndoSnapshot = snapshot.replayGainValues()
            if (VersionUtils.hasR()) {
                cacheFiles = TagWriter.writeTagsToFilesR(
                    this@AbsTagEditorActivity, AudioTagInfo(
                        safePaths,
                        fieldKeyValueMap,
                        artworkInfo,
                        safeUris,
                        replayGainExtraValues,
                        replayGainDeleteMissing = replayGainExtraValues != null,
                        extraFieldValues = extraFieldValues,
                        extraFieldDeleteMissing = extraFieldValues != null,
                        artworkBytes = artworkBytes,
                        artworkMimeTypes = artworkMimeTypes,
                        artworkReplace = artworkBytes != null
                    )
                )

                if (cacheFiles.isNotEmpty()) {
                    val pendingIntent =
                        MediaStore.createWriteRequest(contentResolver, getSongUris())
                    launcher.launch(IntentSenderRequest.Builder(pendingIntent).build())
                }
            } else {
                TagWriter.writeTagsToFiles(
                    this@AbsTagEditorActivity, AudioTagInfo(
                        safePaths,
                        fieldKeyValueMap,
                        artworkInfo,
                        null,
                        replayGainExtraValues,
                        replayGainDeleteMissing = replayGainExtraValues != null,
                        extraFieldValues = extraFieldValues,
                        extraFieldDeleteMissing = extraFieldValues != null,
                        artworkBytes = artworkBytes,
                        artworkMimeTypes = artworkMimeTypes,
                        artworkReplace = artworkBytes != null
                    )
                )
            }
        }
    }

    private fun loadPersistentUndo() {
        val path = songPaths?.firstOrNull() ?: return
        val absolutePath = File(path).absolutePath
        lifecycleScope.launch {
            val snapshot = withContext(Dispatchers.IO) {
                snapshotStore.latest().firstOrNull { it.path == absolutePath }
            } ?: return@launch
            individualPersistentSnapshot = snapshot
            individualTagUndoSnapshot = snapshot.standardValues()
            individualExtraUndoSnapshot = snapshot.extraValues()
            individualReplayGainUndoSnapshot = snapshot.replayGainValues()
        }
    }

    private fun readIndividualTagSnapshot(): Map<FieldKey, String>? {
        val path = songPaths?.firstOrNull() ?: return null
        return try {
            val tag = getAudioFile(path).tagOrCreateAndSetDefault
            val fields = listOf(
                FieldKey.TITLE,
                FieldKey.ALBUM,
                FieldKey.ARTIST,
                FieldKey.GENRE,
                FieldKey.YEAR,
                FieldKey.TRACK,
                FieldKey.DISC_NO,
                FieldKey.TRACK_TOTAL,
                FieldKey.DISC_TOTAL,
                FieldKey.RECORD_LABEL,
                FieldKey.LYRICIST,
                FieldKey.LYRICS,
                FieldKey.ALBUM_ARTIST,
                FieldKey.COMPOSER,
                FieldKey.BPM,
                FieldKey.COMMENT,
                FieldKey.CUSTOM1,
                FieldKey.CUSTOM2,
                FieldKey.CUSTOM3,
                FieldKey.CUSTOM4,
                FieldKey.CUSTOM5
            )
            fields.associateWith { field ->
                try {
                    tag.getFirst(field) ?: ""
                } catch (_: Exception) {
                    ""
                }
            }
        } catch (e: Exception) {
            logE(e)
            null
        }
    }

    private fun readIndividualExtraSnapshot(): Map<String, String>? {
        if (songPaths.isNullOrEmpty()) return null
        return try {
            val value = readTagFieldString("COPYRIGHT") ?: readTagFieldString("TCOP")
            mapOf("COPYRIGHT" to value.orEmpty())
        } catch (e: Exception) {
            logE(e)
            null
        }
    }

    protected fun confirmUndoIndividualTagEdit() {
        val persistent = individualPersistentSnapshot
        if (persistent?.artworkCaptured == true && persistent.artworkBytes() == null) {
            showToast(R.string.tag_automation_backup_error, Toast.LENGTH_LONG)
            return
        }
        val snapshot = individualTagUndoSnapshot
        if (snapshot.isNullOrEmpty()) {
            showToast(R.string.batch_tag_nothing_to_undo, android.widget.Toast.LENGTH_SHORT)
            return
        }
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.tag_editor_undo)
            .setMessage(R.string.tag_editor_undo_confirm)
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(R.string.batch_tag_undo_apply) { _, _ ->
                lifecycleScope.launch {
                    val paths = songPaths ?: return@launch
                    val uris = getSongUris()
                    val (safePaths, safeUris, vaultOmitidas) = filtrarNoVault(paths, uris)
                    if (safePaths.isEmpty()) {
                        if (paths.isNotEmpty()) {
                            withContext(Dispatchers.Main) {
                                showToast(R.string.tag_editor_vault_blocked, android.widget.Toast.LENGTH_LONG)
                            }
                        }
                        return@launch
                    }
                    if (vaultOmitidas > 0) {
                        withContext(Dispatchers.Main) {
                            showToast(getString(R.string.tag_editor_vault_mixed, vaultOmitidas), android.widget.Toast.LENGTH_SHORT)
                        }
                    }
                    if (VersionUtils.hasR()) {
                        // A8/scoped storage: el undo en Android 11+ también pasa por SAF
                        // (copia en cache -> MediaStore.createWriteRequest -> copiar al Uri).
                        // Antes escribía directo al archivo y fallaba bajo scoped storage.
                        cacheFiles.forEach { it.delete() }
                        cacheFiles = TagWriter.writeTagsToFilesR(
                            this@AbsTagEditorActivity,
                            AudioTagInfo(
                                filePaths = safePaths,
                                fieldKeyValueMap = snapshot,
                                artworkInfo = null,
                                fileUris = safeUris,
                                extraFieldValues = individualExtraUndoSnapshot,
                                extraFieldDeleteMissing = true,
                                replayGainExtraValues = individualPersistentSnapshot?.replayGainValues()
                                    ?: individualReplayGainUndoSnapshot,
                                replayGainDeleteMissing = true,
                                artworkBytes = individualPersistentSnapshot?.artworkBytes(),
                                artworkMimeTypes = individualPersistentSnapshot?.artworkMimeTypes().orEmpty(),
                                artworkReplace = individualPersistentSnapshot?.artworkCaptured == true
                            )
                        )
                        if (cacheFiles.isNotEmpty()) {
                            safUndoPending = true
                            val pendingIntent =
                                MediaStore.createWriteRequest(contentResolver, safeUris)
                            launcher.launch(IntentSenderRequest.Builder(pendingIntent).build())
                        } else {
                            showToast(
                                R.string.could_not_write_tags_to_file,
                                android.widget.Toast.LENGTH_LONG
                            )
                        }
                    } else {
                        val success = withContext(Dispatchers.IO) {
                            TagWriter.writeTagsToFiles(
                                this@AbsTagEditorActivity,
                                AudioTagInfo(
                                    filePaths = safePaths,
                                    fieldKeyValueMap = snapshot,
                                    artworkInfo = null,
                                    extraFieldValues = individualExtraUndoSnapshot,
                                    extraFieldDeleteMissing = true,
                                    replayGainExtraValues = individualPersistentSnapshot?.replayGainValues()
                                        ?: individualReplayGainUndoSnapshot,
                                    replayGainDeleteMissing = true,
                                    artworkBytes = individualPersistentSnapshot?.artworkBytes(),
                                    artworkMimeTypes = individualPersistentSnapshot?.artworkMimeTypes().orEmpty(),
                                    artworkReplace = individualPersistentSnapshot?.artworkCaptured == true
                                )
                            )
                        }
                        if (success) {
                            individualTagUndoSnapshot = null
                            individualExtraUndoSnapshot = null
                            individualReplayGainUndoSnapshot = null
                            individualPersistentSnapshot = null
                            withContext(Dispatchers.IO) { snapshotStore.clear() }
                            showToast(
                                R.string.tag_editor_undo_done,
                                android.widget.Toast.LENGTH_SHORT
                            )
                            recreate()
                        }
                    }
                }
            }
            .show()
            .colorButtons()
    }

    private fun writeTags(paths: List<String>?) {
        val pathList = paths ?: return
        if (pathList.isEmpty()) return
        lifecycleScope.launch {
            val uris = getSongUris()
            val (safePaths, safeUris, vaultOmitidas) = filtrarNoVault(pathList, uris)
            if (safePaths.isEmpty()) {
                withContext(Dispatchers.Main) {
                    showToast(R.string.tag_editor_vault_blocked, android.widget.Toast.LENGTH_LONG)
                }
                return@launch
            }
            if (vaultOmitidas > 0) {
                withContext(Dispatchers.Main) {
                    showToast(getString(R.string.tag_editor_vault_mixed, vaultOmitidas), android.widget.Toast.LENGTH_SHORT)
                }
            }
            if (VersionUtils.hasR()) {
                cacheFiles = TagWriter.writeTagsToFilesR(
                    this@AbsTagEditorActivity, AudioTagInfo(
                        safePaths,
                        savedTags,
                        savedArtworkInfo,
                        safeUris
                    )
                )
                val pendingIntent = MediaStore.createWriteRequest(contentResolver, safeUris)

                launcher.launch(IntentSenderRequest.Builder(pendingIntent).build())
            } else {
                TagWriter.writeTagsToFiles(
                    this@AbsTagEditorActivity, AudioTagInfo(
                        safePaths,
                        savedTags,
                        savedArtworkInfo
                    )
                )
            }
        }
    }

    private var audioFile: AudioFile? = null
    private var audioFilePath: String? = null

    private fun getAudioFile(path: String): AudioFile {
        if (path.isBlank() || VaultCryptoStore.isVaultPath(this, path)) return AudioFile()
        return try {
            // Cache por path: antes se guardaba una única instancia y, al abrir otra
            // canción en la misma Activity (o tras escribir), devolvía datos viejos.
            if (audioFile == null || audioFilePath != path) {
                audioFile = AudioFileIO.read(File(path))
                audioFilePath = path
            }
            audioFile!!
        } catch (e: Exception) {
            Log.e(TAG, "Could not read audio file (${e.javaClass.simpleName})")
            AudioFile()
        }
    }

    private fun writeToFiles(songUris: List<Uri>, cacheFiles: List<File>) {
        var copiedAll = true
        if (cacheFiles.size == songUris.size) {
            for (i in cacheFiles.indices) {
                val copied = contentResolver.openOutputStream(songUris[i], "w")?.use { output ->
                    cacheFiles[i].inputStream().use { input ->
                        input.copyTo(output)
                    }
                    true
                } ?: false
                copiedAll = copiedAll && copied
                cacheFiles[i].delete()
            }
        } else {
            copiedAll = false
        }
        if (!copiedAll) {
            safUndoPending = false
            showToast(R.string.could_not_write_tags_to_file, android.widget.Toast.LENGTH_LONG)
            return
        }
        if (safUndoPending) {
            // Undo individual completado por SAF: limpiar snapshot y refrescar la pantalla.
            safUndoPending = false
            individualTagUndoSnapshot = null
            individualExtraUndoSnapshot = null
            individualReplayGainUndoSnapshot = null
            individualPersistentSnapshot = null
            lifecycleScope.launch { snapshotStore.clear() }
            showToast(R.string.tag_editor_undo_done, android.widget.Toast.LENGTH_SHORT)
            recreate()
            return
        }
        lifecycleScope.launch {
            TagWriter.scan(this@AbsTagEditorActivity, getSongPaths())
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        // Delete Cache Files
        cacheFiles.forEach { file ->
            file.delete()
        }
    }

    companion object {
        const val EXTRA_ID = "extra_id"
        const val EXTRA_PALETTE = "extra_palette"
        private val TAG = AbsTagEditorActivity::class.java.simpleName
        private const val REQUEST_CODE_SELECT_IMAGE = 1000
    }
}
