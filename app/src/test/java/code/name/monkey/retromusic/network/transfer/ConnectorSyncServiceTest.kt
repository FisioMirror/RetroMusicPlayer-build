/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.network.transfer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class ConnectorSyncServiceTest {

    private class FakeConnector(
        override val kind: ConnectorKind = ConnectorKind.DEEZER
    ) : RemotePlaylistConnector {
        val searches = mutableListOf<String>()
        val writes = mutableListOf<String>()
        var searchResults: (String) -> List<ConnectorRemoteTrack> = { emptyList() }
        var playlists: List<ConnectorPlaylistRef> = emptyList()
        var existing: List<RemotePlaylistItem> = emptyList()
        var createdId = "new-1"
        var searchError: Exception? = null

        override fun searchTracks(accessToken: String, query: String): List<ConnectorRemoteTrack> {
            searches += query
            searchError?.let { throw it }
            return searchResults(query)
        }

        override fun myPlaylists(accessToken: String): List<ConnectorPlaylistRef> = playlists

        override fun existingItems(accessToken: String, playlistId: String): List<RemotePlaylistItem> = existing

        override fun createPlaylist(
            accessToken: String,
            name: String,
            description: String,
            public: Boolean
        ): ConnectorPlaylistRef {
            writes += "create:$name:$public:$description"
            return ConnectorPlaylistRef(createdId, name)
        }

        override fun addTracks(accessToken: String, playlistId: String, trackIds: List<String>): Int {
            writes += "add:$playlistId:${trackIds.joinToString(",")}"
            return trackIds.size
        }

        override fun removeItems(
            accessToken: String,
            playlistId: String,
            items: List<RemotePlaylistItem>
        ): Int {
            writes += "remove:$playlistId:${items.joinToString(",") { it.itemId }}"
            return items.size
        }
    }

    private fun track(id: String, title: String, artist: String) =
        ConnectorRemoteTrack(id = id, title = title, artist = artist)

    private fun service(
        connector: FakeConnector,
        token: String? = "tok",
        shouldCancel: () -> Boolean = { false }
    ) = ConnectorSyncService(connector, { token }, shouldCancel)

    @Test
    fun buildPlanCrearBuscaPorPistaYDevuelvePlanSinEscribir() {
        val connector = FakeConnector().apply {
            searchResults = { query ->
                if (query.contains("Uno")) listOf(track("r1", "Uno", "Artista")) else emptyList()
            }
        }
        val progress = mutableListOf<Pair<Int, Int>>()

        val plan = service(connector).buildPlan(
            localTracks = listOf(
                ConnectorLocalTrack("Uno", "Artista"),
                ConnectorLocalTrack("Nada", "Nadie")
            ),
            name = "Mi Lista",
            mode = TransferMode.CREATE_NEW,
            description = "desc",
            public = true,
            progress = { done, total -> progress += done to total }
        )

        assertEquals(listOf("Uno Artista", "Nada Nadie"), connector.searches)
        assertTrue(connector.writes.isEmpty())
        assertEquals(listOf(1 to 2, 2 to 2), progress)
        assertEquals(ConnectorKind.DEEZER, plan.kind)
        assertEquals(TransferMode.CREATE_NEW, plan.mode)
        val op = plan.operations.single() as ConnectorOperation.CreatePlaylist
        assertEquals("Mi Lista", op.name)
        assertEquals(listOf("r1"), op.trackIds)
        assertEquals(1, plan.mapping.unmatched.size)
    }

    @Test
    fun buildPlanActualizarBuscaPlaylistPorNombreYLeeItems() {
        val connector = FakeConnector().apply {
            searchResults = { listOf(track("r1", "Uno", "Artista")) }
            playlists = listOf(
                ConnectorPlaylistRef("p0", "Otra"),
                ConnectorPlaylistRef("p1", "Mi Lista")
            )
            existing = listOf(RemotePlaylistItem("i0", "viejo"))
        }

        val plan = service(connector).buildPlan(
            localTracks = listOf(ConnectorLocalTrack("Uno", "Artista")),
            name = "mi lista",
            mode = TransferMode.UPDATE_EXISTING
        )

        assertEquals("p1", plan.existingPlaylistId)
        val op = plan.operations.single() as ConnectorOperation.UpdatePlaylist
        assertEquals("p1", op.playlistId)
        assertEquals(listOf("i0"), op.itemsToRemove.map { it.itemId })
        assertEquals(listOf("r1"), op.trackIdsToAdd)
        assertTrue(connector.writes.isEmpty())
    }

    @Test
    fun buildPlanActualizarSinPlaylistExistenteDegradaACrear() {
        val connector = FakeConnector().apply {
            searchResults = { listOf(track("r1", "Uno", "Artista")) }
            playlists = emptyList()
        }

        val plan = service(connector).buildPlan(
            localTracks = listOf(ConnectorLocalTrack("Uno", "Artista")),
            name = "Nueva",
            mode = TransferMode.UPDATE_EXISTING
        )

        assertEquals(TransferMode.CREATE_NEW, plan.mode)
        assertTrue(plan.operations.single() is ConnectorOperation.CreatePlaylist)
    }

    @Test
    fun buildPlanUsaExistingPlaylistIdExplicito() {
        val connector = FakeConnector().apply {
            searchResults = { listOf(track("r1", "Uno", "Artista")) }
            playlists = listOf(ConnectorPlaylistRef("p9", "Otra"))
            existing = emptyList()
        }

        val plan = service(connector).buildPlan(
            localTracks = listOf(ConnectorLocalTrack("Uno", "Artista")),
            name = "Mi Lista",
            mode = TransferMode.UPDATE_EXISTING,
            existingPlaylistId = "p9"
        )

        assertEquals("p9", plan.existingPlaylistId)
        val op = plan.operations.single() as ConnectorOperation.UpdatePlaylist
        assertEquals("p9", op.playlistId)
    }

    @Test
    fun buildPlanNoBuscaTitulosVacios() {
        val connector = FakeConnector()

        service(connector).buildPlan(
            localTracks = listOf(ConnectorLocalTrack("  ", "  ")),
            name = "Lista",
            mode = TransferMode.CREATE_NEW
        )

        assertTrue(connector.searches.isEmpty())
    }

    @Test
    fun executeDryRunNoEscribeYDevuelveElPlan() {
        val connector = FakeConnector().apply {
            searchResults = { listOf(track("r1", "Uno", "Artista")) }
        }
        val sync = service(connector)
        val plan = sync.buildPlan(
            listOf(ConnectorLocalTrack("Uno", "Artista")),
            "Mi Lista",
            TransferMode.CREATE_NEW
        )

        val outcome = sync.execute(plan, dryRun = true)

        assertTrue(outcome.dryRun)
        assertTrue(connector.writes.isEmpty())
        assertNull(outcome.createdPlaylistId)
        assertEquals(0, outcome.tracksAdded)
    }

    @Test
    fun executeCrearLlamaCreateYAddYDevuelveIdsYContadores() {
        val connector = FakeConnector().apply {
            searchResults = { listOf(track("r1", "Uno", "Artista")) }
            createdId = "creada-7"
        }
        val sync = service(connector)
        val plan = sync.buildPlan(
            listOf(ConnectorLocalTrack("Uno", "Artista")),
            "Mi Lista",
            TransferMode.CREATE_NEW,
            description = "d",
            public = false
        )

        val outcome = sync.execute(plan, dryRun = false)

        assertFalse(outcome.dryRun)
        assertEquals("creada-7", outcome.createdPlaylistId)
        assertNull(outcome.updatedPlaylistId)
        assertEquals(1, outcome.tracksAdded)
        assertEquals(0, outcome.itemsRemoved)
        assertEquals(
            listOf("create:Mi Lista:false:d", "add:creada-7:r1"),
            connector.writes
        )
    }

    @Test
    fun executeActualizarQuitaLuegoAgregaYDevuelveContadores() {
        val connector = FakeConnector().apply {
            searchResults = { listOf(track("r1", "Uno", "Artista")) }
            playlists = listOf(ConnectorPlaylistRef("p1", "Mi Lista"))
            existing = listOf(
                RemotePlaylistItem("i1", "viejo1"),
                RemotePlaylistItem("i2", "viejo2")
            )
        }
        val sync = service(connector)
        val plan = sync.buildPlan(
            listOf(ConnectorLocalTrack("Uno", "Artista")),
            "Mi Lista",
            TransferMode.UPDATE_EXISTING
        )

        val outcome = sync.execute(plan, dryRun = false)

        assertEquals("p1", outcome.updatedPlaylistId)
        assertNull(outcome.createdPlaylistId)
        assertEquals(2, outcome.itemsRemoved)
        assertEquals(1, outcome.tracksAdded)
        assertEquals(listOf("remove:p1:i1,i2", "add:p1:r1"), connector.writes)
    }

    @Test
    fun executePlanNoOpNoLlamaEscrituras() {
        val connector = FakeConnector().apply {
            searchResults = { emptyList() }
        }
        val sync = service(connector)
        val plan = sync.buildPlan(
            listOf(ConnectorLocalTrack("Sin Match", "Nadie")),
            "Mi Lista",
            TransferMode.CREATE_NEW
        )
        assertTrue(plan.isNoOp)

        val outcome = sync.execute(plan, dryRun = false)

        assertTrue(connector.writes.isEmpty())
        assertNull(outcome.createdPlaylistId)
        assertEquals(0, outcome.tracksAdded)
    }

    @Test
    fun sinTokenFallaAntesDeBuscar() {
        val connector = FakeConnector()

        try {
            service(connector, token = null).buildPlan(
                listOf(ConnectorLocalTrack("A", "B")),
                "Lista",
                TransferMode.CREATE_NEW
            )
            fail("Debió lanzar TransferAuthException")
        } catch (expected: TransferAuthException) {
            // ok
        }
        assertTrue(connector.searches.isEmpty())
    }

    @Test
    fun canceladoCortaAntesDeBuscarYEscribir() {
        val connector = FakeConnector()
        try {
            service(connector, shouldCancel = { true }).buildPlan(
                listOf(ConnectorLocalTrack("A", "B")),
                "Lista",
                TransferMode.CREATE_NEW
            )
            fail("Debió lanzar TransferCancelledException")
        } catch (expected: TransferCancelledException) {
            // ok
        }
        assertTrue(connector.searches.isEmpty())

        val connector2 = FakeConnector().apply {
            searchResults = { listOf(track("r1", "A", "B")) }
        }
        val sync = service(connector2)
        val plan = sync.buildPlan(
            listOf(ConnectorLocalTrack("A", "B")),
            "Lista",
            TransferMode.CREATE_NEW
        )
        var cancel = true
        val cancelling = ConnectorSyncService(connector2, { "tok" }, { cancel })
        try {
            cancelling.execute(plan, dryRun = false)
            fail("Debió lanzar TransferCancelledException")
        } catch (expected: TransferCancelledException) {
            // ok
        }
        assertTrue(connector2.writes.isEmpty())
    }
}
