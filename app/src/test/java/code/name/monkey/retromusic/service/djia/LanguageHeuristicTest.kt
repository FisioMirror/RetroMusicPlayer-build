package code.name.monkey.retromusic.service.djia

import org.junit.Assert.assertEquals
import org.junit.Test

class LanguageHeuristicTest {

    @Test
    fun detectaEspanol() {
        assertEquals("es", LanguageHeuristic.detect("El gato esta en la casa y come pescado todos los dias"))
    }

    @Test
    fun detectaIngles() {
        assertEquals("en", LanguageHeuristic.detect("The cat is on the table and eats fish every day"))
    }

    @Test
    fun detectaPortugues() {
        assertEquals("pt", LanguageHeuristic.detect("O gato esta na mesa e come peixe todos os dias"))
    }

    @Test
    fun detectaFrances() {
        assertEquals("fr", LanguageHeuristic.detect("Le chat est sur la table et mange du poisson chaque jour"))
    }

    @Test
    fun detectaItaliano() {
        assertEquals("it", LanguageHeuristic.detect("Il gatto e sul tavolo e mangia pesce ogni giorno"))
    }

    @Test
    fun detectaAleman() {
        assertEquals("de", LanguageHeuristic.detect("Die Katze sitzt auf dem Tisch und frisst Fisch jeden Tag"))
    }

    @Test
    fun textoVacioCortoYBasuraDevuelvenNeutro() {
        assertEquals("", LanguageHeuristic.detect(""))
        assertEquals("", LanguageHeuristic.detect("   "))
        assertEquals("", LanguageHeuristic.detect("hola"))
        assertEquals("", LanguageHeuristic.detect("asdf ghjk zxcv"))
        assertEquals("", LanguageHeuristic.detect("12345 67890 !@#$%"))
    }

    @Test
    fun mezclaConMayoriaClaraGana() {
        assertEquals("en", LanguageHeuristic.detect(
            "the cat is on the table and the dog eats fish and drinks water and sleeps well today"
        ))
    }

    @Test
    fun acentosYMayusculasNoImpidenDeteccion() {
        assertEquals("es", LanguageHeuristic.detect("EL RÁPIDO ZORRO SALTA SOBRE EL PEREZOSO PERRO Y LA GATA JUEGA EN EL JARDÍN"))
        assertEquals("fr", LanguageHeuristic.detect("LE CHAT EST SUR LA TABLE ET MANGE DU POISSON CHAQUE JOUR"))
    }

    @Test
    fun empateEntreIdiomasDevuelveNeutro() {
        assertEquals("", LanguageHeuristic.detect("the el and y is la"))
    }

    @Test
    fun umbralMinimoDeTokensEvitaFalsosPositivos() {
        // 6 tokens pero solo 1 acierto de ingles: no alcanza MIN_HITS
        assertEquals("", LanguageHeuristic.detect("the casa mesa agua sol aire"))
    }
}
