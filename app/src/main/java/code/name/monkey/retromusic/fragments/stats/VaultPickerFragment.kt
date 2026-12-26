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
import code.name.monkey.retromusic.helper.MusicPlayerRemote
import code.name.monkey.retromusic.service.vault.VaultLockManager
import code.name.monkey.retromusic.service.vault.VaultPinHasher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.android.ext.android.inject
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

    /** Estado de desbloqueo en memoria; se pierde al salir o ir a segundo plano. */
    private var unlocked = false
    private var biometricPrompt: BiometricPrompt? = null

    /** Lista de lo ya guardado en el baúl (F3). */
    private val vaultAdapter = VaultItemAdapter(
        onPlay = { item -> MusicPlayerRemote.playFromVault(item.id) },
        onOptions = { item -> showItemOptions(item) }
    )

    /** Carpeta completa: se abre el árbol SAF y se recorren los hijos. */
    private val pickFolder = registerForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        uri?.let { onFolderSelected(it) }
    }

    /** Archivos sueltos: ACTION_OPEN_DOCUMENT con multi-selección. */
    private val pickFiles = registerForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) addFiles(uris.toList())
    }

    private val createBackup = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        uri?.let { requestBackupPassword(it, exporting = true) }
    }

    private val pickBackup = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri?.let { requestBackupPassword(it, exporting = false) }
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
        applyLockState()
    }

    override fun onStop() {
        super.onStop()
        // Al salir o mandar la app a segundo plano se vuelve a pedir el bloqueo.
        unlocked = false
        _binding?.etVaultPin?.text?.clear()
    }

    override fun onDestroyView() {
        activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        biometricPrompt = null
        super.onDestroyView()
        _binding = null
    }

    /** Muestra la pantalla de bloqueo o el contenido según el estado de [VaultLockManager]. */
    private fun applyLockState() {
        val b = _binding ?: return
        val lockEnabled = VaultLockManager.isLockEnabled(requireContext())
        val locked = lockEnabled && !unlocked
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

    private fun attemptPinUnlock() {
        val b = _binding ?: return
        val pin = b.etVaultPin.text.toString()
        if (VaultLockManager.verifyPin(requireContext(), pin)) {
            unlocked = true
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
                    unlocked = true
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
                unlocked = true
                dialog.dismiss()
                updateLockSettingsLabel()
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
                        unlocked = true
                        dialog.dismiss()
                        updateLockSettingsLabel()
                        applyLockState()
                        showToast(getString(R.string.vault_lock_removed))
                    }
            }
        }
        dialog.show()
    }

    // ── F3: metadatos genéricos del baúl ────────────────────────────────────

    private fun showItemOptions(item: VaultItemEntity) {
        val options = arrayOf(
            getString(R.string.vault_item_play),
            getString(R.string.vault_item_edit),
            getString(R.string.vault_item_delete)
        )
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.vault_item_options_title)
            .setItems(options) { _, which ->
                when (which) {
                    0 -> MusicPlayerRemote.playFromVault(item.id)
                    1 -> showEditMetadataDialog(item)
                    2 -> confirmDelete(item)
                }
            }
            .show()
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

    private fun onFolderSelected(treeUri: Uri) {
        lifecycleScope.launch {
            val uris = withContext(Dispatchers.IO) { collectAudioUris(treeUri) }
            val (added, failed) = addUris(uris)
            showToast(getString(R.string.vault_import_result, added, failed))
            reloadVault()
        }
    }

    private fun addFiles(uris: List<Uri>) {
        lifecycleScope.launch {
            val (added, failed) = addUris(uris)
            showToast(getString(R.string.vault_import_result, added, failed))
            reloadVault()
        }
    }

    private suspend fun addUris(uris: List<Uri>): Pair<Int, Int> = withContext(Dispatchers.IO) {
        var added = 0
        var failed = 0
        uris.forEach { uri ->
            try {
                if (vaultRepository.addToVault(uri) != null) added++ else failed++
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                Log.e(TAG, "Could not securely add an audio file: ${e.javaClass.simpleName}", e)
                failed++
            }
        }
        added to failed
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
            dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE).setOnClickListener {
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
     * Usa [DocumentsContract] (no depende de androidx.documentfile).
     */
    private fun collectAudioUris(treeUri: Uri): List<Uri> {
        val resolver = requireContext().contentResolver
        try {
            resolver.takePersistableUriPermission(
                treeUri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        } catch (e: SecurityException) {
            // El proveedor no permite permisos persistibles; el acceso dura esta ejecución.
        }

        val out = mutableListOf<Uri>()
        val childrenUri =
            DocumentsContract.buildChildDocumentsUriUsingTree(
                treeUri,
                DocumentsContract.getTreeDocumentId(treeUri)
            ) ?: return out

        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME
        )

        val pending = ArrayDeque<Pair<String, String?>>() // docId to mimeType
        resolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
            while (cursor.moveToNext()) {
                val docId = cursor.getString(0)
                val mime = cursor.getString(1)
                if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                    pending.add(docId to mime)
                } else if (isAudioDoc(mime, cursor.getString(2))) {
                    out.add(DocumentsContract.buildDocumentUriUsingTree(treeUri, docId))
                }
            }
        }

        // Niveles anidados (profundidad acotada para no recorrer árboles gigantes).
        var depth = 0
        while (pending.isNotEmpty() && depth < 8) {
            depth++
            val docId = pending.removeFirst().first
            val nestedUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, docId)
                ?: continue
            resolver.query(nestedUri, projection, null, null, null)?.use { cursor ->
                while (cursor.moveToNext()) {
                    val childId = cursor.getString(0)
                    val mime = cursor.getString(1)
                    if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                        pending.add(childId to mime)
                    } else if (isAudioDoc(mime, cursor.getString(2))) {
                        out.add(DocumentsContract.buildDocumentUriUsingTree(treeUri, childId))
                    }
                }
            }
        }
        return out
    }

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
