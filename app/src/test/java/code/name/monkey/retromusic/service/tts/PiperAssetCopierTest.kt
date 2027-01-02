package code.name.monkey.retromusic.service.tts

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.nio.file.Files

class PiperAssetCopierTest {
    @Test
    fun reparaAssetsCorruptosYReintentaDespuesDeUnFalloDeLectura() {
        val root = Files.createTempDirectory("piper-assets").toFile()
        try {
            val provider = FakeAssetProvider()
            val copier = PiperAssetCopier(provider, root)

            copier.copyRequiredAssets()
            assertTrue(copier.requiredAssetsArePresent())

            val model = File(root, "es_ES-davefx-medium.onnx")
            model.writeText("corrupto")
            assertFalse(copier.requiredAssetsArePresent())
            copier.copyRequiredAssets()
            assertArrayEquals(provider.bytes(MODEL), model.readBytes())

            val nested = File(root, "espeak-ng-data/lang/es")
            nested.writeText("corrupto")
            assertFalse(copier.requiredAssetsArePresent())
            copier.copyRequiredAssets()
            assertTrue(copier.requiredAssetsArePresent())

            provider.failNextOpen(TOKENS)
            try {
                copier.copyRequiredAssets()
                fail("La lectura fallida debe propagarse")
            } catch (_: IOException) {
            }
            copier.copyRequiredAssets()
            assertTrue(copier.requiredAssetsArePresent())
        } finally {
            root.deleteRecursively()
        }
    }

    private class FakeAssetProvider : PiperAssetProvider {
        private val files = mapOf(
            MODEL to "modelo".toByteArray(),
            CONFIG to "{}".toByteArray(),
            TOKENS to "tokens".toByteArray(),
            DATA to "es".toByteArray(),
            NESTED to "nested".toByteArray()
        )
        private var failedTokenReads = 0

        fun bytes(path: String): ByteArray = files.getValue(path)

        fun failNextOpen(path: String) {
            if (path == TOKENS) failedTokenReads = 2
        }

        override fun list(path: String): Array<String>? {
            val prefix = if (path.endsWith("/")) path else "$path/"
            val children = files.keys.mapNotNull { key ->
                if (!key.startsWith(prefix)) return@mapNotNull null
                key.removePrefix(prefix).substringBefore('/').takeIf(String::isNotEmpty)
            }.toSet()
            return when {
                files.containsKey(path) -> emptyArray()
                children.isEmpty() -> null
                else -> children.toTypedArray()
            }
        }

        override fun open(path: String): InputStream {
            if (path == TOKENS && failedTokenReads > 0) {
                failedTokenReads--
                throw IOException("fallo temporal")
            }
            return ByteArrayInputStream(files[path] ?: throw IOException("asset inexistente: $path"))
        }

        private companion object {
            const val MODEL = "piper/es_ES-davefx-medium.onnx"
            const val CONFIG = "piper/es_ES-davefx-medium.onnx.json"
            const val TOKENS = "piper/tokens.txt"
            const val DATA = "piper/espeak-ng-data/es_dict"
            const val NESTED = "piper/espeak-ng-data/lang/es"
        }
    }

    private companion object {
        const val MODEL = "piper/es_ES-davefx-medium.onnx"
        const val TOKENS = "piper/tokens.txt"
    }
}
