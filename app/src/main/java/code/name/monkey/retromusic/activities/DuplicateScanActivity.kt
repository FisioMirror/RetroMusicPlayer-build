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
package code.name.monkey.retromusic.activities

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import code.name.monkey.retromusic.R
import code.name.monkey.retromusic.databinding.ActivityDuplicateScanBinding
import code.name.monkey.retromusic.extensions.showToast
import code.name.monkey.retromusic.glide.RetroGlideExtension
import code.name.monkey.retromusic.glide.RetroGlideExtension.songCoverOptions
import code.name.monkey.retromusic.repository.DuplicateGroup
import code.name.monkey.retromusic.repository.DuplicateQualityPolicy
import code.name.monkey.retromusic.repository.DuplicateScanRepository
import code.name.monkey.retromusic.service.djia.AudioCluster
import code.name.monkey.retromusic.service.djia.AudioCluster.Cluster
import code.name.monkey.retromusic.service.djia.AudioCluster.Reason
import code.name.monkey.retromusic.service.identity.TrackIdentity
import code.name.monkey.retromusic.service.tasks.DuplicateScanTaskManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext
import com.bumptech.glide.Glide
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import org.koin.android.ext.android.inject

/**
 * C4 — Pantalla de duplicados por huella acústica.
 *
 * Escanea la biblioteca en busca de canciones que suenan igual (mismo tema aunque
 * no sean idénticas bit a bit: 320↔128 kbps, versiones en vivo, re-subidas).
 * Nunca borra ni mueve archivos (Regla 9): solo reporta grupos para que el usuario
 * decida qué hacer con ellos.
 */
class DuplicateScanActivity : AppCompatActivity() {

    private lateinit var binding: ActivityDuplicateScanBinding
    private val duplicateScanRepository by inject<DuplicateScanRepository>()
    private val duplicateScanTaskManager by inject<DuplicateScanTaskManager>()
    private val adapter = DuplicateGroupAdapter(
        onChooseReference = { group -> showReferencePicker(group) },
        onGroupAction = { group -> showGroupActions(group) }
    )
    /** Adaptador de la sección de agrupamiento por sonido (C2). */
    private val clusterAdapter = DuplicateClusterAdapter()
    /** Adaptador de la sección de agrupamiento por obra canónica (TrackIdentity). */
    private val canonicalWorksAdapter = CanonicalWorksAdapter()

    /** Coroutine propio: se cancela al salir para no seguir escaneando con la vista muerta. */
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    /** Job del escaneo en curso (para poder cancelarlo desde el botón Cancelar). */
    private var scanJob: Job? = null

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (!granted) showToast(R.string.duplicate_scan_background_permission)
        startBackgroundScan()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityDuplicateScanBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        supportActionBar?.title = getString(R.string.duplicate_scan_title)

        binding.listGroups.adapter = adapter
        binding.listAudioClusters.adapter = clusterAdapter
        binding.listCanonicalWorks.adapter = canonicalWorksAdapter

        binding.btnScan.setOnClickListener { startScan() }
        binding.btnBackgroundScan.setOnClickListener { requestBackgroundScan() }
        binding.btnCancel.setOnClickListener {
            scanJob?.cancel()
            scanJob = null
            binding.btnScan.isEnabled = true
            binding.btnCancel.isEnabled = false
            binding.tvStatus.text = getString(R.string.duplicate_cancelled)
            showToast(R.string.duplicate_cancelled, Toast.LENGTH_SHORT)
        }

        binding.btnScan.isEnabled = true
        binding.btnCancel.isEnabled = false

