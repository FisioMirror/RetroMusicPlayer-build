/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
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
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */
package code.name.monkey.retromusic.fragments.stats

import code.name.monkey.retromusic.extensions.Ui2Spring
import code.name.monkey.retromusic.extensions.installPressHighlight
import code.name.monkey.retromusic.extensions.motionEnabled
import code.name.monkey.retromusic.extensions.springAnimate
import android.content.res.ColorStateList
import android.widget.ImageView
import code.name.monkey.retromusic.extensions.UiTones
import code.name.monkey.retromusic.extensions.applyStatusChip
import code.name.monkey.retromusic.extensions.applyTileSurface
import code.name.monkey.retromusic.extensions.dpToPx
import code.name.monkey.retromusic.extensions.hapticTick
import code.name.monkey.retromusic.extensions.retintPrimaryToAccent
import code.name.monkey.retromusic.extensions.roundedBg
import code.name.monkey.retromusic.extensions.uiPalette
import code.name.monkey.retromusic.extensions.withAlphaF
import android.app.Dialog
import android.net.Uri
import android.os.Bundle
import android.text.format.Formatter
import android.view.View
import android.widget.CheckBox
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatDialogFragment
import androidx.lifecycle.lifecycleScope
import code.name.monkey.retromusic.R
import code.name.monkey.retromusic.databinding.FragmentImportAssistantBinding
import code.name.monkey.retromusic.extensions.applyHeroGradient
import code.name.monkey.retromusic.extensions.fadeSlideIn
import code.name.monkey.retromusic.extensions.installPressSpring
import code.name.monkey.retromusic.extensions.popIn
import code.name.monkey.retromusic.extensions.showToast
import code.name.monkey.retromusic.repository.LibraryImportRepository
import code.name.monkey.retromusic.repository.LibraryImportStatus
import code.name.monkey.retromusic.service.staging.ImportAssistant
import code.name.monkey.retromusic.service.staging.StagingAssetDraft
import code.name.monkey.retromusic.service.staging.StagingDraftState
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.android.ext.android.inject

/** Revisión y confirmación de importaciones antes de copiar audio al baúl o a la biblioteca. */
class ImportAssistantDialogFragment : AppCompatDialogFragment() {

    private val assistant by inject<ImportAssistant>()
    private val vaultRepository by inject<VaultRepository>()
    private val libraryImportRepository by inject<LibraryImportRepository>()

