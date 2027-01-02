/*
 * Copyright (c) 2020 Hemanth Savarla.
 *
 * Licensed under the GNU General Public License v3
 *
 * This is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This software is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY;
 * without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.
 * See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program.
 * If not, see <https://www.gnu.org/licenses/>.
 */
package code.name.monkey.retromusic.fragments.settings

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.ProgressBar
import androidx.appcompat.app.AppCompatDelegate
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.lifecycleScope
import androidx.preference.Preference
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import code.name.monkey.appthemehelper.common.prefs.supportv7.ATEListPreference
import code.name.monkey.retromusic.CLEAR_METADATA_CACHE
import code.name.monkey.retromusic.LANGUAGE_NAME
import code.name.monkey.retromusic.LAST_ADDED_CUTOFF
import code.name.monkey.retromusic.R
import code.name.monkey.retromusic.TAG_BACKUP_EXPORT
import code.name.monkey.retromusic.TAG_BACKUP_IMPORT
import code.name.monkey.retromusic.TAG_BACKUP_UNDO
import code.name.monkey.retromusic.activities.NetworkOutgoingActivity
import code.name.monkey.retromusic.activities.MusicToolsLauncher
import code.name.monkey.retromusic.activities.TaskCenterActivity
import code.name.monkey.retromusic.dialogs.DismissedSongsDialog
import code.name.monkey.retromusic.extensions.colorButtons
import code.name.monkey.retromusic.extensions.installLanguageAndRecreate
import code.name.monkey.retromusic.extensions.isYouTubeDownloadAvailable
import code.name.monkey.retromusic.extensions.showToast
import code.name.monkey.retromusic.fragments.LibraryViewModel
import code.name.monkey.retromusic.fragments.ReloadType.HomeSections
import code.name.monkey.retromusic.repository.CoverDiskCache
import code.name.monkey.retromusic.repository.MetadataDiskCache
import code.name.monkey.retromusic.repository.Repository
import code.name.monkey.retromusic.repository.SongRepository
import code.name.monkey.retromusic.network.spotify.SpotifyOAuthService
import code.name.monkey.retromusic.network.transfer.ConnectorOAuthErrorMessages
import code.name.monkey.retromusic.util.PreferenceUtil
import org.koin.androidx.viewmodel.ext.android.activityViewModel
import code.name.monkey.retromusic.service.tagflow.RestoreReport
import code.name.monkey.retromusic.service.tagflow.TagBackup
import code.name.monkey.retromusic.service.tagflow.TagBackupDecodeResult
import code.name.monkey.retromusic.service.tagflow.TagBackupInvalidReason
import code.name.monkey.retromusic.service.tagflow.TagBackupRepository
import code.name.monkey.retromusic.service.vault.VaultCryptoStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.android.ext.android.inject
import java.io.File

/**
 * @author Hemanth S (h4h13).
 *
 * I5: caché de metadatos; TagFlow: exportar/importar/deshacer backup de solo etiquetas
 * (JSON local, sin nube, sin ZIP, sin baúl privado).
 */

class OtherSettingsFragment : AbsSettingsFragment() {
    private val libraryViewModel by activityViewModel<LibraryViewModel>()
    private val repository: Repository by inject()
    private val songRepository: SongRepository by inject()

    private val tagBackupRepository: TagBackupRepository by inject()

    /** URI del backup que se va a importar (guardado tras la preview, usado al confirmar). */
    private var pendingImportUri: Uri? = null

