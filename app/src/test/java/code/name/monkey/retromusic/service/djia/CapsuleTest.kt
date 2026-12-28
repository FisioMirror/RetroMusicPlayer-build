package code.name.monkey.retromusic.service.djia

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CapsuleTest {

    private val perfilConDatos = TasteProfile(
        totalEvents = 10,
        completedEvents = 6,
        skippedEvents = 3,
        quickSkippedEvents = 1,
        topArtists = listOf(TasteWeight("Los Abuelos", 4.5f), TasteWeight("Banda X", 2.0f)),
        topGenres = listOf(TasteWeight("Rock", 4.0f), TasteWeight("Folclore", 1.5f)),
        mainDayPart = DayPart.NOCHE,
        activeDays = 7,
        currentStreakDays = 3,
        longestStreakDays = 5
    )

    @Test
    fun roundTripConservaTodosLosCampos() {
        val modelo = buildCapsule(perfilConDatos, "  Mi patrón  ", nowMs = 1_766_400_000_000L)
        val json = encode(modelo)
        val resultado = decode(json)

        assertTrue("debe decodificar con éxito", resultado is CapsuleDecodeResult.Success)
        val m = (resultado as CapsuleDecodeResult.Success).model

        assertEquals(CapsuleModel.APP, m.app)
        assertEquals(CapsuleModel.SCHEMA, m.schema)
        assertEquals(1_766_400_000_000L, m.exportedAt)
        assertFalse(m.includesVault)
        assertEquals("Mi patrón", m.rename?.lastPattern) // trim aplicado

        assertEquals(10, m.taste.totalEvents)
        assertEquals(6, m.taste.completedEvents)
        assertEquals(3, m.taste.skippedEvents)
        assertEquals(1, m.taste.quickSkippedEvents)
        assertEquals(listOf("Los Abuelos", "Banda X"), m.taste.topArtists.map { it.name })
        assertEquals(4.5f, m.taste.topArtists[0].weight, 0.001f)
        assertEquals(listOf("Rock", "Folclore"), m.taste.topGenres.map { it.name })
        assertEquals("NOCHE", m.taste.mainDayPart)
        assertEquals(7, m.taste.activeDays)
        assertEquals(3, m.taste.currentStreakDays)
        assertEquals(5, m.taste.longestStreakDays)

        assertTrue(m.playlists.items.isEmpty()) // versión C: sin playlists DJ
        assertTrue(m.beforeAfter.entries.isEmpty()) // versión C: sin historial antes/después
    }

    @Test
    fun roundTripConservaPlaylistsYBeforeAfter() {
        val modelo = buildCapsule(perfilConDatos, null, nowMs = 1L).copy(
            playlists = CapsulePlaylists(listOf("Mix nocturno", "Mix nocturno", "Mix energia")),
            beforeAfter = CapsuleBeforeAfter(
                listOf(CapsuleBeforeAfterEntry(7L, "TITLE", "Antes", "Después"))
            )
        )

        val resultado = decode(encode(modelo)) as CapsuleDecodeResult.Success

        assertEquals(listOf("Mix nocturno", "Mix energia"), resultado.model.playlists.items)
        assertEquals(1, resultado.model.beforeAfter.entries.size)
        assertEquals(7L, resultado.model.beforeAfter.entries.single().songId)
        assertEquals("Antes", resultado.model.beforeAfter.entries.single().before)
        assertEquals("Después", resultado.model.beforeAfter.entries.single().after)
    }

    @Test
    fun buildCapsuleConPerfilVacioNoCrasheaYConservaCeros() {
        val modelo = buildCapsule(TasteProfile(), null, nowMs = 1_766_400_000_000L)
        val json = encode(modelo)
        val resultado = decode(json)

        assertTrue(resultado is CapsuleDecodeResult.Success)
        val m = (resultado as CapsuleDecodeResult.Success).model

        assertEquals(CapsuleModel.APP, m.app)
        assertEquals(CapsuleModel.SCHEMA, m.schema)
        assertFalse(m.includesVault)
        assertNull(m.rename?.lastPattern)

        assertEquals(0, m.taste.totalEvents)
        assertEquals(0, m.taste.completedEvents)
        assertEquals(0, m.taste.skippedEvents)
        assertEquals(0, m.taste.quickSkippedEvents)
        assertTrue(m.taste.topArtists.isEmpty())
        assertTrue(m.taste.topGenres.isEmpty())
        assertNull(m.taste.mainDayPart)
        assertEquals(0, m.taste.activeDays)
        assertEquals(0, m.taste.currentStreakDays)
        assertEquals(0, m.taste.longestStreakDays)
        assertTrue(m.playlists.items.isEmpty())
        assertTrue(m.beforeAfter.entries.isEmpty())
    }

    @Test
    fun encodeSiempreTieneIncludesVaultFalse() {
        val json = encode(buildCapsule(perfilConDatos, "p", nowMs = 0))
        assertTrue(json.contains("\"includesVault\": false"))
    }

    @Test
    fun encodeFuerzaIncludesVaultFalse() {
        val modelo = buildCapsule(perfilConDatos, null, nowMs = 0).copy(includesVault = true)
        val json = encode(modelo)
        assertTrue(json.contains("\"includesVault\": false"))
        assertFalse(json.contains("\"includesVault\": true"))
    }

    @Test
    fun encodeNoContieneInVaultNiRutaDelBaul() {
        val json = encode(buildCapsule(perfilConDatos, "p", nowMs = 0))
        assertFalse(json.contains("\"inVault\": true"))
        assertFalse(json.contains("filesDir/vault"))
        assertFalse(json.contains("vault"))
    }

    @Test
    fun decodeRechazaTextoNoJson() {
        assertRazon(CapsuleInvalidReason.NOT_JSON, "hola mundo")
        assertRazon(CapsuleInvalidReason.NOT_JSON, "")
        assertRazon(CapsuleInvalidReason.NOT_JSON, "{")
    }

    @Test
    fun decodeRechazaJsonArray() {
        assertRazon(CapsuleInvalidReason.NOT_JSON, "[1, 2, 3]")
        assertRazon(CapsuleInvalidReason.NOT_JSON, "[]")
    }

    @Test
    fun decodeRechazaAppDistinta() {
        assertRazon(CapsuleInvalidReason.WRONG_APP, buildJson(app = "Otra App", schema = 1, includesVault = false))
    }

    @Test
    fun decodeRechazaSchemaFuturo() {
        assertRazon(CapsuleInvalidReason.UNSUPPORTED_SCHEMA, buildJson(app = CapsuleModel.APP, schema = 2, includesVault = false))
    }

    @Test
    fun decodeRechazaSchemaCero() {
        assertRazon(CapsuleInvalidReason.UNSUPPORTED_SCHEMA, buildJson(app = CapsuleModel.APP, schema = 0, includesVault = false))
    }

    @Test
    fun decodeRechazaSchemaNegativo() {
        assertRazon(CapsuleInvalidReason.UNSUPPORTED_SCHEMA, buildJson(app = CapsuleModel.APP, schema = -1, includesVault = false))
    }

    @Test
    fun decodeRechazaIncludesVaultTrue() {
        assertRazon(CapsuleInvalidReason.VAULT_FORBIDDEN, buildJson(app = CapsuleModel.APP, schema = 1, includesVault = true))
    }

    @Test
    fun decodeToleraJsonMinimoConSeccionesVacias() {
        val json = """{"app":"RetroMusicPlayer","schema":1,"includesVault":false}"""
        val m = modeloExitoso(json)
        assertEquals(CapsuleModel.APP, m.app)
        assertEquals(CapsuleModel.SCHEMA, m.schema)
        assertFalse(m.includesVault)
        assertEquals(0, m.taste.totalEvents)
        assertNull(m.rename?.lastPattern)
        assertTrue(m.playlists.items.isEmpty())
        assertTrue(m.beforeAfter.entries.isEmpty())
    }

    @Test
    fun decodeSaneaRenameConEspacios() {
        val m = modeloExitoso(buildJsonWithRename("  patrón con espacios  "))
        assertEquals("patrón con espacios", m.rename?.lastPattern)
    }

    @Test
    fun decodeSaneaRenameVacioANulO() {
        val m = modeloExitoso(buildJsonWithRename(""))
        assertNull(m.rename?.lastPattern)
    }

    @Test
    fun decodeTruncaRenameMasDe120Caracteres() {
        val largo = "a".repeat(150)
        val m = modeloExitoso(buildJsonWithRename(largo))
        assertEquals(MAX_PATTERN_CHARS, m.rename?.lastPattern?.length)
    }

    @Test
    fun decodeTipoRaroEnCampoObligatorioEsMissingFields() {
        // schema como string (no entero) → campo inválido
        assertRazon(CapsuleInvalidReason.MISSING_FIELDS,
            """{"app":"RetroMusicPlayer","schema":"1","includesVault":false}""")
    }

    @Test
    fun decodeSeccionOpcionalConTipoRaroSeIgnora() {
        // topArtists como string en lugar de arreglo → se ignora la sección (default vacío)
        val m = modeloExitoso(
            """{"app":"RetroMusicPlayer","schema":1,"includesVault":false,"taste":{"topArtists":"no-es-un-arreglo"}}""")
        assertTrue(m.taste.topArtists.isEmpty())
    }

    @Test
    fun mergeLastPatternImportedNoNuloGana() {
        assertEquals("importado", mergeLastPattern("actual", "importado"))
    }

    @Test
    fun mergeLastPatternImportedNuloConservaCurrent() {
        assertEquals("actual", mergeLastPattern("actual", null))
    }

    @Test
    fun mergeLastPatternAmbosNulos() {
        assertNull(mergeLastPattern(null, null))
    }

    // ---------- helpers ----------

    private fun assertRazon(esperada: CapsuleInvalidReason, texto: String) {
        val resultado = decode(texto)
        assertTrue("esperaba Invalid($esperada) pero fue Success", resultado is CapsuleDecodeResult.Invalid)
        assertEquals(esperada, (resultado as CapsuleDecodeResult.Invalid).reason)
    }

    private fun modeloExitoso(texto: String): CapsuleExport {
        val resultado = decode(texto)
        assertTrue("esperaba Success pero fue Invalid", resultado is CapsuleDecodeResult.Success)
        return (resultado as CapsuleDecodeResult.Success).model
    }

    private fun buildJson(app: String, schema: Int, includesVault: Boolean): String {
        return """{"app":"$app","schema":$schema,"exportedAt":1,"includesVault":$includesVault}"""
    }

    private fun buildJsonWithRename(lastPattern: String): String {
        return """{"app":"RetroMusicPlayer","schema":1,"exportedAt":1,"includesVault":false,"rename":{"lastPattern":"$lastPattern"}}"""
    }
}
