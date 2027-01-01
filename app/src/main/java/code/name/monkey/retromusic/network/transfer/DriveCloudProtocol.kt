package code.name.monkey.retromusic.network.transfer

import com.google.gson.JsonObject
object DriveCloudProtocol {
    const val SCOPE = "https://www.googleapis.com/auth/drive.file"
    const val API_ROOT = "https://www.googleapis.com/drive/v3"
    const val UPLOAD_ROOT = "https://www.googleapis.com/upload/drive/v3"
    const val FOLDER_NAME = "RetroMusicPlayer"
    const val FOLDER_MIME_TYPE = "application/vnd.google-apps.folder"

    data class UploadItem(
        val name: String,
        val sizeBytes: Long,
        val sha256: String
    )

    fun uploadName(value: String): String {
        val name = value.replace('\\', '/').substringAfterLast('/').trim()
            .replace('/', '_')
        return name.ifBlank { "audio" }
    }

    fun folderMetadata(name: String = FOLDER_NAME): String = JsonObject().apply {
        addProperty("name", name)
        addProperty("mimeType", FOLDER_MIME_TYPE)
    }.toString()

    fun uploadMetadata(item: UploadItem, folderId: String): String = JsonObject().apply {
        addProperty("name", uploadName(item.name))
        add("parents", com.google.gson.JsonArray().apply { add(folderId) })
        add("appProperties", JsonObject().apply {
            addProperty("retromusic_sha256", item.sha256)
        })
    }.toString()
}
