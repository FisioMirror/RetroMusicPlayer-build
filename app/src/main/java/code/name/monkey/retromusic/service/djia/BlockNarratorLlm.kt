/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.service.djia

import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.roundToInt

/**
 * DJ-B1 v2: narradora de bloques con LLM opcional y fallback obligatorio a plantilla v1.
 *
 * El LLM es una mejora, nunca un requisito: ante cualquier ausencia de modelo, modo bajo
 * RAM, excepción, timeout o salida no parseable, se devuelve la narrativa determinista de
 * [DjBlockNarrator.narrate] (`source="template"`).
 *
 * Ninguna función de este archivo importa Android: el prompt, el parseo, el sanitizado y el
 * fallback son puros y testeables con un lambda simulado. El adaptador LLM real se inyecta
 * como lambda desde la Activity.
 */
object BlockNarratorLlm {

    /** Origen de la narrativa generada por el LLM. */
    const val SOURCE_LLM = "llm"

    /** Límite superior de caracteres del título generado por el LLM. */
    const val MAX_TITLE_CHARS = 40

    /** Límite superior de caracteres de la justificación generada por el LLM. */
    const val MAX_JUSTIFICATION_CHARS = 120

    /** Tiempo máximo de espera al pedirle nombre/justificación al modelo (ms). */
    const val NARRATE_TIMEOUT_MS = 5000

    /**
     * Orquestador: pide nombre y justificación al LLM inyectado [llm]; ante cualquier problema
     * (lambda nula, timeout, excepción o salida no parseable/vacía) cae en la plantilla v1.
     *
     * @param facts hechos del bloque.
     * @param llm lambda inyectable que devuelve el texto crudo del modelo o `null` si no puede
     *            responder (modelo no cargado, bajo RAM, etc.). Se ejecuta con
     *            [withTimeoutOrNull]; un timeout, excepción o `null` provoca fallback a plantilla.
     */
    suspend fun narrate(
        facts: DjBlockNarrator.BlockFacts,
        llm: (suspend (DjBlockNarrator.BlockFacts) -> String?)? = null
    ): DjBlockNarrator.BlockNarrative {
        // resolver no-nulo: si no hay lambda, fallback directo a plantilla v1.
        val resolver = llm ?: return narrateTemplate(facts)

        val raw = withTimeoutOrNull(NARRATE_TIMEOUT_MS.toLong()) {
            try {
                resolver(facts)
            } catch (e: Exception) {
                null
            }
        }

        val narrative = raw
            ?.let { BlockNarratorLlm.parseLlmNarrative(it) }
            ?.let { BlockNarratorLlm.sanitize(it) }

        return if (narrative != null && narrative.title.isNotBlank() &&
            narrative.justification.isNotBlank()
        ) {
            narrative
        } else {
            narrateTemplate(facts)
        }
    }

    private fun narrateTemplate(facts: DjBlockNarrator.BlockFacts): DjBlockNarrator.BlockNarrative =
        DjBlockNarrator.narrate(facts)

    /**
     * Construye el prompt corto (español) que se le envía al modelo. Nunca falla por campos
     * opcionales nulos (energía, género, etc.).
     */
    fun buildLlmPrompt(facts: DjBlockNarrator.BlockFacts): String {
        val energia = facts.avgEnergy
            ?.let { (it * 100).roundToInt().toString() } ?: "desconocida"
        val bpm = facts.avgBpm?.toString() ?: "desconocido"
        val genero = facts.topGenre ?: "variado"
        val franja = when (facts.dayPart) {
            DayPart.MADRUGADA -> "madrugada"
            DayPart.MANANA -> "mañana"
            DayPart.TARDE -> "tarde"
            DayPart.NOCHE -> "noche"
            null -> "sin franja"
        }
        return buildString {
            appendLine("Eres un DJ que nombra bloques de una mezcla. Respondé SOLO con una línea:")
            appendLine("TÍTULO | JUSTIFICACIÓN")
            appendLine("Título: máximo 40 caracteres. Justificación: máximo 120 caracteres.")
            appendLine("Español, sin comillas, sin saltos de línea, sin explicaciones extra.")
            appendLine("Bloque: fase=${facts.phase}, canciones=${facts.songCount}, minutos=${facts.totalMinutes}")
            appendLine("Energía promedio: $energia · BPM promedio: $bpm · Género top: $genero")
            appendLine("Deep cuts: ${facts.deepCutCount} · Throwbacks: ${facts.throwbackCount} · Franja: $franja")
        }
    }

    /**
     * Parsea la respuesta del modelo a un [DjBlockNarrator.BlockNarrative] con [SOURCE_LLM].
     * Formatos tolerados: "TÍTULO | JUSTIFICACIÓN" (primera línea que parsee) o JSON simple
     * con claves `title` y `justification`/`justificacion`. Devuelve `null` si no hay título
     * y justificación ambos presentes.
     */
    fun parseLlmNarrative(raw: String?): DjBlockNarrator.BlockNarrative? {
        if (raw.isNullOrBlank()) return null
        return raw.lines()
            .filter { it.isNotBlank() }
            .mapNotNull { parseLine(it) }
            .firstOrNull()
    }

    private fun parseLine(line: String): DjBlockNarrator.BlockNarrative? {
        // Intento JSON simple: {"title":"...","justification":"..."}
        val json = parseJsonLike(line)
        if (json != null) return json

        // Formato de texto: TÍTULO | JUSTIFICACIÓN
        val partes = line.split("|", limit = 2)
        val titulo = partes.first().trim()
        val justificacion = if (partes.size > 1) partes[1].trim() else ""
        return if (titulo.isNotBlank() && justificacion.isNotBlank()) {
            DjBlockNarrator.BlockNarrative(titulo, justificacion, SOURCE_LLM)
        } else null
    }

    private fun parseJsonLike(line: String): DjBlockNarrator.BlockNarrative? {
        val start = line.indexOf('{')
        val end = line.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        val cuerpo = line.substring(start, end + 1)
        val titulo = extraer(cuerpo, "title").orEmpty()
        val justificacion = (extraer(cuerpo, "justification") ?: extraer(cuerpo, "justificacion")).orEmpty()
        return if (titulo.isNotBlank() && justificacion.isNotBlank()) {
            DjBlockNarrator.BlockNarrative(titulo, justificacion, SOURCE_LLM)
        } else null
    }

    private fun extraer(cuerpo: String, clave: String): String? {
        val regex = Regex("\"$clave\"\\s*:\\s*\"([^\"]*)\"")
        return regex.find(cuerpo)?.groupValues?.getOrNull(1)
    }

    /**
     * Sanitiza una narrativa: trim, elimina saltos de línea, acota a los máximos de
     * título/justificación. Nunca devuelve `null` (puede devolver cadenas vacías;
     * el caller debe validar antes de usar).
     */
    fun sanitize(narrative: DjBlockNarrator.BlockNarrative): DjBlockNarrator.BlockNarrative {
        val limpiar = { s: String, max: Int ->
            s.trim().replace(Regex("[\r\n]+"), " ").take(max).trim()
        }
        return DjBlockNarrator.BlockNarrative(
            title = limpiar(narrative.title, MAX_TITLE_CHARS),
            justification = limpiar(narrative.justification, MAX_JUSTIFICATION_CHARS),
            source = narrative.source
        )
    }
}
