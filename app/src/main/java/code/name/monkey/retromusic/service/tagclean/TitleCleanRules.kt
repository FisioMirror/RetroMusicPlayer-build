/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.service.tagclean

/**
 * A1 — Marcadores que la limpieza de títulos sabe reconocer.
 *
 * - [versionMarker] = true: el marcador describe una VERSIÓN real (remix, en vivo, nightcore…).
 *   Sólo se quita cuando el usuario lo activa y sólo al escribir tags ([TitleCleanEngine.clean]
 *   con `includeVersionMarkers = true`); nunca en la limpieza «de búsqueda» que usan
 *   identificación, DJ y salud de biblioteca, para no fusionar versiones distintas.
 * - [prefixable] = true: también se reconoce como prefijo («Nightcore - Tema»).
 *
 * Los patrones se escriben sin paréntesis de captura y se insertan dentro de un grupo
 * no capturante; se aplican siempre case-insensitive.
 */
enum class CleanMarker(
    val key: String,
    val pattern: String,
    val versionMarker: Boolean,
    val defaultOn: Boolean,
    val prefixable: Boolean = false
) {
    /** Previews y fragmentos: «(Preview)», «[Snippet]», «- Teaser». */
    PREVIEW("preview", "preview|snippet|teaser|avance", versionMarker = false, defaultOn = true),

    /** Restos de descargas de plataformas: «(YouTube)», «[Spotify]», «y2mate», «Free Download». */
    PLATFORM(
        "platform",
        "(?:from\\s+|de\\s+)?(?:youtube|yt|y2mate(?:\\.com)?|ytmp3|savefrom|soundcloud|tiktok|deezer" +
            "|apple\\s+music|spotify(?!\\s+singles?\\b)(?!\\s+sessions?\\b))(?:\\s+(?:version|audio|rip|exclusive))?" +
            "|free\\s+download|descarga\\s+gratis|no\\s+copyright|copyright\\s+free|sin\\s+copyright",
        versionMarker = false,
        defaultOn = true
    ),

    /** «(Explicit)», «[Clean]», «Explícito». Desactivado por defecto: hay quien lo quiere en el tag. */
    EXPLICIT(
        "explicit",
        "explicit(?:\\s+version)?|clean(?:\\s+version)?|expl[ií]cito|versi[oó]n\\s+expl[ií]cita",
        versionMarker = false,
        defaultOn = false
    ),

    /** «(Nightcore)», «Nightcore - Tema». */
    NIGHTCORE("nightcore", "nightcore(?:\\s+(?:version|edit|mix))?", versionMarker = true, defaultOn = false, prefixable = true),

    /** «(8D Audio)», «[16D]». */
    EIGHT_D("8d", "(?:8|16|32)d(?:\\s+(?:audio|version|sound))?", versionMarker = true, defaultOn = false, prefixable = true),

    /** «(Slowed + Reverb)», «[Sped Up]», «slowed & reverbed», «(Reverb)». */
    SLOWED_REVERB(
        "slowed",
        "(?:super\\s+)?slowed(?:\\s*(?:\\+|&|and|y|n)\\s*reverb(?:ed)?)?(?:\\s+version)?" +
            "|(?:sped|speed)\\s+up(?:\\s+version)?|reverb(?:ed)?(?:\\s+version)?|tiktok\\s+version",
        versionMarker = true,
        defaultOn = false,
        prefixable = true
    ),

    /** «(Remastered 2011)», «- 2009 Remaster», «[Remasterizado]». */
    REMASTERED(
        "remastered",
        "(?:\\d{4}\\s+)?(?:digital(?:ly)?\\s+)?remaster(?:ed)?(?:\\s+(?:version|edition|mix))?(?:\\s+\\d{4})?" +
            "|remasterizad[oa](?:\\s+\\d{4})?|(?:\\d{4}\\s+)?re-?master",
        versionMarker = true,
        defaultOn = false
    ),

    /** «(DJ X Remix)», «[Radio Edit]», «(Extended Mix)», «(VIP Mix)», «(Bootleg)». */
    REMIX(
        "remix",
        "[^()\\[\\]{}|]{0,40}?\\b(?:remix|rmx|re-?edit|bootleg|mash-?up|vip\\s+mix|extended(?:\\s+mix)?|radio\\s+edit|club\\s+mix|dub\\s+mix)",
        versionMarker = true,
        defaultOn = false
    ),

    /** «(Live)», «(En vivo)», «[Live at Wembley]», «(Acústico)», «(Ao Vivo)». */
    LIVE(
        "live",
        "live(?:\\s+(?:at|in|from|on|en|desde)\\b[^()\\[\\]{}|]{0,60})?|en\\s+vivo(?:\\s+[^()\\[\\]{}|]{0,60})?" +
            "|ao\\s+vivo|en\\s+directo|directo|unplugged|acoustic(?:\\s+version)?|ac[uú]stic[oa]|session",
        versionMarker = true,
        defaultOn = false
    );

    companion object {
        fun defaults(): Set<CleanMarker> = values().filter { it.defaultOn }.toSet()
        fun fromKey(key: String): CleanMarker? = values().firstOrNull { it.key == key }
    }
}

/** Qué hacer con «feat. X» / «ft. X» / «featuring X» del título. */
enum class FeatMode(val key: String) {
    /** No tocar (comportamiento histórico). */
    KEEP("keep"),

    /** Quitarlo del título y descartarlo. */
    REMOVE("remove"),

    /** Quitarlo del título y agregarlo al artista («A feat. B»), sin duplicar. */
    MOVE_TO_ARTIST("move");

    companion object {
        fun fromKey(key: String?): FeatMode = values().firstOrNull { it.key == key } ?: KEEP
    }
}

/**
 * A1 — Reglas de limpieza configurables por el usuario.
 *
 * @param enabledMarkers marcadores opcionales activos (los históricos —Official Video, Lyrics,
 *   HD, 320K…— están siempre activos y no se listan acá).
 * @param featMode tratamiento de «feat.».
 * @param customMarkers frases literales extra (una por entrada) que se quitan entre paréntesis o
 *   tras un guion, p. ej. «Prod. by X» o «[Letra]». Con prefijo `re:` se toman como regex.
 * @param exceptions frases que protegen el título: si el título las contiene, no se toca.
 */
data class TitleCleanRules(
    val enabledMarkers: Set<CleanMarker> = CleanMarker.defaults(),
    val featMode: FeatMode = FeatMode.KEEP,
    val customMarkers: List<String> = emptyList(),
    val exceptions: List<String> = emptyList()
) {
    companion object {
        /** Reglas por defecto: históricas + preview + restos de plataformas. */
        val DEFAULT = TitleCleanRules()

        /** Sólo las reglas históricas (antes de A1 configurable). */
        val LEGACY = TitleCleanRules(enabledMarkers = emptySet())

        const val REGEX_PREFIX = "re:"
    }
}

/**
 * Resultado de una limpieza.
 *
 * @param title título limpio (nunca vacío si el original no lo era).
 * @param featuredArtists artistas extraídos de «feat.» (vacío si [FeatMode.KEEP]).
 * @param removed fragmentos quitados, en el orden en que se quitaron (para el preview).
 * @param protectedByException el título contenía una excepción y no se tocó.
 */
data class CleanResult(
    val original: String,
    val title: String,
    val featuredArtists: List<String> = emptyList(),
    val removed: List<String> = emptyList(),
    val protectedByException: Boolean = false
) {
    val changed: Boolean get() = title != original.trim() || featuredArtists.isNotEmpty()
}
