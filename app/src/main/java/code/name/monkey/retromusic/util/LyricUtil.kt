/*
 * Copyright (c) 2019 Hemanth Savarala.
 *
 * Licensed under the GNU General Public License v3
 *
 * This is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by
 *  the Free Software Foundation either version 3 of the License, or (at your option) any later version.
 *
 * This software is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY;
 * without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.
 * See the GNU General Public License for more details.
 */
package code.name.monkey.retromusic.util

import android.util.Log
import code.name.monkey.retromusic.model.Song
import code.name.monkey.retromusic.model.lyrics.AbsSynchronizedLyrics
import code.name.monkey.retromusic.service.vault.isVaultContent
import org.jaudiotagger.audio.AudioFileIO
import org.jaudiotagger.tag.FieldKey
import org.jaudiotagger.tag.id3.AbstractID3v2Frame
import org.jaudiotagger.tag.id3.framebody.FrameBodySYLT
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import kotlin.math.max
import java.io.*

/**
 * Created by hefuyi on 2016/11/8.
 */
object LyricUtil {
    private val lrcRootPath =
        getExternalStorageDirectory().toString() + "/RetroMusic/lyrics/"
    private const val TAG = "LyricUtil"
    fun writeLrcToLoc(
        title: String, artist: String, lrcContext: String
    ): File? {
        var writer: FileWriter? = null
        return try {
            val file = File(getLrcPath(title, artist))
            if (file.parentFile?.exists() != true) {
                file.parentFile?.mkdirs()
            }
            writer = FileWriter(getLrcPath(title, artist))
            writer.write(lrcContext)
            file
        } catch (e: IOException) {
            e.printStackTrace()
            null
        } finally {
            try {
                writer?.close()
            } catch (e: IOException) {
                e.printStackTrace()
            }
        }
    }

    //So in Retro, Lrc file can be same folder as Music File or in RetroMusic Folder
    // In this case we pass location of the file and Contents to write to file
    fun writeLrc(song: Song, lrcContext: String) {
        if (song.isVaultContent()) return
        var writer: FileWriter? = null
        val location: File?
        try {
            if (isLrcOriginalFileExist(song.data)) {
                location = getLocalLyricOriginalFile(song.data)
            } else if (isLrcFileExist(song.title, song.artistName)) {
                location = getLocalLyricFile(song.title, song.artistName)
            } else {
                location = File(getLrcPath(song.title, song.artistName))
                if (location.parentFile?.exists() != true) {
                    location.parentFile?.mkdirs()
                }
            }
            writer = FileWriter(location)
            writer.write(lrcContext)
        } catch (e: IOException) {
            e.printStackTrace()
        } finally {
            try {
                writer?.close()
            } catch (e: IOException) {
                e.printStackTrace()
            }
        }
    }

    fun deleteLrcFile(title: String, artist: String): Boolean {
        val file = File(getLrcPath(title, artist))
        return file.delete()
    }

    private fun isLrcFileExist(title: String, artist: String): Boolean {
        val file = File(getLrcPath(title, artist))
        return file.exists()
    }

    private fun isLrcOriginalFileExist(path: String): Boolean {
        val file = File(getLrcOriginalPath(path))
        return file.exists()
    }

    private fun getLocalLyricFile(title: String, artist: String): File? {
        val file = File(getLrcPath(title, artist))
        return if (file.exists()) {
            file
        } else {
            null
        }
    }

    private fun getLocalLyricOriginalFile(path: String): File? {
        val file = File(getLrcOriginalPath(path))
        return if (file.exists()) {
            file
        } else {
            null
        }
    }

    private fun getLrcPath(title: String, artist: String): String {
        return "$lrcRootPath$title - $artist.lrc"
    }

    private fun getLrcOriginalPath(filePath: String): String {
        val file = File(filePath)
        val lrcName = "${file.nameWithoutExtension}.lrc"
        return file.parentFile?.resolve(lrcName)?.path ?: lrcName
    }

    @Throws(Exception::class)
    fun getStringFromFile(title: String, artist: String): String {
        val file = File(getLrcPath(title, artist))
        val fin = FileInputStream(file)
        val ret = convertStreamToString(fin)
        fin.close()
        return ret
    }

    @Throws(Exception::class)
    private fun convertStreamToString(inputStream: InputStream): String {
        return inputStream.bufferedReader().readLines().joinToString(separator = "\n")
    }

    fun getStringFromLrc(file: File?): String {
        try {
            val reader = BufferedReader(FileReader(file))
            return reader.readLines().joinToString(separator = "\n")
        } catch (e: Exception) {
            Log.i("Error", "Error Occurred")
        }
        return ""
    }

    fun getSyncedLyricsFile(song: Song): File? {
        if (song.isVaultContent()) return null
        return when {
            isLrcOriginalFileExist(song.data) -> {
                getLocalLyricOriginalFile(song.data)
            }
            isLrcFileExist(song.title, song.artistName) -> {
                getLocalLyricFile(song.title, song.artistName)
            }
            else -> {
                null
            }
        }
    }

