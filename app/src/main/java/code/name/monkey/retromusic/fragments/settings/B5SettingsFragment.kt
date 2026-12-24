/*
 * Copyright (c) 2020 Hemanth Savarla.
 *
 * Licensed under the GNU General Public License v3
 *
 * This is free software: you can redistribute it and/or modify it
 * under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either at your option) any later version.
 *
 * This software is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY;
 * without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.
 * See the GNU General Public License for more details.
 */
package code.name.monkey.retromusic.fragments.settings

import android.content.SharedPreferences
import android.os.Bundle
import androidx.preference.Preference
import code.name.monkey.retromusic.R
import code.name.monkey.retromusic.LYRICS_NETEASE_FALLBACK
import code.name.monkey.retromusic.LYRICS_REMOTE_ENABLED
import code.name.monkey.retromusic.util.PreferenceUtil

/**
 * B5 — Pantalla de ajustes de letras remotas (LRCLIB primario → NetEase fallback opt-in).
 *
 * Carga [R.xml.pref_b5] con los dos switches propios de B5:
 *  - [LYRICS_REMOTE_ENABLED]: activa la búsqueda remota de letras.
 *  - [LYRICS_NETEASE_FALLBACK]: NetEase como fallback (depende de la anterior).
 */
class B5SettingsFragment : AbsSettingsFragment(),
    SharedPreferences.OnSharedPreferenceChangeListener {

    override fun invalidateSettings() {
        // Los switches de B5 no necesitan summary dinámico; se muestran tal cual.
    }

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        addPreferencesFromResource(R.xml.pref_b5)
    }

    override fun onViewCreated(view: android.view.View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        PreferenceUtil.registerOnSharedPreferenceChangedListener(this)
    }

    override fun onDestroyView() {
        super.onDestroyView()
        PreferenceUtil.unregisterOnSharedPreferenceChangedListener(this)
    }

    override fun onSharedPreferenceChanged(sharedPreferences: SharedPreferences, key: String?) {
        if (key == null) return
        when (key) {
            LYRICS_REMOTE_ENABLED, LYRICS_NETEASE_FALLBACK -> {
                val preference: Preference? = findPreference(key)
                preference?.summary = if (sharedPreferences.getBoolean(key, false)) {
                    requireActivity().getString(R.string.b5_lyrics_found)
                } else {
                    requireActivity().getString(R.string.b5_lyrics_not_found)
                }
            }
        }
    }
}
