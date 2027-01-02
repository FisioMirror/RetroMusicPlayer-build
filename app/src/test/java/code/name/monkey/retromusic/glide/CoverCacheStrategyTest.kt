/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.glide

import com.bumptech.glide.load.engine.DiskCacheStrategy
import org.junit.Assert.assertEquals
import org.junit.Test

/** N12 — las portadas del baúl nunca van a la caché binaria persistente de Glide. */
class CoverCacheStrategyTest {

    @Test
    fun portadaDelBaulNoUsaCacheDeDisco() {
        assertEquals(DiskCacheStrategy.NONE, RetroGlideExtension.coverDiskCacheStrategy(isVault = true))
    }

    @Test
    fun portadaPublicaUsaCacheDeRecursos() {
        assertEquals(DiskCacheStrategy.RESOURCE, RetroGlideExtension.coverDiskCacheStrategy(isVault = false))
    }
}