    fun getEmbeddedSyncedLyrics(song: Song): String? =
        if (song.isVaultContent()) null else getEmbeddedSyncedLyrics(song.data)

    fun getEmbeddedSyncedLyrics(data: String): String? {
        val audioFile = try {
            AudioFileIO.read(File(data))
        } catch (e: Exception) {
            return null
        }
        val tag = try {
            audioFile.tagOrCreateDefault
        } catch (e: Exception) {
            return null
        }

        val sylt = readId3SyncedLyrics(tag)
        if (!sylt.isNullOrBlank()) return sylt

        val embeddedLyrics = try {
            tag.getFirst(FieldKey.LYRICS)
        } catch (e: Exception) {
            null
        }
        return if (AbsSynchronizedLyrics.isSynchronized(embeddedLyrics)) {
            embeddedLyrics
        } else {
            null
        }
    }

    /**
     * Lee el frame ID3 SYLT embebido. Jaudiotagger expone el frame como [AbstractID3v2Frame]
     * y [FrameBodySYLT.getLyrics] devuelve los datos sin header (pares texto+timestamp).
     * El header (encoding, language, timeStampFormat, contentType) está en el body.
     * Se conserva como fallback el parser "header incluido" por si algún archivo externo
     * trae el payload armado de otra forma.
     */
    private fun readId3SyncedLyrics(tag: org.jaudiotagger.tag.Tag): String? {
        return try {
            val fields = tag.getFields("SYLT")
            for (field in fields) {
                val frameBody = if (field is AbstractID3v2Frame) field.body else null
                val body = frameBody as? FrameBodySYLT ?: continue
                val raw = body.lyrics ?: continue
                val encoding = body.textEncoding.toInt() and 0xff
                val timeStampFormat = body.timeStampFormat
                val lrc = SyltEncoder.parsePayload(raw, encoding, timeStampFormat)
                if (lrc.isNotBlank()) return lrc
                val legacy = parseSylt(raw)
                if (legacy.isNotBlank()) return legacy
            }
            null
        } catch (e: Exception) {
            Log.w(TAG, "Could not read embedded SYLT lyrics", e)
            null
        }
    }

    private fun parseSylt(raw: ByteArray): String {
        if (raw.size < 6) return ""
        val encoding = raw[0].toInt() and 0xff
        val textEncoding = syltTextEncoding(encoding)
        val timestampFormat = raw[4].toInt() and 0xff
        if (timestampFormat != 1 && timestampFormat != 2) return ""

        val terminatorSize = if (encoding == 1 || encoding == 2) 2 else 1
        var offset = 6
        val descriptionEnd = findNullTerminator(raw, offset, terminatorSize)
        if (descriptionEnd < 0) return ""
        offset = descriptionEnd + terminatorSize

        val lines = mutableListOf<String>()
        while (offset < raw.size) {
            val textEnd = findNullTerminator(raw, offset, terminatorSize)
            if (textEnd < 0 || textEnd + terminatorSize + 4 > raw.size) break

            val textBytes = raw.copyOfRange(offset, textEnd)
            val text = try {
                String(textBytes, textEncoding).replace('\u0000', ' ').trim()
            } catch (_: Exception) {
                ""
            }

            val timestampStart = textEnd + terminatorSize
            val millis = readSyltTimestamp(raw, timestampStart, timestampFormat)
            offset = timestampStart + 4

            if (text.isNotBlank() && millis >= 0) {
                val seconds = millis / 1000
                val hundredths = (millis % 1000) / 10
                lines += java.lang.String.format(
                    Locale.ROOT,
                    "[%02d:%02d.%02d]%s",
                    seconds / 60,
                    seconds % 60,
                    hundredths,
                    text
                )
            }
        }
        return lines.joinToString("\n")
    }

    private fun syltTextEncoding(encoding: Int): java.nio.charset.Charset = when (encoding) {
        0 -> Charsets.ISO_8859_1
        1 -> Charsets.UTF_16
        2 -> Charsets.UTF_16BE
        else -> Charsets.UTF_8
    }

    private fun findNullTerminator(raw: ByteArray, start: Int, terminatorSize: Int): Int {
        var i = start
        while (i + terminatorSize <= raw.size) {
            if (terminatorSize == 1) {
                if (raw[i].toInt() == 0) return i
            } else if (raw[i].toInt() == 0 && raw[i + 1].toInt() == 0) {
                return i
            }
            i += terminatorSize
        }
        return -1
    }

    private fun readSyltTimestamp(raw: ByteArray, offset: Int, format: Int): Int {
        val millis = if (format == 2) {
            ByteBuffer.wrap(raw, offset, 4).order(ByteOrder.BIG_ENDIAN).int
        } else {
            // MPEG frame unit: approximate 38.28 frames/s for 1152-sample frames.
            (ByteBuffer.wrap(raw, offset, 4).order(ByteOrder.BIG_ENDIAN).int * 1000.0 / 38.28125).toInt()
        }
        return max(0, millis)
    }
}