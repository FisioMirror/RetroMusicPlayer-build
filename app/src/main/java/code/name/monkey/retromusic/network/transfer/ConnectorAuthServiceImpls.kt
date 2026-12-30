/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.network.transfer

import android.content.Context
import android.net.Uri
import code.name.monkey.retromusic.BuildConfig
import code.name.monkey.retromusic.network.HttpClientProvider
import code.name.monkey.retromusic.network.withNetworkPolicy
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URI

/** Error de autenticación de los conectores externos (mensajes sin tokens). */
class ConnectorAuthException(message: String) : Exception(message)

data class ConnectorAccount(
    val id: String,
    val displayName: String? = null
)

/** Contrato común de los servicios OAuth oficiales de YouTube Music, Deezer y TIDAL. */
interface ConnectorAuthService {
    val kind: ConnectorKind
    val isConfigured: Boolean
    val isConnected: Boolean

    /** Texto corto de estado para el selector de servicios ("Conectado", "Sin conectar"...). */
    fun statusLabel(): String

    /** Guarda el estado PKCE y devuelve la URL de autorización oficial. */
    fun createAuthorizationUrl(): String

    fun pendingState(): String?

    /** Valida state, canjea el código/token y persiste los tokens cifrados. */
    fun handleCallback(uri: Uri): ConnectorAccount

    /** Devuelve un access token vigente (refrescándolo si hay refresh_token) o null. */
    fun validAccessToken(): String?

    fun logout()
}

internal fun defaultOAuthClient(): OkHttpClient =
    HttpClientProvider.forTimeouts(connectTimeoutSec = 15, readTimeoutSec = 30, writeTimeoutSec = 30)
        .newBuilder()
        .withNetworkPolicy()
        .build()

/**
 * Motor OAuth 2.0 Authorization Code + PKCE reutilizable por Google y TIDAL.
 * El canje del código y el refresh ocurren contra el endpoint oficial de tokens.
 */
