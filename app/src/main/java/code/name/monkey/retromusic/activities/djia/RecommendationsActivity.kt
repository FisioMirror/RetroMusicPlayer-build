/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.activities.djia

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.Menu
import android.view.MenuItem
import android.view.HapticFeedbackConstants
import android.widget.PopupMenu
import androidx.recyclerview.widget.ItemTouchHelper
import com.google.android.material.snackbar.Snackbar
import code.name.monkey.retromusic.extensions.applyDjChips
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import code.name.monkey.retromusic.activities.base.AbsThemeActivity
import code.name.monkey.retromusic.extensions.djLinkToScroll
import code.name.monkey.retromusic.extensions.djScreenEnter
import code.name.monkey.retromusic.extensions.djScreenExit
import code.name.monkey.retromusic.extensions.djSkeletonPulse
import code.name.monkey.retromusic.extensions.djStopSkeleton
import code.name.monkey.retromusic.extensions.DjMotionTokens
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.button.MaterialButton
import code.name.monkey.retromusic.R
import code.name.monkey.retromusic.activities.tageditor.AbsTagEditorActivity
import code.name.monkey.retromusic.activities.tageditor.SongTagEditorActivity
import code.name.monkey.retromusic.databinding.ActivityRecommendationsBinding
import code.name.monkey.retromusic.extensions.DjPalette
import code.name.monkey.retromusic.extensions.motionEnabled
import code.name.monkey.retromusic.extensions.dpToPx
import code.name.monkey.retromusic.extensions.roundedBg
import android.widget.LinearLayout
import code.name.monkey.retromusic.extensions.applyDjCardSurface
import code.name.monkey.retromusic.extensions.applyDjHeroSurface
import code.name.monkey.retromusic.extensions.applyDjOutlined
import code.name.monkey.retromusic.extensions.applyDjPrimary
import code.name.monkey.retromusic.extensions.applyDjTonal
import code.name.monkey.retromusic.extensions.djCrossfadeText
import code.name.monkey.retromusic.extensions.fadeSlideIn
import code.name.monkey.retromusic.extensions.installPressSpring
import code.name.monkey.retromusic.extensions.popIn
import code.name.monkey.retromusic.views.ScoreRingView
import code.name.monkey.retromusic.db.DjAudioFeaturesDao
import code.name.monkey.retromusic.db.DjAudioFeaturesEntity
import code.name.monkey.retromusic.glide.RetroGlideExtension
import code.name.monkey.retromusic.glide.RetroGlideExtension.songCoverOptions
import code.name.monkey.retromusic.helper.MusicPlayerRemote
import code.name.monkey.retromusic.model.Song
import code.name.monkey.retromusic.network.CoverArtService
import code.name.monkey.retromusic.network.OnlineTrackCandidate
import code.name.monkey.retromusic.repository.AppActivityKind
import code.name.monkey.retromusic.repository.AppActivityRepository
import code.name.monkey.retromusic.repository.PendingTagItem
import code.name.monkey.retromusic.repository.PendingTagQueueRepository
import code.name.monkey.retromusic.repository.SongRepository
import code.name.monkey.retromusic.repository.StatsRepository
import code.name.monkey.retromusic.service.djia.OnlineRecommendation
import code.name.monkey.retromusic.service.djia.RecommendationDownloadContract
import code.name.monkey.retromusic.service.djia.OnlineRecommendationPlanner
import code.name.monkey.retromusic.service.djia.RecommendationEngine
import code.name.monkey.retromusic.service.djia.RecommendationEngine.RecCandidate
import code.name.monkey.retromusic.service.djia.RecommendationEngine.RecOptions
import code.name.monkey.retromusic.service.djia.TasteProfile
import code.name.monkey.retromusic.service.djia.TrackSimilarity
import code.name.monkey.retromusic.service.tasks.TaskCenter
import code.name.monkey.retromusic.service.tasks.TaskHandle
import code.name.monkey.retromusic.service.tasks.TaskKind
import code.name.monkey.retromusic.service.tasks.TaskNotificationManager
import code.name.monkey.retromusic.service.tasks.TaskResultRecorder
import code.name.monkey.retromusic.service.tagflow.PreviewPlayer
import code.name.monkey.retromusic.service.tagflow.normalizePreviewUrl
import code.name.monkey.retromusic.service.vault.isVaultContent
import code.name.monkey.retromusic.util.PreferenceUtil
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.bumptech.glide.Glide
import org.koin.android.ext.android.inject
import java.util.TimeZone
import java.util.concurrent.TimeUnit

/**
 * DJ-B3 — Recomendaciones locales y candidatos online con previews de 30 segundos.
 *
 * Muestra canciones parecidas a la que suena (o al gusto del usuario) con puntuación y
 * motivo. **No reproduce nada automáticamente:** el usuario elige qué tocar con el botón
 * de cada fila o con "Reproducir todas".
 */
class RecommendationsActivity : AbsThemeActivity() {

    private lateinit var binding: ActivityRecommendationsBinding
    private val songRepository by inject<SongRepository>()
    private val audioFeaturesDao by inject<DjAudioFeaturesDao>()
    private val statsRepository by inject<StatsRepository>()
    private val pendingTags by inject<PendingTagQueueRepository>()
    private val coverArtService by inject<CoverArtService>()
    private val taskCenter by inject<TaskCenter>()
    private val appActivityRepository by inject<AppActivityRepository>()
    private val taskNotifications by lazy { TaskNotificationManager(this) }
    private val taskResultRecorder by lazy { TaskResultRecorder(appActivityRepository) }
    private var recommendationHandle: TaskHandle? = null
    private var reloadLocalAfterTask = false
    private val adapter = RecommendationsAdapter()
    private val onlineAdapter = OnlineRecommendationsAdapter()
    private var editingSong: Song? = null

