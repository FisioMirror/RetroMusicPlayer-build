package code.name.monkey.retromusic.service.djia

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

class DjAssistantContextTest {

    @Before
    fun setUp() {
        DjAssistantContextStore.reset()
    }

    @Test
    fun storeComparteContextoSinPersistirlo() {
        DjAssistantContextStore.update {
            it.copy(
                surface = DjSurface.DJ_SESSION,
                pendingTags = 3,
                mood = "CALM"
            )
        }

        val snapshot = DjAssistantContextStore.snapshot()
        assertEquals(DjSurface.DJ_SESSION, snapshot.surface)
        assertEquals(3, snapshot.pendingTags)
        assertEquals("CALM", snapshot.mood)
        assertNull(snapshot.currentTrack)

        DjAssistantContextStore.reset()
        assertEquals(DjSurface.HOME, DjAssistantContextStore.snapshot().surface)
    }

    @Test
    fun cambioDeSuperficieConservaLaPistaActual() {
        val track = DjTrackContext(7L, "Pública", "Artista", false)
        DjAssistantContextStore.update {
            it.copy(surface = DjSurface.PLAYER, currentTrack = track)
        }

        DjAssistantContextStore.update { it.copy(surface = DjSurface.STATS) }

        assertEquals(DjSurface.STATS, DjAssistantContextStore.snapshot().surface)
        assertEquals(track, DjAssistantContextStore.snapshot().currentTrack)
    }

    @Test
    fun identificacionDeAudioExigeAutorizacion() {
        val context = DjAssistantContext(audioUploadAuthorized = false)
        val request = DjActionRequest(DjAction.IDENTIFY_AUDIO)

        assertEquals(DjAuthorization.DENIED, DjAssistantPolicy.authorize(request, context))
        assertEquals(
            DjAuthorization.ALLOWED,
            DjAssistantPolicy.authorize(request, context.copy(audioUploadAuthorized = true))
        )
    }

    @Test
    fun baulBloqueaRedIdentificacionYEscrituraInclusoDesbloqueado() {
        val vaultTrack = DjTrackContext(1_000_000_000_001L, "Privado", "Privado", true)
        val context = DjAssistantContext(vaultUnlocked = true, currentTrack = vaultTrack)

        assertEquals(
            DjAuthorization.DENIED,
            DjAssistantPolicy.authorize(DjActionRequest(DjAction.NETWORK_METADATA), context)
        )
        assertEquals(
            DjAuthorization.DENIED,
            DjAssistantPolicy.authorize(DjActionRequest(DjAction.IDENTIFY_AUDIO), context)
        )
        assertEquals(
            DjAuthorization.DENIED,
            DjAssistantPolicy.authorize(DjActionRequest(DjAction.WRITE_TAGS), context)
        )
        assertEquals(
            DjAuthorization.DENIED,
            DjAssistantPolicy.authorize(DjActionRequest(DjAction.NOW_PLAYING), context)
        )
    }

    @Test
    fun baulBloqueaReproduccionYEditorHastaDesbloqueo() {
        val vaultTrack = DjTrackContext(1_000_000_000_001L, "Privado", "Privado", true)
        val locked = DjAssistantContext(vaultUnlocked = false, currentTrack = vaultTrack)
        val unlocked = locked.copy(vaultUnlocked = true)

        assertEquals(
            DjAuthorization.DENIED,
            DjAssistantPolicy.authorize(DjActionRequest(DjAction.PLAYBACK), locked)
        )
        assertEquals(
            DjAuthorization.DENIED,
            DjAssistantPolicy.authorize(DjActionRequest(DjAction.TAG_EDITOR), locked)
        )
        assertEquals(
            DjAuthorization.ALLOWED,
            DjAssistantPolicy.authorize(DjActionRequest(DjAction.PLAYBACK), unlocked)
        )
        assertEquals(
            DjAuthorization.ALLOWED,
            DjAssistantPolicy.authorize(DjActionRequest(DjAction.TAG_EDITOR), unlocked)
        )
    }

    @Test
    fun abrirBaulConservaConfirmacionHastaDesbloqueo() {
        val locked = DjAssistantContext(vaultUnlocked = false)
        val unlocked = locked.copy(vaultUnlocked = true)
        val request = DjActionRequest(DjAction.OPEN_VAULT)

        assertEquals(
            DjAuthorization.CONFIRMATION_REQUIRED,
            DjAssistantPolicy.authorize(request, locked)
        )
        assertEquals(DjAuthorization.ALLOWED, DjAssistantPolicy.authorize(request, unlocked))
    }

    @Test
    fun abrirBaulConPistaPrivadaTambienRequiereConfirmacion() {
        val vaultTrack = DjTrackContext(1_000_000_000_001L, "Privado", "Privado", true)
        val request = DjActionRequest(DjAction.OPEN_VAULT, track = vaultTrack)

        assertEquals(
            DjAuthorization.CONFIRMATION_REQUIRED,
            DjAssistantPolicy.authorize(request, DjAssistantContext(vaultUnlocked = false))
        )
        assertEquals(
            DjAuthorization.ALLOWED,
            DjAssistantPolicy.authorize(request, DjAssistantContext(vaultUnlocked = true))
        )
    }

    @Test
    fun metadataOnlinePublicaRespetaAutorizacion() {
        val request = DjActionRequest(DjAction.NETWORK_METADATA)

        assertEquals(
            DjAuthorization.ALLOWED,
            DjAssistantPolicy.authorize(request, DjAssistantContext(networkMetadataAuthorized = true))
        )
        assertEquals(
            DjAuthorization.DENIED,
            DjAssistantPolicy.authorize(request, DjAssistantContext(networkMetadataAuthorized = false))
        )
    }

    @Test
    fun escrituraPublicaSiempreRequiereConfirmacion() {
        assertEquals(
            DjAuthorization.CONFIRMATION_REQUIRED,
            DjAssistantPolicy.authorize(
                DjActionRequest(DjAction.WRITE_TAGS),
                DjAssistantContext()
            )
        )
    }
}
