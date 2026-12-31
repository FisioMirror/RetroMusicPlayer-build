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
package code.name.monkey.retromusic.fragments.stats

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.DocumentsContract
import android.text.InputFilter
import android.text.InputType
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.util.Log
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.switchmaterial.SwitchMaterial
import code.name.monkey.retromusic.R
import code.name.monkey.retromusic.db.VaultItemEntity
import code.name.monkey.retromusic.databinding.FragmentVaultPickerBinding
import code.name.monkey.retromusic.extensions.colorButtons
import code.name.monkey.retromusic.fragments.LibraryViewModel
import code.name.monkey.retromusic.fragments.ReloadType
import code.name.monkey.retromusic.helper.MusicPlayerRemote
import code.name.monkey.retromusic.service.djia.DjAssistantContextStore
import code.name.monkey.retromusic.service.djia.DjSurface
import code.name.monkey.retromusic.service.vault.VaultCryptoStore
import code.name.monkey.retromusic.service.vault.VaultLockManager
import code.name.monkey.retromusic.service.vault.VaultPinHasher
import code.name.monkey.retromusic.service.vault.VaultSafAccess
import code.name.monkey.retromusic.service.vault.VaultScreenSecurity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.android.ext.android.inject
import org.koin.androidx.viewmodel.ext.android.activityViewModel
import java.io.File

/**
 * Selector de carpetas/archivos de audio para el baúl privado (SAF).
 *
 * El usuario elige una carpeta (árbol SAF) o archivos sueltos; los archivos de audio se
 * copian a `filesDir/vault/` vía [VaultRepository.addToVault] y se registran en `vault_items`.
 * No hay botón de "vaciar baúl": borrar originales requiere confirmación explícita.
 */
class VaultPickerFragment : Fragment(R.layout.fragment_vault_picker) {

    private var _binding: FragmentVaultPickerBinding? = null
    private val binding get() = _binding!!

    private val vaultRepository: VaultRepository by inject()
    private val vaultBackupRepository: VaultBackupRepository by inject()
    private val libraryViewModel: LibraryViewModel by activityViewModel()

    /** Estado de desbloqueo en memoria; se pierde al salir o ir a segundo plano. */
    private var unlocked = false
    private var unlockedByVaultScreen = false
    private var biometricPrompt: BiometricPrompt? = null

    /** Ítem pendiente de restaurar al original cuando el usuario vuelve a conceder permiso SAF. */
    private var pendingRestoreItemId: Long? = null

    /** Lista de lo ya guardado en el baúl (F3). */
    private val vaultAdapter = VaultItemAdapter(
        onPlay = { item -> MusicPlayerRemote.playFromVault(item.id) },
        onOptions = { item -> showItemOptions(item) }
    )

