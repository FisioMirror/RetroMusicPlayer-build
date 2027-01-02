package code.name.monkey.retromusic.network.spotify

import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

data class SpotifyTokens(
    val accessToken: String,
    val refreshToken: String?,
    val expiresAtEpochSeconds: Long,
    val scope: String?
)

data class SpotifyAccount(
    val id: String,
    val displayName: String?
)

data class SpotifyPendingAuthorization(
    val verifier: String,
    val state: String
)

data class SpotifyCallback(
    val code: String?,
    val state: String?,
    val error: String?
)

object SpotifyOAuthProtocol {
    const val REDIRECT_URI = "retromusic://oauth/callback"
    const val AUTHORIZE_URL = "https://accounts.spotify.com/authorize"
    const val TOKEN_URL = "https://accounts.spotify.com/api/token"
    const val PROFILE_URL = "https://api.spotify.com/v1/me"
    /**
     * Scopes del Plan A: perfil + lectura/escritura de playlists propias y colaborativas.
     * Spotify no ofrece scopes granulares por playlist; el usuario ve y revoca estos permisos
     * en su cuenta. La app nunca descarga audio ni toca la biblioteca guardada.
     */
    const val DEFAULT_SCOPE =
        "user-read-private playlist-read-private playlist-read-collaborative playlist-modify-private playlist-modify-public"

    private val random = SecureRandom()

    fun createVerifier(): String = randomUrlSafe()

    fun createState(): String = randomUrlSafe()

    fun createChallenge(verifier: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(verifier.toByteArray(Charsets.UTF_8))
        return Base64.getUrlEncoder().withoutPadding().encodeToString(digest)
    }

    fun authorizationUrl(
        clientId: String,
        state: String,
        challenge: String,
        scope: String = DEFAULT_SCOPE
    ): String {
        require(clientId.isNotBlank()) { "Spotify Client ID is not configured" }
        require(state.isNotBlank()) { "OAuth state is empty" }
        require(challenge.isNotBlank()) { "PKCE challenge is empty" }
        return buildString {
            append(AUTHORIZE_URL)
            append("?response_type=code")
            append("&client_id=").append(encode(clientId))
            append("&redirect_uri=").append(encode(REDIRECT_URI))
            append("&state=").append(encode(state))
            append("&scope=").append(encode(scope))
            append("&code_challenge=").append(encode(challenge))
            append("&code_challenge_method=S256")
        }
    }

    fun parseCallback(uri: URI): SpotifyCallback? {
        if (uri.scheme != "retromusic" || uri.host != "oauth" || uri.path != "/callback") {
            return null
        }
        val parameters = queryParameters(uri.rawQuery)
        return SpotifyCallback(
            code = parameters["code"],
            state = parameters["state"],
            error = parameters["error"]
        )
    }

    private fun randomUrlSafe(): String {
        val bytes = ByteArray(32)
        random.nextBytes(bytes)
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }

    private fun queryParameters(query: String?): Map<String, String> {
        if (query.isNullOrBlank()) return emptyMap()
        return query.split('&').mapNotNull { part ->
            val pieces = part.split('=', limit = 2)
            val key = decode(pieces[0])
            val value = decode(pieces.getOrElse(1) { "" })
            key to value
        }.toMap()
    }

    private fun encode(value: String): String =
        URLEncoder.encode(value, Charsets.UTF_8.name()).replace("+", "%20")

    private fun decode(value: String): String = URLDecoder.decode(value, Charsets.UTF_8.name())
}
