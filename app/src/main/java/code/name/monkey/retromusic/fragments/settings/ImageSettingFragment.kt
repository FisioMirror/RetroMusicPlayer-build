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
 */
package code.name.monkey.retromusic.fragments.settings

import android.os.Bundle
import android.view.View
import android.widget.EditText
import androidx.preference.Preference
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import code.name.monkey.appthemehelper.common.prefs.supportv7.ATESwitchPreference
import code.name.monkey.retromusic.AUTO_DOWNLOAD_IMAGES_POLICY
import code.name.monkey.retromusic.R
import code.name.monkey.retromusic.extensions.colorButtons
import code.name.monkey.retromusic.extensions.showToast
import code.name.monkey.retromusic.util.ArtistImageKeyProvider
import org.koin.android.ext.android.inject

/**
 * Preferencias de imágenes de portada.
 *
 * A6 — incluye los campos para la clave de Fanart.tv y la de TheAudioDB (clave pública "123"
 * por defecto), que el usuario carga en Preferencias → Imágenes. Nunca se hardcodean ni se loguean.
 */
class ImageSettingFragment : AbsSettingsFragment() {

    private val keys by inject<ArtistImageKeyProvider>()

    override fun invalidateSettings() {
        val autoDownloadImagesPolicy: Preference = findPreference(AUTO_DOWNLOAD_IMAGES_POLICY)!!
        setSummary(autoDownloadImagesPolicy)
        autoDownloadImagesPolicy.setOnPreferenceChangeListener { _, o ->
            setSummary(autoDownloadImagesPolicy, o)
            true
        }
        refreshFanartSummary()
        refreshAudioDbSummary()
    }

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        addPreferencesFromResource(R.xml.pref_images)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val preference: Preference? = findPreference(AUTO_DOWNLOAD_IMAGES_POLICY)
        preference?.let { setSummary(it) }

        findPreference<Preference>("artist_img_fanarttv_key")?.setOnPreferenceClickListener {
            showFanartTvKeyDialog()
            true
        }
        findPreference<Preference>("artist_img_audiodb_key")?.setOnPreferenceClickListener {
            showAudioDbKeyDialog()
            true
        }
    }

    private fun showFanartTvKeyDialog() {
        showTextDialog(
            R.string.artist_img_fanarttv_dialog_title,
            R.string.artist_img_fanarttv_dialog_hint,
            keys.fanartTvApiKey
        ) { value ->
            keys.fanartTvApiKey = value
            refreshFanartSummary()
            showToast(R.string.artist_img_fanarttv_saved, android.widget.Toast.LENGTH_SHORT)
        }
    }

    private fun showAudioDbKeyDialog() {
        showTextDialog(
            R.string.artist_img_audiodb_dialog_title,
            R.string.artist_img_audiodb_dialog_hint,
            keys.audioDbApiKey
        ) { value ->
            keys.audioDbApiKey = value
            refreshAudioDbSummary()
            showToast(R.string.artist_img_audiodb_saved, android.widget.Toast.LENGTH_SHORT)
        }
    }

    private fun showTextDialog(
        titleRes: Int,
        hintRes: Int,
        current: String,
        onSaved: (String) -> Unit
    ) {
        val input = EditText(requireContext()).apply {
            setText(current)
            hint = getString(hintRes)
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

    private fun refreshFanartSummary() {
        findPreference<Preference>("artist_img_fanarttv_key")?.summary = if (keys.fanartTvApiKey.isBlank()) {
            getString(R.string.artist_img_fanarttv_summary)
        } else {
            getString(R.string.artist_img_fanarttv_saved)
        }
    }

    private fun refreshAudioDbSummary() {
        findPreference<Preference>("artist_img_audiodb_key")?.summary = if (keys.audioDbApiKey.isBlank()) {
            getString(R.string.artist_img_audiodb_summary)
        } else {
            getString(R.string.artist_img_audiodb_saved)
        }
    }

    companion object {
        const val KEY_FANARTTV = "artist_img_fanarttv_key"
        const val KEY_AUDIODB = "artist_img_audiodb_key"
    }
}
