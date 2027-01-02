package code.name.monkey.retromusic.network

import code.name.monkey.retromusic.util.PreferenceUtil
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Response
import java.io.IOException

class NetworkDisabledException : IOException("Network access is disabled by the user")

class NetworkPolicy(
    private val enabled: () -> Boolean
) {
    fun ensureAllowed() {
        val allowed = try {
            enabled()
        } catch (_: Exception) {
            false
        }
        if (!allowed) throw NetworkDisabledException()
    }

    companion object {
        @JvmStatic
        fun isEnabled(): Boolean = try {
            PreferenceUtil.networkMetadataEnabled
        } catch (_: Exception) {
            false
        }
    }
}

/**
 * Aplica [NetworkPolicy] a cada request. Si [logRequests] es true (interceptor de aplicación),
 * además anota host/propósito en [NetworkOutgoingLog] (N14); el interceptor de red no se loguea
 * para no contar dos veces el mismo pedido.
 */
class NetworkPolicyInterceptor(
    private val policy: NetworkPolicy = NetworkPolicy { NetworkPolicy.isEnabled() },
    private val logRequests: Boolean = true
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        try {
            policy.ensureAllowed()
        } catch (e: NetworkDisabledException) {
            // Sin red permitida, el host bloqueado sólo se registra como intento (mejor
            // esfuerzo): nunca se llama a chain.proceed() y un Chain que no exponga el
            // request no rompe el bloqueo.
            if (logRequests) {
                runCatching { NetworkOutgoingLog.recordBlocked(chain.request().url) }
            }
            throw e
        }
        val request = chain.request()
        if (logRequests) runCatching { NetworkOutgoingLog.recordAllowed(request.url) }
        return chain.proceed(request)
    }
}

fun OkHttpClient.Builder.withNetworkPolicy(): OkHttpClient.Builder {
    return addInterceptor(NetworkPolicyInterceptor(logRequests = true))
        .addNetworkInterceptor(NetworkPolicyInterceptor(logRequests = false))
}
