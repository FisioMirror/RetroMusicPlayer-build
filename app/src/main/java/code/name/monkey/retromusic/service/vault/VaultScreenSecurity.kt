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
 */
package code.name.monkey.retromusic.service.vault

import android.app.Activity
import android.content.Context
import android.view.WindowManager
import code.name.monkey.retromusic.model.Song

/**
 * F4/N12 — protege las pantallas que muestran una pista del baúl con `FLAG_SECURE`
 * (sin capturas, grabaciones de pantalla ni miniatura en "Recientes").
 *
 * La decisión se concentra en [shouldSecure] para poder testearla en JVM; [apply] sólo toca
 * la ventana de la actividad y tolera ventanas ya destruidas.
 */
object VaultScreenSecurity {

    /** true si la ventana debe quedar protegida mientras suena [song]. */
    fun shouldSecure(song: Song?, context: Context): Boolean =
        song != null && song.isVaultContent(context)

    /** Aplica o quita `FLAG_SECURE` en [activity] según [secure]. */
    fun apply(activity: Activity?, secure: Boolean) {
        val window = activity?.window ?: return
        try {
            if (secure) {
                window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
            } else {
                window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            }
        } catch (_: Exception) {
            // Ventana ya destruida o actividad terminando: no hay nada que proteger.
        }
    }
}
