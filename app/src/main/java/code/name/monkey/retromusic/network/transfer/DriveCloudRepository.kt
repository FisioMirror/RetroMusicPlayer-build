package code.name.monkey.retromusic.network.transfer

import android.content.Context
import androidx.documentfile.provider.DocumentFile
import java.io.File
import java.io.FilterOutputStream
import java.security.MessageDigest

class DriveCloudRepository(
    private val api: DriveCloudApiClient = DriveCloudApiClient()
) {
    fun ensureFolder(accessToken: String): String = api.ensureFolder(accessToken)

    fun uploadFiles(
        accessToken: String,
        files: List<File>,
        shouldCancel: () -> Boolean = { false },
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> }
    ): Int {
        if (shouldCancel()) throw TransferCancelledException()
        val folderId = api.ensureFolder(accessToken)
        var uploaded = 0
        files.forEachIndexed { index, file ->
            if (shouldCancel()) throw TransferCancelledException()
            require(file.isFile) { "Archivo no disponible" }
            val item = DriveCloudProtocol.UploadItem(
                name = file.name,
                sizeBytes = file.length(),
                sha256 = sha256(file)
            )
            api.upload(accessToken, folderId, file, item, shouldCancel)
            uploaded += 1
            onProgress(index + 1, files.size)
        }
        return uploaded
    }

    fun downloadFiles(
        context: Context,
        accessToken: String,
        folderId: String,
        directory: DocumentFile,
        shouldCancel: () -> Boolean = { false },
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> }
    ): Int {
        val files = api.listFiles(accessToken, folderId)
        files.forEachIndexed { index, file ->
            if (shouldCancel()) throw TransferCancelledException()
            val partial = directory.createFile("application/octet-stream", "${file.name}.part")
                ?: throw IllegalStateException("No se pudo crear el destino")
            val digest = MessageDigest.getInstance("SHA-256")
            var downloaded = 0L
            val output = context.contentResolver.openOutputStream(partial.uri)
                ?: throw IllegalStateException("No se pudo abrir el destino")
            output.use { target ->
                val digestOutput = object : FilterOutputStream(target) {
                    override fun write(value: Int) {
                        out.write(value)
                        digest.update(value.toByte())
                        downloaded += 1
                    }

                    override fun write(buffer: ByteArray, offset: Int, length: Int) {
                        out.write(buffer, offset, length)
                        digest.update(buffer, offset, length)
                        downloaded += length
                    }
                }
                api.download(accessToken, file.id, digestOutput, shouldCancel)
            }
            if (file.sizeBytes > 0L && downloaded != file.sizeBytes) {
                throw IllegalStateException("Tamaño de archivo no coincide")
            }
            val actualHash = digest.digest().joinToString("") { "%02x".format(it.toInt() and 0xff) }
            if (!file.sha256.isNullOrBlank() && actualHash != file.sha256) {
                throw IllegalStateException("Hash de archivo no coincide")
            }
            if (!partial.renameTo(file.name)) {
                throw IllegalStateException("No se pudo finalizar el archivo")
            }
            onProgress(index + 1, files.size)
        }
        return files.size
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered().use { input ->
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                if (read > 0) digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it.toInt() and 0xff) }
    }
}
