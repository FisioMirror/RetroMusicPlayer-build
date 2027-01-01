/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.fragments.stats

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.os.bundleOf
import androidx.fragment.app.Fragment
import androidx.navigation.fragment.findNavController
import code.name.monkey.retromusic.R
import code.name.monkey.retromusic.activities.LibraryHealthActivity
import code.name.monkey.retromusic.activities.MusicToolsLauncher
import code.name.monkey.retromusic.activities.PlaylistDraftImportActivity
import code.name.monkey.retromusic.activities.RenameFilesActivity
import code.name.monkey.retromusic.activities.identify.AudioIdentifyActivity
import code.name.monkey.retromusic.activities.tagflow.ArtistMismatchActivity
import code.name.monkey.retromusic.activities.tagflow.TagAutomationActivity
import code.name.monkey.retromusic.activities.tageditor.AbsTagEditorActivity
import code.name.monkey.retromusic.activities.tageditor.BatchTagEditorActivity
import code.name.monkey.retromusic.activities.tageditor.SongTagEditorActivity
import code.name.monkey.retromusic.databinding.FragmentTagToolsBinding
import code.name.monkey.retromusic.extensions.showToast
import code.name.monkey.retromusic.fragments.LibraryViewModel
import code.name.monkey.retromusic.fragments.settings.SettingsFragment
import code.name.monkey.retromusic.helper.MusicPlayerRemote
import code.name.monkey.retromusic.model.Song
import code.name.monkey.retromusic.service.tagflow.TagAutomationMode
import code.name.monkey.retromusic.service.vault.isVaultContent
import code.name.monkey.retromusic.util.MusicUtil
import org.koin.androidx.viewmodel.ext.android.activityViewModel
import java.io.File

class TagToolsFragment : Fragment(R.layout.fragment_tag_tools) {

    private var _binding: FragmentTagToolsBinding? = null
    private val binding get() = _binding!!
    private val libraryViewModel: LibraryViewModel by activityViewModel()

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentTagToolsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        binding.btnTagSingle.setOnClickListener { openSingleEditor() }
        binding.btnTagBatch.setOnClickListener { openBatchEditor() }
        binding.btnTagAutomatic.setOnClickListener {
            openAutomation(TagAutomationMode.AUTOMATIC)
        }
        binding.btnTagSemiAutomatic.setOnClickListener {
            openAutomation(TagAutomationMode.SEMI_AUTOMATIC)
        }
        binding.btnTagIdentify.setOnClickListener {
            MusicToolsLauncher.launch(requireContext(), MusicToolsLauncher.Tool.IDENTIFY)
        }
        binding.btnTagDuplicates.setOnClickListener {
            MusicToolsLauncher.launch(requireContext(), MusicToolsLauncher.Tool.DUPLICATES)
        }
        binding.btnTagMissing.setOnClickListener { openMissingMetadataScan() }
        binding.btnTagCovers.setOnClickListener { openCoverScan() }
        binding.btnTagArtists.setOnClickListener {
            startActivity(ArtistMismatchActivity.newIntent(requireContext()))
        }
        binding.btnTagBackup.setOnClickListener { openBackupSettings() }
        binding.btnTagRename.setOnClickListener {
            startActivity(Intent(requireContext(), RenameFilesActivity::class.java))
        }
        binding.btnTagPlaylistImport.setOnClickListener {
            startActivity(Intent(requireContext(), PlaylistDraftImportActivity::class.java))
        }
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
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

    private fun openAutomation(mode: TagAutomationMode) {
        startActivity(
            Intent(requireContext(), TagAutomationActivity::class.java).apply {
                putExtra(TagAutomationActivity.EXTRA_START_MODE, mode.name)
            }
        )
    }

    private fun openMissingMetadataScan() {
        startActivity(
            Intent(requireContext(), AudioIdentifyActivity::class.java).apply {
                putExtra(AudioIdentifyActivity.EXTRA_SCAN_MISSING, true)
            }
        )
    }

    private fun openCoverScan() {
        startActivity(LibraryHealthActivity.intent(requireContext(), coverScan = true))
    }

    private fun openBackupSettings() {
        findNavController().navigate(
            R.id.settings_fragment,
            bundleOf(SettingsFragment.EXTRA_OPEN_OTHER_SETTINGS to true)
        )
    }

    private fun publicSongs(): List<Song> {
        val librarySongs = libraryViewModel.getSongs().value.orEmpty()
        val source = if (librarySongs.isNotEmpty()) librarySongs else MusicPlayerRemote.playingQueue
        return source.filter { !it.isVaultContent() && File(it.data).isFile }
    }

    private companion object {
        const val MAX_BATCH_SONGS = 100
    }
}