    private var _binding: FragmentImportAssistantBinding? = null
    private val binding get() = _binding!!
    private var drafts = listOf<StagingAssetDraft>()
    private val selectedIndices = mutableSetOf<Int>()
    private var vaultDuplicateHashes = emptySet<String>()
    private var libraryDuplicateHashes = emptySet<String>()
    private var firstDraftIndexByHash = emptyMap<String, Int>()
    private var busy = false
    private var polished = false
    private var rowsAnimated = false

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        _binding = FragmentImportAssistantBinding.inflate(layoutInflater)
        return MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.import_assistant_title)
            .setView(binding.root)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.import_selected, null)
            .create()
    }

    override fun onStart() {
        super.onStart()
        val b = _binding ?: return
        b.rbDestVault.isChecked = true
        b.radioDestination.setOnCheckedChangeListener { _, _ ->
            updateVaultActionVisibility()
            selectedIndices.retainAll(selectedIndices.filter { isSelectable(it) })
            renderDrafts()
        }
        b.btnSelectAll.setOnClickListener {
            selectedIndices.clear()
            drafts.forEachIndexed { index, _ ->
                if (isSelectable(index)) {
                    selectedIndices.add(index)
                }
            }
            renderDrafts()
        }
        b.btnDeselectAll.setOnClickListener {
            selectedIndices.clear()
            renderDrafts()
        }
        (dialog as? AlertDialog)?.getButton(AlertDialog.BUTTON_POSITIVE)?.setOnClickListener {
            importSelected()
        }
        setupUiPolish()
        updateVaultActionVisibility()
        updatePositiveButton()
        loadDrafts()
    }

    /** Rediseño UI/UX del asistente: hero con gradiente del tema y entrada suave. */
    private fun setupUiPolish() {
        if (polished) return
        polished = true
        val b = _binding ?: return
        val p = requireContext().uiPalette()
        b.importHero.applyHeroGradient(20)
        b.root.retintPrimaryToAccent()
        b.importHeroIcon.background = requireContext().roundedBg(p.accent, requireContext().dpToPx(20).toFloat())
        b.importHeroIcon.setColorFilter(p.onAccent)
        b.importProgress.progressTintList = ColorStateList.valueOf(p.accent)
        b.importProgress.indeterminateTintList = ColorStateList.valueOf(p.accent)
        b.importHeroIcon.popIn(70L)
        b.btnSelectAll.installPressSpring()
        b.btnDeselectAll.installPressSpring()
        b.importInstructions.fadeSlideIn(90L, 10f, 300L)
    }

    private fun updateVaultActionVisibility() {
        val b = _binding ?: return
        b.radioVaultAction.visibility = if (isLibraryDestination()) View.GONE else View.VISIBLE
    }

    private fun shouldDeleteOriginal(): Boolean =
        !isLibraryDestination() &&
            _binding?.radioVaultAction?.checkedRadioButtonId != R.id.rb_action_copy

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }

    private fun loadDrafts() {
        val uris = arguments?.getStringArray(ARG_URIS).orEmpty().map { Uri.parse(it) }
        if (uris.isEmpty()) {
            dismiss()
            return
        }
        busy = true
        setBusyMessage(getString(R.string.import_loading))
        _binding?.importSkeleton?.apply { rows = uris.size.coerceIn(2, 5); visibility = View.VISIBLE }
        lifecycleScope.launch {
            try {
                val prepared = withContext(Dispatchers.IO) { assistant.prepareUris(uris) }
                val duplicates = withContext(Dispatchers.IO) {
                    val hashes = prepared
                        .filter { !it.validationFailed && it.sha256.isNotBlank() }
                        .map { it.sha256 }
                        .distinct()
                    val vault = vaultRepository.findBySha256In(hashes)
                        .mapTo(mutableSetOf()) { it.sha256 }
                    val library = mutableSetOf<String>()
                    prepared.forEach { draft ->
                        if (!draft.validationFailed && draft.sha256.isNotBlank() &&
                            libraryImportRepository.findDuplicate(draft) != null
                        ) {
                            library += draft.sha256
                        }
                    }
                    vault to library
                }
                drafts = prepared
                vaultDuplicateHashes = duplicates.first
                libraryDuplicateHashes = duplicates.second
                val firstIndices = linkedMapOf<String, Int>()
                prepared.forEachIndexed { index, draft ->
                    if (isValidDraft(draft) && !firstIndices.containsKey(draft.sha256)) {
                        firstIndices[draft.sha256] = index
                    }
                }
                firstDraftIndexByHash = firstIndices
                selectedIndices.clear()
                busy = false
                hideSkeleton()
                renderDrafts()
                setBusyMessage(getString(R.string.import_ready, drafts.size))
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                busy = false
                hideSkeleton()
                setBusyMessage(getString(R.string.import_failed))
                if (isAdded) showToast(getString(R.string.import_failed))
            }
        }
    }

    private fun hideSkeleton() {
        val sk = _binding?.importSkeleton ?: return
        sk.springAnimate(Ui2Spring.DEFAULT_EFFECTS) {
            alpha(0f)
            withEndAction { sk.visibility = View.GONE; sk.alpha = 1f }
        }
    }

    private fun isLibraryDestination(): Boolean =
        _binding?.radioDestination?.checkedRadioButtonId == R.id.rb_dest_library

    private fun isDuplicateForDestination(index: Int): Boolean {
        val draft = drafts[index]
        if (draft.sha256.isBlank()) return false
        if (firstDraftIndexByHash[draft.sha256]?.let { it != index } == true) return true
        return if (isLibraryDestination()) {
            draft.sha256 in libraryDuplicateHashes
        } else {
            draft.sha256 in vaultDuplicateHashes
        }
    }

    private fun isValidDraft(draft: StagingAssetDraft): Boolean {
        val validState = draft.state == StagingDraftState.PENDING ||
            draft.state == StagingDraftState.DUPLICATE
        return validState && !draft.validationFailed && draft.sha256.isNotBlank()
    }

    private fun isSelectable(index: Int): Boolean {
        val draft = drafts[index]
        return isValidDraft(draft) && !isDuplicateForDestination(index)
    }

    private fun renderDrafts() {
        val b = _binding ?: return
        b.draftsContainer.removeAllViews()
        drafts.forEachIndexed { index, draft ->
            val row = layoutInflater.inflate(R.layout.item_import_draft, b.draftsContainer, false)
            val checkBox = row.findViewById<CheckBox>(R.id.item_checkbox)
            val title = row.findViewById<TextView>(R.id.item_title)
            val subtitle = row.findViewById<TextView>(R.id.item_subtitle)
            val selectable = isSelectable(index)
            val icon = row.findViewById<ImageView>(R.id.item_icon)
            val status = row.findViewById<TextView>(R.id.item_status)
            val p = requireContext().uiPalette()
            val (statusText, tone) = when {
                draft.validationFailed -> getString(R.string.ui2_import_state_error) to UiTones.ERROR
                isDuplicateForDestination(index) -> getString(R.string.ui2_import_state_duplicate) to UiTones.WARN
                else -> getString(R.string.ui2_import_state_ready) to UiTones.OK
            }
            status.text = statusText
            status.applyStatusChip(tone)
            icon.background = requireContext().roundedBg(tone.withAlphaF(0.16f), requireContext().dpToPx(12).toFloat())
            icon.setColorFilter(if (selectable) p.accent else tone)
            row.applyTileSurface(16)
            row.alpha = if (selectable) 1f else 0.6f
            checkBox.buttonTintList = ColorStateList.valueOf(p.accent)
            title.text = draft.cleanedTitle ?: draft.rawTitle
            subtitle.text = when {
                draft.validationFailed -> getString(R.string.import_read_error)
                isDuplicateForDestination(index) -> getString(R.string.import_duplicate)
                else -> Formatter.formatShortFileSize(requireContext(), draft.sizeBytes)
            }
            checkBox.isEnabled = selectable
            checkBox.isChecked = index in selectedIndices
            checkBox.setOnCheckedChangeListener { v, checked ->
                if (checked) selectedIndices.add(index) else selectedIndices.remove(index)
                v.hapticTick()
                updatePositiveButton()
            }
            row.contentDescription = "${title.text}. ${subtitle.text}. $statusText"
            row.setOnClickListener {
                if (selectable) checkBox.isChecked = !checkBox.isChecked
            }
            if (selectable) row.installPressHighlight()
            b.draftsContainer.addView(row)
            if (!rowsAnimated && requireContext().motionEnabled()) {
                row.alpha = 0f
                row.translationY = 14f * resources.displayMetrics.density
                row.springAnimate(Ui2Spring.DEFAULT_SPATIAL, index.coerceAtMost(10) * 34L) {
                    alpha(if (selectable) 1f else 0.6f); translationY(0f)
                }
            }
        }
        if (drafts.isNotEmpty()) rowsAnimated = true
        updatePositiveButton()
    }

    private fun importSelected() {
        val libraryDestination = isLibraryDestination()
        val deleteOriginal = shouldDeleteOriginal()
        val chosen = selectedIndices.filter { isSelectable(it) }.map { drafts[it] }
        if (chosen.isEmpty()) {
            showToast(getString(R.string.import_nothing_selected))
            return
        }
        busy = true
        setBusyMessage(getString(R.string.import_importing))
        updatePositiveButton()
        lifecycleScope.launch {
            val outcome = withContext(Dispatchers.IO) {
                var imported = 0
                var copiedOnly = 0
                var duplicates = 0
                var failed = 0
                chosen.forEach { draft ->
                    try {
                        if (libraryDestination) {
                            when (libraryImportRepository.importToLibrary(draft).status) {
                                LibraryImportStatus.IMPORTED -> imported++
                                LibraryImportStatus.DUPLICATE -> duplicates++
                                LibraryImportStatus.FAILED -> failed++
                            }
                        } else {
                            val item = vaultRepository.addToVault(
                                uri = Uri.parse(draft.sourceUri),
                                deleteOriginal = deleteOriginal,
                                metadata = VaultImportMetadata(
                                    sha256 = draft.sha256,
                                    sizeBytes = draft.sizeBytes,
                                    durationMs = draft.durationMs,
                                    mimeType = draft.mimeType,
                                    displayName = draft.rawTitle
                                )
                            )
                            when {
                                item == null -> failed++
                                deleteOriginal && item.originalDeleted -> imported++
                                else -> copiedOnly++
                            }
                        }
                    } catch (e: Exception) {
                        if (e is CancellationException) throw e
                        failed++
                    }
                }
                ImportOutcome(imported, copiedOnly, duplicates, failed)
            }
            if (!isAdded) return@launch
            if (outcome.imported > 0 || outcome.copiedOnly > 0) {
                val result = Bundle().apply {
                    putInt(
                        RESULT_VAULT_COUNT,
                        if (libraryDestination) 0 else outcome.imported + outcome.copiedOnly
                    )
                    putInt(RESULT_LIBRARY_COUNT, if (libraryDestination) outcome.imported else 0)
                }
                parentFragmentManager.setFragmentResult(REQUEST_KEY, result)
                if (libraryDestination) {
                    showToast(
                        getString(
                            R.string.import_result,
                            outcome.imported,
                            outcome.duplicates,
                            outcome.failed
                        )
                    )
                } else {
                    showToast(
                        getString(
                            R.string.import_result_move,
                            outcome.imported,
                            outcome.copiedOnly,
                            outcome.duplicates,
                            outcome.failed
                        )
                    )
                }
                dismiss()
            } else {
                busy = false
                setBusyMessage(getString(R.string.import_failed))
                showToast(getString(R.string.import_failed))
            }
        }
    }

    private fun setBusyMessage(message: String) {
        val b = _binding ?: return
        b.importProgress.visibility = if (busy) View.VISIBLE else View.GONE
        b.importStatus.text = message
        updatePositiveButton()
    }

    private fun updatePositiveButton() {
        val button = (dialog as? AlertDialog)?.getButton(AlertDialog.BUTTON_POSITIVE) ?: return
        button.isEnabled = !busy && selectedIndices.isNotEmpty()
        // El botón muestra cuántos archivos se importarán, como en los diálogos de Apple Music.
        button.text = if (selectedIndices.isEmpty()) {
            getString(R.string.import_selected)
        } else {
            getString(R.string.ui2_import_selected_count, selectedIndices.size)
        }
        button.setTextColor(
            if (button.isEnabled) requireContext().uiPalette().accent
            else requireContext().uiPalette().textSecondary
        )
    }

    private data class ImportOutcome(
        val imported: Int,
        val copiedOnly: Int,
        val duplicates: Int,
        val failed: Int
    )

    companion object {
        const val REQUEST_KEY = "import_assistant_result"
        const val RESULT_VAULT_COUNT = "vault_count"
        const val RESULT_LIBRARY_COUNT = "library_count"
        private const val ARG_URIS = "uris"
        private const val TAG = "ImportAssistantDialog"

        fun newInstance(uris: List<Uri>) = ImportAssistantDialogFragment().apply {
            arguments = Bundle().apply {
                putStringArray(ARG_URIS, uris.map { it.toString() }.toTypedArray())
            }
        }

        fun show(fragment: androidx.fragment.app.Fragment, uris: List<Uri>) {
            newInstance(uris).show(fragment.parentFragmentManager, TAG)
        }
    }
}