        // Si ya hay un escaneo previo, mostrarlo sin volver a escanear.
        scope.launch {
            val groups = duplicateScanRepository.groups()
            if (groups.isNotEmpty()) {
                adapter.submit(groups)
                binding.tvGroupsCount.text = getString(
                    R.string.duplicate_scan_done,
                    groups.size
                )
            }
        }
    }

    private fun requestBackgroundScan() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            startBackgroundScan()
        }
    }

    private fun startBackgroundScan() {
        duplicateScanTaskManager.start() ?: run {
            showToast(R.string.duplicate_scan_background_already_running)
            return
        }
        binding.tvStatus.setText(R.string.duplicate_scan_background_started)
        showToast(R.string.duplicate_scan_background_started)
    }

    private fun startScan() {
        binding.btnScan.isEnabled = false
        binding.btnCancel.isEnabled = true
        binding.tvGroupsCount.text = getString(R.string.duplicate_scan_progress, 0, 0)
        binding.tvStatus.text = ""
        adapter.submit(emptyList())

        scanJob = scope.launch {
            val result = duplicateScanRepository.scan(
                progress = { processed, total ->
                    // El callback viene desde Dispatchers.IO; la UI va al hilo principal.
                    runOnUiThread {
                        binding.tvGroupsCount.text = getString(
                            R.string.duplicate_scan_progress, processed, total
                        )
                    }
                },
                // C4: pasa el Job del escaneo para que «Cancelar» corte la cooperación
                // dentro del repositorio (entre canciones) y no solo abandone la UI.
                job = coroutineContext[Job]
            )
            // El resultado llega desde Dispatchers.IO; volvemos al hilo principal.
            binding.btnScan.isEnabled = true
            binding.btnCancel.isEnabled = false

            adapter.submit(result.groups)

            // C2 — mostrar agrupamiento por sonido de las canciones encontradas en el escaneo.
            val clusterSongs = result.groups
                .flatMap { it.allSongs.map { it.song } }
                .distinctBy { it.id }
            val clusters = duplicateScanRepository.audioClustersForSongs(clusterSongs)
            binding.tvAudioClustersTitle.text = if (clusters.isNotEmpty()) {
                getString(R.string.dj_cluster_section_title)
            } else {
                getString(R.string.dj_cluster_none)
            }
            binding.tvAudioClustersTitle.visibility = View.VISIBLE
            binding.listAudioClusters.visibility = if (clusters.isNotEmpty()) {
                View.VISIBLE
            } else {
                View.GONE
            }
            clusterAdapter.submit(clusters)

            // TrackIdentity: agrupar canciones por obra canónica (mismo artista/título normalizado)
            val allSongs = result.groups
                .flatMap { it.allSongs.map { it.song } }
                .distinctBy { it.id }
            val canonicalWorks = allSongs.groupBy {
                TrackIdentity.CanonicalWorkId.from(it.artistName, it.title, it.year)
            }
            val workList = canonicalWorks.entries.map { (workId, songs) ->
                CanonicalWorkEntry(
                    workId = workId,
                    songs = songs.sortedBy { it.title }
                )
            }.sortedByDescending { it.songs.size }
            canonicalWorksAdapter.submit(workList)
            binding.tvCanonicalWorksTitle.text = if (workList.isNotEmpty()) {
                getString(
                    R.string.duplicate_canonical_works_title,
                    workList.size,
                    workList.sumOf { it.songs.size }
                )
            } else {
                getString(R.string.duplicate_canonical_works_none)
            }
            binding.tvCanonicalWorksTitle.visibility = View.VISIBLE
            binding.listCanonicalWorks.visibility = if (workList.isNotEmpty()) {
                View.VISIBLE
            } else {
                View.GONE
            }

            if (result.cancelled) {
                binding.tvStatus.text = getString(R.string.duplicate_cancelled)
            } else if (result.groups.isEmpty()) {
                binding.tvStatus.text = getString(R.string.duplicate_scan_none)
                binding.tvGroupsCount.text = getString(R.string.duplicate_scan_done, 0)
            } else {
                binding.tvStatus.text = ""
                binding.tvGroupsCount.text = getString(
                    R.string.duplicate_scan_done,
                    result.groups.size
                )
            }
        }
    }

    private fun showReferencePicker(group: DuplicateGroup) {
        val songs = group.allSongs
        val labels = songs.map { info ->
            val bitrate = info.bitrateKbps
            val quality = if (bitrate > 0) {
                getString(R.string.duplicate_bitrate_value, bitrate)
            } else {
                getString(R.string.duplicate_bitrate_unknown)
            }
            "${info.song.title} - ${info.song.artistName} · $quality"
        }
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.duplicate_choose_reference)
            .setItems(labels.toTypedArray()) { _, which ->
                val songId = songs[which].song.id
                scope.launch {
                    val updated = withContext(Dispatchers.IO) {
                        duplicateScanRepository.selectRepresentative(group.id, songId)
                    }
                    if (updated == null) {
                        binding.tvStatus.text = getString(R.string.duplicate_reference_error)
                    } else {
                        adapter.replace(updated)
                        binding.tvStatus.text = getString(R.string.duplicate_reference_updated)
                    }
                }
            }
            .show()
    }

    /** C4: acciones de grupo — fusionar metadatos o eliminar del índice. */
    private fun showGroupActions(group: DuplicateGroup) {
        val actions = arrayOf(
            getString(R.string.duplicate_merge_metadata),
            getString(R.string.duplicate_remove_from_index)
        )
        MaterialAlertDialogBuilder(this)
            .setTitle(group.representative.song.title)
            .setItems(actions) { _, which ->
                when (which) {
                    0 -> scope.launch { mergeGroupMetadata(group) }
                    1 -> scope.launch { removeGroupFromIndex(group) }
                }
            }
            .show()
    }

    private fun mergeGroupMetadata(group: DuplicateGroup) {
        binding.tvStatus.text = getString(R.string.duplicate_merging)
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                duplicateScanRepository.mergeGroupMetadata(group.id)
            }
            binding.tvStatus.text = if (result != null) {
                getString(R.string.duplicate_merge_success)
            } else {
                getString(R.string.duplicate_merge_error)
            }
        }
    }

    private fun removeGroupFromIndex(group: DuplicateGroup) {
        val nonRepresentative = group.members.map { it.song }
        if (nonRepresentative.isEmpty()) {
            showToast(R.string.duplicate_no_duplicates_to_remove, Toast.LENGTH_SHORT)
            return
        }
        val labels = nonRepresentative.map { "• ${it.title} — ${it.artistName}" }
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.duplicate_remove_confirm_title)
            .setMessage(
                getString(
                    R.string.duplicate_remove_confirm_message,
                    nonRepresentative.size
                )
            )
            .setPositiveButton(R.string.duplicate_remove_confirm) { _, _ ->
                scope.launch {
                    binding.tvStatus.text = getString(R.string.duplicate_removing)
                    val removed = withContext(Dispatchers.IO) {
                        duplicateScanRepository.removeFromIndex(group.id, nonRepresentative.map { it.id })
                    }
                    binding.tvStatus.text = if (removed) {
                        getString(R.string.duplicate_remove_success, nonRepresentative.size)
                    } else {
                        getString(R.string.duplicate_remove_error)
                    }
                    // Re-cargar grupos
                    val groups = duplicateScanRepository.groups()
                    adapter.submit(groups)
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    override fun onDestroy() {
        super.onDestroy()
        scope.cancel()
    }

    companion object {
        fun newIntent(context: Context): Intent =
            Intent(context, DuplicateScanActivity::class.java)
    }
}

/** Adaptador de grupos de duplicados: una fila por grupo con el representante y los miembros. */
private class DuplicateGroupAdapter(
    private val onChooseReference: (DuplicateGroup) -> Unit,
    private val onGroupAction: (DuplicateGroup) -> Unit
) : RecyclerView.Adapter<DuplicateGroupAdapter.ViewHolder>() {

    private val items = mutableListOf<DuplicateGroup>()

    fun submit(newItems: List<DuplicateGroup>) {
        items.clear()
        items.addAll(newItems)
        notifyDataSetChanged()
    }

    fun replace(group: DuplicateGroup) {
        val index = items.indexOfFirst { it.id == group.id }
        if (index >= 0) {
            items[index] = group
            notifyItemChanged(index)
        }
    }

    override fun getItemCount(): Int = items.size

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_duplicate_group, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val group = items[position]
        val representative = group.representative
        val members = group.members
        holder.title.text = "${representative.song.title} - ${representative.song.artistName}"
        Glide.with(holder.itemView)
            .load(RetroGlideExtension.getSongModel(representative.song))
            .songCoverOptions(representative.song)
            .into(holder.cover)
        val bestBitrate = DuplicateQualityPolicy.bestBitrateIndex(
            group.allSongs.map { it.bitrateKbps }
        )?.let { group.allSongs[it].bitrateKbps }
        val quality = bestBitrate?.let {
            holder.itemView.context.getString(R.string.duplicate_best_bitrate, it)
        } ?: holder.itemView.context.getString(R.string.duplicate_bitrate_unknown)
        holder.detail.text = "${group.size} canciones · ${(group.score * 100).toInt()}% similitud · ${members.size} copia${if (members.size != 1) "s" else ""} · $quality"
        holder.itemView.setOnClickListener { onChooseReference(group) }
        holder.itemView.setOnLongClickListener {
            onGroupAction(group)
            true
        }
        holder.actions.setOnClickListener { onGroupAction(group) }
    }

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val cover: ImageView = view.findViewById(R.id.iv_duplicate_cover)
        val title: TextView = view.findViewById(R.id.duplicate_title)
        val detail: TextView = view.findViewById(R.id.duplicate_detail)
        val actions: MaterialButton = view.findViewById(R.id.btn_duplicate_actions)
    }
}

