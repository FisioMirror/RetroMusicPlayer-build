/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 *
 * This is free software: you can redistribute it and/or modify it
 * under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This software is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.
 * See the GNU General Public License for more details.
 *
 */
package code.name.monkey.retromusic.service.djia

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.StatFs
import android.util.Log
import code.name.monkey.retromusic.network.withNetworkPolicy
import code.name.monkey.retromusic.util.PreferenceUtil
import code.name.monkey.retromusic.service.tasks.TaskHandle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicBoolean
import code.name.monkey.retromusic.network.HttpClientProvider

/**
 * Gestor del Pack DJ-LLM: descarga el GGUF a `filesDir/models/`, valida tamaño
 * y SHA-256 antes de publicarlo, y permite borrarlo para liberar espacio.
 *
 * El modelo NUNCA se quema en el APK. OkHttp ya está en el proyecto (lo usa
 * Retrofit/Glide), así que no se agrega otra dependencia de red.
 *
 * Seguridad: no se loguean URLs ni mensajes de excepción (podrían contener
 * tokens en una query). Solo se informa el tipo de fallo y el código HTTP.
 */
class LlmPackManager(private val context: Context) {

    private val client = HttpClientProvider.default.newBuilder()
        .withNetworkPolicy()
        .build()
    private val downloadGuard = AtomicBoolean(false)

    /** true mientras hay una descarga en curso (para desactivar botones en la UI). */
    val isDownloading: Boolean get() = downloadGuard.get()

