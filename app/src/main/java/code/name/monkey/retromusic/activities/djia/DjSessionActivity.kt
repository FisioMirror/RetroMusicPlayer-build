/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.activities.djia

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognizerIntent
import android.text.InputType
import code.name.monkey.retromusic.service.tts.TtsEngine
import android.view.LayoutInflater
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import code.name.monkey.retromusic.activities.base.AbsThemeActivity
import code.name.monkey.retromusic.extensions.DjPlaybackWatcher
import code.name.monkey.retromusic.extensions.djLinkToScroll
import code.name.monkey.retromusic.extensions.djScreenEnter
import code.name.monkey.retromusic.extensions.djScreenExit
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.RecyclerView
import code.name.monkey.retromusic.R
import code.name.monkey.retromusic.activities.InternalAudioEffectsActivity
import code.name.monkey.retromusic.activities.MainActivity
import code.name.monkey.retromusic.activities.MusicToolsLauncher
import code.name.monkey.retromusic.activities.tageditor.AbsTagEditorActivity
import code.name.monkey.retromusic.activities.tageditor.SongTagEditorActivity
import code.name.monkey.retromusic.db.DjAudioFeaturesDao
import code.name.monkey.retromusic.db.DjIntroOutroMarkerDao
import code.name.monkey.retromusic.db.DjIntroOutroMarkerEntity
import code.name.monkey.retromusic.db.DjAudioFeaturesEntity
import code.name.monkey.retromusic.db.PlaylistEntity
import code.name.monkey.retromusic.db.SongEntity
import code.name.monkey.retromusic.databinding.ActivityDjSessionBinding
import code.name.monkey.retromusic.extensions.DjPalette
import code.name.monkey.retromusic.extensions.applyDjCardSurface
import code.name.monkey.retromusic.extensions.applyDjChips
import code.name.monkey.retromusic.extensions.applyDjHeroSurface
import code.name.monkey.retromusic.extensions.applyDjOutlined
import code.name.monkey.retromusic.extensions.applyDjPrimary
import code.name.monkey.retromusic.extensions.applyDjTonal
import code.name.monkey.retromusic.extensions.djCrossfadeText
import code.name.monkey.retromusic.extensions.djConfirmPulse
import code.name.monkey.retromusic.extensions.djRotateChevron
import code.name.monkey.retromusic.extensions.djSetExpanded
import code.name.monkey.retromusic.extensions.roundedBg
import code.name.monkey.retromusic.extensions.withAlphaF
import code.name.monkey.retromusic.extensions.dpToPx
import code.name.monkey.retromusic.extensions.colorButtons
import code.name.monkey.retromusic.extensions.fadeSlideIn
import code.name.monkey.retromusic.extensions.installPressSpring
import code.name.monkey.retromusic.extensions.popIn
import code.name.monkey.retromusic.extensions.showToast
import code.name.monkey.retromusic.glide.RetroGlideExtension
import code.name.monkey.retromusic.glide.RetroGlideExtension.songCoverOptions
import code.name.monkey.retromusic.helper.MusicPlayerRemote
import code.name.monkey.retromusic.model.Song
import code.name.monkey.retromusic.repository.AppActivityKind
import code.name.monkey.retromusic.repository.AppActivityRepository
import code.name.monkey.retromusic.repository.IdentifyRepository
import code.name.monkey.retromusic.repository.MetadataRepository
import code.name.monkey.retromusic.repository.PendingTagItem
import code.name.monkey.retromusic.repository.PendingTagQueueRepository
import code.name.monkey.retromusic.repository.Repository
import code.name.monkey.retromusic.repository.SongRepository
import code.name.monkey.retromusic.repository.StatsRepository
import code.name.monkey.retromusic.repository.TrackMetadata
import code.name.monkey.retromusic.service.djia.AudioDspAnalyzer
import code.name.monkey.retromusic.service.djia.DjAssistantCommand
import code.name.monkey.retromusic.service.djia.DjAssistantCommandParser
import code.name.monkey.retromusic.service.djia.DjContextualCommand
import code.name.monkey.retromusic.service.djia.DjContextualLibraryPlanner
import code.name.monkey.retromusic.service.djia.ArtistFatigueDecay
import code.name.monkey.retromusic.service.djia.DjAction
import code.name.monkey.retromusic.service.djia.DjActionRequest
import code.name.monkey.retromusic.service.djia.DjAssistantContextStore
import code.name.monkey.retromusic.service.djia.DjAssistantPolicy
import code.name.monkey.retromusic.service.djia.DjAuthorization
import code.name.monkey.retromusic.service.djia.DjSurface
import code.name.monkey.retromusic.service.djia.updateSong
import code.name.monkey.retromusic.service.djia.AudioPcmDecoder
import code.name.monkey.retromusic.service.djia.SilenceDetector
import code.name.monkey.retromusic.service.djia.SilenceEdgeMerger
import code.name.monkey.retromusic.service.djia.SmartMixPlaylistBuilder
import code.name.monkey.retromusic.service.MusicService
import code.name.monkey.retromusic.service.djia.AudioTagFeatureParser
import code.name.monkey.retromusic.service.djia.BlockNarratorLlm
import code.name.monkey.retromusic.service.djia.DayPart
import code.name.monkey.retromusic.service.djia.DjBlockNarrator
import code.name.monkey.retromusic.service.djia.LlmDjAdapter
import code.name.monkey.retromusic.service.djia.LearnedTasteWeights
import code.name.monkey.retromusic.service.djia.LearnedWeight
import code.name.monkey.retromusic.service.djia.DayPartMixPlanner
import code.name.monkey.retromusic.service.djia.DjBlockCurator
import code.name.monkey.retromusic.service.djia.DjIaEngine
import code.name.monkey.retromusic.service.djia.DjNoteGenerator
import code.name.monkey.retromusic.service.djia.RescueSessionPlanner
import code.name.monkey.retromusic.service.djia.DjFreeTextParser
import code.name.monkey.retromusic.service.djia.DjVoiceCommands
import code.name.monkey.retromusic.service.djia.DjVoiceElevenLabs
import code.name.monkey.retromusic.service.djia.LanguageHeuristic
import code.name.monkey.retromusic.service.djia.NvidiaAiMetadataAssistant
import code.name.monkey.retromusic.service.djia.TrackSimilarity
import code.name.monkey.retromusic.service.djia.EnergyBpmAntiFatigue
import code.name.monkey.retromusic.service.identify.AudioModelDownloader
import code.name.monkey.retromusic.service.identify.AudioTagService
import code.name.monkey.retromusic.service.identify.YamnetLabelMap
import code.name.monkey.retromusic.service.vault.VaultSong
import code.name.monkey.retromusic.service.vault.isVaultContent
import code.name.monkey.retromusic.util.ElevenLabsKeyProvider
import code.name.monkey.retromusic.util.IdentifyKeyProvider
import code.name.monkey.retromusic.util.NvidiaAiKeyProvider
import code.name.monkey.retromusic.util.PreferenceUtil
import code.name.monkey.retromusic.util.TitleCleaner
import com.bumptech.glide.Glide
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.android.ext.android.inject
import org.jaudiotagger.audio.AudioFileIO
import org.jaudiotagger.tag.FieldKey
import java.io.File
import java.util.Calendar
import java.util.Locale
import kotlin.math.roundToInt

/**
 * DJ-B1/B2/B5 — UI global para Smart Mixes y controles en vivo.
 *
 * Usa el motor determinista sin red ni LLM y las candidatas reales de la biblioteca.
 * Las reglas siempre mantienen anti-fatiga; el usuario puede elegir mood y duración.
 */
class DjSessionActivity : AbsThemeActivity() {

