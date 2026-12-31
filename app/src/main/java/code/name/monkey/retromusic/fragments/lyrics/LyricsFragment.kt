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
package code.name.monkey.retromusic.fragments.lyrics

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import android.text.InputType
import android.view.*
import android.widget.Toast
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import androidx.transition.Fade
import code.name.monkey.appthemehelper.common.ATHToolbarActivity
import code.name.monkey.appthemehelper.util.ToolbarContentTintHelper
import code.name.monkey.appthemehelper.util.VersionUtils
import code.name.monkey.retromusic.R
import code.name.monkey.retromusic.activities.lyrics.LyricVerseShareActivity
import code.name.monkey.retromusic.activities.tageditor.ConfidenceUi
import code.name.monkey.retromusic.activities.tageditor.TagWriter
import code.name.monkey.retromusic.databinding.FragmentLyricsBinding
import code.name.monkey.retromusic.extensions.accentColor
import code.name.monkey.retromusic.extensions.colorButtons
import code.name.monkey.retromusic.extensions.materialDialog
import code.name.monkey.retromusic.extensions.openUrl
import code.name.monkey.retromusic.extensions.uri
import code.name.monkey.retromusic.fragments.base.AbsMainActivityFragment
import code.name.monkey.retromusic.helper.MusicPlayerRemote
import code.name.monkey.retromusic.helper.MusicProgressViewUpdateHelper
import code.name.monkey.retromusic.lyrics.LrcOffsetAdjuster
import code.name.monkey.retromusic.lyrics.LrcValidator
import code.name.monkey.retromusic.lyrics.LyricTextUtils
import code.name.monkey.retromusic.lyrics.LrcView
import code.name.monkey.retromusic.lyrics.LyricsFormats
import code.name.monkey.retromusic.lyrics.LyricsQuality
import code.name.monkey.retromusic.lyrics.provider.LyricsCandidateConfidence
import code.name.monkey.retromusic.lyrics.provider.LyricsOrchestrator
import code.name.monkey.retromusic.lyrics.provider.LyricsRemoteSearch
import code.name.monkey.retromusic.lyrics.provider.LyricsTranslationStore
import code.name.monkey.retromusic.lyrics.provider.LyricsTranslator
import code.name.monkey.retromusic.lyrics.provider.ResolvedLyrics
import code.name.monkey.retromusic.lyrics.provider.RomanizationHelper
import code.name.monkey.retromusic.lyrics.provider.LocalLyricsTranslationEngine
import code.name.monkey.retromusic.lyrics.provider.RemoteLyricsTranslationEngine
import code.name.monkey.retromusic.model.AudioTagInfo
import code.name.monkey.retromusic.model.Song
import code.name.monkey.retromusic.service.vault.isVaultContent
import code.name.monkey.retromusic.util.FileUtils
import code.name.monkey.retromusic.util.LyricUtil
import code.name.monkey.retromusic.util.NvidiaAiKeyProvider
import code.name.monkey.retromusic.util.PreferenceUtil
import code.name.monkey.retromusic.util.UriUtil
import com.afollestad.materialdialogs.input.input
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jaudiotagger.audio.AudioFileIO
import org.koin.android.ext.android.inject
import org.jaudiotagger.tag.FieldKey
import java.io.File
import java.io.FileOutputStream
import java.util.*
import kotlin.collections.set

