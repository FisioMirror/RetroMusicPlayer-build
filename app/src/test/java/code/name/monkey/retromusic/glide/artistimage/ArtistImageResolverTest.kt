package code.name.monkey.retromusic.glide.artistimage

import code.name.monkey.retromusic.network.AudioDbService
import code.name.monkey.retromusic.network.FanartTvService
import code.name.monkey.retromusic.network.MbArtist
import code.name.monkey.retromusic.network.MbArtistSearchResponse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ArtistImageResolverTest {

    // ---------- Fanart.tv ----------

    @Test
    fun fanart_respuestaNula_devuelveNulo() {
        assertNull(selectFanartUrl(null))
    }

    @Test
    fun fanart_sinClaves_devuelveNulo() {
        val response = FanartTvService.FanartTvResponse()
        assertNull(selectFanartUrl(response))
    }

    @Test
    fun fanart_artistBackgroundPrimero() {
        val response = FanartTvService.FanartTvResponse(
            artistBackground = listOf(
                FanartTvService.FanartTvImage(url = "https://fanart.tv/bg1.jpg"),
                FanartTvService.FanartTvImage(url = "https://fanart.tv/bg2.jpg")
            ),
            hdLogo = listOf(FanartTvService.FanartTvImage(url = "https://fanart.tv/logo.png"))
        )
        assertEquals("https://fanart.tv/bg1.jpg", selectFanartUrl(response))
    }

    @Test
    fun fanart_fallbackAHdLogoCuandoNoHayBackground() {
        val response = FanartTvService.FanartTvResponse(
            hdMusicLogo = listOf(FanartTvService.FanartTvImage(url = "https://fanart.tv/hdmusic.png"))
        )
        assertEquals("https://fanart.tv/hdmusic.png", selectFanartUrl(response))
    }

    @Test
    fun fanart_ignoraUrlsVaciasYNulas() {
        val response = FanartTvService.FanartTvResponse(
            artistBackground = listOf(
                FanartTvService.FanartTvImage(url = null),
                FanartTvService.FanartTvImage(url = ""),
                FanartTvService.FanartTvImage(url = "   "),
                FanartTvService.FanartTvImage(url = "https://fanart.tv/valido.jpg")
            )
        )
        assertEquals("https://fanart.tv/valido.jpg", selectFanartUrl(response))
    }

    // ---------- TheAudioDB ----------

    @Test
    fun audiodb_todasNulas_devuelveNulo() {
        assertNull(selectAudioDbUrl(null, null, null))
    }

    @Test
    fun audiodb_prioridadBackgroundsAntesThumbsAntesCutouts() {
        val backgrounds = AudioDbService.AudioDbImageResponse(
            backgrounds = listOf(AudioDbService.AudioDbImageItem(url = "https://audiodb.bg/fondo.jpg"))
        )
        val thumbs = AudioDbService.AudioDbImageResponse(
            thumbs = listOf(AudioDbService.AudioDbImageItem(url = "https://audiodb.thumb/thumb.jpg"))
        )
        val cutouts = AudioDbService.AudioDbImageResponse(
            cutouts = listOf(AudioDbService.AudioDbImageItem(url = "https://audiodb.cutout/cut.jpg"))
        )
        assertEquals(
            "https://audiodb.bg/fondo.jpg",
            selectAudioDbUrl(backgrounds, thumbs, cutouts)
        )
    }

    @Test
    fun audiodb_fallbackAThumbsCuandoNoHayBackgrounds() {
        val thumbs = AudioDbService.AudioDbImageResponse(
            thumbs = listOf(AudioDbService.AudioDbImageItem(url = "https://audiodb.thumb/thumb.jpg"))
        )
        assertEquals(
            "https://audiodb.thumb/thumb.jpg",
            selectAudioDbUrl(null, thumbs, null)
        )
    }

    @Test
    fun audiodb_urlsVaciasSonIgnoradas() {
        val backgrounds = AudioDbService.AudioDbImageResponse(
            backgrounds = listOf(
                AudioDbService.AudioDbImageItem(url = ""),
                AudioDbService.AudioDbImageItem(url = null)
            )
        )
        val thumbs = AudioDbService.AudioDbImageResponse(
            thumbs = listOf(AudioDbService.AudioDbImageItem(url = "https://audiodb.thumb/ok.jpg"))
        )
        assertEquals("https://audiodb.thumb/ok.jpg", selectAudioDbUrl(backgrounds, thumbs, null))
    }

    // ---------- MusicBrainz MBID ----------

    @Test
    fun musicbrainz_respuestaNula_devuelveNulo() {
        assertNull(selectMusicBrainzMbid(null))
    }

    @Test
    fun musicbrainz_primerArtistaConId() {
        val response = MbArtistSearchResponse(
            artists = listOf(
                MbArtist(id = null, name = "Sin id"),
                MbArtist(id = "0383dadf-2a4e-4d10-a46a-e9e041da8eb3", name = "Queen"),
                MbArtist(id = "otro-mbid", name = "Otro")
            )
        )
        assertEquals(
            "0383dadf-2a4e-4d10-a46a-e9e041da8eb3",
            selectMusicBrainzMbid(response)
        )
    }

    // ---------- TheAudioDB idArtist ----------

    @Test
    fun audiodbIdArtist_sinMbid_devuelvePrimero() {
        val search = AudioDbService.AudioDbSearchResponse(
            artists = listOf(
                AudioDbService.AudioDbArtist(idArtist = "111238", strArtist = "Queen"),
                AudioDbService.AudioDbArtist(idArtist = "999999", strArtist = "Queen copy")
            )
        )
        assertEquals("111238", selectAudioDbIdArtist(search, null))
    }

    @Test
    fun audiodbIdArtist_conMbid_prefiereCoincidencia() {
        val search = AudioDbService.AudioDbSearchResponse(
            artists = listOf(
                AudioDbService.AudioDbArtist(idArtist = "111238", strMusicBrainzID = "otro"),
                AudioDbService.AudioDbArtist(idArtist = "555666", strMusicBrainzID = "0383dadf-2a4e-4d10-a46a-e9e041da8eb3")
            )
        )
        assertEquals(
            "555666",
            selectAudioDbIdArtist(search, "0383dadf-2a4e-4d10-a46a-e9e041da8eb3")
        )
    }

    @Test
    fun audiodbIdArtist_respuestaVacia_devuelveNulo() {
        assertNull(selectAudioDbIdArtist(null, "cualquier-mbid"))
        assertNull(selectAudioDbIdArtist(AudioDbService.AudioDbSearchResponse(), "mbid"))
    }

    @Test
    fun logoDeFanartPrefiereHdLogoYLuegoHdMusicLogo() {
        val soloMusic = FanartTvService.FanartTvResponse(
            hdMusicLogo = listOf(FanartTvService.FanartTvImage("https://fanart.tv/music.png"))
        )
        assertEquals("https://fanart.tv/music.png", selectFanartLogo(soloMusic))
        val ambos = FanartTvService.FanartTvResponse(
            hdLogo = listOf(FanartTvService.FanartTvImage(" ")),
            hdMusicLogo = listOf(FanartTvService.FanartTvImage("https://fanart.tv/hdmusic.png"))
        )
        assertEquals("https://fanart.tv/hdmusic.png", selectFanartLogo(ambos))
    }

    @Test
    fun logoDeAudioDbPrefiereElArtistaConMbid() {
        val response = AudioDbService.AudioDbSearchResponse(
            listOf(
                AudioDbService.AudioDbArtist(idArtist = "1", strArtistLogo = "https://adb/otro.png"),
                AudioDbService.AudioDbArtist(
                    idArtist = "2",
                    strArtistLogo = "https://adb/logo.png",
                    strMusicBrainzID = "mbid-2"
                )
            )
        )
        assertEquals("https://adb/logo.png", selectAudioDbLogo(response, "mbid-2"))
        assertNull(selectAudioDbLogo(null, "mbid-2"))
    }
}
