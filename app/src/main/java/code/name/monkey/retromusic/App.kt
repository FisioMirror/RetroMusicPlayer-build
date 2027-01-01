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
package code.name.monkey.retromusic

import android.app.Application
import androidx.preference.PreferenceManager
import cat.ereza.customactivityoncrash.config.CaocConfig
import code.name.monkey.appthemehelper.ThemeStore
import code.name.monkey.appthemehelper.util.VersionUtils
import code.name.monkey.retromusic.activities.ErrorActivity
import code.name.monkey.retromusic.activities.MainActivity
import code.name.monkey.retromusic.appshortcuts.DynamicShortcutManager
import code.name.monkey.retromusic.helper.WallpaperAccentManager
import code.name.monkey.retromusic.network.NetworkOutgoingLog
import code.name.monkey.retromusic.repository.CoverDiskCache
import code.name.monkey.retromusic.service.djia.DjAssistantContextStore
import code.name.monkey.retromusic.service.djia.DjSessionStateStore
import code.name.monkey.retromusic.service.identify.PendingTagRetryWorker
import code.name.monkey.retromusic.service.tasks.TaskHistoryManager
import code.name.monkey.retromusic.service.vault.VaultCryptoStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.GlobalContext
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin

class App : Application() {

    private val wallpaperAccentManager = WallpaperAccentManager(this)

    /** Scope de tareas de limpieza del proceso (vive lo que vive la app). */
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        instance = this

        // F2: las copias descifradas del baúl en cacheDir/vault-playback no deben sobrevivir
        // al arranque del proceso (muerte previa, crash o una liberación fallida del player).
        // Se borra antes de que cualquier reproductor/servicio cree copias nuevas.
        appScope.launch { VaultCryptoStore.clearPlaybackCache(this@App) }

        // I5: barrido periódico de portadas vencidas al arrancar el proceso (acotado al TTL).
        appScope.launch {
            runCatching { CoverDiskCache(this@App).purgeExpired() }
        }

        // N14: registro de hosts contactados (solo host + propósito, sin tokens ni queries).
        NetworkOutgoingLog.init(this)

        // En Robolectric se recrea la Application por test pero Koin vive en el classloader
        // del sandbox: sin reiniciarlo el 2.º test falla con KoinAppAlreadyStartedException.
        // En producción no hay Koin previo al arrancar (una sola Application por proceso).
        runCatching { stopKoin() }
        startKoin {
            androidContext(this@App)
            modules(appModules)
        }
        GlobalContext.get().get<TaskHistoryManager>()
        val savedDjSession = GlobalContext.get().get<DjSessionStateStore>().read()
        DjAssistantContextStore.update {
            it.copy(
                mood = savedDjSession.mood,
                status = savedDjSession.status,
                activity = savedDjSession.activity
            )
        }
        // C5: solo consulta la cola vencida; nunca modifica tags sin revisión.
        PendingTagRetryWorker.schedule(this)
        // Tema por defecto (Pase UI/UX 8): acento teal sobrio en vez del morado base de
        // Material 3. La migración v3→v4 solo cambia el acento si seguía siendo el morado
        // por defecto (#7C4DFF); si el usuario eligió otro color explícito, se respeta.
        if (!ThemeStore.isConfigured(this, 4)) {
            val oldPurpleDefault = android.graphics.Color.parseColor("#7C4DFF")
            val storedAccent = ThemeStore.rawAccentColor(this, oldPurpleDefault)
            val themeEditor = ThemeStore.editTheme(this)
                .coloredNavigationBar(true)
            if (storedAccent == oldPurpleDefault) {
                themeEditor.accentColorRes(R.color.ui8_default_accent)
            }
            themeEditor.commit()
        }
        wallpaperAccentManager.init()

        if (VersionUtils.hasNougatMR())
            DynamicShortcutManager(this).initDynamicShortcuts()

        // setting Error activity
        CaocConfig.Builder.create().errorActivity(ErrorActivity::class.java)
            .restartActivity(MainActivity::class.java).apply()

        // Set Default values for now playing preferences
        // This will reduce startup time for now playing settings fragment as Preference listener of AbsSlidingMusicPanelActivity won't be called
        PreferenceManager.setDefaultValues(this, R.xml.pref_now_playing_screen, false)
    }

    override fun onTerminate() {
        super.onTerminate()
        wallpaperAccentManager.release()
    }

    companion object {
        private var instance: App? = null

        fun getContext(): App {
            return instance!!
        }

        fun isProVersion(): Boolean {
            return true
        }
    }
}
