package code.name.monkey.retromusic.network.transfer

import android.bluetooth.BluetoothSocket
import android.content.Context
import androidx.documentfile.provider.DocumentFile
import code.name.monkey.retromusic.model.Song
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.File
import java.security.MessageDigest

class JamTransferRepository {
    fun send(
        socket: BluetoothSocket,
        songs: List<Song>,
        shouldCancel: () -> Boolean = { false },
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> }
    ): JamProtocol.Manifest {
        val session = JamProtocol.newSession()
        val files = songs.map { File(it.data) }
        val tracks = songs.map { song ->
            val file = File(song.data)
            require(file.isFile) { "Archivo no disponible" }
            JamProtocol.Track(
                name = file.name,
                title = song.title,
                artist = song.artistName,
                sizeBytes = file.length(),
                sha256 = sha256(file, shouldCancel)
            )
        }
        val manifest = JamProtocol.Manifest(session.id, session.token, tracks)
        val output = socket.getOutputStream()
        JamProtocol.writeFrame(output, JamProtocol.encode(manifest).toByteArray(Charsets.UTF_8))
        files.forEachIndexed { index, file ->
            if (shouldCancel()) throw TransferCancelledException()
            val track = tracks[index]
            val header = JsonObject().apply {
                addProperty("name", track.name)
                addProperty("sizeBytes", track.sizeBytes)
                addProperty("sha256", track.sha256)
            }
            JamProtocol.writeFrame(output, header.toString().toByteArray(Charsets.UTF_8))
            file.inputStream().buffered().use { input ->
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                while (true) {
                    if (shouldCancel()) throw TransferCancelledException()
                    val read = input.read(buffer)
                    if (read < 0) break
                    if (read > 0) output.write(buffer, 0, read)
                }
            }
            output.flush()
            onProgress(index + 1, files.size)
        }
        return manifest
    }

    fun receive(
        context: Context,
        socket: BluetoothSocket,
        directory: DocumentFile,
        shouldCancel: () -> Boolean = { false },
        onManifest: (JamProtocol.Manifest) -> Unit = {},
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> }
    ): JamProtocol.Manifest {
        val input = socket.getInputStream()
        val manifest = JamProtocol.decode(JamProtocol.readFrame(input).toString(Charsets.UTF_8))
        onManifest(manifest)
        manifest.tracks.forEachIndexed { index, track ->
            if (shouldCancel()) throw TransferCancelledException()
            if (directory.findFile(track.name) != null) {
                throw IllegalStateException("El archivo de destino ya existe")
            }
            val partial = directory.createFile("application/octet-stream", "${track.name}.part")
                ?: throw IllegalStateException("No se pudo crear el destino")
            try {
                val header = JsonParser.parseString(JamProtocol.readFrame(input).toString(Charsets.UTF_8)).asJsonObject
                require(header.get("name").asString == track.name) { "Manifiesto de archivo inválido" }
                require(header.get("sizeBytes").asLong == track.sizeBytes) { "Tamaño de archivo inválido" }
                require(header.get("sha256").asString == track.sha256) { "Hash de archivo inválido" }
                val digest = MessageDigest.getInstance("SHA-256")
                (context.contentResolver.openOutputStream(partial.uri)
                    ?: throw IllegalStateException("No se pudo abrir el destino")).use { output ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    var remaining = track.sizeBytes
                    while (remaining > 0) {
                        if (shouldCancel()) throw TransferCancelledException()
                        val read = input.read(buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
                        if (read < 0) throw IllegalStateException("Transferencia incompleta")
                        output.write(buffer, 0, read)
                        digest.update(buffer, 0, read)
                        remaining -= read
                    }
                }
                val actualHash = digest.digest().joinToString("") { "%02x".format(it.toInt() and 0xff) }
                require(actualHash == track.sha256) { "Hash de archivo no coincide" }
                if (!partial.renameTo(track.name)) {
                    throw IllegalStateException("No se pudo finalizar el archivo")
                }
            } catch (e: Exception) {
                partial.delete()
                throw e
            }
            onProgress(index + 1, manifest.tracks.size)
        }
        return manifest
    }

    private fun sha256(file: File, shouldCancel: () -> Boolean): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered().use { input ->
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            while (true) {
                if (shouldCancel()) throw TransferCancelledException()
                val read = input.read(buffer)
                if (read < 0) break
                if (read > 0) digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it.toInt() and 0xff) }
    }
}
