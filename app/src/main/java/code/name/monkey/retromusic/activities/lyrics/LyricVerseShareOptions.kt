package code.name.monkey.retromusic.activities.lyrics

object LyricVerseShareOptions {
    // Regla de diseño: sin neón ni morados. "Impacto" reemplaza a "Neón" y "Pizarra" a "Violeta".
    val styles = listOf("Clásica", "Minimal", "Impacto", "Retró")
    val themes = listOf("Oscuro", "Claro", "Pizarra", "Oceano")
    val colors = listOf("Blanco", "Dorado", "Menta", "Rosa")

    fun verses(current: String, candidates: List<String>): List<String> =
        (listOf(current.trim()) + candidates.map { it.trim() })
            .filter { it.isNotBlank() }
            .distinct()
}
