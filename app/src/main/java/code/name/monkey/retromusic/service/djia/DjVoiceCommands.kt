package code.name.monkey.retromusic.service.djia

import java.text.Normalizer

/**
 * Parser puro de comandos de voz/texto para el DJ asistente.
 *
 * 100% local, sin dependencias de Android ni de red. Recibe texto (resultado de STT o escrito)
 * y devuelve un [Command] tipificado. Nunca lanza excepciones.
 *
 * Los comandos de sesión [MoreEnergy], [CalmDown], [ChangeVibe], [NextBlock] son compatibles
 * con [DjIaEngine.applyLiveCommand].
 */
object DjVoiceCommands {

    sealed interface Command {
        object PlayPause : Command
        object Pause : Command
        object Resume : Command
        object Next : Command
        object Previous : Command
        object VolumeUp : Command
        object VolumeDown : Command
        data class VolumeSet(val percent: Int) : Command   // 0..100, clampeado
        object ShuffleToggle : Command
        object RepeatToggle : Command
        object NowPlaying : Command
        object OpenVault : Command
        // Comandos de sesión DJ (compatibles con DjIaEngine.applyLiveCommand):
        object MoreEnergy : Command
        object CalmDown : Command
        object ChangeVibe : Command
        object NextBlock : Command
        data class PlayQuery(val query: String) : Command
        data class Unknown(val raw: String) : Command
    }

    /** Normaliza: minúsculas, sin diacríticos (NFD + quitar \p{M}), espacios colapsados. */
    fun normalize(text: String): String {
        if (text.isBlank()) return ""
        val lowered = text.lowercase().replace("'", "").replace("\u2019", "")
        val decomposed = Normalizer.normalize(lowered, Normalizer.Form.NFD)
        val withoutMarks = decomposed.replace(Regex("\\p{M}"), "")
        return withoutMarks.replace(Regex("[^a-z0-9]+"), " ").trim()
    }

    /**
     * Parsea texto o resultado de STT. Nunca lanza excepción; vacío → Unknown.
     *
     * Orden de prioridad:
     *   sesión (MoreEnergy/CalmDown/ChangeVibe/NextBlock) → volumen → transporte → play query
     *   → modos (shuffle/repeat) → baúl / now playing → Unknown(texto original)
     */
    fun parse(text: String): Command {
        val normalized = normalize(text)
        if (normalized.isBlank()) return Command.Unknown(text)

        val tokens = normalized.split(Regex("\\s+")).filter { it.isNotEmpty() }

        // 1. Comandos explícitos de sesión (compatibles con DjIaEngine.applyLiveCommand)
        val session = sessionCommand(normalized)
        if (session != null) return session

        // 2. Volumen
        val volumen = volumenCommand(tokens)
        if (volumen != null) return volumen

        // 3. Transporte
        val transporte = transporteCommand(normalized, tokens)
        if (transporte != null) return transporte

        // 4. Play query (necesita argumento; el texto original conserva mayúsculas)
        val play = playQueryCommand(text, normalized)
        if (play != null) return play

        // 5. Modos
        val modos = modosCommand(normalized, tokens)
        if (modos != null) return modos

        // 6. Baúl / now playing
        val baul = baulCommand(normalized)
        if (baul != null) return baul

        // 7. Sin match: devolver el original
        return Command.Unknown(text)
    }

    /* ---------- 1. Sesión ---------- */

    private fun sessionCommand(normalized: String): Command? {
        if (listOf("mas energia", "more energy", "subi la energia").any { normalized.contains(it) }) {
            return Command.MoreEnergy
        }
        val volumenPhrase = normalized.contains("volumen") || normalized.contains("volume")
        if (listOf("baja el ritmo", "calm down", "mas tranqui").any { normalized.contains(it) } ||
            (normalized.contains("bajale") && !volumenPhrase)
        ) {
            return Command.CalmDown
        }
        if (listOf("cambia de vibra", "cambia la vibra", "change vibe").any { normalized.contains(it) }) {
            return Command.ChangeVibe
        }
        if (listOf("siguiente bloque", "next block").any { normalized.contains(it) }) {
            return Command.NextBlock
        }
        return null
    }

