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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import code.name.monkey.retromusic.service.vault.VaultCryptoStore
import org.jaudiotagger.audio.AudioFileIO
import org.jaudiotagger.audio.exceptions.CannotReadException
import org.jaudiotagger.audio.exceptions.CannotWriteException
import org.jaudiotagger.audio.exceptions.InvalidAudioFrameException
import org.jaudiotagger.audio.exceptions.ReadOnlyFileException
import org.jaudiotagger.tag.FieldDataInvalidException
import org.jaudiotagger.tag.KeyNotFoundException
import org.jaudiotagger.tag.TagException
import org.jaudiotagger.tag.images.AndroidArtwork
import org.jaudiotagger.tag.images.Artwork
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
                        if (info.fieldKeyValueMap != null) {
                            var fieldWriteFailed = false
                            for ((key, newValue) in info.fieldKeyValueMap) {
                                try {
                                    val currentValue = tag.getFirst(key)
                                    if (currentValue != newValue) {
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

                        if (info.fieldKeyValueMap != null) {
                            for ((key, newValue) in info.fieldKeyValueMap) {
                                try {
                                    val currentValue = tag.getFirst(key)
                                    if (currentValue != newValue) {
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
    }
}