    // ── Pase 3 (Lovable-UI-DJ): filtros, gestos, ocultas ─────────────────────────
    private enum class RecFilter { ALL, TOP, NEW_ARTISTS, SAME_VIBE }
    private val hiddenStore by lazy { RecHiddenStore(this) }
    private var lastResult: RecommendationResult? = null
    /** Lista maestra visible (ya sin ocultas); el filtro se aplica encima. */
    private val allRecs = mutableListOf<Pair<RecommendationEngine.Recommendation, Song>>()
    private var filter = RecFilter.ALL
    private val hintPrefs by lazy { getSharedPreferences("dj_rec_ui", MODE_PRIVATE) }
    private val tagEditorLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        val song = editingSong
        editingSong = null
        if (song != null) {
            lifecycleScope.launch {
                withContext(Dispatchers.IO) { pendingTags.remove(song.id) }
                load()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        djScreenEnter()
        binding = ActivityRecommendationsBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        binding.toolbar.setNavigationOnClickListener { finish() }

        binding.recycler.layoutManager = LinearLayoutManager(this)
        binding.recycler.adapter = adapter
        adapter.onPlay = { song ->
            if (!song.isVaultContent(applicationContext)) {
                MusicPlayerRemote.openQueue(listOf(song), 0, true)
            }
        }
        adapter.onEdit = ::openTagEditor
        onlineAdapter.onPlay = ::playOnlinePreview
        onlineAdapter.onDownload = ::openOnlineDownload

        binding.btnOnline.setOnClickListener { loadOnlineRecommendations() }
        binding.btnCancelRecommendations.setOnClickListener { recommendationHandle?.cancel() }
        binding.btnPlayAll.setOnClickListener {
            val songs = adapter.recommendedSongs().filterNot { it.isVaultContent(applicationContext) }
            if (songs.isEmpty()) return@setOnClickListener
            MusicPlayerRemote.openQueue(songs, 0, true)
        }
        setupUiPolish()
        setupInteractions()
        load()
    }

    /**
     * Pase 3: filtros rápidos, aleatorio, deslizar (a la derecha = a continuación,
     * a la izquierda = ocultar con deshacer) y mantener presionado para más acciones.
     */
    private fun setupInteractions() {
        binding.btnShuffleRecs.applyDjTonal(0.16f)
        binding.btnShuffleRecs.installPressSpring()
        binding.btnShuffleRecs.setOnClickListener {
            val songs = adapter.recommendedSongs().filterNot { it.isVaultContent(applicationContext) }
            if (songs.isEmpty()) return@setOnClickListener
            it.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
            MusicPlayerRemote.openAndShuffleQueue(songs, true)
        }
        binding.recFilters.applyDjChips()
        binding.recFilters.setOnCheckedStateChangeListener { _, ids ->
            filter = when (ids.firstOrNull()) {
                R.id.recFilterTop -> RecFilter.TOP
                R.id.recFilterNew -> RecFilter.NEW_ARTISTS
                R.id.recFilterGenre -> RecFilter.SAME_VIBE
                else -> RecFilter.ALL
            }
            applyFilter(animate = true)
        }
        adapter.onLongPress = ::showRowMenu
        ItemTouchHelper(
            RecSwipeController(
                context = this,
                canSwipe = { binding.recycler.adapter === adapter },
                onPlayNext = { pos ->
                    val song = adapter.songAt(pos)
                    adapter.notifyItemChanged(pos)
                    if (song != null) playNext(song)
                },
                onHide = ::hideAt
            )
        ).attachToRecyclerView(binding.recycler)
    }

    private fun playNext(song: Song) {
        if (song.isVaultContent(applicationContext)) return
        if (MusicPlayerRemote.playingQueue.isEmpty()) {
            MusicPlayerRemote.openQueue(listOf(song), 0, true)
        } else {
            MusicPlayerRemote.playNext(song)
        }
        Snackbar.make(binding.root, getString(R.string.dj_ui_rec_play_next_done, song.title), Snackbar.LENGTH_SHORT)
            .show()
    }

    private fun enqueue(song: Song) {
        if (song.isVaultContent(applicationContext)) return
        MusicPlayerRemote.enqueue(song)
        Snackbar.make(binding.root, getString(R.string.dj_ui_rec_enqueued, song.title), Snackbar.LENGTH_SHORT)
            .show()
    }

    /** Oculta la sugerencia (30 días) con opción de deshacer. */
    private fun hideAt(pos: Int) {
        val item = adapter.removeAt(pos) ?: return
        val masterIndex = allRecs.indexOf(item)
        allRecs.remove(item)
        hiddenStore.hide(item.second.id)
        refreshHeroAfterChange()
        invalidateOptionsMenu()
        Snackbar.make(binding.root, getString(R.string.dj_ui_rec_hidden, item.second.title), Snackbar.LENGTH_LONG)
            .setAction(R.string.dj_ui_undo) {
                hiddenStore.unhide(item.second.id)
                allRecs.add(masterIndex.coerceIn(0, allRecs.size), item)
                adapter.insertAt(pos.coerceIn(0, adapter.itemCount), item)
                binding.recycler.scrollToPosition(pos.coerceIn(0, adapter.itemCount - 1))
                refreshHeroAfterChange()
                invalidateOptionsMenu()
            }
            .show()
    }

    private fun showRowMenu(anchor: View, pos: Int) {
        val song = adapter.songAt(pos) ?: return
        anchor.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        PopupMenu(this, anchor).apply {
            menu.add(0, 1, 0, R.string.dj_ui_rec_play_next)
            menu.add(0, 2, 1, R.string.dj_ui_rec_enqueue)
            menu.add(0, 3, 2, R.string.batch_tag_edit_tags)
            menu.add(0, 4, 3, R.string.dj_ui_rec_hide)
            setOnMenuItemClickListener {
                when (it.itemId) {
                    1 -> playNext(song)
                    2 -> enqueue(song)
                    3 -> openTagEditor(song)
                    4 -> hideAt(pos)
                }
                true
            }
        }.show()
    }

    private fun matches(f: RecFilter, pair: Pair<RecommendationEngine.Recommendation, Song>): Boolean {
        val (rec, song) = pair
        val result = lastResult
        return when (f) {
            RecFilter.ALL -> true
            RecFilter.TOP -> rec.score >= TOP_SCORE
            RecFilter.NEW_ARTISTS -> song.artistId !in result?.recentArtistIds.orEmpty()
            RecFilter.SAME_VIBE -> {
                val seed = result?.seedProfile
                val p = result?.profiles?.get(song.id)
                seed != null && p != null && (
                    (seed.mood.isNotBlank() && p.mood.equals(seed.mood, ignoreCase = true)) ||
                        (seed.genre.isNotBlank() && p.genre.equals(seed.genre, ignoreCase = true))
                    )
            }
        }
    }

    /** Contadores en los chips ("Muy afines · 7"); un filtro sin resultados se atenúa. */
    private fun updateChipCounts() {
        listOf(
            Triple(RecFilter.ALL, binding.recFilterAll, R.string.dj_ui_rec_filter_all),
            Triple(RecFilter.TOP, binding.recFilterTop, R.string.dj_ui_rec_filter_top),
            Triple(RecFilter.NEW_ARTISTS, binding.recFilterNew, R.string.dj_ui_rec_filter_new),
            Triple(RecFilter.SAME_VIBE, binding.recFilterGenre, R.string.dj_ui_rec_filter_genre)
        ).forEach { (f, chip, label) ->
            val n = allRecs.count { matches(f, it) }
            chip.text = getString(R.string.dj_ui_rec_filter_count, getString(label), n)
            chip.isEnabled = n > 0 || f == RecFilter.ALL || chip.isChecked
            chip.alpha = if (chip.isEnabled) 1f else 0.5f
        }
    }

    /** Aplica el filtro elegido a [allRecs] y actualiza hero, botones y vacío. */
    private fun applyFilter(animate: Boolean) {
        updateChipCounts()
        val shown = allRecs.filter { matches(filter, it) }
        adapter.submit(shown, animate)
        syncListChrome()
    }

    /** Hero, contador, botones y estado vacío según lo que muestra la lista. */
    private fun syncListChrome() {
        val shown = adapter.itemCount
        val empty = shown == 0
        binding.recycler.visibility = if (empty) View.GONE else View.VISIBLE
        binding.empty.visibility = if (empty) View.VISIBLE else View.GONE
        if (empty) {
            binding.emptyText.text = getString(
                if (allRecs.isEmpty()) R.string.dj_rec_empty else R.string.dj_ui_rec_filter_empty
            )
        }
        binding.btnPlayAll.visibility = if (empty) View.GONE else View.VISIBLE
        binding.btnShuffleRecs.visibility = if (shown > 1) View.VISIBLE else View.GONE
        binding.recTopScore.setScore(adapter.maxScore(), animate = true)
        showCount(shown)
    }

    /** Tras ocultar/deshacer: sin redibujar la lista (conserva la animación de la fila). */
    private fun refreshHeroAfterChange() {
        updateChipCounts()
        syncListChrome()
    }

    private fun setLocalExtrasVisible(visible: Boolean) {
        binding.recFiltersScroll.visibility = if (visible) View.VISIBLE else View.GONE
        if (!visible) {
            binding.btnShuffleRecs.visibility = View.GONE
            binding.recGestureHint.visibility = View.GONE
        } else if (!hintPrefs.getBoolean(KEY_HINT_SEEN, false) && allRecs.isNotEmpty()) {
            hintPrefs.edit().putBoolean(KEY_HINT_SEEN, true).apply()
            binding.recGestureHint.visibility = View.VISIBLE
            binding.recGestureHint.fadeSlideIn(200L, 8f)
            binding.recGestureHint.postDelayed({
                if (!isDestroyed) binding.recGestureHint.animate().alpha(0f)
                    .setDuration(DjMotionTokens.EXIT_MS)
                    .withEndAction { binding.recGestureHint.visibility = View.GONE; binding.recGestureHint.alpha = 1f }
                    .start()
            }, 6000L)
        }
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menu.add(0, MENU_RESET_HIDDEN, 0, R.string.dj_ui_rec_reset_hidden)
            .setShowAsAction(MenuItem.SHOW_AS_ACTION_NEVER)
        return super.onCreateOptionsMenu(menu)
    }

    override fun onPrepareOptionsMenu(menu: Menu): Boolean {
        val n = hiddenStore.count()
        menu.findItem(MENU_RESET_HIDDEN)?.apply {
            isVisible = n > 0
            title = getString(R.string.dj_ui_rec_reset_hidden_count, n)
        }
        return super.onPrepareOptionsMenu(menu)
    }

    /**
     * Lovable-UI-DJ: hero sólido teñido con el acento (sin degradado), anillo de mejor
     * afinidad, contador de sugerencias y botones en pastilla.
     */
    private fun setupUiPolish() {
        val accent = DjPalette.accent(this)
        binding.recHero.applyDjHeroSurface()
        binding.recOverline.setTextColor(accent)
        binding.recCount.setTextColor(accent)
        binding.btnPlayAll.applyDjPrimary()
        binding.btnOnline.applyDjOutlined()
        binding.btnCancelRecommendations.applyDjOutlined()
        binding.recTopScore.popIn(80L)
        binding.recTopScore.setScore(0f, animate = false)
        binding.btnPlayAll.fadeSlideIn(120L, 12f)
        binding.btnOnline.fadeSlideIn(160L, 12f)
        listOf(
            binding.btnPlayAll,
            binding.btnOnline,
            binding.btnCancelRecommendations
        ).forEach { it.installPressSpring() }

        // Pase 2: esqueleto en vez de spinner (como Spotify / YouTube Music) y toolbar que
        // se asienta al desplazar. El esqueleto sigue al ProgressBar que ya maneja la lógica.
        binding.toolbar.djLinkToScroll(binding.recycler, binding.toolbar.title ?: "")
        buildSkeletonRows()
        binding.progress.alpha = 0f
        binding.progress.viewTreeObserver.addOnGlobalLayoutListener {
            syncSkeleton(binding.progress.visibility == View.VISIBLE)
        }
    }

    private var skeletonShown = false

    private fun buildSkeletonRows() {
        val container = binding.recSkeleton
        if (container.childCount > 0) return
        val d = resources.displayMetrics.density
        repeat(6) { i ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL
                setPadding(0, (8 * d).toInt(), 0, (8 * d).toInt())
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
            val cover = View(this).apply {
                layoutParams = LinearLayout.LayoutParams((52 * d).toInt(), (52 * d).toInt())
            }
            val lines = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    .apply { marginStart = (14 * d).toInt() }
            }
            // Anchos variados para que no parezca una rejilla mecánica.
            val titleW = listOf(0.72f, 0.58f, 0.66f, 0.5f, 0.7f, 0.6f)[i]
            val line1 = View(this).apply {
                layoutParams = LinearLayout.LayoutParams(0, (12 * d).toInt())
            }
            val line2 = View(this).apply {
                layoutParams = LinearLayout.LayoutParams(0, (10 * d).toInt())
                    .apply { topMargin = (8 * d).toInt() }
            }
            lines.addView(line1)
            lines.addView(line2)
            lines.post {
                line1.layoutParams = line1.layoutParams.apply { width = (lines.width * titleW).toInt() }
                line2.layoutParams = line2.layoutParams.apply { width = (lines.width * (titleW - 0.2f)).toInt() }
                line1.requestLayout()
                line2.requestLayout()
            }
            val ring = View(this).apply {
                layoutParams = LinearLayout.LayoutParams((36 * d).toInt(), (36 * d).toInt())
                    .apply { marginStart = (12 * d).toInt() }
            }
            row.addView(cover)
            row.addView(lines)
            row.addView(ring)
            container.addView(row)
        }
    }

