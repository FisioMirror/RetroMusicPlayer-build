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
import org.jaudiotagger.tag.id3.AbstractID3v2Tag
import org.jaudiotagger.tag.id3.ID3v23Frame
import org.jaudiotagger.tag.id3.ID3v23Tag
import org.jaudiotagger.tag.id3.ID3v24Frame
import org.jaudiotagger.tag.id3.ID3v24Tag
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
            return VaultCryptoStore.isVaultFile(context, File(path))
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
                    Log.e("TagWriter", "No se pudieron escribir campos de tag en $path", e)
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
                            escribirCamposReplayGain(tag, info.replayGainExtraValues)
                        }
                        // ----- Letras sincronizadas: escribe/limpia SYLT solo si el texto cambió -----
                        actualizarSylt(
                            tag,
                            info.fieldKeyValueMap?.get(FieldKey.LYRICS),
                            lyricsChanged
                        )
                        if (info.artworkInfo != null) {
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
                        Log.e("TagWriter", "Could not read audio file $filePath", e)
                        writeSucceeded = false
                    } catch (e: IOException) {
                        Log.e("TagWriter", "Could not access audio file $filePath", e)
                        writeSucceeded = false
                    } catch (e: CannotWriteException) {
                        Log.e("TagWriter", "Could not write audio file $filePath", e)
                        writeSucceeded = false
                    } catch (e: TagException) {
                        Log.e("TagWriter", "Could not update tags in $filePath", e)
                        writeSucceeded = false
                    } catch (e: ReadOnlyFileException) {
                        Log.e("TagWriter", "Audio file is read-only: $filePath", e)
                        writeSucceeded = false
                    } catch (e: InvalidAudioFrameException) {
                        Log.e("TagWriter", "Audio file has invalid frames: $filePath", e)
                        writeSucceeded = false
                    }
                }
                if (wroteArtwork) {
                    insertAlbumArt(context, info.artworkInfo!!.albumId, albumArtFile!!.path)
                } else if (deletedArtwork) {
                    deleteAlbumArt(context, info.artworkInfo!!.albumId)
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
                        e.printStackTrace()
                    }
                }

                var wroteArtwork = false
                var deletedArtwork = false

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
                            Log.e("TagWriter", "Could not copy audio file for SAF-safe tag write: $filePath")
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
                                    e.printStackTrace()
                                }
                            }
                        }
                        // ----- ReplayGain: campos extra no-FieldKey (TXXX / Vorbis comment) -----
                        if (info.replayGainExtraValues != null) {
                            escribirCamposReplayGain(tag, info.replayGainExtraValues)
                        }
                        // ----- Letras sincronizadas: escribe/limpia SYLT solo si el texto cambió -----
                        actualizarSylt(
                            tag,
                            info.fieldKeyValueMap?.get(FieldKey.LYRICS),
                            lyricsChanged
                        )
                        if (info.artworkInfo != null) {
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
                        e.printStackTrace()
                    } catch (e: IOException) {
                        e.printStackTrace()
                    } catch (e: CannotWriteException) {
                        e.printStackTrace()
                    } catch (e: TagException) {
                        e.printStackTrace()
                    } catch (e: ReadOnlyFileException) {
                        e.printStackTrace()
                    } catch (e: InvalidAudioFrameException) {
                        e.printStackTrace()
                    }
                }
                if (wroteArtwork) {
                    insertAlbumArt(context, info.artworkInfo!!.albumId, albumArtFile!!.path)
                } else if (deletedArtwork) {
                    deleteAlbumArt(context, info.artworkInfo!!.albumId)
                }
                cacheFiles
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