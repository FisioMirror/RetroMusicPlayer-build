package code.name.monkey.retromusic.network.transfer

import code.name.monkey.retromusic.model.Song
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.security.SecureRandom
import java.text.Normalizer
import java.util.Base64
import java.util.UUID

object JamProtocol {
    const val VERSION = 1
    const val MAX_FRAME_BYTES = 1_000_000
    const val SERVICE_NAME = "RetroMusicJam"
    val SERVICE_UUID: UUID = UUID.fromString("7f3f2f30-6f4d-4f3f-9f4f-3f6f4f3f6f31")

    data class Session(val id: String, val token: String)

    data class Track(
        val name: String,
        val title: String,
        val artist: String,
        val sizeBytes: Long,
        val sha256: String
    )

    data class Manifest(
        val sessionId: String,
        val token: String,
        val tracks: List<Track>
    )

    fun newSession(): Session {
        val random = SecureRandom()
        val id = ByteArray(16).also(random::nextBytes)
        val token = ByteArray(32).also(random::nextBytes)
        return Session(
            id = Base64.getUrlEncoder().withoutPadding().encodeToString(id),
            token = Base64.getUrlEncoder().withoutPadding().encodeToString(token)
        )
    }

    fun encode(manifest: Manifest): String {
        require(manifest.sessionId.isNotBlank() && manifest.token.isNotBlank())
        require(manifest.tracks.size <= 500)
        return JsonObject().apply {
            addProperty("version", VERSION)
            addProperty("sessionId", manifest.sessionId)
            addProperty("token", manifest.token)
            add("tracks", JsonArray().apply {
                manifest.tracks.forEach { track ->
                    validateTrack(track)
                    add(JsonObject().apply {
                        addProperty("name", safeName(track.name))
                        addProperty("title", track.title)
                        addProperty("artist", track.artist)
                        addProperty("sizeBytes", track.sizeBytes)
                        addProperty("sha256", track.sha256)
                    })
                }
            })
        }.toString()
    }

    fun decode(value: String): Manifest {
        val root = JsonParser.parseString(value).asJsonObject
        require(root.get("version").asInt == VERSION) { "Versión de Jam no soportada" }
        val tracks = root.getAsJsonArray("tracks").map { element ->
            val track = element.asJsonObject
            Track(
                name = safeName(track.get("name").asString),
                title = track.get("title").asString,
                artist = track.get("artist").asString,
                sizeBytes = track.get("sizeBytes").asLong,
                sha256 = track.get("sha256").asString
            )
        }
        require(tracks.size <= 500) { "Manifiesto de Jam demasiado grande" }
        tracks.forEach(::validateTrack)
        val sessionId = root.get("sessionId")?.asString.orEmpty()
        val token = root.get("token")?.asString.orEmpty()
        require(sessionId.isNotBlank() && token.isNotBlank()) { "Sesión de Jam inválida" }
        return Manifest(
            sessionId = sessionId,
            token = token,
            tracks = tracks
        )
    }

    fun writeFrame(output: OutputStream, payload: ByteArray) {
        require(payload.isNotEmpty() && payload.size <= MAX_FRAME_BYTES)
        DataOutputStream(output).apply {
            writeInt(payload.size)
            write(payload)
            flush()
        }
    }

    fun readFrame(input: InputStream): ByteArray {
        val data = DataInputStream(input)
        val size = data.readInt()
        require(size in 1..MAX_FRAME_BYTES) { "Frame de Jam inválido" }
        return ByteArray(size).also { data.readFully(it) }
    }

    fun matchingSongs(local: List<Song>, incoming: List<Track>): List<Song> {
        val result = mutableListOf<Song>()
        incoming.forEach { track ->
            val match = local.firstOrNull { song ->
                normalize(song.title) == normalize(track.title) &&
                    normalize(song.artistName) == normalize(track.artist)
            }
            if (match != null && result.none { it.id == match.id }) result += match
        }
        return result
    }

    private fun validateTrack(track: Track) {
        require(track.sizeBytes >= 0L) { "Tamaño de pista inválido" }
        require(track.sha256.matches(Regex("[0-9a-fA-F]{64}"))) { "Hash de pista inválido" }
    }

    private fun safeName(value: String): String {
        val name = value.replace('\\', '/').substringAfterLast('/').trim()
        require(name.isNotBlank() && !name.contains("..")) { "Nombre de archivo inválido" }
        return name
    }

    private fun normalize(value: String): String {
        val decomposed = Normalizer.normalize(value.lowercase(), Normalizer.Form.NFD)
        return decomposed.replace(Regex("\\p{M}"), "")
            .replace(Regex("[^a-z0-9]+"), " ")
            .trim()
    }
}
