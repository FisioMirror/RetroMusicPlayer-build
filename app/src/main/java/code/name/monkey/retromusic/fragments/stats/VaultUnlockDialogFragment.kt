/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.fragments.stats

import android.app.Dialog
import android.content.Context
import android.content.DialogInterface
import android.os.Bundle
import android.text.InputFilter
import android.text.InputType
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.switchmaterial.SwitchMaterial
import code.name.monkey.retromusic.R
import code.name.monkey.retromusic.extensions.showToast
import code.name.monkey.retromusic.fragments.LibraryViewModel
import code.name.monkey.retromusic.service.vault.VaultLockManager
import code.name.monkey.retromusic.service.vault.VaultPinHasher
import code.name.monkey.retromusic.service.vault.VaultSessionOptions
import code.name.monkey.retromusic.service.vault.VaultSessionPreferences
import org.koin.android.ext.android.inject
import org.koin.androidx.viewmodel.ext.android.activityViewModel

class VaultUnlockDialogFragment : DialogFragment() {

    private val vaultPreferences: VaultSessionPreferences by inject()
    private val libraryViewModel: LibraryViewModel by activityViewModel()
    private var biometricPrompt: BiometricPrompt? = null

    private lateinit var pinInput: EditText
    private lateinit var showInLibrary: SwitchMaterial
    private lateinit var showInNotifications: SwitchMaterial
    private lateinit var showTitle: SwitchMaterial
    private lateinit var showArtist: SwitchMaterial
    private lateinit var showAlbum: SwitchMaterial
    private lateinit var showArtwork: SwitchMaterial
    private lateinit var publicNotification: SwitchMaterial
    private lateinit var allowFavorites: SwitchMaterial

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val context = requireContext()
        val unlocked = libraryViewModel.vaultUnlocked.value == true
        val options = vaultPreferences.options
        val content = optionContent(context, options, unlocked)
        val builder = MaterialAlertDialogBuilder(context)
            .setTitle(R.string.vault_session_options)
            .setMessage(R.string.vault_session_options_summary)
            .setView(content)
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(
                if (unlocked) R.string.vault_lock_save else R.string.vault_lock_unlock,
                null
            )
        if (unlocked) {
            builder.setNeutralButton(R.string.vault_lock_action, null)
        }
        val dialog = builder.create()
        dialog.setOnShowListener {
            dialog.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener {
                if (unlocked) {
                    saveOptions()
                    libraryViewModel.vaultOptionsChanged()
                    dismiss()
                } else {
                    verifyAndUnlock()
                }
            }
            if (unlocked) {
                dialog.getButton(DialogInterface.BUTTON_NEUTRAL).setOnClickListener {
                    libraryViewModel.lockVault()
                    context.showToast(getString(R.string.vault_locked_success))
                    dismiss()
                }
            }
        }
        return dialog
    }

    override fun onStart() {
        super.onStart()
        if (libraryViewModel.vaultUnlocked.value != true && shouldShowBiometric()) {
            val biometricButton = (dialog as? androidx.appcompat.app.AlertDialog)
                ?.getButton(DialogInterface.BUTTON_NEGATIVE)
            biometricButton?.text = getString(R.string.vault_lock_biometric_button)
            biometricButton?.setOnClickListener { launchBiometricUnlock() }
        }
    }

    private fun optionContent(
        context: Context,
        options: VaultSessionOptions,
        unlocked: Boolean
    ): View {
        val density = resources.displayMetrics.density
        val padding = (20 * density).toInt()
        val fields = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(padding, 0, padding, 0)
        }
        if (!unlocked && VaultLockManager.isLockEnabled(context)) {
            pinInput = EditText(context).apply {
                hint = getString(R.string.vault_lock_pin_hint)
                inputType = InputType.TYPE_CLASS_NUMBER or
                    InputType.TYPE_NUMBER_VARIATION_PASSWORD
                filters = arrayOf(InputFilter.LengthFilter(VaultPinHasher.MAX_PIN_LENGTH))
                maxLines = 1
            }
            fields.addView(pinInput)
        } else {
            pinInput = EditText(context)
        }
        showInLibrary = switch(context, R.string.vault_show_in_library, options.showInLibrary)
        showInNotifications = switch(
            context,
            R.string.vault_show_notifications,
            options.showInNotifications
        )
        showTitle = switch(context, R.string.vault_show_title, options.showTitle)
        showArtist = switch(context, R.string.vault_show_artist, options.showArtist)
        showAlbum = switch(context, R.string.vault_show_album, options.showAlbum)
        showArtwork = switch(context, R.string.vault_show_artwork, options.showArtwork)
        publicNotification = switch(
            context,
            R.string.vault_public_notification,
            options.publicNotification
        )
        allowFavorites = switch(
            context,
            R.string.vault_allow_favorites,
            options.allowFavorites
        )
        listOf(
            showInLibrary,
            showInNotifications,
            showTitle,
            showArtist,
            showAlbum,
            showArtwork,
            publicNotification,
            allowFavorites
        ).forEach(fields::addView)
        fields.addView(TextView(context).apply {
            text = getString(R.string.vault_show_in_library_summary)
            setPadding(0, (8 * density).toInt(), 0, 0)
        })
        return ScrollView(context).apply {
            addView(fields)
        }
    }

    private fun switch(context: Context, title: Int, checked: Boolean) = SwitchMaterial(context).apply {
        setText(title)
        isChecked = checked
        minHeight = (48 * resources.displayMetrics.density).toInt()
    }

    private fun verifyAndUnlock() {
        if (VaultLockManager.isLockEnabled(requireContext()) &&
            !VaultLockManager.verifyPin(requireContext(), pinInput.text.toString())
        ) {
            pinInput.error = getString(R.string.vault_lock_wrong_pin)
            return
        }
        unlock()
    }

    private fun unlock() {
        saveOptions()
        libraryViewModel.unlockVault()
        requireContext().showToast(getString(R.string.vault_unlock_success))
        dismiss()
    }

    private fun saveOptions() {
        vaultPreferences.options = VaultSessionOptions(
            showInLibrary = showInLibrary.isChecked,
            showInNotifications = showInNotifications.isChecked,
            showTitle = showTitle.isChecked,
            showArtist = showArtist.isChecked,
            showAlbum = showAlbum.isChecked,
            showArtwork = showArtwork.isChecked,
            publicNotification = publicNotification.isChecked,
            allowFavorites = allowFavorites.isChecked
        )
    }

    private fun shouldShowBiometric(): Boolean =
        VaultLockManager.isBiometricEnabled(requireContext()) &&
            VaultLockManager.isBiometricAvailable(requireContext())

    private fun launchBiometricUnlock() {
        val activity = activity ?: return
        val prompt = BiometricPrompt(
            activity,
            ContextCompat.getMainExecutor(activity),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    if (!isAdded || !lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) return
                    unlock()
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    if (!isAdded) return
                    if (errorCode != BiometricPrompt.ERROR_NEGATIVE_BUTTON &&
                        errorCode != BiometricPrompt.ERROR_USER_CANCELED &&
                        errorCode != BiometricPrompt.ERROR_CANCELED
                    ) {
                        requireContext().showToast(getString(R.string.vault_lock_biometric_failed))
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

    override fun onDestroyView() {
        biometricPrompt = null
        super.onDestroyView()
    }

    companion object {
        private const val TAG = "VaultUnlockDialog"

        fun show(fragment: Fragment) {
            VaultUnlockDialogFragment().show(fragment.parentFragmentManager, TAG)
        }
    }
}
