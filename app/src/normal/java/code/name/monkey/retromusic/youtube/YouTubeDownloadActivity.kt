/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.youtube

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityEvent
import android.view.inputmethod.EditorInfo
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ImageView
import android.widget.ListView
import android.widget.Spinner
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.bumptech.glide.Glide
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import code.name.monkey.retromusic.R
import code.name.monkey.retromusic.extensions.applyDjOutlined
import code.name.monkey.retromusic.extensions.applyDjPrimary
import code.name.monkey.retromusic.extensions.applyDjTonal
import code.name.monkey.retromusic.extensions.applyFieldStyle
import code.name.monkey.retromusic.extensions.applyHeroSurface
import code.name.monkey.retromusic.extensions.applyIconBadge
import code.name.monkey.retromusic.extensions.applyInsetPanel
import code.name.monkey.retromusic.extensions.blendToward
import code.name.monkey.retromusic.extensions.dpToPx
import code.name.monkey.retromusic.extensions.fadeSlideIn
import code.name.monkey.retromusic.extensions.installPressSpring
import code.name.monkey.retromusic.extensions.roundedBg
import code.name.monkey.retromusic.extensions.uiPalette
import code.name.monkey.retromusic.extensions.withAlphaF
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Pantalla de búsqueda y descarga de música desde YouTube (N2/N4/Y1).
 *
 * Flujo:
 * 1. El usuario escribe una búsqueda (ej. "Queen Bohemian Rhapsody") o pega/comparte un
 *    enlace de YouTube (`watch?v=`, `youtu.be`, `/shorts/`, `music.youtube.com`).
 * 2. Se muestran resultados con título, artista y duración (buscador NewPipe real).
 * 3. El usuario elige calidad (default = preferencia guardada) y descarga.
 * 4. El servicio encola el pedido, reintenta fallos transitorios y avisa por notificación.
 *
 * Requiere opt-in (`youtube_download_enabled`, default OFF).
 */
class YouTubeDownloadActivity : AppCompatActivity() {

    private lateinit var searchInput: EditText
    private lateinit var searchButton: Button
    private lateinit var resultsList: ListView
    private lateinit var qualitySpinner: Spinner
    private lateinit var downloadButton: Button
    private lateinit var statusText: TextView
    private lateinit var selectAllButton: Button
    private lateinit var clearSelectionButton: Button
    private lateinit var batchButton: Button
    private lateinit var guideButton: Button
    private lateinit var folderButton: Button

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val searchProvider: YouTubeSearchProvider = NewPipeSearchProvider()

    private var searchJob: Job? = null
    private var lastResults: List<YouTubeSearchResult> = emptyList()
    private val selectedVideoIds = mutableSetOf<String>()
    private var pendingEnqueueAction: (() -> Unit)? = null