    private fun syncSkeleton(loading: Boolean) {
        if (loading == skeletonShown) return
        skeletonShown = loading
        val container = binding.recSkeleton
        val parts = mutableListOf<View>()
        for (i in 0 until container.childCount) {
            val row = container.getChildAt(i) as? LinearLayout ?: continue
            parts += row.getChildAt(0)
            (row.getChildAt(1) as? LinearLayout)?.let { l ->
                for (j in 0 until l.childCount) parts += l.getChildAt(j)
            }
            parts += row.getChildAt(2)
        }
        if (loading) {
            container.alpha = 1f
            container.visibility = View.VISIBLE
            parts.forEach { it.djSkeletonPulse() }
            // El círculo final imita el anillo de afinidad.
            for (i in 0 until container.childCount) {
                val ring = (container.getChildAt(i) as? LinearLayout)?.getChildAt(2) ?: continue
                ring.background = roundedBg(DjPalette.tint(this, 0.12f), dpToPx(18).toFloat())
            }
        } else {
            parts.forEach { it.djStopSkeleton() }
            if (motionEnabled()) {
                container.animate().alpha(0f).setDuration(DjMotionTokens.EXIT_MS)
                    .setInterpolator(DjMotionTokens.exit)
                    .withEndAction { container.visibility = View.GONE }
                    .start()
            } else {
                container.visibility = View.GONE
            }
        }
    }

