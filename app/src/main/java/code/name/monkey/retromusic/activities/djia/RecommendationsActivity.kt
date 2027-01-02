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
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.button.MaterialButton
import code.name.monkey.retromusic.R
import code.name.monkey.retromusic.activities.tageditor.AbsTagEditorActivity
import code.name.monkey.retromusic.activities.tageditor.SongTagEditorActivity
import code.name.monkey.retromusic.databinding.ActivityRecommendationsBinding
import code.name.monkey.retromusic.extensions.DjPalette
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
class RecommendationsActivity : AppCompatActivity() {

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
        load()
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
        if (item.itemId == android.R.id.home) {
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
        val hasSeed: Boolean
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
        return RecommendationResult(recommendations, songsById, hasSeed = true)
    }

    private fun render(result: RecommendationResult) {
        binding.progress.visibility = View.GONE

        val displayable = result.recommendations.mapNotNull { rec ->
            result.songsById[rec.songId]?.let { song -> Pair(rec, song) }
        }

        if (displayable.isEmpty()) {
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
            binding.empty.visibility = View.GONE
            binding.recycler.visibility = View.VISIBLE
            binding.btnPlayAll.visibility = View.VISIBLE
            binding.recTopScore.setScore(displayable.maxOf { it.first.score }, animate = true)
            showCount(displayable.size)
            adapter.submit(displayable)
        }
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
        fun newIntent(context: Context): Intent =
            Intent(context, RecommendationsActivity::class.java)
    }

    /** Fila: recomendación + canción resuelta. */
    private class RecommendationsAdapter : RecyclerView.Adapter<RecommendationsAdapter.ViewHolder>() {

        private val items = mutableListOf<Pair<RecommendationEngine.Recommendation, Song>>()
        private val animatePositions = HashSet<Int>()
        var onPlay: ((Song) -> Unit)? = null
        var onEdit: ((Song) -> Unit)? = null

        fun submit(newItems: List<Pair<RecommendationEngine.Recommendation, Song>>) {
            items.clear()
            items.addAll(newItems)
            animatePositions.clear()
            animatePositions.addAll(newItems.indices)
            notifyDataSetChanged()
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