    private lateinit var binding: ActivityDjSessionBinding
    private val songRepository by inject<SongRepository>()
    private val appActivityRepository by inject<AppActivityRepository>()
    private val audioFeaturesDao by inject<DjAudioFeaturesDao>()
    private val djIntroOutroMarkerDao by inject<DjIntroOutroMarkerDao>()
    private val metadataRepository by inject<MetadataRepository>()
    private val identifyRepository by inject<IdentifyRepository>()
    private val identifyKeys by inject<IdentifyKeyProvider>()
    private val pendingTags by inject<PendingTagQueueRepository>()
    private val audioModelDownloader by inject<AudioModelDownloader>()
    private val nvidiaAiAssistant by inject<NvidiaAiMetadataAssistant>()
    private val nvidiaAiKeyProvider by inject<NvidiaAiKeyProvider>()
    private val elevenLabsKeyProvider by inject<ElevenLabsKeyProvider>()
    private val djVoiceElevenLabs by inject<DjVoiceElevenLabs>()
    private val djAdapter by inject<LlmDjAdapter>()
    private val statsRepository by inject<StatsRepository>()
    private val repository by inject<Repository>()
    private val adapter = DjSessionAdapter()
    private var librarySongs: List<Song> = emptyList()
    private var mixBlocks: List<DjIaEngine.MixBlock> = emptyList()
    private var blockNarratives: List<DjBlockNarrator.BlockNarrative> = emptyList()
    private var featureScanJob: Job? = null
    private var enrichmentJob: Job? = null
    private var healthScanJob: Job? = null
    private var pendingTagEditorSong: Song? = null
    private val tagEditorLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        val song = pendingTagEditorSong
        pendingTagEditorSong = null
        binding.btnOpenTagEditor.visibility = View.GONE
        if (song != null) {
            lifecycleScope.launch {
                withContext(Dispatchers.IO) { pendingTags.remove(song.id) }
                librarySongs = emptyList()
                audioFeatures = emptyMap()
                identifyRepository.clearCache()
                rebuild()
            }
        }
    }
    private var audioFeatures = emptyMap<Long, DjIaEngine.MixAudioFeatures>()
    private var rescuePlan: RescueSessionPlanner.RescuePlan? = null
    /** Último mix calculado por la sesión, para guardarlo como playlist (DJ-B1/B2). */
    private var currentMixResult: DjIaEngine.MixResult? = null
    /** IDs de deep cuts y throwbacks de la sesión actual (calculadas en [rebuild]). */
    private var deepCutIds: Set<Long> = emptySet()
    private var throwbackIds: Set<Long> = emptySet()
    /** Pesos de gusto aprendidos (N8/DJ-D1). Vacíos por defecto; se pueden ajustar con [adjustLearnedWeight]. */
    private var learnedWeights: Map<String, LearnedWeight> = emptyMap()
    private val ttsEngine by inject<TtsEngine>()
    private var updatingVoiceControls = false
    private val djVoiceInput = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK) {
            val phrase = result.data
                ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull()
                ?.trim()
            if (!phrase.isNullOrBlank()) {
                binding.etDjCommand.setText(phrase)
                applyTypedDjCommand()
            }
        }
    }

    /** DJ-V-STT: permiso de micrófono pedido solo al tocar el botón de voz (nunca continuo). */
    private val micPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            launchVoiceRecognizer()
        } else {
            binding.tvAnalysisStatus.text =
                getString(R.string.dj_session_voice_permission_denied)
        }
    }
    private var currentRules = DjIaEngine.MixRules(
        targetMood = DjIaEngine.Mood.ENERGETIC,
        targetEnergy = 0.85f,
        maxMinutes = 45
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        djScreenEnter()
        binding = ActivityDjSessionBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        binding.toolbar.setNavigationOnClickListener { finish() }
        // Lovable-UI-DJ: título que aparece al pasar el hero + parallax del hero.
        binding.toolbar.djLinkToScroll(binding.djScroll, binding.djHero, getString(R.string.dj_sessions_title))
        // Lovable-UI-DJ: "sonando ahora" en vivo (lista, curva y barras) sin heredar
        // AbsMusicServiceActivity, para no duplicar historial ni conteos.
        DjPlaybackWatcher.attach(this, this, ::syncNowPlayingUi, ::syncNowPlayingUi)
        binding.listSongs.adapter = adapter
        binding.btnAnalyzeTags.setOnClickListener {
            if (enrichmentJob?.isActive == true) return@setOnClickListener
            if (featureScanJob?.isActive == true) {
                featureScanJob?.cancel()
                binding.tvAnalysisStatus.text = getString(R.string.identify_cancelled)
            } else {
                analyzeAudioTags()
            }
        }
        binding.btnAnalyzeSilence.setOnClickListener { analyzeSilenceForCurrentSong() }
        binding.btnProfiles.setOnClickListener { showProfiles() }
        binding.btnFilters.setOnClickListener { showMixFilters() }
        binding.btnEnrichMetadata.setOnClickListener {
            if (featureScanJob?.isActive == true) return@setOnClickListener
            if (enrichmentJob?.isActive == true) {
                enrichmentJob?.cancel()
                binding.tvAnalysisStatus.text = getString(R.string.identify_cancelled)
            } else {
                selectSongForEnrichment()
            }
        }
        binding.btnLibraryHealth.setOnClickListener {
            if (healthScanJob?.isActive == true) {
                healthScanJob?.cancel()
                binding.tvAnalysisStatus.text = getString(R.string.identify_cancelled)
            } else {
                scanLibraryHealth()
            }
        }
        binding.btnOpenTagEditor.setOnClickListener {
            pendingTagEditorSong?.let(::openSongTagEditor)
        }
        binding.btnSimilarCurrent.setOnClickListener { playSimilarToCurrent() }

        binding.chipModes.setOnCheckedStateChangeListener { _, checkedIds ->
            if (checkedIds.isEmpty()) return@setOnCheckedStateChangeListener
            when (checkedIds.first()) {
                R.id.chipEnergy -> {
                    setRules(DjIaEngine.Mood.ENERGETIC, 0.85f)
                    updateEnergyArc(0.85f, animate = true)
                }
                R.id.chipCalm -> {
                    setRules(DjIaEngine.Mood.CALM, 0.25f)
                    updateEnergyArc(0.25f, animate = true)
                }
                R.id.chipHappy -> {
                    setRules(DjIaEngine.Mood.HAPPY, 0.65f)
                    updateEnergyArc(0.65f, animate = true)
                }
                R.id.chipRomantic -> {
                    setRules(DjIaEngine.Mood.ROMANTIC, 0.65f)
                    updateEnergyArc(0.65f, animate = true)
                }
                R.id.chipAggressive -> {
                    setRules(DjIaEngine.Mood.AGGRESSIVE, 0.9f)
                    updateEnergyArc(0.9f, animate = true)
                }
            }
        }
        binding.btnMoreEnergy.setOnClickListener {
            currentRules = DjIaEngine.applyLiveCommand(currentRules, "más energía")
            rebuild()
        }
        binding.btnLowerPace.setOnClickListener {
            currentRules = DjIaEngine.applyLiveCommand(currentRules, "baja el ritmo")
            rebuild()
        }
        binding.btnChangeVibe.setOnClickListener {
            currentRules = DjIaEngine.applyLiveCommand(currentRules, "cambia de vibra")
            rebuild()
        }
        binding.btnNextBlock.setOnClickListener {
            playNextBlock()
        }
        binding.btnDjMic.setOnClickListener { startDjVoiceInput() }
        binding.btnDjVoiceSend.setOnClickListener { applyTypedDjCommand() }
        binding.btnOpenAssistant.setOnClickListener {
            startActivity(Intent(this, DjAssistantActivity::class.java))
        }
        binding.btnAudioEffects.setOnClickListener {
            startActivity(Intent(this, InternalAudioEffectsActivity::class.java))
        }
        binding.etDjCommand.setOnEditorActionListener { _, _, _ ->
            applyTypedDjCommand()
            true
        }
        binding.switchDjVoiceEnabled.setOnCheckedChangeListener { _, checked ->
            if (updatingVoiceControls) return@setOnCheckedChangeListener
            PreferenceUtil.djVoiceEnabled = checked
            if (checked) initDjVoice() else ttsEngine.stop()
            updateDjVoiceControls()
        }
        binding.btnDjPiper.setOnClickListener {
            val piperEnabled = !PreferenceUtil.djVoicePiperEnabled
            PreferenceUtil.djVoicePiperEnabled = piperEnabled
            if (piperEnabled && !PreferenceUtil.djVoiceEnabled) {
                PreferenceUtil.djVoiceEnabled = true
            }
            ttsEngine.stop()
            updateDjVoiceControls()
            showToast(
                if (piperEnabled) R.string.dj_voice_piper_selected
                else R.string.dj_voice_piper_off
            )
        }
        updateDjVoiceControls()
        if (PreferenceUtil.djVoiceEnabled) initDjVoice()
        binding.btnPlay.setOnClickListener {
            val songs = adapter.itemsSnapshot()
            if (songs.isEmpty()) return@setOnClickListener
            binding.btnNextBlock.isEnabled = mixBlocks.size > 1
            MusicPlayerRemote.openQueue(songs, 0, true)
        }
        binding.btnSavePlaylist.setOnClickListener { saveMixToPlaylist() }
        binding.btnAdjustLearnedWeights.setOnClickListener { showLearnedWeightEditor() }
        binding.btnResetLearnedWeights.setOnClickListener { confirmResetLearnedWeights() }
        learnedWeights = loadLearnedWeights()
        setupUiPolish()
        rebuild()
        refreshAudioFeaturesIfNeeded()
    }

    /**
     * Lovable-UI-DJ: capa visual de la sesión. Sin degradados: superficies sólidas teñidas
     * con el acento de Retro Music. Entrada escalonada corta, arco y curva de energía que
     * siguen al ánimo elegido y herramientas técnicas plegadas para dar aire a la mezcla.
     */
    private fun setupUiPolish() {
        binding.djHero.applyDjHeroSurface()
        listOf(binding.djAdjustCard, binding.djVoiceCard, binding.djToolsCard)
            .forEach { it.applyDjCardSurface() }
        binding.btnPlay.applyDjPrimary()
        binding.btnSavePlaylist.applyDjOutlined()
        listOf(
            binding.btnMoreEnergy,
            binding.btnLowerPace,
            binding.btnChangeVibe,
            binding.btnNextBlock,
            binding.btnAnalyzeTags,
            binding.btnAnalyzeSilence
        ).forEach { it.applyDjTonal() }
        listOf(
            binding.btnProfiles,
            binding.btnFilters,
            binding.btnEnrichMetadata,
            binding.btnLibraryHealth,
            binding.btnSimilarCurrent,
            binding.btnOpenTagEditor
        ).forEach { it.applyDjOutlined() }
        binding.chipModes.applyDjChips()

        val accent = DjPalette.accent(this)
        binding.djHeroOverline.setTextColor(accent)
        binding.djToolsIcon.setColorFilter(accent)
        binding.btnOpenAssistant.iconTint = android.content.res.ColorStateList.valueOf(accent)
        binding.btnOpenAssistant.setTextColor(DjPalette.onSurface(this))
        binding.btnAdjustLearnedWeights.iconTint = android.content.res.ColorStateList.valueOf(accent)
        binding.btnAdjustLearnedWeights.setTextColor(accent)
        binding.tvAnalysisStatus.background = roundedBg(
            DjPalette.tint(this, 0.09f),
            dpToPx(16).toFloat(),
            dpToPx(1),
            DjPalette.hairline(this)
        )
        binding.tvAnalysisStatus.compoundDrawablesRelative.firstOrNull()?.mutate()?.setTint(accent)

        // Herramientas plegadas por defecto; se abren solas si una tarea necesita el editor.
        binding.djToolsHeader.setOnClickListener { setToolsExpanded(!toolsExpanded) }
        binding.btnOpenTagEditor.viewTreeObserver.addOnGlobalLayoutListener {
            if (binding.btnOpenTagEditor.visibility == View.VISIBLE && !toolsExpanded) {
                setToolsExpanded(true)
            }
        }

        binding.djEnergyArc.popIn(80L)
        binding.djHeroBars.popIn(140L)
        updateEnergyArc(0.85f, animate = true)
        listOf(
            binding.djHero,
            binding.chipModes,
            binding.djAdjustCard,
            binding.djVoiceCard,
            binding.djToolsCard,
            binding.listSongs
        ).forEachIndexed { index, view ->
            view.fadeSlideIn(60L + index * 45L, 12f, 320L)
        }
        listOf(
            binding.btnPlay,
            binding.btnSavePlaylist,
            binding.btnOpenAssistant,
            binding.btnAnalyzeTags,
            binding.btnAnalyzeSilence,
            binding.btnProfiles,
            binding.btnFilters,
            binding.btnEnrichMetadata,
            binding.btnLibraryHealth,
            binding.btnSimilarCurrent,
            binding.btnMoreEnergy,
            binding.btnLowerPace,
            binding.btnChangeVibe,
            binding.btnNextBlock,
            binding.btnAdjustLearnedWeights,
            binding.btnResetLearnedWeights,
            binding.btnDjMic,
            binding.btnDjVoiceSend,
            binding.btnOpenTagEditor
        ).forEach { it.installPressSpring() }

        adapter.onTrackClick = { index -> playFromIndex(index) }
        setupMixGestures()
        // Arrastrar sobre la curva explora la mezcla; al soltar, suena desde esa canción.
        binding.djEnergyCurve.onScrubSelect = { index -> playFromIndex(index) }
        adapter.energyOf = { song -> songEnergyForUi(song) }
        adapter.blockMeta = { block ->
            getString(
                R.string.dj_ui_block_meta,
                block.songs.size,
                (block.songs.sumOf { it.duration } / 60_000L).toInt()
            )
        }
    }

    private var toolsExpanded = false

    private fun setToolsExpanded(expanded: Boolean) {
        if (toolsExpanded == expanded) return
        toolsExpanded = expanded
        binding.djToolsContent.djSetExpanded(expanded)
        binding.djToolsChevron.djRotateChevron(expanded)
        binding.djToolsHeader.stateDescriptionCompat(expanded)
    }

    private fun View.stateDescriptionCompat(expanded: Boolean) {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
            stateDescription = getString(
                if (expanded) R.string.dj_ui_state_expanded else R.string.dj_ui_state_collapsed
            )
        }
    }

    /** Energía 0..1 para la UI: la analizada si existe; si no, la objetivo de su fase. */
    private fun songEnergyForUi(song: Song): Float {
        audioFeatures[song.id]?.energy?.takeIf { it > 0f }?.let { return it.coerceIn(0f, 1f) }
        val phase = mixBlocks.firstOrNull { block -> block.songs.any { it.id == song.id } }?.phase
        val target = currentRules.targetEnergy
        return when (phase) {
            DjIaEngine.MixPhase.WARM_UP -> (target * 0.65f).coerceIn(0.2f, 0.65f)
            DjIaEngine.MixPhase.WIND_DOWN -> (target * 0.55f).coerceIn(0.15f, 0.6f)
            else -> target
        }
    }

    /** Refresca curva, contador y estado vacío después de cada rebuild. */
    private fun renderMixOverview(result: DjIaEngine.MixResult) {
        val songs = result.blocks.flatMap { it.songs }
        val starts = mutableListOf<Int>()
        var acc = 0
        result.blocks.forEach { block ->
            if (acc > 0) starts += acc
            acc += block.songs.size
        }
        binding.djEnergyCurve.setCurve(songs.map(::songEnergyForUi), starts, animate = true)
        val currentIndex = songs.indexOfFirst { it.id == MusicPlayerRemote.currentSong.id }
        binding.djEnergyCurve.setHighlight(currentIndex)
        adapter.setNowPlaying(MusicPlayerRemote.currentSong.id)
        binding.djMixCount.djCrossfadeText(
            if (songs.isEmpty()) "" else getString(
                R.string.dj_ui_mix_count,
                songs.size,
                (songs.sumOf { it.duration } / 60_000L).toInt()
            )
        )
        binding.djMixEmpty.visibility = if (songs.isEmpty()) View.VISIBLE else View.GONE
        if (songs.isNotEmpty()) binding.btnPlay.djConfirmPulse()
        updateEnergyArc(currentRules.targetEnergy, animate = true)
        // Pase 3: pista única sobre los gestos de la lista.
        val uiPrefs = getSharedPreferences("dj_rec_ui", MODE_PRIVATE)
        if (songs.size > 1 && !uiPrefs.getBoolean("mix_gesture_hint_seen", false)) {
            uiPrefs.edit().putBoolean("mix_gesture_hint_seen", true).apply()
            com.google.android.material.snackbar.Snackbar.make(
                binding.root,
                R.string.dj_ui_mix_gesture_hint,
                com.google.android.material.snackbar.Snackbar.LENGTH_LONG
            ).show()
        }
    }

    private fun updateEnergyArc(target: Float, animate: Boolean) {
        binding.djEnergyArc.setEnergy(target, animate)
        binding.djHeroBars.setIntensity(target)
    }



    /** DJ-B1/B2: guarda el mix actual como playlist persistente (nombre editable). */
    private fun saveMixToPlaylist() {
        val mix = currentMixResult ?: run {
            showToast(R.string.dj_session_save_playlist_empty)
            return
        }
        val error = SmartMixPlaylistBuilder.validateMixForPlaylist(mix)
        if (error != null) {
            showToast(error)
            return
        }
        val defaultName = SmartMixPlaylistBuilder.defaultPlaylistName(mix)
        val input = EditText(this).apply {
            setText(defaultName)
            setSelection(text.length)
        }
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.dj_session_save_playlist_title)
            .setMessage(R.string.dj_session_save_playlist_name)
            .setView(input)
            .setPositiveButton(R.string.dj_session_save_playlist_save) { _, _ ->
                val name = input.text?.toString()?.trim().orEmpty()
                lifecycleScope.launch {
                    try {
                        val playlistEntity = SmartMixPlaylistBuilder.buildPlaylistEntity(name, mix)
                        val playlistId = withContext(Dispatchers.IO) {
                            repository.createPlaylist(playlistEntity)
                        }
                        val songEntities = SmartMixPlaylistBuilder.buildSongEntities(mix.songs, playlistId)
                        withContext(Dispatchers.IO) {
                            repository.insertSongs(songEntities)
                        }
                        showToast(getString(R.string.dj_session_save_playlist_saved, name, songEntities.size))
                    } catch (_: Exception) {
                        showToast(R.string.dj_session_save_playlist_error)
                    }
                }
            }
            .setNeutralButton(R.string.dj_session_share_mix) { _, _ ->
                val name = input.text?.toString()?.trim().orEmpty()
                shareMix(name, mix)
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    /** DJ-B1/B2: comparte el mix actual como texto (nombre + lista de canciones). */
    private fun shareMix(name: String, mix: DjIaEngine.MixResult) {
        val songList = mix.songs.joinToString("\n") { song ->
            "• ${song.title} — ${song.artistName}"
        }
        val shareText = "$name\n\n$songList\n\n${mix.totalMinutes} min · ${mix.songs.size} canciones"
        val intent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(android.content.Intent.EXTRA_TEXT, shareText)
            putExtra(android.content.Intent.EXTRA_SUBJECT, name)
        }
        startActivity(android.content.Intent.createChooser(intent, getString(R.string.dj_session_share_mix)))
    }

    /** N8/DJ-D1: ajusta el peso aprendido de un artista (delta en -1..1). Influye en futuros mixes. */
    fun adjustLearnedWeight(artist: String, delta: Float) {
        if (artist.isBlank()) return
        learnedWeights = LearnedTasteWeights.adjust(
            current = learnedWeights,
            key = artist,
            displayName = artist,
            delta = delta.coerceIn(-1f, 1f)
        )
        saveLearnedWeights()
        rebuild()
    }

    private fun showLearnedWeightEditor() {
        val artists = (currentMixResult?.songs ?: adapter.itemsSnapshot())
            .map { it.artistName }
            .filter { it.isNotBlank() }
            .distinctBy { LearnedTasteWeights.normalizeKey(it) }
            .sorted()
        if (artists.isEmpty()) {
            showToast(R.string.dj_session_weight_empty)
            return
        }
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.dj_session_adjust_weights_title)
            .setItems(artists.toTypedArray()) { _, index ->
                showLearnedWeightActions(artists[index])
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
            .colorButtons()
    }

    private fun showLearnedWeightActions(artist: String) {
        val current = learnedWeights[LearnedTasteWeights.normalizeKey(artist)]?.weight ?: 0f
        MaterialAlertDialogBuilder(this)
            .setTitle(artist)
            .setMessage(getString(R.string.dj_session_weight_current, (current * 100).roundToInt()))
            .setItems(
                arrayOf(
                    getString(R.string.dj_session_weight_more),
                    getString(R.string.dj_session_weight_less),
                    getString(R.string.dj_session_weight_remove)
                )
            ) { _, which ->
                when (which) {
                    0 -> adjustLearnedWeight(artist, 0.2f)
                    1 -> adjustLearnedWeight(artist, -0.2f)
                    else -> removeLearnedWeight(artist)
                }
                showToast(R.string.dj_session_weight_updated)
            }
            .show()
            .colorButtons()
    }

    private fun removeLearnedWeight(artist: String) {
        learnedWeights = LearnedTasteWeights.remove(learnedWeights, artist)
        saveLearnedWeights()
        rebuild()
    }

    private fun confirmResetLearnedWeights() {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.dj_session_reset_weights)
            .setMessage(R.string.dj_session_reset_weights_confirm)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.dj_session_reset_weights) { _, _ ->
                learnedWeights = LearnedTasteWeights.reset()
                getSharedPreferences("dj_learned_weights", MODE_PRIVATE)
                    .edit()
                    .remove("weights")
                    .apply()
                rebuild()
                showToast(R.string.dj_session_reset_weights_done)
            }
            .show()
            .colorButtons()
    }

    private fun loadLearnedWeights(): Map<String, LearnedWeight> {
        val prefs = getSharedPreferences("dj_learned_weights", MODE_PRIVATE)
        val json = prefs.getString("weights", "{}") ?: "{}"
        return LearnedTasteWeights.fromJson(json)
    }

    private fun saveLearnedWeights() {
        val prefs = getSharedPreferences("dj_learned_weights", MODE_PRIVATE)
        prefs.edit().putString("weights", LearnedTasteWeights.toJson(learnedWeights)).apply()
    }

    override fun onResume() {
        super.onResume()
        updateAssistantContext()
        // Lovable-UI-DJ: al volver del reproductor, resalta lo que suena en lista y curva.
        syncNowPlayingUi()
    }

    /**
     * Pase 3 (Lovable-UI-DJ): gestos sobre las canciones de la mezcla.
     * Derecha → suena a continuación (no toca la mezcla). Izquierda → la quita de la mezcla
     * con "Deshacer"; curva, contador y lo que se guarda/comparte se actualizan al instante.
     */
    private fun setupMixGestures() {
        androidx.recyclerview.widget.ItemTouchHelper(
            RecSwipeController(
                context = this,
                canSwipe = { vh -> adapter.isTrackRow(vh.bindingAdapterPosition) },
                onPlayNext = { pos ->
                    val song = adapter.songAtRow(pos)
                    adapter.notifyItemChanged(pos)
                    if (song != null && !song.isVaultContent(this)) {
                        if (MusicPlayerRemote.playingQueue.isEmpty()) {
                            MusicPlayerRemote.openQueue(listOf(song), 0, true)
                        } else {
                            MusicPlayerRemote.playNext(song)
                        }
                        com.google.android.material.snackbar.Snackbar.make(
                            binding.root,
                            getString(R.string.dj_ui_rec_play_next_done, song.title),
                            com.google.android.material.snackbar.Snackbar.LENGTH_SHORT
                        ).show()
                    }
                },
                onHide = ::removeFromMixAt
            )
        ).attachToRecyclerView(binding.listSongs)
    }

    private fun removeFromMixAt(rowPos: Int) {
        val song = adapter.songAtRow(rowPos) ?: return
        val previousBlocks = mixBlocks
        val previousResult = currentMixResult
        adapter.removeTrackRow(rowPos)
        // Los bloques vacíos se conservan (sin filas) para no desalinear las narrativas.
        mixBlocks = mixBlocks.map { b -> b.copy(songs = b.songs.filterNot { it.id == song.id }) }
        currentMixResult = currentMixResult?.let { r ->
            val flat = mixBlocks.flatMap { it.songs }
            r.copy(
                songs = flat,
                blocks = mixBlocks,
                totalMinutes = (flat.sumOf { it.duration } / 60_000L).toInt()
            )
        }
        refreshMixChrome()
        com.google.android.material.snackbar.Snackbar.make(
            binding.root,
            getString(R.string.dj_ui_mix_removed, song.title),
            com.google.android.material.snackbar.Snackbar.LENGTH_LONG
        ).setAction(R.string.dj_ui_undo) {
            mixBlocks = previousBlocks
            currentMixResult = previousResult
            adapter.resubmit(previousBlocks, animate = false)
            refreshMixChrome()
        }.show()
    }

    /** Curva, contador y botones tras editar la mezcla a mano (sin reanimar todo). */
    private fun refreshMixChrome() {
        val songs = mixBlocks.flatMap { it.songs }
        val starts = mutableListOf<Int>()
        var acc = 0
        mixBlocks.forEach { block ->
            if (acc > 0 && block.songs.isNotEmpty()) starts += acc
            acc += block.songs.size
        }
        binding.djEnergyCurve.setCurve(songs.map(::songEnergyForUi), starts, animate = false)
        binding.djEnergyCurve.setHighlight(songs.indexOfFirst { it.id == MusicPlayerRemote.currentSong.id })
        binding.djMixCount.djCrossfadeText(
            if (songs.isEmpty()) "" else getString(
                R.string.dj_ui_mix_count,
                songs.size,
                (songs.sumOf { it.duration } / 60_000L).toInt()
            )
        )
        binding.djMixEmpty.visibility = if (songs.isEmpty()) View.VISIBLE else View.GONE
        binding.btnPlay.isEnabled = songs.isNotEmpty()
        binding.btnNextBlock.isEnabled = mixBlocks.count { it.songs.isNotEmpty() } > 1
    }

    /** Lovable-UI-DJ: reproduce la mezcla desde [index] (fila tocada o curva explorada). */
    private fun playFromIndex(index: Int) {
        val songs = adapter.itemsSnapshot()
        if (index !in songs.indices) return
        binding.btnNextBlock.isEnabled = mixBlocks.size > 1
        MusicPlayerRemote.openQueue(songs, index, true)
        adapter.setNowPlaying(songs[index].id, true)
        binding.djEnergyCurve.setHighlight(index)
        binding.djEnergyCurve.setPlaying(true)
        binding.listSongs.layoutManager?.findViewByPosition(adapter.rowPositionOf(songs[index].id))
            ?.let { row -> row.animate().cancel(); row.scaleX = 0.97f; row.scaleY = 0.97f
                row.animate().scaleX(1f).scaleY(1f).setDuration(
                    code.name.monkey.retromusic.extensions.DjMotionTokens.SPATIAL_FAST_MS
                ).setInterpolator(code.name.monkey.retromusic.extensions.DjMotionTokens.spatialFast).start() }
    }

    /** Lovable-UI-DJ: refleja lo que suena y si está en pausa en lista, curva y barras. */
    private fun syncNowPlayingUi() {
        if (!::binding.isInitialized) return
        val playingId = MusicPlayerRemote.currentSong.id
        val playing = MusicPlayerRemote.isPlaying
        adapter.setNowPlaying(playingId, playing)
        val index = adapter.itemsSnapshot().indexOfFirst { it.id == playingId }
        binding.djEnergyCurve.setHighlight(index)
        binding.djEnergyCurve.setPlaying(playing && index >= 0)
        binding.djHeroBars.setActive(playing || index < 0)
    }

    override fun finish() {
        super.finish()
        djScreenExit()
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean =
        if (item.itemId == android.R.id.home) {
            finish()
            true
        } else {
            super.onOptionsItemSelected(item)
        }

    private fun setRules(mood: DjIaEngine.Mood, energy: Float) {
        currentRules = currentRules.copy(targetMood = mood, targetEnergy = energy)
        rebuild()
    }

    private fun showProfiles() {
        val profileLabels = arrayOf(
            getString(R.string.dj_session_profile_gym),
            getString(R.string.dj_session_profile_midnight),
            getString(R.string.dj_session_profile_focus),
            getString(R.string.dj_session_profile_party),
            getString(R.string.dj_session_profile_daypart)
        )
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.dj_session_profile_title)
            .setItems(profileLabels) { _, selected ->
                currentRules = when (selected) {
                    0 -> currentRules.copy(
                        targetMood = DjIaEngine.Mood.ENERGETIC,
                        targetEnergy = 0.9f,
                        minBpm = 120,
                        maxBpm = 180
                    )
                    1 -> currentRules.copy(
                        targetMood = DjIaEngine.Mood.CALM,
                        targetEnergy = 0.3f,
                        minBpm = 60,
                        maxBpm = 110
                    )
                    2 -> currentRules.copy(
                        targetMood = DjIaEngine.Mood.CALM,
                        targetEnergy = 0.4f,
                        minBpm = 70,
                        maxBpm = 120
                    )
                    3 -> currentRules.copy(
                        targetMood = DjIaEngine.Mood.HAPPY,
                        targetEnergy = 0.8f,
                        minBpm = 100,
                        maxBpm = 160
                    )
                    else -> {
                        // DJ-B6: perfil sugerido según la hora local actual.
                        val suggestion = DayPartMixPlanner.forNow(System.currentTimeMillis())
                        Toast.makeText(
                            this,
                            getString(
                                R.string.dj_session_daypart_applied,
                                dayPartLabel(suggestion.dayPart)
                            ),
                            Toast.LENGTH_SHORT
                        ).show()
                        DayPartMixPlanner.apply(currentRules, suggestion.dayPart)
                    }
                }
                rebuild()
            }
            .setNegativeButton(R.string.action_cancel, null)
            .show()
            .colorButtons()
    }

    /** Etiqueta visible para la franja horaria del planificador DJ-B6. */
    private fun dayPartLabel(part: DayPart): String = when (part) {
        DayPart.MADRUGADA -> getString(R.string.dj_session_daypart_madrugada)
        DayPart.MANANA -> getString(R.string.dj_session_daypart_manana)
        DayPart.TARDE -> getString(R.string.dj_session_daypart_tarde)
        DayPart.NOCHE -> getString(R.string.dj_session_daypart_noche)
    }

    private fun updateAssistantContext() {
        DjAssistantContextStore.update {
            it.copy(
                surface = DjSurface.DJ_SESSION,
                mood = currentRules.targetMood.name,
                audioUploadAuthorized = identifyKeys.canUploadAudioForIdentification(),
                networkMetadataAuthorized = PreferenceUtil.networkMetadataEnabled
            )
        }
        DjAssistantContextStore.updateSong(
            MusicPlayerRemote.currentSong,
            getString(R.string.vault_notification_title),
            getString(R.string.vault_notification_text)
        )
    }

    private fun authorizeAssistant(action: DjAction, song: Song): DjAuthorization {
        DjAssistantContextStore.updateSong(
            song,
            getString(R.string.vault_notification_title),
            getString(R.string.vault_notification_text)
        )
        return DjAssistantPolicy.authorize(
            DjActionRequest(action),
            DjAssistantContextStore.snapshot()
        )
    }

    private fun rebuild() {
        updateAssistantContext()
        lifecycleScope.launch(Dispatchers.Main) {
            val pendingCount = withContext(Dispatchers.IO) { pendingTags.count() }
            DjAssistantContextStore.update { it.copy(pendingTags = pendingCount) }
            val inputs = withContext(Dispatchers.IO) {
                if (librarySongs.isEmpty()) librarySongs = songRepository.songs()
                if (audioFeatures.isEmpty()) {
                    audioFeatures = audioFeaturesDao.getAll().filter { it.analyzerVersion == ANALYZER_VERSION }
                        .associate { it.toMixAudioFeatures() }
                }
                val now = System.currentTimeMillis()
                // DJ-B4: penalización suave por artista escuchado en las últimas horas.
                val recentEvents = statsRepository.getEvents(
                    now - ArtistFatigueDecay.DEFAULT_WINDOW_MS,
                    now,
                    includeVault = false
                )
                // DJ-B1: conteos de reproducción reales (últimos 30 días) para deep cuts.
                val historyEvents = statsRepository.getEvents(
                    now - PLAY_COUNT_WINDOW_MS,
                    now,
                    includeVault = false
                )
                MixInputs(
                    candidates = librarySongs.filterNot { it.isVaultContent(applicationContext) },
                    features = audioFeatures,
                    fatigue = ArtistFatigueDecay.penalties(recentEvents, now),
                    songPlayCounts = historyEvents.groupingBy { it.songId }.eachCount(),
                    artistPlayCounts = historyEvents
                        .mapNotNull { ArtistFatigueDecay.normalizeArtist(it.artist) }
                        .groupingBy { it }
                        .eachCount()
                )
            }
            // buildMix ordena toda la biblioteca en cada iteración (O(n · canciones
            // de la mezcla)): con ~1500 temas en Main bloqueaba >8 s y disparaba ANR
            // (Poco X4 Pro, 25-dic). Se calcula completo en IO.
            val computed = withContext(Dispatchers.IO) {
                val currentYear = Calendar.getInstance().get(Calendar.YEAR)
                val cuts = inputs.candidates
                    .filter { (inputs.songPlayCounts[it.id] ?: 0) <= 0 }
                    .map { it.id }
                    .toSet()
                val throwbacks = inputs.candidates
                    .filter { it.year > 0 && it.year <= currentYear - 10 }
                    .map { it.id }
                    .toSet()
                val curated = DjBlockCurator.curate(
                    candidates = inputs.candidates,
                    rules = currentRules,
                    featuresBySongId = inputs.features,
                    artistFatigue = inputs.fatigue,
                    playCountBySongId = inputs.songPlayCounts,
                    deepCutIds = if (currentRules.deepCuts) cuts else emptySet(),
                    throwbackIds = if (currentRules.throwbacks) throwbacks else emptySet(),
                    playCountByName = inputs.artistPlayCounts,
                    learnedWeights = learnedWeights,
                    applyDayPart = false
                )
                Triple(curated.mixResult, cuts, throwbacks)
            }
            val result = computed.first
            deepCutIds = computed.second
            throwbackIds = computed.third
            mixBlocks = result.blocks
            blockNarratives = withContext(Dispatchers.IO) {
                result.blocks.mapIndexed { _, block ->
                    val facts = DjBlockNarrator.factsFrom(
                        block = block,
                        phase = block.phase,
                        featuresBySongId = inputs.features,
                        deepCutIds = deepCutIds,
                        throwbackIds = throwbackIds,
                        dayPart = null
                    )
                    narrateBlock(facts)
                }
            }
            adapter.submit(result.blocks) { block, index ->
                val narrative = blockNarratives.getOrNull(index)
                val headerText = if (narrative != null) {
                    // El header de la fila usa simple_list_item_1 (un solo TextView):
                    // se muestra "título — justificación" en ese único texto.
                    "${narrative.title} — ${narrative.justification}"
                } else {
                    // Fallback: comportamiento idéntico al de hoy (strings fijos por fase).
                    val titleRes = when (block.phase) {
                        DjIaEngine.MixPhase.WARM_UP -> R.string.dj_session_block_warm_up
                        DjIaEngine.MixPhase.MAIN_SET -> R.string.dj_session_block_main_set
                        DjIaEngine.MixPhase.WIND_DOWN -> R.string.dj_session_block_wind_down
                    }
                    getString(
                        titleRes,
                        block.songs.size,
                        block.songs.sumOf { it.duration } / 60_000L
                    )
                }
                headerText
            }
            binding.tvSession.text = if (result.songs.isEmpty()) {
                getString(R.string.dj_session_no_songs)
            } else {
                // result.title ya incluye mood, extras, duración y cantidad de canciones
                // (DjIaEngine.sessionTitle); envolverlo en dj_session_result lo duplicaba.
                result.title
            }
            binding.btnPlay.isEnabled = result.songs.isNotEmpty()
            binding.btnNextBlock.isEnabled = result.blocks.size > 1
            currentMixResult = result
            renderMixOverview(result)

            // DJ-D3: Sesión de rescate cuando la mezcla normal está vacía o muy corta
            // y hay biblioteca. Nunca se reproduce automáticamente; es una oferta explícita.
            // El planner vuelve a invocar buildMix: también va en IO para no repetir el ANR.
            val rescueCandidate = if (result.songs.size < RescueSessionPlanner.MIN_SONGS &&
                inputs.candidates.isNotEmpty()
            ) {
                withContext(Dispatchers.IO) {
                    RescueSessionPlanner.plan(
                        candidates = inputs.candidates,
                        rules = currentRules,
                        featuresBySongId = inputs.features
                    )
                }
            } else null
            if (rescueCandidate != null) {
                val plan = rescueCandidate
                if (plan.songs.isNotEmpty()) {
                    rescuePlan = plan
                    val reasonText = when (plan.reason) {
                        RescueSessionPlanner.RescueReason.EMPTY_MIX ->
                            getString(R.string.dj_rescue_reason_empty)
                        RescueSessionPlanner.RescueReason.TOO_FEW_SONGS ->
                            getString(R.string.dj_rescue_reason_few, plan.totalCandidates)
                        RescueSessionPlanner.RescueReason.NO_CANDIDATES ->
                            getString(R.string.dj_rescue_reason_no_candidates)
                    }
                    binding.tvSession.text = getString(
                        R.string.dj_rescue_summary,
                        plan.songs.size,
                        reasonText
                    )
                    binding.btnPlay.isEnabled = false
                    showRescueDialog(plan, reasonText)
                } else {
                    rescuePlan = null
                    binding.tvSession.text = getString(R.string.dj_session_no_songs)
                    binding.btnPlay.isEnabled = false
                }
            } else {
                rescuePlan = null
            }
            // DJ-V-D: nota del DJ como texto visible (activa por defecto, sin TTS ni audio).
            refreshDjNote()
        }
    }

    /**
     * DJ-V-D — Muestra la nota del DJ actual como texto no invasivo en
     * [binding.tvAnalysisStatus]. Independiente de [PreferenceUtil.djVoiceEnabled]: se
     * muestra aunque el TTS esté apagado. Nunca reproduce audio ni usa red.
     */
    private fun refreshDjNote() {
        val current = MusicPlayerRemote.currentSong
        val currentBlock = mixBlocks.firstOrNull { block ->
            block.songs.any { it.id == current.id }
        }
        val phase = currentBlock?.phase
        val dayPart = DayPartMixPlanner.forNow(System.currentTimeMillis()).dayPart
        val note = DjNoteGenerator.noteFor(
            DjNoteGenerator.NoteContext(
                phase = phase,
                currentSong = if (current == Song.emptySong) null else current,
                dayPart = dayPart,
                avgEnergy = null,
                avgBpm = null,
                isDeepCut = currentRules.deepCuts,
                isThrowback = currentRules.throwbacks
            )
        )
        binding.tvAnalysisStatus.text = note?.text.orEmpty()
    }

    /**
     * DJ-B1 v2: narrativa de un bloque intentando el LLM local con timeout corto; ante
     * cualquier fallo (pack ausente, bajo RAM, timeout, salida no parseable) cae en plantilla
     * v1. Nunca lanza: [BlockNarratorLlm.narrate] ya gestiona el fallback.
     */
    private suspend fun narrateBlock(
        facts: DjBlockNarrator.BlockFacts
    ): DjBlockNarrator.BlockNarrative = BlockNarratorLlm.narrate(facts) { blockFacts ->
        djAdapter.completeRaw(BlockNarratorLlm.buildLlmPrompt(blockFacts))
    }

    /**
     * DJ-D3: muestra el diálogo de oferta de sesión de rescate.
     * El usuario debe aceptar explícitamente; nunca se reproduce automáticamente.
     */
    private fun showRescueDialog(plan: RescueSessionPlanner.RescuePlan, reasonText: String) {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.dj_rescue_title)
            .setMessage(getString(R.string.dj_rescue_summary, plan.songs.size, reasonText))
            .setPositiveButton(R.string.dj_rescue_button_usar) { _, _ ->
                val songs = plan.songs
                rescuePlan = null
                // Misma reproducción que el botón Play de la sesión (abre cola y empieza).
                MusicPlayerRemote.openQueue(songs, 0, true)
                binding.tvAnalysisStatus.text = getString(
                    R.string.dj_rescue_playing,
                    songs.size
                )
            }
            .setNegativeButton(R.string.dj_rescue_button_no_gracias) { _, _ ->
                rescuePlan = null
                binding.tvSession.text = getString(R.string.dj_session_no_songs)
            }
            .show()
            .colorButtons()
    }

    // ==================================================================
    // DJ-A4 — Silencios e intro/outro (solo metadata; nunca recorta audio, Regla 9)
    // ==================================================================

    /**
     * Analiza los silencios de la pista en reproducción (cabeza y cola, ~30 s cada una)
     * y guarda los marcadores de intro/outro en Room. El análisis es manual (botón),
     * nunca automático, y no modifica el archivo de audio.
     */
    private fun analyzeSilenceForCurrentSong() {
        val song = runCatching { MusicPlayerRemote.currentSong }.getOrNull()
        if (song == null || song.id <= 0L || song.data.isBlank()) {
            showToast(getString(R.string.dj_a4_no_song))
            return
        }
        if (song.isVaultContent(applicationContext)) {
            showToast(getString(R.string.dj_a4_vault_skip))
            return
        }
        binding.tvAnalysisStatus.text = getString(R.string.dj_a4_analyzing)
        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val config = SilenceDetector.Config(
                        thresholdDb = PreferenceUtil.djA4ThresholdDb.toFloat(),
                        minSilenceMs = PreferenceUtil.djA4MinSilenceMs
                    )
                    val head = AudioPcmDecoder.decodeToPcm16(song.data, DJ_A4_HEAD_SECONDS)
                    val tail = AudioPcmDecoder.decodeToPcm16Tail(song.data, DJ_A4_TAIL_SECONDS)
                    val headMarkers = head?.let {
                        SilenceDetector.detectPcm16(it.pcm, it.sampleRate, it.channels, config)
                    }
                    val tailMarkers = tail?.let {
                        SilenceDetector.detectPcm16(it.pcm, it.sampleRate, it.channels, config)
                    }
                    val merged = SilenceEdgeMerger.merge(
                        song.duration, headMarkers, tailMarkers, DJ_A4_TAIL_SECONDS
                    )
                    djIntroOutroMarkerDao.upsert(
                        DjIntroOutroMarkerEntity(
                            songId = song.id,
                            introMs = merged.introMs,
                            outroMs = merged.outroMs,
                            durationMs = merged.durationMs,
                            internalSilences = SilenceDetector.encodeRanges(
                                headMarkers?.internalSilences ?: emptyList()
                            ),
                            thresholdDb = merged.effectiveThresholdDb,
                            minSilenceMs = PreferenceUtil.djA4MinSilenceMs,
                            confidence = merged.confidence,
                            source = "dsp",
                            analyzedAt = System.currentTimeMillis()
                        )
                    )
                    merged
                }
            }
            result.onSuccess { merged ->
                code.name.monkey.retromusic.service.djia.CrossfadeMarkerStore.invalidate(song.id)
                binding.tvAnalysisStatus.text = ""
                showSilenceResultDialog(song, merged)
            }.onFailure {
                binding.tvAnalysisStatus.text = getString(R.string.dj_a4_error)
                showToast(getString(R.string.dj_a4_error))
            }
        }
    }

    /** DJ-A4: muestra el resultado del análisis y ofrece la edición manual de marcadores. */
    private fun showSilenceResultDialog(song: Song, markers: SilenceEdgeMerger.EdgeMarkers) {
        val introText = if (markers.introMs > 0L) {
            getString(R.string.dj_a4_intro_line, SilenceEdgeMerger.formatMs(markers.introMs))
        } else {
            getString(R.string.dj_a4_intro_none)
        }
        val tailSilence = SilenceEdgeMerger.tailSilenceMs(markers)
        val outroText = if (tailSilence > 0L) {
            getString(R.string.dj_a4_outro_line, SilenceEdgeMerger.formatMs(tailSilence))
        } else {
            getString(R.string.dj_a4_outro_none)
        }
        val message = buildString {
            append(introText)
            append('\n')
            append(outroText)
            append('\n')
            append(getString(R.string.dj_a4_confidence_line, (markers.confidence * 100).toInt()))
        }
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.dj_a4_result_title)
            .setMessage(message)
            .setPositiveButton(R.string.dj_a4_edit) { _, _ ->
                showSilenceEditDialog(song, markers)
            }
            .setNegativeButton(R.string.dj_a4_close, null)
            .show()
            .colorButtons()
    }

    /**
     * DJ-A4: edita manualmente el silencio inicial y final (en ms). Convierte la duración de
     * cola a `outroMs` absoluto (inicio del silencio final) y marca la fila como `manual`.
     */
    private fun showSilenceEditDialog(song: Song, markers: SilenceEdgeMerger.EdgeMarkers) {
        val durationMs = markers.durationMs.coerceAtLeast(0L)
        val introInput = EditText(this).apply {
            hint = getString(R.string.dj_a4_edit_intro)
            inputType = InputType.TYPE_CLASS_NUMBER
            setText(markers.introMs.toString())
        }
        val outroInput = EditText(this).apply {
            hint = getString(R.string.dj_a4_edit_outro)
            inputType = InputType.TYPE_CLASS_NUMBER
            setText(SilenceEdgeMerger.tailSilenceMs(markers).toString())
        }
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val pad = (resources.displayMetrics.density * 24).toInt()
            setPadding(pad, pad, pad, 0)
            addView(introInput)
            addView(outroInput)
        }
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.dj_a4_result_title)
            .setView(container)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                val introMs = introInput.text.toString().toLongOrNull()
                val tailMs = outroInput.text.toString().toLongOrNull()
                if (introMs == null || tailMs == null ||
                    introMs < 0L || tailMs < 0L ||
                    introMs > durationMs || tailMs > durationMs ||
                    introMs + tailMs > durationMs
                ) {
                    showToast(getString(R.string.dj_a4_edit_invalid))
                } else {
                    lifecycleScope.launch {
                        withContext(Dispatchers.IO) {
                            djIntroOutroMarkerDao.updateManual(
                                songId = song.id,
                                introMs = introMs,
                                outroMs = durationMs - tailMs,
                                editedAt = System.currentTimeMillis()
                            )
                        }
                        code.name.monkey.retromusic.service.djia.CrossfadeMarkerStore.invalidate(song.id)
                        showToast(getString(R.string.dj_a4_saved))
                    }
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
            .colorButtons()
    }

    private fun playNextBlock() {
        if (mixBlocks.isEmpty()) return
        val currentSongId = MusicPlayerRemote.currentSong.id
        val currentBlockIndex = mixBlocks.indexOfFirst { block ->
            block.songs.any { it.id == currentSongId }
        }
        val nextBlockIndex = if (currentBlockIndex < 0) 0 else currentBlockIndex + 1
        if (nextBlockIndex >= mixBlocks.size) {
            binding.btnNextBlock.isEnabled = false
            return
        }
        val queueFromNextBlock = mixBlocks.drop(nextBlockIndex).flatMap { it.songs }
        MusicPlayerRemote.openQueue(queueFromNextBlock, 0, true)
        binding.btnNextBlock.isEnabled = nextBlockIndex < mixBlocks.lastIndex
    }

    private fun showMixFilters() {
        val genreInput = EditText(this).apply {
            hint = getString(R.string.dj_session_filter_genre)
            setText(currentRules.targetGenre)
        }
        val languageInput = EditText(this).apply {
            hint = getString(R.string.dj_session_filter_language)
            setText(currentRules.targetLanguage)
        }
        val decadeInput = EditText(this).apply {
            hint = getString(R.string.dj_session_filter_decade)
            inputType = InputType.TYPE_CLASS_NUMBER
            currentRules.targetDecade?.let { setText(it.toString()) }
        }
        val minBpmInput = EditText(this).apply {
            hint = getString(R.string.dj_session_filter_min_bpm)
            inputType = InputType.TYPE_CLASS_NUMBER
            currentRules.minBpm?.let { setText(it.toString()) }
        }
        val maxBpmInput = EditText(this).apply {
            hint = getString(R.string.dj_session_filter_max_bpm)
            inputType = InputType.TYPE_CLASS_NUMBER
            currentRules.maxBpm?.let { setText(it.toString()) }
        }
        val deepCutsBox = CheckBox(this).apply {
            text = getString(R.string.dj_session_filter_deep_cuts)
            isChecked = currentRules.deepCuts
        }
        val throwbacksBox = CheckBox(this).apply {
            text = getString(R.string.dj_session_filter_throwbacks)
            isChecked = currentRules.throwbacks
        }
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val padding = resources.getDimensionPixelSize(R.dimen.pref_title_padding)
            setPadding(padding, 0, padding, 0)
            listOf(
                genreInput,
                languageInput,
                decadeInput,
                minBpmInput,
                maxBpmInput,
                deepCutsBox,
                throwbacksBox
            ).forEach { input ->
                addView(
                    input,
                    LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    )
                )
            }
        }
        val dialog = MaterialAlertDialogBuilder(this)
            .setTitle(R.string.dj_session_filter_title)
            .setMessage(R.string.dj_session_filter_note)
            .setView(container)
            .setNegativeButton(R.string.action_cancel, null)
            .setNeutralButton(R.string.dj_session_filter_clear) { _, _ ->
                currentRules = currentRules.copy(
                    targetGenre = "",
                    targetLanguage = "",
                    targetDecade = null,
                    minBpm = null,
                    maxBpm = null,
                    deepCuts = false,
                    throwbacks = false
                )
                rebuild()
            }
            .setPositiveButton(R.string.dj_session_filter_apply, null)
            .show()
            .colorButtons()
        dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val decade = decadeInput.text.toString().trim().takeIf(String::isNotEmpty)?.toIntOrNull()
            val minBpm = minBpmInput.text.toString().trim().takeIf(String::isNotEmpty)?.toIntOrNull()
            val maxBpm = maxBpmInput.text.toString().trim().takeIf(String::isNotEmpty)?.toIntOrNull()
            if (
                decadeInput.text.isNotBlank() &&
                (decade == null || decade !in 1900..2100 || decade % 10 != 0)
            ) {
                decadeInput.error = getString(R.string.dj_session_filter_invalid_decade)
                return@setOnClickListener
            }
            if (
                (minBpmInput.text.isNotBlank() && minBpm == null) ||
                (maxBpmInput.text.isNotBlank() && maxBpm == null) ||
                listOfNotNull(minBpm, maxBpm).any { it !in 40..250 } ||
                (minBpm != null && maxBpm != null && minBpm > maxBpm)
            ) {
                maxBpmInput.error = getString(R.string.dj_session_filter_invalid_bpm)
                return@setOnClickListener
            }
            val languageRaw = languageInput.text.toString().trim().lowercase(Locale.ROOT)
            if (languageRaw.isNotEmpty() && !languageRaw.matches(Regex("[a-z]{2}(-[a-z]{2})?"))) {
                languageInput.error = getString(R.string.dj_session_filter_invalid_language)
                return@setOnClickListener
            }
            currentRules = currentRules.copy(
                targetGenre = genreInput.text.toString().trim(),
                targetLanguage = languageRaw,
                targetDecade = decade,
                minBpm = minBpm,
                maxBpm = maxBpm,
                deepCuts = deepCutsBox.isChecked,
                throwbacks = throwbacksBox.isChecked
            )
            dialog.dismiss()
            rebuild()
        }
    }

    /**
     * DJ-B3: arma una cola con las canciones más parecidas a la que está sonando usando
     * [TrackSimilarity] offline (bpm/energía/mood/género/año + bonus artista/álbum).
     * Los datos ausentes son neutrales: nunca deja la cola vacía si hay más canciones.
     */
    private fun playSimilarToCurrent() {
        val current = runCatching { MusicPlayerRemote.currentSong }.getOrNull()
        if (current == null) {
            Toast.makeText(this, R.string.dj_session_similar_none_playing, Toast.LENGTH_SHORT).show()
            return
        }
        if (current.isVaultContent(applicationContext)) {
            Toast.makeText(this, R.string.dj_session_vault_blocked, Toast.LENGTH_LONG).show()
            return
        }
        lifecycleScope.launch(Dispatchers.Main) {
            val (songs, features) = withContext(Dispatchers.IO) {
                if (librarySongs.isEmpty()) librarySongs = songRepository.songs()
                if (audioFeatures.isEmpty()) {
                    audioFeatures = audioFeaturesDao.getAll().filter { it.analyzerVersion == ANALYZER_VERSION }
                        .associate { it.toMixAudioFeatures() }
                }
                librarySongs.filterNot { it.isVaultContent(applicationContext) } to audioFeatures
            }
            fun profileOf(song: Song): TrackSimilarity.Profile {
                val f = features[song.id]
                return TrackSimilarity.Profile(
                    bpm = f?.bpm ?: -1,
                    energy = f?.energy ?: -1f,
                    mood = f?.mood.orEmpty(),
                    genre = f?.genre.orEmpty(),
                    year = song.year.takeIf { it > 0 } ?: -1,
                    artistId = song.artistId,
                    albumId = song.albumId
                )
            }
            val seed = profileOf(current)
            val candidates = songs
                .filter { it.id != current.id }
                .map { profileOf(it) to it }
            val similar = TrackSimilarity.rankSimilar(
                seed,
                candidates,
                SIMILAR_QUEUE_LIMIT,
                embeddingWeight = 0.10f
            )
            if (similar.isEmpty()) {
                Toast.makeText(
                    this@DjSessionActivity,
                    R.string.dj_session_similar_empty,
                    Toast.LENGTH_SHORT
                ).show()
                return@launch
            }
            val currentFeatures = features[current.id]?.let {
                EnergyBpmAntiFatigue.TrackFeatures(current.id, it.bpm, it.energy)
            }
            val candidateFeatures = similar.map { song ->
                val feature = features[song.id]
                EnergyBpmAntiFatigue.TrackFeatures(
                    songId = song.id,
                    bpm = feature?.bpm ?: -1,
                    energy = feature?.energy ?: -1f
                )
            }
            val pick = EnergyBpmAntiFatigue.pick(candidateFeatures, currentFeatures)
            val ordered = similar.firstOrNull { it.id == pick.songId }?.let { first ->
                listOf(first) + similar.filterNot { it.id == first.id }
            } ?: similar
            MusicPlayerRemote.openQueue(ordered, 0, true)
            binding.tvAnalysisStatus.text =
                getString(R.string.dj_session_similar_done, ordered.size)
        }
    }

    private fun selectSongForEnrichment() {
        val songs = adapter.itemsSnapshot()
            .filterNot { it.isVaultContent(applicationContext) }
            .filter(::needsMetadata)
        if (songs.isEmpty()) {
            pendingTagEditorSong = null
            binding.btnOpenTagEditor.visibility = View.GONE
            binding.tvAnalysisStatus.text = getString(R.string.dj_session_enrich_none)
            return
        }
        val labels = songs.map { song ->
            "${song.title} — ${song.artistName} · ${song.albumName}"
        }.toTypedArray()
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.dj_session_enrich_pick_track)
            .setItems(labels) { _, index -> showEnrichmentMethods(songs[index]) }
            .setNegativeButton(R.string.action_cancel, null)
            .show()
            .colorButtons()
    }

    private fun needsMetadata(song: Song): Boolean {
        val features = audioFeatures[song.id]
        return features?.genre.isNullOrBlank() ||
            song.year <= 0 ||
            features?.bpm?.let { it <= 0 } != false ||
            features?.mood.isNullOrBlank() ||
            song.title.isBlank() ||
            song.artistName.isBlank()
    }

    private fun showEnrichmentMethods(song: Song) {
        binding.btnOpenTagEditor.visibility = View.GONE
        pendingTagEditorSong = null
        if (isVaultSong(song)) return
        pendingTagEditorSong = song
        val methods = arrayOf(
            getString(R.string.dj_session_enrich_online),
            getString(R.string.dj_session_enrich_fingerprint),
            getString(R.string.dj_session_enrich_local_ai),
            getString(R.string.dj_session_enrich_cloud_ai)
        )
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.dj_session_enrich_method)
            .setItems(methods) { _, index ->
                when (index) {
                    0 -> searchOnlineMetadata(song)
                    1 -> identifyByFingerprint(song)
                    2 -> analyzeWithLocalAi(song)
                    3 -> requestNvidiaAi(song)
                }
            }
            .setNegativeButton(R.string.action_cancel, null)
            .show()
            .colorButtons()
    }

    private fun searchOnlineMetadata(song: Song) {
        if (authorizeAssistant(DjAction.NETWORK_METADATA, song) == DjAuthorization.DENIED) {
            showTagEditorFallback(song, getString(R.string.dj_session_vault_blocked))
            return
        }
        runEnrichment(song, R.string.dj_session_enrich_working) {
            val metadata = withContext(Dispatchers.IO) {
                metadataRepository.searchByText(song)
            }
            if (metadata == null) {
                showTagEditorFallback(song, getString(R.string.dj_session_enrich_no_match))
                recordActivity(AppActivityKind.ENRICHMENT_NO_MATCH)
                return@runEnrichment
            }
            showMetadataProposal(song, metadata)
        }
    }

    private fun identifyByFingerprint(song: Song) {
        val authorization = authorizeAssistant(DjAction.IDENTIFY_AUDIO, song)
        if (authorization == DjAuthorization.DENIED) {
            showTagEditorFallback(
                song,
                if (song.isVaultContent(applicationContext)) {
                    getString(R.string.dj_session_vault_blocked)
                } else {
                    getString(R.string.dj_session_enrich_fingerprint_key)
                }
            )
            return
        }
        val file = readableLibraryFile(song) ?: return
        runEnrichment(song, R.string.dj_session_enrich_working) {
            val result = withContext(Dispatchers.IO) { identifyRepository.identify(file) }
            val track = result.track
            if (!result.ok || track == null) {
                showTagEditorFallback(
                    song,
                    result.error ?: getString(R.string.dj_session_enrich_no_match)
                )
                recordActivity(AppActivityKind.ENRICHMENT_NO_MATCH)
                return@runEnrichment
            }
            val details = buildString {
                appendLine("${track.title ?: song.title} — ${track.artist ?: song.artistName}")
                appendLine("${track.album ?: song.albumName} · ${track.year ?: song.year}")
                append("${track.genre ?: "—"} · ${track.score.toInt()}% · ${track.source}")
            }
            updateSessionFeatures(song.id, genre = track.genre, year = track.year)
            showProposal(
                song = song,
                source = track.source,
                details = details,
                title = track.title,
                artist = track.artist,
                album = track.album,
                year = track.year,
                genre = track.genre
            )
        }
    }

    private fun analyzeWithLocalAi(song: Song) {
        if (!audioModelDownloader.isAvailable()) {
            showTagEditorFallback(
                song,
                getString(R.string.dj_session_enrich_no_model)
            )
            return
        }
        val file = readableLibraryFile(song) ?: return
        runEnrichment(song, R.string.dj_session_enrich_local_working) {
            val result = withContext(Dispatchers.IO) {
                AudioTagService.init(applicationContext)
                try {
                    AudioTagService.classify(file)
                } finally {
                    AudioTagService.release()
                }
            }
            if (!result.available) {
                showTagEditorFallback(
                    song,
                    result.error ?: getString(R.string.audio_ai_no_labels)
                )
                recordActivity(AppActivityKind.ENRICHMENT_NO_MATCH)
                return@runEnrichment
            }
            val genre = result.labels.firstOrNull { it.category == YamnetLabelMap.GENRE }
            val mood = result.labels.firstOrNull { it.category == YamnetLabelMap.MOOD }
            if (genre == null && mood == null) {
                showTagEditorFallback(song, getString(R.string.audio_ai_no_labels))
                recordActivity(AppActivityKind.ENRICHMENT_NO_MATCH)
                return@runEnrichment
            }
            val details = result.labels
                .take(8)
                .joinToString("\n") { "${it.category}: ${it.name} (${(it.score * 100).toInt()}%)" }
            updateSessionFeatures(
                song.id,
                genre = genre?.name,
                mood = mood?.name
            )
            showProposal(
                song = song,
                source = "YAMNet local",
                details = details,
                genre = genre?.name
            )
        }
    }

    private fun requestNvidiaAi(song: Song) {
        if (isVaultSong(song)) return
        if (!nvidiaAiKeyProvider.hasApiKey()) {
            showNvidiaKeyDialog { requestNvidiaAi(song) }
            return
        }
        val sentFields = listOf(
            "Título: ${song.title}",
            "Artista: ${song.artistName}",
            "Álbum: ${song.albumName}",
            audioFeatures[song.id]?.genre
                ?.takeIf(String::isNotBlank)
                ?.let { "Género: $it" },
            song.year.takeIf { it > 0 }?.let { "Año: $it" }
        ).filterNotNull().joinToString("\n")
        val consentMessage = getString(R.string.dj_session_enrich_cloud_consent) +
            "\n\n$sentFields"
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.dj_session_enrich_cloud_ai)
            .setMessage(consentMessage)
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(android.R.string.ok) { _, _ -> suggestWithNvidia(song) }
            .show()
            .colorButtons()
    }

    private fun showNvidiaKeyDialog(onSaved: () -> Unit) {
        val input = EditText(this).apply {
            hint = getString(R.string.nvidia_ai_key_hint)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            setSingleLine(true)
        }
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val padding = resources.getDimensionPixelSize(R.dimen.pref_title_padding)
            setPadding(padding, padding, padding, padding)
            addView(input)
        }
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.nvidia_ai_title)
            .setMessage(R.string.nvidia_ai_key_dialog)
            .setView(container)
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
                        nvidiaAiKeyProvider.apiKey = key
                        dismiss()
                        onSaved()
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

    private fun suggestWithNvidia(song: Song) {
        if (isVaultSong(song)) return
        runEnrichment(song, R.string.dj_session_enrich_working) {
            val suggestion = withContext(Dispatchers.IO) {
                nvidiaAiAssistant.suggest(
                    song,
                    audioFeatures[song.id]?.genre
                )
            }.getOrElse { throw it }
            val details = buildString {
                appendLine("Título: ${suggestion.title ?: "—"}")
                appendLine("Artista: ${suggestion.artist ?: "—"}")
                appendLine("Álbum: ${suggestion.album ?: "—"}")
                appendLine("Año: ${suggestion.year ?: "—"} · Género: ${suggestion.genre ?: "—"}")
                append(getString(R.string.dj_session_enrich_cloud_unverified))
            }
            updateSessionFeatures(
                song.id,
                genre = suggestion.genre,
                year = suggestion.year
            )
            showProposal(
                song = song,
                source = "NVIDIA AI",
                details = details,
                title = suggestion.title,
                artist = suggestion.artist,
                album = suggestion.album,
                year = suggestion.year,
                genre = suggestion.genre
            )
        }
    }

    private suspend fun showMetadataProposal(song: Song, metadata: TrackMetadata) {
        val details = buildString {
            appendLine("Título: ${metadata.title ?: "—"}")
            appendLine("Artista: ${metadata.artist ?: "—"}")
            appendLine("Álbum: ${metadata.album ?: "—"}")
            appendLine("Año: ${metadata.year ?: "—"} · Género: ${metadata.genre ?: "—"}")
            append("Fuente: ${metadata.source}")
        }
        updateSessionFeatures(song.id, genre = metadata.genre, year = metadata.year)
        showProposal(
            song = song,
            source = metadata.source,
            details = details,
            title = metadata.title,
            artist = metadata.artist,
            album = metadata.album,
            year = metadata.year,
            genre = metadata.genre
        )
    }

    private fun updateSessionFeatures(
        songId: Long,
        genre: String? = null,
        mood: String? = null,
        year: Int? = null
    ) {
        if (VaultSong.isVaultId(songId)) return
        val previous = audioFeatures[songId] ?: DjIaEngine.MixAudioFeatures()
        audioFeatures = audioFeatures + (
            songId to previous.copy(
                genre = genre?.takeIf(String::isNotBlank) ?: previous.genre,
                mood = mood?.takeIf(String::isNotBlank) ?: previous.mood,
                year = year?.takeIf { it > 0 } ?: previous.year
            )
        )
        binding.tvAnalysisStatus.text = getString(R.string.dj_session_enrich_saved_for_mix)
        rebuild()
    }

    private fun applyTypedDjCommand() {
        val command = binding.etDjCommand.text?.toString()?.trim().orEmpty()
        if (command.isBlank()) return
        when (val parsed = DjAssistantCommandParser.parse(command)) {
            is DjAssistantCommand.Tool -> {
                binding.etDjCommand.setText("")
                MusicToolsLauncher.launch(this, parsed.tool)
                return
            }
            is DjAssistantCommand.Contextual -> {
                binding.etDjCommand.setText("")
                executeContextualCommand(parsed.command)
                return
            }
            is DjAssistantCommand.Voice -> {
                val voice = parsed.command
                if (voice is DjVoiceCommands.Command.PlayQuery) {
                    binding.etDjCommand.setText("")
                    playSongByQuery(voice.query)
                    return
                }
                val feedback = executeDjVoiceCommand(voice)
                if (feedback != null) {
                    binding.etDjCommand.setText("")
                    binding.tvAnalysisStatus.text = feedback.first
                    speakDjNote(feedback.second)
                    return
                }
                forwardToAssistant(command)
                return
            }
            is DjAssistantCommand.Rules -> {
                currentRules = parsed.result.rules
                rebuild()
                binding.etDjCommand.setText("")
                val summary = getString(R.string.dj_session_freetext_applied, parsed.result.summary)
                binding.tvAnalysisStatus.text = summary
                speakDjNote("Sesión ajustada: $summary")
                return
            }
            is DjAssistantCommand.Playlist,
            is DjAssistantCommand.MetadataChange,
            is DjAssistantCommand.SessionState,
            DjAssistantCommand.Stats,
            is DjAssistantCommand.Comment,
            is DjAssistantCommand.Text,
            is DjAssistantCommand.Search,
            is DjAssistantCommand.PlayArtist,
            DjAssistantCommand.ListPlaylists,
            is DjAssistantCommand.OpenPlaylist,
            is DjAssistantCommand.DeletePlaylist,
            is DjAssistantCommand.RenamePlaylist,
            DjAssistantCommand.FavoriteToggle,
            DjAssistantCommand.QueueList,
            DjAssistantCommand.QueueClear,
            is DjAssistantCommand.StatsPeriod,
            DjAssistantCommand.TopArtists,
            DjAssistantCommand.TopSongs,
            DjAssistantCommand.TopGenres,
            DjAssistantCommand.Help,
            is DjAssistantCommand.ShuffleMode,
            is DjAssistantCommand.RepeatMode,
            is DjAssistantCommand.RenameCurrent,
            DjAssistantCommand.Unknown -> {
                forwardToAssistant(command)
                return
            }
        }
    }

    private fun forwardToAssistant(raw: String) {
        binding.etDjCommand.setText("")
        startActivity(
            Intent(this, DjAssistantActivity::class.java)
                .putExtra(DjAssistantActivity.EXTRA_INITIAL_COMMAND, raw)
        )
    }

    private fun executeContextualCommand(command: DjContextualCommand) {
        binding.tvAnalysisStatus.text = getString(R.string.dj_contextual_searching)
        lifecycleScope.launch {
            try {
                val vaultUnlocked = DjAssistantContextStore.snapshot().vaultUnlocked
                val input = withContext(Dispatchers.IO) {
                    val songs = songRepository.songs().filterNot {
                        it.isVaultContent(applicationContext) && !vaultUnlocked
                    }
                    val features = audioFeaturesDao.getAll().associate { entity ->
                        entity.songId to DjContextualLibraryPlanner.Features(entity.genre, entity.mood)
                    }
                    songs to features
                }
                val result = DjContextualLibraryPlanner.select(command, input.first, input.second)
                when (command) {
                    is DjContextualCommand.PlayArtists -> {
                        if (result.songs.isEmpty()) {
                            binding.tvAnalysisStatus.text = getString(R.string.dj_contextual_not_found)
                            speakDjNote(getString(R.string.dj_contextual_not_found))
                            return@launch
                        }
                        MusicPlayerRemote.openQueue(result.songs, 0, true)
                        val message = getString(R.string.dj_contextual_playing, result.songs.size)
                        binding.tvAnalysisStatus.text = message
                        speakDjNote(message)
                    }
                    is DjContextualCommand.CreatePlaylist -> {
                        if (result.songs.isEmpty()) {
                            binding.tvAnalysisStatus.text = getString(R.string.dj_contextual_not_found)
                            return@launch
                        }
                        withContext(Dispatchers.Main) {
                            confirmContextualPlaylist(command.prompt, result.songs)
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                binding.tvAnalysisStatus.text = getString(R.string.dj_contextual_error)
            }
        }
    }

    private fun confirmContextualPlaylist(prompt: String, songs: List<Song>) {
        val input = EditText(this).apply {
            setText(getString(R.string.dj_assistant_playlist_name, prompt.take(60)))
            setSelection(text.length)
        }
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.dj_session_save_playlist_title)
            .setMessage(getString(R.string.dj_assistant_playlist_confirm, songs.size))
            .setView(input)
            .setPositiveButton(R.string.dj_session_save_playlist_save) { _, _ ->
                val name = input.text?.toString()?.trim().orEmpty()
                lifecycleScope.launch {
                    try {
                        val playlistId = withContext(Dispatchers.IO) {
                            repository.createPlaylist(PlaylistEntity(playlistName = name))
                        }
                        val entities = SmartMixPlaylistBuilder.buildSongEntities(songs, playlistId)
                        withContext(Dispatchers.IO) { repository.insertSongs(entities) }
                        binding.tvAnalysisStatus.text = getString(
                            R.string.dj_session_save_playlist_saved,
                            name,
                            entities.size
                        )
                    } catch (_: Exception) {
                        binding.tvAnalysisStatus.text = getString(R.string.dj_contextual_error)
                    }
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    /**
     * Traduce el comando de voz/texto ya tipificado a la acción real de la app.
     * Devuelve (texto de estado, nota hablada) o null si el comando no se reconoce.
     */
    private fun executeDjVoiceCommand(
        command: DjVoiceCommands.Command
    ): Pair<String, String>? {
        fun applied(label: String, speech: String) =
            getString(R.string.dj_session_voice_applied, label) to speech

        return when (command) {
            is DjVoiceCommands.Command.Unknown,
            is DjVoiceCommands.Command.PlayQuery -> null
            DjVoiceCommands.Command.PlayPause -> {
                if (MusicPlayerRemote.isPlaying) {
                    MusicPlayerRemote.pauseSong()
                    applied("pausa", "Pausa.")
                } else {
                    MusicPlayerRemote.resumePlaying()
                    applied("reanudar", "Reproduciendo.")
                }
            }
            DjVoiceCommands.Command.Pause -> {
                MusicPlayerRemote.pauseSong()
                applied("pausa", "Pausa.")
            }
            DjVoiceCommands.Command.Resume -> {
                MusicPlayerRemote.resumePlaying()
                applied("reanudar", "Reproduciendo.")
            }
            DjVoiceCommands.Command.Next -> {
                MusicPlayerRemote.playNextSong()
                applied("siguiente", "Siguiente canción.")
            }
            DjVoiceCommands.Command.Previous -> {
                MusicPlayerRemote.playPreviousSong()
                applied("anterior", "Canción anterior.")
            }
            DjVoiceCommands.Command.VolumeUp -> {
                adjustDjVolume(AudioManager.ADJUST_RAISE)
                applied("subir volumen", "Subiendo el volumen.")
            }
            DjVoiceCommands.Command.VolumeDown -> {
                adjustDjVolume(AudioManager.ADJUST_LOWER)
                applied("bajar volumen", "Bajando el volumen.")
            }
            is DjVoiceCommands.Command.VolumeSet -> {
                setDjVolumePercent(command.percent)
                applied(
                    "volumen ${command.percent} %",
                    "Volumen al ${command.percent} por ciento."
                )
            }
            DjVoiceCommands.Command.ShuffleToggle -> {
                MusicPlayerRemote.toggleShuffleMode()
                if (MusicPlayerRemote.shuffleMode != MusicService.SHUFFLE_MODE_NONE) {
                    applied("aleatorio activado", "Aleatorio activado.")
                } else {
                    applied("aleatorio desactivado", "Aleatorio desactivado.")
                }
            }
            DjVoiceCommands.Command.RepeatToggle -> {
                MusicPlayerRemote.cycleRepeatMode()
                when (MusicPlayerRemote.repeatMode) {
                    MusicService.REPEAT_MODE_THIS ->
                        applied("repetir una", "Repitiendo una canción.")
                    MusicService.REPEAT_MODE_ALL ->
                        applied("repetir todas", "Repitiendo la cola.")
                    else -> applied("repetir desactivado", "Repetición desactivada.")
                }
            }
            DjVoiceCommands.Command.NowPlaying -> {
                val song = MusicPlayerRemote.currentSong
                val authorization = authorizeAssistant(DjAction.NOW_PLAYING, song)
                if (song == Song.emptySong) {
                    val none = getString(R.string.dj_session_voice_nothing_playing)
                    none to none
                } else if (authorization == DjAuthorization.DENIED && song.isVaultContent(applicationContext)) {
                    val title = getString(R.string.vault_notification_title)
                    title to "Suena contenido del baúl privado."
                } else {
                    getString(
                        R.string.dj_session_voice_now_playing,
                        song.title,
                        song.artistName
                    ) to "Suena ${song.title} de ${song.artistName}."
                }
            }
            DjVoiceCommands.Command.OpenVault -> {
                startActivity(
                    Intent(this, MainActivity::class.java)
                        .putExtra(MainActivity.OPEN_VAULT, true)
                )
                applied("abrir el baúl", "Solicitaré confirmación antes de abrir el baúl.")
            }
            DjVoiceCommands.Command.MoreEnergy -> {
                currentRules = DjIaEngine.applyLiveCommand(currentRules, "más energía")
                rebuild()
                applied("más energía", "Subiendo la energía.")
            }
            DjVoiceCommands.Command.CalmDown -> {
                currentRules = DjIaEngine.applyLiveCommand(currentRules, "baja el ritmo")
                rebuild()
                applied("baja el ritmo", "Bajando el ritmo.")
            }
            DjVoiceCommands.Command.ChangeVibe -> {
                currentRules = DjIaEngine.applyLiveCommand(currentRules, "cambia de vibra")
                rebuild()
                applied("cambia de vibra", "Cambiando de vibra.")
            }
            DjVoiceCommands.Command.NextBlock -> {
                playNextBlock()
                applied("siguiente bloque", "Pasamos al siguiente bloque.")
            }
        }
    }

    /** Busca por título en Room (IO) y reproduce; si no hay match, filtra la biblioteca en memoria. */
    private fun playSongByQuery(query: String) {
        binding.tvAnalysisStatus.text =
            getString(R.string.dj_session_voice_searching, query)
        lifecycleScope.launch {
            val direct = withContext(Dispatchers.IO) {
                runCatching { songRepository.songs(query) }.getOrDefault(emptyList())
            }
            val vaultUnlocked = DjAssistantContextStore.snapshot().vaultUnlocked
            val matches = (if (direct.isNotEmpty()) direct else librarySongs.filter {
                it.title.contains(query, ignoreCase = true) ||
                    it.artistName.contains(query, ignoreCase = true)
            }).filterNot { it.isVaultContent(applicationContext) && !vaultUnlocked }
            if (matches.isEmpty()) {
                binding.tvAnalysisStatus.text =
                    getString(R.string.dj_session_voice_not_found, query)
                return@launch
            }
            MusicPlayerRemote.openQueue(matches, 0, true)
            binding.tvAnalysisStatus.text =
                getString(R.string.dj_session_voice_playing, matches.first().title)
            speakDjNote("Reproduciendo ${matches.first().title}.")
        }
    }

    private fun adjustDjVolume(direction: Int) {
        val audioManager = getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        audioManager.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, 0)
    }

    private fun setDjVolumePercent(percent: Int) {
        val audioManager = getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val target = (max * percent / 100f).roundToInt().coerceIn(0, max)
        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
    }

    private fun startDjVoiceInput() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
            != PackageManager.PERMISSION_GRANTED
        ) {
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            return
        }
        launchVoiceRecognizer()
    }

    private fun launchVoiceRecognizer() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(
                RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
            )
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault())
            // DJ-V-STT offline: pedir reconocimiento local cuando el dispositivo lo tenga instalado.
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            putExtra(
                RecognizerIntent.EXTRA_PROMPT,
                getString(R.string.dj_session_voice_hint)
            )
        }
        try {
            djVoiceInput.launch(intent)
        } catch (e: ActivityNotFoundException) {
            binding.tvAnalysisStatus.text = getString(R.string.dj_session_voice_not_supported)
        }
    }

    private fun initDjVoice() {
        // TtsEngine se inicializa automáticamente vía Koin (single). No hay nada que hacer aquí.
    }

    private fun updateDjVoiceControls() {
        updatingVoiceControls = true
        try {
            binding.switchDjVoiceEnabled.isChecked = PreferenceUtil.djVoiceEnabled
            binding.btnDjPiper.setText(
                if (PreferenceUtil.djVoicePiperEnabled) R.string.dj_voice_piper_on
                else R.string.dj_voice_piper_off
            )
            binding.btnDjPiper.contentDescription = getString(
                if (PreferenceUtil.djVoicePiperEnabled) R.string.dj_voice_piper_on
                else R.string.dj_voice_piper_off
            )
        } finally {
            updatingVoiceControls = false
        }
    }

    /** TTS opt-in: lee la nota con ElevenLabs (si opt-in + key) o con el TTS del sistema. */
    private fun speakDjNote(note: String) {
        lifecycleScope.launch {
            if (PreferenceUtil.djVoiceElevenLabsEnabled && elevenLabsKeyProvider.hasKey()) {
                val voiceId = elevenLabsKeyProvider.voiceId
                val spoke = djVoiceElevenLabs.speak(
                    this@DjSessionActivity,
                    note,
                    voiceId,
                    elevenLabsKeyProvider.apiKey
                )
                if (spoke) return@launch
            }
            if (!PreferenceUtil.djVoiceEnabled || !ttsEngine.isReady) return@launch
            ttsEngine.speak(note)
        }
    }

    private suspend fun showProposal(
        song: Song,
        source: String,
        details: String,
        title: String? = null,
        artist: String? = null,
        album: String? = null,
        year: Int? = null,
        genre: String? = null
    ) {
        if (isVaultSong(song)) return
        recordActivity(AppActivityKind.METADATA_SUGGESTION_READY)
        val suggestion = listOfNotNull(title, artist, album, year?.toString(), genre).isNotEmpty()
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.dj_session_enrich_metadata)
            .setMessage(getString(R.string.dj_session_enrich_result, source, details))
            .setNegativeButton(R.string.action_cancel, null)
            .apply {
                if (suggestion) {
                    setPositiveButton(R.string.dj_session_enrich_open_editor) { _, _ ->
                        openSongTagEditor(song, title, artist, album, year, genre)
                    }
                }
            }
            .show()
            .colorButtons()
    }

    private fun runEnrichment(song: Song, progressMessage: Int, block: suspend () -> Unit) {
        enrichmentJob = lifecycleScope.launch {
            binding.btnEnrichMetadata.text = getString(R.string.dj_session_cancel_analysis)
            binding.btnAnalyzeTags.isEnabled = false
            binding.btnProfiles.isEnabled = false
            binding.btnFilters.isEnabled = false
            binding.tvAnalysisStatus.text = getString(progressMessage)
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                showTagEditorFallback(
                    song,
                    e.message ?: getString(R.string.dj_session_enrich_no_match)
                )
                recordActivity(AppActivityKind.ENRICHMENT_FAILED)
            } finally {
                binding.btnEnrichMetadata.text = getString(R.string.dj_session_enrich_metadata)
                binding.btnAnalyzeTags.isEnabled = true
                binding.btnProfiles.isEnabled = true
                binding.btnFilters.isEnabled = true
                enrichmentJob = null
            }
        }
    }

    private fun readableLibraryFile(song: Song): File? {
        val file = File(song.data)
        if (isVaultSong(song)) return null
        if (!file.isFile || !file.canRead()) {
            showTagEditorFallback(song, getString(R.string.dj_session_enrich_no_match))
            return null
        }
        return file
    }

    private fun scanLibraryHealth() {
        healthScanJob = lifecycleScope.launch {
            binding.btnLibraryHealth.text = getString(R.string.dj_session_cancel_analysis)
            binding.tvAnalysisStatus.text = getString(R.string.dj_session_library_health_working)
            var missingMetadata = 0
            var missingLyrics = 0
            var missingCover = 0
            var unreadable = 0
            val songs = withContext(Dispatchers.IO) {
                if (librarySongs.isEmpty()) librarySongs = songRepository.songs()
                librarySongs.filterNot { it.isVaultContent(applicationContext) }
            }

            try {
                withContext(Dispatchers.IO) {
                    for (song in songs) {
                        ensureActive()
                        val file = File(song.data)
                        if (!file.isFile || !file.canRead()) {
                            unreadable++
                            continue
                        }
                        try {
                            val tag = AudioFileIO.read(file).tagOrCreateAndSetDefault
                            val title = runCatching { tag.getFirst(FieldKey.TITLE) }.getOrNull()
                            val artist = runCatching { tag.getFirst(FieldKey.ARTIST) }.getOrNull()
                            val album = runCatching { tag.getFirst(FieldKey.ALBUM) }.getOrNull()
                            val year = runCatching { tag.getFirst(FieldKey.YEAR) }.getOrNull()
                            val genre = runCatching { tag.getFirst(FieldKey.GENRE) }.getOrNull()
                            if (listOf(title, artist, album, year, genre).any {
                                    it.isNullOrBlank()
                                }) {
                                missingMetadata++
                            }
                            val lyrics = runCatching {
                                tag.getFirst(FieldKey.LYRICS)
                            }.getOrNull()
                            if (lyrics.isNullOrBlank()) missingLyrics++
                            if (runCatching { tag.firstArtwork }.getOrNull() == null) {
                                missingCover++
                            }
                        } catch (e: Exception) {
                            unreadable++
                        }
                    }
                }

                ensureActive()
                val message = getString(
                    R.string.dj_session_library_health_result,
                    songs.size,
                    missingMetadata,
                    missingLyrics,
                    missingCover,
                    unreadable
                )
                binding.tvAnalysisStatus.text = message
                MaterialAlertDialogBuilder(this@DjSessionActivity)
                    .setTitle(R.string.dj_session_library_health)
                    .setMessage(message)
                    .setPositiveButton(android.R.string.ok, null)
                    .show()
                    .colorButtons()
            } catch (e: CancellationException) {
                binding.tvAnalysisStatus.text = getString(R.string.identify_cancelled)
            } finally {
                binding.btnLibraryHealth.text = getString(R.string.dj_session_library_health)
                healthScanJob = null
            }
        }
    }

    private fun showTagEditorFallback(song: Song, reason: String) {
        if (isVaultSong(song)) {
            pendingTagEditorSong = null
            binding.btnOpenTagEditor.visibility = View.GONE
            return
        }
        pendingTagEditorSong = song
        lifecycleScope.launch(Dispatchers.IO) {
            pendingTags.enqueue(PendingTagItem.from(song, reason))
        }
        binding.tvAnalysisStatus.text = getString(
            R.string.dj_session_enrich_editor_hint,
            reason
        )
        binding.btnOpenTagEditor.visibility = View.VISIBLE
    }

    private fun openSongTagEditor(
        song: Song,
        title: String? = null,
        artist: String? = null,
        album: String? = null,
        year: Int? = null,
        genre: String? = null
    ) {
        if (isVaultSong(song)) return
        val intent = Intent(this, SongTagEditorActivity::class.java)
            .putExtra(AbsTagEditorActivity.EXTRA_ID, song.id)
        title?.let { intent.putExtra(SongTagEditorActivity.EXTRA_SUGGESTED_TITLE, it) }
        artist?.let { intent.putExtra(SongTagEditorActivity.EXTRA_SUGGESTED_ARTIST, it) }
        album?.let { intent.putExtra(SongTagEditorActivity.EXTRA_SUGGESTED_ALBUM, it) }
        year?.let { intent.putExtra(SongTagEditorActivity.EXTRA_SUGGESTED_YEAR, it) }
        genre?.let { intent.putExtra(SongTagEditorActivity.EXTRA_SUGGESTED_GENRE, it) }
        pendingTagEditorSong = song
        tagEditorLauncher.launch(intent)
    }

    private fun isVaultSong(song: Song): Boolean {
        val isVault = song.isVaultContent(applicationContext)
        if (isVault) {
            binding.tvAnalysisStatus.text = getString(R.string.dj_session_vault_blocked)
        }
        return isVault
    }

    private fun refreshAudioFeaturesIfNeeded() {
        if (featureScanJob?.isActive == true) return
        lifecycleScope.launch {
            val outdated = withContext(Dispatchers.IO) {
                audioFeaturesDao.getAll().count { it.analyzerVersion != ANALYZER_VERSION }
            }
            if (outdated > 0) {
                binding.tvAnalysisStatus.text = getString(R.string.dj_session_analysis_outdated, outdated)
                analyzeAudioTags(onlyOutdated = true)
            }
        }
    }

    private fun analyzeAudioTags(onlyOutdated: Boolean = false) {
        featureScanJob = lifecycleScope.launch {
            binding.btnAnalyzeTags.text = getString(R.string.dj_session_cancel_analysis)
            binding.btnEnrichMetadata.isEnabled = false
            binding.btnProfiles.isEnabled = false
            binding.btnFilters.isEnabled = false
            try {
                val songs = withContext(Dispatchers.IO) {
                    if (librarySongs.isEmpty()) librarySongs = songRepository.songs()
                    librarySongs.filterNot { it.isVaultContent(applicationContext) }
                }
                val targetSongs = withContext(Dispatchers.IO) {
                    if (!onlyOutdated) return@withContext songs
                    val versions = audioFeaturesDao.getAll().associateBy { it.songId }
                    songs.filter { versions[it.id]?.analyzerVersion != ANALYZER_VERSION }
                }
                if (targetSongs.isEmpty()) {
                    binding.tvAnalysisStatus.text = getString(R.string.dj_session_analysis_none)
                    return@launch
                }
                val result = withContext(Dispatchers.IO) {
                    val pending = mutableListOf<DjAudioFeaturesEntity>()
                    for ((index, song) in targetSongs.withIndex()) {
                        currentCoroutineContext().ensureActive()
                        try {
                            // Regla 9: solo lectura. `tag` (no `tagOrCreateDefault`) evita que
                            // jaudiotagger cree o modifique etiquetas en archivos del usuario.
                            val tag = AudioFileIO.read(File(song.data)).tag
                            val parsed = AudioTagFeatureParser.parse(
                                bpmValue = tag?.getFirst(FieldKey.BPM),
                                keyValue = firstAvailableTag(tag, "INITIALKEY", "INITIAL_KEY", "KEY"),
                                trackGain = firstAvailableTag(tag, "REPLAYGAIN_TRACK_GAIN"),
                                r128TrackGain = firstAvailableTag(tag, "R128_TRACK_GAIN"),
                                genreValue = tag?.getFirst(FieldKey.GENRE),
                                title = song.title
                            )
                            // DJ-B2: idioma local por stopwords (letra si existe; si no, título/artista/álbum).
                            // Vacío = neutral; nunca excluye pistas de la mezcla.
                            val lyricSample = runCatching { tag?.getFirst(FieldKey.LYRICS) }
                                .getOrNull().orEmpty()
                            val language = LanguageHeuristic.detect(lyricSample).ifEmpty {
                                LanguageHeuristic.detect(
                                    "${song.title} ${song.artistName} ${song.albumName}"
                                )
                            }
                            val hasAudioTags = parsed.bpm > 0 ||
                                parsed.key.isNotBlank() ||
                                parsed.loudness != -999f ||
                                parsed.genre.isNotBlank()
                            // DJ-A2: si el tag no trae BPM/loudness, estimar localmente por DSP
                            // sobre hasta 20 s de PCM decodificado (sin red, sin modificar el archivo).
                            var bpm = parsed.bpm
                            var loudness = parsed.loudness
                            var energy = parsed.energy
                            var source = if (hasAudioTags) "tags" else "heuristic"
                            val needsDsp = (bpm <= 0 || loudness == -999f) &&
                                song.data.isNotBlank() &&
                                !song.isVaultContent(applicationContext)
                            if (needsDsp) {
                                currentCoroutineContext().ensureActive()
                                val decoded = AudioPcmDecoder.decodeToPcm16(
                                    song.data,
                                    DSP_ANALYSIS_SECONDS
                                )
                                if (decoded != null) {
                                    val dsp = AudioDspAnalyzer.analyzePcm16(
                                        decoded.pcm,
                                        decoded.sampleRate,
                                        decoded.channels
                                    )
                                    if (bpm <= 0 && dsp.bpm > 0) bpm = dsp.bpm
                                    if (loudness == -999f) loudness = dsp.loudnessDb
                                    if (!hasAudioTags) {
                                        energy = dsp.energy
                                        source = "dsp"
                                    } else if (parsed.bpm <= 0) {
                                        energy = dsp.energy
                                    }
                                }
                            }
                            pending += DjAudioFeaturesEntity(
                                songId = song.id,
                                bpm = bpm,
                                key = parsed.key,
                                loudness = loudness,
                                energy = energy,
                                mood = parsed.mood,
                                genre = parsed.genre,
                                language = language,
                                source = source,
                                analyzedAt = System.currentTimeMillis(),
                                analyzerVersion = ANALYZER_VERSION
                            )
                        } catch (e: Exception) {
                            android.util.Log.w(TAG, "Could not analyze audio tags for song ${song.id}", e)
                        }
                        if (pending.size >= BATCH_SIZE || index == targetSongs.lastIndex) {
                            if (pending.isNotEmpty()) {
                                audioFeaturesDao.upsertAll(pending)
                                pending.clear()
                            }
                        }
                        if ((index + 1) % BATCH_SIZE == 0 || index == targetSongs.lastIndex) {
                            withContext(Dispatchers.Main) {
                                binding.tvAnalysisStatus.text = getString(
                                    R.string.dj_session_analysis_progress,
                                    index + 1,
                                    targetSongs.size
                                )
                            }
                        }
                    }
                    audioFeaturesDao.getAll()
                }
                audioFeatures = result.filter { it.analyzerVersion == ANALYZER_VERSION }
                    .associate { it.toMixAudioFeatures() }
                val scannedSongIds = targetSongs.mapTo(mutableSetOf()) { it.id }
                val taggedCount = result.count { it.songId in scannedSongIds && (it.source == "tags" || it.source == "dsp") }
                binding.tvAnalysisStatus.text = if (taggedCount > 0) {
                    getString(R.string.dj_session_analysis_done, taggedCount)
                } else {
                    getString(R.string.dj_session_analysis_none)
                }
                recordActivity(AppActivityKind.DJ_ANALYSIS_COMPLETED)
                rebuild()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.e(TAG, "Could not analyze library audio tags", e)
                binding.tvAnalysisStatus.text = getString(R.string.dj_session_analysis_failed)
                recordActivity(AppActivityKind.DJ_ANALYSIS_FAILED)
            } finally {
                binding.btnAnalyzeTags.text = getString(R.string.dj_session_analyze_tags)
                binding.btnEnrichMetadata.isEnabled = true
                binding.btnProfiles.isEnabled = true
                binding.btnFilters.isEnabled = true
                featureScanJob = null
            }
        }
    }

    private fun DjAudioFeaturesEntity.toMixAudioFeatures() =
        songId to DjIaEngine.MixAudioFeatures(
            bpm = bpm,
            energy = energy,
            mood = mood,
            genre = genre,
            language = language
        )

    private fun firstAvailableTag(
        tag: org.jaudiotagger.tag.Tag?,
        vararg identifiers: String
    ): String? {
        if (tag == null) return null
        return identifiers.firstNotNullOfOrNull { identifier ->
            runCatching { tag.getFirst(identifier) }.getOrNull()?.takeIf(String::isNotBlank)
        }
    }

    private suspend fun recordActivity(kind: AppActivityKind) {
        try {
            appActivityRepository.record(kind)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            android.util.Log.w(TAG, "Could not record in-app activity", e)
            Toast.makeText(this, R.string.app_activity_save_failed, Toast.LENGTH_LONG).show()
        }
    }

    override fun onDestroy() {
        featureScanJob?.cancel()
        enrichmentJob?.cancel()
        healthScanJob?.cancel()
        DjAssistantContextStore.update {
            it.copy(
                surface = DjSurface.HOME,
                audioUploadAuthorized = false
            )
        }
        super.onDestroy()
    }

    /** Datos de entrada para [rebuild]: biblioteca, features e historial de reproducción. */
    private data class MixInputs(
        val candidates: List<Song>,
        val features: Map<Long, DjIaEngine.MixAudioFeatures>,
        val fatigue: Map<String, Float>,
        val songPlayCounts: Map<Long, Int>,
        val artistPlayCounts: Map<String, Int>
    )

    private companion object {
        const val BATCH_SIZE = 50
        const val ANALYZER_VERSION = 1
        const val DSP_ANALYSIS_SECONDS = 20
        const val SIMILAR_QUEUE_LIMIT = 25
        const val PLAY_COUNT_WINDOW_MS = 30L * 24L * 60L * 60L * 1000L
        /** DJ-A4: segundos de cabeza y cola analizados para intro/outro (costo acotado). */
        const val DJ_A4_HEAD_SECONDS = 30
        const val DJ_A4_TAIL_SECONDS = 30
        const val TAG = "DjSessionActivity"
    }
}