/** Adaptador de clusters de audio: una fila por cluster con motivo y cantidad de pistas. */
private class DuplicateClusterAdapter :
    RecyclerView.Adapter<DuplicateClusterAdapter.ViewHolder>() {

    private val items = mutableListOf<Cluster>()

    fun submit(newItems: List<Cluster>) {
        items.clear()
        items.addAll(newItems)
        notifyDataSetChanged()
    }

    override fun getItemCount(): Int = items.size

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(android.R.layout.simple_list_item_2, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val cluster = items[position]
        val context = holder.itemView.context
        holder.text1.text = reasonString(context, cluster.reason)
        holder.text2.text = "${context.getString(R.string.dj_cluster_tracks, cluster.trackIds.size)} · ${(cluster.score * 100).toInt()}% similitud"
    }

    private fun reasonString(context: android.content.Context, reason: Reason): String =
        when (reason) {
            Reason.DUPLICATE_BITRATE -> context.getString(R.string.dj_cluster_reason_duplicate_bitrate)
            Reason.VERSION_VARIANT -> context.getString(R.string.dj_cluster_reason_version_variant)
            Reason.AUDIO_SIMILAR -> context.getString(R.string.dj_cluster_reason_audio_similar)
        }

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val text1: TextView = view.findViewById(android.R.id.text1)
        val text2: TextView = view.findViewById(android.R.id.text2)
    }
}

/** Entrada de una obra canónica: trabajo + lista de canciones que le pertenecen. */
private data class CanonicalWorkEntry(
    val workId: TrackIdentity.CanonicalWorkId,
    val songs: List<code.name.monkey.retromusic.model.Song>
)

/** Adaptador de obras canónicas: una fila por obra con título normalizado y cantidad de pistas. */
private class CanonicalWorksAdapter :
    RecyclerView.Adapter<CanonicalWorksAdapter.ViewHolder>() {

    private val items = mutableListOf<CanonicalWorkEntry>()

    fun submit(newItems: List<CanonicalWorkEntry>) {
        items.clear()
        items.addAll(newItems)
        notifyDataSetChanged()
    }

    override fun getItemCount(): Int = items.size

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(android.R.layout.simple_list_item_2, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val entry = items[position]
        val context = holder.itemView.context
        holder.text1.text = entry.workId.normalizedTitle
        holder.text2.text = "${context.getString(R.string.duplicate_canonical_tracks, entry.songs.size)} · ${entry.workId.normalizedArtist}"
    }

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val text1: TextView = view.findViewById(android.R.id.text1)
        val text2: TextView = view.findViewById(android.R.id.text2)
    }
}