    override fun finish() {
        super.finish()
        djScreenExit()
    }

    /** Contador bajo el título del hero ("12 sugerencias"); se oculta sin resultados. */
    private fun showCount(count: Int) {
        if (count <= 0) {
            binding.recCount.visibility = View.GONE
            return
        }
        binding.recCount.visibility = View.VISIBLE
        binding.recCount.djCrossfadeText(getString(R.string.dj_ui_rec_count, count))
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean =
        if (item.itemId == MENU_RESET_HIDDEN) {
            hiddenStore.clear()
            invalidateOptionsMenu()
            Snackbar.make(binding.root, R.string.dj_ui_rec_reset_hidden_done, Snackbar.LENGTH_SHORT).show()
            load()
            true
        } else if (item.itemId == android.R.id.home) {
            finish()
            true
        } else {
            super.onOptionsItemSelected(item)
        }

    private fun openTagEditor(song: Song) {
        if (song.isVaultContent(applicationContext)) {
            Toast.makeText(this, R.string.tag_editor_vault_blocked, Toast.LENGTH_LONG).show()
            return
        }
        editingSong = song
        lifecycleScope.launch(Dispatchers.IO) {
            pendingTags.enqueue(PendingTagItem.from(song, "DJ: metadatos incompletos"))
        }
        val intent = Intent(this, SongTagEditorActivity::class.java)
            .putExtra(AbsTagEditorActivity.EXTRA_ID, song.id)
        tagEditorLauncher.launch(intent)
    }

    private fun load() {
        if (recommendationHandle?.isActive == true) return
        binding.recycler.adapter = adapter
        setLocalExtrasVisible(false)
        binding.progress.visibility = View.VISIBLE
        binding.recCount.visibility = View.GONE
        binding.btnPlayAll.visibility = View.GONE
        binding.recycler.visibility = View.GONE
        binding.empty.visibility = View.GONE
        binding.btnOnline.isEnabled = false
        binding.btnCancelRecommendations.visibility = View.VISIBLE
        binding.recTopScore.setScore(0f, animate = false)
        val title = getString(R.string.dj_rec_local_title)
        val started = getString(R.string.dj_rec_local_started)
        val handle = taskCenter.start(
            kind = TaskKind.RECOMMENDATION,
            title = title,
            detail = started,
            canCancel = true,
            block = { task ->
                try {
                    task.updateProgress(0.1f, started)
                    taskNotifications.showProgress(
                        task.id, title, started, openClass = RecommendationsActivity::class.java
                    )
                    val result = withContext(Dispatchers.IO) {
                        task.updateProgress(0.35f, started)
                        buildRecommendations()
                    }
                    withContext(Dispatchers.Main) {
                        if (!isDestroyed) render(result)
                    }
                    val detail = getString(R.string.dj_rec_local_completed, result.recommendations.size)
                    task.complete(detail)
                    taskNotifications.showResult(
                        task.id, title, detail, RecommendationsActivity::class.java
                    )
                    taskResultRecorder.record(AppActivityKind.TASK_COMPLETED, title, detail)
                } catch (e: CancellationException) {
                    val detail = getString(R.string.dj_rec_local_cancelled)
                    taskNotifications.showResult(
                        task.id, title, detail, RecommendationsActivity::class.java
                    )
                    taskResultRecorder.record(AppActivityKind.TASK_CANCELLED, title, detail)
                    throw e
                } catch (e: Exception) {
                    val detail = getString(R.string.dj_rec_error)
                    task.fail(detail)
                    taskNotifications.showResult(
                        task.id, title, detail, RecommendationsActivity::class.java
                    )
                    taskResultRecorder.record(AppActivityKind.TASK_FAILED, title, detail)
                    withContext(Dispatchers.Main) {
                        if (!isDestroyed) {
                            binding.progress.visibility = View.GONE
                            binding.empty.visibility = View.VISIBLE
                            binding.emptyText.text = detail
                            Toast.makeText(this@RecommendationsActivity, detail, Toast.LENGTH_LONG).show()
                        }
                    }
                } finally {
                    withContext(Dispatchers.Main) {
                        if (!isDestroyed) {
                            recommendationHandle = null
                            binding.btnCancelRecommendations.visibility = View.GONE
                            binding.btnOnline.isEnabled = true
                            binding.progress.visibility = View.GONE
                        }
                    }
                }
            }
        )
        recommendationHandle = handle
    }

    private data class RecommendationResult(
        val recommendations: List<RecommendationEngine.Recommendation>,
        val songsById: Map<Long, Song>,
        val hasSeed: Boolean,
        val seedProfile: TrackSimilarity.Profile? = null,
        val profiles: Map<Long, TrackSimilarity.Profile> = emptyMap(),
        val recentArtistIds: Set<Long> = emptySet()
    )

    /**
     * Carga biblioteca, features y eventos recientes; arma la semilla y las recomendaciones.
     * Todo en [Dispatchers.IO]. Nunca reproduce automáticamente.
     */
    private suspend fun buildRecommendations(): RecommendationResult {
        val now = System.currentTimeMillis()
        val sevenDaysAgo = now - TimeUnit.DAYS.toMillis(7)

        val songs = songRepository.songs().filterNot { it.isVaultContent(applicationContext) }
        val songsById = songs.associateBy { it.id }

        val features = audioFeaturesDao.getAll()
        val profilesBySongId = features.associate { entity ->
            entity.songId to profileOf(entity, songsById[entity.songId])
        }

        val events = statsRepository.getEvents(sevenDaysAgo, now, includeVault = false)
        val recentlyPlayedSongIds = events.map { it.songId }.toSet()
        val recentlyPlayedArtistIds = events.mapNotNull { songsById[it.songId]?.artistId }.toSet()

        // ── Semilla: canción sonando, o gusto del usuario, o nada ──────────────────
        val current = MusicPlayerRemote.currentSong
        val seedProfile: TrackSimilarity.Profile?
        var seedSong: Song? = null
        if (current.id > 0L && !current.isVaultContent(applicationContext)) {
            seedSong = current
            seedProfile = profilesBySongId[current.id] ?: profileOfSongOnly(current)
        } else {
            val taste = TasteProfile.fromEvents(
                events, now, TimeZone.getDefault(), includeVault = false, limit = TasteProfile.DEFAULT_LIMIT
            )
            seedProfile = RecommendationEngine.tasteSeed(taste.topGenres, taste.topArtists)
        }

        if (seedProfile == null) {
            return RecommendationResult(emptyList(), songsById, hasSeed = false)
        }

        // ── Candidatas: toda la biblioteca mapeada a perfiles ──────────────────────
        val candidates = songs.map { song ->
            RecCandidate(song.id, profilesBySongId[song.id] ?: profileOfSongOnly(song))
        }

        // ── Anti-fatiga: no repetir la que suena ni lo reproducido recientemente ───
        val excludeIds = mutableSetOf<Long>()
        seedSong?.id?.let { excludeIds.add(it) }
        excludeIds.addAll(recentlyPlayedSongIds)
        excludeIds.addAll(hiddenStore.ids())

        val options = RecOptions(
            excludeSongIds = excludeIds,
            recentlyPlayedSongIds = recentlyPlayedSongIds,
            recentlyPlayedArtistIds = recentlyPlayedArtistIds,
            avoidRecentlyPlayed = true,
            artistFatigue = true,
            avoidSameArtistAsSeed = false,
            seedArtistId = -1L,
            limit = 25
        )

        val recommendations = RecommendationEngine.recommend(seedProfile, candidates, options)
        val profiles = recommendations.associate { rec ->
            rec.songId to (profilesBySongId[rec.songId]
                ?: songsById[rec.songId]?.let(::profileOfSongOnly)
                ?: TrackSimilarity.Profile())
        }
        return RecommendationResult(
            recommendations, songsById, hasSeed = true,
            seedProfile = seedProfile, profiles = profiles,
            recentArtistIds = recentlyPlayedArtistIds
        )
    }

    private fun render(result: RecommendationResult) {
        binding.progress.visibility = View.GONE
        lastResult = result
        val displayable = result.recommendations.mapNotNull { rec ->
            result.songsById[rec.songId]?.let { song -> Pair(rec, song) }
        }
        allRecs.clear()
        allRecs.addAll(displayable)

        if (displayable.isEmpty()) {
            setLocalExtrasVisible(false)
            binding.recycler.visibility = View.GONE
            binding.btnPlayAll.visibility = View.GONE
            binding.empty.visibility = View.VISIBLE
            binding.emptyText.text = if (result.hasSeed) {
                getString(R.string.dj_rec_empty)
            } else {
                getString(R.string.dj_rec_empty_seed)
            }
            binding.recTopScore.setScore(0f, animate = true)
            showCount(0)
            adapter.submit(emptyList())
        } else {
            setLocalExtrasVisible(true)
            applyFilter(animate = true)
        }
        invalidateOptionsMenu()
    }

    private fun loadOnlineRecommendations() {
        if (!binding.btnOnline.isEnabled || recommendationHandle?.isActive == true) return
        reloadLocalAfterTask = false
        val seed = MusicPlayerRemote.currentSong
        if (seed.id <= 0L || seed.title.isBlank()) {
            Toast.makeText(this, R.string.dj_rec_online_seed, Toast.LENGTH_LONG).show()
            return
        }
        if (seed.isVaultContent(applicationContext)) {
            Toast.makeText(this, R.string.dj_rec_online_vault_blocked, Toast.LENGTH_LONG).show()
            return
        }
        if (!PreferenceUtil.networkMetadataEnabled) {
            Toast.makeText(this, R.string.network_metadata_disabled, Toast.LENGTH_LONG).show()
            return
        }
        binding.recycler.adapter = onlineAdapter
        setLocalExtrasVisible(false)
        binding.progress.visibility = View.VISIBLE
        binding.recCount.visibility = View.GONE
        binding.btnPlayAll.visibility = View.GONE
        binding.recycler.visibility = View.GONE
        binding.empty.visibility = View.GONE
        binding.btnOnline.isEnabled = false
        binding.btnCancelRecommendations.visibility = View.VISIBLE
        binding.recTopScore.setScore(0f, animate = false)
        val title = getString(R.string.dj_rec_online)
        val handle = taskCenter.start(
            kind = TaskKind.RECOMMENDATION,
            title = title,
            detail = getString(R.string.dj_rec_task_started),
            canCancel = true,
            block = { task ->
                try {
                    task.updateProgress(0.1f, getString(R.string.dj_rec_task_started))
                    taskNotifications.showProgress(task.id, title, getString(R.string.dj_rec_task_started), openClass = RecommendationsActivity::class.java)
                    val candidates = withContext(Dispatchers.IO) {
                        coverArtService.searchTrackCandidates(seed.title, seed.artistName)
                    }
                    val ranked = OnlineRecommendationPlanner.rank(
                        seedTitle = seed.title,
                        seedArtist = seed.artistName,
                        seedDurationSeconds = (seed.duration / 1000L).toInt().takeIf { it > 0 },
                        candidates = candidates
                    ).filter { normalizePreviewUrl(it.candidate.previewUrl) != null }
                    withContext(Dispatchers.Main) {
                        if (isDestroyed) return@withContext
                        if (ranked.isEmpty()) {
                            showLocalFallback(R.string.dj_rec_online_empty_fallback)
                        } else {
                            binding.empty.visibility = View.GONE
                            binding.recycler.visibility = View.VISIBLE
                            binding.recTopScore.setScore(ranked.maxOf { it.score }, animate = true)
                            showCount(ranked.size)
                            onlineAdapter.submit(ranked)
                        }
                    }
                    val detail = getString(R.string.dj_rec_task_completed, ranked.size)
                    task.complete(detail)
                    taskNotifications.showResult(task.id, title, detail, RecommendationsActivity::class.java)
                    taskResultRecorder.record(AppActivityKind.TASK_COMPLETED, title, detail)
                } catch (e: CancellationException) {
                    val detail = getString(R.string.dj_rec_task_cancelled)
                    taskNotifications.showResult(task.id, title, detail, RecommendationsActivity::class.java)
                    taskResultRecorder.record(AppActivityKind.TASK_CANCELLED, title, detail)
                    throw e
                } catch (e: Exception) {
                    val detail = getString(R.string.dj_rec_task_error)
                    task.fail(detail)
                    taskNotifications.showResult(task.id, title, detail, RecommendationsActivity::class.java)
                    taskResultRecorder.record(AppActivityKind.TASK_FAILED, title, detail)
                    withContext(Dispatchers.Main) {
                        if (!isDestroyed) showLocalFallback(R.string.dj_rec_online_error_fallback)
                    }
                } finally {
                    withContext(Dispatchers.Main) {
                        if (isDestroyed) return@withContext
                        recommendationHandle = null
                        binding.btnCancelRecommendations.visibility = View.GONE
                        binding.btnOnline.isEnabled = true
                        binding.progress.visibility = View.GONE
                        if (reloadLocalAfterTask) {
                            reloadLocalAfterTask = false
                            load()
                        }
                    }
                }
            }
        )
        recommendationHandle = handle
    }

    private fun showLocalFallback(message: Int) {
        reloadLocalAfterTask = true
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
    }

    private fun playOnlinePreview(candidate: OnlineTrackCandidate) {
        val url = normalizePreviewUrl(candidate.previewUrl)
        if (url == null) {
            Toast.makeText(this, R.string.dj_rec_preview_unavailable, Toast.LENGTH_SHORT).show()
            return
        }
        PreviewPlayer.play(
            this,
            url,
            onStarted = {
                Toast.makeText(this, R.string.dj_rec_preview_playing, Toast.LENGTH_SHORT).show()
            },
            onError = { error ->
                Toast.makeText(
                    this,
                    getString(R.string.dj_rec_preview_error, error ?: "?"),
                    Toast.LENGTH_LONG
                ).show()
            }
        )
    }

    private fun openOnlineDownload(candidate: OnlineTrackCandidate) {
        val query = RecommendationDownloadContract.query(candidate.title.orEmpty(), candidate.artist.orEmpty())
        if (query.isBlank()) {
            Toast.makeText(this, R.string.dj_rec_preview_unavailable, Toast.LENGTH_SHORT).show()
            return
        }
        try {
            startActivity(
                RecommendationDownloadContract.searchIntent(this, candidate.title.orEmpty(), candidate.artist.orEmpty())
            )
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, R.string.dj_rec_download_unavailable, Toast.LENGTH_LONG).show()
        }
    }

