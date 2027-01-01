package code.name.monkey.retromusic.activities.tagflow

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.text.InputType
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.RequiresApi
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import code.name.monkey.appthemehelper.util.VersionUtils
import code.name.monkey.retromusic.R
import code.name.monkey.retromusic.activities.tageditor.AbsTagEditorActivity
import code.name.monkey.retromusic.activities.tageditor.SongTagEditorActivity
import code.name.monkey.retromusic.activities.tageditor.TagWriter
import code.name.monkey.retromusic.databinding.ActivityTagAutomationBinding
import code.name.monkey.retromusic.extensions.applyHeroGradient
import code.name.monkey.retromusic.extensions.Ui2Spring
import code.name.monkey.retromusic.extensions.installUi2ItemAnimator
import code.name.monkey.retromusic.extensions.motionEnabled
import code.name.monkey.retromusic.extensions.springAnimate
import code.name.monkey.appthemehelper.util.ToolbarContentTintHelper
import code.name.monkey.retromusic.activities.base.AbsThemeActivity
import code.name.monkey.retromusic.extensions.UiTones
import code.name.monkey.retromusic.extensions.applyStatusChip
import code.name.monkey.retromusic.extensions.applyTileSurface
import code.name.monkey.retromusic.extensions.dpToPx
import code.name.monkey.retromusic.extensions.retintPrimaryToAccent
import code.name.monkey.retromusic.extensions.roundedBg
import code.name.monkey.retromusic.extensions.uiPalette
import code.name.monkey.retromusic.extensions.withAlphaF
import android.content.res.ColorStateList
import code.name.monkey.retromusic.extensions.colorButtons
import code.name.monkey.retromusic.extensions.fadeSlideIn
import code.name.monkey.retromusic.extensions.installPressSpring
import code.name.monkey.retromusic.extensions.popIn
import code.name.monkey.retromusic.extensions.showToast
import code.name.monkey.retromusic.model.AudioTagInfo
import code.name.monkey.retromusic.model.Song
import code.name.monkey.retromusic.network.CoverArtService
import code.name.monkey.retromusic.repository.IdentifyRepository
import code.name.monkey.retromusic.repository.IdentifiedTrack
import code.name.monkey.retromusic.repository.PendingTagItem
import code.name.monkey.retromusic.repository.hasHighConfidenceArtistMismatch
import code.name.monkey.retromusic.repository.PendingTagQueueRepository
import code.name.monkey.retromusic.repository.SongRepository
import code.name.monkey.retromusic.service.tagflow.TagAutoWriteSettings
import code.name.monkey.retromusic.service.tagflow.TagAutoWriteSettingsStore
import code.name.monkey.retromusic.service.tagflow.TagAutomationMode
import code.name.monkey.retromusic.service.tagflow.TagAutomationPlanner
import code.name.monkey.retromusic.service.tagflow.TagAutomationProposal
import code.name.monkey.retromusic.service.tagflow.TagBackupRepository
import code.name.monkey.retromusic.service.tagflow.TagSnapshot
import code.name.monkey.retromusic.service.tagflow.TagSnapshotCapture
import code.name.monkey.retromusic.service.tagflow.TagSnapshotStore
import code.name.monkey.retromusic.service.djia.NvidiaAiMetadataAssistant
import code.name.monkey.retromusic.service.vault.VaultCryptoStore
import code.name.monkey.retromusic.service.metadata.ConfidenceReport
import code.name.monkey.retromusic.service.metadata.LocalTrackInfo
import code.name.monkey.retromusic.service.metadata.MatchConfidence
import code.name.monkey.retromusic.service.metadata.MatchConfidencePrefs
import code.name.monkey.retromusic.service.metadata.MatchSignalsFactory
import code.name.monkey.retromusic.service.metadata.SiblingInfo
import code.name.monkey.retromusic.service.vault.isVaultContent
import code.name.monkey.retromusic.util.NvidiaAiKeyProvider
import code.name.monkey.retromusic.util.MusicUtil
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jaudiotagger.audio.AudioFileIO
import org.jaudiotagger.tag.FieldKey
import org.koin.android.ext.android.inject
import java.io.File

class TagAutomationActivity : AbsThemeActivity() {

    private lateinit var binding: ActivityTagAutomationBinding
    private val identifyRepository by inject<IdentifyRepository>()
    private val songRepository by inject<SongRepository>()
    private val pendingTags by inject<PendingTagQueueRepository>()
    private val snapshotStore by inject<TagSnapshotStore>()
    private val tagBackupRepository by inject<TagBackupRepository>()
    private val coverArtService by inject<CoverArtService>()
    private val nvidiaAiAssistant by inject<NvidiaAiMetadataAssistant>()
    private val nvidiaAiKeys by inject<NvidiaAiKeyProvider>()
    private val adapter = AutomationAdapter()
    private var scanJob: Job? = null
    private var rows: List<AutomationRow> = emptyList()
    private var currentRowIndex = 0
    private var semiMode = false
    /** A2/C6: score combinado por canción del último armado de propuestas. */
    private val confidenceReports = HashMap<Long, ConfidenceReport>()
    private var pendingSafPairs: List<Pair<Uri, File>> = emptyList()
    private var pendingSafProposals: List<TagAutomationProposal> = emptyList()
    private var previousUndoSnapshots: List<TagSnapshot> = emptyList()
    private lateinit var safLauncher: ActivityResultLauncher<IntentSenderRequest>
    private lateinit var autoWriteStore: TagAutoWriteSettingsStore
    private var updatingAutoWriteSwitch = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityTagAutomationBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        ToolbarContentTintHelper.colorBackButton(binding.toolbar)
        binding.toolbar.setNavigationOnClickListener { finish() }
        binding.list.layoutManager = LinearLayoutManager(this)
        binding.list.adapter = adapter
        binding.list.installUi2ItemAnimator()
        adapter.onChoose = ::showCandidateDialog
        adapter.onAi = ::requestAiSuggestion

