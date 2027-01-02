package code.name.monkey.retromusic.helper

import android.content.Context
import android.os.Environment
import code.name.monkey.retromusic.BuildConfig
import code.name.monkey.retromusic.R
import code.name.monkey.retromusic.repository.AppActivityKind
import code.name.monkey.retromusic.repository.AppActivityRepository
import code.name.monkey.retromusic.db.DjAudioFeaturesDao
import code.name.monkey.retromusic.db.PlaylistEntity
import code.name.monkey.retromusic.db.toSongEntity
import code.name.monkey.retromusic.extensions.showToast
import code.name.monkey.retromusic.extensions.zipOutputStream
import code.name.monkey.retromusic.helper.BackupContent.*
import code.name.monkey.retromusic.lyrics.provider.LyricsTranslationStore
import code.name.monkey.retromusic.model.Song
import code.name.monkey.retromusic.model.ruleplaylist.RulePlaylist
import code.name.monkey.retromusic.providers.BlacklistStore
import code.name.monkey.retromusic.repository.Repository
import code.name.monkey.retromusic.repository.RulePlaylistStore
import code.name.monkey.retromusic.repository.SongRepository
import code.name.monkey.retromusic.service.tagflow.TagBackupRepository
import code.name.monkey.retromusic.util.getExternalStoragePublicDirectory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import java.io.File
import java.io.InputStream
import java.text.SimpleDateFormat
import java.util.*
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream

object BackupHelper : KoinComponent {
    private val repository by inject<Repository>()
    private val songRepository by inject<SongRepository>()
    private val tagBackupRepository by inject<TagBackupRepository>()
    private val rulePlaylistStore by inject<RulePlaylistStore>()
    private val translationStore by inject<LyricsTranslationStore>()
    private val featuresDao by inject<DjAudioFeaturesDao>()
    private val activityRepository by inject<AppActivityRepository>()

    suspend fun createBackup(context: Context, name: String) {
        try {
            val backupFile =
                File(getBackupRoot(), name + APPEND_EXTENSION)
            if (backupFile.parentFile?.exists() != true) {
                backupFile.parentFile?.mkdirs()
            }
            val zipItems = mutableListOf<ZipItem>()
            zipItems.addAll(getPlaylistZipItems(context))
            zipItems.addAll(getSettingsZipItems(context))
            getUserImageZipItems(context)?.let { zipItems.addAll(it) }
            zipItems.addAll(getCustomArtistZipItems(context))
            zipItems.addAll(getDataZipItems(context))
            zipAll(context, zipItems, backupFile)
            // Clean Cache Playlist Directory
            File(context.filesDir, PLAYLISTS_PATH).deleteRecursively()
            File(context.filesDir, BACKUP_DATA_PATH).deleteRecursively()
            recordActivity(AppActivityKind.BACKUP_COMPLETED)
        } catch (e: Exception) {
            recordActivity(AppActivityKind.BACKUP_FAILED)
            throw e
        }
    }

    /** UX1: registra el resultado del backup sin incluir nombre de archivo ni datos privados. */
    private suspend fun recordActivity(kind: AppActivityKind) {
        try {
            activityRepository.record(kind)
        } catch (_: Exception) {
            // La bandeja de actividad nunca debe romper el backup.
        }
    }

    /**
     * G7 — Datos ampliados del backup: etiquetas de tags, features de DJ IA, listas por reglas,
     * traducciones de letras y lista negra. Cada bloque es opcional: si uno falla, el backup
     * sigue con el resto. Nunca entra el baúl privado (Regla 8: filtros en cada bloque).
     */
    private suspend fun getDataZipItems(context: Context): List<ZipItem> =
        withContext(Dispatchers.IO) {
            val folder = File(context.filesDir, BACKUP_DATA_PATH)
            folder.deleteRecursively()
            folder.mkdirs()
            val items = mutableListOf<ZipItem>()

            fun writeText(name: String, content: String) {
                runCatching {
                    val file = File(folder, name)
                    file.writeText(content, Charsets.UTF_8)
                    if (file.exists()) {
                        items.add(ZipItem(file.absolutePath, DATA_PATH.child(name)))
                    }
                }
            }

            runCatching {
                val tagsFile = File(folder, DATA_TAGS_FILE)
                tagBackupRepository.exportToFile(context, tagsFile, repository.allSongs())
                if (tagsFile.exists()) {
                    items.add(ZipItem(tagsFile.absolutePath, DATA_PATH.child(DATA_TAGS_FILE)))
                }
            }
            runCatching {
                writeText(
                    DATA_FEATURES_FILE,
                    BackupDataCodec.encodeFeatures(featuresDao.getAll())
                )
            }
            runCatching {
                writeText(DATA_RULES_FILE, RulePlaylist.listToJson(rulePlaylistStore.all()))
            }
            runCatching {
                writeText(DATA_TRANSLATIONS_FILE, translationStore.exportJson())
            }
            runCatching {
                writeText(
                    DATA_BLACKLIST_FILE,
                    BackupDataCodec.encodePaths(BlacklistStore.getInstance(context).paths)
                )
            }
            items
        }

