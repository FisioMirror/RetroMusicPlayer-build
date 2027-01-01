/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.fragments.stats

import android.content.Intent
import android.content.res.ColorStateList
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
import code.name.monkey.retromusic.extensions.applyHeroSurface
import code.name.monkey.retromusic.extensions.applyIconBadge
import code.name.monkey.retromusic.extensions.applyInsetPanel
import code.name.monkey.retromusic.extensions.applySectionCard
import code.name.monkey.retromusic.extensions.fadeSlideIn
import code.name.monkey.retromusic.extensions.hapticTick
import code.name.monkey.retromusic.extensions.installPressSpring
import code.name.monkey.retromusic.extensions.showToast
import code.name.monkey.retromusic.extensions.staggerIn
import code.name.monkey.retromusic.extensions.uiPalette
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
        binding.btnTagSingle.setOnClickListener { it.hapticTick(); openSingleEditor() }
        binding.btnTagBatch.setOnClickListener { it.hapticTick(); openBatchEditor() }
        binding.btnTagAutomatic.setOnClickListener {
            it.hapticTick()
            openAutomation(TagAutomationMode.AUTOMATIC)
        }
        binding.btnTagSemiAutomatic.setOnClickListener {
            it.hapticTick()
            openAutomation(TagAutomationMode.SEMI_AUTOMATIC)
        }
        binding.btnTagIdentify.setOnClickListener {
            it.hapticTick()
            MusicToolsLauncher.launch(requireContext(), MusicToolsLauncher.Tool.IDENTIFY)
        }
        binding.btnTagDuplicates.setOnClickListener {
            it.hapticTick()
            MusicToolsLauncher.launch(requireContext(), MusicToolsLauncher.Tool.DUPLICATES)
        }
        binding.btnTagMissing.setOnClickListener { it.hapticTick(); openMissingMetadataScan() }
        binding.btnTagCovers.setOnClickListener { it.hapticTick(); openCoverScan() }
        binding.btnTagArtists.setOnClickListener {
            it.hapticTick()
            startActivity(ArtistMismatchActivity.newIntent(requireContext()))
        }
        binding.btnTagBackup.setOnClickListener { it.hapticTick(); openBackupSettings() }
        binding.btnTagRename.setOnClickListener {
            it.hapticTick()
            startActivity(Intent(requireContext(), RenameFilesActivity::class.java))
        }
        binding.btnTagPlaylistImport.setOnClickListener {
            it.hapticTick()
            startActivity(Intent(requireContext(), PlaylistDraftImportActivity::class.java))
        }
        setupUiPolish()
    }

    /** Pase UI/UX 2: hero tonal, grilla de tarjetas con insignias y entrada escalonada. */
    private fun setupUiPolish() {
        val context = requireContext()
        val p = context.uiPalette()
        binding.tagToolsHero.applyHeroSurface(28, strong = false)
        binding.icTagsHero.applyIconBadge(0.16f, 12)
        binding.tagNotePanel.applyInsetPanel(14)
        binding.icTagNote.imageTintList = ColorStateList.valueOf(p.accent)
        binding.tvTagNoteTitle.setTextColor(p.accent)
        val cards = listOf(
            binding.btnTagSingle,
            binding.btnTagBatch,
            binding.btnTagAutomatic,
            binding.btnTagSemiAutomatic,
            binding.btnTagIdentify,
            binding.btnTagDuplicates,
            binding.btnTagMissing,
            binding.btnTagCovers,
            binding.btnTagArtists,
            binding.btnTagBackup,
            binding.btnTagRename,
            binding.btnTagPlaylistImport
        )
        cards.forEach { it.applySectionCard(22, tintFraction = 0.045f) }
        val badges = listOf(
            binding.icTagSingle,
            binding.icTagBatch,
            binding.icTagAutomatic,
            binding.icTagSemiAutomatic,
            binding.icTagIdentify,
            binding.icTagDuplicates,
            binding.icTagMissing,
            binding.icTagCovers
        )
        badges.forEach { it.applyIconBadge(0.15f, 11) }
        listOf(
            binding.icTagArtists,
            binding.icTagBackup,
            binding.icTagRename,
            binding.icTagPlaylistImport
        ).forEach {
            it.applyIconBadge(0.15f, 12)
        }
        val chevronTint = ColorStateList.valueOf(p.textSecondary)
        binding.icTagArtistsChevron.imageTintList = chevronTint
        binding.icTagBackupChevron.imageTintList = chevronTint
        binding.icTagRenameChevron.imageTintList = chevronTint
        binding.icTagPlaylistImportChevron.imageTintList = chevronTint
        cards.forEach { it.installPressSpring(0.97f) }
        binding.tagToolsHero.fadeSlideIn(0L, 14f, 320L)
        cards.staggerIn(stepMs = 42L, fromDp = 12f, startDelay = 90L)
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