    override fun onDestroy() {
        recommendationHandle?.cancel()
        PreviewPlayer.stop()
        super.onDestroy()
    }

    /** Mapeo idéntico al de `DjSessionActivity.playSimilarToCurrent`: Song + features → Profile. */
    private fun profileOf(entity: DjAudioFeaturesEntity, song: Song?): TrackSimilarity.Profile {
        val year = song?.year?.takeIf { it > 0 } ?: -1
        return TrackSimilarity.Profile(
            bpm = entity.bpm,
            energy = entity.energy,
            mood = entity.mood,
            genre = entity.genre,
            year = year,
            artistId = song?.artistId ?: -1L,
            albumId = song?.albumId ?: -1L
        )
    }

    private fun profileOfSongOnly(song: Song): TrackSimilarity.Profile =
        TrackSimilarity.Profile(
            bpm = -1,
            energy = -1f,
            mood = "",
            genre = "",
            year = song.year.takeIf { it > 0 } ?: -1,
            artistId = song.artistId,
            albumId = song.albumId
        )

    private class OnlineRecommendationsAdapter :
        RecyclerView.Adapter<OnlineRecommendationsAdapter.ViewHolder>() {

        private val items = mutableListOf<OnlineRecommendation>()
        private val animatePositions = HashSet<Int>()
        var onPlay: ((OnlineTrackCandidate) -> Unit)? = null
        var onDownload: ((OnlineTrackCandidate) -> Unit)? = null

        fun submit(newItems: List<OnlineRecommendation>) {
            items.clear()
            items.addAll(newItems)
            animatePositions.clear()
            animatePositions.addAll(newItems.indices)
            notifyDataSetChanged()
        }

        override fun getItemCount(): Int = items.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder =
            ViewHolder(
                android.view.LayoutInflater.from(parent.context).inflate(
                    R.layout.item_recommendation,
                    parent,
                    false
                )
            )

        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            val recommendation = items[position]
            val candidate = recommendation.candidate
            val context = holder.itemView.context
            holder.title.text = candidate.title
            holder.artist.text = candidate.artist
            holder.detail.text = "${recommendation.reason} · ${candidate.source}"
            holder.scoreRing.setScore(recommendation.score, animate = true)
            styleRecommendationRow(holder.itemView, holder.detail, holder.btnPlay, holder.btnEdit)
            Glide.with(context)
                .load(candidate.coverUrl)
                .placeholder(R.drawable.default_album_art)
                .error(R.drawable.default_album_art)
                .into(holder.cover)
            holder.btnPlay.setText(R.string.dj_rec_preview)
            holder.btnPlay.setOnClickListener { onPlay?.invoke(candidate) }
            holder.btnEdit.visibility = View.VISIBLE
            holder.btnEdit.setText(R.string.dj_rec_download)
            holder.btnEdit.setOnClickListener { onDownload?.invoke(candidate) }
            holder.btnPlay.installPressSpring()
            holder.btnEdit.installPressSpring()
            if (animatePositions.remove(position)) {
                holder.itemView.fadeSlideIn(
                    delayMs = position.coerceAtMost(8) * 40L,
                    fromDp = 14f,
                    duration = 320L
                )
            }
        }