    private suspend fun zipAll(context: Context, zipItems: List<ZipItem>, backupFile: File) =
        withContext(Dispatchers.IO) {
            runCatching {
                backupFile.outputStream().buffered().zipOutputStream().use { out ->
                    for (zipItem in zipItems) {
                        File(zipItem.filePath).inputStream().buffered().use { origin ->
                            val entry = ZipEntry(zipItem.zipPath)
                            out.putNextEntry(entry)
                            origin.copyTo(out)
                        }
                    }
                }
            }.onFailure {
                withContext(Dispatchers.Main) {
                    context.showToast(R.string.error_create_backup)
                }
            }.onSuccess {
                withContext(Dispatchers.Main) {
                    context.showToast(R.string.message_backup_create_success)
                }
            }
        }

    private suspend fun getPlaylistZipItems(context: Context): List<ZipItem> {
        val playlistZipItems = mutableListOf<ZipItem>()
        // Cache Playlist files in App storage
        val playlistFolder = File(context.filesDir, PLAYLISTS_PATH)
        if (!playlistFolder.exists()) {
            playlistFolder.mkdirs()
        }
        for (playlist in repository.fetchPlaylistWithSongs()) {
            runCatching {
                M3UWriter.writeIO(playlistFolder, playlist)
            }.onSuccess { playlistFile ->
                if (playlistFile.exists()) {
                    playlistZipItems.add(
                        ZipItem(
                            playlistFile.absolutePath,
                            PLAYLISTS_PATH.child(playlistFile.name)
                        )
                    )
                }
            }
        }
        return playlistZipItems
    }

    private fun getSettingsZipItems(context: Context): List<ZipItem> {
        val sharedPrefPath = File(context.filesDir.parentFile, "shared_prefs")
        return listOf(
            "${BuildConfig.APPLICATION_ID}_preferences.xml", // App settings pref path
            "$THEME_PREFS_KEY_DEFAULT.xml"  // appthemehelper pref path
        ).map {
            ZipItem(File(sharedPrefPath, it).absolutePath, SETTINGS_PATH.child(it))
        }
    }

    private fun getUserImageZipItems(context: Context): List<ZipItem>? {
        return context.filesDir.listFiles { _, name ->
            name.endsWith(".jpg")
        }?.map {
            ZipItem(it.absolutePath, IMAGES_PATH.child(it.name))
        }
    }

    private fun getCustomArtistZipItems(context: Context): List<ZipItem> {
        val zipItemList = mutableListOf<ZipItem>()
        val sharedPrefPath = File(context.filesDir.parentFile, "shared_prefs")

        zipItemList.addAll(
            File(context.filesDir, "custom_artist_images")
                .listFiles()?.map {
                    ZipItem(
                        it.absolutePath,
                        CUSTOM_ARTISTS_PATH.child("custom_artist_images").child(it.name)
                    )
                }?.toList() ?: listOf()
        )
        File(sharedPrefPath, "custom_artist_image.xml").let {
            if (it.exists()) {
                zipItemList.add(
                    ZipItem(
                        it.absolutePath,
                        CUSTOM_ARTISTS_PATH.child("prefs").child("custom_artist_image.xml")
                    )
                )
            }
        }
        return zipItemList
    }

