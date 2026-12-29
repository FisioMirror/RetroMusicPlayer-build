package code.name.monkey.retromusic.network.spotify

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.URI

class SpotifyOAuthProtocolTest {
    @Test
    fun pkceChallengeMatchesRfc7636Vector() {
        val verifier = "dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"
        assertEquals(
            "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM",
            SpotifyOAuthProtocol.createChallenge(verifier)
        )
    }

    @Test
    fun authorizationUrlUsesCodePkceAndOwnRedirect() {
        val url = SpotifyOAuthProtocol.authorizationUrl(
            clientId = "client id",
            state = "state-1",
            challenge = "challenge-1"
        )
        assertTrue(url.startsWith(SpotifyOAuthProtocol.AUTHORIZE_URL + "?response_type=code"))
        assertTrue(url.contains("client_id=client%20id"))
        assertTrue(url.contains("redirect_uri=retromusic%3A%2F%2Foauth%2Fcallback"))
        assertTrue(url.contains("code_challenge_method=S256"))
        assertTrue(url.contains("state=state-1"))
    }

    @Test
    fun callbackRequiresOwnSchemeHostAndPath() {
        val callback = SpotifyOAuthProtocol.parseCallback(
            URI.create("retromusic://oauth/callback?code=abc&state=xyz")
        )
        assertEquals("abc", callback?.code)
        assertEquals("xyz", callback?.state)
        assertNull(
            SpotifyOAuthProtocol.parseCallback(URI.create("https://example.com/callback?code=abc&state=xyz"))
        )
        assertNull(
            SpotifyOAuthProtocol.parseCallback(URI.create("retromusic://other/callback?code=abc&state=xyz"))
        )
    }

    @Test
    fun callbackCanCarryOAuthError() {
        val callback = SpotifyOAuthProtocol.parseCallback(
            URI.create("retromusic://oauth/callback?error=access_denied&state=xyz")
        )
        assertEquals("access_denied", callback?.error)
        assertEquals("xyz", callback?.state)
        assertNull(callback?.code)
    }
}
