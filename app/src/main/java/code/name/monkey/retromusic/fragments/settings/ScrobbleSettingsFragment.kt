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

import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Toast
import androidx.preference.ListPreference
import androidx.preference.Preference
import code.name.monkey.appthemehelper.common.prefs.supportv7.ATESwitchPreference
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import code.name.monkey.retromusic.R
import code.name.monkey.retromusic.extensions.colorButtons
import code.name.monkey.retromusic.extensions.showToast
import code.name.monkey.retromusic.helper.MusicPlayerRemote
import code.name.monkey.retromusic.network.LastFmScrobbleService
import code.name.monkey.retromusic.network.LastFmSigner
import code.name.monkey.retromusic.repository.ScrobbleDispatcher
import code.name.monkey.retromusic.repository.ScrobbleQueueItem
import code.name.monkey.retromusic.repository.ScrobbleQueueRepository
import code.name.monkey.retromusic.service.scrobble.OtherAppScrobblePolicy
import code.name.monkey.retromusic.service.scrobble.OtherAppScrobbleService
import code.name.monkey.retromusic.service.scrobble.ScrobbleFailureKind
import code.name.monkey.retromusic.service.scrobble.ScrobbleService
import code.name.monkey.retromusic.util.PanoScrobblerDetector
import code.name.monkey.retromusic.util.ScrobbleKeyProvider
import code.name.monkey.retromusic.util.VaultNotificationMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.koin.android.ext.android.inject
import java.text.DateFormat
import java.util.Date

/**
 * E2/E3/E4 — Preferencias del scrobbling.
 *
 * El usuario carga sus propias credenciales: el token de ListenBrainz y la app de
 * Last.fm (api key + secret + sesión). Nada se hardcodea ni se loguea, y la
 * contraseña se usa una sola vez para obtener la session key.
 *
 * El baúl queda excluido salvo opt-in explícito con confirmación reforzada, porque
 * activarlo publica en la red social las canciones que el usuario guardó en privado.
 */
class ScrobbleSettingsFragment : AbsSettingsFragment() {

    private val keys by inject<ScrobbleKeyProvider>()
    private val queue by inject<ScrobbleQueueRepository>()
    private val lastFm by inject<LastFmScrobbleService>()
    private val dispatcher by inject<ScrobbleDispatcher>()

