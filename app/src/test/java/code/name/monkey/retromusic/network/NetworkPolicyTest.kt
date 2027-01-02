package code.name.monkey.retromusic.network

import okhttp3.Interceptor
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.IOException
import java.lang.reflect.Proxy

class NetworkPolicyTest {

    @Test
    fun disabledPolicyBlocksNetwork() {
        val policy = NetworkPolicy { false }

        assertThrows(NetworkDisabledException::class.java) {
            policy.ensureAllowed()
        }
    }

    @Test
    fun enabledPolicyAllowsNetwork() {
        NetworkPolicy { true }.ensureAllowed()
    }

    @Test
    fun preferenceFailureFailsClosed() {
        val policy = NetworkPolicy { throw IOException("preferences unavailable") }

        assertThrows(NetworkDisabledException::class.java) {
            policy.ensureAllowed()
        }
    }

    @Test
    fun interceptorBlocksBeforeCallingChain() {
        val chain = Proxy.newProxyInstance(
            Interceptor.Chain::class.java.classLoader,
            arrayOf(Interceptor.Chain::class.java)
        ) { _, method, _ ->
            throw AssertionError("Chain should not be called: ${method.name}")
        } as Interceptor.Chain

        assertThrows(NetworkDisabledException::class.java) {
            NetworkPolicyInterceptor(NetworkPolicy { false }).intercept(chain)
        }
    }
}
