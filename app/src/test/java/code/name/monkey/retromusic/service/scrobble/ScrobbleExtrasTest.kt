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
package code.name.monkey.retromusic.service.scrobble

import code.name.monkey.retromusic.network.LastFmSigner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScrobbleExtrasTest {

    @Test
    fun motivoDelFallo_mapeaCodigosDelDispatcher() {
        assertNull(ScrobbleFailureKind.fromCode(null))
        assertNull(ScrobbleFailureKind.fromCode(""))
        assertEquals(ScrobbleFailureKind.NETWORK, ScrobbleFailureKind.fromCode("lb_net"))
        assertEquals(ScrobbleFailureKind.NETWORK, ScrobbleFailureKind.fromCode("lfm_net"))
        assertEquals(ScrobbleFailureKind.RATE_LIMIT, ScrobbleFailureKind.fromCode("lb_429"))
        assertEquals(ScrobbleFailureKind.RATE_LIMIT, ScrobbleFailureKind.fromCode("lfm_29"))
        assertEquals(ScrobbleFailureKind.AUTH, ScrobbleFailureKind.fromCode("lb_401"))
        assertEquals(ScrobbleFailureKind.AUTH, ScrobbleFailureKind.fromCode("lfm_9"))
        assertEquals(ScrobbleFailureKind.CONFIG, ScrobbleFailureKind.fromCode("lfm_10"))
        assertEquals(ScrobbleFailureKind.BAD_REQUEST, ScrobbleFailureKind.fromCode("lb_400"))
        assertEquals(ScrobbleFailureKind.SERVER, ScrobbleFailureKind.fromCode("lb_503"))
        assertEquals(ScrobbleFailureKind.SERVER, ScrobbleFailureKind.fromCode("lfm_16"))
        assertEquals(ScrobbleFailureKind.UNKNOWN, ScrobbleFailureKind.fromCode("lb_418"))
    }

    @Test
    fun extras_nuncaParaElBaul_niSinOptIn() {
        assertTrue(ScrobbleExtras.shouldSendExtra(false, true, true, "A", "T"))
        assertFalse(ScrobbleExtras.shouldSendExtra(true, true, true, "A", "T"))
        assertFalse(ScrobbleExtras.shouldSendExtra(false, false, true, "A", "T"))
        assertFalse(ScrobbleExtras.shouldSendExtra(false, true, false, "A", "T"))
        assertFalse(ScrobbleExtras.shouldSendExtra(false, true, true, " ", "T"))
    }

    @Test
    fun favorito_soloCambioSobreLaMismaCancion() {
        assertFalse("primer aviso", ScrobbleExtras.isRealFavoriteChange(null, null, 1, true))
        assertFalse("otra pista", ScrobbleExtras.isRealFavoriteChange(1, false, 2, true))
        assertFalse("mismo valor", ScrobbleExtras.isRealFavoriteChange(1, true, 1, true))
        assertTrue(ScrobbleExtras.isRealFavoriteChange(1, false, 1, true))
        assertTrue(ScrobbleExtras.isRealFavoriteChange(1, true, 1, false))
    }

    @Test
    fun lastFm_firmaSinFormat() {
        val f = ScrobbleExtras.lastFmLoveFields("A", "T", true, "key", "sk", "secret")
        assertEquals("track.love", f["method"])
        assertEquals("json", f["format"])
        val signable = f - "api_sig" - "format"
        assertEquals(LastFmSigner.sign(signable, "secret"), f["api_sig"])
        assertEquals(
            "track.unlove",
            ScrobbleExtras.lastFmLoveFields("A", "T", false, "key", "sk", "secret")["method"]
        )
        val np = ScrobbleExtras.lastFmNowPlayingFields("A", "T", "", 0, "key", "sk", "secret")
        assertFalse("sin álbum ni duración no se mandan", np.containsKey("album") || np.containsKey("duration"))
    }
}