    /** Scope propio: se cancela al salir para no observar la cola con la vista muerta. */
    private val workScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        addPreferencesFromResource(R.xml.pref_scrobble)
    }

    override fun invalidateSettings() {
        bindSwitch(KEY_LB_ENABLED) { keys.listenBrainzEnabled = it }
        bindSwitch(KEY_LFM_ENABLED) { keys.lastFmEnabled = it }

        findPreference<Preference>(KEY_LB_TOKEN)?.setOnPreferenceClickListener {
            showTokenDialog()
            true
        }
        findPreference<Preference>(KEY_LB_USERNAME)?.setOnPreferenceClickListener {
            showUsernameDialog()
            true
        }
        findPreference<Preference>(KEY_LFM_API_KEY)?.setOnPreferenceClickListener {
            showSecretDialog(KEY_LFM_API_KEY, R.string.scrobble_lastfm_api_key)
            true
        }
        findPreference<Preference>(KEY_LFM_API_SECRET)?.setOnPreferenceClickListener {
            showSecretDialog(KEY_LFM_API_SECRET, R.string.scrobble_lastfm_api_secret)
            true
        }
        findPreference<Preference>(KEY_LFM_LOGIN)?.setOnPreferenceClickListener {
            showLoginDialog()
            true
        }

        // E1: scrobble de otras apps (MediaSessionManager + acceso a notificaciones)
        bindOtherAppsScrobble()

        bindVaultOptIn(
            KEY_VAULT_LB_OPT_IN,
            { keys.vaultListenBrainzScrobbleOptIn },
            { keys.vaultListenBrainzScrobbleOptIn = it },
            R.string.scrobble_vault_listenbrainz,
            R.string.scrobble_vault_confirm
        )
        bindVaultOptIn(
            KEY_VAULT_LFM_OPT_IN,
            { keys.vaultLastFmScrobbleOptIn },
            { keys.vaultLastFmScrobbleOptIn = it },
            R.string.scrobble_vault_lastfm,
            R.string.scrobble_vault_confirm
        )
        bindVaultOptIn(
            KEY_VAULT_PANO_OPT_IN,
            { keys.vaultPanoScrobbleOptIn },
            {
                keys.vaultPanoScrobbleOptIn = it
                MusicPlayerRemote.musicService?.refreshVaultPrivacyPresentation()
            },
            R.string.scrobble_vault_pano,
            R.string.scrobble_vault_pano_confirm
        )
        bindVaultNotificationMode()

        // E2/E3
        bindExtraSwitch(KEY_NOW_PLAYING, { keys.nowPlayingEnabled }, { keys.nowPlayingEnabled = it })
        bindExtraSwitch(KEY_LOVE_SYNC, { keys.loveSyncEnabled }, { keys.loveSyncEnabled = it })
        // E4
        findPreference<Preference>(KEY_PENDING)?.setOnPreferenceClickListener {
            showPendingDialog()
            true
        }
        // J6
        findPreference<Preference>(KEY_LB_REVOKE)?.setOnPreferenceClickListener {
            confirmRevoke(ScrobbleService.LISTENBRAINZ)
            true
        }
        findPreference<Preference>(KEY_LFM_REVOKE)?.setOnPreferenceClickListener {
            confirmRevoke(ScrobbleService.LASTFM)
            true
        }

        findPreference<Preference>(KEY_DISCARD)?.setOnPreferenceClickListener {
            confirmDiscard()
            true
        }
        findPreference<Preference>(KEY_CLEAR)?.setOnPreferenceClickListener {
            confirmClear()
            true
        }

        refreshSummaries()
        observePending()
    }

    /** Engancha un switch a un valor del [ScrobbleKeyProvider] sin persistir por su cuenta. */
    private fun bindSwitch(key: String, onToggle: (Boolean) -> Unit) {
        val preference = findPreference<ATESwitchPreference>(key) ?: return
        preference.isChecked = when (key) {
            KEY_LB_ENABLED -> keys.listenBrainzEnabled
            else -> keys.lastFmEnabled
        }
        // Devolvemos false: quien guarda el valor es el key provider, no SharedPreferences.
        preference.setOnPreferenceChangeListener { _, newValue ->
            val enabled = newValue as Boolean
            onToggle(enabled)
            // E1: si se activa el scrobbling nativo y hay riesgo de doble scrobble
            // (Pano instalado + nativo activo), mostrar aviso una sola vez.
            if (enabled && key in listOf(KEY_LB_ENABLED, KEY_LFM_ENABLED)) {
                showDoubleScrobbleWarningIfNeeded()
                // J6: reanudar tras una pausa pide confirmar la cola acumulada.
                confirmResumeIfNeeded(
                    if (key == KEY_LB_ENABLED) ScrobbleService.LISTENBRAINZ else ScrobbleService.LASTFM
                )
            }
            false
        }
    }

    /** E1 — opt-in para scrobblear otras apps; pide «Acceso a notificaciones» si falta. */
    private fun bindOtherAppsScrobble() {
        val switch = findPreference<ATESwitchPreference>(KEY_OTHER_APPS_ENABLED)
        if (switch != null) {
            switch.isChecked = keys.otherAppsScrobbleEnabled
            switch.setOnPreferenceChangeListener { preference, newValue ->
                val enabled = newValue as Boolean
                keys.otherAppsScrobbleEnabled = enabled
                preference.isChecked = enabled
                if (enabled && !OtherAppScrobblePolicy.isNotificationListenerEnabled(requireContext())) {
                    promptNotificationAccess()
                }
                requestListenerRebind()
                if (enabled) showDoubleScrobbleWarningIfNeeded()
                refreshOtherAppsSummary()
                false
            }
        }
        findPreference<Preference>(KEY_OTHER_APPS_ACCESS)?.setOnPreferenceClickListener {
            openNotificationAccessSettings()
            true
        }
        refreshOtherAppsSummary()
    }

    private fun refreshOtherAppsSummary() {
        findPreference<Preference>(KEY_OTHER_APPS_ACCESS)?.summary = getString(
            if (OtherAppScrobblePolicy.isNotificationListenerEnabled(requireContext())) {
                R.string.scrobble_other_apps_access_granted
            } else {
                R.string.scrobble_other_apps_access_missing
            }
        )
    }

    private fun requestListenerRebind() {
        runCatching {
            NotificationListenerService.requestRebind(
                ComponentName(requireContext(), OtherAppScrobbleService::class.java)
            )
        }
    }

    private fun openNotificationAccessSettings() {
        runCatching {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        }.onFailure {
            showToast(R.string.scrobble_other_apps_access_error, Toast.LENGTH_LONG)
        }
    }

    private fun promptNotificationAccess() {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.scrobble_other_apps_access_title)
            .setMessage(R.string.scrobble_other_apps_access_message)
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(R.string.scrobble_other_apps_access_open) { _, _ ->
                openNotificationAccessSettings()
            }
            .show()
            .colorButtons()
    }

    override fun onResume() {
        super.onResume()
        // Al volver de Ajustes del sistema, actualizar si ya se concedió el acceso.
        refreshOtherAppsSummary()
    }

    /** E1 — Muestra aviso de doble scrobble si Pano está instalado y el nativo está activo,
     *  salvo que el usuario ya haya indicado que lo sabe (avoidDoubleScrobble). */
    private fun showDoubleScrobbleWarningIfNeeded() {
        if (!keys.hasDoubleScrobbleRisk()) return
        val container = LinearLayout(requireContext()).apply {
            orientation = LinearLayout.VERTICAL
            val pad = resources.displayMetrics.density.toInt() * 16
            setPadding(pad, pad, pad, 0)
        }
        val dontShowAgain = android.widget.CheckBox(requireContext()).apply {
            text = getString(R.string.scrobble_double_avoid)
            isChecked = false
        }
        container.addView(dontShowAgain)
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.scrobble_double_warning_title)
            .setMessage(R.string.scrobble_double_warning_summary)
            .setView(container)
            .setNegativeButton(R.string.action_cancel) { _, _ ->
                // No activar scrobbling: revertir
                keys.avoidDoubleScrobble = false
            }
            .setPositiveButton(android.R.string.ok) { _, _ ->
                keys.avoidDoubleScrobble = dontShowAgain.isChecked
            }
            .show()
            .colorButtons()
    }

    private fun bindVaultOptIn(
        key: String,
        isEnabled: () -> Boolean,
        setEnabled: (Boolean) -> Unit,
        titleRes: Int,
        messageRes: Int
    ) {
        val preference = findPreference<ATESwitchPreference>(key) ?: return
        preference.isChecked = isEnabled()
        preference.setOnPreferenceChangeListener { _, newValue ->
            val enabled = newValue as Boolean
            if (!enabled) {
                setEnabled(false)
                preference.isChecked = false
            } else if (isEnabled()) {
                preference.isChecked = true
            } else {
                confirmVaultOptIn(preference, titleRes, messageRes, setEnabled)
            }
            false
        }
    }

    private fun bindVaultNotificationMode() {
        val preference = findPreference<ListPreference>(KEY_VAULT_NOTIFICATION_MODE) ?: return
        preference.value = keys.vaultNotificationMode.value
        preference.summary = notificationModeSummary(keys.vaultNotificationMode)
        preference.setOnPreferenceChangeListener { _, newValue ->
            val mode = VaultNotificationMode.from(newValue as? String)
            keys.vaultNotificationMode = mode
            preference.summary = notificationModeSummary(mode)
            MusicPlayerRemote.musicService?.refreshVaultPrivacyPresentation()
            true
        }
    }

    private fun notificationModeSummary(mode: VaultNotificationMode): String =
        getString(
            when (mode) {
                VaultNotificationMode.DISCREET -> R.string.vault_notification_mode_discreet_summary
                VaultNotificationMode.BALANCED -> R.string.vault_notification_mode_balanced_summary
                VaultNotificationMode.COMPLETE -> R.string.vault_notification_mode_complete_summary
            }
        )

    private fun confirmVaultOptIn(
        preference: ATESwitchPreference,
        titleRes: Int,
        messageRes: Int,
        setEnabled: (Boolean) -> Unit
    ) {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(titleRes)
            .setMessage(messageRes)
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                setEnabled(true)
                preference.isChecked = true
            }
            .show()
            .colorButtons()
    }

    private fun showTokenDialog() {
        showTextDialog(
            R.string.scrobble_lb_login_title,
            R.string.scrobble_lb_login_hint,
            keys.listenBrainzToken
        ) { value ->
            keys.listenBrainzToken = value
            refreshSummaries()
            showToast(R.string.scrobble_saved, Toast.LENGTH_SHORT)
        }
    }

    private fun showUsernameDialog() {
        showTextDialog(
            R.string.stats_remote_configure_user,
            null,
            keys.listenBrainzUsername
        ) { value ->
            keys.listenBrainzUsername = value
            refreshSummaries()
            showToast(R.string.scrobble_saved, Toast.LENGTH_SHORT)
        }
    }

    private fun showSecretDialog(which: String, titleRes: Int) {
        val current = when (which) {
            KEY_LFM_API_KEY -> keys.lastFmApiKey
            else -> keys.lastFmApiSecret
        }
        showTextDialog(titleRes, null, current) { value ->
            when (which) {
                KEY_LFM_API_KEY -> keys.lastFmApiKey = value
                else -> keys.lastFmApiSecret = value
            }
            refreshSummaries()
            showToast(R.string.scrobble_saved, Toast.LENGTH_SHORT)
        }
    }

    /**
     * Login de Last.fm: usuario + contraseña → `auth.getMobileSession` → session key.
     * La contraseña se usa una sola vez y NO se guarda en ningún lado.
     */
    private fun showLoginDialog() {
        val apiKey = keys.lastFmApiKey
        val apiSecret = keys.lastFmApiSecret
        if (apiKey.isBlank() || apiSecret.isBlank()) {
            showToast(R.string.scrobble_missing_config, Toast.LENGTH_LONG)
            return
        }
        val container = LinearLayout(requireContext()).apply {
            orientation = LinearLayout.VERTICAL
            val pad = resources.displayMetrics.density.toInt() * 16
            setPadding(pad, pad, pad, 0)
        }
        val userInput = EditText(requireContext()).apply {
            hint = getString(R.string.scrobble_lfm_username)
            setText(keys.lastFmUsername)
        }
        val passInput = EditText(requireContext()).apply {
            hint = getString(R.string.scrobble_lfm_password)
            inputType = android.text.InputType.TYPE_CLASS_TEXT or
                android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        container.addView(userInput)
        container.addView(passInput)

        val dialog = MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.scrobble_lfm_login_title)
            .setView(container)
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(android.R.string.ok, null)
            .show()
            .colorButtons()
        // El positivo lo pisamos para validar antes de cerrar el diálogo.
        dialog.getButton(android.app.Dialog.BUTTON_POSITIVE).setOnClickListener {
            val user = userInput.text.toString().trim()
            val pass = passInput.text.toString()
            if (user.isEmpty() || pass.isEmpty()) return@setOnClickListener
            workScope.launch {
                val result = withContext(Dispatchers.IO) { login(user, pass, apiKey, apiSecret) }
                dialog.dismiss()
                if (result == null) {
                    showToast(
                        getString(R.string.scrobble_login_error, "revisá la API key/secret"),
                        Toast.LENGTH_LONG
                    )
                } else {
                    keys.lastFmSessionKey = result.first
                    keys.lastFmUsername = result.second
                    refreshSummaries()
                    showToast(
                        getString(R.string.scrobble_login_ok, result.second),
                        Toast.LENGTH_LONG
                    )
                }
            }
        }
    }

    /** Devuelve (sessionKey, usuario) o null si falló. La password nunca se persiste. */
    private suspend fun login(
        username: String,
        password: String,
        apiKey: String,
        apiSecret: String
    ): Pair<String, String>? = try {
        val fields = mutableMapOf(
            "username" to username,
            "password" to password,
            "api_key" to apiKey
        )
        fields["api_sig"] = LastFmSigner.sign(fields, apiSecret)
        val response = lastFm.getMobileSession(fields)
        val body = response.body()?.string() ?: return null
        val json = JSONObject(body)
        val session = json.optJSONObject("session") ?: return null
        val sessionKey = session.optString("key")
        val name = session.optString("name")
        if (sessionKey.isBlank()) null else sessionKey to name
    } catch (e: Exception) {
        null
    }

    private fun showTextDialog(
        titleRes: Int,
        hintRes: Int?,
        current: String,
        onSaved: (String) -> Unit
    ) {
        val input = EditText(requireContext()).apply {
            setText(current)
            hintRes?.let { hint = getString(it) }
        }
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(titleRes)
            .setView(input)
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                onSaved(input.text.toString().trim())
            }
            .show()
            .colorButtons()
    }

    private fun confirmDiscard() {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.scrobble_pending_discard)
            .setMessage(R.string.scrobble_discard_confirm)
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                workScope.launch {
                    withContext(Dispatchers.IO) { queue.clear() }
                    refreshSummaries()
                    showToast(R.string.scrobble_discarded, Toast.LENGTH_SHORT)
                }
            }
            .show()
            .colorButtons()
    }

    private fun confirmClear() {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.scrobble_clear)
            .setMessage(R.string.scrobble_clear_confirm)
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                keys.clear()
                refreshSummaries()
                invalidateSettings()
                showToast(R.string.scrobble_cleared, Toast.LENGTH_SHORT)
            }
            .show()
            .colorButtons()
    }

    // ---- E2/E3: «sonando ahora» y favoritos ----

    private fun bindExtraSwitch(key: String, get: () -> Boolean, set: (Boolean) -> Unit) {
        val preference = findPreference<ATESwitchPreference>(key) ?: return
        preference.isChecked = get()
        preference.setOnPreferenceChangeListener { _, newValue ->
            set(newValue as Boolean)
            true
        }
    }

    // ---- E4: detalle de pendientes, motivo del fallo y reintento forzado ----

    private fun showPendingDialog() {
        workScope.launch {
            val items = queue.snapshot().sortedByDescending { it.startedAt }
            if (items.isEmpty()) {
                showToast(R.string.scrobble_pending_empty, Toast.LENGTH_SHORT)
                return@launch
            }
            val labels = items.map { describeItem(it) }.toTypedArray()
            MaterialAlertDialogBuilder(requireContext())
                .setTitle(getString(R.string.scrobble_pending_dialog_title, items.size))
                .setItems(labels) { _, which -> showItemActions(items[which]) }
                .setNegativeButton(R.string.action_cancel, null)
                .setPositiveButton(R.string.scrobble_retry_all) { _, _ -> retry(null) }
                .show()
                .colorButtons()
        }
    }

    /** Una línea por ítem. Las pistas del baúl nunca muestran título ni artista (Regla 8). */
    private fun describeItem(item: ScrobbleQueueItem): String {
        val name = if (item.inVault) {
            getString(R.string.scrobble_vault_item)
        } else {
            "${item.title} — ${item.artist}"
        }
        val targets = buildList {
            if (!item.listenBrainzSent) add(getString(R.string.scrobble_listenbrainz_title))
            if (!item.lastFmSent) add(getString(R.string.scrobble_lastfm_title))
        }.joinToString(", ")
        val state = when {
            item.dropped -> getString(R.string.scrobble_item_dropped)
            item.nextAttemptAt > System.currentTimeMillis() -> getString(
                R.string.scrobble_item_retry_at,
                DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(item.nextAttemptAt))
            )
            else -> getString(R.string.scrobble_item_waiting)
        }
        val reason = item.lastFailedReason?.let { " · ${getString(failureText(it))}" }.orEmpty()
        return "$name\n${getString(R.string.scrobble_item_targets, targets)} · $state$reason"
    }

    private fun failureText(kind: ScrobbleFailureKind): Int = when (kind) {
        ScrobbleFailureKind.NETWORK -> R.string.scrobble_fail_network
        ScrobbleFailureKind.RATE_LIMIT -> R.string.scrobble_fail_rate_limit
        ScrobbleFailureKind.AUTH -> R.string.scrobble_fail_auth
        ScrobbleFailureKind.CONFIG -> R.string.scrobble_fail_config
        ScrobbleFailureKind.BAD_REQUEST -> R.string.scrobble_fail_bad_request
        ScrobbleFailureKind.SERVER -> R.string.scrobble_fail_server
        ScrobbleFailureKind.UNKNOWN -> R.string.scrobble_fail_unknown
    }

    private fun showItemActions(item: ScrobbleQueueItem) {
        val actions = mutableListOf<Pair<Int, () -> Unit>>()
        if (item.canForceRetry()) actions += R.string.scrobble_retry_one to { retry(setOf(item.id)) }
        actions += R.string.scrobble_discard_one to { confirmDiscardOne(item) }
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(describeItem(item).substringBefore('\n'))
            .setItems(actions.map { getString(it.first) }.toTypedArray()) { _, which ->
                actions[which].second()
            }
            .setNegativeButton(R.string.action_cancel, null)
            .show()
            .colorButtons()
    }

    private fun retry(ids: Set<String>?) {
        workScope.launch {
            val count = dispatcher.forceRetry(ids)
            if (count > 0) {
                showToast(getString(R.string.scrobble_retry_started, count), Toast.LENGTH_SHORT)
            } else {
                showToast(R.string.scrobble_retry_nothing, Toast.LENGTH_SHORT)
            }
        }
    }

    private fun confirmDiscardOne(item: ScrobbleQueueItem) {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.scrobble_discard_one)
            .setMessage(R.string.scrobble_discard_one_confirm)
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                workScope.launch { queue.discard(item.id) }
            }
            .show()
            .colorButtons()
    }

    // ---- J6: pausar (switch), reanudar con confirmación y revocar sin perder la otra cola ----

    private fun serviceName(service: ScrobbleService): String = getString(
        if (service == ScrobbleService.LISTENBRAINZ) R.string.scrobble_listenbrainz_title
        else R.string.scrobble_lastfm_title
    )

    /** Al reactivar un servicio pausado con cola acumulada, preguntar antes de enviarla. */
    private fun confirmResumeIfNeeded(service: ScrobbleService, onSkip: () -> Unit = {}) {
        workScope.launch {
            val pending = queue.pendingCountFor(service)
            if (pending == 0) {
                dispatcher.requestFlush()
                return@launch
            }
            val name = serviceName(service)
            MaterialAlertDialogBuilder(requireContext())
                .setTitle(getString(R.string.scrobble_resume_title, name))
                .setMessage(getString(R.string.scrobble_resume_confirm, pending, name))
                .setCancelable(false)
                .setNegativeButton(R.string.scrobble_resume_skip) { _, _ ->
                    workScope.launch {
                        queue.resolveService(service)
                        onSkip()
                    }
                }
                .setPositiveButton(R.string.scrobble_resume_send) { _, _ ->
                    dispatcher.requestFlush()
                }
                .show()
                .colorButtons()
        }
    }

    private fun confirmRevoke(service: ScrobbleService) {
        workScope.launch {
            val pending = queue.pendingCountFor(service)
            val name = serviceName(service)
            MaterialAlertDialogBuilder(requireContext())
                .setTitle(
                    if (service == ScrobbleService.LISTENBRAINZ) R.string.scrobble_revoke_lb
                    else R.string.scrobble_revoke_lfm
                )
                .setMessage(getString(R.string.scrobble_revoke_confirm, name, pending))
                .setNegativeButton(R.string.action_cancel, null)
                .setPositiveButton(android.R.string.ok) { _, _ ->
                    workScope.launch {
                        if (service == ScrobbleService.LISTENBRAINZ) keys.revokeListenBrainz()
                        else keys.revokeLastFm()
                        queue.resolveService(service)
                        dispatcher.requestFlush() // limpia lo que ya quedó completo
                        refreshSummaries()
                        invalidateSettings()
                        showToast(getString(R.string.scrobble_revoked, name), Toast.LENGTH_SHORT)
                    }
                }
                .show()
                .colorButtons()
        }
    }

    /** Refresca los resúmenes con el estado real (qué hay configurado y cuánta cola hay). */
    private fun refreshSummaries() {
        findPreference<Preference>(KEY_LB_TOKEN)?.summary = if (keys.listenBrainzToken.isBlank()) {
            getString(R.string.scrobble_lb_token_summary)
        } else {
            getString(R.string.scrobble_saved)
        }
        findPreference<Preference>(KEY_LB_USERNAME)?.summary = if (keys.listenBrainzUsername.isBlank()) {
            getString(R.string.scrobble_lb_token_summary)
        } else {
            getString(R.string.scrobble_saved)
        }
        findPreference<Preference>(KEY_LFM_LOGIN)?.summary =
            if (keys.lastFmSessionKey.isBlank()) {
                getString(R.string.scrobble_lastfm_login_summary)
            } else {
                getString(R.string.scrobble_login_ok, keys.lastFmUsername)
            }
    }

    /** Muestra cuántos scrobbles están esperando envio (cola offline). */
    private fun observePending() {
        val pending = findPreference<Preference>(KEY_PENDING) ?: return
        workScope.launch {
            queue.pendingCount.collect { count ->
                pending.summary = if (count == 0) {
                    getString(R.string.scrobble_pending_empty)
                } else {
                    getString(R.string.scrobble_pending_tap, count)
                }
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        // Corta la observación de la cola: la vista ya no está para mostrarla.
        workScope.cancel()
    }

    private companion object {
        const val KEY_LB_ENABLED = "scrobble_lb_enabled"
        const val KEY_LB_TOKEN = "scrobble_lb_token"
        const val KEY_LB_USERNAME = "scrobble_lb_username"
        const val KEY_LFM_ENABLED = "scrobble_lfm_enabled"
        const val KEY_LFM_API_KEY = "scrobble_lfm_api_key"
        const val KEY_LFM_API_SECRET = "scrobble_lfm_api_secret"
        const val KEY_LFM_LOGIN = "scrobble_lfm_login"
        const val KEY_VAULT_LB_OPT_IN = "vault_scrobble_listenbrainz_opt_in"
        const val KEY_VAULT_LFM_OPT_IN = "vault_scrobble_lastfm_opt_in"
        const val KEY_VAULT_PANO_OPT_IN = "vault_scrobble_pano_opt_in"
        const val KEY_VAULT_NOTIFICATION_MODE = "vault_notification_mode"
        const val KEY_PENDING = "scrobble_pending"
        const val KEY_DISCARD = "scrobble_discard"
        const val KEY_CLEAR = "scrobble_clear"
        const val KEY_NOW_PLAYING = "scrobble_now_playing"
        const val KEY_LOVE_SYNC = "scrobble_love_sync"
        const val KEY_LB_REVOKE = "scrobble_lb_revoke"
        const val KEY_LFM_REVOKE = "scrobble_lfm_revoke"
        const val KEY_OTHER_APPS_ENABLED = "scrobble_other_apps_enabled"
        const val KEY_OTHER_APPS_ACCESS = "scrobble_other_apps_access"
    }
}