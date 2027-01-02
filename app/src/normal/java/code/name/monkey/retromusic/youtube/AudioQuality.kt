package code.name.monkey.retromusic.youtube

/**
 * Calidades de audio disponibles para descarga desde YouTube.
 *
 * Los valores [format] se pasan directamente a yt-dlp como el parámetro `-f`.
 * NewPipe sólo selecciona streams compatibles con el reproductor; WebM/Opus no es
 * un fallback silencioso.
 */
enum class AudioQuality(
    val format: String,
    val label: String,
    val description: String,
    val outputFormat: String = "mp3"
) {
    BEST(
        "bestaudio[ext=m4a]/bestaudio[ext=mp4]/bestaudio[ext=mp3]/bestaudio[ext=wav]",
        "Mejor disponible",
        "Mayor calidad entre M4A, MP3 y WAV"
    ),
    HIGH(
        "bestaudio[abr>=256][ext=m4a]/bestaudio[abr>=256][ext=mp4]/bestaudio[abr>=256][ext=mp3]/bestaudio[ext=m4a]/bestaudio[ext=mp4]/bestaudio[ext=mp3]",
        "Alta (256k+)",
        "Audio compatible a 256 kbps o superior cuando está disponible"
    ),
    MEDIUM(
        "bestaudio[abr>=128][ext=m4a]/bestaudio[abr>=128][ext=mp4]/bestaudio[abr>=128][ext=mp3]/bestaudio[ext=m4a]/bestaudio[ext=mp4]/bestaudio[ext=mp3]",
        "Media (128k+)",
        "Audio compatible a 128 kbps o superior cuando está disponible"
    ),
    LOW(
        "bestaudio[abr<=128][ext=m4a]/bestaudio[abr<=128][ext=mp4]/bestaudio[abr<=128][ext=mp3]/bestaudio[ext=m4a]/bestaudio[ext=mp4]/bestaudio[ext=mp3]",
        "Baja (hasta 128k)",
        "Audio compatible comprimido, ahorra espacio"
    ),
    M4A(
        "bestaudio[ext=m4a]/bestaudio[ext=mp4]",
        "M4A/AAC (recomendado)",
        "Audio AAC en contenedor M4A, compatible con Retro Music",
        outputFormat = "m4a"
    ),
    MP3(
        "bestaudio[ext=mp3]",
        "MP3",
        "Audio MP3 cuando YouTube lo ofrece directamente"
    ),
    WAV(
        "bestaudio[ext=wav]",
        "WAV (sin compresión)",
        "Audio WAV cuando YouTube lo ofrece directamente",
        outputFormat = "wav"
    )
}
