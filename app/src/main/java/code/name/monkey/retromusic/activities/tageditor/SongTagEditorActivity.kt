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
import android.text.InputType
import android.view.LayoutInflater
import android.view.View
import android.view.Menu
import android.view.MenuItem
import android.widget.CheckBox
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.TextView
import android.widget.LinearLayout
import android.widget.Toast
import android.widget.AdapterView
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.lifecycleScope
import code.name.monkey.retromusic.repository.IdentifyRepository
import code.name.monkey.retromusic.repository.IdentifiedTrack
import code.name.monkey.retromusic.repository.AppActivityKind
import code.name.monkey.retromusic.repository.AppActivityRepository
import code.name.monkey.retromusic.repository.hasHighConfidenceArtistMismatch
import code.name.monkey.retromusic.repository.MetadataRepository
import code.name.monkey.retromusic.network.CoverArtService
import code.name.monkey.retromusic.network.CoverCandidateConfidence
import code.name.monkey.retromusic.repository.TrackMetadata
import code.name.monkey.retromusic.service.djia.DjAssistantContextStore
import code.name.monkey.retromusic.service.djia.DjSurface
import code.name.monkey.retromusic.service.djia.LlmDjAdapter
import code.name.monkey.retromusic.service.djia.LlmInsight
import code.name.monkey.retromusic.service.djia.NvidiaAiMetadataAssistant
import code.name.monkey.retromusic.service.identify.AudioModelDownloader
import code.name.monkey.retromusic.service.identify.AudioTagService
import code.name.monkey.retromusic.service.tasks.TaskCancelledException
import code.name.monkey.retromusic.service.tasks.TaskCenter
import code.name.monkey.retromusic.service.tasks.TaskKind
import code.name.monkey.retromusic.service.tasks.TaskNotificationManager
import code.name.monkey.retromusic.util.IdentifyKeyProvider
import code.name.monkey.retromusic.util.IdentifyProvider
import code.name.monkey.retromusic.util.NvidiaAiKeyProvider
import code.name.monkey.appthemehelper.util.MaterialValueHelper
import code.name.monkey.retromusic.R
import code.name.monkey.retromusic.databinding.ActivitySongTagEditorBinding
import code.name.monkey.retromusic.extensions.*
import code.name.monkey.retromusic.glide.RetroGlideExtension.asBitmapPalette
import code.name.monkey.retromusic.glide.palette.BitmapPaletteWrapper
import code.name.monkey.retromusic.model.ArtworkInfo
import code.name.monkey.retromusic.model.Song
import code.name.monkey.retromusic.repository.SongRepository
import code.name.monkey.retromusic.util.ImageUtil
import code.name.monkey.retromusic.util.MusicUtil
import code.name.monkey.retromusic.util.PreferenceUtil
import code.name.monkey.retromusic.util.RetroColorUtil
import code.name.monkey.retromusic.util.ReplayGainFormatter
import com.bumptech.glide.Glide
import com.bumptech.glide.load.engine.DiskCacheStrategy
import com.bumptech.glide.request.target.ImageViewTarget
import com.bumptech.glide.request.transition.Transition
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.shape.MaterialShapeDrawable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import code.name.monkey.retromusic.service.metadata.ConfidenceReport
import code.name.monkey.retromusic.service.metadata.LocalTrackInfo
import code.name.monkey.retromusic.service.metadata.MatchConfidence
import code.name.monkey.retromusic.service.metadata.MatchConfidencePrefs
import code.name.monkey.retromusic.service.metadata.MatchSignalsFactory
import code.name.monkey.retromusic.service.metadata.SiblingInfo
import org.jaudiotagger.tag.FieldKey
import org.koin.android.ext.android.inject
import java.io.File
import java.util.*
import kotlin.math.roundToInt

class SongTagEditorActivity : AbsTagEditorActivity<ActivitySongTagEditorBinding>() {

    override val bindingInflater: (LayoutInflater) -> ActivitySongTagEditorBinding =
        ActivitySongTagEditorBinding::inflate