    /** Selector de guardado para exportar etiquetas (ACTION_CREATE_DOCUMENT). */
    private val exportTagsLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            result.data?.data?.let { uri ->
                viewLifecycleOwner.lifecycleScope.launch {
                    try {
                        val canciones = withContext(Dispatchers.IO) { repository.allSongs() }
                        val exportadas = tagBackupRepository.exportToUri(requireContext(), uri, canciones)
                        showToast(getString(R.string.tag_backup_exported, exportadas))
                    } catch (e: Exception) {
                        showToast(getString(R.string.tag_backup_error_export, e.message ?: "?"))
                    }
                }
            }
        }
    }

    /** Selector de apertura para importar etiquetas (ACTION_OPEN_DOCUMENT). */
    private val importTagsLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            result.data?.data?.let { uri ->
                pendingImportUri = uri
                viewLifecycleOwner.lifecycleScope.launch {
                    try {
                        val preview = tagBackupRepository.previewRestore(requireContext(), uri)
                        when (preview) {
                            is TagBackupDecodeResult.Invalid -> {
                                showToast(getString(decodeReason(preview.reason)))
                            }
                            is TagBackupDecodeResult.Success -> {
                                mostrarVistaPreviaYConfirmar(preview.backup)
                            }
                        }
                    } catch (e: Exception) {
                        showToast(getString(R.string.tag_backup_error_import, e.message ?: "?"))
                    }
                }
            }
        }
    }

    override fun invalidateSettings() {
        val languagePreference: ATEListPreference? = findPreference(LANGUAGE_NAME)
        languagePreference?.setOnPreferenceChangeListener { _, _ ->
            restartActivity()
            return@setOnPreferenceChangeListener true
        }
        actualizarEstadoUndo()
        actualizarEstadoSpotify()
    }

    override fun onResume() {
        super.onResume()
        actualizarEstadoSpotify()
        findPreference<Preference>("playlist_connectors")?.summary =
            ConnectorAuthUi.summary(requireContext())
    }

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        AppCompatDelegate.getApplicationLocales().toLanguageTags().ifEmpty { "auto" }
            .let { PreferenceUtil.languageCode = it }
        addPreferencesFromResource(R.xml.pref_advanced)
        // N4: la descarga de YouTube sólo existe en el flavor normal; en fdroid no se ofrece.
        findPreference<Preference>("youtube_download_enabled")?.isVisible =
            requireContext().isYouTubeDownloadAvailable()
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val preference: Preference? = findPreference(LAST_ADDED_CUTOFF)
        preference?.setOnPreferenceChangeListener { lastAdded, newValue ->
            setSummary(lastAdded, newValue)
            libraryViewModel.forceReload(HomeSections)
            true
        }
        val languagePreference: Preference? = findPreference(LANGUAGE_NAME)
        languagePreference?.setOnPreferenceChangeListener { prefs, newValue ->
            setSummary(prefs, newValue)
            if (newValue as? String == "auto") {
                AppCompatDelegate.setApplicationLocales(LocaleListCompat.getEmptyLocaleList())
            } else {
                requireActivity().installLanguageAndRecreate(newValue.toString()) {
                    AppCompatDelegate.setApplicationLocales(
                        LocaleListCompat.forLanguageTags(newValue as? String)
                    )
                }
            }
            true
        }
        // I5: acción manual para limpiar la caché privada de metadatos y letras (no toca el baúl).
        findPreference<Preference>(CLEAR_METADATA_CACHE)?.setOnPreferenceClickListener {
            val appContext = requireContext().applicationContext
            viewLifecycleOwner.lifecycleScope.launch {
                val ok = withContext(Dispatchers.IO) {
                    val metadataOk = runCatching { MetadataDiskCache(appContext).clear() }.isSuccess
                    val coversOk = runCatching { CoverDiskCache(appContext).clear() }.isSuccess
                    metadataOk && coversOk
                }
                showToast(if (ok) R.string.cache_clean_done else R.string.cache_clean_failed)
            }
            true
        }

        // N13: centro de tareas (análisis, descargas, modelos) con pausa/cancelación.
        findPreference<Preference>("open_task_center")?.setOnPreferenceClickListener {
            try {
                startActivity(Intent(requireContext(), TaskCenterActivity::class.java))
            } catch (e: Exception) {
                showToast(getString(R.string.task_center_error_open, e.message.orEmpty()))
            }
            true
        }

        findPreference<Preference>("spotify_oauth")?.setOnPreferenceClickListener {
            mostrarSpotify()
            true
        }

        findPreference<Preference>("playlist_connectors")?.setOnPreferenceClickListener {
            ConnectorAuthUi.show(this)
            true
        }

        findPreference<Preference>("open_dj_assistant")?.setOnPreferenceClickListener {
            MusicToolsLauncher.launch(requireContext(), MusicToolsLauncher.Tool.ASSISTANT)
            true
        }

        findPreference<Preference>("open_jam")?.setOnPreferenceClickListener {
            MusicToolsLauncher.launch(requireContext(), MusicToolsLauncher.Tool.JAM)
            true
        }

        findPreference<Preference>("open_drive_cloud")?.setOnPreferenceClickListener {
            MusicToolsLauncher.launch(requireContext(), MusicToolsLauncher.Tool.DRIVE_CLOUD)
            true
        }

        findPreference<Preference>("open_audio_effects")?.setOnPreferenceClickListener {
            MusicToolsLauncher.launch(requireContext(), MusicToolsLauncher.Tool.AUDIO_EFFECTS)
            true
        }

        findPreference<Preference>("open_audio_output")?.setOnPreferenceClickListener {
            MusicToolsLauncher.launch(requireContext(), MusicToolsLauncher.Tool.AUDIO_OUTPUT)
            true
        }

        findPreference<Preference>("open_release_radar")?.setOnPreferenceClickListener {
            MusicToolsLauncher.launch(requireContext(), MusicToolsLauncher.Tool.RELEASE_RADAR)
            true
        }

        findPreference<Preference>("open_saf_guide")?.setOnPreferenceClickListener {
            startActivity(Intent(requireContext(), code.name.monkey.retromusic.activities.saf.SAFGuideActivity::class.java))
            true
        }

        // N14: pantalla «Qué sale del teléfono» (hosts contactados + corte de conexiones).
        findPreference<Preference>("open_network_outgoing")?.setOnPreferenceClickListener {
            startActivity(Intent(requireContext(), NetworkOutgoingActivity::class.java))
            true
        }

        // A2: lista de canciones descartadas («No me la recomiendes») con opción de restaurar.
        findPreference<Preference>("dismissed_songs_open")?.setOnPreferenceClickListener {
            DismissedSongsDialog().show(parentFragmentManager, DismissedSongsDialog.TAG)
            true
        }

        // TagFlow — Exportar etiquetas.
        findPreference<Preference>(TAG_BACKUP_EXPORT)?.setOnPreferenceClickListener {
            startExportTags()
            true
        }

        // TagFlow — Importar etiquetas (con vista previa y confirmación antes de aplicar).
        findPreference<Preference>(TAG_BACKUP_IMPORT)?.setOnPreferenceClickListener {
            startImportTags()
            true
        }

        // TagFlow — Deshacer última restauración (solo si hay algo que deshacer).
        val preferenciaUndo = findPreference<Preference>(TAG_BACKUP_UNDO)
        preferenciaUndo?.setOnPreferenceClickListener {
            confirmarDeshacer()
            true
        }
        actualizarEstadoUndo()
    }

    private fun mostrarSpotify() {
        val service = SpotifyOAuthService(requireContext().applicationContext)
        if (!service.isConfigured) {
            showToast(getString(R.string.spotify_oauth_not_configured))
            return
        }
        if (service.isConnected) {
            SpotifyAccountUi.showConnectedMenu(
                fragment = this,
                repository = repository,
                songRepository = songRepository,
                onDisconnect = {
                    actualizarEstadoSpotify()
                    showToast(getString(R.string.spotify_oauth_disconnected))
                }
            )
            return
        }
        try {
            val url = service.createAuthorizationUrl()
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (e: Exception) {
            showToast(
                getString(
                    R.string.spotify_oauth_error,
                    ConnectorOAuthErrorMessages.describe(requireContext(), e)
                )
            )
        }
    }

    private fun actualizarEstadoSpotify() {
        val preference = findPreference<Preference>("spotify_oauth") ?: return
        val connected = runCatching {
            SpotifyOAuthService(requireContext().applicationContext).isConnected
        }.getOrDefault(false)
        preference.setSummary(
            if (connected) getString(R.string.spotify_oauth_connected_summary, "Spotify")
            else getString(R.string.spotify_oauth_disconnected_summary)
        )
    }

    /* ============================ TagFlow: exportar ============================ */

    private fun startExportTags() {
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "application/json"
            putExtra(Intent.EXTRA_TITLE, "retromusic-etiquetas.json")
            addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        exportTagsLauncher.launch(intent)
    }

    /* ============================ TagFlow: importar ============================ */

    private fun startImportTags() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "application/json"
            putExtra("android.content.extra.SHOW_ADVANCED", true)
        }
        importTagsLauncher.launch(intent)
    }

    /** Muestra la vista previa de restauración y pide confirmación antes de aplicar. */
    private fun mostrarVistaPreviaYConfirmar(backup: TagBackup) {
        val ctx = requireContext()
        val canciones = backup.songs
        val existentes = canciones.count { File(it.path).exists() && !esVault(it.path) }
        val omitidasBaul = canciones.count { esVault(it.path) }
        val ejemplos = canciones.take(3).joinToString("\n") { File(it.path).name }

        MaterialAlertDialogBuilder(ctx)
            .setTitle(R.string.tag_backup_preview_title)
            .setMessage(
                getString(
                    R.string.tag_backup_preview_message,
                    canciones.size,
                    existentes
                ) + "\n\n" +
                getString(R.string.tag_backup_preview_examples, "\n" + ejemplos) +
                (if (omitidasBaul > 0) "\n\n" + getString(
                    R.string.tag_backup_confirm_message, existentes, omitidasBaul
                ) else "")
            )
            .setNegativeButton(R.string.action_cancel) { _, _ ->
                pendingImportUri = null
            }
            .setPositiveButton(R.string.tag_backup_confirm) { _, _ ->
                val uri = pendingImportUri
                pendingImportUri = null
                if (uri != null) aplicarRestauracion(uri)
            }
            .show()
            .colorButtons()
    }

    /** Aplica la restauración de etiquetas con progreso y reporte final. */
    private fun aplicarRestauracion(uri: Uri) {
        val ctx = requireContext()
        val progressBar = ProgressBar(ctx, null, android.R.attr.progressBarStyleHorizontal).apply {
            isIndeterminate = true
            setPadding(48, 48, 48, 24)
        }
        val dialog = MaterialAlertDialogBuilder(ctx)
            .setTitle(R.string.tag_backup_restoring)
            .setView(progressBar)
            .setCancelable(false)
            .show()
            .colorButtons()

        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val reporte: RestoreReport = withContext(Dispatchers.IO) {
                    tagBackupRepository.restoreFromUri(requireContext(), uri)
                }
                dialog.dismiss()
                actualizarEstadoUndo()
                when {
                    reporte.restored > 0 -> {
                        showToast(getString(R.string.tag_backup_restored, reporte.restored, reporte.failed))
                    }
                    reporte.failed > 0 -> {
                        showToast(getString(R.string.tag_backup_restore_nothing))
                    }
                    else -> {
                        showToast(getString(R.string.tag_backup_restore_nothing))
                    }
                }
            } catch (e: Exception) {
                dialog.dismiss()
                showToast(getString(R.string.tag_backup_error_import, e.message ?: "?"))
            }
        }
    }

    /* ============================ TagFlow: deshacer ============================ */

    private fun actualizarEstadoUndo() {
        val preferencia = findPreference<Preference>(TAG_BACKUP_UNDO) ?: return
        viewLifecycleOwner.lifecycleScope.launch {
            val cantidad = withContext(Dispatchers.IO) {
                tagBackupRepository.reloadUndoState()
            }
            withContext(Dispatchers.Main) {
                val disponible = cantidad > 0
                preferencia.isEnabled = disponible
                preferencia.isSelectable = disponible
                preferencia.summary = if (disponible) {
                    getString(R.string.tag_backup_undo_available, cantidad)
                } else {
                    getString(R.string.tag_backup_undo_not_available)
                }
            }
        }
    }

    private fun confirmarDeshacer() {
        val ctx = requireContext()
        MaterialAlertDialogBuilder(ctx)
            .setTitle(R.string.tag_backup_undo)
            .setMessage(R.string.tag_backup_undo_confirm)
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                viewLifecycleOwner.lifecycleScope.launch {
                    try {
                        val revertidas = tagBackupRepository.undoLastRestore(requireContext())
                        actualizarEstadoUndo()
                        if (revertidas > 0) {
                            showToast(getString(R.string.tag_backup_undo_done, revertidas))
                        } else {
                            showToast(R.string.tag_backup_undo_nothing)
                        }
                    } catch (e: Exception) {
                        showToast(getString(R.string.tag_backup_error_import, e.message ?: "?"))
                    }
                }
            }
            .show()
            .colorButtons()
    }

    private fun esVault(path: String): Boolean {
        return VaultCryptoStore.isVaultFile(requireContext().applicationContext, File(path))
    }

    private fun decodeReason(reason: TagBackupInvalidReason): Int = when (reason) {
        TagBackupInvalidReason.NOT_JSON -> R.string.tag_backup_decode_not_json
        TagBackupInvalidReason.WRONG_APP -> R.string.tag_backup_decode_wrong_app
        TagBackupInvalidReason.UNSUPPORTED_SCHEMA -> R.string.tag_backup_decode_schema
        TagBackupInvalidReason.VAULT_FORBIDDEN -> R.string.tag_backup_decode_vault_forbidden
        TagBackupInvalidReason.MISSING_FIELDS -> R.string.tag_backup_decode_missing_fields
        TagBackupInvalidReason.EMPTY -> R.string.tag_backup_decode_empty
    }

    private companion object {
        const val MB = 1024L * 1024L
    }
}
