/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.service.tagflow

import android.app.Application
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class TagAutoWriteSettingsStoreTest {

    private lateinit var context: Application
    private lateinit var store: TagAutoWriteSettingsStore

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        context.getSharedPreferences(TagAutoWriteSettingsStore.PREFS_NAME, 0).edit().clear().commit()
        store = TagAutoWriteSettingsStore(context)
    }

    @Test
    fun porDefectoApagadaYSoloCompletaVacios() {
        val settings = store.load()

        assertFalse(settings.enabled)
        assertEquals(TagAutoWriteSettings.DEFAULT_THRESHOLD, settings.threshold, 0f)
        assertEquals(TagAutoWriteSettings.DEFAULT_MAX_PER_RUN, settings.maxPerRun)
        assertTrue(settings.fillOnlyMissingFields)
    }

    @Test
    fun guardaYRecargaConSanitizacion() {
        store.save(
            TagAutoWriteSettings(
                enabled = true,
                threshold = 50f,
                maxPerRun = 500,
                fillOnlyMissingFields = false
            )
        )

        val loaded = TagAutoWriteSettingsStore(context).load()

        assertTrue(loaded.enabled)
        assertEquals(TagAutoWriteSettings.MIN_THRESHOLD, loaded.threshold, 0f)
        assertEquals(TagAutoWriteSettings.MAX_PER_RUN, loaded.maxPerRun)
        assertFalse(loaded.fillOnlyMissingFields)
    }

    @Test
    fun registraYLeeLaUltimaCorrida() {
        assertFalse(store.lastRun().hasData)

        store.recordRun(written = 3, failed = 1, review = 2, at = 1_700_000_000_000L)

        val run = store.lastRun()
        assertTrue(run.hasData)
        assertEquals(1_700_000_000_000L, run.at)
        assertEquals(3, run.written)
        assertEquals(1, run.failed)
        assertEquals(2, run.review)

        store.clearLastRun()
        assertFalse(store.lastRun().hasData)
    }

    @Test
    fun apagarConservaConfiguracionYUltimaCorrida() {
        store.save(TagAutoWriteSettings(enabled = true, threshold = 95f, maxPerRun = 10))
        store.recordRun(written = 2, failed = 0, review = 0, at = 123L)
        store.save(store.load().copy(enabled = false))

        val reloaded = store.load()
        assertFalse(reloaded.enabled)
        assertEquals(95f, reloaded.threshold, 0f)
        assertEquals(10, reloaded.maxPerRun)
        assertEquals(2, store.lastRun().written)
    }
}
