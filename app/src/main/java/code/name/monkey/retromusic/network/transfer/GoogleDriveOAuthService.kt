package code.name.monkey.retromusic.network.transfer

import android.content.Context
import android.net.Uri
import code.name.monkey.retromusic.BuildConfig
import okhttp3.OkHttpClient

class GoogleDriveOAuthService(
    context: Context,
    private val clientId: String = BuildConfig.DRIVE_OAUTH_CLIENT_ID_DEFAULT.trim()
        .ifBlank { BuildConfig.GOOGLE_OAUTH_CLIENT_ID_DEFAULT.trim() },
    client: OkHttpClient = defaultOAuthClient()
) {
    private val engine = PkceConnectorEngine(
        store = ConnectorTokenStore(context.applicationContext, "drive"),
        clientId = clientId,
        tokenUrl = GoogleOAuthProtocol.TOKEN_URL,
        serviceName = "Google Drive",
        buildAuthorizationUrl = { id, state, challenge ->
            GoogleOAuthProtocol.authorizationUrl(
                clientId = id,
                state = state,
                challenge = challenge,
                scope = DriveCloudProtocol.SCOPE
            )
        },
        parseCallback = GoogleOAuthProtocol::parseCallback,
        client = client
    )

    val isConfigured: Boolean get() = engine.isConfigured
    val isConnected: Boolean get() = engine.isConnected

    fun statusLabel(): String = when {
        !isConfigured -> "Sin configurar"
        isConnected -> "Conectado"
        else -> "Sin conectar"
    }

    fun createAuthorizationUrl(): String = engine.createAuthorizationUrl()
    fun pendingState(): String? = engine.pendingState()
    fun handleCallback(uri: Uri): ConnectorAccount = engine.handleCallback(uri)
    fun validAccessToken(): String? = engine.validAccessToken()
    fun logout() = engine.logout()
}