        class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
            val cover: ImageView = view.findViewById(R.id.cover)
            val title: TextView = view.findViewById(R.id.title)
            val artist: TextView = view.findViewById(R.id.artist)
            val detail: TextView = view.findViewById(R.id.detail)
            val scoreRing: ScoreRingView = view.findViewById(R.id.scoreRing)
            val btnPlay: MaterialButton = view.findViewById(R.id.btnPlay)
            val btnEdit: MaterialButton = view.findViewById(R.id.btnEdit)
        }
    }

    companion object {
        private const val TOP_SCORE = 0.75f
        private const val KEY_HINT_SEEN = "gesture_hint_seen"
        private const val MENU_RESET_HIDDEN = 0x5201
        fun newIntent(context: Context): Intent =
            Intent(context, RecommendationsActivity::class.java)
    }

    /** Fila: recomendación + canción resuelta. */
    private class RecommendationsAdapter : RecyclerView.Adapter<RecommendationsAdapter.ViewHolder>() {

        private val items = mutableListOf<Pair<RecommendationEngine.Recommendation, Song>>()
        private val animatePositions = HashSet<Int>()
        var onPlay: ((Song) -> Unit)? = null
        var onEdit: ((Song) -> Unit)? = null
        var onLongPress: ((View, Int) -> Unit)? = null

        fun submit(
            newItems: List<Pair<RecommendationEngine.Recommendation, Song>>,
            animate: Boolean = true
        ) {
            items.clear()
            items.addAll(newItems)
            animatePositions.clear()
            if (animate) animatePositions.addAll(newItems.indices)
            notifyDataSetChanged()
        }

        fun songAt(pos: Int): Song? = items.getOrNull(pos)?.second

        fun maxScore(): Float = items.maxOfOrNull { it.first.score } ?: 0f

        fun removeAt(pos: Int): Pair<RecommendationEngine.Recommendation, Song>? {
            if (pos !in items.indices) return null
            val item = items.removeAt(pos)
            notifyItemRemoved(pos)
            return item
        }

        fun insertAt(pos: Int, item: Pair<RecommendationEngine.Recommendation, Song>) {
            val at = pos.coerceIn(0, items.size)
            items.add(at, item)
            animatePositions.add(at)
            notifyItemInserted(at)
        }

        fun recommendedSongs(): List<Song> = items.map { it.second }

        override fun getItemCount(): Int = items.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder =
            ViewHolder(
                android.view.LayoutInflater.from(parent.context).inflate(
                    R.layout.item_recommendation, parent, false
                )
            )

        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            val (rec, song) = items[position]
            val context = holder.itemView.context
            holder.title.text = song.title
            holder.artist.text = song.artistName
            holder.detail.text = rec.reason
            holder.scoreRing.setScore(rec.score, animate = true)
            styleRecommendationRow(holder.itemView, holder.detail, holder.btnPlay, holder.btnEdit)
            holder.itemView.setOnClickListener { onPlay?.invoke(song) }
            holder.itemView.setOnLongClickListener { v ->
                val pos = holder.bindingAdapterPosition
                if (pos != RecyclerView.NO_POSITION) onLongPress?.invoke(v, pos)
                true
            }
            Glide.with(context)
                .load(RetroGlideExtension.getSongModel(song))
                .songCoverOptions(song)
                .into(holder.cover)
            holder.btnPlay.setOnClickListener { onPlay?.invoke(song) }
            holder.btnEdit.setOnClickListener { onEdit?.invoke(song) }
            holder.btnPlay.installPressSpring()
            holder.btnEdit.installPressSpring()
            if (animatePositions.remove(position)) {
                holder.itemView.fadeSlideIn(
                    delayMs = position.coerceAtMost(8) * 40L,
                    fromDp = 14f,
                    duration = 320L
                )
            }
        }

        class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
            val cover: ImageView = view.findViewById(R.id.cover)
            val title: TextView = view.findViewById(R.id.title)
            val artist: TextView = view.findViewById(R.id.artist)
            val detail: TextView = view.findViewById(R.id.detail)
            val scoreRing: ScoreRingView = view.findViewById(R.id.scoreRing)
            val btnPlay: MaterialButton = view.findViewById(R.id.btnPlay)
            val btnEdit: MaterialButton = view.findViewById(R.id.btnEdit)
        }
    }
}

/** Lovable-UI-DJ: estilo común de las tarjetas de recomendación (local y online). */
private fun styleRecommendationRow(
    card: View,
    detail: TextView,
    play: MaterialButton,
    edit: MaterialButton
) {
    val context = card.context
    val accent = DjPalette.accent(context)
    (card as? com.google.android.material.card.MaterialCardView)?.applyDjCardSurface(0.04f)
    detail.setTextColor(DjPalette.onSurfaceVariant(context))
    detail.compoundDrawablesRelative.firstOrNull()?.mutate()?.setTint(accent)
    play.applyDjTonal(0.16f)
    edit.setTextColor(DjPalette.onSurfaceVariant(context))
    edit.iconTint = android.content.res.ColorStateList.valueOf(DjPalette.onSurfaceVariant(context))
}