    /* ---------- 2. Volumen ---------- */

    private fun volumenCommand(tokens: List<String>): Command? {
        if (tokens.contains("louder")) return Command.VolumeUp
        if (tokens.contains("quieter")) return Command.VolumeDown
        if (!tokens.contains("volumen") && !tokens.contains("volume")) return null

        // Número 0..100, clampeado. Ej: "volumen 70", "volume 150" → 100.
        val numero = tokens.firstOrNull { it.matches(Regex("\\d+")) }?.toIntOrNull()
        if (numero != null) return Command.VolumeSet(numero.coerceIn(0, 100))

        val up = listOf(
            "subi", "subile", "subime", "sube", "suba", "suban",
            "mas", "up", "arriba", "louder", "aumenta", "aumentar"
        )
        val down = listOf(
            "baja", "bajale", "bajalo", "baje", "bajen", "menos",
            "down", "abajo", "quieter", "bajar", "disminui", "disminuir"
        )
        if (up.any { tokens.contains(it) }) return Command.VolumeUp
        if (down.any { tokens.contains(it) }) return Command.VolumeDown
        return null
    }

    /* ---------- 3. Transporte ---------- */

    private fun transporteCommand(normalized: String, tokens: List<String>): Command? {
        // Pause. "para la música" como frase; "parar" solo si es frase entera o va con "la música".
        if (listOf("pausa", "pause", "para la musica", "detene", "detener").any { normalized.contains(it) }) {
            return Command.Pause
        }
        if (tokens.contains("parar") || normalized.contains("parar la musica")) return Command.Pause

        // Resume
        if (listOf("reanuda", "reanudar", "continuar", "continua", "resume", "seguir", "segui")
                .any { normalized.contains(it) }
        ) {
            return Command.Resume
        }

        // Next ("siguiente bloque" ya matcheó en sesión)
        if (listOf("siguiente", "next", "salta", "skip", "pasa a la siguiente").any { normalized.contains(it) }) {
            return Command.Next
        }

        // Previous
        if (listOf("anterior", "previous", "volve a la anterior", "atras").any { normalized.contains(it) }) {
            return Command.Previous
        }

        // Play / reproduce / reproducí SOLO sin query → PlayPause
        if (tokens.size == 1 && listOf("play", "reproduce", "reproduci").contains(tokens[0])) {
            return Command.PlayPause
        }

        return null
    }

    /* ---------- 4. Play query ---------- */

    private fun playQueryCommand(original: String, normalized: String): Command? {
        // Prefijos ya en forma normalizada (sin acento). El query se extrae del original
        // para conservar mayúsculas/título tal cual lo dijo el usuario.
        val prefixes = listOf(
            "pon ", "pone ", "poneme ", "play ", "reproduce ", "reproduci ",
            "toca ", "pone tema ", "play song "
        )
        for (prefix in prefixes) {
            if (normalized.startsWith(prefix)) {
                var rest = original.substring(prefix.length).trim()
                rest = rest.trim('"').trim('\'')
                if (rest.length >= 2) return Command.PlayQuery(rest)
            }
        }
        return null
    }

    /* ---------- 5. Modos ---------- */

    private fun modosCommand(normalized: String, tokens: List<String>): Command? {
        if (listOf("aleatorio", "shuffle").any { tokens.contains(it) } ||
            normalized.contains("modo aleatorio")) {
            return Command.ShuffleToggle
        }
        if (listOf("repetir", "repeat").any { tokens.contains(it) } ||
            normalized.contains("repetir una")) {
            return Command.RepeatToggle
        }
        return null
    }

    /* ---------- 6. Baúl / now playing ---------- */

    private fun baulCommand(normalized: String): Command? {
        if (listOf("que esta sonando", "que suena", "whats playing", "now playing")
            .any { normalized.contains(it) }) {
            return Command.NowPlaying
        }
        if (listOf("abri el baul", "abrir el baul", "abrir baul", "abre el baul", "open vault", "mostra el baul")
            .any { normalized.contains(it) }) {
            return Command.OpenVault
        }
        return null
    }
}
