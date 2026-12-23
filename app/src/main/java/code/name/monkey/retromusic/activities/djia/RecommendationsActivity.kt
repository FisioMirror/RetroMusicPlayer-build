/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.activities.djia

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.button.MaterialButton
import code.name.monkey.retromusic.R
import code.name.monkey.retromusic.databinding.ActivityRecommendationsBinding
import code.name.monkey.retromusic.db.DjAudioFeaturesDao
import code.name.monkey.retromusic.db.DjAudioFeaturesEntity
import code.name.monkey.retromusic.helper.MusicPlayerRemote
import code.name.monkey.retromusic.model.Song
import code.name.monkey.retromusic.repository.SongRepository
import code.name.monkey.retromusic.repository.StatsRepository
import code.name.monkey.retromusic.service.djia.RecommendationEngine
import code.name.monkey.retromusic.service.djia.RecommendationEngine.RecCandidate
import code.name.monkey.retromusic.service.djia.RecommendationEngine.RecOptions
import code.name.monkey.retromusic.service.djia.TasteProfile
import code.name.monkey.retromusic.service.djia.TrackSimilarity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.android.ext.android.inject
import java.util.TimeZone
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

/**
 * DJ-B3 — Pantalla de recomendaciones dedicadas (offline, sin red).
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
    private val adapter = RecommendationsAdapter()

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
            MusicPlayerRemote.openQueue(listOf(song), 0, true)
        }

        binding.btnPlayAll.setOnClickListener {
            val songs = adapter.recommendedSongs()
            if (songs.isEmpty()) return@setOnClickListener
            MusicPlayerRemote.openQueue(songs, 0, true)
        }

        load()
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean =
        if (item.itemId == android.R.id.home) {
            finish()
            true
        } else {
            super.onOptionsItemSelected(item)
        }

    private fun load() {
        binding.progress.visibility = View.VISIBLE
        binding.btnPlayAll.visibility = View.GONE
        binding.recycler.visibility = View.GONE
        binding.empty.visibility = View.GONE
        lifecycleScope.launch(Dispatchers.Main) {
            try {
                val result = withContext(Dispatchers.IO) { buildRecommendations() }
                withContext(Dispatchers.Main) { render(result) }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    binding.progress.visibility = View.GONE
                    binding.empty.visibility = View.VISIBLE
                    binding.emptyText.text = getString(R.string.dj_rec_error)
                    Toast.makeText(this@RecommendationsActivity, R.string.dj_rec_error, Toast.LENGTH_LONG).show()
                }
            }
        }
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

        val songs = songRepository.songs()
        val songsById = songs.associateBy { it.id }

        val features = audioFeaturesDao.getAll()
        val profilesBySongId = features.associate { entity ->
            entity.songId to profileOf(entity, songsById[entity.songId])
        }

        val events = statsRepository.getEvents(sevenDaysAgo, now, includeVault = false)
        val recentlyPlayedSongIds = events.map { it.songId }.toSet()

        // ── Semilla: canción sonando, o gusto del usuario, o nada ──────────────────
        val current = MusicPlayerRemote.currentSong
        val seedProfile: TrackSimilarity.Profile?
        var seedSong: Song? = null
        if (current.id > 0L) {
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
            avoidRecentlyPlayed = true,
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
            adapter.submit(emptyList())
        } else {
            binding.empty.visibility = View.GONE
            binding.recycler.visibility = View.VISIBLE
            binding.btnPlayAll.visibility = View.VISIBLE
            adapter.submit(displayable)
        }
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

    companion object {
        fun newIntent(context: Context): Intent =
            Intent(context, RecommendationsActivity::class.java)
    }

    /** Fila: recomendación + canción resuelta. */
    private class RecommendationsAdapter : RecyclerView.Adapter<RecommendationsAdapter.ViewHolder>() {

        private val items = mutableListOf<Pair<RecommendationEngine.Recommendation, Song>>()
        var onPlay: ((Song) -> Unit)? = null

        fun submit(newItems: List<Pair<RecommendationEngine.Recommendation, Song>>) {
            items.clear()
            items.addAll(newItems)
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
            holder.detail.text = context.getString(
                R.string.dj_rec_score_reason,
                (rec.score * 100).roundToInt(),
                rec.reason
            )
            holder.btnPlay.setOnClickListener { onPlay?.invoke(song) }
        }

        class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
            val title: TextView = view.findViewById(R.id.title)
            val artist: TextView = view.findViewById(R.id.artist)
            val detail: TextView = view.findViewById(R.id.detail)
            val btnPlay: MaterialButton = view.findViewById(R.id.btnPlay)
        }
    }
}
