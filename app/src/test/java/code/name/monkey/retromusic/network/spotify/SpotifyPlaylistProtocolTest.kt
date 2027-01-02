/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.network.spotify

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class SpotifyPlaylistProtocolTest {

    private fun local(title: String, artist: String) = SpotifyLocalTrack(title, artist)

    private fun remote(
        id: String,
        title: String,
        artist: String,
        album: String = ""
    ) = SpotifyRemoteTrack(
        id = id,
        uri = "spotify:track:$id",
        title = title,
        artist = artist,
        album = album
    )

    @Test
    fun normalizaTildesMayusculasYPuntuacion() {
        val local = local("Café del Mar!", "Él Último")
        val remote = remote("1", "cafe del mar", "el ultimo")

        assertEquals(1f, SpotifyPlaylistProtocol.score(local, remote), 0.001f)
    }

    @Test
    fun bestMatchPrefiereTituloYArtistaExactosSobreContenedores() {
        val local = local("Blinding Lights", "The Weeknd")
        val candidates = listOf(
            remote("cover", "Blinding Lights (Cover)", "Some Band"),
            remote("original", "Blinding Lights", "The Weeknd"),
            remote("remix", "Blinding Lights", "The Weeknd Tribute")
        )

        val match = SpotifyPlaylistProtocol.bestMatch(local, 0, candidates)

        assertNotNull(match)
        assertEquals("original", match!!.track.id)
        assertTrue(match.score >= SpotifyPlaylistProtocol.MIN_MATCH_SCORE)
    }

    @Test
    fun bestMatchRechazaCandidatosDebajoDelUmbral() {
        val local = local("Canción Totalmente Distinta", "Artista Uno")
        val candidates = listOf(remote("x", "Otra Cosa", "Otro Artista"))

        assertNull(SpotifyPlaylistProtocol.bestMatch(local, 0, candidates))
    }

    @Test
    fun matchSearchesMapeaCoincidenciasYJuntaSinCoincidencia() {
        val locals = listOf(
            local("Uno", "Artista"),
            local("Inexistente", "Nadie"),
            local("Dos", "Artista")
        )
        val searches = listOf(
            listOf(remote("1", "Uno", "Artista")),
            emptyList(),
            listOf(remote("2", "Dos", "Artista"), remote("2b", "Dos (Live)", "Artista"))
        )

        val mapping = SpotifyPlaylistProtocol.matchSearches(locals, searches)

        assertEquals(listOf("spotify:track:1", "spotify:track:2"), mapping.matchedUris)
        assertEquals(listOf("Inexistente"), mapping.unmatched.map { it.title })
        assertEquals(listOf(0, 2), mapping.matches.map { it.localIndex })
    }

    @Test
    fun matchSearchesExigeCandidatosPorPista() {
        try {
            SpotifyPlaylistProtocol.matchSearches(listOf(local("A", "B")), emptyList())
            fail("Debió fallar si falta la lista de candidatos")
        } catch (expected: IllegalArgumentException) {
            // ok
        }
    }

    @Test
    fun planCreateSinCoincidenciasEsNoOp() {
        val mapping = SpotifyTrackMapping(emptyList(), listOf(local("A", "B")))
        val plan = SpotifyPlaylistProtocol.planCreate("user1", "Mi Lista", mapping)

        assertTrue(plan.isNoOp)
        assertFalse(plan.hasWrites)
        assertEquals(SpotifySyncMode.CREATE_NEW, plan.mode)
        assertTrue(plan.summary().contains("Sin cambios"))
    }

    @Test
    fun planCreateArmaOperacionConUrisYRecortaDescripcion() {
        val mapping = SpotifyTrackMapping(
            matches = listOf(
                SpotifyTrackMatch(0, local("A", "B"), remote("1", "A", "B"), 1f),
                SpotifyTrackMatch(1, local("C", "D"), remote("2", "C", "D"), 1f)
            ),
            unmatched = emptyList()
        )
        val longDescription = "x".repeat(400)

        val plan = SpotifyPlaylistProtocol.planCreate(
            userId = "user1",
            name = "  Mi Lista  ",
            mapping = mapping,
            description = longDescription,
            public = true
        )

        assertEquals("Mi Lista", plan.targetName)
        val operation = plan.operations.single() as SpotifySyncOperation.CreatePlaylist
        assertEquals("user1", operation.userId)
        assertEquals(listOf("spotify:track:1", "spotify:track:2"), operation.uris)
        assertEquals(300, operation.descriptionText.length)
        assertTrue(operation.public)
        assertTrue(plan.hasWrites)
    }

    @Test
    fun planCreateValidaNombreYUsuario() {
        val mapping = SpotifyTrackMapping(emptyList(), emptyList())
        try {
            SpotifyPlaylistProtocol.planCreate("", "Lista", mapping)
            fail("Sin usuario debe fallar")
        } catch (expected: IllegalArgumentException) {
            // ok
        }
        try {
            SpotifyPlaylistProtocol.planCreate("user", "   ", mapping)
            fail("Sin nombre debe fallar")
        } catch (expected: IllegalArgumentException) {
            // ok
        }
        try {
            SpotifyPlaylistProtocol.planCreate("user", "x".repeat(101), mapping)
            fail("Nombre > 100 debe fallar")
        } catch (expected: IllegalArgumentException) {
            // ok
        }
    }

    @Test
    fun planUpdateSinCambiosEsNoOpYConCambiosReemplazaItems() {
        val playlist = SpotifyPlaylistRef("p1", "Mi Lista")
        val mapping = SpotifyTrackMapping(
            matches = listOf(
                SpotifyTrackMatch(0, local("A", "B"), remote("1", "A", "B"), 1f),
                SpotifyTrackMatch(1, local("C", "D"), remote("2", "C", "D"), 1f)
            ),
            unmatched = emptyList()
        )

        val same = SpotifyPlaylistProtocol.planUpdate(
            playlist,
            mapping,
            listOf("spotify:track:1", "spotify:track:2")
        )
        assertTrue(same.isNoOp)
        assertEquals("p1", same.existingPlaylistId)

        val changed = SpotifyPlaylistProtocol.planUpdate(
            playlist,
            mapping,
            listOf("spotify:track:1")
        )
        val operation = changed.operations.single() as SpotifySyncOperation.ReplaceItems
        assertEquals("p1", operation.playlistId)
        assertEquals(listOf("spotify:track:1", "spotify:track:2"), operation.uris)

        val emptyDesired = SpotifyPlaylistProtocol.planUpdate(
            playlist,
            SpotifyTrackMapping(emptyList(), listOf(local("A", "B"))),
            listOf("spotify:track:1")
        )
        assertTrue(emptyDesired.isNoOp)
    }

    @Test
    fun chunkUrisRespetaElMaximoDe100() {
        assertTrue(SpotifyPlaylistProtocol.chunkUris(emptyList()).isEmpty())

        val uris = (1..250).map { "spotify:track:$it" }
        val chunks = SpotifyPlaylistProtocol.chunkUris(uris)

        assertEquals(listOf(100, 100, 50), chunks.map { it.size })
        assertEquals(uris, chunks.flatten())
    }

    @Test
    fun findPlaylistByNameIgnoraTildesYMayusculas() {
        val playlists = listOf(
            SpotifyPlaylistRef("a", "Otra"),
            SpotifyPlaylistRef("b", "Éxitos de Verano")
        )

        assertEquals("b", SpotifyPlaylistProtocol.findPlaylistByName(playlists, "exitos de verano")?.id)
        assertNull(SpotifyPlaylistProtocol.findPlaylistByName(playlists, "   "))
    }
}
