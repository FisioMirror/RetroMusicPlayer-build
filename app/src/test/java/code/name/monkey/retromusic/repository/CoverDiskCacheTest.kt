package code.name.monkey.retromusic.repository

import android.app.Application
import code.name.monkey.retromusic.network.DownloadedImage
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

/** I5 — caché binaria de portadas con TTL: persistencia, expiración, topes y limpieza. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class CoverDiskCacheTest {

    private lateinit var root: File
    private var fakeNow = 1_700_000_000_000L

    @Before
    fun setUp() {
        root = File(RuntimeEnvironment.getApplication().filesDir, "cover-cache-test-${System.nanoTime()}")
    }

    @After
    fun tearDown() {
        root.deleteRecursively()
    }

    private fun newCache(
        ttlMillis: Long = 1000L,
        maxEntries: Int = CoverDiskCache.MAX_ENTRIES,
        maxBytes: Long = CoverDiskCache.MAX_BYTES
    ) = CoverDiskCache(
        root = root,
        ttlMillis = ttlMillis,
        maxEntries = maxEntries,
        maxBytes = maxBytes,
        now = { fakeNow }
    )

    @Test
    fun guardaYDevuelveBytesYMime() {
        val cache = newCache()
        val bytes = byteArrayOf(1, 2, 3, 4)
        cache.put("https://img.example/cover.jpg", DownloadedImage(bytes, "image/jpeg"))

        val cached = cache.get("https://img.example/cover.jpg")
        assertNotNull(cached)
        assertTrue(bytes.contentEquals(cached!!.bytes))
        assertEquals("image/jpeg", cached.mimeType)
    }

    @Test
    fun entradaExpiradaSeBorraYDevuelveNull() {
        val cache = newCache(ttlMillis = 1000L)
        cache.put("https://img.example/old.png", DownloadedImage(byteArrayOf(9, 9), "image/png"))
        fakeNow += 1001L

        assertNull(cache.get("https://img.example/old.png"))
        assertTrue(root.listFiles().orEmpty().none { it.name.endsWith(".bin") || it.name.endsWith(".meta") })
    }

    @Test
    fun purgeExpiredLimpiaTemporalesHuerfanosYSoloExpiradas() {
        val cache = newCache(ttlMillis = 1000L)
        cache.put("https://img.example/ok.jpg", DownloadedImage(byteArrayOf(1), "image/jpeg"))
        fakeNow += 500L
        cache.put("https://img.example/soon.jpg", DownloadedImage(byteArrayOf(2), "image/jpeg"))
        File(root, "huerfano.bin.tmp").writeBytes(byteArrayOf(3))

        fakeNow += 600L // la primera expiró (1500 > 1000), la segunda aún no (1100 < 1600)
        cache.purgeExpired()

        assertNull(cache.get("https://img.example/ok.jpg"))
        assertNotNull(cache.get("https://img.example/soon.jpg"))
        assertFalse(File(root, "huerfano.bin.tmp").exists())
    }

    @Test
    fun respetaTopeDeEntradas() {
        val cache = newCache(maxEntries = 2)
        cache.put("https://img.example/a.jpg", DownloadedImage(byteArrayOf(1), "image/jpeg"))
        fakeNow += 1
        cache.put("https://img.example/b.jpg", DownloadedImage(byteArrayOf(2), "image/jpeg"))
        fakeNow += 1
        cache.put("https://img.example/c.jpg", DownloadedImage(byteArrayOf(3), "image/jpeg"))

        val bins = root.listFiles().orEmpty().filter { it.name.endsWith(".bin") }
        assertEquals(2, bins.size)
    }

    @Test
    fun clearBorraTodoYNoFallaSiEstaVacio() {
        val cache = newCache()
        cache.put("https://img.example/a.jpg", DownloadedImage(byteArrayOf(1), "image/jpeg"))
        cache.clear()
        assertNull(cache.get("https://img.example/a.jpg"))
        cache.clear()
        assertTrue(root.isDirectory)
    }
}