    /** Carpeta completa: se abre el árbol SAF y se recorren los hijos. */
    private val pickFolder = registerForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri == null) {
            pendingRestoreItemId = null
            Log.i(TAG, "Folder picker cancelled by user")
            showToast(getString(R.string.vault_picker_cancelled))
        } else {
            onTreePicked(uri)
        }
    }

    /** Archivos sueltos: ACTION_OPEN_DOCUMENT con multi-selección. */
    private val pickFiles = registerForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isEmpty()) {
            Log.i(TAG, "File picker cancelled by user")
            showToast(getString(R.string.vault_picker_cancelled))
        } else {
            context?.let { ctx ->
                uris.forEach { VaultSafAccess.requestPersistableAccess(ctx, it) }
            }
            ImportAssistantDialogFragment.show(this, uris.toList())
        }
    }

    private val createBackup = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        if (uri == null) {
            Log.i(TAG, "Backup export location picker cancelled by user")
            showToast(getString(R.string.vault_picker_cancelled))
        } else {
            requestBackupPassword(uri, exporting = true)
        }
    }

    private val pickBackup = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) {
            Log.i(TAG, "Backup file picker cancelled by user")
            showToast(getString(R.string.vault_picker_cancelled))
        } else {
            requestBackupPassword(uri, exporting = false)
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentVaultPickerBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        parentFragmentManager.setFragmentResultListener(
            ImportAssistantDialogFragment.REQUEST_KEY,
            viewLifecycleOwner
        ) { _, result ->
            val vaultCount = result.getInt(ImportAssistantDialogFragment.RESULT_VAULT_COUNT)
            val libraryCount = result.getInt(ImportAssistantDialogFragment.RESULT_LIBRARY_COUNT)
            if (vaultCount > 0) reloadVault()
            if (libraryCount > 0) reloadLibrary()
        }
        binding.btnPickFolder.setOnClickListener {
            pickFolder.launch(null)
        }
        binding.btnPickFiles.setOnClickListener {
            pickFiles.launch(arrayOf("audio/*"))
        }
        binding.btnExportBackup.setOnClickListener {
            createBackup.launch("RetroMusic-vault-backup.rmvault")
        }
        binding.btnImportBackup.setOnClickListener {
            pickBackup.launch(arrayOf("application/octet-stream", "application/zip", "*/*"))
        }

        binding.rvVault.adapter = vaultAdapter

        // F4/N12: bloqueo con PIN y biometría opcional.
        binding.btnVaultLockSettings.setOnClickListener { showLockSettingsDialog() }
        binding.btnVaultSessionOptions.setOnClickListener {
            VaultUnlockDialogFragment.show(this)
        }
        // F2: rotación de clave y borrado criptográfico irreversible.
        binding.btnVaultRotateKey.setOnClickListener { confirmRotateKey() }
        binding.btnVaultCryptoErase.setOnClickListener { confirmCryptoErase() }
        binding.btnVaultUnlock.setOnClickListener { attemptPinUnlock() }
        binding.btnVaultBiometric.setOnClickListener { launchBiometricUnlock() }
        binding.etVaultPin.setOnEditorActionListener { _, _, _ ->
            attemptPinUnlock()
            true
        }

        // F3: reproducir todo el baúl, en orden o aleatorio.
        binding.btnPlayAll.setOnClickListener { playVault(shuffle = false) }
        binding.btnShuffle.setOnClickListener { playVault(shuffle = true) }

        applyLockState()
    }

    override fun onResume() {
        super.onResume()
        // N12: sin capturas ni miniatura en Recientes mientras el baúl está abierto.
        activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        if (VaultLockManager.isLockEnabled(requireContext())) {
            unlocked = libraryViewModel.vaultUnlocked.value == true
        }
        applyLockState()
        updateSafNotice()
    }

    override fun onStop() {
        super.onStop()
        // Al salir o mandar la app a segundo plano se vuelve a pedir el bloqueo.
        val lockLibrarySession = unlockedByVaultScreen
        unlocked = false
        unlockedByVaultScreen = false
        if (lockLibrarySession) libraryViewModel.lockVault()
        _binding?.etVaultPin?.text?.clear()
        DjAssistantContextStore.update { it.copy(vaultUnlocked = false) }
    }

    override fun onDestroyView() {
        // F4: al salir del baúl sólo se quita FLAG_SECURE si la pista actual no es del baúl.
        activity?.let {
            VaultScreenSecurity.apply(
                it,
                VaultScreenSecurity.shouldSecure(MusicPlayerRemote.currentSong, it)
            )
        }
        biometricPrompt = null
        DjAssistantContextStore.update {
            it.copy(surface = DjSurface.HOME, vaultUnlocked = false)
        }
        super.onDestroyView()
        _binding = null
    }

    /** Muestra la pantalla de bloqueo o el contenido según el estado de [VaultLockManager]. */
    private fun applyLockState() {
        val b = _binding ?: return
        val lockEnabled = VaultLockManager.isLockEnabled(requireContext())
        val locked = lockEnabled && !unlocked
        DjAssistantContextStore.update {
            it.copy(
                surface = DjSurface.VAULT,
                vaultUnlocked = !lockEnabled || unlocked
            )
        }
        b.vaultLockContainer.visibility = if (locked) View.VISIBLE else View.GONE
        b.vaultContent.visibility = if (locked) View.GONE else View.VISIBLE
        if (locked) {
            val showBiometric = VaultLockManager.isBiometricEnabled(requireContext()) &&
                VaultLockManager.isBiometricAvailable(requireContext())
            b.btnVaultBiometric.visibility = if (showBiometric) View.VISIBLE else View.GONE
            b.etVaultPin.error = null
            b.etVaultPin.requestFocus()
        } else {
            updateLockSettingsLabel()
            reloadVault()
        }
    }

    private fun updateLockSettingsLabel() {
        val b = _binding ?: return
        b.btnVaultLockSettings.text = getString(
            if (VaultLockManager.isLockEnabled(requireContext())) R.string.vault_lock_change
            else R.string.vault_lock_setup
        )
    }

    private fun markUnlocked() {
        unlocked = true
        unlockedByVaultScreen = true
        libraryViewModel.unlockVault()
    }

    private fun attemptPinUnlock() {
        val b = _binding ?: return
        val pin = b.etVaultPin.text.toString()
        if (VaultLockManager.verifyPin(requireContext(), pin)) {
            markUnlocked()
            b.etVaultPin.text.clear()
            applyLockState()
        } else {
            b.etVaultPin.error = getString(R.string.vault_lock_wrong_pin)
        }
    }

    private fun launchBiometricUnlock() {
        val activity = activity ?: return
        val prompt = BiometricPrompt(
            activity,
            ContextCompat.getMainExecutor(activity),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(
                    result: BiometricPrompt.AuthenticationResult
                ) {
                    if (!isAdded) return
                    markUnlocked()
                    applyLockState()
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    if (!isAdded) return
                    if (errorCode != BiometricPrompt.ERROR_NEGATIVE_BUTTON &&
                        errorCode != BiometricPrompt.ERROR_USER_CANCELED &&
                        errorCode != BiometricPrompt.ERROR_CANCELED
                    ) {
                        showToast(getString(R.string.vault_lock_biometric_failed))
                    }
                }
            }
        )
        biometricPrompt = prompt
        prompt.authenticate(
            BiometricPrompt.PromptInfo.Builder()
                .setTitle(getString(R.string.vault_lock_biometric_title))
                .setSubtitle(getString(R.string.vault_lock_biometric_subtitle))
                .setNegativeButtonText(getString(R.string.action_cancel))
                .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_WEAK)
                .build()
        )
    }

    /** Configura, cambia o quita el PIN del baúl y la huella opcional. */
    private fun showLockSettingsDialog() {
        val context = requireContext()
        val lockEnabled = VaultLockManager.isLockEnabled(context)
        val biometricAvailable = VaultLockManager.isBiometricAvailable(context)
        val density = resources.displayMetrics.density
        val pad = (24 * density).toInt()

        fun pinInput(hintRes: Int) = EditText(context).apply {
            hint = getString(hintRes)
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
            filters = arrayOf(InputFilter.LengthFilter(VaultPinHasher.MAX_PIN_LENGTH))
            maxLines = 1
        }

        val currentInput = if (lockEnabled) pinInput(R.string.vault_lock_current_hint) else null
        val newInput = pinInput(R.string.vault_lock_new_hint)
        val confirmInput = pinInput(R.string.vault_lock_confirm_hint)
        val biometricSwitch = SwitchMaterial(context).apply {
            text = getString(R.string.vault_lock_biometric_toggle)
            isChecked = VaultLockManager.isBiometricEnabled(context) && biometricAvailable
            visibility = if (biometricAvailable) View.VISIBLE else View.GONE
        }
        val noteView = TextView(context).apply {
            text = getString(
                if (biometricAvailable) R.string.vault_lock_note
                else R.string.vault_lock_biometric_unavailable
            )
            val padV = (8 * density).toInt()
            setPadding(0, padV, 0, 0)
        }
        val content = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad / 2, pad, 0)
            currentInput?.let { addView(it) }
            addView(newInput)
            addView(confirmInput)
            if (biometricAvailable) addView(biometricSwitch)
            addView(noteView)
        }
        val builder = MaterialAlertDialogBuilder(context)
            .setTitle(R.string.vault_lock_dialog_title)
            .setView(content)
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(R.string.vault_lock_save, null)
        if (lockEnabled) {
            builder.setNeutralButton(R.string.vault_lock_remove, null)
        }
        val dialog = builder.create()
        dialog.setOnShowListener {
            dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE).setOnClickListener {
                val current = currentInput?.text?.toString().orEmpty()
                if (currentInput != null && !VaultLockManager.verifyPin(context, current)) {
                    currentInput.error = getString(R.string.vault_lock_current_wrong)
                    return@setOnClickListener
                }
                val newPin = newInput.text.toString()
                if (!VaultPinHasher.isValidPin(newPin)) {
                    newInput.error = getString(R.string.vault_lock_invalid_pin)
                    return@setOnClickListener
                }
                if (newPin != confirmInput.text.toString()) {
                    confirmInput.error = getString(R.string.vault_lock_mismatch)
                    return@setOnClickListener
                }
                if (!VaultLockManager.setPin(context, newPin)) {
                    newInput.error = getString(R.string.vault_lock_invalid_pin)
                    return@setOnClickListener
                }
                VaultLockManager.setBiometricEnabled(
                    context,
                    biometricSwitch.isChecked && biometricAvailable
                )
                markUnlocked()
                dialog.dismiss()
                updateLockSettingsLabel()
                applyLockState()
                showToast(getString(R.string.vault_lock_saved))
            }
            if (lockEnabled) {
                dialog.getButton(android.content.DialogInterface.BUTTON_NEUTRAL)
                    .setOnClickListener {
                        val current = currentInput?.text?.toString().orEmpty()
                        if (!VaultLockManager.verifyPin(context, current)) {
                            currentInput?.error = getString(R.string.vault_lock_current_wrong)
                            return@setOnClickListener
                        }
                        VaultLockManager.clearPin(context)
                        markUnlocked()
                        dialog.dismiss()
                        updateLockSettingsLabel()
                        applyLockState()
                        showToast(getString(R.string.vault_lock_removed))
                    }
            }
        }
        dialog.show()
    }

    // ── F2: rotación de clave y borrado criptográfico ───────────────────────

    /** F2 — confirma y rota la clave AES del baúl recifrando todos los archivos. */
    private fun confirmRotateKey() {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.vault_rotate_title)
            .setMessage(R.string.vault_rotate_confirm)
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(R.string.vault_rotate_action) { _, _ -> rotateVaultKey() }
            .show()
            .colorButtons()
    }

    private fun rotateVaultKey() {
        val appContext = requireContext().applicationContext
        val progress = MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.vault_rotate_title)
            .setMessage(R.string.vault_rotate_working)
            .setCancelable(false)
            .show()
        lifecycleScope.launch {
            try {
                val rotated = withContext(Dispatchers.IO) {
                    VaultCryptoStore.rotateKey(appContext)
                }
                progress.dismiss()
                if (isAdded) showToast(getString(R.string.vault_rotate_done, rotated))
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                progress.dismiss()
                Log.e(TAG, "Vault key rotation failed: ${e.javaClass.simpleName}", e)
                if (isAdded) showToast(getString(R.string.vault_rotate_failed))
            }
        }
    }

    /** F2 — pide confirmación explícita antes del borrado criptográfico irreversible. */
    private fun confirmCryptoErase() {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.vault_crypto_erase_title)
            .setMessage(R.string.vault_crypto_erase_confirm)
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(R.string.vault_crypto_erase_action) { _, _ -> cryptoEraseVault() }
            .show()
            .colorButtons()
    }

    private fun cryptoEraseVault() {
        val previousIds = vaultAdapter.currentIds()
        lifecycleScope.launch {
            try {
                val removed = withContext(Dispatchers.IO) { vaultRepository.wipeAll() }
                // Purga la cola de reproducción de cualquier pista del baúl eliminada.
                previousIds.forEach { MusicPlayerRemote.onVaultItemDeleted(it) }
                if (isAdded) showToast(getString(R.string.vault_crypto_erase_done, removed))
                reloadVault()
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                Log.e(TAG, "Vault crypto erase failed: ${e.javaClass.simpleName}", e)
                if (isAdded) showToast(getString(R.string.vault_crypto_erase_failed))
            }
        }
    }

    // ── F3: metadatos genéricos del baúl ────────────────────────────────────

    private fun showItemOptions(item: VaultItemEntity) {
        val labels = arrayOf(
            getString(R.string.vault_item_play),
            getString(R.string.vault_item_edit),
            getString(R.string.vault_item_restore),
            getString(R.string.vault_item_delete)
        )
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.vault_item_options_title)
            .setItems(labels) { _, which ->
                when (which) {
                    0 -> MusicPlayerRemote.playFromVault(item.id)
                    1 -> showEditMetadataDialog(item)
                    2 -> confirmRestoreToOriginal(item)
                    3 -> confirmDelete(item)
                }
            }
            .show()
    }

    private fun confirmRestoreToOriginal(item: VaultItemEntity) {
        val uri = item.uri?.takeIf { it.isNotBlank() }?.let {
            runCatching { Uri.parse(it) }.getOrNull()
        }
        if (uri == null || !isSafDocument(uri)) {
            MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.vault_restore_no_original_title)
                .setMessage(R.string.vault_restore_no_original_folder)
                .setNegativeButton(R.string.action_cancel, null)
                .setPositiveButton(R.string.vault_pick_folder) { _, _ ->
                    pendingRestoreItemId = item.id
                    pickFolder.launch(null)
                }
                .show()
                .colorButtons()
            return
        }
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.vault_restore_confirm_title)
            .setMessage(R.string.vault_restore_confirm_message)
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(android.R.string.ok) { _, _ -> startRestoreToOriginal(item) }
            .show()
            .colorButtons()
    }

    private fun isSafDocument(uri: Uri): Boolean = try {
        DocumentsContract.isDocumentUri(requireContext(), uri)
    } catch (_: Exception) {
        false
    }

    /**
     * A8 — escribe una copia descifrada en el documento SAF original. Si Android revocó el
     * permiso persistido, pide volver a elegir la carpeta que lo contiene y reintenta.
     */
    private fun startRestoreToOriginal(item: VaultItemEntity, fallbackTreeUri: Uri? = null) {
        val ctx = context ?: return
        val uri = item.uri?.let { runCatching { Uri.parse(it) }.getOrNull() }
        if (uri == null && fallbackTreeUri == null) {
            requestRestoreFolder(item, R.string.vault_restore_no_original_folder)
            return
        }
        if (uri != null) {
            val access = VaultSafAccess.persistedAccess(ctx, uri)
            if (!access.read || !access.write) {
                requestRestoreFolder(item, R.string.vault_saf_permission_needed)
                return
            }
        }
        lifecycleScope.launch {
            val result = try {
                withContext(Dispatchers.IO) {
                    vaultRepository.restoreToOriginal(item, fallbackTreeUri)
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                Log.e(
                    TAG,
                    "Could not restore a vault copy: ${e.javaClass.simpleName}",
                    e
                )
                null
            }
            if (!isAdded) return@launch
            if (result?.restored == true) {
                if (!result.usedFallback) {
                    try {
                        withContext(Dispatchers.IO) { vaultRepository.markOriginalRestored(item.id) }
                    } catch (e: Exception) {
                        if (e is CancellationException) throw e
                        Log.e(TAG, "Could not clear originalDeleted: ${e.javaClass.simpleName}", e)
                    }
                }
                showToast(
                    getString(
                        if (result.usedFallback) R.string.vault_restore_folder_done
                        else R.string.vault_restore_done
                    )
                )
                reloadVault()
            } else if (fallbackTreeUri == null) {
                requestRestoreFolder(item, R.string.vault_restore_original_unavailable)
            } else {
                showToast(getString(R.string.vault_restore_failed))
            }
        }
    }

    private fun requestRestoreFolder(item: VaultItemEntity, message: Int) {
        val ctx = context ?: return
        MaterialAlertDialogBuilder(ctx)
            .setTitle(R.string.vault_saf_permission_dialog_title)
            .setMessage(message)
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(R.string.vault_pick_folder) { _, _ ->
                pendingRestoreItemId = item.id
                pickFolder.launch(null)
            }
            .show()
            .colorButtons()
    }

    /** Aviso visible cuando se perdió el permiso persistido del último árbol SAF elegido. */
    private fun updateSafNotice() {
        val b = _binding ?: return
        val ctx = context ?: return
        val lost = VaultSafAccess.hasLostSavedTreePermission(ctx)
        b.tvVaultSafNotice.visibility = if (lost) View.VISIBLE else View.GONE
        if (lost) {
            b.tvVaultSafNotice.text = getString(R.string.vault_saf_permission_lost)
            b.tvVaultSafNotice.setOnClickListener {
                pendingRestoreItemId = null
                pickFolder.launch(null)
            }
        } else {
            b.tvVaultSafNotice.setOnClickListener(null)
        }
    }

    private fun showEditMetadataDialog(item: VaultItemEntity) {
        val context = requireContext()
        val density = resources.displayMetrics.density
        val pad = (24 * density).toInt()
        fun field(hintRes: Int, value: String?) = EditText(context).apply {
            hint = getString(hintRes)
            setText(value.orEmpty())
            maxLines = 1
        }
        val titleInput = field(R.string.vault_metadata_title_hint, item.customTitle)
        val artistInput = field(R.string.vault_metadata_artist_hint, item.customArtist)
        val albumInput = field(R.string.vault_metadata_album_hint, item.customAlbum)
        val content = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad / 2, pad, 0)
            addView(titleInput)
            addView(artistInput)
            addView(albumInput)
            addView(TextView(context).apply {
                text = getString(R.string.vault_metadata_note)
                val padV = (8 * density).toInt()
                setPadding(0, padV, 0, 0)
            })
        }
        MaterialAlertDialogBuilder(context)
            .setTitle(R.string.vault_metadata_title)
            .setView(content)
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(R.string.vault_lock_save) { _, _ ->
                saveMetadata(
                    item.id,
                    titleInput.text.toString(),
                    artistInput.text.toString(),
                    albumInput.text.toString()
                )
            }
            .show()
    }

    private fun saveMetadata(id: Long, title: String, artist: String, album: String) {
        lifecycleScope.launch {
            try {
                val updated = vaultRepository.updateMetadata(id, title, artist, album)
                if (!isAdded) return@launch
                if (updated == null) {
                    showToast(getString(R.string.vault_metadata_failed))
                } else {
                    showToast(getString(R.string.vault_metadata_saved))
                    reloadVault()
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                Log.e(TAG, "Could not update vault metadata: ${e.javaClass.simpleName}", e)
                if (isAdded) showToast(getString(R.string.vault_metadata_failed))
            }
        }
    }

    /** Vuelve a leer el baúl y refresca la lista (y los botones de reproducción). */
    private fun reloadVault() {
        lifecycleScope.launch {
            val items = try {
                withContext(Dispatchers.IO) { vaultRepository.listAll() }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                Log.e(TAG, "Could not load the private vault: ${e.javaClass.simpleName}", e)
                if (isAdded) showToast(getString(R.string.vault_load_failed))
                return@launch
            }
            if (!isAdded) return@launch
            vaultAdapter.submit(items)
            libraryViewModel.refreshVaultLibrary()
            val empty = items.isEmpty()
            binding.tvVaultEmpty.visibility = if (empty) View.VISIBLE else View.GONE
            binding.btnPlayAll.isEnabled = !empty
            binding.btnShuffle.isEnabled = !empty
        }
    }

    private fun playVault(shuffle: Boolean) {
        val ids = vaultAdapter.currentIds()
        if (ids.isEmpty()) {
            showToast(getString(R.string.vault_nothing_to_play))
            return
        }
        MusicPlayerRemote.playVaultQueue(ids, shuffle)
    }

    /** Regla 9: nada se borra sin confirmación explícita. */
    private fun confirmDelete(item: VaultItemEntity) {
        val name = item.customTitle ?: File(item.blobPath).nameWithoutExtension
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.vault_item_delete)
            .setMessage(getString(R.string.vault_delete_confirm, name))
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(android.R.string.ok) { _, _ -> deleteItem(item.id) }
            .show()
            .colorButtons()
    }

    private fun deleteItem(itemId: Long) {
        lifecycleScope.launch {
            try {
                val deleted = withContext(Dispatchers.IO) { vaultRepository.deleteItem(itemId) }
                if (deleted != null) {
                    // Saca la canción de la cola si estaba sonando (F3).
                    MusicPlayerRemote.onVaultItemDeleted(itemId)
                    showToast(getString(R.string.vault_item_deleted))
                    reloadVault()
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                Log.e(TAG, "Could not delete a private vault item: ${e.javaClass.simpleName}", e)
                if (isAdded) showToast(getString(R.string.vault_delete_failed))
            }
        }
    }

    /** Recibe el árbol recién elegido: primero persiste permisos y, si había un restore pendiente, lo reintenta. */
    private fun onTreePicked(treeUri: Uri) {
        val ctx = context ?: return
        val access = VaultSafAccess.requestPersistableAccess(ctx, treeUri)
        if (access.read) {
            VaultSafAccess.saveTreeUri(ctx, treeUri)
        } else {
            // Sin permiso persistible no tiene sentido avisar luego de "permiso perdido".
            VaultSafAccess.clearTreeUri(ctx)
            Log.w(TAG, "SAF provider did not grant a persistable read permission for the chosen tree")
        }
        updateSafNotice()
        val pendingId = pendingRestoreItemId
        pendingRestoreItemId = null
        if (pendingId != null) {
            lifecycleScope.launch {
                val item = try {
                    withContext(Dispatchers.IO) { vaultRepository.findById(pendingId) }
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    null
                }
                if (!isAdded) return@launch
                if (item == null) {
                    showToast(getString(R.string.vault_restore_failed))
                } else {
                    startRestoreToOriginal(item, treeUri)
                }
            }
        } else {
            onFolderSelected(treeUri)
        }
    }

    private fun onFolderSelected(treeUri: Uri) {
        lifecycleScope.launch {
            val scan = try {
                withContext(Dispatchers.IO) { collectAudioUris(treeUri) }
            } catch (e: SecurityException) {
                Log.e(TAG, "SAF tree permission was revoked while reading the folder", e)
                if (!isAdded) return@launch
                showToast(getString(R.string.vault_saf_folder_read_error))
                updateSafNotice()
                return@launch
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                Log.e(TAG, "Could not read the selected SAF folder: ${e.javaClass.simpleName}", e)
                if (!isAdded) return@launch
                showToast(getString(R.string.vault_saf_folder_read_error))
                updateSafNotice()
                return@launch
            }
            if (!isAdded) return@launch
            if (scan.uris.isEmpty()) {
                showToast(getString(R.string.vault_import_result, 0, 0))
            } else {
                if (scan.truncated) {
                    showToast(getString(R.string.vault_saf_depth_truncated))
                }
                ImportAssistantDialogFragment.show(this@VaultPickerFragment, scan.uris)
            }
        }
    }

    private fun reloadLibrary() {
        libraryViewModel.forceReload(ReloadType.Songs)
        libraryViewModel.forceReload(ReloadType.Albums)
        libraryViewModel.forceReload(ReloadType.Artists)
        libraryViewModel.forceReload(ReloadType.HomeSections)
        libraryViewModel.forceReload(ReloadType.Genres)
        libraryViewModel.forceReload(ReloadType.Suggestions)
    }

    private fun requestBackupPassword(uri: Uri, exporting: Boolean) {
        val context = requireContext()
        val passwordInput = EditText(context).apply {
            hint = getString(R.string.vault_backup_password_hint)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            maxLines = 1
        }
        val confirmationInput = if (exporting) {
            EditText(context).apply {
                hint = getString(R.string.vault_backup_password_confirm_hint)
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
                maxLines = 1
            }
        } else {
            null
        }
        val content = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            val padding = (24 * resources.displayMetrics.density).toInt()
            setPadding(padding, padding / 2, padding, 0)
            addView(passwordInput)
            confirmationInput?.let { addView(it) }
            addView(TextView(context).apply {
                text = getString(R.string.vault_backup_password_note)
                setPadding(0, padding / 2, 0, 0)
            })
        }
        val dialog = MaterialAlertDialogBuilder(context)
            .setTitle(
                if (exporting) R.string.vault_backup_export_title
                else R.string.vault_backup_import_title
            )
            .setView(content)
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(android.R.string.ok, null)
            .create()
        dialog.setOnShowListener {
            val positive = dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE)
            if (positive == null) {
                Log.e(TAG, "Positive button not found in backup password dialog")
                return@setOnShowListener
            }
            positive.setOnClickListener {
                try {
                    if (passwordInput.text.length < 8) {
                        passwordInput.error = getString(R.string.vault_backup_password_short)
                        return@setOnClickListener
                    }
                    val password = passwordInput.text.toString().toCharArray()
                    val confirmation = confirmationInput?.text?.toString()?.toCharArray()
                    if (confirmation != null && !password.contentEquals(confirmation)) {
                        confirmation.fill('\u0000')
                        password.fill('\u0000')
                        confirmationInput?.error =
                            getString(R.string.vault_backup_password_mismatch)
                        return@setOnClickListener
                    }
                    confirmation?.fill('\u0000')
                    passwordInput.text.clear()
                    confirmationInput?.text?.clear()
                    dialog.dismiss()
                    runBackupOperation(uri, password, exporting)
                } catch (e: Exception) {
                    Log.e(TAG, "Backup password dialog error: ${e.javaClass.simpleName}", e)
                    showToast(getString(R.string.vault_backup_dialog_error, e.message.orEmpty()))
                }
            }
        }
        dialog.show()
    }

    private fun runBackupOperation(uri: Uri, password: CharArray, exporting: Boolean) {
        lifecycleScope.launch {
            try {
                val count = if (exporting) {
                    vaultBackupRepository.export(uri, password)
                } else {
                    vaultBackupRepository.restore(uri, password)
                }
                if (!isAdded) return@launch
                showToast(
                    getString(
                        if (exporting) R.string.vault_backup_export_done
                        else R.string.vault_backup_import_done,
                        count
                    )
                )
                if (!exporting) reloadVault()
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                Log.e(TAG, "Vault backup operation failed: ${e.javaClass.simpleName}", e)
                if (isAdded) {
                    showToast(
                        getString(
                            if (exporting) R.string.vault_backup_export_failed
                            else R.string.vault_backup_import_failed
                        )
                    )
                }
            } finally {
                password.fill('\u0000')
            }
        }
    }

    /**
     * Recorre el árbol SAF y devuelve los Uris de los archivos de audio encontrados.
     * Usa [DocumentsContract] (no depende de androidx.documentfile) y registra si quedaron
     * carpetas sin recorrer por el tope de profundidad [MAX_TREE_DEPTH].
     */
    private fun collectAudioUris(treeUri: Uri): TreeScan {
        val resolver = requireContext().contentResolver
        val out = mutableListOf<Uri>()
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME
        )
        val rootId = DocumentsContract.getTreeDocumentId(treeUri)
        val pending = ArrayDeque<Pair<String, Int>>() // docId to depth
        val seenDirs = mutableSetOf(rootId)
        pending.add(rootId to 0)
        var truncated = false

        while (pending.isNotEmpty()) {
            val (docId, depth) = pending.removeFirst()
            val childrenUri =
                DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, docId) ?: continue
            val cursor = try {
                resolver.query(childrenUri, projection, null, null, null)
            } catch (e: SecurityException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Could not list a SAF folder: ${e.javaClass.simpleName}")
                null
            }
            cursor?.use { c ->
                while (c.moveToNext()) {
                    val childId = c.getString(0)
                    val mime = c.getString(1)
                    if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                        if (seenDirs.add(childId)) {
                            val childDepth = depth + 1
                            if (childDepth > MAX_TREE_DEPTH) {
                                truncated = true
                            } else {
                                pending.add(childId to childDepth)
                            }
                        }
                    } else if (isAudioDoc(mime, c.getString(2))) {
                        out.add(DocumentsContract.buildDocumentUriUsingTree(treeUri, childId))
                    }
                }
            }
        }
        return TreeScan(out, truncated)
    }

    private data class TreeScan(val uris: List<Uri>, val truncated: Boolean)

    private fun isAudioDoc(mime: String?, name: String?): Boolean {
        if (mime != null && mime.startsWith("audio/")) return true
        val lower = name?.lowercase() ?: return false
        return lower.endsWith(".mp3") || lower.endsWith(".flac") ||
            lower.endsWith(".m4a") || lower.endsWith(".ogg") ||
            lower.endsWith(".opus") || lower.endsWith(".wav") ||
            lower.endsWith(".aac") || lower.endsWith(".wma")
    }

    private fun showToast(message: String) {
        if (isAdded) {
            Toast.makeText(requireContext(), message, Toast.LENGTH_SHORT).show()
        }
    }

    companion object {
        private const val TAG = "VaultPickerFragment"

        /** Tope de recursión del árbol SAF (antes 8; carpetas de música pueden anidar más). */
        private const val MAX_TREE_DEPTH = 32

        fun newInstance() = VaultPickerFragment()
    }
}

