package code.name.monkey.retromusic.lyrics

object LyricTextUtils {
    fun currentLine(lines: List<TimedLine>, progressMs: Long): TimedLine? =
        lines.lastOrNull { it.startMs <= progressMs } ?: lines.firstOrNull()

    fun plainText(lines: List<TimedLine>): String =
        lines.joinToString("\n") { it.text }
}