    suspend fun restoreBackup(
        context: Context,
        inputStream: InputStream?,
        contents: List<BackupContent>
    ) {
        withContext(Dispatchers.IO) {
            ZipInputStream(inputStream).use {
                var entry = it.nextEntry
                while (entry != null) {
                    if (entry.isPlaylistEntry() && contents.contains(PLAYLISTS)) {
                        restorePlaylists(it, entry)
                    } else if (entry.isPreferenceEntry() && contents.contains(SETTINGS)) {
                        restorePreferences(context, it, entry)
                    } else if (entry.isImageEntry() && contents.contains(USER_IMAGES)) {
                        restoreImages(context, it, entry)
                    } else if (entry.isCustomArtistEntry() && contents.contains(CUSTOM_ARTIST_IMAGES)) {
                        if (entry.isCustomArtistPrefEntry()) {
                            restoreCustomArtistPrefs(context, it, entry)
                        } else if (entry.isCustomArtistImageEntry()) {
                            restoreCustomArtistImages(context, it, entry)
                        }
                    } else if (entry.isDataEntry()) {
                        restoreDataEntry(context, it, entry.name, contents)
                    }
                    entry = it.nextEntry
                }
            }
            withContext(Dispatchers.Main) {
                context.showToast(R.string.message_restore_success)
            }
        }
    }

    /** G7 — Restaura un bloque de datos ampliados según el nombre de la entrada del ZIP. */
    private suspend fun restoreDataEntry(
        context: Context,
        zipIn: ZipInputStream,
        entryName: String,
        contents: List<BackupContent>
    ) {
        val text = zipIn.readBytes().toString(Charsets.UTF_8)
        val name = entryName.substringAfterLast(File.separator)
        when (name) {
            DATA_TAGS_FILE -> if (contents.contains(TAGS)) {
                runCatching { tagBackupRepository.importFromText(context, text) }
            }
            DATA_FEATURES_FILE -> if (contents.contains(DJ_FEATURES)) {
                runCatching {
                    val features = BackupDataCodec.decodeFeatures(text)
                    if (features.isNotEmpty()) featuresDao.upsertAll(features)
                }
            }
            DATA_RULES_FILE -> if (contents.contains(RULE_PLAYLISTS)) {
                runCatching { rulePlaylistStore.replaceAll(RulePlaylist.listFromJson(text)) }
            }
            DATA_TRANSLATIONS_FILE -> if (contents.contains(TRANSLATIONS)) {
                runCatching { translationStore.importJson(text) }
            }
            DATA_BLACKLIST_FILE -> if (contents.contains(BLACKLIST)) {
                runCatching {
                    val blacklist = BlacklistStore.getInstance(context)
                    BackupDataCodec.decodePaths(text).forEach { path ->
                        blacklist.addPath(File(path))
                    }
                }
            }
        }
    }

    private fun restoreImages(context: Context, zipIn: ZipInputStream, zipEntry: ZipEntry) {
        val file = File(
            context.filesDir.path, zipEntry.getFileName()
        )
        file.outputStream().buffered().use { bos ->
            zipIn.copyTo(bos)
        }
    }

    private fun restorePreferences(context: Context, zipIn: ZipInputStream, zipEntry: ZipEntry) {
        val file = File(
            context.filesDir.parent!! + File.separator + "shared_prefs" + File.separator + zipEntry.getFileName()
        )
        if (file.exists()) {
            file.delete()
        }
        file.outputStream().buffered().use { bos ->
            zipIn.copyTo(bos)
        }
    }

    private suspend fun restorePlaylists(
        zipIn: ZipInputStream,
        zipEntry: ZipEntry
    ) {
        val playlistName = zipEntry.getFileName().substringBeforeLast(".")
        val songs = mutableListOf<Song>()

        // Get songs from m3u playlist files
        zipIn.bufferedReader().lineSequence().forEach { line ->
            if (line.startsWith(File.separator)) {
                if (File(line).exists()) {
                    songs.addAll(songRepository.songsByFilePath(line))
                }
            }
        }
        val playlistEntity = repository.checkPlaylistExists(playlistName).firstOrNull()
        if (playlistEntity != null) {
            val songEntities = songs.map {
                it.toSongEntity(playlistEntity.playListId)
            }
            repository.insertSongs(songEntities)
        } else {
            val playListId = repository.createPlaylist(PlaylistEntity(playlistName = playlistName))
            val songEntities = songs.map {
                it.toSongEntity(playListId)
            }
            repository.insertSongs(songEntities)
        }
    }

