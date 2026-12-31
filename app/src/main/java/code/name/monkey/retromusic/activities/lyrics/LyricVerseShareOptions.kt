package code.name.monkey.retromusic.activities.lyrics

object LyricVerseShareOptions {
    val styles = listOf("Clásica", "Minimal", "Neón", "Retró")
    val themes = listOf("Oscuro", "Claro", "Violeta", "Oceano")
    val colors = listOf("Blanco", "Dorado", "Menta", "Rosa")

    fun verses(current: String, candidates: List<String>): List<String> =
        (listOf(current.trim()) + candidates.map { it.trim() })
            .filter { it.isNotBlank() }
            .distinct()
}