    /**
     * Descarga un pack con progreso 0..1 y validación estricta.
     *
     * @param url URL pública del GGUF (sin credenciales en la query).
     * @param onProgress progreso normalizado; se llama desde Dispatchers.IO,
     *                   nunca desde el hilo principal directamente.
     * @param expectedSize tamaño exacto esperado en bytes (0 = no validar).
     * @param expectedSha256 SHA-256 esperado en hex (vacío = no validar).
     * @param targetName nombre del archivo destino dentro de `filesDir/models/`.
     */
    suspend fun downloadPack(
        url: String,
        task: TaskHandle? = null,
        onProgress: (Float) -> Unit,
        expectedSize: Long = LlmPackConfig.PRIMARY_SIZE,
        expectedSha256: String = LlmPackConfig.PRIMARY_SHA256,
        targetName: String = LlmPackConfig.PRIMARY_FILE
    ): Result<File> = withContext(Dispatchers.IO) {
        task?.awaitActive()
        // DJ-PACK — sólo-Wi-Fi (preferencia, default ON): un pack de 1 GB no se baja por datos.
        if (PreferenceUtil.djIaPackWifiOnly && !isOnWifiOrEthernet()) {
            return@withContext Result.failure(IllegalStateException("Solo se descarga con Wi-Fi"))
        }
        if (!downloadGuard.compareAndSet(false, true)) {
            return@withContext Result.failure(IllegalStateException("Descarga ya en curso"))
        }

        val dir = File(context.filesDir, LlmPackConfig.MODEL_DIR)
        val target = File(dir, targetName)
        val part = File(dir, "$targetName.part")
        val backup = File(dir, "$targetName.bak")

        try {
            if (!dir.exists() && !dir.mkdirs()) {
                return@withContext Result.failure(IllegalStateException("No se pudo crear models/"))
            }

            // DJ-PACK — reanudación: un .part válido más chico que el esperado se
            // continúa con Range; si ya está completo o excedido, se descarta.
            var resumeFrom = if (part.exists()) part.length() else 0L
            if (resumeFrom > 0L && expectedSize > 0L && resumeFrom >= expectedSize) {
                if (!part.delete()) {
                    return@withContext Result.failure(IllegalStateException("No se pudo limpiar el .part"))
                }
                resumeFrom = 0L
            }

            val requestBuilder = Request.Builder().url(url).get()
            if (resumeFrom > 0L) {
                requestBuilder.header("Range", "bytes=$resumeFrom-")
            }
            client.newCall(requestBuilder.build()).execute().use { response ->
                var append = false
                when {
                    resumeFrom > 0L && response.code == 206 -> {
                        val rangeStart = contentRangeStart(response.header("Content-Range"))
                        val rangeTotal = contentRangeTotal(response.header("Content-Range"))
                        if (rangeStart != resumeFrom ||
                            (expectedSize > 0L && rangeTotal != null && rangeTotal != expectedSize)
                        ) {
                            Log.w(TAG, "Descarga DJ-LLM: Content-Range inválido")
                            return@withContext Result.failure(
                                IllegalStateException("Rango de reanudación inválido")
                            )
                        }
                        append = true
                    }
                    resumeFrom > 0L && response.code == 200 -> {
                        // El servidor ignoró Range: se reinicia desde cero (el .part se trunca).
                        append = false
                        resumeFrom = 0L
                    }
                    resumeFrom > 0L && response.code == 416 -> {
                        part.delete()
                        Log.w(TAG, "Descarga DJ-LLM: HTTP 416")
                        return@withContext Result.failure(
                            IllegalStateException("Rango de reanudación inválido")
                        )
                    }
                    !response.isSuccessful -> {
                        // Solo el código: NO logueamos la URL ni el cuerpo (podría traer firmas).
                        Log.w(TAG, "Descarga DJ-LLM rechazada: HTTP ${response.code}")
                        return@withContext Result.failure(
                            IllegalStateException("Descarga fallida: HTTP ${response.code}")
                        )
                    }
                }
                val body = response.body
                    ?: return@withContext Result.failure(IllegalStateException("Respuesta sin cuerpo"))

                val declared = body.contentLength()
                if (!append && declared > 0 && expectedSize > 0 && declared != expectedSize) {
                    Log.w(TAG, "Descarga DJ-LLM: tamaño declarado distinto del esperado")
                    return@withContext Result.failure(IllegalStateException("Tamaño del pack inválido"))
                }

                val digest = MessageDigest.getInstance("SHA-256")
                val buffer = ByteArray(BUFFER_BYTES)
                if (append && resumeFrom > 0L) {
                    // El hash cubre el archivo completo: se re-alimenta lo ya bajado.
                    FileInputStream(part).use { input ->
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val read = input.read(buffer)
                            if (read < 0) break
                            if (read > 0) digest.update(buffer, 0, read)
                        }
                    }
                }
                var total = if (append) resumeFrom else 0L
                val totalForProgress = if (expectedSize > 0L) expectedSize else total + declared

                FileOutputStream(part, append).use { out ->
                    body.byteStream().use { input ->
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            task?.awaitActive()
                            val read = input.read(buffer)
                            if (read < 0) break
                            if (read == 0) continue
                            out.write(buffer, 0, read)
                            digest.update(buffer, 0, read)
                            total += read
                            if (totalForProgress > 0L) {
                                val fraction = (total.toFloat() / totalForProgress).coerceIn(0f, 1f)
                                task?.updateProgress(fraction)
                                safeProgress(onProgress, fraction)
                            }
                        }
                    }
                    out.flush()
                }

                if (expectedSize > 0 && total > expectedSize) {
                    Log.w(TAG, "Descarga DJ-LLM: tamaño recibido excedido")
                    part.delete()
                    return@withContext Result.failure(IllegalStateException("Tamaño del pack inválido"))
                }
                if (expectedSize > 0 && total != expectedSize) {
                    // El .part se conserva para reanudar con Range en el próximo intento.
                    Log.w(TAG, "Descarga DJ-LLM: tamaño recibido distinto del esperado")
                    return@withContext Result.failure(IllegalStateException("Pack incompleto"))
                }
                val actualSha = digest.digest().joinToString("") { "%02x".format(it.toInt() and 0xff) }
                if (expectedSha256.isNotBlank() &&
                    !actualSha.equals(expectedSha256, ignoreCase = true)
                ) {
                    Log.w(TAG, "Descarga DJ-LLM: checksum no coincide")
                    part.delete()
                    return@withContext Result.failure(IllegalStateException("Checksum del pack inválido"))
                }

                // DJ-PACK — publicación atómica con rollback: el pack anterior se
                // renombra a .bak y solo se borra cuando el nuevo ya quedó instalado.
                if (backup.exists()) backup.delete()
                val hadTarget = target.exists()
                if (hadTarget && !target.renameTo(backup)) {
                    return@withContext Result.failure(
                        IllegalStateException("No se pudo respaldar el pack anterior")
                    )
                }
                if (!part.renameTo(target)) {
                    if (hadTarget) backup.renameTo(target)
                    return@withContext Result.failure(IllegalStateException("No se pudo instalar el pack"))
                }
                if (backup.exists()) backup.delete()
            }

