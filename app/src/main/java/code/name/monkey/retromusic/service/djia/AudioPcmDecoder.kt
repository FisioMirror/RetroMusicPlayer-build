package code.name.monkey.retromusic.service.djia

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import java.io.ByteArrayOutputStream

/**
 * Decodifica un archivo de audio a PCM 16-bit little-endian para el análisis DSP local
 * (BPM/loudness/energía). No descarga nada ni modifica el archivo: solo lee hasta
 * [maxSeconds] segundos desde el inicio para mantener el costo acotado.
 *
 * Todo el trabajo es local (MediaCodec del sistema); cualquier fallo devuelve null y el
 * llamador sigue con la heurística de etiquetas.
 */
object AudioPcmDecoder {

    data class PcmData(
        val pcm: ByteArray,
        val sampleRate: Int,
        val channels: Int
    )

    private const val TAG = "AudioPcmDecoder"
    private const val TIMEOUT_US = 10_000L
    private const val MAX_DECODE_MS = 8_000L

    /** Decodifica hasta [maxSeconds] segundos desde el inicio del archivo. */
    fun decodeToPcm16(path: String, maxSeconds: Int = 20): PcmData? =
        decode(path, maxSeconds, fromEnd = false)

    /**
     * DJ-A4 — Decodifica los últimos [tailSeconds] segundos del archivo (cola), para medir el
     * outro. Si el archivo es más corto o no se conoce la duración, devuelve lo que haya.
     */
    fun decodeToPcm16Tail(path: String, tailSeconds: Int = 30): PcmData? =
        decode(path, tailSeconds, fromEnd = true)

    private fun decode(path: String, maxSeconds: Int, fromEnd: Boolean): PcmData? {
        if (path.isBlank() || maxSeconds <= 0) return null
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(path)
            var trackIndex = -1
            var audioFormat: MediaFormat? = null
            var i = 0
            while (i < extractor.trackCount) {
                val f = extractor.getTrackFormat(i)
                val mime = f.getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("audio/")) {
                    trackIndex = i
                    audioFormat = f
                    break
                }
                i++
            }
            val format = audioFormat
            if (trackIndex < 0 || format == null) return null
            extractor.selectTrack(trackIndex)
            if (fromEnd) {
                // DJ-A4: saltar al inicio del segmento final (duración - tailSeconds).
                val durationUs = if (format.containsKey(MediaFormat.KEY_DURATION)) {
                    format.getLong(MediaFormat.KEY_DURATION)
                } else {
                    0L
                }
                if (durationUs > 0) {
                    val startUs = (durationUs - maxSeconds.toLong() * 1_000_000L)
                        .coerceAtLeast(0L)
                    extractor.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
                }
            }
            val mime = format.getString(MediaFormat.KEY_MIME).orEmpty()
            if (mime.isBlank()) return null
            var sampleRate = if (format.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            } else 44_100
            var channels = if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            } else 1
            if (sampleRate <= 0 || channels <= 0) return null
            val maxBytes = maxSeconds.toLong() * sampleRate * channels * 2

            val decoder = MediaCodec.createDecoderByType(mime)
            codec = decoder
            decoder.configure(format, null, null, 0)
            decoder.start()

            val out = ByteArrayOutputStream()
            val bufferInfo = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            val deadline = System.currentTimeMillis() + MAX_DECODE_MS
            while (!outputDone &&
                out.size().toLong() < maxBytes &&
                System.currentTimeMillis() < deadline
            ) {
                if (!inputDone) {
                    val inIndex = decoder.dequeueInputBuffer(TIMEOUT_US)
                    if (inIndex >= 0) {
                        val inputBuffer = decoder.getInputBuffer(inIndex)
                        if (inputBuffer == null) {
                            decoder.queueInputBuffer(
                                inIndex, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM
                            )
                            inputDone = true
                        } else {
                            inputBuffer.clear()
                            val size = extractor.readSampleData(inputBuffer, 0)
                            if (size < 0) {
                                decoder.queueInputBuffer(
                                    inIndex, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM
                                )
                                inputDone = true
                            } else {
                                decoder.queueInputBuffer(
                                    inIndex, 0, size, extractor.sampleTime, 0
                                )
                                extractor.advance()
                            }
                        }
                    }
                }
                val outIndex = decoder.dequeueOutputBuffer(bufferInfo, TIMEOUT_US)
                when {
                    outIndex >= 0 -> {
                        if (bufferInfo.size > 0) {
                            val outputBuffer = decoder.getOutputBuffer(outIndex)
                            if (outputBuffer != null) {
                                outputBuffer.position(bufferInfo.offset)
                                outputBuffer.limit(bufferInfo.offset + bufferInfo.size)
                                val chunk = ByteArray(bufferInfo.size)
                                outputBuffer.get(chunk)
                                val remaining = (maxBytes - out.size()).toInt().coerceAtLeast(0)
                                if (remaining > 0) {
                                    out.write(chunk, 0, minOf(chunk.size, remaining))
                                }
                            }
                        }
                        decoder.releaseOutputBuffer(outIndex, false)
                        if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            outputDone = true
                        }
                    }
                    outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        // El decodificador puede ajustar tasa/canales reales en la salida.
                        val outputFormat = decoder.outputFormat
                        if (outputFormat.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                            val sr = outputFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                            if (sr > 0) sampleRate = sr
                        }
                        if (outputFormat.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                            val ch = outputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                            if (ch > 0) channels = ch
                        }
                    }
                    else -> {
                        // INFO_TRY_AGAIN_LATER: continuar hasta el deadline.
                    }
                }
            }
            val pcm = out.toByteArray()
            if (pcm.isEmpty()) return null
            return PcmData(pcm, sampleRate, channels)
        } catch (e: Exception) {
            android.util.Log.w(TAG, "No se pudo decodificar PCM local", e)
            return null
        } finally {
            val activeCodec = codec
            if (activeCodec != null) {
                try {
                    activeCodec.stop()
                } catch (_: Exception) {
                }
                try {
                    activeCodec.release()
                } catch (_: Exception) {
                }
            }
            try {
                extractor.release()
            } catch (_: Exception) {
            }
        }
    }
}
