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
package code.name.monkey.retromusic.fragments.settings

import android.app.Activity
import android.app.Dialog
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.ResultReceiver
import android.text.InputType
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.os.bundleOf
import androidx.preference.Preference
import androidx.preference.PreferenceCategory
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import code.name.monkey.retromusic.DJ_A4_MIN_SILENCE_MS
import code.name.monkey.retromusic.DJ_A4_THRESHOLD_DB
import code.name.monkey.retromusic.DJ_CAPSULA_EXPORT
import code.name.monkey.retromusic.DJ_CAPSULA_IMPORT
import code.name.monkey.retromusic.EXTRA_PLAYLIST_TYPE
import code.name.monkey.retromusic.FAVOURITES
import code.name.monkey.retromusic.R
import code.name.monkey.retromusic.extensions.colorButtons
import code.name.monkey.retromusic.extensions.findActivityNavController
import code.name.monkey.retromusic.extensions.showToast
import code.name.monkey.retromusic.repository.AppActivityKind
import code.name.monkey.retromusic.repository.AppActivityRepository
import code.name.monkey.retromusic.repository.Repository
import code.name.monkey.retromusic.repository.StatsRepository
import code.name.monkey.retromusic.service.djia.AiProviderId
import code.name.monkey.retromusic.service.djia.AiProviderKeyStore
import code.name.monkey.retromusic.service.djia.AiProviderSettingsStore
import code.name.monkey.retromusic.service.djia.CapsuleDecodeResult
import code.name.monkey.retromusic.service.djia.CapsuleExport
import code.name.monkey.retromusic.service.djia.CapsuleInvalidReason
import code.name.monkey.retromusic.service.djia.LlmDjAdapter
import code.name.monkey.retromusic.service.djia.LlmPackConfig
import code.name.monkey.retromusic.service.djia.GgufValidationIssue
import code.name.monkey.retromusic.service.djia.LlmPackManager
import code.name.monkey.retromusic.service.djia.CAPSULE_FILE_NAME
import code.name.monkey.retromusic.service.djia.exportCapsuleToUri
import code.name.monkey.retromusic.service.djia.importCapsuleFromUri
import code.name.monkey.retromusic.service.djia.mergeLastPattern
import code.name.monkey.retromusic.service.identify.AudioModelDownloader
import code.name.monkey.retromusic.service.identify.AudioModelValidationIssue
import code.name.monkey.retromusic.service.scene.PlaybackCaptureService
import code.name.monkey.retromusic.service.tasks.TaskCenter
import code.name.monkey.retromusic.service.tasks.TaskHandle
import code.name.monkey.retromusic.service.tasks.TaskNotificationManager
import code.name.monkey.retromusic.service.tasks.TaskKind
import code.name.monkey.retromusic.util.ElevenLabsKeyProvider
import code.name.monkey.retromusic.util.NvidiaAiKeyProvider
import code.name.monkey.retromusic.util.PreferenceUtil
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.lifecycle.lifecycleScope
import org.koin.android.ext.android.inject

/**
 * DJ IA — Pantalla de Preferencias del copiloto.
 *
 * El eje de DJ IA es el LLM local descargable (Plan A), así que esta pantalla
 * expone el **Gestor de Pack DJ-LLM**: un botón único para descargar/actualizar
 * el modelo, el estado de lo instalado y un botón para borrar y liberar espacio.
 *
 * Sin pack instalado (o con RAM insuficiente) el DJ sigue funcionando en modo
 * determinista: esta pantalla nunca deja al usuario sin DJ, solo sin el análisis
 * del modelo. El modelo jamás se quema en el APK.
 */
class DjIaSettingsFragment : AbsSettingsFragment() {

    private val packManager by inject<LlmPackManager>()
    private val djAdapter by inject<LlmDjAdapter>()
    private val audioModelDownloader by inject<AudioModelDownloader>()
    private val nvidiaAiKeyProvider by inject<NvidiaAiKeyProvider>()
    private val aiProviderSettingsStore by inject<AiProviderSettingsStore>()
    private val aiProviderKeyStore by inject<AiProviderKeyStore>()
    private val elevenLabsKeyProvider by inject<ElevenLabsKeyProvider>()
    private val appActivityRepository by inject<AppActivityRepository>()
    private val taskNotifications by lazy { TaskNotificationManager(requireContext()) }
    private val statsRepository by inject<StatsRepository>()
    private val repository by inject<Repository>()

