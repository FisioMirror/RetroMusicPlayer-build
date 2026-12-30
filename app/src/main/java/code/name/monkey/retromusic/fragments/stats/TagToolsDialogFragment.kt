/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.fragments.stats

import android.app.Dialog
import android.content.Intent
import android.os.Bundle
import androidx.core.os.bundleOf
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.Fragment
import androidx.navigation.findNavController
import code.name.monkey.retromusic.R
import code.name.monkey.retromusic.activities.tagflow.ArtistMismatchActivity
import code.name.monkey.retromusic.activities.tagflow.TagAutomationActivity
import code.name.monkey.retromusic.activities.tageditor.AbsTagEditorActivity
import code.name.monkey.retromusic.activities.tageditor.BatchTagEditorActivity
import code.name.monkey.retromusic.activities.tageditor.SongTagEditorActivity
import code.name.monkey.retromusic.extensions.showToast
import code.name.monkey.retromusic.fragments.LibraryViewModel
import code.name.monkey.retromusic.fragments.settings.SettingsFragment
import code.name.monkey.retromusic.helper.MusicPlayerRemote
import code.name.monkey.retromusic.model.Song
import code.name.monkey.retromusic.service.vault.isVaultContent
import code.name.monkey.retromusic.util.MusicUtil
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import org.koin.androidx.viewmodel.ext.android.activityViewModel
import java.io.File

class TagToolsDialogFragment : DialogFragment() {

    private val libraryViewModel: LibraryViewModel by activityViewModel()

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val options = arrayOf(
            getString(R.string.tag_tool_single),
            getString(R.string.tag_tool_batch),
            getString(R.string.tag_tool_automation),
            getString(R.string.tag_tool_artists),
            getString(R.string.tag_tool_backup)
        )
        return MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.tag_tools_title)
            .setMessage(R.string.tag_tools_summary)
            .setItems(options) { _, which ->
                when (which) {
                    0 -> openSingleEditor()
                    1 -> openBatchEditor()
                    2 -> startActivity(Intent(requireContext(), TagAutomationActivity::class.java))
                    3 -> startActivity(ArtistMismatchActivity.newIntent(requireContext()))
                    4 -> openBackupSettings()
                }
            }
            .create()
    }

    private fun openSingleEditor() {
        val current = MusicPlayerRemote.currentSong
        val song = when {
            current.id >= 0L && !current.isVaultContent() -> current
            current.isVaultContent() -> {
                requireContext().showToast(R.string.tag_editor_vault_blocked)
                return
            }
            else -> publicSongs().firstOrNull() ?: run {
                requireContext().showToast(R.string.tag_tools_no_songs)
                return
            }
        }
        startActivity(
            Intent(requireContext(), SongTagEditorActivity::class.java).apply {
                putExtra(AbsTagEditorActivity.EXTRA_ID, song.id)
            }
        )
    }

    private fun openBatchEditor() {
        val songs = publicSongs().take(MAX_BATCH_SONGS)
        if (songs.isEmpty()) {
            requireContext().showToast(R.string.tag_tools_no_songs)
            return
        }
        try {
            val paths = songs.map { it.data }
            val titles = songs.map { it.title }
            val uris = songs.map { MusicUtil.getSongFileUri(it.id) }
            startActivity(BatchTagEditorActivity.intent(requireContext(), paths, titles, uris))
        } catch (e: Exception) {
            requireContext().showToast(R.string.tag_tools_batch_error)
        }
    }

    private fun publicSongs(): List<Song> {
        val librarySongs = libraryViewModel.getSongs().value.orEmpty()
        val source = if (librarySongs.isNotEmpty()) librarySongs else MusicPlayerRemote.playingQueue
        return source.filter { !it.isVaultContent() && File(it.data).isFile }
    }

    private fun openBackupSettings() {
        requireActivity().findNavController(R.id.fragment_container).navigate(
            R.id.settings_fragment,
            bundleOf(SettingsFragment.EXTRA_OPEN_OTHER_SETTINGS to true)
        )
    }

    companion object {
        private const val MAX_BATCH_SONGS = 100
        private const val TAG = "TagToolsDialog"

        fun show(fragment: Fragment) {
            TagToolsDialogFragment().show(fragment.parentFragmentManager, TAG)
        }
    }
}