class PkceConnectorEngine(
    private val store: ConnectorTokenStore,
    private val clientId: String,
    private val tokenUrl: String,
    private val serviceName: String,
    private val buildAuthorizationUrl: (clientId: String, state: String, challenge: String) -> String,
    private val parseCallback: (URI) -> ConnectorCallback?,
    private val client: OkHttpClient = defaultOAuthClient(),
    private val nowEpochSeconds: () -> Long = { System.currentTimeMillis() / 1000L }
) {
    val isConfigured: Boolean get() = clientId.isNotBlank()

    val isConnected: Boolean
        get() = runCatching { store.readTokens() != null }.getOrDefault(false)

    fun createAuthorizationUrl(): String {
        if (!isConfigured) throw ConnectorAuthException("$serviceName no tiene Client ID configurado")
        val pending = ConnectorPendingAuth(
            verifier = ConnectorOAuthUtils.createVerifier(),
            state = ConnectorOAuthUtils.createState()
        )
        store.savePending(pending)
        return buildAuthorizationUrl(
            clientId,
            pending.state,
            ConnectorOAuthUtils.createChallenge(pending.verifier)
        )
    }

    fun pendingState(): String? = runCatching { store.readPending()?.state }.getOrNull()

    fun handleCallback(uri: Uri): ConnectorAccount {
        val callback = parseCallback(URI.create(uri.toString()))
            ?: throw ConnectorAuthException("Callback OAuth inválido")
        val pending = store.readPending()
            ?: throw ConnectorAuthException("No hay una autorización pendiente de $serviceName")
        if (callback.state != pending.state) {
            throw ConnectorAuthException("El estado OAuth de $serviceName no coincide")
        }
        store.clearPending()
        callback.error?.let { throw ConnectorAuthException("$serviceName rechazó la autorización: $it") }
        val code = callback.code?.takeIf { it.isNotBlank() }
            ?: throw ConnectorAuthException("El callback de $serviceName no incluyó code")
        val tokens = exchangeCode(code, pending.verifier)
        store.saveTokens(tokens)
        return ConnectorAccount(id = serviceName.lowercase(), displayName = null)
    }

    fun validAccessToken(): String? {
        val tokens = store.readTokens() ?: return null
        val now = nowEpochSeconds()
        if (tokens.expiresAtEpochSeconds == 0L || tokens.expiresAtEpochSeconds > now + 60L) {
            return tokens.accessToken
        }
        val refreshToken = tokens.refreshToken ?: return null
        return try {
            val refreshed = refreshTokens(refreshToken)
            store.saveTokens(refreshed)
            refreshed.accessToken
        } catch (_: Exception) {
            null
        }
    }

    fun logout() = store.clear()

    private fun exchangeCode(code: String, verifier: String): ConnectorTokens {
        val body = FormBody.Builder()
            .add("client_id", clientId)
            .add("grant_type", "authorization_code")
            .add("code", code)
            .add("redirect_uri", ConnectorOAuthUtils.REDIRECT_URI)
            .add("code_verifier", verifier)
            .build()
        return parseTokens(
            execute(Request.Builder().url(tokenUrl).post(body).build()),
            previousRefreshToken = null
        )
    }

    private fun refreshTokens(refreshToken: String): ConnectorTokens {
        val body = FormBody.Builder()
            .add("client_id", clientId)
            .add("grant_type", "refresh_token")
            .add("refresh_token", refreshToken)
            .build()
        return parseTokens(
            execute(Request.Builder().url(tokenUrl).post(body).build()),
            previousRefreshToken = refreshToken
        )
    }

    private fun parseTokens(body: String, previousRefreshToken: String?): ConnectorTokens {
        val json = try {
            JSONObject(body)
        } catch (_: Exception) {
            throw ConnectorAuthException("$serviceName devolvió una respuesta de tokens inválida")
        }
        val accessToken = json.optString("access_token").takeIf { it.isNotBlank() }
            ?: throw ConnectorAuthException("$serviceName no devolvió access_token")
        val refreshToken = json.optString("refresh_token").takeIf { it.isNotBlank() }
            ?: previousRefreshToken
        val expiresIn = json.optLong("expires_in", 3600L).coerceAtLeast(0L)
        val expiresAt = if (expiresIn > 0L) nowEpochSeconds() + expiresIn else 0L
        return ConnectorTokens(
            accessToken = accessToken,
            refreshToken = refreshToken,
            expiresAtEpochSeconds = expiresAt,
            scope = json.optString("scope").takeIf { it.isNotBlank() }
        )
    }

    private fun execute(request: Request): String {
        val response = client.newCall(request).execute()
        response.use {
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                val detail = runCatching {
                    JSONObject(body).optString("error_description").takeIf(String::isNotBlank)
                        ?: JSONObject(body).optString("error").takeIf(String::isNotBlank)
                }.getOrNull()
                throw ConnectorAuthException(
                    buildString {
                        append("$serviceName respondió HTTP ${response.code} al pedir tokens")
                        if (!detail.isNullOrBlank()) append(" · ").append(detail.take(160))
                    }
                )
            }
            return body
        }
    }
}

/** YouTube Data API v3 (OAuth de Google con PKCE; scope `youtube`). */
class GoogleOAuthService(
    context: Context,
    private val clientId: String = BuildConfig.GOOGLE_OAUTH_CLIENT_ID_DEFAULT.trim(),
    client: OkHttpClient = defaultOAuthClient()
) : ConnectorAuthService {
    override val kind: ConnectorKind = ConnectorKind.YOUTUBE_MUSIC

    private val engine = PkceConnectorEngine(
        store = ConnectorTokenStore(context.applicationContext, "youtube"),
        clientId = clientId,
        tokenUrl = GoogleOAuthProtocol.TOKEN_URL,
        serviceName = "Google",
        buildAuthorizationUrl = { id, state, challenge ->
            GoogleOAuthProtocol.authorizationUrl(id, state, challenge)
        },
        parseCallback = GoogleOAuthProtocol::parseCallback,
        client = client
    )

    override val isConfigured: Boolean get() = engine.isConfigured
    override val isConnected: Boolean get() = engine.isConnected

    override fun statusLabel(): String = when {
        !isConfigured -> "Sin configurar"
        isConnected -> "Conectado"
        else -> "Sin conectar"
    }

    override fun createAuthorizationUrl(): String = engine.createAuthorizationUrl()
    override fun pendingState(): String? = engine.pendingState()
    override fun handleCallback(uri: Uri): ConnectorAccount = engine.handleCallback(uri)
    override fun validAccessToken(): String? = engine.validAccessToken()
    override fun logout() = engine.logout()
}