/**
 * Lista del baúl: un ítem por fila con el título (o el nombre de archivo si el usuario
 * no lo personalizó), artista y duración. Tocar reproduce en privado (F3); mantener apretado
 * abre las opciones (reproducir, editar metadatos, quitar con confirmación).
 */
private class VaultItemAdapter(
    private val onPlay: (VaultItemEntity) -> Unit,
    private val onOptions: (VaultItemEntity) -> Unit
) : RecyclerView.Adapter<VaultItemAdapter.VaultHolder>() {

    private val items = mutableListOf<VaultItemEntity>()

    fun submit(newItems: List<VaultItemEntity>) {
        items.clear()
        items.addAll(newItems)
        notifyDataSetChanged()
    }

    /** Ids en el orden de la lista, para `playVaultQueue`. */
    fun currentIds(): List<Long> = items.map { it.id }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VaultHolder {
        val textView = TextView(parent.context).apply {
            layoutParams = RecyclerView.LayoutParams(
                RecyclerView.LayoutParams.MATCH_PARENT,
                RecyclerView.LayoutParams.WRAP_CONTENT
            )
            val pad = parent.context.resources.displayMetrics.density
            setPadding((pad * 8).toInt(), (pad * 14).toInt(), (pad * 8).toInt(), (pad * 14).toInt())
            textSize = 15f
            isSingleLine = true
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
        return VaultHolder(textView)
    }

    override fun onBindViewHolder(holder: VaultHolder, position: Int) {
        val item = items[position]
        holder.textView.text = displayText(holder.textView.context, item)
        holder.textView.setOnLongClickListener {
            onOptions(item)
            true
        }
        holder.textView.setOnClickListener { onPlay(item) }
    }

    override fun getItemCount(): Int = items.size

    private fun displayText(context: android.content.Context, item: VaultItemEntity): String {
        val name = item.customTitle ?: File(item.blobPath).nameWithoutExtension
        val parts = mutableListOf(name)
        item.customArtist?.takeIf { it.isNotBlank() }?.let { parts.add(it) }
        val minutes = item.durationMs / 60_000L
        if (minutes > 0) parts.add("$minutes min")
        return parts.joinToString("  ·  ")
    }

    class VaultHolder(val textView: TextView) : RecyclerView.ViewHolder(textView)
}