    private fun restoreCustomArtistImages(
        context: Context,
        zipIn: ZipInputStream,
        zipEntry: ZipEntry
    ) {
        val parentFolder = File(context.filesDir, "custom_artist_images")

        if (!parentFolder.exists()) {
            parentFolder.mkdirs()
        }
        val file = File(
            parentFolder,
            zipEntry.getFileName()
        )
        file.outputStream().buffered()
            .use { bos ->
                zipIn.copyTo(bos)
            }
    }

    private fun restoreCustomArtistPrefs(
        context: Context,
        zipIn: ZipInputStream,
        zipEntry: ZipEntry
    ) {
        val file =
            File(context.filesDir.parentFile, "shared_prefs".child(zipEntry.getFileName()))
        file.outputStream().buffered().use { bos ->
            zipIn.copyTo(bos)
        }
    }

    fun getBackupRoot(): File {
        return File(
            getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS),
            "RetroMusic/Backups"
        )
    }

    const val BACKUP_EXTENSION = "rmbak"
    const val APPEND_EXTENSION = ".$BACKUP_EXTENSION"
    private const val PLAYLISTS_PATH = "Playlists"
    private const val SETTINGS_PATH = "prefs"
    private const val IMAGES_PATH = "userImages"
    private const val CUSTOM_ARTISTS_PATH = "artistImages"
    private const val BACKUP_DATA_PATH = "BackupData"
    private const val DATA_PATH = "data"
    private const val DATA_TAGS_FILE = "tags.json"
    private const val DATA_FEATURES_FILE = "dj_features.json"
    private const val DATA_RULES_FILE = "rule_playlists.json"
    private const val DATA_TRANSLATIONS_FILE = "translations.json"
    private const val DATA_BLACKLIST_FILE = "blacklist.json"
    private const val THEME_PREFS_KEY_DEFAULT = "[[kabouzeid_app-theme-helper]]"

    private fun ZipEntry.isDataEntry(): Boolean {
        return name.startsWith(DATA_PATH + File.separator) || name.startsWith("$DATA_PATH/")
    }

    private fun ZipEntry.isPlaylistEntry(): Boolean {
        return name.startsWith(PLAYLISTS_PATH)
    }

    private fun ZipEntry.isPreferenceEntry(): Boolean {
        return name.startsWith(SETTINGS_PATH)
    }

    private fun ZipEntry.isImageEntry(): Boolean {
        return name.startsWith(IMAGES_PATH)
    }

    private fun ZipEntry.isCustomArtistEntry(): Boolean {
        return name.startsWith(CUSTOM_ARTISTS_PATH)
    }

    private fun ZipEntry.isCustomArtistImageEntry(): Boolean {
        return name.startsWith(CUSTOM_ARTISTS_PATH) && name.contains("custom_artist_images")
    }

    private fun ZipEntry.isCustomArtistPrefEntry(): Boolean {
        return name.startsWith(CUSTOM_ARTISTS_PATH) && name.contains("prefs")
    }

    private fun ZipEntry.getFileName(): String {
        return name.substring(name.lastIndexOf(File.separator) + 1)
    }

    fun getTimeStamp(): String {
        return SimpleDateFormat("dd-MMM yyyy HHmmss", Locale.getDefault()).format(Date())
    }
}

data class ZipItem(val filePath: String, val zipPath: String)

fun CharSequence.sanitize(): String {
    return toString().replace("/", "_")
        .replace(":", "_")
        .replace("*", "_")
        .replace("?", "_")
        .replace("\"", "_")
        .replace("<", "_")
        .replace(">", "_")
        .replace("|", "_")
        .replace("\\", "_")
        .replace("&", "_")
}

fun String.child(child: String): String {
    return this + File.separator + child
}

enum class BackupContent {
    SETTINGS,
    USER_IMAGES,
    CUSTOM_ARTIST_IMAGES,
    PLAYLISTS,
    TAGS,
    DJ_FEATURES,
    RULE_PLAYLISTS,
    TRANSLATIONS,
    BLACKLIST
}