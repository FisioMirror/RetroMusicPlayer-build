package code.name.monkey.retromusic.network.transfer

import code.name.monkey.retromusic.network.HttpClientProvider
import code.name.monkey.retromusic.network.withNetworkPolicy
import com.google.gson.JsonParser
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.net.URLEncoder

class DriveCloudApiClient(
    private val client: OkHttpClient = HttpClientProvider.forTimeouts(
        connectTimeoutSec = 15,
        readTimeoutSec = 60,
        writeTimeoutSec = 120
    ).newBuilder().withNetworkPolicy().build()
) {
    fun ensureFolder(accessToken: String): String {
        val query = "name='${DriveCloudProtocol.FOLDER_NAME}' and mimeType='${DriveCloudProtocol.FOLDER_MIME_TYPE}' and trashed=false"
        val url = "${DriveCloudProtocol.API_ROOT}/files?q=${URLEncoder.encode(query, Charsets.UTF_8.name())}&fields=files(id,name)&pageSize=1"
        val existing = execute(Request.Builder().url(url).header(AUTHORIZATION, bearer(accessToken)).get().build())
        val files = JsonParser.parseString(existing).asJsonObject.getAsJsonArray("files")
        if (files != null && files.size() > 0) {
            return files.get(0).asJsonObject.get("id").asString
        }
        val created = execute(
            Request.Builder()
                .url("${DriveCloudProtocol.API_ROOT}/files")
                .header(AUTHORIZATION, bearer(accessToken))
                .header(CONTENT_TYPE, JSON)
                .post(DriveCloudProtocol.folderMetadata().toRequestBody(JSON.toMediaType()))
                .build()
        )
        return JsonParser.parseString(created).asJsonObject.get("id").asString
    }

    fun upload(
        accessToken: String,
        folderId: String,
        file: File,
        item: DriveCloudProtocol.UploadItem,
        shouldCancel: () -> Boolean = { false }
    ): String {
        checkCancelled(shouldCancel)
        val initRequest = Request.Builder()
            .url("${DriveCloudProtocol.UPLOAD_ROOT}/files?uploadType=resumable")
            .header(AUTHORIZATION, bearer(accessToken))
            .header(CONTENT_TYPE, JSON)
            .header("X-Upload-Content-Type", mimeType(file))
            .header("X-Upload-Content-Length", file.length().toString())
            .post(DriveCloudProtocol.uploadMetadata(item, folderId).toRequestBody(JSON.toMediaType()))
            .build()
        val location = executeForLocation(initRequest, shouldCancel)
        checkCancelled(shouldCancel)
        val request = Request.Builder()
            .url(location)
            .header(CONTENT_TYPE, mimeType(file))
            .put(file.asRequestBody(mimeType(file).toMediaType()))
            .build()
        return execute(request, shouldCancel)
    }

    fun listFiles(accessToken: String, folderId: String): List<DriveCloudProtocol.DriveFile> {
        val query = "'$folderId' in parents and trashed=false"
        val url = "${DriveCloudProtocol.API_ROOT}/files?q=${URLEncoder.encode(query, Charsets.UTF_8.name())}" +
            "&fields=files(id,name,size,appProperties)&pageSize=1000"
        val response = execute(
            Request.Builder().url(url).header(AUTHORIZATION, bearer(accessToken)).get().build()
        )
        return DriveCloudProtocol.parseFiles(response)
    }

    fun download(
        accessToken: String,
        fileId: String,
        output: java.io.OutputStream,
        shouldCancel: () -> Boolean = { false }
    ) {
        checkCancelled(shouldCancel)
        val request = Request.Builder()
            .url("${DriveCloudProtocol.API_ROOT}/files/$fileId?alt=media")
            .header(AUTHORIZATION, bearer(accessToken))
            .get()
            .build()
        val call = client.newCall(request)
        if (shouldCancel()) call.cancel()
        val response = call.execute()
        response.use {
            checkCancelled(shouldCancel)
            if (!response.isSuccessful) {
                throw TransferApiException(response.code, "Google Drive respondió HTTP ${response.code}")
            }
            val body = response.body ?: throw TransferApiException(-1, "Google Drive no devolvió contenido")
            body.byteStream().use { input ->
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                while (true) {
                    checkCancelled(shouldCancel)
                    val read = input.read(buffer)
                    if (read < 0) break
                    if (read > 0) output.write(buffer, 0, read)
                }
            }
            output.flush()
        }
    }

    private fun execute(request: Request, shouldCancel: () -> Boolean = { false }): String {
        checkCancelled(shouldCancel)
        val call = client.newCall(request)
        if (shouldCancel()) call.cancel()
        val response = call.execute()
        response.use {
            checkCancelled(shouldCancel)
            if (!response.isSuccessful) {
                throw TransferApiException(response.code, "Google Drive respondió HTTP ${response.code}")
            }
            return response.body?.string().orEmpty()
        }
    }

    private fun executeForLocation(request: Request, shouldCancel: () -> Boolean): String {
        checkCancelled(shouldCancel)
        val response = client.newCall(request).execute()
        response.use {
            checkCancelled(shouldCancel)
            if (!response.isSuccessful) {
                throw TransferApiException(response.code, "Google Drive respondió HTTP ${response.code}")
            }
            return response.header("Location")
                ?: throw TransferApiException(-1, "Google Drive no devolvió la sesión de subida")
        }
    }

    private fun bearer(token: String): String = "Bearer $token"

    private fun mimeType(file: File): String = when (file.extension.lowercase()) {
        "mp3" -> "audio/mpeg"
        "m4a", "mp4" -> "audio/mp4"
        "flac" -> "audio/flac"
        "ogg" -> "audio/ogg"
        "opus" -> "audio/ogg"
        "wav" -> "audio/wav"
        else -> "application/octet-stream"
    }

    private fun checkCancelled(shouldCancel: () -> Boolean) {
        if (shouldCancel()) throw TransferCancelledException()
    }

    private companion object {
        const val AUTHORIZATION = "Authorization"
        const val CONTENT_TYPE = "Content-Type"
        const val JSON = "application/json; charset=utf-8"
    }
}