    /** Lanza el selector de guardado para exportar la cápsula (ACTION_CREATE_DOCUMENT). */
    /** C3: pedir el micrófono al activar la escena ambiente; si se niega, se apaga el switch. */
    private val sceneMicPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (!granted) {
                findPreference<androidx.preference.TwoStatePreference>("scene_ambient_enabled")?.isChecked = false
                Toast.makeText(requireContext(), R.string.scene_ambient_permission_denied, Toast.LENGTH_LONG).show()
            }
            code.name.monkey.retromusic.service.scene.AmbientSceneRuntime.reevaluate()
        }

    private fun clearPlaybackCapture() {
        PreferenceUtil.scenePlaybackCaptureEnabled = false
        code.name.monkey.retromusic.service.scene.AmbientSceneRuntime.clearPlaybackProjection()
        PlaybackCaptureService.stop(requireContext())
    }

    private val playbackCaptureResultReceiver = object : ResultReceiver(Handler(Looper.getMainLooper())) {
        override fun onReceiveResult(resultCode: Int, resultData: Bundle?) {
            if (!isAdded) return
            val enabled = resultCode == Activity.RESULT_OK
            findPreference<androidx.preference.TwoStatePreference>("scene_playback_capture_enabled")?.isChecked = enabled
            if (enabled) {
                Toast.makeText(requireContext(), R.string.scene_playback_capture_enabled, Toast.LENGTH_LONG).show()
            } else {
                val detail = resultData?.getString(PlaybackCaptureService.EXTRA_ERROR)
                val message = getString(R.string.scene_playback_capture_error) +
                    if (detail.isNullOrBlank()) "" else " ($detail)"
                Toast.makeText(requireContext(), message, Toast.LENGTH_LONG).show()
            }
        }
    }

    private val scenePlaybackCaptureLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val resultData = result.data
            if (result.resultCode != Activity.RESULT_OK || resultData == null) {
                findPreference<androidx.preference.TwoStatePreference>("scene_playback_capture_enabled")?.isChecked = false
                Toast.makeText(requireContext(), R.string.scene_playback_capture_denied, Toast.LENGTH_LONG).show()
                return@registerForActivityResult
            }
            try {
                PlaybackCaptureService.start(
                    requireContext(),
                    result.resultCode,
                    resultData,
                    playbackCaptureResultReceiver
                )
            } catch (e: Exception) {
                findPreference<androidx.preference.TwoStatePreference>("scene_playback_capture_enabled")?.isChecked = false
                Toast.makeText(
                    requireContext(),
                    getString(R.string.scene_playback_capture_error) + " (${e.javaClass.simpleName})",
                    Toast.LENGTH_LONG
                ).show()
            }
        }

    private val exportCapsuleLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            result.data?.data?.let { uri ->
                viewLifecycleOwner.lifecycleScope.launch {
                    try {
                        exportCapsuleToUri(
                            requireContext(),
                            statsRepository,
                            uri,
                            repository = repository
                        )
                        showToast(getString(R.string.dj_capsula_exported, CAPSULE_FILE_NAME))
                    } catch (e: Exception) {
                        showToast(getString(R.string.dj_capsula_error_write, e.message ?: "?"))
                    }
                }
            }
        }
    }

    /** Lanza el selector de apertura para importar la cápsula (ACTION_OPEN_DOCUMENT). */
    private val importCapsuleLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            result.data?.data?.let { uri ->
                viewLifecycleOwner.lifecycleScope.launch {
                    try {
                        val decodeResult = importCapsuleFromUri(requireContext(), uri)
                        when (decodeResult) {
                            is CapsuleDecodeResult.Success -> {
                                val model = decodeResult.model
                                val previous = PreferenceUtil.renameLastPattern
                                PreferenceUtil.renameLastPattern = mergeLastPattern(previous, model.rename?.lastPattern)
                                showToast(resumenImportado(model))
                            }
                            is CapsuleDecodeResult.Invalid -> {
                                showToast(getString(mensajeError(decodeResult.reason)))
                            }
                        }
                    } catch (e: Exception) {
                        showToast(getString(R.string.dj_capsula_error_read, e.message ?: "?"))
                    }
                }
            }
        }
    }

    /** Diálogo de progreso; se cierra si el usuario abandona la pantalla. */
    private var progressDialog: Dialog? = null

    /**
     * Alcance propio para la descarga, cancelado en [onDestroyView].
     *
     * Se prefiere a `Fragment.lifecycleScope` (que también existe en el proyecto)
     * porque ese vive atado al ciclo del fragment y no al de la vista: así la
     * descarga se aborta en el momento en que el usuario abandona la pantalla,
     * y el diálogo de progreso nunca intenta actualizarse sobre una vista muerta.
     */
    private val workScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    /** Posts al hilo principal: el progreso llega desde Dispatchers.IO. */
    private val mainHandler = Handler(Looper.getMainLooper())

    /** Igual que el resto de pantallas de settings del proyecto: carga el XML acá. */
    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        addPreferencesFromResource(R.xml.pref_dj_ia)
    }

    override fun invalidateSettings() {
        if (PreferenceUtil.scenePlaybackCaptureEnabled &&
            !code.name.monkey.retromusic.service.scene.AmbientSceneRuntime.hasPlaybackProjection()
        ) {
            PreferenceUtil.scenePlaybackCaptureEnabled = false
            findPreference<androidx.preference.TwoStatePreference>("scene_playback_capture_enabled")?.isChecked = false
            PlaybackCaptureService.stop(requireContext())
        }
        updatePackStatus()
        updateFallbackStatus()

        findPreference<Preference>(KEY_STATUS)?.isSelectable = false
        findPreference<Preference>(KEY_NOTE)?.isSelectable = false
        findPreference<Preference>(KEY_FALLBACK_STATUS)?.isSelectable = false

        findPreference<Preference>("scene_ambient_enabled")?.setOnPreferenceChangeListener { _, value ->
            if (value == true) {
                findPreference<androidx.preference.TwoStatePreference>("scene_playback_capture_enabled")?.isChecked = false
                clearPlaybackCapture()
            }
            if (value == true && androidx.core.content.ContextCompat.checkSelfPermission(
                    requireContext(), android.Manifest.permission.RECORD_AUDIO
                ) != android.content.pm.PackageManager.PERMISSION_GRANTED
            ) {
                sceneMicPermissionLauncher.launch(android.Manifest.permission.RECORD_AUDIO)
            }
            Handler(Looper.getMainLooper()).post {
                code.name.monkey.retromusic.service.scene.AmbientSceneRuntime.reevaluate()
            }
            true
        }

        findPreference<Preference>("scene_playback_capture_enabled")?.setOnPreferenceChangeListener { _, value ->
            if (value != true) {
                clearPlaybackCapture()
                return@setOnPreferenceChangeListener true
            }
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                Toast.makeText(requireContext(), R.string.scene_playback_capture_unsupported, Toast.LENGTH_LONG).show()
                return@setOnPreferenceChangeListener false
            }
            val manager = requireContext().getSystemService(
                android.content.Context.MEDIA_PROJECTION_SERVICE
            ) as? MediaProjectionManager
            if (manager == null) {
                Toast.makeText(requireContext(), R.string.scene_playback_capture_denied, Toast.LENGTH_LONG).show()
                return@setOnPreferenceChangeListener false
            }
            findPreference<androidx.preference.TwoStatePreference>("scene_ambient_enabled")?.isChecked = false
            clearPlaybackCapture()
            scenePlaybackCaptureLauncher.launch(manager.createScreenCaptureIntent())
            false
        }

        findPreference<Preference>(KEY_SCENE_SEARCH_LIBRARY)?.setOnPreferenceClickListener {
            findActivityNavController(R.id.fragment_container).navigate(R.id.action_search)
            true
        }

        findPreference<Preference>(KEY_SCENE_FAVORITES)?.setOnPreferenceClickListener {
            findActivityNavController(R.id.fragment_container).navigate(
                R.id.detailListFragment,
                bundleOf(EXTRA_PLAYLIST_TYPE to FAVOURITES)
            )
            true
        }

        findPreference<Preference>(KEY_DOWNLOAD)?.setOnPreferenceClickListener {
            if (!packManager.isDownloading) startDownload()
            true
        }

        findPreference<Preference>(KEY_VALIDATE)?.setOnPreferenceClickListener {
            validateInstalledPack()
            true
        }

        findPreference<Preference>(KEY_FALLBACK_DOWNLOAD)?.setOnPreferenceClickListener {
            if (!packManager.isDownloading) startFallbackDownload()
            true
        }

        findPreference<Preference>(KEY_DELETE)?.setOnPreferenceClickListener {
            confirmDelete()
            true
        }

        // DJ-D4 — Modo Cápsula: exportar / importar JSON local (sin nube, sin ZIP, sin baúl).
        findPreference<Preference>(DJ_CAPSULA_EXPORT)?.setOnPreferenceClickListener {
            startExportCapsule()
            true
        }

        findPreference<Preference>(DJ_CAPSULA_IMPORT)?.setOnPreferenceClickListener {
            startImportCapsule()
            true
        }

        // DJ-A4 — Umbrales de silencio e intro/outro (solo metadata; nunca recorta audio).
        findPreference<Preference>(DJ_A4_THRESHOLD_DB)?.setOnPreferenceClickListener {
            editA4IntPreference(
                key = DJ_A4_THRESHOLD_DB,
                titleRes = R.string.dj_a4_threshold_title,
                current = PreferenceUtil.djA4ThresholdDb,
                min = -100,
                max = 0
            )
            true
        }

        findPreference<Preference>(DJ_A4_MIN_SILENCE_MS)?.setOnPreferenceClickListener {
            editA4IntPreference(
                key = DJ_A4_MIN_SILENCE_MS,
                titleRes = R.string.dj_a4_min_silence_title,
                current = PreferenceUtil.djA4MinSilenceMs,
                min = 0,
                max = 10_000
            )
            true
        }

        setupAudioAi()
        setupLibraryHealth()
        setupNvidiaAi()
        setupCloudAiProvider()
        setupElevenLabs()
    }

    /**
     * DJ-A4 — Diálogo de edición numérica para una preferencia (umbral dBFS o ms).
     * Valida el rango y guarda vía [PreferenceUtil]; si el valor es inválido, avisa y no guarda.
     */
    private fun editA4IntPreference(key: String, titleRes: Int, current: Int, min: Int, max: Int) {
        val ctx = context ?: return
        val input = EditText(ctx).apply {
            inputType = if (min < 0) {
                InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_SIGNED
            } else {
                InputType.TYPE_CLASS_NUMBER
            }
            setText(current.toString())
            setSelection(text.length)
        }
        val pad = (resources.displayMetrics.density * 24).toInt()
        val container = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, 0)
            addView(input)
        }
        MaterialAlertDialogBuilder(ctx)
            .setTitle(titleRes)
            .setView(container)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                val value = input.text.toString().toIntOrNull()
                if (value == null || value < min || value > max) {
                    ctx.showToast(ctx.getString(R.string.dj_a4_invalid_value, min, max))
                } else {
                    when (key) {
                        DJ_A4_THRESHOLD_DB -> PreferenceUtil.djA4ThresholdDb = value
                        DJ_A4_MIN_SILENCE_MS -> PreferenceUtil.djA4MinSilenceMs = value
                    }
                    invalidateSettings()
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
            .colorButtons()
    }

    /** Abre el selector de guardado (SAF) para exportar la cápsula DJ. */
    private fun startExportCapsule() {
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "application/json"
            putExtra(Intent.EXTRA_TITLE, CAPSULE_FILE_NAME)
            addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        exportCapsuleLauncher.launch(intent)
    }

    /** Abre el selector de apertura (SAF) para importar la cápsula DJ. */
    private fun startImportCapsule() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "application/json"
            // Mismo extra que usa SAFUtil para mostrar ubicaciones avanzadas.
            putExtra("android.content.extra.SHOW_ADVANCED", true)
        }
        importCapsuleLauncher.launch(intent)
    }

    /**
     * Resumen legible de lo que se importó. El perfil de gustos es solo informativo:
     * al importar no se recrean play_events ni se toca el baúl privado (Regla 8).
     */
    private fun resumenImportado(model: CapsuleExport): String {
        val artistas = model.taste.topArtists.map { it.name }.joinToString(", ").takeIf { it.isNotEmpty() } ?: "—"
        val generos = model.taste.topGenres.map { it.name }.joinToString(", ").takeIf { it.isNotEmpty() } ?: "—"
        val detail = getString(
            R.string.dj_capsula_imported_detail,
            artistas,
            generos,
            model.taste.longestStreakDays
        )
        val sections = getString(
            R.string.dj_capsula_imported_sections,
            model.playlists.items.size,
            model.beforeAfter.entries.size
        )
        return "$detail\n$sections"
    }

    private fun mensajeError(reason: CapsuleInvalidReason): Int = when (reason) {
        CapsuleInvalidReason.NOT_JSON -> R.string.dj_capsula_error_not_json
        CapsuleInvalidReason.WRONG_APP -> R.string.dj_capsula_error_wrong_app
        CapsuleInvalidReason.UNSUPPORTED_SCHEMA -> R.string.dj_capsula_error_schema
        CapsuleInvalidReason.VAULT_FORBIDDEN -> R.string.dj_capsula_error_vault_forbidden
        CapsuleInvalidReason.MISSING_FIELDS -> R.string.dj_capsula_error_missing_fields
    }

    /** DJ-D2 — abre el scanner adicional de solo lectura de la biblioteca. */
    private fun setupLibraryHealth() {
        findPreference<Preference>(KEY_LIBRARY_HEALTH_OPEN)?.setOnPreferenceClickListener {
            startActivity(
                code.name.monkey.retromusic.activities.LibraryHealthActivity.intent(
                    requireContext()
                )
            )
            true
        }
    }

    /**
     * C2 — descarga del modelo de clasificación de audio.
     *
     * MediaPipe Tasks Audio exige API 28, así que en Android 7/8 ocultamos la sección
     * completa: bajar 4 MB de un modelo que nunca se va a poder usar es regalar espacio.
     */
    private fun setupAudioAi() {
        val supported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P
        findPreference<PreferenceCategory>(KEY_CATEGORY_AUDIO_AI)?.isVisible = supported
        for (key in listOf(KEY_AUDIO_STATUS, KEY_AUDIO_DOWNLOAD, KEY_AUDIO_VALIDATE, KEY_AUDIO_REMOVE)) {
            findPreference<Preference>(key)?.isVisible = supported
        }

        if (!supported) return

        updateAudioAiStatus()
        findPreference<Preference>(KEY_AUDIO_DOWNLOAD)?.setOnPreferenceClickListener {
            if (!audioModelDownloader.isDownloading) startAudioAiDownload()
            true
        }
        findPreference<Preference>(KEY_AUDIO_VALIDATE)?.setOnPreferenceClickListener {
            validateAudioModel()
            true
        }
        findPreference<Preference>(KEY_AUDIO_REMOVE)?.setOnPreferenceClickListener {
            confirmAudioAiDelete()
            true
        }
    }

    private fun setupNvidiaAi() {
        val preference = findPreference<Preference>(KEY_NVIDIA_AI) ?: return
        updateNvidiaAiStatus(preference)
        preference.setOnPreferenceClickListener {
            configureNvidiaAiKey()
            true
        }
    }

    private fun setupCloudAiProvider() {
        val preference = findPreference<Preference>(KEY_CLOUD_AI_PROVIDER) ?: return
        updateCloudAiProviderStatus(preference)
        preference.setOnPreferenceClickListener {
            showCloudAiProviderSelector()
            true
        }
    }

    private fun updateCloudAiProviderStatus(preference: Preference) {
        val settings = aiProviderSettingsStore.snapshot()
        preference.summary = when {
            settings.provider == AiProviderId.NVIDIA -> getString(R.string.cloud_ai_provider_nvidia_summary)
            settings.enabled && settings.consent -> getString(
                R.string.cloud_ai_provider_configured,
                settings.provider.displayName
            )
            else -> getString(R.string.cloud_ai_provider_disabled, settings.provider.displayName)
        }
    }

    private fun showCloudAiProviderSelector() {
        val ctx = context ?: return
        val providers = AiProviderId.entries
        MaterialAlertDialogBuilder(ctx)
            .setTitle(R.string.cloud_ai_provider_select)
            .setItems(providers.map { it.displayName }.toTypedArray()) { _, which ->
                val provider = providers[which]
                if (provider == AiProviderId.NVIDIA) {
                    aiProviderSettingsStore.select(provider)
                    findPreference<Preference>(KEY_CLOUD_AI_PROVIDER)?.let(::updateCloudAiProviderStatus)
                } else {
                    showCloudAiProviderConfig(provider)
                }
            }
            .setNegativeButton(R.string.action_cancel, null)
            .show()
            .colorButtons()
    }

    private fun showCloudAiProviderConfig(provider: AiProviderId) {
        val ctx = context ?: return
        val current = aiProviderSettingsStore.snapshot()
        val keyInput = EditText(ctx).apply {
            hint = getString(R.string.cloud_ai_provider_key_hint)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            setSingleLine(true)
        }
        val modelInput = EditText(ctx).apply {
            hint = getString(R.string.cloud_ai_provider_model_hint)
            setSingleLine(true)
            setText(if (current.provider == provider) current.model else provider.defaultModel)
        }
        val accountInput = EditText(ctx).apply {
            hint = getString(R.string.cloud_ai_provider_account_hint)
            setSingleLine(true)
            setText(if (current.provider == provider) current.accountId else "")
            visibility = if (provider.requiresAccountId) android.view.View.VISIBLE else android.view.View.GONE
        }
        val container = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            val padding = resources.getDimensionPixelSize(R.dimen.pref_title_padding)
            setPadding(padding, padding, padding, padding)
            addView(keyInput)
            addView(modelInput)
            addView(accountInput)
        }
        val dialog = MaterialAlertDialogBuilder(ctx)
            .setTitle(provider.displayName)
            .setMessage(R.string.cloud_ai_provider_config_message)
            .setView(container)
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(R.string.cloud_ai_provider_save, null)
        if (aiProviderKeyStore.has(provider)) {
            dialog.setNeutralButton(R.string.cloud_ai_provider_remove) { _, _ ->
                aiProviderKeyStore.clear(provider)
                aiProviderSettingsStore.select(provider)
                findPreference<Preference>(KEY_CLOUD_AI_PROVIDER)?.let(::updateCloudAiProviderStatus)
            }
        }
        dialog.show().apply {
            getButton(android.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val key = keyInput.text.toString()
                val model = modelInput.text.toString().trim()
                val accountId = accountInput.text.toString().trim()
                when {
                    key.isBlank() -> keyInput.error = getString(R.string.cloud_ai_provider_key_required)
                    model.isBlank() -> modelInput.error = getString(R.string.cloud_ai_provider_model_required)
                    provider.requiresAccountId && accountId.isBlank() ->
                        accountInput.error = getString(R.string.cloud_ai_provider_account_required)
                    else -> {
                        try {
                            aiProviderKeyStore.set(provider, key)
                            aiProviderSettingsStore.configure(provider, model, accountId)
                            dismiss()
                            showCloudAiConsent(provider)
                        } catch (e: Exception) {
                            keyInput.error = getString(
                                R.string.cloud_ai_provider_error,
                                e.javaClass.simpleName
                            )
                        }
                    }
                }
            }
        }.colorButtons()
    }

    private fun showCloudAiConsent(provider: AiProviderId) {
        val ctx = context ?: return
        MaterialAlertDialogBuilder(ctx)
            .setTitle(R.string.cloud_ai_provider_consent_title)
            .setMessage(getString(R.string.cloud_ai_provider_consent_message, provider.displayName))
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(R.string.cloud_ai_provider_activate) { _, _ ->
                aiProviderSettingsStore.setEnabled(true, consent = true)
                findPreference<Preference>(KEY_CLOUD_AI_PROVIDER)?.let(::updateCloudAiProviderStatus)
                showToast(R.string.cloud_ai_provider_activated, Toast.LENGTH_LONG)
            }
            .show()
            .colorButtons()
    }

    private fun updateNvidiaAiStatus(preference: Preference) {
        preference.summary = getString(
            if (nvidiaAiKeyProvider.hasApiKey()) {
                R.string.nvidia_ai_key_configured
            } else {
                R.string.nvidia_ai_key_not_configured
            }
        )
    }

    private fun configureNvidiaAiKey() {
        val ctx = context ?: return
        val keyInput = EditText(ctx).apply {
            hint = getString(R.string.nvidia_ai_key_hint)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            setSingleLine(true)
        }
        val container = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            val padding = resources.getDimensionPixelSize(R.dimen.pref_title_padding)
            setPadding(padding, padding, padding, padding)
            addView(keyInput)
        }
        val dialog = MaterialAlertDialogBuilder(ctx)
            .setTitle(R.string.nvidia_ai_title)
            .setMessage(R.string.nvidia_ai_key_dialog)
            .setView(container)
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(R.string.nvidia_ai_key_save, null)
        if (nvidiaAiKeyProvider.hasApiKey()) {
            dialog.setNeutralButton(R.string.nvidia_ai_key_remove) { _, _ ->
                confirmRemoveNvidiaAiKey()
            }
        }
        dialog.show().apply {
            getButton(android.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val value = keyInput.text.toString()
                if (value.isBlank()) {
                    keyInput.error = getString(R.string.nvidia_ai_key_required)
                    return@setOnClickListener
                }
                try {
                    nvidiaAiKeyProvider.apiKey = value
                    showToast(R.string.nvidia_ai_key_saved, Toast.LENGTH_LONG)
                    dismiss()
                    findPreference<Preference>(KEY_NVIDIA_AI)?.let(::updateNvidiaAiStatus)
                } catch (e: Exception) {
                    keyInput.error = getString(
                        R.string.nvidia_ai_key_save_failed,
                        e.message ?: e.javaClass.simpleName
                    )
                }
            }
        }.colorButtons()
    }

    private fun confirmRemoveNvidiaAiKey() {
        val ctx = context ?: return
        MaterialAlertDialogBuilder(ctx)
            .setTitle(R.string.nvidia_ai_key_remove)
            .setMessage(R.string.nvidia_ai_key_remove_confirm)
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                try {
                    nvidiaAiKeyProvider.clear()
                    showToast(R.string.nvidia_ai_key_removed, Toast.LENGTH_LONG)
                    findPreference<Preference>(KEY_NVIDIA_AI)?.let(::updateNvidiaAiStatus)
                } catch (e: Exception) {
                    showToast(
                        getString(R.string.nvidia_ai_key_save_failed, e.message ?: "?"),
                        Toast.LENGTH_LONG
                    )
                }
            }
            .show()
            .colorButtons()
    }

    // ═══════════════════════════════════════════════════════════════════════════════
    // DJ-V-C — ElevenLabs (opt-in, API de nube)
    // ═══════════════════════════════════════════════════════════════════════════════

    private fun setupElevenLabs() {
        // Switch de opt-in: manejado por el framework de preferencias (default false).
        findPreference<Preference>(KEY_ELEVENLABS_ENABLED)?.let { p ->
            p.summary = getString(R.string.dj_voice_el_elevenlabs_summary)
        }

        // API Key: abrir diálogo de texto al hacer clic.
        val keyPref = findPreference<Preference>(KEY_ELEVENLABS_API_KEY) ?: return
        updateElevenLabsKeyStatus(keyPref)
        keyPref.setOnPreferenceClickListener {
            configureElevenLabsKey()
            true
        }

        // Voice ID: abrir diálogo de texto al hacer clic.
        val voicePref = findPreference<Preference>(KEY_ELEVENLABS_VOICE_ID) ?: return
        updateElevenLabsVoiceStatus(voicePref)
        voicePref.setOnPreferenceClickListener {
            configureElevenLabsVoiceId()
            true
        }
    }

    private fun updateElevenLabsKeyStatus(preference: Preference) {
        preference.summary = getString(
            if (elevenLabsKeyProvider.hasKey()) {
                R.string.dj_voice_el_api_key_configured
            } else {
                R.string.dj_voice_el_api_key_not_configured
            }
        )
    }

    private fun updateElevenLabsVoiceStatus(preference: Preference) {
        val voiceId = elevenLabsKeyProvider.voiceId
        preference.summary = if (voiceId.isNotBlank()) {
            getString(R.string.dj_voice_el_voice_id_configured, voiceId)
        } else {
            getString(R.string.dj_voice_el_voice_id_default)
        }
    }

    private fun configureElevenLabsKey() {
        val ctx = context ?: return
        val keyInput = EditText(ctx).apply {
            hint = getString(R.string.dj_voice_el_api_key_hint)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            setSingleLine(true)
        }
        val container = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            val padding = resources.getDimensionPixelSize(R.dimen.pref_title_padding)
            setPadding(padding, padding, padding, padding)
            addView(keyInput)
        }
        val dialog = MaterialAlertDialogBuilder(ctx)
            .setTitle(R.string.dj_voice_el_api_key_dialog_title)
            .setMessage(getString(R.string.dj_voice_el_api_key_dialog_message) +
                "\n\n" + getString(R.string.dj_voice_el_cloud_warning))
            .setView(container)
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(R.string.dj_voice_el_api_key_save, null)
        if (elevenLabsKeyProvider.hasKey()) {
            dialog.setNeutralButton(R.string.dj_voice_el_api_key_remove) { _, _ ->
                confirmRemoveElevenLabsKey()
            }
        }
        dialog.show().apply {
            getButton(android.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val value = keyInput.text.toString()
                if (value.isBlank()) {
                    keyInput.error = getString(R.string.dj_voice_el_api_key_required)
                    return@setOnClickListener
                }
                try {
                    elevenLabsKeyProvider.apiKey = value
                    showToast(R.string.dj_voice_el_api_key_saved, Toast.LENGTH_LONG)
                    dismiss()
                    findPreference<Preference>(KEY_ELEVENLABS_API_KEY)?.let(::updateElevenLabsKeyStatus)
                } catch (e: Exception) {
                    keyInput.error = getString(
                        R.string.dj_voice_el_api_key_save_failed,
                        e.message ?: e.javaClass.simpleName
                    )
                }
            }
        }.colorButtons()
    }

    private fun confirmRemoveElevenLabsKey() {
        val ctx = context ?: return
        MaterialAlertDialogBuilder(ctx)
            .setTitle(R.string.dj_voice_el_api_key_remove)
            .setMessage(R.string.dj_voice_el_api_key_remove_confirm)
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                try {
                    elevenLabsKeyProvider.clear()
                    showToast(R.string.dj_voice_el_api_key_removed, Toast.LENGTH_LONG)
                    findPreference<Preference>(KEY_ELEVENLABS_API_KEY)?.let(::updateElevenLabsKeyStatus)
                    findPreference<Preference>(KEY_ELEVENLABS_VOICE_ID)?.let(::updateElevenLabsVoiceStatus)
                } catch (e: Exception) {
                    showToast(
                        getString(R.string.dj_voice_el_api_key_save_failed, e.message ?: "?"),
                        Toast.LENGTH_LONG
                    )
                }
            }
            .show()
            .colorButtons()
    }

    private fun configureElevenLabsVoiceId() {
        val ctx = context ?: return
        val voiceInput = EditText(ctx).apply {
            hint = getString(R.string.dj_voice_el_voice_id_hint)
            inputType = InputType.TYPE_CLASS_TEXT
            setSingleLine(true)
            elevenLabsKeyProvider.voiceId.takeIf { it.isNotBlank() }?.let { setText(it) }
        }
        val container = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            val padding = resources.getDimensionPixelSize(R.dimen.pref_title_padding)
            setPadding(padding, padding, padding, padding)
            addView(voiceInput)
        }
        MaterialAlertDialogBuilder(ctx)
            .setTitle(R.string.dj_voice_el_voice_id_title)
            .setMessage(getString(R.string.dj_voice_el_voice_id_summary))
            .setView(container)
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(android.R.string.ok, null)
            .show()
            .apply {
                getButton(android.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                    val value = voiceInput.text.toString().trim()
                    elevenLabsKeyProvider.voiceId = value
                    showToast(R.string.dj_voice_el_api_key_saved, Toast.LENGTH_LONG)
                    dismiss()
                    findPreference<Preference>(KEY_ELEVENLABS_VOICE_ID)?.let(::updateElevenLabsVoiceStatus)
                }
            }
            .colorButtons()
    }

    private fun updateAudioAiStatus() {
        val status = findPreference<Preference>(KEY_AUDIO_STATUS) ?: return
        val installed = audioModelDownloader.installed()
        status.summary = if (installed != null) {
            getString(R.string.audio_ai_installed, installed.length() / MB)
        } else {
            getString(R.string.audio_ai_not_installed)
        }
    }

    private fun validateAudioModel() {
        if (!isAdded) return
        showToast(R.string.audio_ai_validating, Toast.LENGTH_SHORT)
        workScope.launch {
            try {
                val result = audioModelDownloader.validateInstalled()
                if (!isAdded) return@launch
                val message = when (result.issue) {
                    AudioModelValidationIssue.NONE -> R.string.audio_ai_valid
                    AudioModelValidationIssue.MISSING -> R.string.audio_ai_invalid_missing
                    AudioModelValidationIssue.SIZE_MISMATCH -> R.string.audio_ai_invalid_size
                    AudioModelValidationIssue.INVALID_HEADER -> R.string.audio_ai_invalid_header
                    AudioModelValidationIssue.CHECKSUM_MISMATCH -> R.string.audio_ai_invalid_checksum
                }
                showToast(message, Toast.LENGTH_LONG)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                if (isAdded) showToast(R.string.audio_ai_validation_error, Toast.LENGTH_LONG)
            }
        }
    }

    private fun startAudioAiDownload() {
        val ctx = context ?: return
        val progressBar = ProgressBar(ctx, null, android.R.attr.progressBarStyleHorizontal).apply {
            isIndeterminate = false
            max = 100
            setPadding(48, 48, 48, 24)
        }
        val dialog = MaterialAlertDialogBuilder(ctx)
            .setTitle(R.string.audio_ai_title)
            .setMessage(R.string.audio_ai_note)
            .setView(progressBar)
            .setCancelable(false)
            .show()
            .colorButtons()
        val title = getString(R.string.task_model_audio_title)
        val runningDetail = getString(R.string.task_state_running)
        val task = TaskCenter.start(
            kind = TaskKind.MODEL,
            title = title,
            detail = runningDetail,
            canPause = true
        )
        notifyTaskProgress(task, title, runningDetail)
        workScope.launch {
            try {
                // El progreso llega desde Dispatchers.IO: la UI va al hilo principal.
                var lastPercent = -1
                val result = audioModelDownloader.download(task = task) { fraction ->
                    val percent = (fraction * 100).toInt().coerceIn(0, 100)
                    mainHandler.post {
                        if (!task.isActive) return@post
                        progressBar.progress = percent
                        if (percent != lastPercent) {
                            lastPercent = percent
                            notifyTaskProgress(task, title, runningDetail, percent)
                        }
                    }
                }
                dialog.dismiss()
                if (result.isSuccess) {
                    val detail = getString(R.string.audio_ai_downloaded)
                    task.complete(detail)
                    notifyTaskResult(task, title, detail)
                    showToast(R.string.audio_ai_downloaded, Toast.LENGTH_LONG)
                    recordActivity(AppActivityKind.MODEL_DOWNLOAD_COMPLETED)
                } else if (!task.isCancelled) {
                    val message = result.exceptionOrNull()?.message ?: "?"
                    val detail = getString(R.string.audio_ai_download_error, message)
                    task.fail(detail)
                    notifyTaskResult(task, title, detail)
                    showToast(detail, Toast.LENGTH_LONG)
                    recordActivity(AppActivityKind.MODEL_DOWNLOAD_FAILED)
                }
                updateAudioAiStatus()
            } finally {
                // Si la pantalla se destruyó y canceló el scope, la tarea no queda "En curso".
                if (task.isActive) {
                    val detail = context?.getString(R.string.task_interrupted).orEmpty()
                    task.fail(detail)
                    notifyTaskResult(task, title, detail)
                } else if (task.isCancelled) {
                    notifyTaskResult(task, title, context?.getString(R.string.task_state_cancelled).orEmpty())
                }
                dialog.dismiss()
            }
        }
    }

    private fun confirmAudioAiDelete() {
        val ctx = context ?: return
        MaterialAlertDialogBuilder(ctx)
            .setTitle(R.string.audio_ai_remove)
            .setMessage(R.string.audio_ai_delete_confirm)
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                if (audioModelDownloader.delete()) {
                    showToast(R.string.audio_ai_removed, Toast.LENGTH_LONG)
                }
                updateAudioAiStatus()
            }
            .show()
            .colorButtons()
    }

    private fun validateInstalledPack() {
        if (!isAdded) return
        showToast(R.string.dj_ia_pack_validating, Toast.LENGTH_SHORT)
        workScope.launch {
            try {
                val result = packManager.validateInstalledPack()
                if (!isAdded) return@launch
                val message = when (result.issue) {
                    GgufValidationIssue.NONE -> R.string.dj_ia_pack_valid
                    GgufValidationIssue.MISSING -> R.string.dj_ia_pack_invalid_missing
                    GgufValidationIssue.SIZE_MISMATCH -> R.string.dj_ia_pack_invalid_size
                    GgufValidationIssue.INVALID_HEADER -> R.string.dj_ia_pack_invalid_header
                    GgufValidationIssue.CHECKSUM_MISMATCH -> R.string.dj_ia_pack_invalid_checksum
                }
                showToast(message, Toast.LENGTH_LONG)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                if (isAdded) showToast(R.string.dj_ia_pack_validation_error, Toast.LENGTH_LONG)
            }
        }
    }

    /** Muestra qué pack hay instalado y cuánto ocupa, sin cargar el modelo. */
    private fun updatePackStatus() {
        val status = findPreference<Preference>(KEY_STATUS) ?: return
        val installed = packManager.installedPack()
        status.summary = if (installed != null) {
            getString(R.string.dj_ia_pack_installed, installed.name, installed.length() / MB)
        } else {
            getString(R.string.dj_ia_pack_not_installed)
        }
    }

    private fun startDownload() {
        val ctx = context ?: return
        if (PreferenceUtil.djIaPackWifiOnly && !packManager.isOnWifiOrEthernet()) {
            showToast(R.string.dj_ia_pack_wifi_required, Toast.LENGTH_LONG)
            return
        }
        val progressBar = ProgressBar(ctx, null, android.R.attr.progressBarStyleHorizontal).apply {
            isIndeterminate = false
            max = 100
            setPadding(48, 48, 48, 24)
        }
        val dialog = MaterialAlertDialogBuilder(ctx)
            .setTitle(R.string.dj_ia_pack_title)
            .setMessage(R.string.dj_ia_pack_downloading_wait)
            .setView(progressBar)
            .setCancelable(false)
            .show()
            .colorButtons()
        progressDialog = dialog

        // Aviso de espacio ANTES de empezar: bajar 1 GB para a la mitad es mala UX.
        val free = packManager.availableBytes()
        if (free > 0 && free < LlmPackConfig.PRIMARY_SIZE) {
            dialog.dismiss()
            if (progressDialog === dialog) progressDialog = null
            showToast(
                getString(R.string.dj_ia_pack_error, "espacio insuficiente"),
                Toast.LENGTH_LONG
            )
            return
        }

        val title = getString(R.string.task_model_llm_primary_title)
        val runningDetail = getString(R.string.task_state_running)
        val task = TaskCenter.start(
            kind = TaskKind.MODEL,
            title = title,
            detail = runningDetail,
            canPause = true
        )
        notifyTaskProgress(task, title, runningDetail)
        workScope.launch {
            try {
                var lastPercent = -1
                val result = packManager.downloadPack(
                    url = LlmPackConfig.PRIMARY_URL,
                    task = task,
                    onProgress = { fraction ->
                        // El callback llega desde Dispatchers.IO: la UI va al hilo principal.
                        val percent = (fraction * 100).toInt().coerceIn(0, 100)
                        mainHandler.post {
                            if (!task.isActive) return@post
                            progressBar.progress = percent
                            if (percent != lastPercent) {
                                lastPercent = percent
                                notifyTaskProgress(task, title, runningDetail, percent)
                            }
                        }
                    },
                    expectedSize = LlmPackConfig.PRIMARY_SIZE,
                    expectedSha256 = LlmPackConfig.PRIMARY_SHA256,
                    targetName = LlmPackConfig.PRIMARY_FILE
                )
                // workScope ya vive en el hilo principal: esto corre en Main.
                dialog.dismiss()
                if (progressDialog === dialog) progressDialog = null
                if (result.isSuccess) {
                    val detail = getString(R.string.dj_ia_pack_ok)
                    task.complete(detail)
                    notifyTaskResult(task, title, detail)
                    showToast(R.string.dj_ia_pack_ok, Toast.LENGTH_LONG)
                    recordActivity(AppActivityKind.MODEL_DOWNLOAD_COMPLETED)
                } else if (!task.isCancelled) {
                    val message = result.exceptionOrNull()?.message ?: "?"
                    val detail = getString(R.string.dj_ia_pack_error, message)
                    task.fail(detail)
                    notifyTaskResult(task, title, detail)
                    showToast(detail, Toast.LENGTH_LONG)
                    recordActivity(AppActivityKind.MODEL_DOWNLOAD_FAILED)
                }
                updatePackStatus()
            } finally {
                if (task.isActive) {
                    val detail = context?.getString(R.string.task_interrupted).orEmpty()
                    task.fail(detail)
                    notifyTaskResult(task, title, detail)
                } else if (task.isCancelled) {
                    notifyTaskResult(task, title, context?.getString(R.string.task_state_cancelled).orEmpty())
                }
                dialog.dismiss()
                if (progressDialog === dialog) progressDialog = null
            }
        }
    }

    /** Estado del pack compacto 0.5B (DJ-LLM-B), sin cargarlo en memoria. */
    private fun updateFallbackStatus() {
        val status = findPreference<Preference>(KEY_FALLBACK_STATUS) ?: return
        val installed = packManager.installedFallbackPack()
        status.summary = if (installed != null) {
            getString(
                R.string.dj_ia_pack_fallback_installed,
                installed.name,
                installed.length() / MB
            )
        } else {
            getString(R.string.dj_ia_pack_fallback_not_installed)
        }
    }

    /**
     * DJ-LLM-B — descarga del pack compacto 0.5B.
     *
     * Mismo flujo que el pack principal (temporal + tamaño + SHA-256), pero
     * con las constantes FALLBACK_* (~469 MB). Sirve para equipos con poca RAM
     * y como respaldo automático de `LlmDjAdapter`.
     */
    private fun startFallbackDownload() {
        val ctx = context ?: return
        if (PreferenceUtil.djIaPackWifiOnly && !packManager.isOnWifiOrEthernet()) {
            showToast(R.string.dj_ia_pack_wifi_required, Toast.LENGTH_LONG)
            return
        }
        val progressBar = ProgressBar(ctx, null, android.R.attr.progressBarStyleHorizontal).apply {
            isIndeterminate = false
            max = 100
            setPadding(48, 48, 48, 24)
        }
        val dialog = MaterialAlertDialogBuilder(ctx)
            .setTitle(R.string.dj_ia_pack_fallback_download)
            .setMessage(R.string.dj_ia_pack_downloading_wait)
            .setView(progressBar)
            .setCancelable(false)
            .show()
            .colorButtons()
        progressDialog = dialog

        val free = packManager.availableBytes()
        if (free > 0 && free < LlmPackConfig.FALLBACK_SIZE) {
            dialog.dismiss()
            if (progressDialog === dialog) progressDialog = null
            showToast(
                getString(R.string.dj_ia_pack_error, "espacio insuficiente"),
                Toast.LENGTH_LONG
            )
            return
        }

        val title = getString(R.string.task_model_llm_fallback_title)
        val runningDetail = getString(R.string.task_state_running)
        val task = TaskCenter.start(
            kind = TaskKind.MODEL,
            title = title,
            detail = runningDetail,
            canPause = true
        )
        notifyTaskProgress(task, title, runningDetail)
        workScope.launch {
            try {
                var lastPercent = -1
                val result = packManager.downloadPack(
                    url = LlmPackConfig.FALLBACK_URL,
                    task = task,
                    onProgress = { fraction ->
                        val percent = (fraction * 100).toInt().coerceIn(0, 100)
                        mainHandler.post {
                            if (!task.isActive) return@post
                            progressBar.progress = percent
                            if (percent != lastPercent) {
                                lastPercent = percent
                                notifyTaskProgress(task, title, runningDetail, percent)
                            }
                        }
                    },
                    expectedSize = LlmPackConfig.FALLBACK_SIZE,
                    expectedSha256 = LlmPackConfig.FALLBACK_SHA256,
                    targetName = LlmPackConfig.FALLBACK_FILE
                )
                dialog.dismiss()
                if (progressDialog === dialog) progressDialog = null
                if (result.isSuccess) {
                    val detail = getString(R.string.dj_ia_pack_ok)
                    task.complete(detail)
                    notifyTaskResult(task, title, detail)
                    showToast(R.string.dj_ia_pack_ok, Toast.LENGTH_LONG)
                    recordActivity(AppActivityKind.MODEL_DOWNLOAD_COMPLETED)
                } else if (!task.isCancelled) {
                    val message = result.exceptionOrNull()?.message ?: "?"
                    val detail = getString(R.string.dj_ia_pack_error, message)
                    task.fail(detail)
                    notifyTaskResult(task, title, detail)
                    showToast(detail, Toast.LENGTH_LONG)
                    recordActivity(AppActivityKind.MODEL_DOWNLOAD_FAILED)
                }
                updatePackStatus()
                updateFallbackStatus()
            } finally {
                if (task.isActive) {
                    val detail = context?.getString(R.string.task_interrupted).orEmpty()
                    task.fail(detail)
                    notifyTaskResult(task, title, detail)
                } else if (task.isCancelled) {
                    notifyTaskResult(task, title, context?.getString(R.string.task_state_cancelled).orEmpty())
                }
                dialog.dismiss()
                if (progressDialog === dialog) progressDialog = null
            }
        }
    }

    private fun confirmDelete() {
        val ctx = context ?: return
        MaterialAlertDialogBuilder(ctx)
            .setTitle(R.string.dj_ia_pack_delete)
            .setMessage(R.string.dj_ia_pack_delete_confirm)
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                if (packManager.deletePack()) {
                    // Bajamos el modelo de memoria nativa: ya no existe el pack.
                    djAdapter.onBackground()
                    showToast(R.string.dj_ia_pack_deleted, Toast.LENGTH_LONG)
                }
                updatePackStatus()
            }
            .show()
            .colorButtons()
    }

    private fun notifyTaskProgress(task: TaskHandle, title: String, detail: String, progress: Int? = null) {
        taskNotifications.showProgress(
            task.id,
            title,
            detail,
            progress,
            openClass = activity?.javaClass
        )
    }

    private fun notifyTaskResult(task: TaskHandle, title: String, detail: String) {
        taskNotifications.showResult(task.id, title, detail, openClass = activity?.javaClass)
    }

    private suspend fun recordActivity(kind: AppActivityKind) {
        try {
            appActivityRepository.record(kind)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            android.util.Log.w(TAG, "Could not record in-app activity", e)
            showToast(R.string.app_activity_save_failed, Toast.LENGTH_LONG)
        }
    }

    /** Al salir de la pantalla liberamos la memoria nativa del modelo si estaba cargada. */
    override fun onDestroyView() {
        super.onDestroyView()
        // Aborta la descarga en curso: el .part queda para reanudar con Range al reintentar.
        workScope.cancel()
        if (progressDialog?.isShowing == true) {
            // La descarga queda abortada; el .part se conserva para reanudar al reintentar.
            progressDialog?.dismiss()
            progressDialog = null
        }
        djAdapter.onBackground()
    }

    private companion object {
        const val TAG = "DjIaSettingsFragment"
        const val KEY_STATUS = "dj_ia_pack_status"
        const val KEY_DOWNLOAD = "dj_ia_pack_download"
        const val KEY_VALIDATE = "dj_ia_pack_validate"
        const val KEY_DELETE = "dj_ia_pack_delete"
        const val KEY_FALLBACK_STATUS = "dj_ia_pack_fallback_status"
        const val KEY_FALLBACK_DOWNLOAD = "dj_ia_pack_fallback_download"
        const val KEY_NOTE = "dj_ia_note"

        // C2 — modelo de clasificación de audio.
        const val KEY_CATEGORY_AUDIO_AI = "audio_ai_category"
        const val KEY_AUDIO_STATUS = "audio_ai_status"
        const val KEY_AUDIO_DOWNLOAD = "audio_ai_download"
        const val KEY_AUDIO_VALIDATE = "audio_ai_validate"
        const val KEY_AUDIO_REMOVE = "audio_ai_remove"
        const val KEY_LIBRARY_HEALTH_OPEN = "library_health_open"
        const val KEY_NVIDIA_AI = "nvidia_ai_metadata"
        const val KEY_CLOUD_AI_PROVIDER = "cloud_ai_provider"
        const val KEY_SCENE_SEARCH_LIBRARY = "scene_search_library"
        const val KEY_SCENE_FAVORITES = "scene_favorites"

        // DJ-V-C — ElevenLabs (opt-in, API de nube).
        const val KEY_ELEVENLABS_ENABLED = "dj_voice_elevenlabs_enabled"
        const val KEY_ELEVENLABS_API_KEY = "dj_voice_elevenlabs_api_key"
        const val KEY_ELEVENLABS_VOICE_ID = "dj_voice_elevenlabs_voice_id"

        const val MB = 1024L * 1024L
    }
}