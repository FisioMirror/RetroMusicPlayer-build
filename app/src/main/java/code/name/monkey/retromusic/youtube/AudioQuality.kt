package code.name.monkey.retromusic.youtube

/**
 * Calidades de audio disponibles para descarga desde YouTube.
 *
 * Los valores [format] se pasan directamente a yt-dlp como el parámetro `-f`.
 */
enum class AudioQuality(
    val format: String,
    val label: String,
    val description: String
) {
    BEST("bestaudio/best", "Mejor disponible", "Calidad máxima que yt-dlp pueda obtener"),
    HIGH("bestaudio[abr>=256]/bestaudio", "Alta (256k+)", "Audio a 256 kbps o superior"),
    MEDIUM("bestaudio[abr>=128]/bestaudio", "Media (128k+)", "Audio a 128 kbps o superior"),
    LOW("bestaudio[abr<=128]/bestaudio", "Baja (hasta 128k)", "Audio comprimido, ahorra espacio"),
    OPUS("bestaudio[ext=webm]/bestaudio", "Opus nativo (webm)", "Sin conversión, formato original de YouTube")
}
