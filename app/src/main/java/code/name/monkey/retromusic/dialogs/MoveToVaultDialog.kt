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
package code.name.monkey.retromusic.dialogs

import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.content.DialogInterface
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.util.Log
import android.widget.Toast
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.os.bundleOf
import androidx.fragment.app.DialogFragment
import code.name.monkey.retromusic.EXTRA_SONG
import code.name.monkey.retromusic.R
import code.name.monkey.retromusic.extensions.extraNotNull
import code.name.monkey.retromusic.fragments.LibraryViewModel
import code.name.monkey.retromusic.fragments.ReloadType
import code.name.monkey.retromusic.fragments.stats.VaultRepository
import code.name.monkey.retromusic.helper.MusicPlayerRemote
import code.name.monkey.retromusic.model.Song
import code.name.monkey.retromusic.util.MusicUtil
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.androidx.viewmodel.ext.android.getViewModel
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

/**
 * F1 — "Mover al baúl": cifra una o más canciones en el baúl privado y borra los originales del
 * dispositivo para que desaparezcan de la biblioteca y de otras apps.
 *
 * Seguridad:
 *  - Primero se confirma con un diálogo explícito (Regla 9).
 *  - En Android 11+ el borrado de MediaStore exige el consentimiento del sistema
 *    (`MediaStore.createDeleteRequest`); si el usuario lo rechaza no se toca nada.
 *  - El original solo se borra después de que [VaultRepository.addToVault] cifró, releyó y
 *    verificó el sha256 del contenido. Si el borrado falla, la canción queda copiada en el
 *    baúl y se informa que el original sigue en el dispositivo.
 */
class MoveToVaultDialog : DialogFragment(), KoinComponent {

    private val vaultRepository: VaultRepository by inject()

    private val songs: List<Song> by extraNotNull<List<Song>>(EXTRA_SONG)

    private val deleteRequestLauncher = registerForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            startMoving(songs)
        } else {
            toast(getString(R.string.vault_move_cancelled))
            dismissAllowingStateLoss()
        }
    }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val selected = songs
        val dialog = MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.vault_move_title)
            .setMessage(
                resources.getQuantityString(
                    R.plurals.vault_move_confirm,
                    selected.size,
                    selected.size
                )
            )
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(R.string.vault_move_action, null)
            .create()
        // No dejamos que el botón positivo cierre el diálogo: el fragmento tiene que seguir
        // vivo para recibir el resultado del pedido de borrado del sistema (ActivityResult).
        dialog.setOnShowListener {
            dialog.getButton(DialogInterface.BUTTON_POSITIVE)?.setOnClickListener {
                requestMove(selected)
            }
        }
        return dialog
    }

    private fun requestMove(selected: List<Song>) {
        if (selected.isEmpty()) {
            dismissAllowingStateLoss()
            return
        }
        if (selected.size > MAX_DELETE_REQUEST) {
            toast(getString(R.string.vault_move_too_many, MAX_DELETE_REQUEST))
            dismissAllowingStateLoss()
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val uris = selected.map { MusicUtil.getSongFileUri(it.id) }
            try {
                val pendingIntent = MediaStore.createDeleteRequest(
                    requireContext().contentResolver,
                    uris
                )
                deleteRequestLauncher.launch(
                    IntentSenderRequest.Builder(pendingIntent.intentSender).build()
                )
            } catch (e: Exception) {
                Log.e(TAG, "Could not request delete permission: ${e.javaClass.simpleName}", e)
                toast(getString(R.string.vault_move_failed_all))
                dismissAllowingStateLoss()
            }
        } else {
            startMoving(selected)
        }
    }

    private fun startMoving(selected: List<Song>) {
        val context = requireContext().applicationContext
        val libraryViewModel = requireActivity().getViewModel<LibraryViewModel>()
        val progress = resources.getQuantityString(
            R.plurals.vault_move_progress,
            selected.size,
            selected.size
        )
        dismissAllowingStateLoss()
        Toast.makeText(context, progress, Toast.LENGTH_SHORT).show()

        moveScope.launch {
            val outcome = withContext(Dispatchers.IO) { moveSongs(selected) }
            if (outcome.moved.isNotEmpty()) {
                if (outcome.moved.any { MusicPlayerRemote.isPlaying(it) }) {
                    MusicPlayerRemote.playNextSong()
                }
                MusicPlayerRemote.removeFromQueue(outcome.moved)
                libraryViewModel.forceReload(ReloadType.Songs)
                libraryViewModel.forceReload(ReloadType.HomeSections)
                libraryViewModel.forceReload(ReloadType.Artists)
                libraryViewModel.forceReload(ReloadType.Albums)
                libraryViewModel.forceReload(ReloadType.PlayCount)
            }
            Toast.makeText(context, buildResultMessage(context, outcome), Toast.LENGTH_LONG).show()
        }
    }

    private suspend fun moveSongs(selected: List<Song>): MoveOutcome {
        val moved = mutableListOf<Song>()
        val copiedOnly = mutableListOf<Song>()
        val failed = mutableListOf<Song>()
        selected.forEach { song ->
            try {
                val item = vaultRepository.addToVault(
                    MusicUtil.getSongFileUri(song.id),
                    deleteOriginal = true
                )
                when {
                    item == null -> failed.add(song)
                    item.originalDeleted -> moved.add(song)
                    else -> copiedOnly.add(song)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Could not move a song to the vault: ${e.javaClass.simpleName}", e)
                failed.add(song)
            }
        }
        return MoveOutcome(moved, copiedOnly, failed)
    }

    private fun buildResultMessage(context: Context, outcome: MoveOutcome): String {
        val parts = mutableListOf<String>()
        val res = context.resources
        if (outcome.moved.isNotEmpty()) {
            parts.add(
                res.getQuantityString(
                    R.plurals.vault_move_result_moved,
                    outcome.moved.size,
                    outcome.moved.size
                )
            )
        }
        if (outcome.copiedOnly.isNotEmpty()) {
            parts.add(
                res.getQuantityString(
                    R.plurals.vault_move_result_copied_only,
                    outcome.copiedOnly.size,
                    outcome.copiedOnly.size
                )
            )
        }
        if (outcome.failed.isNotEmpty()) {
            parts.add(
                res.getQuantityString(
                    R.plurals.vault_move_result_failed,
                    outcome.failed.size,
                    outcome.failed.size
                )
            )
        }
        return if (parts.isEmpty()) {
            context.getString(R.string.vault_move_result_none)
        } else {
            parts.joinToString(". ")
        }
    }

    private fun toast(message: String) {
        Toast.makeText(requireContext().applicationContext, message, Toast.LENGTH_SHORT).show()
    }

    private data class MoveOutcome(
        val moved: List<Song>,
        val copiedOnly: List<Song>,
        val failed: List<Song>
    )

    companion object {
        private const val TAG = "MoveToVaultDialog"

        /** Límite documentado de URIs por pedido de borrado en MediaStore. */
        private const val MAX_DELETE_REQUEST = 2000

        private val moveScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

        fun create(songs: List<Song>): MoveToVaultDialog {
            return MoveToVaultDialog().apply {
                arguments = bundleOf(EXTRA_SONG to ArrayList(songs))
            }
        }
    }
}
