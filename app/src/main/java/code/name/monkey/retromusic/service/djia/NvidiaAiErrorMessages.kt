package code.name.monkey.retromusic.service.djia

import org.json.JSONObject
import java.io.IOException

internal object NvidiaAiErrorMessages {
    fun httpDetail(body: String): String? {
        val json = runCatching { JSONObject(body) }.getOrNull() ?: return null
        val errorObject = json.optJSONObject("error")
        val detail = json.optString("error_description").takeIf(String::isNotBlank)
            ?: errorObject?.optString("message")?.takeIf(String::isNotBlank)
            ?: json.optString("error").takeIf { it.isNotBlank() && it != "null" }
            ?: errorObject?.optString("code")?.takeIf(String::isNotBlank)
            ?: return null
        return sanitize(detail)
    }

    fun networkMessage(error: IOException): String =
        "No se pudo conectar con NVIDIA AI (${error.javaClass.simpleName}). " +
            "Revisá la conexión, el proxy/VPN, la fecha/hora del dispositivo y TLS."

    private fun sanitize(value: String): String = value
        .replace(Regex("https?://\\S+"), "[URL oculta]")
        .replace(Regex("(?i)(access_?token|refresh_?token|client_?secret|api[_-]?key|code)=[^\\s&]+")) {
            "[credencial oculta]"
        }
        .replace(Regex("[\\r\\n\\t]+"), " ")
        .take(160)
}
