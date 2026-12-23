package code.name.monkey.retromusic.repository

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pruebas puras de [selectEvictions] (decisión de evicción). Sin disco, sin corrutinas, JUnit 4. */
class MetadataDiskCacheEvictionTest {

    private val now = 1_700_000_000_000L

    private fun entry(key: String, writtenAt: Long, expiresAt: Long) = CachedEntry(key, writtenAt, expiresAt)

    @Test
    fun bajoElTopeNoExpulsaNada() {
        val entries = listOf(
            entry("a", 100, now + 1000),
            entry("b", 200, now + 1000)
        )
        assertEquals(emptyList<String>(), selectEvictions(entries, 5, now))
    }

    @Test
    fun exactamenteElTopeNoExpulsaNada() {
        val entries = listOf(
            entry("a", 100, now + 1000),
            entry("b", 200, now + 1000),
            entry("c", 300, now + 1000)
        )
        assertEquals(emptyList<String>(), selectEvictions(entries, 3, now))
    }

    @Test
    fun sobreElTopeExpulsaLasMasAntiguas() {
        val entries = listOf(
            entry("nuevo", 500, now + 1000),
            entry("viejo", 100, now + 1000),
            entry("medio", 300, now + 1000)
        )
        assertEquals(listOf("viejo", "medio"), selectEvictions(entries, 1, now))
    }

    @Test
    fun expulsaPrimeroLasExpiradasInclusoSiSonMasNuevas() {
        val entries = listOf(
            entry("validaVieja", 100, now + 1000),   // válida, más vieja
            entry("expiradaNueva", 900, now - 1000)   // expirada, más nueva
        )
        val evict = selectEvictions(entries, 1, now)
        assertEquals(1, evict.size)
        assertTrue(evict.contains("expiradaNueva"))
        assertFalse(evict.contains("validaVieja"))
    }

    @Test
    fun esDeterministaMismoInputMismoOutput() {
        val entries = listOf(
            entry("a", 100, now + 1000),
            entry("b", 200, now + 1000),
            entry("c", 300, now - 500),
            entry("d", 400, now + 1000)
        )
        assertEquals(selectEvictions(entries, 2, now), selectEvictions(entries, 2, now))
    }

    @Test
    fun topeCeroExpulsaTodo() {
        val entries = listOf(
            entry("a", 100, now + 1000),
            entry("b", 200, now + 1000),
            entry("c", 300, now + 1000)
        )
        val evict = selectEvictions(entries, 0, now)
        assertEquals(3, evict.size)
        assertTrue(evict.containsAll(listOf("a", "b", "c")))
    }

    @Test
    fun mismoTimestampDesempateEstablePorKey() {
        val entries = listOf(
            entry("b", 100, now + 1000),
            entry("a", 100, now + 1000),
            entry("c", 100, now + 1000)
        )
        // mismo writtenAt -> se evictan en orden alfabético de key
        assertEquals(listOf("a", "b"), selectEvictions(entries, 1, now))
    }

    @Test
    fun expiraEnAhoraSeConsideraValida() {
        val entries = listOf(
            entry("limite", 100, now) // expiresAt == now: no expirada aún
        )
        assertEquals(emptyList<String>(), selectEvictions(entries, 1, now))
    }

    @Test
    fun topeMayorQueEntradasNoExpulsa() {
        val entries = listOf(
            entry("a", 100, now + 1000),
            entry("b", 200, now + 1000)
        )
        assertEquals(emptyList<String>(), selectEvictions(entries, 10, now))
    }

    @Test
    fun expiradasSeOrdenanPorExpiresAt() {
        val entries = listOf(
            entry("tarde", 100, now - 100),
            entry("temprano", 200, now - 9000),
            entry("valida", 300, now + 1000)
        )
        // 2 expiradas, cap 1: se evictan las 2 expiradas (primero la de expiresAt menor)
        val evict = selectEvictions(entries, 1, now)
        assertEquals(2, evict.size)
        assertEquals("temprano", evict.first())
        assertEquals("tarde", evict.last())
        assertFalse(evict.contains("valida"))
    }
}
