package code.name.monkey.retromusic.service.tts

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest

internal interface PiperAssetProvider {
    fun list(path: String): Array<String>?
    fun open(path: String): InputStream
}

internal class PiperAssetCopier(
    private val assets: PiperAssetProvider,
    private val modelDir: File
) {
    fun copyRequiredAssets() {
        copyAssetFile(MODEL_ASSET, File(modelDir, MODEL_FILE))
        copyAssetFile(MODEL_CONFIG_ASSET, File(modelDir, MODEL_CONFIG_FILE))
        copyAssetFile(TOKENS_ASSET, File(modelDir, TOKENS_FILE))
        copyAssetDirectory(DATA_ASSET, File(modelDir, DATA_DIR))
    }

    fun requiredAssetsArePresent(): Boolean = try {
        isAssetFileCurrent(MODEL_ASSET, File(modelDir, MODEL_FILE)) &&
            isAssetFileCurrent(MODEL_CONFIG_ASSET, File(modelDir, MODEL_CONFIG_FILE)) &&
            isAssetFileCurrent(TOKENS_ASSET, File(modelDir, TOKENS_FILE)) &&
            isAssetDirectoryCurrent(DATA_ASSET, File(modelDir, DATA_DIR))
    } catch (_: Exception) {
        false
    }

    private fun copyAssetDirectory(assetPath: String, destination: File) {
        if (!destination.isDirectory && !destination.mkdirs() && !destination.isDirectory) {
            throw IOException("No se pudo crear el directorio de Piper")
        }
        val children = assets.list(assetPath)
            ?: throw IOException("No se pudo leer el asset de Piper")
        if (children.isEmpty()) {
            throw IOException("El asset de Piper está vacío")
        }
        for (name in children) {
            val childAsset = "$assetPath/$name"
            val childDestination = File(destination, name)
            val grandchildren = assets.list(childAsset)
            if (!grandchildren.isNullOrEmpty()) {
                copyAssetDirectory(childAsset, childDestination)
            } else {
                copyAssetFile(childAsset, childDestination)
            }
        }
    }

    private fun copyAssetFile(assetPath: String, destination: File) {
        if (isAssetFileCurrent(assetPath, destination)) return
        val temporary = File(destination.path + ".part")
        try {
            val parent = destination.parentFile
            if (parent != null && !parent.isDirectory && !parent.mkdirs() && !parent.isDirectory) {
                throw IOException("No se pudo crear el directorio de Piper")
            }
            assets.open(assetPath).use { input ->
                FileOutputStream(temporary).use { output -> input.copyTo(output) }
            }
            if (destination.exists() && !destination.delete()) {
                throw IOException("No se pudo reemplazar el archivo de Piper")
            }
            if (!temporary.renameTo(destination)) {
                throw IOException("No se pudo instalar el archivo de Piper")
            }
        } catch (e: Exception) {
            temporary.delete()
            throw e
        }
    }

    private fun isAssetDirectoryCurrent(assetPath: String, destination: File): Boolean {
        if (!destination.isDirectory) return false
        val children = assets.list(assetPath) ?: return false
        if (children.isEmpty()) return false
        return children.all { name ->
            val childAsset = "$assetPath/$name"
            val childDestination = File(destination, name)
            val grandchildren = assets.list(childAsset)
            if (!grandchildren.isNullOrEmpty()) {
                isAssetDirectoryCurrent(childAsset, childDestination)
            } else {
                isAssetFileCurrent(childAsset, childDestination)
            }
        }
    }

    private fun isAssetFileCurrent(assetPath: String, destination: File): Boolean {
        if (!destination.isFile) return false
        return try {
            val expected = assets.open(assetPath).use(::sha256)
            val actual = destination.inputStream().use(::sha256)
            MessageDigest.isEqual(expected, actual)
        } catch (_: Exception) {
            false
        }
    }

    private fun sha256(input: InputStream): ByteArray {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            if (read > 0) digest.update(buffer, 0, read)
        }
        return digest.digest()
    }

    private companion object {
        const val MODEL_ASSET = "piper/es_ES-davefx-medium.onnx"
        const val MODEL_CONFIG_ASSET = "piper/es_ES-davefx-medium.onnx.json"
        const val TOKENS_ASSET = "piper/tokens.txt"
        const val DATA_ASSET = "piper/espeak-ng-data"
        const val MODEL_FILE = "es_ES-davefx-medium.onnx"
        const val MODEL_CONFIG_FILE = "es_ES-davefx-medium.onnx.json"
        const val TOKENS_FILE = "tokens.txt"
        const val DATA_DIR = "espeak-ng-data"
    }
}
