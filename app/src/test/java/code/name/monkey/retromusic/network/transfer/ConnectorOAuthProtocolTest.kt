/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.network.transfer

import java.net.URI
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ConnectorOAuthProtocolTest {

    @Test
    fun pkceChallengeSigueElVectorRfc7636() {
        val verifier = "dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"

        assertEquals(
            "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM",
            ConnectorOAuthUtils.createChallenge(verifier)
        )
    }

    @Test
    fun verifierYStateSonAleatoriosYNoVacios() {
        val v1 = ConnectorOAuthUtils.createVerifier()
        val v2 = ConnectorOAuthUtils.createVerifier()
        val s1 = ConnectorOAuthUtils.createState()
        val s2 = ConnectorOAuthUtils.createState()

        assertTrue(v1.length >= 43)
        assertTrue(s1.length >= 43)
        assertTrue(v1 != v2)
        assertTrue(s1 != s2)
    }

    @Test
    fun googleArmaUrlOAuthConPkceYRedirectPropio() {
        val url = GoogleOAuthProtocol.authorizationUrl(
            clientId = "google-client",
            state = "st",
            challenge = "ch"
        )

        assertTrue(url.startsWith(GoogleOAuthProtocol.AUTHORIZE_URL + "?"))
        assertTrue(url.contains("response_type=code"))
        assertTrue(url.contains("client_id=google-client"))
        assertTrue(url.contains("redirect_uri=retromusic%3A%2F%2Foauth%2Fcallback"))
        assertTrue(url.contains("scope=https%3A%2F%2Fwww.googleapis.com%2Fauth%2Fyoutube"))
        assertTrue(url.contains("state=st"))
        assertTrue(url.contains("code_challenge=ch"))
        assertTrue(url.contains("code_challenge_method=S256"))
        assertTrue(url.contains("access_type=offline"))
        assertTrue(url.contains("prompt=consent"))
    }

    @Test
    fun googleRechazaCredencialesVacios() {
        try {
            GoogleOAuthProtocol.authorizationUrl("", "st", "ch")
            throw AssertionError("Debió fallar sin client id")
        } catch (expected: IllegalArgumentException) {
            // ok
        }
    }

    @Test
    fun googleParseaCallbackYRechazaOtraUri() {
        val callback = GoogleOAuthProtocol.parseCallback(
            URI("retromusic://oauth/callback?code=abc&state=st")
        )
        assertEquals("abc", callback?.code)
        assertEquals("st", callback?.state)
        assertNull(callback?.error)

        val error = GoogleOAuthProtocol.parseCallback(
            URI("retromusic://oauth/callback?error=access_denied&state=st")
        )
        assertEquals("access_denied", error?.error)

        assertNull(GoogleOAuthProtocol.parseCallback(URI("https://evil.example/callback?code=x")))
        assertNull(GoogleOAuthProtocol.parseCallback(URI("retromusic://other/callback?code=x")))
    }

    @Test
    fun tidalArmaUrlConScopesDeLecturaYEcritura() {
        val url = TidalOAuthProtocol.authorizationUrl("tidal-client", "st", "ch")

        assertTrue(url.startsWith(TidalOAuthProtocol.AUTHORIZE_URL + "?"))
        assertTrue(url.contains("client_id=tidal-client"))
        assertTrue(url.contains("redirect_uri=retromusic%3A%2F%2Foauth%2Fcallback"))
        assertTrue(url.contains("search.read%20playlists.read%20playlists.write"))
        assertTrue(url.contains("state=st"))
        assertTrue(url.contains("code_challenge=ch"))
        assertTrue(url.contains("code_challenge_method=S256"))
    }

    @Test
    fun tidalParseaCallback() {
        val callback = TidalOAuthProtocol.parseCallback(
            URI("retromusic://oauth/callback?code=code123&state=state123")
        )

        assertEquals("code123", callback?.code)
        assertEquals("state123", callback?.state)
    }

    @Test
    fun deezerUsaFlujoImplicitoYParseaTokenDelFragmento() {
        val url = DeezerOAuthProtocol.authorizationUrl("app-1", "st")

        assertTrue(url.startsWith(DeezerOAuthProtocol.AUTHORIZE_URL + "?"))
        assertTrue(url.contains("app_id=app-1"))
        assertTrue(url.contains("redirect_uri=retromusic%3A%2F%2Foauth%2Fcallback"))
        assertTrue(url.contains("perms=basic_access%2Cmanage_library"))
        assertTrue(url.contains("response_type=token"))
        assertTrue(url.contains("state=st"))

        val callback = DeezerOAuthProtocol.parseCallback(
            URI("retromusic://oauth/callback#access_token=tok123&expires=3600&state=st")
        )
        assertEquals("tok123", callback?.accessToken)
        assertEquals(3600L, callback?.expiresInSeconds)
        assertEquals("st", callback?.state)

        val queryToken = DeezerOAuthProtocol.parseCallback(
            URI("retromusic://oauth/callback?access_token=tok456&state=st2")
        )
        assertEquals("tok456", queryToken?.accessToken)
        assertNull(queryToken?.expiresInSeconds)
    }

    @Test
    fun deezerParseaErrorYRechazaUriAjena() {
        val error = DeezerOAuthProtocol.parseCallback(
            URI("retromusic://oauth/callback#error=access_denied&state=st")
        )
        assertEquals("access_denied", error?.error)
        assertNull(DeezerOAuthProtocol.parseCallback(URI("retromusic://oauth/other#access_token=x")))
    }
}
