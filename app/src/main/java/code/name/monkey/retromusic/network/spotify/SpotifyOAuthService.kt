package code.name.monkey.retromusic.network.spotify

import android.content.Context
import android.net.Uri
import code.name.monkey.retromusic.BuildConfig
import code.name.monkey.retromusic.network.HttpClientProvider
import code.name.monkey.retromusic.network.withNetworkPolicy
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.IOException
import java.net.URI

class SpotifyOAuthException(
    message: String,
    val httpCode: Int? = null,
    cause: Throwable? = null
) : Exception(message, cause)

class SpotifyOAuthService(context: Context) {
    private val store = SpotifyTokenStore(context)
    private val clientId = BuildConfig.SPOTIFY_CLIENT_ID_DEFAULT.trim()
    private val client: OkHttpClient by lazy {
        HttpClientProvider.forTimeouts(connectTimeoutSec = 15, readTimeoutSec = 30, writeTimeoutSec = 30)
            .newBuilder()
            .withNetworkPolicy()
            .build()
    }

    val isConfigured: Boolean
        get() = clientId.isNotBlank()

    val isConnected: Boolean
        get() = runCatching { store.readTokens() != null }.getOrDefault(false)

    fun createAuthorizationUrl(): String {
        if (!isConfigured) throw SpotifyOAuthException("Spotify Client ID is not configured")
        val pending = SpotifyPendingAuthorization(
            verifier = SpotifyOAuthProtocol.createVerifier(),
            state = SpotifyOAuthProtocol.createState()
        )
        store.savePending(pending)
        return SpotifyOAuthProtocol.authorizationUrl(
            clientId = clientId,
            state = pending.state,
            challenge = SpotifyOAuthProtocol.createChallenge(pending.verifier)
        )
    }

    fun handleCallback(uri: Uri): SpotifyAccount {
        val callback = SpotifyOAuthProtocol.parseCallback(URI.create(uri.toString()))
            ?: throw SpotifyOAuthException("Invalid Spotify callback")
        val pending = store.readPending()
            ?: throw SpotifyOAuthException("Spotify authorization is no longer pending")
        if (callback.state != pending.state) {
            throw SpotifyOAuthException("Spotify authorization state does not match")
        }
        store.clearPending()
        callback.error?.let { throw SpotifyOAuthException("Spotify authorization failed: $it") }
        val code = callback.code?.takeIf { it.isNotBlank() }
            ?: throw SpotifyOAuthException("Spotify callback did not include a code")
        val tokens = exchangeCode(code, pending.verifier)
        store.saveTokens(tokens)
        return fetchAccount(tokens.accessToken)
    }

    fun pendingState(): String? = runCatching { store.readPending()?.state }.getOrNull()

    fun logout() = store.clear()

    fun validAccessToken(): String? {
        val tokens = store.readTokens() ?: return null
        val now = System.currentTimeMillis() / 1000L
        if (tokens.expiresAtEpochSeconds > now + 60L) return tokens.accessToken
        val refreshToken = tokens.refreshToken ?: return null
        val refreshed = refreshTokens(refreshToken)
        store.saveTokens(refreshed)
        return refreshed.accessToken
    }

    fun account(): SpotifyAccount? {
        val accessToken = validAccessToken() ?: return null
        return fetchAccount(accessToken)
    }

    private fun exchangeCode(code: String, verifier: String): SpotifyTokens {
        val body = FormBody.Builder()
            .add("client_id", clientId)
            .add("grant_type", "authorization_code")
            .add("code", code)
            .add("redirect_uri", SpotifyOAuthProtocol.REDIRECT_URI)
            .add("code_verifier", verifier)
            .build()
        return parseTokens(execute(Request.Builder().url(SpotifyOAuthProtocol.TOKEN_URL).post(body).build()), null)
    }

    private fun refreshTokens(refreshToken: String): SpotifyTokens {
        val body = FormBody.Builder()
            .add("client_id", clientId)
            .add("grant_type", "refresh_token")
            .add("refresh_token", refreshToken)
            .build()
        return parseTokens(execute(Request.Builder().url(SpotifyOAuthProtocol.TOKEN_URL).post(body).build()), refreshToken)
    }

    private fun parseTokens(body: String, previousRefreshToken: String?): SpotifyTokens {
        val json = try {
            JSONObject(body)
        } catch (_: Exception) {
            throw SpotifyOAuthException("Spotify devolvió una respuesta de tokens inválida")
        }
        val accessToken = json.optString("access_token").takeIf { it.isNotBlank() }
            ?: throw SpotifyOAuthException("Spotify token response did not include an access token")
        val refreshToken = json.optString("refresh_token").takeIf { it.isNotBlank() } ?: previousRefreshToken
        val expiresIn = json.optLong("expires_in", 3600L).coerceAtLeast(0L)
        return SpotifyTokens(
            accessToken = accessToken,
            refreshToken = refreshToken,
            expiresAtEpochSeconds = System.currentTimeMillis() / 1000L + expiresIn,
            scope = json.optString("scope").takeIf { it.isNotBlank() }
        )
    }

    private fun fetchAccount(accessToken: String): SpotifyAccount {
        val request = Request.Builder()
            .url(SpotifyOAuthProtocol.PROFILE_URL)
            .header("Authorization", "Bearer $accessToken")
            .header("Accept", "application/json")
            .build()
        val json = try {
            JSONObject(execute(request))
        } catch (e: SpotifyOAuthException) {
            throw e
        } catch (_: Exception) {
            throw SpotifyOAuthException("Spotify devolvió un perfil inválido")
        }
        val id = json.optString("id").takeIf { it.isNotBlank() }
            ?: throw SpotifyOAuthException("Spotify profile did not include an id")
        val displayName = json.optString("display_name").takeIf { it.isNotBlank() && it != "null" }
        return SpotifyAccount(id = id, displayName = displayName)
    }

    private fun execute(request: Request): String {
        try {
            val response = client.newCall(request).execute()
            response.use {
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    val detail = providerErrorDetail(body)
                    throw SpotifyOAuthException(
                        buildString {
                            append("Spotify devolvió HTTP ${response.code} ")
                            append(stageFor(request))
                            if (!detail.isNullOrBlank()) append(" · ").append(detail)
                        },
                        httpCode = response.code
                    )
                }
                return body
            }
        } catch (e: SpotifyOAuthException) {
            throw e
        } catch (e: IOException) {
            throw SpotifyOAuthException(
                "Error de red/HTTPS con Spotify (${e.javaClass.simpleName}) ${stageFor(request)}. " +
                    "Revisá la conexión, el proxy/VPN, la fecha/hora del dispositivo y TLS.",
                cause = e
            )
        }
    }

    private fun stageFor(request: Request): String = when (request.url.toString()) {
        SpotifyOAuthProtocol.TOKEN_URL -> "al canjear el código o renovar el token"
        SpotifyOAuthProtocol.PROFILE_URL -> "al leer el perfil"
        else -> "en la solicitud"
    }

    internal fun providerErrorDetail(body: String): String? {
        val json = runCatching { JSONObject(body) }.getOrNull() ?: return null
        val detail = json.optString("error_description").takeIf { it.isNotBlank() }
            ?: json.optString("error").takeIf { it.isNotBlank() }
            ?: return null
        return detail
            .replace(Regex("https?://\\S+"), "[URL oculta]")
            .replace(Regex("(?i)(access_?token|refresh_?token|client_?secret|code)=[^\\s&]+")) {
                "[credencial oculta]"
            }
            .replace(Regex("[\\r\\n\\t]+"), " ")
            .take(160)
    }
}
