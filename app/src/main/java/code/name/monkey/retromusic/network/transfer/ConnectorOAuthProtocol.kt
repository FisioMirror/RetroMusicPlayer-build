/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.network.transfer

import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

data class ConnectorCallback(
    val code: String? = null,
    val state: String? = null,
    val error: String? = null,
    val accessToken: String? = null,
    val expiresInSeconds: Long? = null
)

object ConnectorOAuthUtils {
    const val REDIRECT_URI = "retromusic://oauth/callback"

    private val random = SecureRandom()

    fun createVerifier(): String = randomUrlSafe()

    fun createState(): String = randomUrlSafe()

    fun createChallenge(verifier: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(verifier.toByteArray(Charsets.UTF_8))
        return Base64.getUrlEncoder().withoutPadding().encodeToString(digest)
    }

    fun isOwnRedirect(uri: URI): Boolean =
        uri.scheme == "retromusic" && uri.host == "oauth" && uri.path == "/callback"

    fun queryParameters(query: String?): Map<String, String> {
        if (query.isNullOrBlank()) return emptyMap()
        return query.split('&').mapNotNull { part ->
            if (part.isBlank()) return@mapNotNull null
            val pieces = part.split('=', limit = 2)
            decode(pieces[0]) to decode(pieces.getOrElse(1) { "" })
        }.toMap()
    }

    fun encode(value: String): String =
        URLEncoder.encode(value, Charsets.UTF_8.name()).replace("+", "%20")

    private fun decode(value: String): String = URLDecoder.decode(value, Charsets.UTF_8.name())

    private fun randomUrlSafe(): String {
        val bytes = ByteArray(32)
        random.nextBytes(bytes)
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }
}

/** OAuth 2.0 Authorization Code + PKCE de Google para YouTube Data API v3. */
object GoogleOAuthProtocol {
    const val AUTHORIZE_URL = "https://accounts.google.com/o/oauth2/v2/auth"
    const val TOKEN_URL = "https://oauth2.googleapis.com/token"
    const val DEFAULT_SCOPE = "https://www.googleapis.com/auth/youtube"
    const val REDIRECT_URI = ConnectorOAuthUtils.REDIRECT_URI

    fun authorizationUrl(
        clientId: String,
        state: String,
        challenge: String,
        scope: String = DEFAULT_SCOPE
    ): String {
        require(clientId.isNotBlank()) { "Google OAuth Client ID no configurado" }
        require(state.isNotBlank()) { "Estado OAuth vacío" }
        require(challenge.isNotBlank()) { "Challenge PKCE vacío" }
        return buildString {
            append(AUTHORIZE_URL)
            append("?response_type=code")
            append("&client_id=").append(ConnectorOAuthUtils.encode(clientId))
            append("&redirect_uri=").append(ConnectorOAuthUtils.encode(REDIRECT_URI))
            append("&scope=").append(ConnectorOAuthUtils.encode(scope))
            append("&state=").append(ConnectorOAuthUtils.encode(state))
            append("&code_challenge=").append(ConnectorOAuthUtils.encode(challenge))
            append("&code_challenge_method=S256")
            append("&access_type=offline&prompt=consent&include_granted_scopes=true")
        }
    }

    fun parseCallback(uri: URI): ConnectorCallback? {
        if (!ConnectorOAuthUtils.isOwnRedirect(uri)) return null
        val params = ConnectorOAuthUtils.queryParameters(uri.rawQuery)
        return ConnectorCallback(
            code = params["code"],
            state = params["state"],
            error = params["error"]
        )
    }
}

/** OAuth 2.0 Authorization Code + PKCE de TIDAL API v2. */
object TidalOAuthProtocol {
    const val AUTHORIZE_URL = "https://login.tidal.com/authorize"
    const val TOKEN_URL = "https://auth.tidal.com/v1/oauth2/token"
    const val DEFAULT_SCOPE = "search.read playlists.read playlists.write"
    const val REDIRECT_URI = ConnectorOAuthUtils.REDIRECT_URI

    fun authorizationUrl(
        clientId: String,
        state: String,
        challenge: String,
        scope: String = DEFAULT_SCOPE
    ): String {
        require(clientId.isNotBlank()) { "TIDAL Client ID no configurado" }
        require(state.isNotBlank()) { "Estado OAuth vacío" }
        require(challenge.isNotBlank()) { "Challenge PKCE vacío" }
        return buildString {
            append(AUTHORIZE_URL)
            append("?response_type=code")
            append("&client_id=").append(ConnectorOAuthUtils.encode(clientId))
            append("&redirect_uri=").append(ConnectorOAuthUtils.encode(REDIRECT_URI))
            append("&scope=").append(ConnectorOAuthUtils.encode(scope))
            append("&state=").append(ConnectorOAuthUtils.encode(state))
            append("&code_challenge=").append(ConnectorOAuthUtils.encode(challenge))
            append("&code_challenge_method=S256")
        }
    }

    fun parseCallback(uri: URI): ConnectorCallback? {
        if (!ConnectorOAuthUtils.isOwnRedirect(uri)) return null
        val params = ConnectorOAuthUtils.queryParameters(uri.rawQuery)
        return ConnectorCallback(
            code = params["code"],
            state = params["state"],
            error = params["error"]
        )
    }
}

/**
 * OAuth implícito oficial de Deezer para apps móviles (sin client secret en el cliente).
 * El token llega en el fragmento `#access_token=...&expires=...`; también toleramos query.
 */
object DeezerOAuthProtocol {
    const val AUTHORIZE_URL = "https://connect.deezer.com/oauth/auth.php"
    const val DEFAULT_PERMS = "basic_access,manage_library"
    const val REDIRECT_URI = ConnectorOAuthUtils.REDIRECT_URI

    fun authorizationUrl(
        appId: String,
        state: String,
        perms: String = DEFAULT_PERMS
    ): String {
        require(appId.isNotBlank()) { "Deezer App ID no configurado" }
        require(state.isNotBlank()) { "Estado OAuth vacío" }
        return buildString {
            append(AUTHORIZE_URL)
            append("?app_id=").append(ConnectorOAuthUtils.encode(appId))
            append("&redirect_uri=").append(ConnectorOAuthUtils.encode(REDIRECT_URI))
            append("&perms=").append(ConnectorOAuthUtils.encode(perms))
            append("&response_type=token")
            append("&state=").append(ConnectorOAuthUtils.encode(state))
        }
    }

    fun parseCallback(uri: URI): ConnectorCallback? {
        if (!ConnectorOAuthUtils.isOwnRedirect(uri)) return null
        val query = ConnectorOAuthUtils.queryParameters(uri.rawQuery)
        val fragment = ConnectorOAuthUtils.queryParameters(uri.rawFragment)
        val merged = query + fragment
        return ConnectorCallback(
            code = merged["code"],
            state = merged["state"],
            error = merged["error"],
            accessToken = merged["access_token"],
            expiresInSeconds = merged["expires"]?.toLongOrNull()
        )
    }
}
