/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.service.djia

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LlmRuntimePolicyTest {
    @Test
    fun permiteGeneracionConRecursosSuficientes() {
        assertTrue(LlmRuntimePolicy.isAllowed(80, 35f, false, false))
        assertTrue(LlmRuntimePolicy.isAllowed(10, 35f, false, true))
    }

    @Test
    fun bloqueaAhorroBateriaBajaSinCargaYCalor() {
        assertFalse(LlmRuntimePolicy.isAllowed(80, 35f, true, false))
        assertFalse(LlmRuntimePolicy.isAllowed(10, 35f, false, false))
        assertFalse(LlmRuntimePolicy.isAllowed(80, 46f, false, false))
    }

    @Test
    fun valoresDesconocidosNoBloqueanPorSiSolos() {
        assertTrue(LlmRuntimePolicy.isAllowed(null, null, false, false))
    }
}
