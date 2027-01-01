package code.name.monkey.retromusic.network.transfer

import java.io.File
import java.security.MessageDigest

class DriveCloudRepository(
    private val api: DriveCloudApiClient = DriveCloudApiClient()
) {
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
