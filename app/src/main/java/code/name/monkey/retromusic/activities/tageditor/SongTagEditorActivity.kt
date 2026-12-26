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

import android.annotation.SuppressLint
import android.app.Activity
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuItem
import android.widget.EditText
import android.widget.ImageView
import android.widget.TextView
import android.widget.LinearLayout
import android.widget.Toast
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.lifecycleScope
import code.name.monkey.retromusic.repository.IdentifyRepository
import code.name.monkey.retromusic.repository.IdentifiedTrack
import code.name.monkey.retromusic.repository.AppActivityKind
import code.name.monkey.retromusic.repository.AppActivityRepository
import code.name.monkey.retromusic.repository.hasHighConfidenceArtistMismatch
import code.name.monkey.retromusic.repository.MetadataRepository
import code.name.monkey.retromusic.repository.TrackMetadata
import code.name.monkey.retromusic.service.djia.LlmDjAdapter
import code.name.monkey.retromusic.service.djia.LlmInsight
import code.name.monkey.retromusic.service.identify.AudioModelDownloader
import code.name.monkey.retromusic.service.identify.AudioTagService
import code.name.monkey.retromusic.service.tasks.TaskCancelledException
import code.name.monkey.retromusic.service.tasks.TaskCenter
import code.name.monkey.retromusic.service.tasks.TaskKind
import code.name.monkey.retromusic.util.IdentifyKeyProvider
import code.name.monkey.appthemehelper.util.MaterialValueHelper
import code.name.monkey.retromusic.R
import code.name.monkey.retromusic.databinding.ActivitySongTagEditorBinding
import code.name.monkey.retromusic.extensions.*
import code.name.monkey.retromusic.glide.RetroGlideExtension.asBitmapPalette
import code.name.monkey.retromusic.glide.palette.BitmapPaletteWrapper
import code.name.monkey.retromusic.model.ArtworkInfo
import code.name.monkey.retromusic.repository.SongRepository
import code.name.monkey.retromusic.util.ImageUtil
import code.name.monkey.retromusic.util.MusicUtil
import code.name.monkey.retromusic.util.RetroColorUtil
import code.name.monkey.retromusic.util.ReplayGainFormatter
import code.name.monkey.retromusic.util.logD
import com.bumptech.glide.Glide
import com.bumptech.glide.load.engine.DiskCacheStrategy
import com.bumptech.glide.request.target.ImageViewTarget
import com.bumptech.glide.request.transition.Transition
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.shape.MaterialShapeDrawable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.jaudiotagger.tag.FieldKey
import org.koin.android.ext.android.inject
import java.io.File
import java.util.*

class SongTagEditorActivity : AbsTagEditorActivity<ActivitySongTagEditorBinding>() {

    override val bindingInflater: (LayoutInflater) -> ActivitySongTagEditorBinding =
        ActivitySongTagEditorBinding::inflate


    private val songRepository by inject<SongRepository>()
    private val identifyRepository by inject<IdentifyRepository>()
    private val appActivityRepository by inject<AppActivityRepository>()
    private val identifyKeys by inject<IdentifyKeyProvider>()
    private val metadataRepository by inject<MetadataRepository>()
    private val djAdapter by inject<LlmDjAdapter>()
    private val audioModelDownloader by inject<AudioModelDownloader>()

