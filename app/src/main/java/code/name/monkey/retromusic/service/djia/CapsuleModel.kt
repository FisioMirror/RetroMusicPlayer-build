/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 *
 * This is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This software is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY;
 * without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.
 * See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program.
 * If not, see <https://www.gnu.org/licenses/>.
 */

package code.name.monkey.retromusic.service.djia

/**
 * DJ-D4 — Modo Cápsula (opción C: JSON mínimo local, sin nube, sin ZIP).
 *
 * Modelo puro (sin dependencias de Android) del archivo de cápsula exportable/importable.
 * Respeta la Regla 8: la cápsula **nunca** incluye datos del baúl privado.
 * [includesVault] es siempre `false` y las secciones solo llevan datos públicos derivados.
 */
object CapsuleModel {
    const val APP = "RetroMusicPlayer"
    const val SCHEMA = 1
    const val CURRENT_VERSION = 1
}

/** Sección de perfil de gustos: resumen derivado e informativo. */
data class CapsuleTaste(
    val totalEvents: Int = 0,
    val completedEvents: Int = 0,
    val skippedEvents: Int = 0,
    val quickSkippedEvents: Int = 0,
    val topArtists: List<CapsuleTasteWeight> = emptyList(),
    val topGenres: List<CapsuleTasteWeight> = emptyList(),
    val mainDayPart: String? = null,
    val activeDays: Int = 0,
    val currentStreakDays: Int = 0,
    val longestStreakDays: Int = 0
)

/** Nombre y peso acumulado de un artista o género. */
data class CapsuleTasteWeight(val name: String, val weight: Float)

/** Sección de reglas de renombrado (versión C: solo el último patrón). */
data class CapsuleRename(val lastPattern: String? = null)

/**
 * Sección de playlists DJ.
 * Vacía en esta versión: no existen playlists DJ persistidas (`DjSessionActivity`
 * mezcla en memoria y no guarda historial).
 */
data class CapsulePlaylists(val items: List<String> = emptyList())

/**
 * Entrada del historial Antes/Después de cambios de tags.
 * Vacía en esta versión: no hay historial de tags persistido (solo `undoSnapshot`
 * en memoria del editor de tags).
 */
data class CapsuleBeforeAfterEntry(
    val songId: Long = 0,
    val field: String = "",
    val before: String = "",
    val after: String = ""
)

/**
 * Sección Antes/Después.
 * Vacía en esta versión: no hay historial de tags persistido.
 */
data class CapsuleBeforeAfter(val entries: List<CapsuleBeforeAfterEntry> = emptyList())

/**
 * Cápsula completa, versionada.
 *
 * @param app siempre "RetroMusicPlayer".
 * @param schema versión del esquema (1 en esta versión; 2+ se rechaza como futura no soportada).
 * @param exportedAt marca de tiempo de exportación (ms epoch).
 * @param includesVault siempre `false` (Regla 8: la cápsula nunca incluye el baúl privado).
 */
data class CapsuleExport(
    val app: String = CapsuleModel.APP,
    val schema: Int = CapsuleModel.SCHEMA,
    val exportedAt: Long = System.currentTimeMillis(),
    val includesVault: Boolean = false,
    val taste: CapsuleTaste = CapsuleTaste(),
    val rename: CapsuleRename = CapsuleRename(),
    val playlists: CapsulePlaylists = CapsulePlaylists(),
    val beforeAfter: CapsuleBeforeAfter = CapsuleBeforeAfter()
)

/**
 * Arma una [CapsuleExport] pura a partir de un perfil de gustos y el último patrón
 * de renombrado. No toca Android ni base de datos.
 *
 * @param profile perfil de gustos ya calculado (p.ej. [TasteProfile.fromEvents] con
 *   `includeVault = false`). Es derivado/informativo: al importar **no se recrean**
 *   `play_events`.
 * @param lastPattern último patrón de renombrado aplicado (se sanea: trim, vacío→null,
 *   tope 120 caracteres).
 * @param nowMs instante de referencia (ms epoch) para [exportedAt].
 */
fun buildCapsule(
    profile: TasteProfile,
    lastPattern: String?,
    nowMs: Long
): CapsuleExport =
    CapsuleExport(
        app = CapsuleModel.APP,
        schema = CapsuleModel.SCHEMA,
        exportedAt = nowMs,
        includesVault = false,
        taste = tasteToCapsule(profile),
        rename = CapsuleRename(sanitizeLastPattern(lastPattern)),
        // Versión C: sin playlists DJ persistidas ni historial de tags.
        playlists = CapsulePlaylists(),
        beforeAfter = CapsuleBeforeAfter()
    )

/** Mapea [TasteProfile] a la sección serializable (sin datos del baúl). */
private fun tasteToCapsule(profile: TasteProfile): CapsuleTaste =
    CapsuleTaste(
        totalEvents = profile.totalEvents,
        completedEvents = profile.completedEvents,
        skippedEvents = profile.skippedEvents,
        quickSkippedEvents = profile.quickSkippedEvents,
        topArtists = profile.topArtists.map { CapsuleTasteWeight(it.name, it.weight) },
        topGenres = profile.topGenres.map { CapsuleTasteWeight(it.name, it.weight) },
        mainDayPart = profile.mainDayPart?.name,
        activeDays = profile.activeDays,
        currentStreakDays = profile.currentStreakDays,
        longestStreakDays = profile.longestStreakDays
    )

/**
 * Sanea un patrón de renombrado: trim, vacío→null, tope 120 caracteres.
 * Nunca se guarda un patrón en blanco ni se trunca en silencio más allá del tope.
 */
fun sanitizeLastPattern(pattern: String?): String? {
    val trimmed = pattern?.trim() ?: return null
    return if (trimmed.isEmpty()) null else trimmed.take(120)
}