    private val folderPickerLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri == null) {
            pendingEnqueueAction = null
            setStatus(getString(R.string.yt_folder_cancelled), announce = true)
            return@registerForActivityResult
        }
        val permissionGranted = runCatching {
            contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
        }.isSuccess
        if (!permissionGranted) {
            pendingEnqueueAction = null
            setStatus(getString(R.string.yt_folder_permission_error), announce = true)
            return@registerForActivityResult
        }
        YouTubeDownloadPrefs.setDownloadFolder(this, uri)
        updateFolderButton()
        pendingEnqueueAction?.invoke()
        pendingEnqueueAction = null
    }

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { _ ->
        // La descarga sigue aunque el usuario niegue la notificación; sólo no se verá el aviso.
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_youtube_download)
        setupUiPolish()

        searchInput = findViewById(R.id.yt_search_input)
        searchButton = findViewById(R.id.yt_search_button)
        resultsList = findViewById(R.id.yt_results_list)
        qualitySpinner = findViewById(R.id.yt_quality_spinner)
        downloadButton = findViewById(R.id.yt_download_button)
        statusText = findViewById(R.id.yt_status_text)
        selectAllButton = findViewById(R.id.yt_select_all_button)
        clearSelectionButton = findViewById(R.id.yt_clear_selection_button)
        batchButton = findViewById(R.id.yt_batch_button)
        guideButton = findViewById(R.id.yt_guide_button)
        folderButton = findViewById(R.id.yt_folder_button)
        folderButton.setOnClickListener { folderPickerLauncher.launch(null) }
        updateFolderButton()
        guideButton.setOnClickListener {
            startActivity(Intent(this, PlaylistTransferGuideActivity::class.java))
        }
        resultsList.choiceMode = ListView.CHOICE_MODE_NONE
        resultsList.setOnItemClickListener { _, _, position, _ ->
            lastResults.getOrNull(position)?.let { toggleSelection(it.videoId) }
        }

        selectAllButton.setOnClickListener { setAllSelected(true) }
        clearSelectionButton.setOnClickListener { setAllSelected(false) }
        batchButton.setOnClickListener { showBatchDialog() }

        setupQualitySpinner()

        if (!YouTubeDownloadPrefs.isEnabled(this)) {
            applyDisabledState()
            return
        }

        setStatus(getString(R.string.yt_status_engine_ready, YouTubeExtractorInfo.label()))

        searchInput.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                submitInput(searchInput.text?.toString().orEmpty())
                true
            } else {
                false
            }
        }
        searchButton.setOnClickListener {
            submitInput(searchInput.text?.toString().orEmpty())
        }
        downloadButton.setOnClickListener {
            onDownloadClicked()
        }

        // Compartir desde la app de YouTube o pegar un enlace en el campo también funciona.
        if (savedInstanceState == null) {
            handleIncomingIntent(intent)
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    // ------------------------------------------------------------ UI helpers

    /** Pase UI/UX 2: hero tonal, campos y botones con el acento de Retro, entrada escalonada. */
    private fun setupUiPolish() {
        val toolbar = findViewById<MaterialToolbar>(R.id.yt_toolbar)
        setSupportActionBar(toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        toolbar.setNavigationOnClickListener { onBackPressedDispatcher.onBackPressed() }

        val hero = findViewById<View>(R.id.yt_hero)
        hero.applyHeroSurface(24, strong = false)
        findViewById<ImageView>(R.id.yt_hero_icon).applyIconBadge(0.16f, 12)
        findViewById<View>(R.id.yt_status_card).applyInsetPanel(16)
        findViewById<Spinner>(R.id.yt_quality_spinner).applyFieldStyle()

        findViewById<MaterialButton>(R.id.yt_search_button).apply {
            applyDjPrimary()
            installPressSpring()
        }
        findViewById<MaterialButton>(R.id.yt_select_all_button).apply {
            applyDjTonal(0.10f)
            installPressSpring()
        }
        findViewById<MaterialButton>(R.id.yt_clear_selection_button).apply {
            applyDjOutlined()
            installPressSpring()
        }
        findViewById<MaterialButton>(R.id.yt_guide_button).apply {
            applyDjOutlined()
            installPressSpring()
        }
        findViewById<MaterialButton>(R.id.yt_batch_button).apply {
            applyDjTonal(0.10f)
            installPressSpring()
        }
        findViewById<MaterialButton>(R.id.yt_folder_button).apply {
            applyDjTonal(0.10f)
            installPressSpring()
        }
        findViewById<MaterialButton>(R.id.yt_download_button).apply {
            applyDjPrimary()
            installPressSpring()
        }
        hero.fadeSlideIn(0L, 12f, 300L)
    }

    private fun setupQualitySpinner() {
        val qualities = AudioQuality.values()
        val labels = qualities.map { quality ->
            when (quality) {
                AudioQuality.BEST -> getString(R.string.yt_quality_best)
                AudioQuality.HIGH -> getString(R.string.yt_quality_high)
                AudioQuality.MEDIUM -> getString(R.string.yt_quality_medium)
                AudioQuality.LOW -> getString(R.string.yt_quality_low)
                AudioQuality.OPUS -> getString(R.string.yt_quality_opus)
            }
        }
        qualitySpinner.adapter = ArrayAdapter(
            this,
            R.layout.item_ui2_spinner_selected,
            labels
        ).also {
            it.setDropDownViewResource(R.layout.item_ui2_spinner_dropdown)
        }
        val defaultQuality = YouTubeDownloadPrefs.youtubeDownloadQuality
        qualitySpinner.setSelection(qualities.indexOf(defaultQuality).coerceAtLeast(0), false)
    }

    private fun applyDisabledState() {
        setStatus(getString(R.string.yt_error_disabled), announce = true)
        searchInput.isEnabled = false
        searchButton.isEnabled = false
        downloadButton.isEnabled = false
        qualitySpinner.isEnabled = false
        resultsList.isEnabled = false
        selectAllButton.isEnabled = false
        clearSelectionButton.isEnabled = false
        batchButton.isEnabled = false
        guideButton.isEnabled = false
        folderButton.isEnabled = false
        // Los tintes planos del pase no traen estado deshabilitado: atenuamos el bloque completo.
        listOf(
            searchButton,
            downloadButton,
            selectAllButton,
            clearSelectionButton,
            batchButton,
            guideButton,
            folderButton
        ).forEach { it.alpha = 0.45f }
    }

    private fun updateFolderButton() {
        val label = if (YouTubeDownloadPrefs.hasCustomFolder) {
            R.string.yt_folder_change
        } else {
            R.string.yt_choose_folder
        }
        folderButton.setText(label)
        folderButton.contentDescription = getString(label)
    }

    private fun setStatus(message: String, announce: Boolean = false) {
        statusText.text = message
        if (announce) {
            statusText.sendAccessibilityEvent(AccessibilityEvent.TYPE_ANNOUNCEMENT)
        }
    }

    private fun showError(message: String) {
        lastResults = emptyList()
        selectedVideoIds.clear()
        resultsList.adapter = null
        setStatus(message, announce = true)
    }

    private fun showResults(
        results: List<YouTubeSearchResult>,
        checkedIndex: Int,
        selectAll: Boolean = false
    ) {
        lastResults = results
        selectedVideoIds.clear()
        if (checkedIndex in results.indices) {
            selectedVideoIds += results[checkedIndex].videoId
        }
        if (selectAll) selectedVideoIds += results.map { it.videoId }
        resultsList.adapter = YouTubeResultAdapter(results)
    }

    private fun setAllSelected(selected: Boolean) {
        selectedVideoIds.clear()
        if (selected) selectedVideoIds += lastResults.map { it.videoId }
        (resultsList.adapter as? YouTubeResultAdapter)?.notifyDataSetChanged()
    }

    private fun toggleSelection(videoId: String) {
        if (!selectedVideoIds.add(videoId)) selectedVideoIds.remove(videoId)
        (resultsList.adapter as? YouTubeResultAdapter)?.notifyDataSetChanged()
    }

    private fun selectedResults(): List<YouTubeSearchResult> =
        lastResults.filter { it.videoId in selectedVideoIds }

    private fun handleIncomingIntent(intent: Intent?) {
        val isShare = intent?.action == Intent.ACTION_SEND
        val shared = when {
            isShare && intent.type?.startsWith("text/") == true ->
                intent.getStringExtra(Intent.EXTRA_TEXT)
            !isShare -> intent?.getStringExtra(EXTRA_SOURCE_TEXT)
            else -> null
        }?.trim().orEmpty()
        if (shared.isEmpty()) return
        searchInput.setText(shared)
        when (val input = YouTubeInputParser.parse(shared)) {
            is YouTubeInput.Video -> if (isShare) {
                enqueueVideo(input.videoId, null, null)
            } else {
                setStatus(getString(R.string.yt_status_input_loaded), true)
            }
            is YouTubeInput.Playlist -> submitInput(shared)
            is YouTubeInput.InvalidUrl -> setStatus(getString(R.string.yt_error_invalid_url), true)
            is YouTubeInput.Query -> if (isShare) {
                submitInput(shared)
            } else {
                setStatus(getString(R.string.yt_status_input_loaded), true)
            }
        }
    }

    // --------------------------------------------------------------- acciones

    private fun submitInput(raw: String) {
        if (!YouTubeDownloadPrefs.isEnabled(this)) {
            applyDisabledState()
            return
        }
        if (raw.isBlank()) {
            setStatus(getString(R.string.yt_status_select), announce = true)
            return
        }
        searchJob?.cancel()
        searchJob = scope.launch {
            try {
                when (val input = YouTubeInputParser.parse(raw)) {
                    is YouTubeInput.InvalidUrl -> showError(getString(R.string.yt_error_invalid_url))
                    is YouTubeInput.Video -> resolveAndShow(input.videoId)
                    is YouTubeInput.Playlist -> resolvePlaylist(input.playlistId)
                    is YouTubeInput.Query -> runSearch(input.query)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                showError(getString(R.string.yt_error_search_failed))
            }
        }
    }

    private suspend fun runSearch(query: String) {
        setStatus(getString(R.string.yt_status_searching), announce = true)
        val results = searchProvider.search(query, 20)
        showResults(results, checkedIndex = -1)
        if (results.isEmpty()) {
            setStatus(getString(R.string.yt_status_select), announce = true)
        } else {
            setStatus(getString(R.string.yt_status_results, results.size), announce = true)
        }
    }

    private suspend fun resolveAndShow(videoId: String) {
        setStatus(getString(R.string.yt_status_resolving), announce = true)
        val result = searchProvider.resolveVideo(videoId)
        if (result == null) {
            showError(getString(R.string.yt_error_extraction))
            return
        }
        showResults(listOf(result), checkedIndex = 0)
        setStatus(
            getString(R.string.yt_status_resolved, result.title.ifBlank { videoId }),
            announce = true
        )
    }

    private suspend fun resolvePlaylist(playlistId: String) {
        setStatus(getString(R.string.yt_status_resolving), announce = true)
        val result = searchProvider.resolvePlaylist(YouTubeInputParser.playlistUrl(playlistId))
        if (result == null || result.items.isEmpty()) {
            showError(getString(R.string.yt_error_playlist_failed))
            return
        }
        val selectAll = result.items.size <= MAX_BATCH_RESOLUTIONS
        showResults(result.items, checkedIndex = -1, selectAll = selectAll)
        setStatus(
            getString(
                if (selectAll) R.string.yt_status_playlist_resolved
                else R.string.yt_status_playlist_large,
                result.title,
                result.items.size
            ),
            announce = true
        )
    }

    private fun onDownloadClicked() {
        if (!YouTubeDownloadPrefs.isEnabled(this)) {
            applyDisabledState()
            return
        }
        val selected = selectedResults()
        if (selected.isNotEmpty()) {
            enqueueVideos(selected)
            return
        }
        val raw = searchInput.text?.toString().orEmpty()
        when (val input = YouTubeInputParser.parse(raw)) {
            is YouTubeInput.Video -> enqueueVideo(input.videoId, null, null)
            is YouTubeInput.Playlist -> submitInput(raw)
            is YouTubeInput.InvalidUrl -> {
                if (raw.isBlank()) {
                    setStatus(getString(R.string.yt_status_select), announce = true)
                } else {
                    setStatus(getString(R.string.yt_error_invalid_url), announce = true)
                }
            }
            // Escribió una búsqueda sin elegir resultado: buscamos para que pueda seleccionar.
            is YouTubeInput.Query -> submitInput(raw)
        }
    }

    private fun ensureDestination(action: () -> Unit) {
        if (!YouTubeDownloadPrefs.youtubeDownloadFolder.isNullOrBlank()) {
            action()
            return
        }
        pendingEnqueueAction = action
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.yt_folder_dialog_title)
            .setMessage(R.string.yt_folder_dialog_message)
            .setPositiveButton(R.string.yt_choose_folder) { _, _ ->
                folderPickerLauncher.launch(null)
            }
            .setNegativeButton(R.string.yt_use_default_folder) { _, _ ->
                YouTubeDownloadPrefs.useMediaStore(this)
                updateFolderButton()
                pendingEnqueueAction?.invoke()
                pendingEnqueueAction = null
            }
            .setOnCancelListener { pendingEnqueueAction = null }
            .show()
    }

    private fun enqueueVideo(videoId: String, title: String?, artist: String?) {
        ensureDestination { enqueueVideoNow(videoId, title, artist) }
    }

    private fun enqueueVideoNow(videoId: String, title: String?, artist: String?) {
        if (!YouTubeDownloadPrefs.isEnabled(this)) {
            applyDisabledState()
            return
        }
        requestNotificationPermissionIfNeeded()
        val qualities = AudioQuality.values()
        val quality = qualities.getOrElse(qualitySpinner.selectedItemPosition) {
            YouTubeDownloadPrefs.youtubeDownloadQuality
        }
        val intent = Intent(this, YouTubeDownloadService::class.java).apply {
            action = YouTubeDownloadService.ACTION_ENQUEUE
            putExtra(YouTubeDownloadService.EXTRA_URL, YouTubeInputParser.watchUrl(videoId))
            putExtra(YouTubeDownloadService.EXTRA_QUALITY, quality.name)
            if (!title.isNullOrBlank()) {
                putExtra(YouTubeDownloadService.EXTRA_TITLE, title)
            }
            if (!artist.isNullOrBlank()) {
                putExtra(YouTubeDownloadService.EXTRA_ARTIST, artist)
            }
        }
        ContextCompat.startForegroundService(this, intent)
        val label = title?.takeIf { it.isNotBlank() } ?: getString(R.string.yt_unknown_title)
        setStatus(getString(R.string.yt_status_enqueued, label), announce = true)
    }

    private fun enqueueVideos(videos: List<YouTubeSearchResult>) {
        if (videos.isEmpty()) {
            setStatus(getString(R.string.yt_batch_no_videos), announce = true)
            return
        }
        ensureDestination { enqueueVideosNow(videos) }
    }

    private fun enqueueVideosNow(videos: List<YouTubeSearchResult>) {
        if (!YouTubeDownloadPrefs.isEnabled(this)) {
            applyDisabledState()
            return
        }
        requestNotificationPermissionIfNeeded()
        val qualities = AudioQuality.values()
        val quality = qualities.getOrElse(qualitySpinner.selectedItemPosition) {
            YouTubeDownloadPrefs.youtubeDownloadQuality
        }
        val intent = Intent(this, YouTubeDownloadService::class.java).apply {
            action = YouTubeDownloadService.ACTION_ENQUEUE
            putExtra(
                YouTubeDownloadService.EXTRA_URLS,
                videos.map { YouTubeInputParser.watchUrl(it.videoId) }.toTypedArray()
            )
            putExtra(YouTubeDownloadService.EXTRA_TITLES, videos.map { it.title }.toTypedArray())
            putExtra(YouTubeDownloadService.EXTRA_ARTISTS, videos.map { it.artist }.toTypedArray())
            putExtra(
                YouTubeDownloadService.EXTRA_THUMBNAILS,
                videos.map { it.thumbnailUrl.orEmpty() }.toTypedArray()
            )
            putExtra(YouTubeDownloadService.EXTRA_QUALITY, quality.name)
        }
        ContextCompat.startForegroundService(this, intent)
        setStatus(getString(R.string.yt_status_batch_enqueued, videos.size), announce = true)
    }

    private fun showBatchDialog() {
        val input = EditText(this).apply {
            hint = getString(R.string.yt_batch_hint)
            minLines = 5
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
        }
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.yt_batch_dialog_title)
            .setView(input)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.yt_import_batch) { _, _ ->
                importBatch(input.text?.toString().orEmpty())
            }
            .show()
    }

    private fun importBatch(raw: String) {
        val result = YouTubeBatchParser.parse(raw)
        if (result.items.isEmpty()) {
            setStatus(getString(R.string.yt_batch_no_videos), announce = true)
            return
        }
        if (result.errors.isNotEmpty()) {
            setStatus(getString(R.string.yt_batch_errors, result.errors.size), announce = true)
            return
        }
        val queryCount = result.items.count { it.videoId == null }
        if (queryCount > MAX_BATCH_RESOLUTIONS) {
            setStatus(
                getString(R.string.yt_batch_too_many, MAX_BATCH_RESOLUTIONS),
                announce = true
            )
            return
        }
        searchJob?.cancel()
        searchJob = scope.launch {
            setStatus(getString(R.string.yt_batch_resolving, result.items.size), announce = true)
            val videos = mutableListOf<YouTubeSearchResult>()
            var unresolved = 0
            for (item in result.items) {
                val directId = item.videoId
                if (directId != null) {
                    videos += YouTubeSearchResult(
                        videoId = directId,
                        title = item.title ?: directId,
                        artist = item.artist.orEmpty(),
                        durationMs = 0,
                        thumbnailUrl = null,
                        viewCount = null
                    )
                    continue
                }
                try {
                    val match = searchProvider.search(item.query.orEmpty(), 1).firstOrNull()
                    if (match == null) unresolved++ else videos += match
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    unresolved++
                }
            }
            val uniqueVideos = videos.distinctBy { it.videoId }
            if (uniqueVideos.isEmpty()) {
                showError(getString(R.string.yt_batch_no_videos))
                return@launch
            }
            val selectAll = uniqueVideos.size <= MAX_BATCH_RESOLUTIONS
            showResults(uniqueVideos, checkedIndex = -1, selectAll = selectAll)
            if (unresolved > 0) {
                setStatus(
                    getString(R.string.yt_batch_partial, uniqueVideos.size, unresolved),
                    announce = true
                )
            } else {
                setStatus(
                    getString(R.string.yt_status_results, uniqueVideos.size),
                    announce = true
                )
            }
        }
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val granted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) return
        try {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } catch (_: Exception) {
            // Si no se puede pedir el permiso, la descarga igual continúa.
        }
    }

    private inner class YouTubeResultAdapter(
        results: List<YouTubeSearchResult>
    ) : ArrayAdapter<YouTubeSearchResult>(
        this@YouTubeDownloadActivity,
        R.layout.item_youtube_result,
        results
    ) {
        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val view = convertView
                ?: LayoutInflater.from(context).inflate(R.layout.item_youtube_result, parent, false)
            val result = getItem(position) ?: return view
            val p = uiPalette()
            val isSelected = result.videoId in selectedVideoIds
            val thumbnail = view.findViewById<ImageView>(R.id.yt_thumbnail)
            val title = view.findViewById<TextView>(R.id.yt_title)
            val subtitle = view.findViewById<TextView>(R.id.yt_subtitle)
            val selected = view.findViewById<CheckBox>(R.id.yt_selected)
            (view as? MaterialCardView)?.apply {
                radius = dpToPx(20).toFloat()
                strokeWidth = dpToPx(1)
                strokeColor = if (isSelected) p.accent.withAlphaF(0.55f) else p.hairline
                setCardBackgroundColor(
                    p.surface.blendToward(p.accent, if (isSelected) 0.10f else 0.03f)
                )
                cardElevation = 0f
            }
            thumbnail.background = this@YouTubeDownloadActivity.roundedBg(
                p.tint,
                dpToPx(14).toFloat()
            )
            thumbnail.clipToOutline = true
            selected.buttonTintList = ColorStateList(
                arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                intArrayOf(p.accent, p.textSecondary.withAlphaF(0.70f))
            )
            Glide.with(this@YouTubeDownloadActivity)
                .load(result.thumbnailUrl)
                .placeholder(R.drawable.default_album_art)
                .error(R.drawable.default_album_art)
                .into(thumbnail)
            title.text = result.title
            val durationSeconds = (result.durationMs / 1000).coerceAtLeast(0)
            val artist = result.artist.ifBlank { "YouTube" }
            subtitle.text = buildString {
                append(artist)
                append(" · ")
                append(durationSeconds)
                append(" s")
                result.viewCount?.let { views ->
                    append(" · ")
                    append(this@YouTubeDownloadActivity.getString(R.string.yt_result_views, views))
                }
            }
            selected.isChecked = isSelected
            return view
        }
    }

    companion object {
        const val EXTRA_SOURCE_TEXT = "code.name.monkey.retromusic.youtube.extra.SOURCE_TEXT"
        private const val MAX_BATCH_RESOLUTIONS = 50

        fun start(context: Context) {
            context.startActivity(intent(context))
        }

        fun intent(context: Context): Intent =
            Intent(context, YouTubeDownloadActivity::class.java)
    }
}
