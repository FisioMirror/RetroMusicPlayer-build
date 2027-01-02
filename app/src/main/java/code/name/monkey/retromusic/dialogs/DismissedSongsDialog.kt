/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 *
 * This is free software: you can redistribute it and/or modify it
 * under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */
package code.name.monkey.retromusic.dialogs

import android.app.Dialog
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.AbsListView
import android.widget.ArrayAdapter
import android.widget.FrameLayout
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.DialogFragment
import androidx.lifecycle.lifecycleScope
import code.name.monkey.retromusic.R
import code.name.monkey.retromusic.model.Song
import code.name.monkey.retromusic.repository.SongRepository
import code.name.monkey.retromusic.service.vault.VaultSong
import code.name.monkey.retromusic.util.PreferenceUtil
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.android.ext.android.inject

/**
 * A2: lista de canciones descartadas («No me la recomiendes») con opción de restaurarlas.
 *
 * Los descartes persisten en [PreferenceUtil.dismissedSongIds] y los usan TasteProfile,
 * «¿Por qué suena?» y el DJ; hasta ahora no había forma de verlos ni deshacerlos.
 * Las pistas del baúl se muestran con un nombre genérico y la ventana va con FLAG_SECURE.
 */
class DismissedSongsDialog : DialogFragment() {

    private val songRepository by inject<SongRepository>()

    private data class Entry(val id: Long, val label: String)

    private var entries: List<Entry> = emptyList()
    private lateinit var listView: ListView
    private lateinit var emptyView: TextView

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val context = requireContext()
        val padding = (16 * resources.displayMetrics.density).toInt()
        listView = ListView(context).apply {
            choiceMode = AbsListView.CHOICE_MODE_MULTIPLE
            contentDescription = getString(R.string.dismissed_songs_title)
        }
        emptyView = TextView(context).apply {
            text = getString(R.string.dismissed_songs_loading)
            gravity = Gravity.CENTER
            setPadding(padding, padding, padding, padding)
        }
        val container = FrameLayout(context).apply {
            addView(listView, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            addView(emptyView, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        listView.emptyView = emptyView
        listView.setOnItemClickListener { _, _, _, _ -> updateButtons() }

        return MaterialAlertDialogBuilder(context)
            .setTitle(R.string.dismissed_songs_title)
            .setView(container)
            .setPositiveButton(R.string.dismissed_songs_restore_selected, null)
            .setNeutralButton(R.string.dismissed_songs_restore_all, null)
            .setNegativeButton(android.R.string.cancel, null)
            .create()
    }

    override fun onStart() {
        super.onStart()
        val dialog = dialog as? AlertDialog ?: return
        dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.setOnClickListener {
            val checked = listView.checkedItemPositions
            val ids = entries.indices.filter { checked[it] }.map { entries[it].id }
            restore(ids)
        }
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL)?.setOnClickListener {
            restore(entries.map { it.id })
        }
        updateButtons()
        if (entries.isEmpty()) load()
    }

    private fun load() {
        val ids = PreferenceUtil.dismissedSongIds.toList()
        val vaultLabel = getString(R.string.vault_notification_title)
        val unavailable = getString(R.string.dismissed_songs_unavailable)
        lifecycleScope.launch {
            val loaded = withContext(Dispatchers.IO) {
                ids.map { id ->
                    if (VaultSong.isVaultId(id)) {
                        Entry(id, vaultLabel)
                    } else {
                        val song = runCatching { songRepository.song(id) }.getOrNull()
                        if (song == null || song.id == Song.emptySong.id) {
                            Entry(id, unavailable)
                        } else {
                            Entry(id, "${song.title} · ${song.artistName}")
                        }
                    }
                }.sortedWith(compareBy({ it.label == unavailable }, { it.label.lowercase() }))
            }
            if (!isAdded) return@launch
            if (loaded.any { VaultSong.isVaultId(it.id) }) {
                dialog?.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
            }
            entries = loaded
            listView.adapter = ArrayAdapter(
                requireContext(),
                android.R.layout.simple_list_item_multiple_choice,
                loaded.map { it.label }
            )
            emptyView.text = getString(R.string.dismissed_songs_empty)
            updateButtons()
        }
    }

    private fun restore(ids: List<Long>) {
        if (ids.isEmpty()) return
        PreferenceUtil.dismissedSongIds = PreferenceUtil.dismissedSongIds - ids.toSet()
        Toast.makeText(
            requireContext(),
            resources.getQuantityString(R.plurals.dismissed_songs_restored, ids.size, ids.size),
            Toast.LENGTH_SHORT
        ).show()
        dismissAllowingStateLoss()
    }

    private fun updateButtons() {
        val dialog = dialog as? AlertDialog ?: return
        val hasEntries = entries.isNotEmpty()
        val checked = if (::listView.isInitialized) listView.checkedItemCount else 0
        dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.isEnabled = checked > 0
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL)?.isEnabled = hasEntries
    }

    companion object {
        const val TAG = "DismissedSongsDialog"
    }
}
