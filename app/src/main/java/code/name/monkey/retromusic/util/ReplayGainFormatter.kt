package code.name.monkey.retromusic.util

import java.util.Locale

/**
 * Formateador puro (sin dependencias de Android) para los campos ReplayGain
 * del editor individual de tags.
 *
 * - normalizarGain: acepta "-7.25", "-7.25 dB", "-7,25", "+1.5 dB" y devuelve
 *   el formato canónico "-7.25 dB" / "+1.5 dB" (null si es inválido o queda
 *   fuera de -60..+20 dB).
 * - normalizarPeak: acepta "0.98" y devuelve "0.98" (null si es inválido o queda
 *   fuera de 0 < peak <= 2).
 *
 * Siempre formatea con [Locale.ROOT] para que el punto decimal no dependa del
 * idioma del teléfono (en español "%.2f" usaría coma y rompería los players).
 */
object ReplayGainFormatter {

    private const val GAIN_MIN = -60.0
    private const val GAIN_MAX = 20.0
    private const val PEAK_MIN = 0.0
    private const val PEAK_MAX = 2.0
    private val DB_SUFFIX = Regex("(?i)\\s*dB\\s*$")

    /** Valor canónico de gain: "-7.25 dB" (o "+1.5 dB") o null si no es válido. */
    fun normalizarGain(entrada: String?): String? {
        if (entrada.isNullOrBlank()) return null
        val texto = entrada.trim().replace(",", ".")
        val valorTexto = texto.replace(DB_SUFFIX, "").trim()
        val valor = valorTexto.toDoubleOrNull() ?: return null
        if (valor.isNaN() || valor.isInfinite()) return null
        if (valor < GAIN_MIN || valor > GAIN_MAX) return null
        val signo = if (valor > 0.0 && valorTexto.startsWith("+")) "+" else ""
        return "$signo${formatoDecimal(valor)} dB"
    }

    /** Valor canónico de peak: "0.98" o null si no es válido. */
    fun normalizarPeak(entrada: String?): String? {
        if (entrada.isNullOrBlank()) return null
        val texto = entrada.trim().replace(",", ".")
        val valor = texto.toDoubleOrNull() ?: return null
        if (valor.isNaN() || valor.isInfinite()) return null
        if (valor <= PEAK_MIN || valor > PEAK_MAX) return null
        return formatoDecimal(valor)
    }

    private fun formatoDecimal(v: Double): String {
        // Máximo 2 decimales, sin ceros innecesarios al final y sin "-0".
        val redondeado = String.format(Locale.ROOT, "%.2f", v)
            .trimEnd('0')
            .trimEnd('.')
        return if (redondeado == "-0" || redondeado.isEmpty()) "0" else redondeado
    }
}
