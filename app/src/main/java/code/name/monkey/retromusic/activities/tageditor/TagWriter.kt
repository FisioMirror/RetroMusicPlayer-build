package code.name.monkey.retromusic.activities.tageditor

import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.annotation.RequiresApi
import code.name.monkey.retromusic.R
import code.name.monkey.retromusic.extensions.showToast
import code.name.monkey.retromusic.misc.UpdateToastMediaScannerCompletionListener
import code.name.monkey.retromusic.model.AudioTagInfo
import code.name.monkey.retromusic.util.MusicUtil.createAlbumArtFile
import code.name.monkey.retromusic.util.MusicUtil.deleteAlbumArt
import code.name.monkey.retromusic.util.MusicUtil.insertAlbumArt
import code.name.monkey.retromusic.util.SyltEncoder
import code.name.monkey.retromusic.util.SyltTagCodec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import code.name.monkey.retromusic.service.vault.VaultCryptoStore
import org.jaudiotagger.audio.AudioFileIO
import org.jaudiotagger.audio.exceptions.CannotReadException
import org.jaudiotagger.audio.exceptions.CannotWriteException
import org.jaudiotagger.audio.exceptions.InvalidAudioFrameException
import org.jaudiotagger.audio.exceptions.ReadOnlyFileException
import org.jaudiotagger.tag.FieldDataInvalidException
import org.jaudiotagger.tag.FieldKey
import org.jaudiotagger.tag.KeyNotFoundException
import org.jaudiotagger.tag.TagException
import org.jaudiotagger.tag.images.AndroidArtwork
import org.jaudiotagger.tag.images.Artwork
import org.jaudiotagger.tag.id3.AbstractID3v2Frame
import org.jaudiotagger.tag.id3.AbstractID3v2Tag
import org.jaudiotagger.tag.id3.ID3v23Frame
import org.jaudiotagger.tag.id3.ID3v23Tag
import org.jaudiotagger.tag.id3.ID3v24Frame
import org.jaudiotagger.tag.id3.ID3v24Tag
import org.jaudiotagger.tag.id3.framebody.FrameBodyTCOP
import org.jaudiotagger.tag.id3.framebody.FrameBodyTXXX
import org.jaudiotagger.tag.vorbiscomment.VorbisCommentTag
import java.io.File
import java.io.IOException

class TagWriter {