/** TIDAL API v2 (OAuth con PKCE; scopes de búsqueda y playlists). */
class TidalOAuthService(
    context: Context,
    private val clientId: String = BuildConfig.TIDAL_CLIENT_ID_DEFAULT.trim(),
    client: OkHttpClient = defaultOAuthClient()
) : ConnectorAuthService {
    override val kind: ConnectorKind = ConnectorKind.TIDAL

    private val engine = PkceConnectorEngine(
        store = ConnectorTokenStore(context.applicationContext, "tidal"),
        clientId = clientId,
        tokenUrl = TidalOAuthProtocol.TOKEN_URL,
        serviceName = "TIDAL",
        buildAuthorizationUrl = { id, state, challenge ->
            TidalOAuthProtocol.authorizationUrl(id, state, challenge)
        },
        parseCallback = TidalOAuthProtocol::parseCallback,
        client = client
    )

    override val isConfigured: Boolean get() = engine.isConfigured
    override val isConnected: Boolean get() = engine.isConnected

    override fun statusLabel(): String = when {
        !isConfigured -> "Sin configurar"
        isConnected -> "Conectado"
        else -> "Sin conectar"
    }

    override fun createAuthorizationUrl(): String = engine.createAuthorizationUrl()
    override fun pendingState(): String? = engine.pendingState()
    override fun handleCallback(uri: Uri): ConnectorAccount = engine.handleCallback(uri)
    override fun validAccessToken(): String? = engine.validAccessToken()
    override fun logout() = engine.logout()
}

/**
 * Deezer OAuth implícito oficial para móviles: el access token llega en el fragmento del
 * callback, sin refresh token. `expires <= 0` significa token sin vencimiento informado.
 */
class DeezerOAuthService(
    context: Context,
    private val appId: String = BuildConfig.DEEZER_APP_ID_DEFAULT.trim()
) : ConnectorAuthService {
    override val kind: ConnectorKind = ConnectorKind.DEEZER

    private val store = ConnectorTokenStore(context.applicationContext, "deezer")

    override val isConfigured: Boolean get() = appId.isNotBlank()

    override val isConnected: Boolean
        get() = runCatching { store.readTokens() != null }.getOrDefault(false)

    override fun statusLabel(): String = when {
        !isConfigured -> "Sin configurar"
        isConnected -> "Conectado"
        else -> "Sin conectar"
    }

    override fun createAuthorizationUrl(): String {
        if (!isConfigured) throw ConnectorAuthException("Deezer no tiene App ID configurado")
        val pending = ConnectorPendingAuth(
            verifier = ConnectorOAuthUtils.createVerifier(),
            state = ConnectorOAuthUtils.createState()
        )
        store.savePending(pending)
        return DeezerOAuthProtocol.authorizationUrl(appId, pending.state)
    }

    override fun pendingState(): String? = runCatching { store.readPending()?.state }.getOrNull()

    override fun handleCallback(uri: Uri): ConnectorAccount {
        val callback = DeezerOAuthProtocol.parseCallback(URI.create(uri.toString()))
            ?: throw ConnectorAuthException("Callback OAuth inválido")
        val pending = store.readPending()
            ?: throw ConnectorAuthException("No hay una autorización pendiente de Deezer")
        if (callback.state != pending.state) {
            throw ConnectorAuthException("El estado OAuth de Deezer no coincide")
        }
        store.clearPending()
        callback.error?.let { throw ConnectorAuthException("Deezer rechazó la autorización: $it") }
        val accessToken = callback.accessToken?.takeIf { it.isNotBlank() }
            ?: throw ConnectorAuthException("El callback de Deezer no incluyó access_token")
        val expiresIn = callback.expiresInSeconds ?: 0L
        val expiresAt = if (expiresIn > 0L) {
            System.currentTimeMillis() / 1000L + expiresIn
        } else {
            0L
        }
        store.saveTokens(
            ConnectorTokens(
                accessToken = accessToken,
                refreshToken = null,
                expiresAtEpochSeconds = expiresAt,
                scope = DeezerOAuthProtocol.DEFAULT_PERMS
            )
        )
        return ConnectorAccount(id = "deezer", displayName = null)
    }

    override fun validAccessToken(): String? {
        val tokens = store.readTokens() ?: return null
        if (tokens.expiresAtEpochSeconds == 0L) return tokens.accessToken
        val now = System.currentTimeMillis() / 1000L
        return tokens.accessToken.takeIf { tokens.expiresAtEpochSeconds > now + 60L }
    }

    override fun logout() = store.clear()
}