class LyricsFragment : AbsMainActivityFragment(R.layout.fragment_lyrics),
    MusicProgressViewUpdateHelper.Callback {

    private var _binding: FragmentLyricsBinding? = null
    private val binding get() = _binding!!
    private lateinit var song: Song
    private val translationStore by inject<LyricsTranslationStore>()
    private val remoteTranslator by inject<RemoteLyricsTranslationEngine>()
    private val localTranslator by inject<LocalLyricsTranslationEngine>()
    private val nvidiaKeys by inject<NvidiaAiKeyProvider>()

    private lateinit var normalLyricsLauncher: ActivityResultLauncher<IntentSenderRequest>
    private lateinit var editSyncedLyricsLauncher: ActivityResultLauncher<IntentSenderRequest>
    private lateinit var importLyricsLauncher: ActivityResultLauncher<Array<String>>

    private lateinit var cacheFile: File
    private var syncedLyrics: String = ""
    private var currentProgressMs: Long = 0L
    private var translatedLyrics: String? = null
    private var translationVisible: Boolean = false
    private lateinit var syncedFileUri: Uri

    private var lyricsType: LyricsType = LyricsType.NORMAL_LYRICS

    private val googleSearchLrcUrl: String
        get() {
            if (isVaultSong(song)) return ""
            var baseUrl = "http://www.google.com/search?"
            var query = song.title + "+" + song.artistName
            query = "q=" + query.replace(" ", "+") + " lyrics"
            baseUrl += query
            return baseUrl
        }

    private lateinit var updateHelper: MusicProgressViewUpdateHelper

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Normal lyrics launcher
        normalLyricsLauncher =
            registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
                if (it.resultCode == Activity.RESULT_OK && !isVaultSong(song)) {
                    FileUtils.copyFileToUri(requireContext(), cacheFile, song.uri)
                    loadLyrics()
                }
            }
        editSyncedLyricsLauncher =
            registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
                if (it.resultCode == Activity.RESULT_OK && !isVaultSong(song)) {
                    requireContext().contentResolver.openOutputStream(syncedFileUri)?.use { os ->
                        (os as FileOutputStream).channel.truncate(0)
                        os.write(syncedLyrics.toByteArray())
                        os.flush()
                    }
                    loadLyrics()
                }
            }
        // B2: importar letra desde archivo LRC/LRC mejorado, Lyricsfile (LRCLIB) o TTML.
        importLyricsLauncher =
            registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
                if (uri != null) importLyricsFromUri(uri)
            }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        enterTransition = Fade()
        exitTransition = Fade()
        _binding = FragmentLyricsBinding.bind(view)
        updateHelper = MusicProgressViewUpdateHelper(this, 500, 1000)
        updateTitleSong()
        setupLyricsView()
        loadLyrics()

        setupWakelock()
        setupViews()
        setupToolbar()
    }

    private fun setupLyricsView() {
        binding.lyricsView.apply {
            setCurrentColor(accentColor())
            setTimeTextColor(accentColor())
            setTimelineColor(accentColor())
            setTimelineTextColor(accentColor())
            setDraggable(true, LrcView.OnPlayClickListener {
                MusicPlayerRemote.seekTo(it.toInt())
                return@OnPlayClickListener true
            })
        }
    }

    override fun onUpdateProgressViews(progress: Int, total: Int) {
        currentProgressMs = progress.toLong()
        binding.lyricsView.updateTime(progress.toLong())
        binding.wordLyricsView.updateTime(progress.toLong())
    }

    private fun setupViews() {
        binding.editButton.accentColor()
        binding.editButton.setOnClickListener {
            when (lyricsType) {
                LyricsType.SYNCED_LYRICS -> {
                    editSyncedLyrics()
                }
                LyricsType.NORMAL_LYRICS -> {
                    editNormalLyrics()
                }
            }
        }
    }

    override fun onPlayingMetaChanged() {
        super.onPlayingMetaChanged()
        updateTitleSong()
        loadLyrics()
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        updateTitleSong()
        loadLyrics()
    }

    private fun updateTitleSong() {
        song = MusicPlayerRemote.currentSong
    }

    private fun isVaultSong(song: Song): Boolean {
        if (song.isVaultContent()) return true
        val ctx = context ?: return true
        return song.isVaultContent(ctx)
    }

    private fun showVaultLyricsBlocked() {
        android.widget.Toast.makeText(
            requireContext(),
            R.string.lyrics_vault_blocked,
            android.widget.Toast.LENGTH_LONG
        ).show()
    }

    private fun setupToolbar() {
        mainActivity.setSupportActionBar(binding.toolbar)
        ToolbarContentTintHelper.colorBackButton(binding.toolbar)
        binding.toolbar.setNavigationOnClickListener {
            findNavController().navigateUp()
        }
    }

    private fun setupWakelock() {
        requireActivity().window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    override fun onCreateMenu(menu: Menu, inflater: MenuInflater) {
        inflater.inflate(R.menu.menu_lyrics, menu)
        ToolbarContentTintHelper.handleOnCreateOptionsMenu(
            requireContext(),
            binding.toolbar,
            menu,
            ATHToolbarActivity.getToolbarBackgroundColor(binding.toolbar)
        )
    }

    override fun onMenuItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            R.id.action_search -> {
                if (isVaultSong(song)) {
                    showVaultLyricsBlocked()
                } else {
                    openUrl(googleSearchLrcUrl)
                }
            }
            R.id.action_lyrics_candidates -> showCandidatePicker()
            R.id.action_lyrics_force_refresh -> loadRemoteLyrics(force = true)
            R.id.action_lyrics_translate -> translateLyrics()
            R.id.action_lyrics_adjust_offset -> adjustLyricsOffset()
            R.id.action_lyrics_sync_lines -> syncLyricsLines()
            R.id.action_lyrics_share_verse -> shareCurrentVerse()
            R.id.action_lyrics_share_card -> shareCurrentVerseCard()
            R.id.action_lyrics_toggle_translation -> toggleTranslation()
            R.id.action_lyrics_import -> {
                if (isVaultSong(song)) {
                    showVaultLyricsBlocked()
                } else {
                    importLyricsLauncher.launch(arrayOf("*/*"))
                }
            }
        }
        return false
    }

    /**
     * B2: lee un archivo elegido por el usuario, detecta el formato (LRC, LRC mejorado,
     * Lyricsfile YAML o TTML), lo convierte a LRC y lo guarda como letra sincronizada.
     */
    private fun importLyricsFromUri(uri: Uri) {
        if (isVaultSong(song)) {
            showVaultLyricsBlocked()
            return
        }
        val appContext = requireContext().applicationContext
        viewLifecycleOwner.lifecycleScope.launch {
            val content = withContext(Dispatchers.IO) {
                runCatching {
                    appContext.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                }.getOrNull()
            }
            if (content.isNullOrBlank()) {
                showLyricsMessage(R.string.lyrics_import_error)
                return@launch
            }
            val lines = LyricsFormats.parseAny(content)
            if (lines.isEmpty()) {
                showLyricsMessage(R.string.lyrics_import_empty)
                return@launch
            }
            var lrc = LyricsFormats.toLrc(lines, withWords = LyricsFormats.hasWordSync(lines))
            val validation = LrcValidator.validate(lrc, song.duration)
            if (validation.hasErrors) {
                lrc = LrcValidator.autoFix(lrc, song.duration)
            }
            saveSyncedLyricsContent(lrc)
            showLyricsMessage(R.string.lyrics_import_success)
            if (!VersionUtils.hasR()) {
                loadLyrics()
            }
        }
    }

    @SuppressLint("CheckResult")
    private fun editNormalLyrics(lyrics: String? = null) {
        if (isVaultSong(song)) {
            showVaultLyricsBlocked()
            return
        }
        val file = File(song.data)
        val content = lyrics ?: try {
            AudioFileIO.read(file).tagOrCreateDefault.getFirst(FieldKey.LYRICS)
        } catch (e: Exception) {
            e.printStackTrace()
            ""
        }

        val song = song

        materialDialog().show {
            title(res = R.string.edit_normal_lyrics)
            input(
                hintRes = R.string.paste_lyrics_here,
                prefill = content,
                inputType = InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_CLASS_TEXT
            ) { _, input ->
                val fieldKeyValueMap = EnumMap<FieldKey, String>(FieldKey::class.java)
                fieldKeyValueMap[FieldKey.LYRICS] = input.toString()
                viewLifecycleOwner.lifecycleScope.launch {
                    if (VersionUtils.hasR()) {
                        cacheFile = TagWriter.writeTagsToFilesR(
                            requireContext(), AudioTagInfo(
                                listOf(song.data), fieldKeyValueMap, null
                            )
                        )[0]
                        val pendingIntent =
                            MediaStore.createWriteRequest(
                                requireContext().contentResolver,
                                listOf(song.uri)
                            )

                        normalLyricsLauncher.launch(
                            IntentSenderRequest.Builder(pendingIntent).build()
                        )
                    } else {
                        TagWriter.writeTagsToFiles(
                            requireContext(), AudioTagInfo(
                                listOf(song.data), fieldKeyValueMap, null
                            )
                        )
                    }
                }
            }
            positiveButton(res = R.string.save) {
                loadNormalLyrics()
            }
            negativeButton(res = android.R.string.cancel)
        }
    }


    @SuppressLint("CheckResult")
    private fun editSyncedLyrics(lyrics: String? = null) {
        if (isVaultSong(song)) {
            showVaultLyricsBlocked()
            return
        }
        val content = lyrics ?: LyricUtil.getStringFromLrc(LyricUtil.getSyncedLyricsFile(song))

        val song = song
        materialDialog().show {
            title(res = R.string.edit_synced_lyrics)
            input(
                hintRes = R.string.paste_timeframe_lyrics_here,
                prefill = content,
                inputType = InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_CLASS_TEXT
            ) { _, input ->
                val candidate = input.toString()
                // B4: valida el LRC antes de guardar (errores bloquean salvo que el usuario insista).
                val validation = LrcValidator.validate(candidate, song.duration)
                if (validation.hasErrors) {
                    MaterialAlertDialogBuilder(requireContext())
                        .setTitle(R.string.lyrics_lrc_invalid_title)
                        .setMessage(R.string.lyrics_lrc_invalid_message)
                        .setPositiveButton(R.string.lyrics_lrc_autofix) { _, _ ->
                            saveSyncedLyricsContent(LrcValidator.autoFix(candidate, song.duration))
                        }
                        .setNeutralButton(R.string.lyrics_lrc_save_anyway) { _, _ ->
                            saveSyncedLyricsContent(candidate)
                        }
                        .setNegativeButton(android.R.string.cancel, null)
                        .show()
                } else {
                    saveSyncedLyricsContent(candidate)
                }
            }
            positiveButton(res = R.string.save) {
                loadLRCLyrics()
            }
            negativeButton(res = android.R.string.cancel)
        }
    }

    /** B4: escribe el LRC validado/corregido según API (con MediaStore.createWriteRequest en R+). */
    private fun saveSyncedLyricsContent(content: String) {
        if (isVaultSong(song)) {
            showVaultLyricsBlocked()
            return
        }
        if (VersionUtils.hasR()) {
            syncedLyrics = content
            val lrcFile = LyricUtil.getSyncedLyricsFile(song)
            if (lrcFile?.exists() == true) {
                syncedFileUri =
                    UriUtil.getUriFromPath(requireContext(), lrcFile.absolutePath)
                val pendingIntent =
                    MediaStore.createWriteRequest(
                        requireContext().contentResolver,
                        listOf(syncedFileUri)
                    )
                editSyncedLyricsLauncher.launch(
                    IntentSenderRequest.Builder(pendingIntent).build()
                )
            } else {
                val fieldKeyValueMap = EnumMap<FieldKey, String>(FieldKey::class.java)
                fieldKeyValueMap[FieldKey.LYRICS] = content
                viewLifecycleOwner.lifecycleScope.launch {
                    cacheFile = TagWriter.writeTagsToFilesR(
                        requireContext(),
                        AudioTagInfo(listOf(song.data), fieldKeyValueMap, null)
                    )[0]
                    val pendingIntent = MediaStore.createWriteRequest(
                        requireContext().contentResolver,
                        listOf(song.uri)
                    )

                    normalLyricsLauncher.launch(
                        IntentSenderRequest.Builder(pendingIntent).build()
                    )
                }
            }
        } else {
            LyricUtil.writeLrc(song, content)
        }
    }

    private fun clearTranslation() {
        translatedLyrics = null
        translationVisible = false
        if (_binding != null) {
            binding.translatedLyrics.text = ""
            binding.translatedLyricsContainer.isVisible = false
        }
    }

    private fun showTranslatedInline(text: String) {
        if (text.isBlank()) {
            showLyricsMessage(R.string.lyrics_translation_empty)
            return
        }
        translatedLyrics = text
        translationVisible = true
        val lines = LyricsFormats.parseAny(text)
        binding.translatedLyrics.text = if (lines.isEmpty()) text else LyricTextUtils.plainText(lines)
        binding.translatedLyricsContainer.isVisible = true
    }

    private fun toggleTranslation() {
        if (isVaultSong(song)) {
            showVaultLyricsBlocked()
            return
        }
        if (translationVisible) {
            translationVisible = false
            binding.translatedLyricsContainer.isVisible = false
            return
        }
        translatedLyrics?.let {
            showTranslatedInline(it)
            return
        }
        val currentLrc = syncedLyrics.takeIf { it.isNotBlank() }
            ?: LyricUtil.getStringFromLrc(LyricUtil.getSyncedLyricsFile(song))
            ?: LyricUtil.getEmbeddedSyncedLyrics(song)
            ?: ""
        if (currentLrc.isBlank()) {
            showLyricsMessage(R.string.lyrics_translation_empty)
            return
        }
        viewLifecycleOwner.lifecycleScope.launch {
            val cached = withContext(Dispatchers.IO) {
                val sourceHash = LyricsTranslationStore.sourceHash(currentLrc)
                translationStore.all()
                    .filter { it.songId == song.id && it.sourceHash == sourceHash }
                    .maxByOrNull { it.updatedAt }
                    ?.text
            }
            if (cached != null) showTranslatedInline(cached)
            else showLyricsMessage(R.string.lyrics_translation_empty)
        }
    }

    private fun loadNormalLyrics() {
        clearTranslation()
        if (isVaultSong(song)) {
            binding.normalLyrics.isVisible = false
            binding.noLyricsFound.isVisible = true
            binding.noLyricsFound.setText(R.string.lyrics_vault_blocked)
            return
        }
        binding.noLyricsFound.setText(R.string.no_lyrics_found)
        val file = File(song.data)
        val lyrics = try {
            AudioFileIO.read(file).tagOrCreateDefault.getFirst(FieldKey.LYRICS)
        } catch (e: Exception) {
            e.printStackTrace()
            ""
        }
        binding.normalLyrics.isVisible = !lyrics.isNullOrEmpty()
        binding.noLyricsFound.isVisible = lyrics.isNullOrEmpty()
        binding.normalLyrics.text = lyrics
        warnIfLyricsSuspicious(lyrics)
    }

    /** B1: avisa si la letra parece corta, basura, mojibake o texto de relleno. */
    private fun warnIfLyricsSuspicious(text: String?) {
        val report = LyricsQuality.assess(text)
        if (!report.isSuspicious) return
        val message = when {
            LyricsQuality.Problem.URL_OR_AD in report.problems ->
                R.string.lyrics_quality_warning_ad
            LyricsQuality.Problem.MOJIBAKE in report.problems ->
                R.string.lyrics_quality_warning_mojibake
            LyricsQuality.Problem.PLACEHOLDER in report.problems ->
                R.string.lyrics_quality_warning_placeholder
            LyricsQuality.Problem.REPEATED in report.problems ->
                R.string.lyrics_quality_warning_repeated
            else -> R.string.lyrics_quality_warning_short
        }
        showLyricsMessage(message)
    }

    /**
     * @return success
     */
    private fun loadLRCLyrics(): Boolean {
        clearTranslation()
        if (isVaultSong(song)) return false
        val lrcFile = LyricUtil.getSyncedLyricsFile(song)
        val lrcContent = lrcFile?.let { LyricUtil.getStringFromLrc(it) }
            ?: LyricUtil.getEmbeddedSyncedLyrics(song)
        if (lrcContent.isNullOrBlank()) {
            binding.lyricsView.setLabel(getString(R.string.empty))
            return false
        }
        syncedLyrics = lrcContent
        // B2: parsear a TimedLine y verificar si hay word sync
        val lines = LyricsFormats.parseAny(lrcContent)
        val hasWords = LyricsFormats.hasWordSync(lines)
        if (hasWords && lines.isNotEmpty()) {
            // Mostrar WordLyricsView en lugar de LrcView
            binding.lyricsView.isVisible = false
            binding.wordLyricsView.isVisible = true
            binding.wordLyricsView.setLines(lines)
            warnIfLyricsSuspicious(lrcContent)
        } else {
            binding.wordLyricsView.isVisible = false
            binding.lyricsView.isVisible = true
            if (lrcFile != null) {
                binding.lyricsView.loadLrc(lrcFile)
            } else {
                binding.lyricsView.loadLrc(lrcContent)
            }
            warnIfLyricsSuspicious(lrcContent)
        }
        return true
    }

    private fun loadLyrics() {
        clearTranslation()
        if (isVaultSong(song)) {
            binding.lyricsView.isVisible = false
            binding.wordLyricsView.isVisible = false
            binding.normalLyrics.isVisible = false
            binding.noLyricsFound.isVisible = true
            binding.noLyricsFound.setText(R.string.lyrics_vault_blocked)
            binding.editButton.isVisible = false
            return
        }
        binding.editButton.isVisible = true
        binding.noLyricsFound.setText(R.string.no_lyrics_found)
        lyricsType = if (!loadLRCLyrics()) {
            binding.lyricsView.isVisible = false
            binding.wordLyricsView.isVisible = false
            loadNormalLyrics()
            // Si no hay letra local y las letras remotas están habilitadas, buscar en LRCLIB/NetEase.
            if (binding.normalLyrics.text.toString().isBlank() && PreferenceUtil.lyricsRemoteEnabled) {
                loadRemoteLyrics()
            }
            LyricsType.NORMAL_LYRICS
        } else {
            binding.normalLyrics.isVisible = false
            binding.noLyricsFound.isVisible = false
            // loadLRCLyrics() ya configuró la visibilidad correcta (LrcView o WordLyricsView)
            LyricsType.SYNCED_LYRICS
        }
    }

    private fun currentVerseText(): String {
        if (lyricsType == LyricsType.SYNCED_LYRICS) {
            val lines = LyricsFormats.parseAny(syncedLyrics)
            return LyricTextUtils.currentLine(lines, currentProgressMs)?.text?.trim().orEmpty()
        }
        return binding.normalLyrics.text.toString().trim()
    }

    private fun shareCurrentVerse() {
        if (isVaultSong(song)) {
            showVaultLyricsBlocked()
            return
        }
        val text = currentVerseText()
        if (text.isBlank()) {
            showLyricsMessage(R.string.lyrics_share_empty)
            return
        }
        val share = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, song.title)
            putExtra(Intent.EXTRA_TEXT, text)
        }
        startActivity(Intent.createChooser(share, getString(R.string.lyrics_action_share_verse)))
    }

    private fun shareCurrentVerseCard() {
        if (isVaultSong(song)) {
            showVaultLyricsBlocked()
            return
        }
        val text = currentVerseText()
        if (text.isBlank()) {
            showLyricsMessage(R.string.lyrics_share_empty)
            return
        }
        val candidates = if (lyricsType == LyricsType.SYNCED_LYRICS) {
            LyricsFormats.parseAny(syncedLyrics).map { it.text }
        } else {
            text.lines()
        }
        startActivity(
            Intent(requireContext(), LyricVerseShareActivity::class.java).apply {
                putExtra(LyricVerseShareActivity.EXTRA_SONG, song)
                putExtra(LyricVerseShareActivity.EXTRA_VERSE, text)
                putExtra(LyricVerseShareActivity.EXTRA_VERSES, candidates.toTypedArray())
            }
        )
    }

    /** B6: traducir letra sincronizada preservando timestamps (LyricsTranslator). */
    private fun translateLyrics() {
        if (isVaultSong(song)) {
            showVaultLyricsBlocked()
            return
        }
        val currentLrc = syncedLyrics.takeIf { it.isNotBlank() }
            ?: LyricUtil.getStringFromLrc(LyricUtil.getSyncedLyricsFile(song))
            ?: LyricUtil.getEmbeddedSyncedLyrics(song)
            ?: ""
        if (currentLrc.isBlank()) {
            showLyricsMessage(R.string.lyrics_candidates_empty)
            return
        }
        var lang = "es"
        materialDialog().show {
            title(res = R.string.lyrics_action_translate_title)
            input(
                hintRes = R.string.lyrics_action_translate_lang,
                prefill = "es",
                inputType = InputType.TYPE_CLASS_TEXT
            ) { _, text -> lang = text.toString() }
            positiveButton(res = R.string.lyrics_action_translate) {
                chooseTranslationProvider(currentLrc, lang)
            }
            negativeButton(res = android.R.string.cancel)
        }
    }

    private fun chooseTranslationProvider(currentLrc: String, lang: String) {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.lyrics_translate_provider_title)
            .setItems(
                arrayOf(
                    getString(R.string.lyrics_translate_local),
                    getString(R.string.lyrics_translate_cloud)
                )
            ) { _, which ->
                if (which == 0) translateWithLocal(currentLrc, lang)
                else requestCloudTranslation(currentLrc, lang)
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun translateWithLocal(currentLrc: String, lang: String) {
        val cached = translationStore.get(song.id, lang, currentLrc)
        if (cached != null) {
            showTranslatedInline(cached)
            return
        }
        showLyricsMessage(R.string.lyrics_local_translating)
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val translated = withContext(Dispatchers.IO) {
                    LyricsTranslator.translateLrc(currentLrc, lang, localTranslator)
                }
                val error = localTranslator.lastError
                if (error != null) {
                    showLyricsError(error)
                    return@launch
                }
                translationStore.put(song.id, lang, currentLrc, translated)
                showTranslatedInline(translated)
                showLyricsMessage(R.string.lyrics_translation_shown)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                showLyricsMessage(R.string.lyrics_action_translate_error)
            }
        }
    }

    private fun requestCloudTranslation(currentLrc: String, lang: String) {
        val cached = translationStore.get(song.id, lang, currentLrc)
        if (cached != null) {
            showTranslatedInline(cached)
            return
        }
        val hasKey = runCatching { nvidiaKeys.hasApiKey() }.getOrDefault(false)
        if (!hasKey) {
            showLyricsMessage(R.string.lyrics_cloud_key_missing)
            return
        }
        if (!PreferenceUtil.lyricsCloudTranslationEnabled) {
            MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.lyrics_cloud_consent_title)
                .setMessage(R.string.lyrics_cloud_consent_message)
                .setPositiveButton(R.string.lyrics_cloud_allow) { _, _ ->
                    PreferenceUtil.lyricsCloudTranslationEnabled = true
                    translateWithCloud(currentLrc, lang)
                }
                .setNegativeButton(android.R.string.cancel, null)
                .show()
        } else {
            translateWithCloud(currentLrc, lang)
        }
    }

    private fun translateWithCloud(currentLrc: String, lang: String) {
        showLyricsMessage(R.string.lyrics_cloud_translating)
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val translated = withContext(Dispatchers.IO) {
                    LyricsTranslator.translateLrc(currentLrc, lang, remoteTranslator)
                }
                val error = remoteTranslator.lastError
                if (error != null) {
                    showLyricsError(error)
                    return@launch
                }
                translationStore.put(song.id, lang, currentLrc, translated)
                showTranslatedInline(translated)
                showLyricsMessage(R.string.lyrics_translation_shown)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                showLyricsMessage(R.string.lyrics_action_translate_error)
            }
        }
    }

    private fun showLyricsError(message: String) {
        context?.let { Toast.makeText(it, message, Toast.LENGTH_LONG).show() }
    }

    /** B4: aplicar desfase global a la letra sincronizada (LrcOffsetAdjuster). */
    private fun adjustLyricsOffset() {
        if (isVaultSong(song)) {
            showVaultLyricsBlocked()
            return
        }
        val currentLrc = syncedLyrics.takeIf { it.isNotBlank() }
            ?: LyricUtil.getStringFromLrc(LyricUtil.getSyncedLyricsFile(song))
            ?: LyricUtil.getEmbeddedSyncedLyrics(song)
            ?: ""
        if (currentLrc.isBlank()) {
            showLyricsMessage(R.string.lyrics_candidates_empty)
            return
        }
        var offsetMs = 0L
        materialDialog().show {
            title(res = R.string.lyrics_action_adjust_offset_title)
            input(
                hintRes = R.string.lyrics_action_adjust_offset_ms,
                prefill = "0",
                inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_SIGNED
            ) { _, text -> offsetMs = text.toString().toLongOrNull() ?: 0L }
            positiveButton(res = R.string.lyrics_action_adjust_offset) {
                val adjusted = LrcOffsetAdjuster.applyOffset(currentLrc, offsetMs)
                editSyncedLyrics(lyrics = adjusted)
            }
            negativeButton(res = android.R.string.cancel)
        }
    }

    private fun syncLyricsLines() {
        if (isVaultSong(song)) {
            showVaultLyricsBlocked()
            return
        }
        val currentLrc = syncedLyrics.takeIf { it.isNotBlank() }
            ?: LyricUtil.getStringFromLrc(LyricUtil.getSyncedLyricsFile(song))
            ?: LyricUtil.getEmbeddedSyncedLyrics(song)
            ?: ""
        val lines = LyricsFormats.parseAny(currentLrc)
        if (lines.isEmpty()) {
            showLyricsMessage(R.string.lyrics_candidates_empty)
            return
        }
        var selectedLine = 0
        val labels = lines.map { line ->
            "${LyricsFormats.formatTimestamp(line.startMs)}  ${line.text}"
        }.toTypedArray()
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.lyrics_action_sync_lines_title)
            .setMessage(
                getString(
                    R.string.lyrics_action_sync_lines_message,
                    LyricsFormats.formatTimestamp(currentProgressMs)
                )
            )
            .setSingleChoiceItems(labels, 0) { _, which -> selectedLine = which }
            .setPositiveButton(R.string.lyrics_action_sync_lines_apply) { _, _ ->
                val adjusted = LrcOffsetAdjuster.applyLineSync(
                    currentLrc,
                    selectedLine,
                    currentProgressMs
                )
                editSyncedLyrics(lyrics = adjusted)
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun showCandidatePicker(strictDuration: Boolean = false) {
        if (isVaultSong(song)) {
            showVaultLyricsBlocked()
            return
        }
        if (!PreferenceUtil.lyricsRemoteEnabled) {
            showLyricsMessage(R.string.lyrics_remote_disabled)
            return
        }
        if (!PreferenceUtil.networkMetadataEnabled) {
            showLyricsMessage(R.string.network_metadata_disabled)
            return
        }
        val appContext = requireContext().applicationContext
        showLyricsMessage(R.string.lyrics_candidates_searching)
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val search = LyricsRemoteSearch(
                    remoteEnabled = PreferenceUtil.lyricsRemoteEnabled,
                    networkEnabled = PreferenceUtil.networkMetadataEnabled,
                    neteaseEnabled = PreferenceUtil.lyricsNetEaseFallback,
                    context = appContext
                )
                val songSec = (song.duration / 1000).toInt()
                val ranked = withContext(Dispatchers.IO) {
                    search.searchCandidates(
                        song = song,
                        title = song.title,
                        artist = song.artistName,
                        album = song.albumName.takeIf { it.isNotBlank() },
                        durationSec = songSec,
                        includeMismatched = true
                    )
                }
                if (ranked.isEmpty()) {
                    showLyricsMessage(R.string.lyrics_candidates_empty)
                    return@launch
                }
                // B3: filtro explícito por duración (±10 s) sobre las candidatas ya ordenadas.
                val visible = if (strictDuration) {
                    ranked.filter { rankedCandidate ->
                        val duration = rankedCandidate.candidate.durationSec
                        duration != null &&
                            kotlin.math.abs(duration - songSec.toDouble()) <= CANDIDATE_DURATION_FILTER_SEC
                    }
                } else {
                    ranked
                }
                if (visible.isEmpty()) {
                    MaterialAlertDialogBuilder(requireContext())
                        .setTitle(R.string.lyrics_choose_candidates)
                        .setMessage(R.string.lyrics_candidates_none_in_range)
                        .setNegativeButton(android.R.string.cancel, null)
                        .setPositiveButton(R.string.lyrics_candidates_show_all) { _, _ ->
                            showCandidatePicker(strictDuration = false)
                        }
                        .show()
                        .colorButtons()
                    return@launch
                }
                val labels = visible.map { rankedCandidate ->
                    val candidate = rankedCandidate.candidate
                    val details = buildString {
                        append(candidate.source.name)
                        candidate.albumName?.takeIf { it.isNotBlank() }?.let {
                            append(" · ").append(it)
                        }
                        candidate.durationSec?.let {
                            append(" · ").append(getString(R.string.lyrics_candidate_duration, it))
                        }
                    }
                    val report = LyricsCandidateConfidence.report(
                        candidate = candidate,
                        localTitle = song.title,
                        localArtist = song.artistName,
                        localAlbum = song.albumName.takeIf { it.isNotBlank() },
                        localDurationSeconds = songSec
                    )
                    val confidence = getString(
                        R.string.lyrics_candidate_confidence,
                        report.score,
                        ConfidenceUi.levelLabel(requireContext(), report.level)
                    )
                    getString(
                        R.string.lyrics_candidate_item,
                        candidate.trackName,
                        candidate.artistName,
                        details,
                        confidence
                    )
                }.toTypedArray()
                MaterialAlertDialogBuilder(requireContext())
                    .setTitle(R.string.lyrics_choose_candidates)
                    .setItems(labels) { _, which ->
                        val candidate = visible[which].candidate
                        viewLifecycleOwner.lifecycleScope.launch {
                            try {
                                val resolved = withContext(Dispatchers.IO) { search.resolve(candidate) }
                                if (resolved == null) {
                                    showLyricsMessage(R.string.lyrics_candidates_error)
                                } else {
                                    openResolvedLyrics(resolved)
                                }
                            } catch (e: CancellationException) {
                                throw e
                            } catch (_: Exception) {
                                showLyricsMessage(R.string.lyrics_candidates_error)
                            }
                        }
                    }
                    .setNeutralButton(
                        if (strictDuration) R.string.lyrics_candidates_show_all
                        else R.string.lyrics_candidates_filter_duration
                    ) { _, _ -> showCandidatePicker(strictDuration = !strictDuration) }
                    .setNegativeButton(android.R.string.cancel, null)
                    .show()
                    .colorButtons()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                showLyricsMessage(R.string.lyrics_candidates_error)
            }
        }
    }

    private fun openResolvedLyrics(resolved: ResolvedLyrics) {
        val synced = resolved.synced?.takeIf { it.isNotBlank() }
        val plain = resolved.plain?.takeIf { it.isNotBlank() }
        when {
            // N5: si la letra es no latina y hay romanización, se muestra junto al original.
            synced != null -> editSyncedLyrics(lyrics = mergeRomanization(synced, resolved.romanized))
            plain != null -> editNormalLyrics(
                lyrics = RomanizationHelper.mergePlain(plain, resolved.romanized)
            )
            else -> showLyricsMessage(R.string.lyrics_candidates_error)
        }
    }

    /**
     * N5: combina cada línea sincronizada con su romanización (misma marca de tiempo)
     * cuando el texto original necesita romanización (CJK, hangul, cirílico, etc.).
     */
    private fun mergeRomanization(synced: String, romanized: String?): String {
        if (romanized.isNullOrBlank()) return synced
        val timeTag = Regex("""^\[[^\]]+]""")
        val originalText = synced.lines().joinToString(" ") { line ->
            val trimmed = line.trim()
            val tag = timeTag.find(trimmed)?.value
            if (tag != null) trimmed.removePrefix(tag).trim() else trimmed
        }
        if (!RomanizationHelper.needsRomanization(originalText)) return synced
        val romanizedByTag = romanized.lines().mapNotNull { line ->
            val trimmed = line.trim()
            val tag = timeTag.find(trimmed)?.value ?: return@mapNotNull null
            val text = trimmed.removePrefix(tag).trim()
            if (text.isBlank()) null else tag to text
        }.toMap()
        if (romanizedByTag.isEmpty()) return synced
        return synced.lines().joinToString("\n") { line ->
            val trimmed = line.trim()
            val tag = timeTag.find(trimmed)?.value ?: return@joinToString line
            val text = trimmed.removePrefix(tag).trim()
            val rom = romanizedByTag[tag]
            if (text.isBlank() || rom.isNullOrBlank()) {
                line
            } else {
                tag + RomanizationHelper.formatForDisplay(text, rom)
            }
        }
    }

    private fun showLyricsMessage(messageRes: Int) {
        context?.let { Toast.makeText(it, messageRes, Toast.LENGTH_LONG).show() }
    }

    /**
     * Busca letra remota (LRCLIB primario → NetEase fallback opt-in) y la muestra en pantalla.
     * Nunca lanza: si no hay letra o falla la red, se deja el estado "no encontrada".
     */
    private fun loadRemoteLyrics(force: Boolean = false) {
        if (isVaultSong(song)) {
            showVaultLyricsBlocked()
            return
        }
        if (!PreferenceUtil.networkMetadataEnabled) {
            android.widget.Toast.makeText(
                requireContext(),
                R.string.network_metadata_disabled,
                android.widget.Toast.LENGTH_LONG
            ).show()
            return
        }
        if (force) {
            showLyricsMessage(R.string.lyrics_force_refreshing)
        }
        val appContext = requireContext().applicationContext
        viewLifecycleOwner.lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                LyricsOrchestrator(
                    remoteEnabled = PreferenceUtil.lyricsRemoteEnabled,
                    neteaseFallback = PreferenceUtil.lyricsNetEaseFallback,
                    networkEnabled = PreferenceUtil.networkMetadataEnabled,
                    context = appContext
                ).fetchLyrics(
                    song = song,
                    artistName = song.artistName,
                    trackName = song.title,
                    albumName = song.albumName.takeIf { it.isNotBlank() },
                    durationSec = (song.duration / 1000).toInt()
                )
            }
            withContext(Dispatchers.Main) {
                val text = result?.first ?: ""
                if (text.isNotBlank()) {
                    clearTranslation()
                    binding.normalLyrics.isVisible = true
                    binding.noLyricsFound.isVisible = false
                    binding.normalLyrics.text = text
                    // Marcar que ahora hay letra (aunque no sea sincronizada).
                    binding.lyricsView.isVisible = false
                    binding.wordLyricsView.isVisible = false
                    lyricsType = LyricsType.NORMAL_LYRICS
                    if (force) showLyricsMessage(R.string.lyrics_force_refreshed)
                } else if (force) {
                    // B3: el refresco forzado no encontró nada; se avisa sin borrar lo que ya se ve.
                    showLyricsMessage(R.string.lyrics_force_refresh_empty)
                } else {
                    binding.noLyricsFound.isVisible = true
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        updateHelper.start()
    }

    override fun onPause() {
        super.onPause()
        updateHelper.stop()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        if (MusicPlayerRemote.playingQueue.isNotEmpty())
            mainActivity.expandPanel()
        _binding = null
    }

    enum class LyricsType {
        NORMAL_LYRICS,
        SYNCED_LYRICS
    }
}

/** B3 — margen de duración (segundos) del filtro de candidatas de letra. */
private const val CANDIDATE_DURATION_FILTER_SEC = 10.0