/**
 * Lovable-UI-DJ: lista de la mezcla. Cabeceras de bloque con fase, justificación y duración;
 * filas planas con número, portada redondeada, barra de energía y "sonando ahora" en vivo.
 * Tocar una fila reproduce la sesión desde esa canción.
 */
private class DjSessionAdapter :
    RecyclerView.Adapter<DjSessionAdapter.ViewHolder>() {

    private sealed interface Row {
        data class Header(val title: String, val block: DjIaEngine.MixBlock) : Row
        data class Track(val song: Song, val number: Int, val queueIndex: Int) : Row
    }

    private val rows = mutableListOf<Row>()
    private val animatePositions = HashSet<Int>()
    private var nowPlayingId: Long = -1L

    var onTrackClick: ((Int) -> Unit)? = null
    var energyOf: ((Song) -> Float)? = null
    var blockMeta: ((DjIaEngine.MixBlock) -> String)? = null

    private var lastBlockTitle: ((DjIaEngine.MixBlock, Int) -> String)? = null

    fun submit(
        blocks: List<DjIaEngine.MixBlock>,
        blockTitle: (DjIaEngine.MixBlock, Int) -> String
    ) = submitInternal(blocks, blockTitle, animate = true)

    /** Pase 3: vuelve a pintar bloques (p. ej. "Deshacer") con los mismos títulos. */
    fun resubmit(blocks: List<DjIaEngine.MixBlock>, animate: Boolean) {
        val title = lastBlockTitle ?: return
        submitInternal(blocks, title, animate)
    }

    fun isTrackRow(pos: Int): Boolean = rows.getOrNull(pos) is Row.Track

    fun songAtRow(pos: Int): Song? = (rows.getOrNull(pos) as? Row.Track)?.song

    /**
     * Pase 3: quita una canción con animación de la fila; renumera su bloque y, si el bloque
     * queda vacío, retira también su encabezado.
     */
    fun removeTrackRow(pos: Int) {
        val removed = rows.getOrNull(pos) as? Row.Track ?: return
        rows.removeAt(pos)
        notifyItemRemoved(pos)
        var headerPos = pos - 1
        while (headerPos >= 0 && rows[headerPos] !is Row.Header) headerPos--
        val nextIsTrack = rows.getOrNull(headerPos + 1) is Row.Track
        if (headerPos >= 0 && !nextIsTrack) {
            rows.removeAt(headerPos)
            notifyItemRemoved(headerPos)
        } else if (headerPos >= 0) {
            // El meta del encabezado ("5 canciones · 18 min") refleja la quita.
            val header = rows[headerPos] as Row.Header
            rows[headerPos] = header.copy(
                block = header.block.copy(songs = header.block.songs.filterNot { it.id == removed.song.id })
            )
            notifyItemChanged(headerPos)
        }
        var queueIndex = 0
        var number = 0
        rows.forEachIndexed { i, row ->
            when (row) {
                is Row.Header -> number = 0
                is Row.Track -> {
                    number++
                    if (row.number != number || row.queueIndex != queueIndex) {
                        rows[i] = row.copy(number = number, queueIndex = queueIndex)
                        notifyItemChanged(i)
                    }
                    queueIndex++
                }
            }
        }
    }

    private fun submitInternal(
        blocks: List<DjIaEngine.MixBlock>,
        blockTitle: (DjIaEngine.MixBlock, Int) -> String,
        animate: Boolean
    ) {
        lastBlockTitle = blockTitle
        rows.clear()
        var queueIndex = 0
        blocks.forEachIndexed { index, block ->
            if (block.songs.isEmpty()) return@forEachIndexed
            rows += Row.Header(blockTitle(block, index), block)
            block.songs.forEachIndexed { n, song ->
                rows += Row.Track(song, n + 1, queueIndex++)
            }
        }
        animatePositions.clear()
        if (animate) rows.indices.forEach { animatePositions.add(it) }
        notifyDataSetChanged()
    }

    fun itemsSnapshot(): List<Song> = rows.filterIsInstance<Row.Track>().map { it.song }

    private var nowPlayingActive = true

    fun rowPositionOf(songId: Long): Int =
        rows.indexOfFirst { it is Row.Track && it.song.id == songId }

    fun setNowPlaying(songId: Long, playing: Boolean = nowPlayingActive) {
        if (songId == nowPlayingId && playing == nowPlayingActive) return
        val old = nowPlayingId
        nowPlayingId = songId
        nowPlayingActive = playing
        rows.forEachIndexed { index, row ->
            if (row is Row.Track && (row.song.id == old || row.song.id == songId)) {
                notifyItemChanged(index, PAYLOAD_NOW_PLAYING)
            }
        }
    }

    override fun getItemCount(): Int = rows.size

    override fun getItemViewType(position: Int) =
        if (rows[position] is Row.Header) TYPE_HEADER else TYPE_TRACK

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val layout = if (viewType == TYPE_HEADER) {
            R.layout.item_dj_session_header
        } else {
            R.layout.item_dj_session_track
        }
        return ViewHolder(
            LayoutInflater.from(parent.context).inflate(layout, parent, false),
            viewType == TYPE_HEADER
        )
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int, payloads: MutableList<Any>) {
        val row = rows[position]
        if (payloads.contains(PAYLOAD_NOW_PLAYING) && row is Row.Track) {
            bindNowPlaying(holder, row)
            return
        }
        super.onBindViewHolder(holder, position, payloads)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val context = holder.itemView.context
        val accent = DjPalette.accent(context)
        when (val row = rows[position]) {
            is Row.Header -> {
                // El texto llega como "título — justificación" (narrador) o con la fase fija.
                val parts = row.title.split(" — ", limit = 2)
                holder.title.text = parts[0]
                holder.title.setTextColor(accent)
                holder.subtitle?.let { sub ->
                    val why = parts.getOrNull(1).orEmpty()
                    sub.text = why
                    sub.visibility = if (why.isBlank()) View.GONE else View.VISIBLE
                }
                holder.meta?.text = if (parts.size > 1) blockMeta?.invoke(row.block).orEmpty() else ""
            }
            is Row.Track -> {
                holder.title.text = row.song.title
                holder.detail?.text = "${row.song.artistName} · ${row.song.albumName}"
                holder.index?.text = row.number.toString()
                holder.cover?.let { cover ->
                    Glide.with(holder.itemView)
                        .load(RetroGlideExtension.getSongModel(row.song))
                        .songCoverOptions(row.song)
                        .into(cover)
                }
                holder.energy?.let { bar ->
                    bar.setIndicatorColor(accent)
                    bar.trackColor = DjPalette.tint(context, 0.16f)
                    val value = ((energyOf?.invoke(row.song) ?: 0f) * 100).toInt().coerceIn(4, 100)
                    bar.setProgressCompat(value, animatePositions.contains(position))
                }
                holder.itemView.contentDescription = context.getString(
                    R.string.dj_ui_track_play_from_here,
                    row.song.title
                ) + ". " + row.song.artistName
                holder.itemView.setOnClickListener { onTrackClick?.invoke(row.queueIndex) }
                holder.itemView.installPressSpring(0.98f)
                bindNowPlaying(holder, row)
            }
        }
        if (animatePositions.remove(position)) {
            holder.itemView.fadeSlideIn(
                delayMs = position.coerceAtMost(10) * 30L,
                fromDp = 10f,
                duration = 280L
            )
        }
    }

    private fun bindNowPlaying(holder: ViewHolder, row: Row.Track) {
        val context = holder.itemView.context
        val playing = row.song.id == nowPlayingId
        val accent = DjPalette.accent(context)
        holder.title.setTextColor(if (playing) accent else DjPalette.onSurface(context))
        holder.index?.setTextColor(if (playing) accent else DjPalette.onSurfaceVariant(context))
        holder.play?.setColorFilter(DjPalette.onSurfaceVariant(context))
        holder.play?.setImageResource(R.drawable.ic_play_arrow)
        // Sonando: barras en vivo en lugar del icono (como Spotify / Apple Music); en pausa
        // quedan quietas a media altura.
        holder.liveBars?.let { bars ->
            bars.setBarCount(3)
            bars.setColors(accent, accent)
            bars.setActive(playing && nowPlayingActive)
            bars.visibility = if (playing) View.VISIBLE else View.GONE
        }
        holder.play?.visibility = if (playing) View.GONE else View.VISIBLE
        holder.detail?.setTextColor(
            if (playing) accent.withAlphaF(0.85f) else DjPalette.onSurfaceVariant(context)
        )
        holder.itemView.background = if (playing) {
            context.roundedBg(DjPalette.tint(context, 0.10f), context.dpToPx(14).toFloat())
        } else {
            androidx.core.content.ContextCompat.getDrawable(
                context,
                context.selectableItemBackgroundRes()
            )
        }
    }

    private fun Context.selectableItemBackgroundRes(): Int {
        val value = android.util.TypedValue()
        theme.resolveAttribute(android.R.attr.selectableItemBackground, value, true)
        return value.resourceId
    }

    class ViewHolder(view: View, isHeader: Boolean) : RecyclerView.ViewHolder(view) {
        val title: TextView = if (isHeader) {
            view.findViewById(R.id.dj_header_title)
        } else {
            view.findViewById(R.id.dj_track_title)
        }
        val detail: TextView? =
            if (isHeader) null else view.findViewById(R.id.dj_track_detail)
        val cover: ImageView? =
            if (isHeader) null else view.findViewById(R.id.iv_dj_track_cover)
        val index: TextView? =
            if (isHeader) null else view.findViewById(R.id.dj_track_index)
        val energy: com.google.android.material.progressindicator.LinearProgressIndicator? =
            if (isHeader) null else view.findViewById(R.id.dj_track_energy)
        val play: ImageView? =
            if (isHeader) null else view.findViewById(R.id.dj_track_play)
        val liveBars: code.name.monkey.retromusic.views.EqualizerBarsView? =
            if (isHeader) null else view.findViewById(R.id.dj_track_live_bars)
        val subtitle: TextView? =
            if (isHeader) view.findViewById(R.id.dj_header_subtitle) else null
        val meta: TextView? =
            if (isHeader) view.findViewById(R.id.dj_header_meta) else null
    }

    private companion object {
        const val TYPE_HEADER = 0
        const val TYPE_TRACK = 1
        const val PAYLOAD_NOW_PLAYING = "now_playing"
    }
}