    private var albumArtBitmap: Bitmap? = null
    private var deleteAlbumArt: Boolean = false
    private var audioAnalysisJob: Job? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setUpViews()
        applyIncomingMetadataSuggestion()
        setSupportActionBar(binding.toolbar)
        binding.appBarLayout?.statusBarForeground =
            MaterialShapeDrawable.createWithElevationOverlay(this)
    }

    private fun applyIncomingMetadataSuggestion() {
        var changed = false
        intent.getStringExtra(EXTRA_SUGGESTED_TITLE)?.let {
            binding.songText.setText(it)
            changed = true
        }
        intent.getStringExtra(EXTRA_SUGGESTED_ARTIST)?.let {
            binding.artistText.setText(it)
            changed = true
        }
        intent.getStringExtra(EXTRA_SUGGESTED_ALBUM)?.let {
            binding.albumText.setText(it)
            changed = true
        }
        intent.getStringExtra(EXTRA_SUGGESTED_GENRE)?.let {
            binding.genreText.setText(it)
            changed = true
        }
        if (intent.hasExtra(EXTRA_SUGGESTED_YEAR)) {
            binding.yearText.setText(intent.getIntExtra(EXTRA_SUGGESTED_YEAR, 0).toString())
            changed = true
        }
        listOf(
            EXTRA_SUGGESTED_TITLE,
            EXTRA_SUGGESTED_ARTIST,
            EXTRA_SUGGESTED_ALBUM,
            EXTRA_SUGGESTED_YEAR,
            EXTRA_SUGGESTED_GENRE
        ).forEach(intent::removeExtra)
        if (changed) dataChanged()
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setUpViews() {
        fillViewsWithFileTags()
        binding.songTextContainer.setTint(false)
        binding.composerContainer.setTint(false)
        binding.albumTextContainer.setTint(false)
        binding.artistContainer.setTint(false)
        binding.albumArtistContainer.setTint(false)
        binding.yearContainer.setTint(false)
        binding.genreContainer.setTint(false)
        binding.trackNumberContainer.setTint(false)
        binding.discNumberContainer.setTint(false)
        binding.lyricsContainer.setTint(false)

        binding.songText.appHandleColor().doAfterTextChanged { dataChanged() }
        binding.albumText.appHandleColor().doAfterTextChanged { dataChanged() }
        binding.albumArtistText.appHandleColor().doAfterTextChanged { dataChanged() }
        binding.artistText.appHandleColor().doAfterTextChanged { dataChanged() }
        binding.genreText.appHandleColor().doAfterTextChanged { dataChanged() }
        binding.yearText.appHandleColor().doAfterTextChanged { dataChanged() }
        binding.trackNumberText.appHandleColor().doAfterTextChanged { dataChanged() }
        binding.discNumberText.appHandleColor().doAfterTextChanged { dataChanged() }
        binding.lyricsText.appHandleColor().doAfterTextChanged { dataChanged() }
        binding.songComposerText.appHandleColor().doAfterTextChanged { dataChanged() }
        binding.bpmText?.appHandleColor()?.doAfterTextChanged { dataChanged() }
        binding.commentText?.appHandleColor()?.doAfterTextChanged { dataChanged() }
        binding.customTag1Text?.appHandleColor()?.doAfterTextChanged { dataChanged() }
        binding.customTag2Text?.appHandleColor()?.doAfterTextChanged { dataChanged() }
        binding.customTag3Text?.appHandleColor()?.doAfterTextChanged { dataChanged() }
        binding.customTag4Text?.appHandleColor()?.doAfterTextChanged { dataChanged() }
        binding.customTag5Text?.appHandleColor()?.doAfterTextChanged { dataChanged() }
        binding.replayGainTrackGainText?.appHandleColor()?.doAfterTextChanged { dataChanged() }
        binding.replayGainTrackPeakText?.appHandleColor()?.doAfterTextChanged { dataChanged() }
        binding.quickMetadata?.setOnClickListener { startMetadataSearch() }
        binding.quickIdentify?.setOnClickListener { startIdentification() }
        binding.quickDjAnalyze?.setOnClickListener { startDjAnalyze() }
        binding.quickAudioAnalyze?.setOnClickListener { startAudioAnalysis() }
    }

    private fun fillViewsWithFileTags() {
        binding.songText.setText(songTitle)
        binding.albumArtistText.setText(albumArtist)
        binding.albumText.setText(albumTitle)
        binding.artistText.setText(artistName)
        binding.genreText.setText(genreName)
        binding.yearText.setText(songYear)
        binding.trackNumberText.setText(trackNumber)
        binding.discNumberText.setText(discNumber)
        binding.lyricsText.setText(lyrics)
        binding.songComposerText.setText(composer)
        binding.bpmText?.setText(bpm)
        binding.commentText?.setText(comment)
        binding.customTag1Text?.setText(customTag1)
        binding.customTag2Text?.setText(customTag2)
        binding.customTag3Text?.setText(customTag3)
        binding.customTag4Text?.setText(customTag4)
        binding.customTag5Text?.setText(customTag5)
        binding.replayGainTrackGainText?.setText(replayGainTrackGain)
        binding.replayGainTrackPeakText?.setText(replayGainTrackPeak)
        logD(songTitle + songYear)
    }

    override fun loadCurrentImage() {
        val bitmap = albumArt
        setImageBitmap(
            bitmap,
            RetroColorUtil.getColor(
                RetroColorUtil.generatePalette(bitmap),
                defaultFooterColor()
            )
        )
        deleteAlbumArt = false
    }

    override fun searchImageOnWeb() {
        searchWebFor(binding.songText.text.toString(), binding.artistText.text.toString())
    }

    override fun deleteImage() {
        setImageBitmap(
            BitmapFactory.decodeResource(resources, R.drawable.default_audio_art),
            defaultFooterColor()
        )
        deleteAlbumArt = true
        dataChanged()
    }

    override fun setColors(color: Int) {
        super.setColors(color)
        ColorStateList.valueOf(
            MaterialValueHelper.getPrimaryTextColor(
                this,
                color.isColorLight
            )
        ).also {
            saveFab.iconTint = it
            saveFab.setTextColor(it)
        }
    }

    override fun save() {
        val fieldKeyValueMap = EnumMap<FieldKey, String>(FieldKey::class.java)
        fieldKeyValueMap[FieldKey.TITLE] = binding.songText.text.toString()
        fieldKeyValueMap[FieldKey.ALBUM] = binding.albumText.text.toString()
        fieldKeyValueMap[FieldKey.ARTIST] = binding.artistText.text.toString()
        fieldKeyValueMap[FieldKey.GENRE] = binding.genreText.text.toString()
        fieldKeyValueMap[FieldKey.YEAR] = binding.yearText.text.toString()
        fieldKeyValueMap[FieldKey.TRACK] = binding.trackNumberText.text.toString()
        fieldKeyValueMap[FieldKey.DISC_NO] = binding.discNumberText.text.toString()
        fieldKeyValueMap[FieldKey.LYRICS] = binding.lyricsText.text.toString()
        fieldKeyValueMap[FieldKey.ALBUM_ARTIST] = binding.albumArtistText.text.toString()
        fieldKeyValueMap[FieldKey.COMPOSER] = binding.songComposerText.text.toString()
        addAdvancedField(
            FieldKey.BPM,
            binding.bpmText?.text?.toString() ?: bpm.orEmpty(),
            bpm,
            fieldKeyValueMap
        )
        addAdvancedField(
            FieldKey.COMMENT,
            binding.commentText?.text?.toString() ?: comment.orEmpty(),
            comment,
            fieldKeyValueMap
        )
        addAdvancedField(
            FieldKey.CUSTOM1,
            binding.customTag1Text?.text?.toString() ?: customTag1.orEmpty(),
            customTag1,
            fieldKeyValueMap
        )
        addAdvancedField(
            FieldKey.CUSTOM2,
            binding.customTag2Text?.text?.toString() ?: customTag2.orEmpty(),
            customTag2,
            fieldKeyValueMap
        )
        addAdvancedField(
            FieldKey.CUSTOM3,
            binding.customTag3Text?.text?.toString() ?: customTag3.orEmpty(),
            customTag3,
            fieldKeyValueMap
        )
        addAdvancedField(
            FieldKey.CUSTOM4,
            binding.customTag4Text?.text?.toString() ?: customTag4.orEmpty(),
            customTag4,
            fieldKeyValueMap
        )
        addAdvancedField(
            FieldKey.CUSTOM5,
            binding.customTag5Text?.text?.toString() ?: customTag5.orEmpty(),
            customTag5,
            fieldKeyValueMap
        )
        // ----- ReplayGain: validar y armar mapa de valores extra (no son FieldKey) -----
        val replayGainExtraValues = mutableMapOf<String, String>()
        val gainInput = binding.replayGainTrackGainText?.text?.toString().orEmpty()
        if (gainInput.isNotBlank()) {
            val gainNormalizado = ReplayGainFormatter.normalizarGain(gainInput)
            if (gainNormalizado == null) {
                showToast(R.string.replaygain_track_gain_invalid, Toast.LENGTH_LONG)
                return
            }
            replayGainExtraValues["REPLAYGAIN_TRACK_GAIN"] = gainNormalizado
        }
        val peakInput = binding.replayGainTrackPeakText?.text?.toString().orEmpty()
        if (peakInput.isNotBlank()) {
            val peakNormalizado = ReplayGainFormatter.normalizarPeak(peakInput)
            if (peakNormalizado == null) {
                showToast(R.string.replaygain_track_peak_invalid, Toast.LENGTH_LONG)
                return
            }
            replayGainExtraValues["REPLAYGAIN_TRACK_PEAK"] = peakNormalizado
        }
        writeValuesToFiles(
            fieldKeyValueMap,
            when {
                deleteAlbumArt -> ArtworkInfo(id, null)
                albumArtBitmap == null -> null
                else -> ArtworkInfo(id, albumArtBitmap!!)
            },
            replayGainExtraValues
        )
    }

    private fun addAdvancedField(
        field: FieldKey,
        value: String,
        originalValue: String?,
        fields: MutableMap<FieldKey, String>
    ) {
        if (value.isNotBlank() || !originalValue.isNullOrBlank()) {
            fields[field] = value
        }
    }

    override fun getSongPaths(): List<String> = listOf(songRepository.song(id).data)

    override fun getSongUris(): List<Uri> = listOf(MusicUtil.getSongFileUri(id))

    override fun loadImageFromFile(selectedFile: Uri?) {
        Glide.with(this@SongTagEditorActivity)
            .asBitmapPalette()
            .load(selectedFile)
            .diskCacheStrategy(DiskCacheStrategy.NONE)
            .skipMemoryCache(true)
            .into(object : ImageViewTarget<BitmapPaletteWrapper>(binding.editorImage) {
                override fun onResourceReady(
                    resource: BitmapPaletteWrapper,
                    transition: Transition<in BitmapPaletteWrapper>?
                ) {
                    RetroColorUtil.getColor(resource.palette, Color.TRANSPARENT)
                    albumArtBitmap = resource.bitmap?.let { ImageUtil.resizeBitmap(it, 2048) }
                    setImageBitmap(
                        albumArtBitmap,
                        RetroColorUtil.getColor(
                            resource.palette,
                            defaultFooterColor()
                        )
                    )
                    deleteAlbumArt = false
                    dataChanged()
                    setResult(Activity.RESULT_OK)
                }

                override fun onLoadFailed(errorDrawable: Drawable?) {
                    super.onLoadFailed(errorDrawable)
                    showToast(R.string.error_load_failed, Toast.LENGTH_LONG)
                }

                override fun setResource(resource: BitmapPaletteWrapper?) {}
            })
    }

    // ---------- C1: identificación por huella ----------

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.menu_tag_editor, menu)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        return when (item.itemId) {
            R.id.action_identify -> {
                startIdentification()
                true
            }
            R.id.action_metadata -> {
                startMetadataSearch()
                true
            }
            R.id.action_dj_analyze -> {
                startDjAnalyze()
                true
            }
            R.id.action_audio_analyze -> {
                startAudioAnalysis()
                true
            }
            R.id.action_undo_tag_edit -> {
                confirmUndoIndividualTagEdit()
                true
            }
            else -> super.onOptionsItemSelected(item)
        }
    }

    private fun startIdentification() {
        if (!identifyKeys.hasAppKey()) {
            showKeyDialog()
            return
        }
        val path = currentSongPath()
        if (path == null) {
            showToast(R.string.identify_no_match, Toast.LENGTH_SHORT)
            return
        }
        val progress = MaterialAlertDialogBuilder(this)
            .setTitle(R.string.identify_title)
            .setMessage(R.string.identify_working)
            .setCancelable(false)
            .show()
            .colorButtons()
        lifecycleScope.launch {
            val result = identifyRepository.identify(File(path))
            progress.dismiss()
            if (!result.ok || result.track == null) {
                val error = result.error ?: getString(R.string.identify_no_match)
                showToast(getString(R.string.identify_error, error), Toast.LENGTH_LONG)
            } else {
                showResultDialog(result.track!!)
            }
        }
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

    private fun showResultDialog(track: IdentifiedTrack) {
        val title = track.title ?: "?"
        val artist = track.artist ?: "?"
        val album = track.album ?: "?"
        val artistMismatch = hasHighConfidenceArtistMismatch(
            binding.songText.text.toString(),
            binding.artistText.text.toString(),
            track
        )
        val msg = if (artistMismatch) {
            getString(
                R.string.identify_artist_mismatch,
                binding.artistText.text.toString().trim(),
                artist,
                track.score.toInt()
            ) + "\n$title — $album"
        } else {
            getString(R.string.identify_result, artist, album, track.score.toInt()) +
                "\n$title"
        }
        if (artistMismatch) {
            lifecycleScope.launch { recordActivity(AppActivityKind.ARTIST_MISMATCH_SUGGESTED) }
        }
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.identify_title)
            .setMessage(msg)
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(
                if (artistMismatch) R.string.identify_artist_mismatch_apply
                else R.string.identify_apply
            ) { _, _ ->
                binding.songText.setText(title)
                binding.artistText.setText(artist)
                if (track.album != null) binding.albumText.setText(album)
                track.genre?.let { binding.genreText.setText(it) }
                track.year?.let { binding.yearText.setText(it.toString()) }
                dataChanged()
                showToast(R.string.identify_applied, Toast.LENGTH_SHORT)
            }
            .show()
            .colorButtons()
    }

    private suspend fun recordActivity(kind: AppActivityKind) {
        try {
            appActivityRepository.record(kind)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            android.util.Log.w(TAG, "Could not record in-app activity", e)
            showToast(R.string.app_activity_save_failed, Toast.LENGTH_LONG)
        }
    }

    // ---------- A4/B3/A5: metadatos, letra y portada online ----------

    /**
     * Busca la canción en MusicBrainz, baja la letra de LRCLIB y valida una portada
     * (Cover Art Archive → Deezer → iTunes). Todo en una sola pasada: el usuario
     * no debería tener que lanzar tres búsquedas para completar una carpeta.
     */
    private fun startMetadataSearch() {
        val title = binding.songText.text.toString().trim()
        val artist = binding.artistText.text.toString().trim()
        if (title.isEmpty()) {
            showToast(R.string.metadata_no_title, Toast.LENGTH_SHORT)
            return
        }
        val progress = MaterialAlertDialogBuilder(this)
            .setTitle(R.string.metadata_title)
            .setMessage(R.string.metadata_working)
            .setCancelable(false)
            .show()
            .colorButtons()
        val duration = currentDurationSeconds()
        lifecycleScope.launch {
            val found = metadataRepository.searchByText(title, artist, duration)
            if (found == null) {
                progress.dismiss()
                showToast(R.string.metadata_no_match, Toast.LENGTH_LONG)
                return@launch
            }
            // La letra se pide acá y no en el diálogo: así el usuario decide una sola vez.
            val lyrics = metadataRepository.fetchLyrics(
                found.title ?: title,
                found.artist ?: artist,
                found.album,
                duration
            )
            progress.dismiss()
            showMetadataDialog(found, lyrics)
        }
    }

    private fun showMetadataDialog(metadata: TrackMetadata, lyrics: Pair<String, Boolean>?) {
        val foundTitle = metadata.title ?: "?"
        val foundArtist = metadata.artist ?: "?"
        val foundAlbum = metadata.album ?: "?"
        val lyricsInfo = lyrics?.let { (_, synced) ->
            val kind = if (synced) R.string.metadata_lyrics_synced else R.string.metadata_lyrics_plain
            "\n" + getString(R.string.metadata_lyrics_found, getString(kind))
        } ?: ""
        val coverInfo = if (metadata.coverUrl != null) {
            "\n" + getString(R.string.metadata_cover_found)
        } else {
            ""
        }
        val message = getString(
            R.string.metadata_result,
            metadata.source,
            foundArtist,
            foundAlbum
        ) + "\n$foundTitle$lyricsInfo$coverInfo"

        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.metadata_title)
            .setMessage(message)
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(R.string.metadata_apply) { _, _ ->
                applyMetadata(metadata, lyrics)
            }
            .show()
            .colorButtons()
    }

    /** Llena los campos del editor, la letra y la portada. No guarda: el usuario decide. */
    private fun applyMetadata(metadata: TrackMetadata, lyrics: Pair<String, Boolean>?) {
        metadata.title?.let { binding.songText.setText(it) }
        metadata.artist?.let { binding.artistText.setText(it) }
        metadata.album?.let { binding.albumText.setText(it) }
        metadata.genre?.let { binding.genreText.setText(it) }
        metadata.year?.let { binding.yearText.setText(it.toString()) }
        lyrics?.let { (text, _) ->
            // LRCLIB ya devuelve el texto tal cual va al tag (LRC si es sincronizada).
            binding.lyricsText.setText(text)
        }
        metadata.coverUrl?.let { loadCoverOnline(it) }
        dataChanged()
        showToast(
            if (lyrics != null) R.string.metadata_applied else R.string.metadata_applied_no_lyrics,
            Toast.LENGTH_LONG
        )
    }

    /** Carga la portada online con el mismo pipeline del editor (Glide + paleta). */
    private fun loadCoverOnline(url: String) {
        Glide.with(this@SongTagEditorActivity)
            .asBitmapPalette()
            .load(url)
            .diskCacheStrategy(DiskCacheStrategy.AUTOMATIC)
            .skipMemoryCache(false)
            .into(object : ImageViewTarget<BitmapPaletteWrapper>(binding.editorImage) {
                override fun onResourceReady(
                    resource: BitmapPaletteWrapper,
                    transition: Transition<in BitmapPaletteWrapper>?
                ) {
                    albumArtBitmap = resource.bitmap?.let { ImageUtil.resizeBitmap(it, 2048) }
                    setImageBitmap(
                        albumArtBitmap,
                        RetroColorUtil.getColor(resource.palette, defaultFooterColor())
                    )
                    deleteAlbumArt = false
                    dataChanged()
                }

                override fun onLoadFailed(errorDrawable: Drawable?) {
                    super.onLoadFailed(errorDrawable)
                    // Una portada que no carga no invalida los metadatos ya aplicados.
                }

                override fun setResource(resource: BitmapPaletteWrapper?) {}
            })
    }

    /** Duración real del archivo, para desambiguar en MusicBrainz y LRCLIB. */
    private fun currentDurationSeconds(): Int? {
        val path = currentSongPath() ?: return null
        var retriever: MediaMetadataRetriever? = null
        return try {
            retriever = MediaMetadataRetriever()
            retriever.setDataSource(path)
            val millis = retriever
                .extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toIntOrNull()
            if (millis != null && millis > 0) millis / 1000 else null
        } catch (e: Exception) {
            null
        } finally {
            try {
                retriever?.release()
            } catch (e: Exception) {
                // Liberar nunca debe romper el editor.
            }
        }
    }

    // ---------- DJ IA: análisis con el pack local ----------

    /**
     * Analiza la letra y el título con el Pack DJ-LLM si está instalado. Si no lo
     * está (o falta RAM), [LlmDjAdapter] degrada solo al motor determinista y lo
     * avisa en `source`, así el usuario sabe por qué el análisis es más burdo.
     */
    private fun startDjAnalyze() {
        val title = binding.songText.text.toString().trim()
        val songLyrics = lyrics ?: ""
        if (title.isEmpty() && songLyrics.isBlank()) {
            showToast(R.string.identify_no_match, Toast.LENGTH_SHORT)
            return
        }
        val progress = MaterialAlertDialogBuilder(this)
            .setTitle(R.string.action_dj_analyze)
            .setMessage(R.string.dj_analyze_working)
            .setCancelable(false)
            .show()
            .colorButtons()
        lifecycleScope.launch {
            val insight = djAdapter.analyze(songLyrics, title)
            progress.dismiss()
            showDjResult(insight, songLyrics.isBlank())
        }
    }

    private fun showDjResult(insight: LlmInsight, withoutLyrics: Boolean) {
        val sourceNote = if (insight.source == "llm") {
            getString(R.string.dj_analyze_source_llm)
        } else {
            getString(R.string.dj_analyze_source_deterministic)
        }
        val lyricsNote = if (withoutLyrics) {
            "\n" + getString(R.string.dj_analyze_no_lyrics)
        } else {
            ""
        }
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.action_dj_analyze)
            .setMessage(
                getString(R.string.dj_analyze_result, insight.mood, insight.theme, insight.title) +
                    lyricsNote + "\n$sourceNote"
            )
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(R.string.dj_analyze_apply_genre) { _, _ ->
                // El tema detectado es corto (2 palabras): sirve como género aproximado.
                binding.genreText.setText(insight.theme)
                dataChanged()
                showToast(R.string.dj_analyze_genre_applied, Toast.LENGTH_SHORT)
            }
            .show()
            .colorButtons()
    }

    // ---------- C2: clasificación del audio con YAMNet ----------

    /**
     * Analiza el archivo con el clasificador local (YAMNet vía MediaPipe) y muestra
     * género/ambiente/instrumentos/escena detectados.
     *
     * El modelo (~4 MB) se descarga una vez en Ajustes → DJ IA; sin él no hay análisis,
     * así que se avisa en vez de fallar en silencio. Al terminar se libera el motor
     * nativo: en este dispositivo conviene no dejar ~15 MB residentes sin uso.
     */
    private fun startAudioAnalysis() {
        if (!audioModelDownloader.isAvailable()) {
            showToast(R.string.audio_ai_no_model, Toast.LENGTH_LONG)
            return
        }
        val path = currentSongPath()
        if (path == null) {
            showToast(R.string.identify_no_match, Toast.LENGTH_SHORT)
            return
        }
        // El aviso va en un TextView propio para poder mostrar el progreso real
        // ("Decodificando audio…", "Clasificando audio…") en vez de un estático.
        val statusView = TextView(this).apply {
            text = getString(R.string.audio_ai_analyzing)
            setPadding(48, 24, 48, 24)
        }
        val progress = MaterialAlertDialogBuilder(this)
            .setTitle(R.string.action_audio_analyze)
            .setView(statusView)
            .setCancelable(false)
            .show()
            .colorButtons()
        val task = TaskCenter.start(
            kind = TaskKind.ANALYSIS,
            title = getString(
                R.string.task_analysis_audio_title,
                File(path).nameWithoutExtension
            ),
            detail = getString(R.string.audio_ai_analyzing),
            canPause = true
        ) {
            audioAnalysisJob?.cancel()
        }
        audioAnalysisJob = lifecycleScope.launch {
            var released = false
            try {
                // init() es idempotente y solo guarda el contexto: la carga real es lazy.
                AudioTagService.init(applicationContext)
                val result = AudioTagService.classify(File(path), task) { message ->
                    // El callback llega desde Dispatchers.Default: la UI va al hilo principal.
                    runOnUiThread {
                        if (task.isActive) {
                            statusView.text = message
                            task.updateProgress(null, message)
                        }
                    }
                }
                // Liberamos el motor nativo apenas termino: el análisis es puntual.
                AudioTagService.release()
                released = true
                progress.dismiss()
                if (!result.available) {
                    val message = result.error ?: "?"
                    task.fail(message)
                    showToast(
                        getString(R.string.audio_ai_download_error, message),
                        Toast.LENGTH_LONG
                    )
                    return@launch
                }
                if (result.labels.isEmpty()) {
                    task.complete(getString(R.string.audio_ai_no_labels))
                    showToast(R.string.audio_ai_no_labels, Toast.LENGTH_LONG)
                    return@launch
                }
                task.complete(getString(R.string.audio_ai_result_title))
                showAudioAnalysis(result.labels)
            } catch (e: TaskCancelledException) {
                progress.dismiss()
            } catch (e: CancellationException) {
                progress.dismiss()
                throw e
            } finally {
                if (task.isActive) task.fail(getString(R.string.task_interrupted))
                if (!released) AudioTagService.release()
                if (audioAnalysisJob === coroutineContext[Job]) audioAnalysisJob = null
            }
        }
    }

    private fun showAudioAnalysis(labels: List<AudioTagService.AudioLabel>) {
        val genre = labels.firstOrNull { it.category == "genre" }?.name
        val message = buildString {
            appendLine(section(R.string.audio_ai_cat_genre, labels, "genre"))
            appendLine(section(R.string.audio_ai_cat_mood, labels, "mood"))
            appendLine(section(R.string.audio_ai_cat_instrument, labels, "instrument"))
            append(section(R.string.audio_ai_cat_scene, labels, "scene"))
        }
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.audio_ai_result_title)
            .setMessage(message)
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(R.string.audio_ai_apply_genre) { _, _ ->
                if (genre != null) {
                    binding.genreText.setText(genre)
                    dataChanged()
                    showToast(R.string.dj_analyze_genre_applied, Toast.LENGTH_SHORT)
                }
            }
            .show()
            .colorButtons()
    }

    /** Une los labels de una categoría en "a, b, c" o devuelve la línea vacía. */
    private fun section(
        titleRes: Int,
        labels: List<AudioTagService.AudioLabel>,
        category: String
    ): String {
        val names = labels.filter { it.category == category }.joinToString(", ") { it.name }
        return if (names.isBlank()) "" else "${getString(titleRes)}: $names"
    }

    companion object {
        val TAG: String = SongTagEditorActivity::class.java.simpleName
        const val EXTRA_SUGGESTED_TITLE = "extra_suggested_title"
        const val EXTRA_SUGGESTED_ARTIST = "extra_suggested_artist"
        const val EXTRA_SUGGESTED_ALBUM = "extra_suggested_album"
        const val EXTRA_SUGGESTED_YEAR = "extra_suggested_year"
        const val EXTRA_SUGGESTED_GENRE = "extra_suggested_genre"
    }

    override val editorImage: ImageView
        get() = binding.editorImage
}
