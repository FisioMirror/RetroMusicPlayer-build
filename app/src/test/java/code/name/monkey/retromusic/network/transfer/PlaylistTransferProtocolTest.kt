/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.network.transfer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class PlaylistTransferProtocolTest {

    private fun local(title: String, artist: String) = ConnectorLocalTrack(title, artist)

    private fun remote(id: String, title: String, artist: String) =
        ConnectorRemoteTrack(id, title, artist)

    @Test
    fun normalizaAcentosMayusculasYPuntuacion() {
        assertEquals(
            "cafe del mar el ultimo",
            PlaylistTransferProtocol.normalize("  Café del Mar — Él Último! ")
        )
        assertEquals(1f, PlaylistTransferProtocol.score(
            local("Café del Mar", "Él Último"),
            remote("1", "cafe del mar", "el ultimo")
        ), 0.001f)
    }

    @Test
    fun bestMatchPrefiereLaCoincidenciaExactaYRespetaElUmbral() {
        val local = local("Blinding Lights", "The Weeknd")
        val match = PlaylistTransferProtocol.bestMatch(
            local,
            0,
            listOf(
                remote("cover", "Blinding Lights (Cover)", "Otro"),
                remote("ok", "Blinding Lights", "The Weeknd")
            )
        )
        assertNotNull(match)
        assertEquals("ok", match!!.remote.id)

        assertNull(
            PlaylistTransferProtocol.bestMatch(
                local("Totalmente Distinta", "Artista"),
                0,
                listOf(remote("x", "Otra Cosa", "Otro"))
            )
        )
    }

    @Test
    fun matchSearchesMapeaYJuntaSinCoincidencia() {
        val locals = listOf(local("Uno", "A"), local("Nada", "B"), local("Dos", "C"))
        val searches = listOf(
            listOf(remote("1", "Uno", "A")),
            emptyList(),
            listOf(remote("2", "Dos", "C"))
        )

        val mapping = PlaylistTransferProtocol.matchSearches(locals, searches)

        assertEquals(listOf("1", "2"), mapping.matchedTrackIds)
        assertEquals(listOf("Nada"), mapping.unmatched.map { it.title })
    }

    @Test
    fun chunkDivideEnLotesDelTamanoPedido() {
        assertTrue(PlaylistTransferProtocol.chunk(emptyList(), 50).isEmpty())
        val chunks = PlaylistTransferProtocol.chunk((1..120).map { "t$it" }, 50)
        assertEquals(listOf(50, 50, 20), chunks.map { it.size })
        try {
            PlaylistTransferProtocol.chunk(listOf("a"), 0)
            fail("Tamaño 0 debe fallar")
        } catch (expected: IllegalArgumentException) {
            // ok
        }
    }

    @Test
    fun planCreateSinCoincidenciasEsNoOp() {
        val mapping = ConnectorTrackMapping(emptyList(), listOf(local("A", "B")))
        val plan = PlaylistTransferProtocol.planCreate(ConnectorKind.DEEZER, "Mi Lista", mapping)

        assertTrue(plan.isNoOp)
        assertFalse(plan.hasWrites)
        assertEquals(TransferMode.CREATE_NEW, plan.mode)
        assertTrue(plan.summary().contains("Coincidencias: 0"))
        assertTrue(plan.summary().contains("Sin coincidencia: 1"))
        assertTrue(plan.summary().contains("Sin cambios"))
    }

    @Test
    fun planCreateArmaOperacionYDescartaIdsDuplicados() {
        val mapping = ConnectorTrackMapping(
            matches = listOf(
                ConnectorTrackMatch(0, local("A", "B"), remote("1", "A", "B"), 1f),
                ConnectorTrackMatch(1, local("A2", "B"), remote("1", "A", "B"), 1f)
            ),
            unmatched = emptyList()
        )

        val plan = PlaylistTransferProtocol.planCreate(
            kind = ConnectorKind.TIDAL,
            name = "  Mi Lista  ",
            mapping = mapping,
            description = "d".repeat(400),
            public = true
        )

        assertEquals("Mi Lista", plan.targetName)
        val operation = plan.operations.single() as ConnectorOperation.CreatePlaylist
        assertEquals(listOf("1"), operation.trackIds)
        assertEquals(300, operation.descriptionText.length)
        assertTrue(operation.public)
    }

    @Test
    fun planUpdateSinCambiosOConDeseadoVacioEsNoOp() {
        val playlist = ConnectorPlaylistRef("p1", "Mi Lista")
        val mapping = ConnectorTrackMapping(
            matches = listOf(
                ConnectorTrackMatch(0, local("A", "B"), remote("1", "A", "B"), 1f),
                ConnectorTrackMatch(1, local("C", "D"), remote("2", "C", "D"), 1f)
            ),
            unmatched = emptyList()
        )
        val existing = listOf(RemotePlaylistItem("i1", "1"), RemotePlaylistItem("i2", "2"))

        val same = PlaylistTransferProtocol.planUpdate(ConnectorKind.DEEZER, playlist, mapping, existing)
        assertTrue(same.isNoOp)
        assertEquals("p1", same.existingPlaylistId)

        val changed = PlaylistTransferProtocol.planUpdate(
            ConnectorKind.DEEZER,
            playlist,
            mapping,
            existing.take(1)
        )
        val operation = changed.operations.single() as ConnectorOperation.UpdatePlaylist
        assertEquals("p1", operation.playlistId)
        assertEquals(1, operation.itemsToRemove.size)
        assertEquals(listOf("1", "2"), operation.trackIdsToAdd)

        val emptyDesired = PlaylistTransferProtocol.planUpdate(
            ConnectorKind.DEEZER,
            playlist,
            ConnectorTrackMapping(emptyList(), listOf(local("A", "B"))),
            existing
        )
        assertTrue(emptyDesired.isNoOp)
    }

    @Test
    fun findPlaylistByNameNormalizaYDevuelveNullSiNoHay() {
        val playlists = listOf(
            ConnectorPlaylistRef("a", "Otra"),
            ConnectorPlaylistRef("b", "Éxitos de Verano")
        )

        assertEquals("b", PlaylistTransferProtocol.findPlaylistByName(playlists, "exitos de verano")?.id)
        assertNull(PlaylistTransferProtocol.findPlaylistByName(playlists, " "))
    }
}