    companion object {

        /**
         * Devuelve true si [path] apunta a un archivo del baúl privado cifrado.
         * Paths nulos/vacíos no son del baúl (false para poder contarlos como fallos aparte).
         */
        private fun isVaultFile(context: Context, path: String?): Boolean {
            if (path.isNullOrBlank()) return false
            return VaultCryptoStore.isVaultPath(context, path)
        }

        /**
         * Escribe un conjunto de campos de etiqueta en un único archivo, sin escanear medios ni mostrar toasts.
         * Se usa para restaurar/deshacer backups de solo etiquetas: solo los campos pasados se tocan
         * (un valor vacío borra el campo existente).
         * Devuelve true si se leyó, modificó y commitó el archivo sin errores.
         * Regla 8: nunca escribe en archivos del baúl privado.
         */
        suspend fun writeTagFields(context: Context, file: File, fields: Map<FieldKey, String>): Boolean =
            withContext(Dispatchers.IO) {
                val path = file.absolutePath
                if (path.isBlank() || isVaultFile(context, path)) return@withContext false
                try {
                    val audioFile = AudioFileIO.read(file)
                    val tag = audioFile.tagOrCreateAndSetDefault
                    for ((key, value) in fields) {
                        if (value.isEmpty()) {
                            tag.deleteField(key)
                        } else {
                            tag.setField(key, value)
                        }
                    }
                    audioFile.commit()
                    true
                } catch (e: Exception) {
                    Log.e("TagWriter", "No se pudieron escribir campos de tag (${e.javaClass.simpleName})")
                    false
                }
            }

        suspend fun scan(context: Context, toBeScanned: List<String?>?) {
            if (toBeScanned.isNullOrEmpty()) {
                Log.i("scan", "scan: Empty")
                context.showToast("Scan file from folder")
                return
            }
            MediaScannerConnection.scanFile(
                context,
                toBeScanned.toTypedArray(),
                null,
                withContext(Dispatchers.Main) {
                    if (context is Activity) UpdateToastMediaScannerCompletionListener(
                        context, toBeScanned
                    ) else null
                }
            )
        }

        suspend fun writeTagsToFiles(context: Context, info: AudioTagInfo): Boolean =
            withContext(Dispatchers.IO) {
                if (info.artworkReplace && info.artworkBytes == null) return@withContext false
                var writeSucceeded = true
                var artwork: Artwork? = null
                var albumArtFile: File? = null
                if (info.artworkInfo?.artwork != null) {
                    try {
                        albumArtFile = createAlbumArtFile(context).canonicalFile
                        info.artworkInfo.artwork.compress(
                            Bitmap.CompressFormat.JPEG,
                            100,
                            albumArtFile.outputStream()
                        )
                        artwork = AndroidArtwork.createArtworkFromFile(albumArtFile)
                    } catch (e: IOException) {
                        Log.e("TagWriter", "Could not prepare album artwork", e)
                        writeSucceeded = false
                    }
                }
                var wroteArtwork = false
                var deletedArtwork = false
                var replacedArtwork = false
                val filePaths = info.filePaths ?: emptyList()
                for (filePath in filePaths) {
                    if (filePath.isNullOrBlank() || isVaultFile(context, filePath)) {
                        writeSucceeded = false
                        continue
                    }
                    try {
                        val audioFile = AudioFileIO.read(File(filePath))
                        val tag = audioFile.tagOrCreateAndSetDefault
                        var lyricsChanged = false
                        if (info.fieldKeyValueMap != null) {
                            var fieldWriteFailed = false
                            for ((key, newValue) in info.fieldKeyValueMap) {
                                try {
                                    val currentValue = tag.getFirst(key)
                                    if (currentValue != newValue) {
                                        if (key == FieldKey.LYRICS) lyricsChanged = true
                                        if (newValue.isEmpty()) {
                                            tag.deleteField(key)
                                        } else {
                                            tag.setField(key, newValue)
                                        }
                                    }
                                } catch (e: FieldDataInvalidException) {
                                    Log.e("TagWriter", "Invalid value for tag field $key", e)
                                    writeSucceeded = false
                                    fieldWriteFailed = true
                                    break
                                } catch (e: KeyNotFoundException) {
                                    Log.e("TagWriter", "Unsupported tag field $key", e)
                                    writeSucceeded = false
                                    fieldWriteFailed = true
                                    break
                                } catch (e: Exception) {
                                    Log.e("TagWriter", "Could not write tag field $key", e)
                                    writeSucceeded = false
                                    fieldWriteFailed = true
                                    break
                                }
                            }
                            if (fieldWriteFailed) continue
                        }
                        // ----- ReplayGain: campos extra no-FieldKey (TXXX / Vorbis comment) -----
                        if (info.replayGainExtraValues != null) {
                            if (info.replayGainDeleteMissing) {
                                restaurarCamposReplayGain(tag, info.replayGainExtraValues)
                            } else {
                                escribirCamposReplayGain(tag, info.replayGainExtraValues)
                            }
                        }
                        if (info.extraFieldValues != null) {
                            escribirCamposExtra(
                                tag,
                                info.extraFieldValues,
                                info.extraFieldDeleteMissing
                            )
                        }
                        // ----- Letras sincronizadas: escribe/limpia SYLT solo si el texto cambió -----
                        actualizarSylt(
                            tag,
                            info.fieldKeyValueMap?.get(FieldKey.LYRICS),
                            lyricsChanged
                        )
                        if (info.artworkReplace && info.artworkBytes != null) {
                            if (!replaceArtwork(context, tag, info.artworkBytes, info.artworkMimeTypes)) {
                                writeSucceeded = false
                                continue
                            }
                            replacedArtwork = true
                            deletedArtwork = info.artworkBytes.isEmpty()
                            wroteArtwork = info.artworkBytes.isNotEmpty()
                        } else if (info.artworkInfo != null) {
                            if (info.artworkInfo.artwork == null) {
                                tag.deleteArtworkField()
                                deletedArtwork = true
                            } else if (artwork != null) {
                                tag.deleteArtworkField()
                                tag.setField(artwork)
                                wroteArtwork = true
                            }
                        }
                        audioFile.commit()
                    } catch (e: CannotReadException) {
                        Log.e("TagWriter", "Could not read audio file (${e.javaClass.simpleName})")
                        writeSucceeded = false
                    } catch (e: IOException) {
                        Log.e("TagWriter", "Could not access audio file (${e.javaClass.simpleName})")
                        writeSucceeded = false
                    } catch (e: CannotWriteException) {
                        Log.e("TagWriter", "Could not write audio file (${e.javaClass.simpleName})")
                        writeSucceeded = false
                    } catch (e: TagException) {
                        Log.e("TagWriter", "Could not update tags (${e.javaClass.simpleName})")
                        writeSucceeded = false
                    } catch (e: ReadOnlyFileException) {
                        Log.e("TagWriter", "Audio file is read-only (${e.javaClass.simpleName})")
                        writeSucceeded = false
                    } catch (e: InvalidAudioFrameException) {
                        Log.e("TagWriter", "Audio file has invalid frames (${e.javaClass.simpleName})")
                        writeSucceeded = false
                    }
                }
                if (!replacedArtwork) {
                    if (wroteArtwork) {
                        insertAlbumArt(context, info.artworkInfo!!.albumId, albumArtFile!!.path)
                    } else if (deletedArtwork) {
                        deleteAlbumArt(context, info.artworkInfo!!.albumId)
                    }
                }
                scan(context, info.filePaths)
                if (!writeSucceeded) {
                    withContext(Dispatchers.Main) {
                        context.showToast(R.string.could_not_write_tags_to_file)
                    }
                }
                writeSucceeded
            }
        @RequiresApi(Build.VERSION_CODES.R)
        suspend fun writeTagsToFilesR(context: Context, info: AudioTagInfo): List<File> =
            withContext(Dispatchers.IO) {
                if (info.artworkReplace && info.artworkBytes == null) return@withContext emptyList()
                val cacheFiles = mutableListOf<File>()
                var artwork: Artwork? = null
                var albumArtFile: File? = null

                if (info.artworkInfo?.artwork != null) {
                    try {
                        albumArtFile = createAlbumArtFile(context).canonicalFile
                        info.artworkInfo.artwork.compress(
                            Bitmap.CompressFormat.JPEG,
                            100,
                            albumArtFile.outputStream()
                        )
                        artwork = AndroidArtwork.createArtworkFromFile(albumArtFile)
                    } catch (e: IOException) {
                        Log.e("TagWriter", "Error de tags (${e.javaClass.simpleName})")
                    }
                }

                var wroteArtwork = false
                var deletedArtwork = false
                var replacedArtwork = false

                val filePaths = info.filePaths ?: emptyList()
                for (index in filePaths.indices) {
                    val filePath = filePaths[index]
                    if (filePath.isBlank() || isVaultFile(context, filePath)) {
                        continue
                    }
                    try {
                        val originFile = File(filePath)
                        val cacheFile = File(context.cacheDir, "tag-write-$index-${originFile.name}")
                        val uri = info.fileUris?.getOrNull(index)
                        val copied = if (originFile.exists() && originFile.canRead()) {
                            originFile.inputStream().use { input ->
                                cacheFile.outputStream().use { output -> input.copyTo(output) }
                            }
                            true
                        } else if (uri != null) {
                            context.contentResolver.openInputStream(uri)?.use { input ->
                                cacheFile.outputStream().use { output -> input.copyTo(output) }
                            } != null
                        } else {
                            false
                        }
                        if (!copied) {
                            Log.e("TagWriter", "Could not copy audio file for SAF-safe tag write")
                            continue
                        }
                        cacheFiles.add(cacheFile)

                        val audioFile = AudioFileIO.read(cacheFile)
                        val tag = audioFile.tagOrCreateAndSetDefault
                        var lyricsChanged = false

                        if (info.fieldKeyValueMap != null) {
                            for ((key, newValue) in info.fieldKeyValueMap) {
                                try {
                                    val currentValue = tag.getFirst(key)
                                    if (currentValue != newValue) {
                                        if (key == FieldKey.LYRICS) lyricsChanged = true
                                        if (newValue.isEmpty()) {
                                            tag.deleteField(key)
                                        } else {
                                            tag.setField(key, newValue)
                                        }
                                    }
                                } catch (e: FieldDataInvalidException) {
                                    cacheFiles.forEach { it.delete() }
                                    withContext(Dispatchers.Main) {
                                        context.showToast(R.string.could_not_write_tags_to_file)
                                    }
                                    return@withContext listOf<File>()
                                } catch (e: KeyNotFoundException) {
                                    cacheFiles.forEach { it.delete() }
                                    withContext(Dispatchers.Main) {
                                        context.showToast(R.string.could_not_write_tags_to_file)
                                    }
                                    return@withContext listOf<File>()
                                } catch (e: Exception) {
                                    Log.e("TagWriter", "Error de tags (${e.javaClass.simpleName})")
                                }
                            }
                        }
                        // ----- ReplayGain: campos extra no-FieldKey (TXXX / Vorbis comment) -----
                        if (info.replayGainExtraValues != null) {
                            if (info.replayGainDeleteMissing) {
                                restaurarCamposReplayGain(tag, info.replayGainExtraValues)
                            } else {
                                escribirCamposReplayGain(tag, info.replayGainExtraValues)
                            }
                        }
                        if (info.extraFieldValues != null) {
                            escribirCamposExtra(
                                tag,
                                info.extraFieldValues,
                                info.extraFieldDeleteMissing
                            )
                        }
                        // ----- Letras sincronizadas: escribe/limpia SYLT solo si el texto cambió -----
                        actualizarSylt(
                            tag,
                            info.fieldKeyValueMap?.get(FieldKey.LYRICS),
                            lyricsChanged
                        )
                        if (info.artworkReplace && info.artworkBytes != null) {
                            if (!replaceArtwork(context, tag, info.artworkBytes, info.artworkMimeTypes)) {
                                cacheFiles.forEach { it.delete() }
                                return@withContext listOf<File>()
                            }
                            replacedArtwork = true
                            deletedArtwork = info.artworkBytes.isEmpty()
                            wroteArtwork = info.artworkBytes.isNotEmpty()
                        } else if (info.artworkInfo != null) {
                            if (info.artworkInfo.artwork == null) {
                                tag.deleteArtworkField()
                                deletedArtwork = true
                            } else if (artwork != null) {
                                tag.deleteArtworkField()
                                tag.setField(artwork)
                                wroteArtwork = true
                            }
                        }
                        audioFile.commit()
                    } catch (e: CannotReadException) {
                        Log.e("TagWriter", "Error de tags (${e.javaClass.simpleName})")
                    } catch (e: IOException) {
                        Log.e("TagWriter", "Error de tags (${e.javaClass.simpleName})")
                    } catch (e: CannotWriteException) {
                        Log.e("TagWriter", "Error de tags (${e.javaClass.simpleName})")
                    } catch (e: TagException) {
                        Log.e("TagWriter", "Error de tags (${e.javaClass.simpleName})")
                    } catch (e: ReadOnlyFileException) {
                        Log.e("TagWriter", "Error de tags (${e.javaClass.simpleName})")
                    } catch (e: InvalidAudioFrameException) {
                        Log.e("TagWriter", "Error de tags (${e.javaClass.simpleName})")
                    }
                }
                if (!replacedArtwork) {
                    if (wroteArtwork) {
                        insertAlbumArt(context, info.artworkInfo!!.albumId, albumArtFile!!.path)
                    } else if (deletedArtwork) {
                        deleteAlbumArt(context, info.artworkInfo!!.albumId)
                    }
                }
                cacheFiles
            }

        private fun replaceArtwork(
            context: Context,
            tag: org.jaudiotagger.tag.Tag,
            bytes: List<ByteArray>,
            mimeTypes: List<String>
        ): Boolean {
            val temporaryFiles = mutableListOf<File>()
            return try {
                tag.deleteArtworkField()
                bytes.forEachIndexed { index, data ->
                    if (data.isEmpty()) return@forEachIndexed
                    val temporary = File.createTempFile("tag-artwork-", ".tmp", context.cacheDir)
                    temporaryFiles += temporary
                    temporary.outputStream().use { it.write(data) }
                    val artwork = AndroidArtwork.createArtworkFromFile(temporary)
                    val mimeType = mimeTypes.getOrNull(index).orEmpty()
                    if (mimeType.isNotBlank()) artwork.setMimeType(mimeType)
                    tag.addField(artwork)
                }
                true
            } catch (e: Exception) {
                Log.e("TagWriter", "Could not restore embedded artwork", e)
                false
            } finally {
                temporaryFiles.forEach { it.delete() }
            }
        }

        /**
         * Escribe los campos ReplayGain extra (no son [FieldKey]) según el tipo de tag:
         * - ID3v2 (MP3): frame TXXX con descripción y texto normalizado.
         * - Vorbis comment (FLAC/OGG): setField(String, String).
         * - Otros formatos: no se toca nada (no rompe el guardado).
         * Si el valor está vacío, no se escribe ni se borra el valor existente.
         */
        private fun escribirCamposReplayGain(
            tag: org.jaudiotagger.tag.Tag,
            valores: Map<String, String>
        ) {
            for ((clave, valor) in valores) {
                if (valor.isNullOrBlank()) continue
                try {
                    when (tag) {
                        is AbstractID3v2Tag -> {
                            eliminarReplayGainId3(tag, clave)
                            val frame = when (tag) {
                                is ID3v23Tag -> ID3v23Frame("TXXX")
                                is ID3v24Tag -> ID3v24Frame("TXXX")
                                else -> ID3v24Frame("TXXX")
                            }
                            // byte 0 = ISO-8859-1 (suficiente para valores numéricos ReplayGain)
                            val body = FrameBodyTXXX(0, clave, valor)
                            frame.setBody(body)
                            // addFrame es público en ID3v23Tag/ID3v24Tag (agrega sin destruir otros TXXX);
                            // setFrame (público en AbstractID3v2Tag) cubre el resto de ID3v2.
                            when (tag) {
                                is ID3v23Tag -> tag.addFrame(frame)
                                is ID3v24Tag -> tag.addFrame(frame)
                                else -> tag.setFrame(frame)
                            }
                        }
                        is VorbisCommentTag -> {
                            tag.setField(clave, valor)
                        }
                        else -> {
                            Log.d(
                                "TagWriter",
                                "ReplayGain no soportado para tag ${tag.javaClass.simpleName}: $clave"
                            )
                        }
                    }
                } catch (e: Exception) {
                    Log.e("TagWriter", "No se pudo escribir ReplayGain $clave", e)
                }
            }
        }

        private fun escribirCamposExtra(
            tag: org.jaudiotagger.tag.Tag,
            valores: Map<String, String>,
            deleteMissing: Boolean
        ) {
            for ((clave, valor) in valores) {
                try {
                    if (clave == "COPYRIGHT") {
                        when (tag) {
                            is AbstractID3v2Tag -> {
                                if (valor.isEmpty() && deleteMissing) {
                                    runCatching { tag.removeFrame("TCOP") }
                                } else if (valor.isNotEmpty()) {
                                    val frame = when (tag) {
                                        is ID3v23Tag -> ID3v23Frame("TCOP")
                                        else -> ID3v24Frame("TCOP")
                                    }
                                    frame.setBody(FrameBodyTCOP(0, valor))
                                    tag.setField(frame)
                                }
                            }
                            is VorbisCommentTag -> {
                                if (valor.isEmpty() && deleteMissing) {
                                    runCatching { tag.deleteField("COPYRIGHT") }
                                } else if (valor.isNotEmpty()) {
                                    tag.setField("COPYRIGHT", valor)
                                }
                            }
                        }
                    } else if (tag is VorbisCommentTag) {
                        if (valor.isEmpty() && deleteMissing) {
                            runCatching { tag.deleteField(clave) }
                        } else if (valor.isNotEmpty()) {
                            tag.setField(clave, valor)
                        }
                    }
                } catch (e: Exception) {
                    Log.e("TagWriter", "No se pudo escribir el campo extra $clave", e)
                }
            }
        }

        private fun eliminarReplayGainId3(
            tag: AbstractID3v2Tag,
            clave: String
        ) {
            val fields = tag.getFields("TXXX")
            val iterator = fields.listIterator()
            while (iterator.hasNext()) {
                val field = iterator.next()
                val body = (field as? AbstractID3v2Frame)?.body as? FrameBodyTXXX
                if (body?.description?.equals(clave, ignoreCase = true) == true) {
                    if (fields.size == 1) {
                        tag.removeFrame("TXXX")
                    } else {
                        iterator.remove()
                    }
                }
            }
        }

        private fun restaurarCamposReplayGain(
            tag: org.jaudiotagger.tag.Tag,
            valores: Map<String, String>
        ) {
            for ((clave, valor) in valores) {
                if (valor.isNotBlank()) {
                    escribirCamposReplayGain(tag, mapOf(clave to valor))
                    continue
                }
                try {
                    when (tag) {
                        is AbstractID3v2Tag -> {
                            eliminarReplayGainId3(tag, clave)
                        }
                        is VorbisCommentTag -> {
                            runCatching { tag.deleteField(clave) }
                            runCatching { tag.deleteField(clave.lowercase()) }
                        }
                        else -> {
                            runCatching { tag.deleteField(clave) }
                            runCatching { tag.deleteField(clave.lowercase()) }
                        }
                    }
                } catch (e: Exception) {
                    Log.e("TagWriter", "No se pudo borrar ReplayGain $clave", e)
                }
            }
        }

        /**
         * Letras sincronizadas (SYLT): solo actúa si el campo LYRICS cambió respecto del
         * valor actual del tag. Si el texto nuevo tiene timestamps LRC (`[mm:ss.xx]`),
         * escribe un frame ID3v2 SYLT (además del USLT que ya escribe el editor); si es
         * plano o vacío, quita el SYLT viejo para no mostrar una letra sincronizada obsoleta.
         * En formatos que no son ID3v2 (FLAC/OGG/MP4) no hace nada.
         */
        private fun actualizarSylt(
            tag: org.jaudiotagger.tag.Tag,
            lyrics: String?,
            lyricsChanged: Boolean
        ) {
            if (!lyricsChanged || tag !is AbstractID3v2Tag) return
            try {
                if (lyrics != null && SyltEncoder.parseLrc(lyrics).isNotEmpty()) {
                    SyltTagCodec.write(tag, lyrics)
                } else {
                    try {
                        tag.deleteField("SYLT")
                    } catch (_: Exception) {
                        // No había SYLT previo.
                    }
                }
            } catch (e: Exception) {
                Log.e("TagWriter", "No se pudo actualizar SYLT", e)
            }
        }
    }
}