        safLauncher = registerForActivityResult(
            ActivityResultContracts.StartIntentSenderForResult()
        ) { result -> handleSafResult(result.resultCode) }

        binding.btnAutomatic.setOnClickListener {
            startScan(TagAutomationMode.AUTOMATIC)
        }
        binding.btnSemiAutomatic.setOnClickListener {
            startScan(TagAutomationMode.SEMI_AUTOMATIC)
        }
        binding.btnCancel.setOnClickListener {
            scanJob?.cancel()
            setScanning(false)
            binding.tvStatus.text = getString(R.string.tag_automation_cancelled)
        }
        binding.btnSkip.setOnClickListener { skipCurrentRow() }
        binding.btnPending.setOnClickListener { showPendingQueue() }
        binding.btnUndo.setOnClickListener { confirmUndo() }
        autoWriteStore = TagAutoWriteSettingsStore(applicationContext)
        setupAutoWriteControls()
        updateUndoButton()
        setupUiPolish()
        if (savedInstanceState == null) {
            val requestedMode = intent.getStringExtra(EXTRA_START_MODE)
                ?.let { runCatching { TagAutomationMode.valueOf(it) }.getOrNull() }
            if (requestedMode != null) {
                binding.root.post { startScan(requestedMode) }
            }
        }
    }

    /**
     * Rediseño UI Parte 2: cabecera plana con el acento de Retro (sin degradados), tarjeta de
     * ajustes plana, colores del tema en lugar del primario Material, ecualizador durante el
     * escaneo, entrada escalonada y feedback táctil.
     */
    private fun setupUiPolish() {
        val p = uiPalette()
        binding.tagHero.applyHeroGradient(24)
        binding.tagSettingsCard.applyTileSurface(22)
        binding.root.retintPrimaryToAccent()
        binding.tagHeroIcon.background = roundedBg(p.accent, dpToPx(22).toFloat())
        binding.tagHeroIcon.setColorFilter(p.onAccent)
        binding.progress.progressTintList = ColorStateList.valueOf(p.accent)
        binding.progress.progressBackgroundTintList = ColorStateList.valueOf(p.accent.withAlphaF(0.18f))
        binding.scanEq.setColors(p.accent.withAlphaF(0.55f), p.accent)
        binding.tagHeroIcon.popIn(90L)
        listOf(
            binding.tagSettingsCard,
            binding.btnAutomatic,
            binding.btnSemiAutomatic
        ).forEachIndexed { index, view ->
            view.fadeSlideIn(120L + index * 55L, 14f)
        }
        listOf(
            binding.btnAutomatic,
            binding.btnSemiAutomatic,
            binding.btnPending,
            binding.btnUndo,
            binding.btnCancel
        ).forEach { it.installPressSpring() }
    }

    override fun onResume() {
        super.onResume()
        if (::autoWriteStore.isInitialized) updateAutoWriteStatus()
    }

    private fun setupAutoWriteControls() {
        val settings = autoWriteStore.load()
        setAutoWriteSwitchChecked(settings.enabled)
        updateAutoWriteStatus(settings)
        binding.switchAutoWrite.setOnCheckedChangeListener { _, checked ->
            if (updatingAutoWriteSwitch) return@setOnCheckedChangeListener
            if (checked) {
                // La activación se confirma con un aviso explícito; si se cancela queda apagada.
                setAutoWriteSwitchChecked(false)
                confirmEnableAutoWrite()
            } else {
                val updated = autoWriteStore.load().copy(enabled = false)
                autoWriteStore.save(updated)
                updateAutoWriteStatus(updated)
            }
        }
    }

    private fun setAutoWriteSwitchChecked(checked: Boolean) {
        updatingAutoWriteSwitch = true
        binding.switchAutoWrite.isChecked = checked
        updatingAutoWriteSwitch = false
    }

    private fun confirmEnableAutoWrite() {
        val threshold = (binding.etThreshold.text.toString().toFloatOrNull()
            ?: TagAutoWriteSettings.DEFAULT_THRESHOLD)
            .let { applyThresholdBounds(it) }
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.tag_auto_write_confirm_title)
            .setMessage(getString(R.string.tag_auto_write_confirm_message, threshold))
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                val updated = autoWriteStore.load().copy(
                    enabled = true,
                    threshold = applyThresholdBounds(
                        binding.etThreshold.text.toString().toFloatOrNull()
                            ?: TagAutoWriteSettings.DEFAULT_THRESHOLD
                    ).toFloat()
                )
                autoWriteStore.save(updated)
                setAutoWriteSwitchChecked(true)
                updateAutoWriteStatus(updated)
            }
            .show()
            .colorButtons()
    }

    private fun applyThresholdBounds(value: Float): Int {
        val safe = if (value.isFinite()) value else TagAutoWriteSettings.DEFAULT_THRESHOLD
        return safe.coerceIn(
            TagAutoWriteSettings.MIN_THRESHOLD,
            TagAutoWriteSettings.MAX_THRESHOLD
        ).toInt()
    }

    private fun updateAutoWriteStatus(settings: TagAutoWriteSettings = autoWriteStore.load()) {
        binding.tvAutoWriteStatus.text = if (!settings.enabled) {
            getString(R.string.tag_auto_write_disabled_status)
        } else {
            val last = autoWriteStore.lastRun()
            val lastText = if (last.hasData) {
                getString(R.string.tag_auto_write_last_run, last.written, last.review, last.failed)
            } else {
                getString(R.string.tag_auto_write_never_run)
            }
            getString(
                R.string.tag_auto_write_enabled_status,
                settings.threshold.toInt(),
                settings.maxPerRun,
                lastText
            )
        }
    }

    private fun startScan(mode: TagAutomationMode) {
        val threshold = readThreshold() ?: return
        semiMode = mode == TagAutomationMode.SEMI_AUTOMATIC
        scanJob?.cancel()
        rows = emptyList()
        currentRowIndex = 0
        adapter.submit(emptyList())
        updateCurrentRow()
        val includeTagged = binding.includeTagged.isChecked
        val filter = binding.filter.selectedItemPosition
        setScanning(true)
        scanJob = lifecycleScope.launch(Dispatchers.IO) {
            try {
                val songs = songRepository.songs()
                    .filterNot { isVault(it) }
                    .filter { matchesAutomationFilter(it, filter, includeTagged) }
                    .take(MAX_SCAN_SONGS)
                if (songs.isEmpty()) {
                    withContext(Dispatchers.Main) {
                        setScanning(false)
                        binding.tvStatus.text = getString(R.string.tag_automation_no_songs)
                    }
                    return@launch
                }
                val scanned = mutableListOf<AutomationRow>()
                for ((index, song) in songs.withIndex()) {
                    if (!isActive) break
                    withContext(Dispatchers.Main) {
                        binding.tvStatus.text = getString(
                            R.string.tag_automation_scanning,
                            index + 1,
                            songs.size
                        )
                    }
                    val file = File(song.data)
                    val currentFields = TagSnapshotCapture.capture(file)?.standardValues().orEmpty()
                    val result = identifyRepository.identifyCandidates(file)
                    if (result.candidates.isEmpty()) {
                        pendingTags.enqueue(PendingTagItem.from(song, result.error))
                    }
                    scanned += AutomationRow(
                        song = song,
                        currentFields = currentFields,
                        candidates = result.candidates,
                        error = result.error
                    )
                    withContext(Dispatchers.Main) {
                        adapter.submit(scanned.toList())
                    }
                }
                val completed = scanned.toList()
                withContext(Dispatchers.Main) {
                    rows = completed
                    adapter.submit(completed)
                    setScanning(false)
                    if (mode == TagAutomationMode.AUTOMATIC) {
                        showAutomaticResult(completed, threshold)
                    } else {
                        showSemiResult(completed)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    setScanning(false)
                    binding.tvStatus.text = getString(
                        R.string.tag_automation_error,
                        e.message ?: "?"
                    )
                }
            }
        }
    }

    private fun showAutomaticResult(scanRows: List<AutomationRow>, threshold: Float) {
        lifecycleScope.launch {
            val enrichedRows = scanRows.map { row ->
                val best = TagAutomationPlanner.bestCandidate(row.candidates, threshold)
                    ?: return@map row
                if (best.coverUrl != null) {
                    row
                } else {
                    row.copy(candidates = listOf(identifyRepository.enrichCandidate(best)))
                }
            }
            val proposals = buildProposals(enrichedRows, threshold)
            if (proposals.isEmpty()) {
                binding.tvStatus.text = getString(R.string.tag_automation_no_matches)
                return@launch
            }
            binding.tvStatus.text = getString(R.string.tag_automation_found, proposals.size)
            MaterialAlertDialogBuilder(this@TagAutomationActivity)
                .setTitle(getString(R.string.tag_automation_confirm_automatic, proposals.size))
                .setMessage(
                    getString(R.string.tag_automation_confirm_message, threshold.toInt()) + "\n\n" +
                        proposals.take(5).joinToString("\n\n", transform = ::proposalPreview)
                )
                .setNegativeButton(R.string.action_cancel, null)
                .setNeutralButton(R.string.tag_confidence_threshold_button) { _, _ ->
                    code.name.monkey.retromusic.activities.tageditor.ConfidenceUi.showThresholdDialog(this@TagAutomationActivity) {
                        showAutomaticResult(scanRows, threshold)
                    }
                }
                .setPositiveButton(R.string.tag_automation_apply) { _, _ ->
                    applyProposals(proposals)
                }
                .show()
                .colorButtons()
        }
    }

    private fun showSemiResult(scanRows: List<AutomationRow>) {
        val withCandidates = scanRows.count { it.candidates.isNotEmpty() }
        binding.tvStatus.text = getString(R.string.tag_automation_found, withCandidates)
        currentRowIndex = 0
        adapter.submit(scanRows)
        updateCurrentRow()
    }

    private fun skipCurrentRow() {
        if (!semiMode || rows.isEmpty()) return
        val index = currentRowIndex.coerceIn(rows.indices)
        rows = rows.filterIndexed { indexIt, _ -> indexIt != index }
        if (currentRowIndex >= rows.size) currentRowIndex = 0
        adapter.submit(rows)
        updateCurrentRow()
    }

    private fun updateCurrentRow() {
        if (!semiMode || rows.isEmpty()) {
            binding.tvCurrent.text = ""
            binding.tvProgress.text = ""
            binding.btnSkip.visibility = View.GONE
            return
        }
        val row = rows[currentRowIndex.coerceIn(rows.indices)]
        binding.tvCurrent.text = getString(
            R.string.tag_automation_current,
            row.song.title,
            row.song.artistName,
            row.song.albumName
        )
        binding.tvProgress.text = getString(
            R.string.tag_automation_progress,
            currentRowIndex + 1,
            rows.size
        )
        binding.btnSkip.visibility = View.VISIBLE
    }

    private suspend fun buildProposals(
        scanRows: List<AutomationRow>,
        threshold: Float
    ): List<TagAutomationProposal> {
        val proposals = mutableListOf<TagAutomationProposal>()
        // A2/C6: hermanos de carpeta con su mejor candidato, para la señal «álbum en la carpeta».
        val siblings = scanRows.map { row ->
            SiblingInfo(
                path = row.song.data,
                album = row.song.albumName,
                candidateAlbum = TagAutomationPlanner.bestCandidate(row.candidates, threshold)?.album
            )
        }
        val confidenceThreshold = MatchConfidencePrefs.threshold(this)
        for (row in scanRows) {
            val proposal = TagAutomationPlanner.proposal(
                songId = row.song.id,
                path = row.song.data,
                songTitle = row.song.title,
                songArtist = row.song.artistName,
                currentFields = row.currentFields,
                candidates = row.candidates,
                threshold = threshold
            ) ?: continue
            if (hasHighConfidenceArtistMismatch(row.song.title, row.song.artistName, proposal.track)) {
                pendingTags.enqueue(
                    PendingTagItem.from(
                        row.song,
                        getString(
                            R.string.identify_artist_mismatch,
                            row.song.artistName,
                            proposal.track.artist.orEmpty(),
                            proposal.track.score.toInt()
                        )
                    )
                )
                continue
            }
            val report = confidenceReport(row.song, proposal.track, siblings)
            confidenceReports[row.song.id] = report
            if (!report.passes(confidenceThreshold)) {
                // Score combinado bajo: no se aplica solo; queda en pendientes para revisión.
                pendingTags.enqueue(
                    PendingTagItem.from(
                        row.song,
                        getString(R.string.tag_confidence_pending_reason, report.score, confidenceThreshold)
                    )
                )
                continue
            }
            proposals += proposal
        }
        return proposals
    }

    private fun showCandidateDialog(row: AutomationRow) {
        if (row.candidates.isEmpty()) return
        val labels = row.candidates.map(::candidateLabel).toTypedArray()
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.tag_automation_choose)
            .setItems(labels) { _, index ->
                confirmEnrichedCandidate(row, row.candidates[index])
            }
            .setNegativeButton(R.string.action_cancel, null)
            .show()
            .colorButtons()
    }

    private fun confirmEnrichedCandidate(row: AutomationRow, track: IdentifiedTrack) {
        lifecycleScope.launch {
            val enriched = identifyRepository.enrichCandidate(track)
            val proposal = TagAutomationPlanner.proposal(
                songId = row.song.id,
                path = row.song.data,
                songTitle = row.song.title,
                songArtist = row.song.artistName,
                currentFields = row.currentFields,
                candidates = listOf(enriched),
                threshold = 0f
            )
            if (proposal == null) {
                showToast(R.string.batch_tag_no_changes_detected, Toast.LENGTH_SHORT)
            } else {
                confirmProposal(proposal)
            }
        }
    }

    private fun requestAiSuggestion(row: AutomationRow) {
        if (isVault(row.song)) return
        if (!nvidiaAiKeys.hasApiKey()) {
            showNvidiaKeyDialog { requestAiSuggestion(row) }
            return
        }
        val current = songForAi(row)
        val sentFields = listOf(
            "Título: ${current.title}",
            "Artista: ${current.artistName}",
            "Álbum: ${current.albumName}",
            row.currentFields[FieldKey.GENRE]?.takeIf(String::isNotBlank)?.let { "Género: $it" },
            current.year.takeIf { it > 0 }?.let { "Año: $it" }
        ).filterNotNull().joinToString("\n")
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.tag_automation_ai_title)
            .setMessage(getString(R.string.dj_session_enrich_cloud_consent) + "\n\n$sentFields")
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(android.R.string.ok) { _, _ -> suggestWithAi(row, current) }
            .show()
            .colorButtons()
    }

    private fun songForAi(row: AutomationRow): Song {
        val current = row.song
        fun value(key: FieldKey, fallback: String): String =
            row.currentFields[key]?.takeIf(String::isNotBlank) ?: fallback
        return Song(
            id = current.id,
            title = value(FieldKey.TITLE, current.title),
            trackNumber = current.trackNumber,
            year = row.currentFields[FieldKey.YEAR]?.toIntOrNull() ?: current.year,
            duration = current.duration,
            data = current.data,
            dateModified = current.dateModified,
            albumId = current.albumId,
            albumName = value(FieldKey.ALBUM, current.albumName),
            artistId = current.artistId,
            artistName = value(FieldKey.ARTIST, current.artistName),
            composer = row.currentFields[FieldKey.COMPOSER] ?: current.composer,
            albumArtist = row.currentFields[FieldKey.ALBUM_ARTIST] ?: current.albumArtist
        )
    }

    private fun showNvidiaKeyDialog(onSaved: () -> Unit) {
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

    private fun suggestWithAi(row: AutomationRow, song: Song) {
        val progress = MaterialAlertDialogBuilder(this)
            .setTitle(R.string.tag_automation_ai_title)
            .setMessage(R.string.tag_automation_ai_working)
            .setCancelable(false)
            .show()
            .colorButtons()
        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                nvidiaAiAssistant.suggest(song, row.currentFields[FieldKey.GENRE])
            }
            progress.dismiss()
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
            val proposal = TagAutomationPlanner.aiProposal(
                songId = row.song.id,
                path = row.song.data,
                songTitle = row.song.title,
                songArtist = row.song.artistName,
                currentFields = row.currentFields,
                suggestion = suggestion
            )
            if (proposal == null) {
                showToast(R.string.batch_tag_no_changes_detected, Toast.LENGTH_SHORT)
            } else {
                confirmProposal(proposal)
            }
        }
    }

    /** A2/C6 — Score combinado de un candidato frente a la canción y sus hermanos de carpeta. */
    private fun confidenceReport(
        song: Song,
        track: IdentifiedTrack,
        siblings: List<SiblingInfo>
    ): ConfidenceReport = MatchConfidence.score(
        MatchSignalsFactory.build(
            local = LocalTrackInfo(
                path = song.data,
                title = song.title,
                artist = song.artistName,
                album = song.albumName,
                durationSeconds = (song.duration / 1000L).toInt().takeIf { it > 0 }
            ),
            fingerprintScore = track.score.takeIf { track.source != "NVIDIA AI" },
            candidateTitle = track.title,
            candidateArtist = track.artist,
            candidateAlbum = track.album,
            candidateDurationSeconds = track.durationSeconds.takeIf { it > 0 },
            siblings = siblings,
            hasCover = track.coverUrl != null
        )
    )

    private fun proposalPreview(proposal: TagAutomationProposal): String {
        val row = rows.firstOrNull { it.song.id == proposal.songId }
        val changes = proposal.fields.map { (field, value) ->
            val previous = row?.currentFields?.get(field).orEmpty()
            val shownPrevious = previous.ifEmpty { getString(R.string.batch_tag_empty_value) }
            val shownValue = value.ifEmpty { getString(R.string.batch_tag_empty_value) }
            "${field.name}: $shownPrevious → $shownValue"
        }
        val score = confidenceReports[proposal.songId]
            ?.let { " · " + getString(R.string.tag_confidence_preview_score, it.score) }
            .orEmpty()
        return proposal.songTitle + score + "\n    " + changes.joinToString("\n    ")
    }

    private fun confirmProposal(proposal: TagAutomationProposal) {
        val row = rows.firstOrNull { it.song.id == proposal.songId }
        val artistMismatch = row != null && hasHighConfidenceArtistMismatch(
            row.song.title,
            row.song.artistName,
            proposal.track
        )
        val warning = if (artistMismatch && row != null) {
            "\n\n" + getString(
                R.string.identify_artist_mismatch,
                row.song.artistName,
                proposal.track.artist.orEmpty(),
                proposal.track.score.toInt()
            )
        } else {
            ""
        }
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.tag_automation_apply)
            .setMessage(
                getString(R.string.tag_automation_confirm_one, proposal.songTitle) + "\n" +
                    candidateLabel(proposal.track) + "\n" + proposalPreview(proposal) + warning
            )
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(
                if (artistMismatch) R.string.tag_automation_apply_reviewed else R.string.tag_automation_apply
            ) { _, _ ->
                applyProposals(listOf(proposal))
            }
            .show()
            .colorButtons()
    }

    private fun applyProposals(proposals: List<TagAutomationProposal>) {
        if (proposals.isEmpty()) return
        lifecycleScope.launch {
            val previous = withContext(Dispatchers.IO) { snapshotStore.latest() }
            val snapshots = withContext(Dispatchers.IO) {
                val captured = mutableListOf<TagSnapshot>()
                for (proposal in proposals) {
                    val snapshot = TagSnapshotCapture.capture(File(proposal.path))
                        ?: return@withContext null
                    captured += snapshot
                }
                captured
            }
            if (snapshots == null) {
                showToast(R.string.tag_automation_backup_error, Toast.LENGTH_LONG)
                return@launch
            }
            previousUndoSnapshots = previous
            val saved = withContext(Dispatchers.IO) { snapshotStore.save(snapshots) }
            if (!saved) {
                showToast(R.string.tag_automation_backup_error, Toast.LENGTH_LONG)
                return@launch
            }
            if (VersionUtils.hasR()) {
                prepareSafApply(proposals)
            } else {
                applyDirect(proposals)
            }
        }
    }

    private suspend fun applyDirect(proposals: List<TagAutomationProposal>) {
        val result = withContext(Dispatchers.IO) {
            val successful = mutableListOf<TagAutomationProposal>()
            val failed = mutableListOf<TagAutomationProposal>()
            for (proposal in proposals) {
                if (isVault(proposal.path)) {
                    failed += proposal
                    continue
                }
                val cover = proposal.track.coverUrl?.let { coverArtService.downloadImage(it) }
                val info = AudioTagInfo(
                    filePaths = listOf(proposal.path),
                    fieldKeyValueMap = proposal.fields,
                    artworkInfo = null,
                    artworkBytes = cover?.bytes?.let(::listOf),
                    artworkMimeTypes = cover?.mimeType?.let(::listOf).orEmpty(),
                    artworkReplace = cover != null
                )
                if (TagWriter.writeTagsToFiles(this@TagAutomationActivity, info)) {
                    successful += proposal
                } else {
                    failed += proposal
                }
            }
            successful to failed
        }
        finishApplied(result.first, result.second)
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private fun prepareSafApply(proposals: List<TagAutomationProposal>) {
        lifecycleScope.launch {
            val pairs = withContext(Dispatchers.IO) {
                val prepared = mutableListOf<Pair<Uri, File>>()
                for (proposal in proposals) {
                    val uri = MusicUtil.getSongFileUri(proposal.songId)
                    val cover = proposal.track.coverUrl?.let { coverArtService.downloadImage(it) }
                    val info = AudioTagInfo(
                        filePaths = listOf(proposal.path),
                        fieldKeyValueMap = proposal.fields,
                        artworkInfo = null,
                        fileUris = listOf(uri),
                        artworkBytes = cover?.bytes?.let(::listOf),
                        artworkMimeTypes = cover?.mimeType?.let(::listOf).orEmpty(),
                        artworkReplace = cover != null
                    )
                    val files = TagWriter.writeTagsToFilesR(this@TagAutomationActivity, info)
                    val cache = files.firstOrNull() ?: continue
                    prepared += uri to cache
                }
                prepared
            }
            if (pairs.size != proposals.size) {
                pairs.forEach { it.second.delete() }
                restorePreviousUndo()
                showToast(R.string.could_not_write_tags_to_file, Toast.LENGTH_LONG)
                return@launch
            }
            pendingSafPairs = pairs
            pendingSafProposals = proposals
            val request = MediaStore.createWriteRequest(
                contentResolver,
                pairs.map { it.first }
            )
            safLauncher.launch(IntentSenderRequest.Builder(request).build())
        }
    }

    private fun handleSafResult(resultCode: Int) {
        val pairs = pendingSafPairs
        val proposals = pendingSafProposals
        pendingSafPairs = emptyList()
        pendingSafProposals = emptyList()
        if (resultCode != Activity.RESULT_OK) {
            pairs.forEach { it.second.delete() }
            lifecycleScope.launch {
                restorePreviousUndo()
                withContext(Dispatchers.Main) {
                    showToast(R.string.tag_automation_saf_cancelled, Toast.LENGTH_LONG)
                }
            }
            return
        }
        var copiedAll = true
        for ((uri, file) in pairs) {
            val copied = try {
                contentResolver.openOutputStream(uri, "w")?.use { output ->
                    file.inputStream().use { input -> input.copyTo(output) }
                    true
                } ?: false
            } catch (e: Exception) {
                false
            }
            copiedAll = copiedAll && copied
            file.delete()
        }
        if (!copiedAll) {
            showToast(R.string.could_not_write_tags_to_file, Toast.LENGTH_LONG)
            return
        }
        lifecycleScope.launch {
            TagWriter.scan(this@TagAutomationActivity, proposals.map { it.path })
            finishApplied(proposals, emptyList())
        }
    }

    private suspend fun finishApplied(
        successful: List<TagAutomationProposal>,
        failed: List<TagAutomationProposal>
    ) {
        if (successful.isNotEmpty()) {
            withContext(Dispatchers.IO) {
                successful.forEach { pendingTags.remove(it.songId) }
            }
        }
        val successfulIds = successful.map { it.songId }.toSet()
        withContext(Dispatchers.Main) {
            rows = rows.filterNot { it.song.id in successfulIds }
            if (currentRowIndex >= rows.size) currentRowIndex = 0
            adapter.submit(rows)
            updateCurrentRow()
            binding.tvStatus.text = getString(
                R.string.tag_automation_applied,
                successful.size,
                failed.size
            )
            updateUndoButton()
            showToast(
                getString(R.string.tag_automation_applied, successful.size, failed.size),
                Toast.LENGTH_LONG
            )
        }
    }

    private suspend fun restorePreviousUndo() {
        withContext(Dispatchers.IO) {
            if (previousUndoSnapshots.isEmpty()) {
                snapshotStore.clear()
            } else {
                snapshotStore.save(previousUndoSnapshots)
            }
        }
        previousUndoSnapshots = emptyList()
        withContext(Dispatchers.Main) { updateUndoButton() }
    }

    private fun showPendingQueue() {
        lifecycleScope.launch {
            // C5: la cola muestra candidatos; la escritura automática es opt-in y aparte.
            val items = withContext(Dispatchers.IO) { pendingTags.snapshot() }
            if (items.isEmpty()) {
                showToast(R.string.tag_automation_pending_empty, Toast.LENGTH_SHORT)
                return@launch
            }
            MaterialAlertDialogBuilder(this@TagAutomationActivity)
                .setTitle(R.string.tag_automation_pending)
                .setItems(items.map { "${it.title} — ${it.artist}" }.toTypedArray()) { _, index ->
                    val item = items[index]
                    if (isVault(item.path)) {
                        showToast(R.string.tag_editor_vault_blocked, Toast.LENGTH_LONG)
                        return@setItems
                    }
                    startActivity(
                        Intent(this@TagAutomationActivity, SongTagEditorActivity::class.java)
                            .putExtra(AbsTagEditorActivity.EXTRA_ID, item.songId)
                    )
                }
                .setNegativeButton(R.string.action_cancel, null)
                .show()
                .colorButtons()
        }
    }

    private fun confirmUndo() {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.tag_automation_undo)
            .setMessage(R.string.tag_automation_undo_confirm)
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(R.string.batch_tag_undo_apply) { _, _ ->
                lifecycleScope.launch {
                    val reverted = withContext(Dispatchers.IO) {
                        tagBackupRepository.reloadUndoState()
                        tagBackupRepository.undoLastRestore(this@TagAutomationActivity)
                    }
                    withContext(Dispatchers.Main) {
                        if (reverted > 0) {
                            showToast(getString(R.string.tag_automation_undone, reverted), Toast.LENGTH_LONG)
                        } else {
                            showToast(R.string.tag_automation_undo_nothing, Toast.LENGTH_SHORT)
                        }
                        updateUndoButton()
                    }
                }
            }
            .show()
            .colorButtons()
    }

    private fun updateUndoButton() {
        lifecycleScope.launch {
            val count = withContext(Dispatchers.IO) { snapshotStore.count() }
            binding.btnUndo.isEnabled = count > 0
        }
    }

    private fun setScanning(value: Boolean) {
        binding.progress.visibility = if (value) View.VISIBLE else View.GONE
        binding.scanEq.visibility = if (value) View.VISIBLE else View.GONE
        binding.scanEq.setActive(value)
        // Mientras escanea, un esqueleto "respira" donde aparecerán los resultados.
        if (value) {
            binding.scanSkeleton.alpha = 1f
            binding.scanSkeleton.visibility = View.VISIBLE
        } else if (binding.scanSkeleton.visibility == View.VISIBLE) {
            binding.scanSkeleton.springAnimate(Ui2Spring.DEFAULT_EFFECTS) {
                alpha(0f)
                withEndAction { binding.scanSkeleton.visibility = View.GONE }
            }
        }
        binding.btnAutomatic.isEnabled = !value
        binding.btnSemiAutomatic.isEnabled = !value
        binding.btnCancel.isEnabled = value
    }

    private fun readThreshold(): Float? {
        val value = binding.etThreshold.text.toString().toFloatOrNull()
        if (value == null || value !in 0f..100f) {
            showToast(R.string.tag_automation_invalid_threshold, Toast.LENGTH_SHORT)
            return null
        }
        return value
    }

    private fun candidateLabel(track: IdentifiedTrack): String {
        if (track.source == "NVIDIA AI") {
            return getString(
                R.string.tag_automation_candidate_ai,
                track.title ?: "?",
                track.artist ?: "?"
            )
        }
        val details = listOfNotNull(
            track.album?.takeIf(String::isNotBlank),
            track.genre?.takeIf(String::isNotBlank),
            track.year?.takeIf { it > 0 }?.toString()
        ).joinToString(" · ")
        return getString(
            R.string.tag_automation_candidate,
            track.score.toInt(),
            track.title ?: "?",
            track.artist ?: "?"
        ) + if (details.isBlank()) "" else "\n$details"
    }

    private fun matchesAutomationFilter(
        song: Song,
        filter: Int,
        includeTagged: Boolean
    ): Boolean = when (filter) {
        1 -> !hasCover(song)
        2 -> isMissingMetadata(song)
        else -> includeTagged || isMissingMetadata(song)
    }

    private fun hasCover(song: Song): Boolean = try {
        AudioFileIO.read(File(song.data)).tag?.firstArtwork != null
    } catch (e: Exception) {
        false
    }

    private fun isMissingMetadata(song: Song): Boolean {
        fun incomplete(value: String) = value.isBlank() ||
            value.trim().equals("unknown", ignoreCase = true) ||
            value.trim().equals("<unknown>", ignoreCase = true)
        return incomplete(song.title) || incomplete(song.artistName) || incomplete(song.albumName)
    }

    private fun isVault(song: Song): Boolean = song.isVaultContent() || isVault(song.data)

    private fun isVault(path: String): Boolean =
        VaultCryptoStore.isVaultPath(applicationContext, path)

    override fun onDestroy() {
        scanJob?.cancel()
        pendingSafPairs.forEach { it.second.delete() }
        super.onDestroy()
    }

    private inner class AutomationAdapter : RecyclerView.Adapter<AutomationAdapter.ViewHolder>() {
        private val items = mutableListOf<AutomationRow>()
        private val animateIds = HashSet<Long>()
        var onChoose: ((AutomationRow) -> Unit)? = null
        var onAi: ((AutomationRow) -> Unit)? = null

        fun submit(newItems: List<AutomationRow>) {
            items.clear()
            items.addAll(newItems)
            animateIds.clear()
            animateIds.addAll(newItems.map { it.song.id })
            notifyDataSetChanged()
        }

        override fun getItemCount(): Int = items.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder =
            ViewHolder(
                LayoutInflater.from(parent.context).inflate(
                    R.layout.item_tag_automation,
                    parent,
                    false
                )
            )

        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            val row = items[position]
            holder.title.text = row.song.title
            val best = row.candidates.firstOrNull()
            holder.detail.text = if (best != null) {
                getString(
                    R.string.tag_automation_row_detail,
                    candidateLabel(best),
                    row.error.orEmpty()
                )
            } else {
                getString(R.string.tag_automation_no_candidates)
            }
            holder.btnChoose.visibility = if (semiMode && row.candidates.isNotEmpty()) {
                View.VISIBLE
            } else {
                View.GONE
            }
            bindRowStatus(holder, row, best)
            holder.btnChoose.setOnClickListener { onChoose?.invoke(row) }
            holder.btnAi.visibility = View.VISIBLE
            holder.btnAi.setOnClickListener { onAi?.invoke(row) }
            holder.btnChoose.installPressSpring()
            holder.btnAi.installPressSpring()
            if (animateIds.remove(row.song.id) && holder.itemView.context.motionEnabled()) {
                val v = holder.itemView
                v.alpha = 0f
                v.translationY = 18f * v.resources.displayMetrics.density
                v.springAnimate(Ui2Spring.DEFAULT_SPATIAL, position.coerceAtMost(10) * 34L) {
                    alpha(1f); translationY(0f)
                }
            }
        }

        /** Chip de estado con la confianza del mejor candidato y carril de color semántico. */
        private fun bindRowStatus(holder: ViewHolder, row: AutomationRow, best: IdentifiedTrack?) {
            val p = uiPalette()
            holder.itemView.applyTileSurface(18)
            val pct = best?.let { (if (it.score <= 1f) it.score * 100f else it.score).toInt().coerceIn(0, 100) }
            val (text, tone) = when {
                row.error != null && best == null -> getString(R.string.ui2_tag_row_error) to UiTones.ERROR
                best == null -> getString(R.string.ui2_tag_row_none) to p.textSecondary
                pct != null && pct >= 85 -> getString(R.string.ui2_tag_row_strong, pct, row.candidates.size) to UiTones.OK
                pct != null && pct >= 60 -> getString(R.string.ui2_tag_row_review, pct, row.candidates.size) to UiTones.WARN
                else -> getString(R.string.ui2_tag_row_weak, pct ?: 0, row.candidates.size) to UiTones.ERROR
            }
            holder.status.text = text
            holder.status.applyStatusChip(tone)
            holder.btnChoose.iconTint = ColorStateList.valueOf(p.accent)
            holder.btnAi.iconTint = ColorStateList.valueOf(p.textSecondary)
            holder.itemView.contentDescription = "${row.song.title}. ${holder.detail.text}. $text"
        }

        inner class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
            val status: TextView = view.findViewById(R.id.rowStatus)
            val title: TextView = view.findViewById(R.id.title)
            val detail: TextView = view.findViewById(R.id.detail)
            val btnChoose: MaterialButton = view.findViewById(R.id.btnChoose)
            val btnAi: MaterialButton = view.findViewById(R.id.btnAi)
        }
    }

    companion object {
        const val EXTRA_START_MODE = "start_automation_mode"
        private const val MAX_SCAN_SONGS = 100
    }
}

private data class AutomationRow(
    val song: Song,
    val currentFields: Map<FieldKey, String>,
    val candidates: List<IdentifiedTrack>,
    val error: String?
)
