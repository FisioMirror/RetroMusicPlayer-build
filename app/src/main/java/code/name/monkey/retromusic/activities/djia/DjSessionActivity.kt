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
import code.name.monkey.retromusic.databinding.ActivityDjSessionBinding
import code.name.monkey.retromusic.helper.MusicPlayerRemote
import code.name.monkey.retromusic.model.Song
import code.name.monkey.retromusic.repository.SongRepository
import code.name.monkey.retromusic.service.djia.DjIaEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.android.ext.android.inject

/**
 * DJ-B1/B2/B5 — UI global para Smart Mixes y controles en vivo.
 *
 * Usa el motor determinista sin red ni LLM y las candidatas reales de la biblioteca.
 * Las reglas siempre mantienen anti-fatiga; el usuario puede elegir mood y duración.
 */
class DjSessionActivity : AppCompatActivity() {

    private lateinit var binding: ActivityDjSessionBinding
    private val songRepository by inject<SongRepository>()
    private val adapter = DjSessionAdapter()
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
            val candidates = withContext(Dispatchers.IO) { songRepository.songs() }
            val result = DjIaEngine.buildMix(candidates, currentRules)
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