    private val songRepository by inject<SongRepository>()
    private val identifyRepository by inject<IdentifyRepository>()
    private val appActivityRepository by inject<AppActivityRepository>()
    private val taskNotifications by lazy { TaskNotificationManager(this) }
    private val identifyKeys by inject<IdentifyKeyProvider>()
    private val metadataRepository by inject<MetadataRepository>()
    private val coverArtService by inject<CoverArtService>()
    private val djAdapter by inject<LlmDjAdapter>()
    private val audioModelDownloader by inject<AudioModelDownloader>()
    private val nvidiaAiAssistant by inject<NvidiaAiMetadataAssistant>()
    private val nvidiaAiKeys by inject<NvidiaAiKeyProvider>()

    private var albumArtBitmap: Bitmap? = null
    private var deleteAlbumArt: Boolean = false

    /** A5 — MBID del último resultado de metadatos, para priorizar Cover Art Archive. */
    private var lastMetadataMbid: String? = null
    private var pendingArtworkBytes: List<ByteArray>? = null
    private var pendingArtworkMimeTypes: List<String> = emptyList()
    private var audioAnalysisJob: Job? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setUpViews()
        applyIncomingMetadataSuggestion()
        DjAssistantContextStore.update { it.copy(surface = DjSurface.TAG_EDITOR) }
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
        binding.trackTotalText?.appHandleColor()?.doAfterTextChanged { dataChanged() }
        binding.discTotalText?.appHandleColor()?.doAfterTextChanged { dataChanged() }
        binding.recordLabelText?.appHandleColor()?.doAfterTextChanged { dataChanged() }
        binding.lyricistText?.appHandleColor()?.doAfterTextChanged { dataChanged() }
        binding.copyrightText?.appHandleColor()?.doAfterTextChanged { dataChanged() }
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
        binding.releaseEditionSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: android.view.View?, position: Int, id: Long) {
                applyReleaseEdition(position)
            }
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }
        binding.quickMetadata?.setOnClickListener { startMetadataSearch() }
        binding.quickIdentify?.setOnClickListener { startIdentification() }
        binding.quickDjAnalyze?.setOnClickListener { startDjAnalyze() }
        binding.quickAudioAnalyze?.setOnClickListener { startAudioAnalysis() }
        binding.quickAiSuggest?.setOnClickListener { startAiMetadataSuggestion() }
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
        binding.trackTotalText?.setText(trackTotal)
        binding.discTotalText?.setText(discTotal)
        binding.recordLabelText?.setText(recordLabel)
        binding.lyricistText?.setText(lyricist)
        binding.copyrightText?.setText(copyright)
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
    }

    /**
     * A3: aplica la edición de release seleccionada al título del álbum.
     * Remueve sufijos de edición previos y agrega el nuevo.
     */
    private fun applyReleaseEdition(position: Int) {
        val currentAlbum = binding.albumText.text?.toString().orEmpty()
        if (currentAlbum.isBlank()) return
        // Remueve sufijos de edición previos
        val baseTitle = currentAlbum
            .replace(Regex("\\s*\\((Remaster|Deluxe|Expanded|Live|Acústico|Acustico)\\)\\s*$", RegexOption.IGNORE_CASE), "")
            .trim()
        val suffix = when (position) {
            0 -> "" // Original
            1 -> " (Remaster)"
            2 -> " (Deluxe)"
            3 -> " (Expanded)"
            4 -> " (Live)"
            5 -> " (Acústico)"
            else -> ""
        }
        binding.albumText.setText(baseTitle + suffix)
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
        pendingArtworkBytes = null
        pendingArtworkMimeTypes = emptyList()
    }

    override fun searchImageOnWeb() {
        searchWebFor(binding.songText.text.toString(), binding.artistText.text.toString())
    }

    override fun deleteImage() {
        val artworks = readEmbeddedArtwork()
        if (artworks.isEmpty()) {
            showToast(R.string.tag_editor_no_embedded_artwork, Toast.LENGTH_SHORT)
            return
        }
        val checked = BooleanArray(artworks.size) { false }
        val thumbnailSize = (96 * resources.displayMetrics.density).toInt()
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(16, 16, 16, 16)
        }
        artworks.forEachIndexed { index, artwork ->
            val item = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = android.view.Gravity.CENTER
            }
            val image = ImageView(this).apply {
                layoutParams = LinearLayout.LayoutParams(thumbnailSize, thumbnailSize)
                scaleType = ImageView.ScaleType.CENTER_CROP
                val bytes = artwork.first
                setImageBitmap(BitmapFactory.decodeByteArray(bytes, 0, bytes.size))
            }
            val selector = CheckBox(this).apply {
                text = "${index + 1}"
                setOnCheckedChangeListener { _, isChecked -> checked[index] = isChecked }
            }
            item.addView(image)
            item.addView(selector)
            row.addView(item)
        }
        val scroll = HorizontalScrollView(this).apply { addView(row) }
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.remove_cover)
            .setView(scroll)
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(R.string.remove_cover) { _, _ ->
                val selected = checked.indices.filter { checked[it] }.toSet()
                if (selected.isEmpty()) return@setPositiveButton
                val remaining = artworks.filterIndexed { index, _ -> index !in selected }
                pendingArtworkBytes = remaining.map { it.first }
                pendingArtworkMimeTypes = remaining.map { it.second }
                albumArtBitmap = null
                deleteAlbumArt = false
                val preview = remaining.firstOrNull()?.first
                setImageBitmap(
                    preview?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }
                        ?: BitmapFactory.decodeResource(resources, R.drawable.default_audio_art),
                    defaultFooterColor()
                )
                dataChanged()
            }
            .show()
            .colorButtons()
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
        addAdvancedField(
            FieldKey.TRACK_TOTAL,
            binding.trackTotalText?.text?.toString().orEmpty(),
            trackTotal,
            fieldKeyValueMap
        )
        addAdvancedField(
            FieldKey.DISC_TOTAL,
            binding.discTotalText?.text?.toString().orEmpty(),
            discTotal,
            fieldKeyValueMap
        )
        addAdvancedField(
            FieldKey.RECORD_LABEL,
            binding.recordLabelText?.text?.toString().orEmpty(),
            recordLabel,
            fieldKeyValueMap
        )
        addAdvancedField(
            FieldKey.LYRICIST,
            binding.lyricistText?.text?.toString().orEmpty(),
            lyricist,
            fieldKeyValueMap
        )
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
        } else if (!replayGainTrackGain.isNullOrBlank()) {
            replayGainExtraValues["REPLAYGAIN_TRACK_GAIN"] = ""
        }
        val peakInput = binding.replayGainTrackPeakText?.text?.toString().orEmpty()
        if (peakInput.isNotBlank()) {
            val peakNormalizado = ReplayGainFormatter.normalizarPeak(peakInput)
            if (peakNormalizado == null) {
                showToast(R.string.replaygain_track_peak_invalid, Toast.LENGTH_LONG)
                return
            }
            replayGainExtraValues["REPLAYGAIN_TRACK_PEAK"] = peakNormalizado
        } else if (!replayGainTrackPeak.isNullOrBlank()) {
            replayGainExtraValues["REPLAYGAIN_TRACK_PEAK"] = ""
        }
        val extraFieldValues = mutableMapOf<String, String>()
        val copyrightInput = binding.copyrightText?.text?.toString().orEmpty()
        if (copyrightInput.isNotBlank() || !copyright.isNullOrBlank()) {
            extraFieldValues["COPYRIGHT"] = copyrightInput
        }
        writeValuesToFiles(
            fieldKeyValueMap,
            when {
                deleteAlbumArt -> ArtworkInfo(id, null)
                albumArtBitmap == null -> null
                else -> ArtworkInfo(id, albumArtBitmap!!)
            },
            replayGainExtraValues,
            extraFieldValues,
            artworkBytes = pendingArtworkBytes,
            artworkMimeTypes = pendingArtworkMimeTypes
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
                    pendingArtworkBytes = null
                    pendingArtworkMimeTypes = emptyList()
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
            R.id.action_identify_keys -> {
                showKeyDialog()
                true
            }
            R.id.action_metadata -> {
                startMetadataSearch()
                true
            }
            R.id.action_cover_candidates -> {
                showCoverCandidates()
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
            R.id.action_ai_suggest -> {
                startAiMetadataSuggestion()
                true
            }
            R.id.action_undo_tag_edit -> {
                confirmUndoIndividualTagEdit()
                true
            }
            else -> super.onOptionsItemSelected(item)
        }
    }

    private fun blockVaultEditor(): Boolean {
        if (!isVaultEditor()) return false
        showToast(R.string.tag_editor_vault_blocked, Toast.LENGTH_LONG)
        return true
    }

    private fun startIdentification() {
        if (blockVaultEditor()) return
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
                val enriched = identifyRepository.enrichCandidate(result.track!!)
                val report = confidenceFor(
                    fingerprintScore = enriched.score,
                    candidateTitle = enriched.title,
                    candidateArtist = enriched.artist,
                    candidateAlbum = enriched.album,
                    candidateDurationSeconds = enriched.durationSeconds.takeIf { it > 0 },
                    hasCover = enriched.coverUrl != null,
                    hasSyncedLyrics = null
                )
                showResultDialog(enriched, report)
            }
        }
    }

    private fun showKeyDialog() {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val pad = resources.getDimensionPixelSize(R.dimen.pref_title_padding)
            setPadding(pad, pad, pad, pad)
        }
        val tokenInput = EditText(this).apply {
            hint = getString(R.string.identify_audd_token)
            setText(identifyKeys.auddToken)
        }
        val consentInput = CheckBox(this).apply {
            text = getString(R.string.identify_audd_consent)
            isChecked = identifyKeys.auddAudioConsent
        }
        val legacyInput = CheckBox(this).apply {
            text = getString(R.string.identify_legacy_acoustid)
            isChecked = identifyKeys.provider == IdentifyProvider.ACOUSTID
        }
        val fallbackInput = CheckBox(this).apply {
            text = getString(R.string.identify_fallback_consent)
            isChecked = identifyKeys.fallbackEnabled
        }
        val appInput = EditText(this).apply {
            hint = getString(R.string.identify_app_key)
            setText(identifyKeys.appKey)
        }
        val userInput = EditText(this).apply {
            hint = getString(R.string.identify_user_key)
            setText(identifyKeys.userKey)
        }
        fun updateLegacyFields() {
            val visibility = if (legacyInput.isChecked) View.VISIBLE else View.GONE
            appInput.visibility = visibility
            userInput.visibility = visibility
        }
        legacyInput.setOnCheckedChangeListener { _, _ -> updateLegacyFields() }
        updateLegacyFields()
        container.addView(tokenInput)
        container.addView(consentInput)
        container.addView(legacyInput)
        container.addView(fallbackInput)
        container.addView(appInput)
        container.addView(userInput)
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.identify_configure_title)
            .setMessage(R.string.identify_configure_note)
            .setView(container)
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                identifyKeys.provider = if (legacyInput.isChecked) {
                    IdentifyProvider.ACOUSTID
                } else {
                    IdentifyProvider.AUDD
                }
                identifyKeys.auddToken = tokenInput.text.toString()
                identifyKeys.auddAudioConsent = consentInput.isChecked
                identifyKeys.fallbackEnabled = fallbackInput.isChecked
                identifyKeys.appKey = appInput.text.toString()
                identifyKeys.userKey = userInput.text.toString()
                showToast(R.string.identify_keys_saved, Toast.LENGTH_LONG)
            }
            .show()
            .colorButtons()
    }

    /**
     * A2/C6 — Score combinado para un candidato: huella + texto + duración + hermanos de
     * carpeta (álbum) + nombre de carpeta + portada/letra. Lee los campos en el hilo
     * principal y el resto (duración real, hermanos) en IO.
     */
    private suspend fun confidenceFor(
        fingerprintScore: Float?,
        candidateTitle: String?,
        candidateArtist: String?,
        candidateAlbum: String?,
        candidateDurationSeconds: Int?,
        hasCover: Boolean?,
        hasSyncedLyrics: Boolean?
    ): ConfidenceReport {
        val localTitle = binding.songText.text?.toString()
        val localArtist = binding.artistText.text?.toString()
        val localAlbum = binding.albumText.text?.toString()
        val path = currentSongPath().orEmpty()
        return withContext(Dispatchers.IO) {
            val siblings = try {
                // songsByFilePath es por ruta exacta: se filtra la biblioteca por carpeta padre.
                val parent = File(path).parent
                if (parent == null) emptyList() else songRepository.songs()
                    .filter { File(it.data).parent == parent }
                    .map { SiblingInfo(it.data, it.albumName) }
            } catch (e: Exception) {
                emptyList()
            }
            MatchConfidence.score(
                MatchSignalsFactory.build(
                    local = LocalTrackInfo(path, localTitle, localArtist, localAlbum, currentDurationSeconds()),
                    fingerprintScore = fingerprintScore,
                    candidateTitle = candidateTitle,
                    candidateArtist = candidateArtist,
                    candidateAlbum = candidateAlbum,
                    candidateDurationSeconds = candidateDurationSeconds,
                    siblings = siblings,
                    hasCover = hasCover,
                    hasSyncedLyrics = hasSyncedLyrics
                )
            )
        }
    }

    private fun showResultDialog(track: IdentifiedTrack, report: ConfidenceReport? = null) {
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
        val threshold = MatchConfidencePrefs.threshold(this)
        val fullMsg = if (report != null) msg + "\n\n" + ConfidenceUi.describe(this, report, threshold) else msg
        val passes = report?.passes(threshold) ?: true
        if (artistMismatch) {
            lifecycleScope.launch { recordActivity(AppActivityKind.ARTIST_MISMATCH_SUGGESTED) }
        }
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.identify_title)
            .setMessage(fullMsg)
            .setNegativeButton(R.string.action_cancel, null)
            .setNeutralButton(R.string.tag_confidence_threshold_button) { _, _ ->
                ConfidenceUi.showThresholdDialog(this) { showResultDialog(track, report) }
            }
            .setPositiveButton(
                when {
                    artistMismatch -> R.string.identify_artist_mismatch_apply
                    !passes -> R.string.tag_confidence_apply_anyway
                    else -> R.string.identify_apply
                }
            ) { _, _ ->
                binding.songText.setText(title)
                binding.artistText.setText(artist)
                if (track.album != null) binding.albumText.setText(album)
                track.genre?.let { binding.genreText.setText(it) }
                track.year?.let { binding.yearText.setText(it.toString()) }
                track.coverUrl?.let { loadCoverOnline(it) }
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

    private fun startAiMetadataSuggestion() {
        if (blockVaultEditor()) return
        if (nvidiaAiAssistant.requiresNvidiaKey() &&
            !nvidiaAiKeys.hasApiKey() &&
            !nvidiaAiAssistant.hasCloudFallback()
        ) {
            showAiKeyDialog()
            return
        }
        val current = currentSongForAi()
        val sentFields = listOf(
            "Título: ${current.title}",
            "Artista: ${current.artistName}",
            "Álbum: ${current.albumName}",
            binding.genreText.text.toString().takeIf(String::isNotBlank)?.let { "Género: $it" },
            current.year.takeIf { it > 0 }?.let { "Año: $it" }
        ).filterNotNull().joinToString("\n")
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.tag_automation_ai_title)
            .setMessage(
                getString(
                    R.string.dj_session_enrich_cloud_consent,
                    nvidiaAiAssistant.currentProviderName()
                ) + "\n\n$sentFields"
            )
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(android.R.string.ok) { _, _ -> requestAiSuggestion(current) }
            .show()
            .colorButtons()
    }

    private fun showAiKeyDialog() {
        val input = EditText(this).apply {
            hint = getString(R.string.nvidia_ai_key_hint)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            setSingleLine(true)
        }
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.nvidia_ai_title)
            .setMessage(R.string.nvidia_ai_key_dialog)
            .setView(input)
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(R.string.nvidia_ai_key_save, null)
            .show()
            .apply {
                getButton(android.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                    val key = input.text.toString()
                    if (key.isBlank()) {
                        input.error = getString(R.string.nvidia_ai_key_required)
                        return@setOnClickListener
                    }
                    try {
                        nvidiaAiKeys.apiKey = key
                        dismiss()
                        startAiMetadataSuggestion()
                    } catch (e: Exception) {
                        input.error = getString(
                            R.string.nvidia_ai_key_save_failed,
                            e.message ?: e.javaClass.simpleName
                        )
                    }
                }
            }
            .colorButtons()
    }

    private fun currentSongForAi(): Song {
        val current = songRepository.song(id)
        return Song(
            id = current.id,
            title = binding.songText.text.toString(),
            trackNumber = current.trackNumber,
            year = binding.yearText.text.toString().toIntOrNull() ?: current.year,
            duration = current.duration,
            data = current.data,
            dateModified = current.dateModified,
            albumId = current.albumId,
            albumName = binding.albumText.text.toString(),
            artistId = current.artistId,
            artistName = binding.artistText.text.toString(),
            composer = binding.songComposerText.text.toString(),
            albumArtist = binding.albumArtistText.text.toString()
        )
    }

    private fun requestAiSuggestion(song: Song) {
        if (blockVaultEditor()) return
        val progress = MaterialAlertDialogBuilder(this)
            .setTitle(R.string.tag_automation_ai_title)
            .setMessage(R.string.tag_automation_ai_working)
            .setCancelable(false)
            .show()
            .colorButtons()
        lifecycleScope.launch {
            try {
                val result = nvidiaAiAssistant.suggest(song, binding.genreText.text.toString())
                val suggestion = result.getOrNull()
                if (suggestion == null) {
                    showToast(
                        getString(
                            R.string.tag_automation_ai_error,
                            result.exceptionOrNull()?.message ?: getString(R.string.tag_automation_apply_failed)
                        ),
                        Toast.LENGTH_LONG
                    )
                    return@launch
                }
                val message = buildString {
                    appendLine("Título: ${suggestion.title ?: "—"}")
                    appendLine("Artista: ${suggestion.artist ?: "—"}")
                    appendLine("Álbum: ${suggestion.album ?: "—"}")
                    appendLine("Año: ${suggestion.year ?: "—"} · Género: ${suggestion.genre ?: "—"}")
                    append(getString(R.string.dj_session_enrich_cloud_unverified, nvidiaAiAssistant.lastProviderName()))
                }
                MaterialAlertDialogBuilder(this@SongTagEditorActivity)
                    .setTitle(R.string.tag_automation_ai_title)
                    .setMessage(message)
                    .setNegativeButton(R.string.action_cancel, null)
                    .setPositiveButton(R.string.tag_automation_apply) { _, _ ->
                        suggestion.title?.let { binding.songText.setText(it) }
                        suggestion.artist?.let { binding.artistText.setText(it) }
                        suggestion.album?.let { binding.albumText.setText(it) }
                        suggestion.genre?.let { binding.genreText.setText(it) }
                        suggestion.year?.let { binding.yearText.setText(it.toString()) }
                        dataChanged()
                        showToast(R.string.identify_applied, Toast.LENGTH_SHORT)
                    }
                    .show()
                    .colorButtons()
            } finally {
                progress.dismiss()
            }
        }
    }

    /**
     * Busca la canción en MusicBrainz, baja la letra de LRCLIB y valida una portada
     * (Cover Art Archive → Deezer → iTunes). Todo en una sola pasada: el usuario
     * no debería tener que lanzar tres búsquedas para completar una carpeta.
     */
    private fun startMetadataSearch() {
        if (blockVaultEditor()) return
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
            val report = confidenceFor(
                fingerprintScore = null,
                candidateTitle = found.title,
                candidateArtist = found.artist,
                candidateAlbum = found.album,
                candidateDurationSeconds = null,
                hasCover = found.coverUrl != null,
                hasSyncedLyrics = lyrics?.let { MatchSignalsFactory.looksSynced(it.first) }
            )
            lastMetadataMbid = found.mbid
            progress.dismiss()
            showMetadataDialog(found, lyrics, report)
        }
    }

    private fun showMetadataDialog(
        metadata: TrackMetadata,
        lyrics: Pair<String, Boolean>?,
        report: ConfidenceReport? = null
    ) {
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
        val threshold = MatchConfidencePrefs.threshold(this)
        val fullMessage = if (report != null) {
            message + "\n\n" + ConfidenceUi.describe(this, report, threshold)
        } else {
            message
        }
        val passes = report?.passes(threshold) ?: true

        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.metadata_title)
            .setMessage(fullMessage)
            .setNegativeButton(R.string.action_cancel, null)
            .setNeutralButton(R.string.tag_confidence_threshold_button) { _, _ ->
                ConfidenceUi.showThresholdDialog(this) { showMetadataDialog(metadata, lyrics, report) }
            }
            .setPositiveButton(if (passes) R.string.metadata_apply else R.string.tag_confidence_apply_anyway) { _, _ ->
                applyMetadata(metadata, lyrics)
            }
            .show()
            .colorButtons()
    }

    /**
     * A5 — elección manual entre portadas candidatas (Cover Art Archive → Deezer → iTunes).
     * Consulta todas las fuentes, valida cada imagen y aplica la elegida al editor.
     */
    private fun showCoverCandidates() {
        if (blockVaultEditor()) return
        val title = binding.songText.text.toString().trim()
        val artist = binding.artistText.text.toString().trim()
        if (title.isEmpty()) {
            showToast(R.string.metadata_no_title, Toast.LENGTH_SHORT)
            return
        }
        if (!PreferenceUtil.networkMetadataEnabled) {
            showToast(R.string.network_metadata_disabled, Toast.LENGTH_LONG)
            return
        }
        val progress = MaterialAlertDialogBuilder(this)
            .setTitle(R.string.cover_candidates_title)
            .setMessage(R.string.cover_candidates_searching)
            .setCancelable(false)
            .show()
        lifecycleScope.launch {
            val candidates = coverArtService.findCoverCandidates(
                mbid = lastMetadataMbid,
                title = title,
                artist = artist.takeIf { it.isNotEmpty() }
            )
            progress.dismiss()
            if (candidates.isEmpty()) {
                showToast(R.string.cover_candidates_empty, Toast.LENGTH_LONG)
                return@launch
            }
            val localAlbum = binding.albumText.text?.toString().orEmpty()
            val labels = candidates.map { candidate ->
                val source = when (candidate.source) {
                    "CAA" -> getString(R.string.cover_candidates_source_caa)
                    "Deezer" -> getString(R.string.cover_candidates_source_deezer)
                    "iTunes" -> getString(R.string.cover_candidates_source_itunes)
                    else -> candidate.source
                }
                val confidence = CoverCandidateConfidence.report(
                    candidate = candidate,
                    localTitle = title,
                    localArtist = artist,
                    localAlbum = localAlbum,
                    localDurationSeconds = currentDurationSeconds()
                )
                getString(
                    R.string.cover_candidates_source_with_confidence,
                    source,
                    confidence.score,
                    ConfidenceUi.levelLabel(this@SongTagEditorActivity, confidence.level)
                )
            }.toTypedArray()
            MaterialAlertDialogBuilder(this@SongTagEditorActivity)
                .setTitle(R.string.cover_candidates_title)
                .setItems(labels) { _, which ->
                    loadCoverOnline(candidates[which].url)
                    showToast(R.string.cover_candidates_applied, Toast.LENGTH_SHORT)
                }
                .setNegativeButton(R.string.action_cancel, null)
                .show()
                .colorButtons()
        }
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
        if (blockVaultEditor()) return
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
                    pendingArtworkBytes = null
                    pendingArtworkMimeTypes = emptyList()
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
        if (blockVaultEditor()) return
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
        if (blockVaultEditor()) return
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
        val title = getString(
            R.string.task_analysis_audio_title,
            File(path).nameWithoutExtension
        )
        val task = TaskCenter.start(
            kind = TaskKind.ANALYSIS,
            title = title,
            detail = getString(R.string.audio_ai_analyzing),
            canPause = true,
            onCancel = { audioAnalysisJob?.cancel() }
        )
        taskNotifications.showProgress(
            task.id,
            title,
            getString(R.string.audio_ai_analyzing),
            openClass = SongTagEditorActivity::class.java
        )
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
                            taskNotifications.showProgress(
                                task.id,
                                title,
                                message,
                                openClass = SongTagEditorActivity::class.java
                            )
                        }
                    }
                }
                // Liberamos el motor nativo apenas termino: el análisis es puntual.
                AudioTagService.release()
                released = true
                progress.dismiss()
                if (!result.available) {
                    val message = result.error ?: "?"
                    val detail = getString(R.string.audio_ai_download_error, message)
                    task.fail(detail)
                    taskNotifications.showResult(
                        task.id, title, detail, SongTagEditorActivity::class.java
                    )
                    showToast(detail, Toast.LENGTH_LONG)
                    return@launch
                }
                if (result.labels.isEmpty()) {
                    val detail = getString(R.string.audio_ai_no_labels)
                    task.complete(detail)
                    taskNotifications.showResult(
                        task.id, title, detail, SongTagEditorActivity::class.java
                    )
                    showToast(R.string.audio_ai_no_labels, Toast.LENGTH_LONG)
                    return@launch
                }
                val detail = getString(R.string.audio_ai_result_title)
                task.complete(detail)
                taskNotifications.showResult(
                    task.id, title, detail, SongTagEditorActivity::class.java
                )
                showAudioAnalysis(result)
            } catch (e: TaskCancelledException) {
                progress.dismiss()
                if (task.isCancelled) {
                    taskNotifications.showResult(
                        task.id,
                        title,
                        getString(R.string.task_state_cancelled),
                        SongTagEditorActivity::class.java
                    )
                }
            } catch (e: CancellationException) {
                progress.dismiss()
                if (task.isCancelled) {
                    taskNotifications.showResult(
                        task.id,
                        title,
                        getString(R.string.task_state_cancelled),
                        SongTagEditorActivity::class.java
                    )
                }
                throw e
            } finally {
                if (task.isActive) {
                    val detail = getString(R.string.task_interrupted)
                    task.fail(detail)
                    taskNotifications.showResult(
                        task.id, title, detail, SongTagEditorActivity::class.java
                    )
                }
                if (!released) AudioTagService.release()
                if (audioAnalysisJob === coroutineContext[Job]) audioAnalysisJob = null
            }
        }
    }

    private fun showAudioAnalysis(result: AudioTagService.AudioTagResult) {
        val labels = result.labels
        val genre = labels.firstOrNull { it.category == "genre" }?.name
        val message = buildString {
            // C2: voz/instrumental explícito y confianza visible por etiqueta.
            if (result.instrumental) {
                appendLine(getString(R.string.audio_ai_instrumental))
            } else {
                appendLine(
                    getString(
                        R.string.audio_ai_voice_detected,
                        (result.voiceScore * 100f).roundToInt().coerceIn(0, 100)
                    )
                )
            }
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
        val names = labels.filter { it.category == category }.joinToString(", ") { label ->
            getString(
                R.string.audio_ai_label_scored,
                label.name,
                (label.score * 100f).roundToInt().coerceIn(0, 100)
            )
        }
        return if (names.isBlank()) "" else "${getString(titleRes)}: $names"
    }

    override fun onDestroy() {
        DjAssistantContextStore.update {
            it.copy(
                surface = DjSurface.HOME,
                audioUploadAuthorized = false
            )
        }
        super.onDestroy()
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
