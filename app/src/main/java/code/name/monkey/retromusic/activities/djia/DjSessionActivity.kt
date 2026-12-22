/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.activities.djia

import android.os.Bundle
import android.view.LayoutInflater
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.RecyclerView
import code.name.monkey.retromusic.R
import code.name.monkey.retromusic.db.DjAudioFeaturesDao
import code.name.monkey.retromusic.db.DjAudioFeaturesEntity
import code.name.monkey.retromusic.databinding.ActivityDjSessionBinding
import code.name.monkey.retromusic.helper.MusicPlayerRemote
import code.name.monkey.retromusic.model.Song
import code.name.monkey.retromusic.repository.SongRepository
import code.name.monkey.retromusic.service.djia.AudioTagFeatureParser
import code.name.monkey.retromusic.service.djia.DjIaEngine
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

/**
 * DJ-B1/B2/B5 — UI global para Smart Mixes y controles en vivo.
 *
 * Usa el motor determinista sin red ni LLM y las candidatas reales de la biblioteca.
 * Las reglas siempre mantienen anti-fatiga; el usuario puede elegir mood y duración.
 */
class DjSessionActivity : AppCompatActivity() {

    private lateinit var binding: ActivityDjSessionBinding
    private val songRepository by inject<SongRepository>()
    private val audioFeaturesDao by inject<DjAudioFeaturesDao>()
    private val adapter = DjSessionAdapter()
    private var librarySongs: List<Song> = emptyList()
    private var featureScanJob: Job? = null
    private var audioFeatures = emptyMap<Long, DjIaEngine.MixAudioFeatures>()
    private var currentRules = DjIaEngine.MixRules(
        targetMood = DjIaEngine.Mood.ENERGETIC,
        targetEnergy = 0.85f,
        maxMinutes = 45
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityDjSessionBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        binding.toolbar.setNavigationOnClickListener { finish() }
        binding.listSongs.adapter = adapter
        binding.btnAnalyzeTags.setOnClickListener {
            if (featureScanJob?.isActive == true) {
                featureScanJob?.cancel()
                binding.tvAnalysisStatus.text = getString(R.string.identify_cancelled)
            } else {
                analyzeAudioTags()
            }
        }

        binding.chipModes.setOnCheckedStateChangeListener { _, checkedIds ->
            if (checkedIds.isEmpty()) return@setOnCheckedStateChangeListener
            when (checkedIds.first()) {
                R.id.chipEnergy -> setRules(DjIaEngine.Mood.ENERGETIC, 0.85f)
                R.id.chipCalm -> setRules(DjIaEngine.Mood.CALM, 0.25f)
                R.id.chipHappy -> setRules(DjIaEngine.Mood.HAPPY, 0.65f)
                R.id.chipRomantic -> setRules(DjIaEngine.Mood.ROMANTIC, 0.65f)
                R.id.chipAggressive -> setRules(DjIaEngine.Mood.AGGRESSIVE, 0.9f)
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
            currentRules = DjIaEngine.applyLiveCommand(currentRules, "siguiente bloque")
            rebuild()
        }
        binding.btnPlay.setOnClickListener {
            val songs = adapter.itemsSnapshot()
            if (songs.isEmpty()) return@setOnClickListener
            MusicPlayerRemote.openQueue(songs, 0, true)
        }
        rebuild()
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

    private fun rebuild() {
        lifecycleScope.launch(Dispatchers.Main) {
            val (candidates, features) = withContext(Dispatchers.IO) {
                if (librarySongs.isEmpty()) librarySongs = songRepository.songs()
                if (audioFeatures.isEmpty()) {
                    audioFeatures = audioFeaturesDao.getAll().associate { it.toMixAudioFeatures() }
                }
                librarySongs to audioFeatures
            }
            val result = DjIaEngine.buildMix(
                candidates,
                currentRules,
                featuresBySongId = features
            )
            adapter.submit(result.songs)
            binding.tvSession.text = if (result.songs.isEmpty()) {
                getString(R.string.dj_session_no_songs)
            } else {
                getString(
                    R.string.dj_session_result,
                    result.title,
                    result.songs.size,
                    result.totalMinutes
                )
            }
            binding.btnPlay.isEnabled = result.songs.isNotEmpty()
        }
    }

    private fun analyzeAudioTags() {
        featureScanJob = lifecycleScope.launch {
            binding.btnAnalyzeTags.text = getString(R.string.dj_session_cancel_analysis)
            try {
                val songs = withContext(Dispatchers.IO) {
                    if (librarySongs.isEmpty()) librarySongs = songRepository.songs()
                    librarySongs
                }
                val result = withContext(Dispatchers.IO) {
                    val pending = mutableListOf<DjAudioFeaturesEntity>()
                    for ((index, song) in songs.withIndex()) {
                        currentCoroutineContext().ensureActive()
                        try {
                            val tag = AudioFileIO.read(File(song.data)).tagOrCreateDefault
                            val parsed = AudioTagFeatureParser.parse(
                                bpmValue = tag.getFirst(FieldKey.BPM),
                                keyValue = firstAvailableTag(tag, "INITIALKEY", "INITIAL_KEY", "KEY"),
                                trackGain = firstAvailableTag(tag, "REPLAYGAIN_TRACK_GAIN"),
                                r128TrackGain = firstAvailableTag(tag, "R128_TRACK_GAIN"),
                                genreValue = tag.getFirst(FieldKey.GENRE),
                                title = song.title
                            )
                            val hasAudioTags = parsed.bpm > 0 ||
                                parsed.key.isNotBlank() ||
                                parsed.loudness != -999f ||
                                parsed.genre.isNotBlank()
                            pending += DjAudioFeaturesEntity(
                                songId = song.id,
                                bpm = parsed.bpm,
                                key = parsed.key,
                                loudness = parsed.loudness,
                                energy = parsed.energy,
                                mood = parsed.mood,
                                genre = parsed.genre,
                                source = if (hasAudioTags) "tags" else "heuristic",
                                analyzedAt = System.currentTimeMillis()
                            )
                        } catch (e: Exception) {
                            android.util.Log.w(TAG, "Could not analyze audio tags for song ${song.id}", e)
                        }
                        if (pending.size >= BATCH_SIZE || index == songs.lastIndex) {
                            if (pending.isNotEmpty()) {
                                audioFeaturesDao.upsertAll(pending)
                                pending.clear()
                            }
                        }
                        if ((index + 1) % BATCH_SIZE == 0 || index == songs.lastIndex) {
                            withContext(Dispatchers.Main) {
                                binding.tvAnalysisStatus.text = getString(
                                    R.string.dj_session_analysis_progress,
                                    index + 1,
                                    songs.size
                                )
                            }
                        }
                    }
                    audioFeaturesDao.getAll()
                }
                audioFeatures = result.associate { it.toMixAudioFeatures() }
                val scannedSongIds = songs.mapTo(mutableSetOf()) { it.id }
                val taggedCount = result.count { it.songId in scannedSongIds && it.source == "tags" }
                binding.tvAnalysisStatus.text = if (taggedCount > 0) {
                    getString(R.string.dj_session_analysis_done, taggedCount)
                } else {
                    getString(R.string.dj_session_analysis_none)
                }
                rebuild()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.e(TAG, "Could not analyze library audio tags", e)
                binding.tvAnalysisStatus.text = getString(R.string.dj_session_analysis_failed)
            } finally {
                binding.btnAnalyzeTags.text = getString(R.string.dj_session_analyze_tags)
                featureScanJob = null
            }
        }
    }

    private fun DjAudioFeaturesEntity.toMixAudioFeatures() =
        songId to DjIaEngine.MixAudioFeatures(
            bpm = bpm,
            energy = energy,
            mood = mood,
            genre = genre
        )

    private fun firstAvailableTag(tag: org.jaudiotagger.tag.Tag, vararg identifiers: String): String? =
        identifiers.firstNotNullOfOrNull { identifier ->
            runCatching { tag.getFirst(identifier) }.getOrNull()?.takeIf(String::isNotBlank)
        }

    private companion object {
        const val BATCH_SIZE = 50
        const val TAG = "DjSessionActivity"
    }
}

private class DjSessionAdapter :
    RecyclerView.Adapter<DjSessionAdapter.ViewHolder>() {

    private val items = mutableListOf<Song>()

    fun submit(newItems: List<Song>) {
        items.clear()
        items.addAll(newItems)
        notifyDataSetChanged()
    }

    fun itemsSnapshot(): List<Song> = items.toList()

    override fun getItemCount(): Int = items.size

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder =
        ViewHolder(
            LayoutInflater.from(parent.context).inflate(
                android.R.layout.simple_list_item_2,
                parent,
                false
            )
        )

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val song = items[position]
        holder.title.text = song.title
        holder.detail.text = "${song.artistName} · ${song.albumName}"
    }

    private class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val title: TextView = view.findViewById(android.R.id.text1)
        val detail: TextView = view.findViewById(android.R.id.text2)
    }
}