            safeProgress(onProgress, 1f)
            Result.success(target)
        } catch (cancelled: CancellationException) {
            // El .part queda en disco para reanudar con Range en el próximo intento.
            throw cancelled
        } catch (error: UnsatisfiedLinkError) {
            // Defensa extra: ninguna dependencia de red es nativa, pero no queremos
            // que una librería transitiva tumble la descarga.
            Log.w(TAG, "Descarga DJ-LLM: librería nativa no disponible")
            Result.failure(error)
        } catch (e: Exception) {
            Log.w(TAG, "Descarga DJ-LLM fallida: ${e.javaClass.simpleName}")
            Result.failure(e)
        } finally {
            downloadGuard.set(false)
        }
    }

    /** Devuelve el primer GGUF instalado y con cabecera válida, o null. */
    fun installedPack(): File? {
        val dir = File(context.filesDir, LlmPackConfig.MODEL_DIR)
        for (name in LlmPackConfig.PACK_FILES) {
            val target = File(dir, name)
            if (isPlausibleGguf(target)) return target
            // DJ-PACK — rollback tras un cierre abrupto: si quedó el .bak válido se restaura.
            val backup = File(dir, "$name.bak")
            if (isPlausibleGguf(backup) && backup.renameTo(target)) return target
        }
        return null
    }

    /** Pack pequeño del Plan B (0.5B), si el usuario lo instaló. */
    fun installedFallbackPack(): File? {
        val dir = File(context.filesDir, LlmPackConfig.MODEL_DIR)
        val file = File(dir, LlmPackConfig.FALLBACK_FILE)
        if (isPlausibleGguf(file)) return file
        val backup = File(dir, "${LlmPackConfig.FALLBACK_FILE}.bak")
        return if (isPlausibleGguf(backup) && backup.renameTo(file)) file else null
    }

    suspend fun validateInstalledPack(): GgufValidationResult = withContext(Dispatchers.IO) {
        val dir = File(context.filesDir, LlmPackConfig.MODEL_DIR)
        for (name in LlmPackConfig.PACK_FILES) {
            val target = File(dir, name)
            val backup = File(dir, "$name.bak")
            val file = when {
                target.isFile -> target
                backup.isFile -> backup
                else -> continue
            }
            val (expectedSize, expectedSha256) = when (name) {
                LlmPackConfig.PRIMARY_FILE -> LlmPackConfig.PRIMARY_SIZE to LlmPackConfig.PRIMARY_SHA256
                LlmPackConfig.GEMMA_FILE -> LlmPackConfig.GEMMA_SIZE to LlmPackConfig.GEMMA_SHA256
                LlmPackConfig.FALLBACK_FILE -> LlmPackConfig.FALLBACK_SIZE to LlmPackConfig.FALLBACK_SHA256
                else -> continue
            }
            return@withContext GgufArtifactValidator.validate(file, expectedSize, expectedSha256)
        }
        GgufValidationResult(GgufValidationIssue.MISSING)
    }

    /**
     * DJ-PACK — true si hay una red activa sobre Wi-Fi o Ethernet.
     * Se usa para el modo sólo-Wi-Fi de las descargas de packs.
     */
    fun isOnWifiOrEthernet(): Boolean = try {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val network = cm?.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
    } catch (e: Exception) {
        false
    }

    /** Borra todos los packs y sus temporales; devuelve true si borró algo. */
    fun deletePack(): Boolean {
        if (downloadGuard.get()) return false // evitar borrar mientras se está escribiendo
        val dir = File(context.filesDir, LlmPackConfig.MODEL_DIR)
        var deleted = false
        for (name in LlmPackConfig.PACK_FILES) {
            for (candidate in listOf(
                File(dir, name),
                File(dir, "$name.part"),
                File(dir, "$name.bak")
            )) {
                if (candidate.exists()) deleted = candidate.delete() || deleted
            }
        }
        return deleted
    }

    /** Bytes libres reales en el almacenamiento interno (StatFs). */
    fun availableBytes(): Long = try {
        StatFs(context.filesDir.path).availableBytes
    } catch (e: Exception) {
        0L
    }

    /** Comprobación barata de cabecera: evita cargar un .part renombrado a mano. */
    private fun isPlausibleGguf(file: File): Boolean {
        if (!file.exists() || file.length() <= MAGIC_BYTES) return false
        return try {
            val magic = ByteArray(MAGIC_BYTES)
            FileInputStream(file).use { input ->
                if (input.read(magic) != MAGIC_BYTES) return false
            }
            String(magic, Charsets.US_ASCII) == "GGUF"
        } catch (e: Exception) {
            false
        }
    }

    /** El progreso es UI: un fallo del callback no debe arruinar la descarga. */
    private fun safeProgress(onProgress: (Float) -> Unit, value: Float) {
        try {
            onProgress(value)
        } catch (e: Exception) {
            Log.w(TAG, "Callback de progreso fallido: ${e.javaClass.simpleName}")
        }
    }

    companion object {
        private const val TAG = "LlmPackManager"
        private const val BUFFER_BYTES = 64 * 1024
        private const val MAGIC_BYTES = 4

        /** DJ-PACK — inicio de `Content-Range: bytes <start>-<end>/<total>`, o null. */
        fun contentRangeStart(header: String?): Long? = parseContentRange(header)?.first

        /** DJ-PACK — total de `Content-Range`; null si viene `*` o el header es inválido. */
        fun contentRangeTotal(header: String?): Long? = parseContentRange(header)?.second

        private fun parseContentRange(header: String?): Pair<Long, Long?>? {
            val value = header?.trim() ?: return null
            if (!value.startsWith("bytes", ignoreCase = true)) return null
            val range = value.substring(5).trim().substringBefore(';').trim()
            val dash = range.indexOf('-')
            if (dash <= 0) return null
            val start = range.substring(0, dash).trim().toLongOrNull() ?: return null
            val totalPart = range.substringAfter('/', "").trim()
            val total = totalPart.toLongOrNull()
            return start to total
        }
    }
}
