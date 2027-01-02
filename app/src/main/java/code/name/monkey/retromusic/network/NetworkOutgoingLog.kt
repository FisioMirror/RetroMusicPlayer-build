/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.network

import android.content.Context
import android.content.SharedPreferences
import okhttp3.HttpUrl
import org.json.JSONArray
import org.json.JSONObject

/**
 * N14 — Registro local de qué hosts contacta la app cuando las conexiones en línea están
 * permitidas (y cuántos intentos se bloquearon). Solo guarda host, propósito genérico y
 * contadores: nunca rutas con IDs, queries, tokens, headers ni cuerpos.
 *
 * La pantalla [code.name.monkey.retromusic.activities.NetworkOutgoingActivity] lo muestra
 * para que el usuario sepa exactamente qué sale del teléfono y pueda cortar todo el tráfico
 * con el interruptor de conexiones en línea.
 */
data class NetworkOutgoingEntry(
    val host: String,
    val purpose: String,
    val allowedCount: Int,
    val blockedCount: Int,
    val lastAt: Long
)

object NetworkOutgoingLog {

    private const val PREFS = "retro_network_outgoing"
    private const val KEY_ENTRIES = "entries"

    private val lock = Any()
    private val entries = LinkedHashMap<String, NetworkOutgoingEntry>()
    private var prefs: SharedPreferences? = null
    private var loaded = false

    /** Llamar una vez en [code.name.monkey.retromusic.App.onCreate]. */
    fun init(context: Context) {
        synchronized(lock) {
            if (prefs == null) {
                prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            }
            if (!loaded) loadLocked()
        }
    }

    fun recordAllowed(url: HttpUrl) = record(url.host, allowed = true)

    fun recordBlocked(url: HttpUrl) = record(url.host, allowed = false)

    /** Expuesto para tests JVM puros. */
    fun recordHost(host: String, allowed: Boolean) {
        val cleanHost = host.trim().lowercase()
        if (cleanHost.isEmpty()) return
        record(cleanHost, allowed)
    }

    private fun record(host: String, allowed: Boolean) {
        synchronized(lock) {
            loadLocked()
            val now = System.currentTimeMillis()
            val previous = entries[host]
            entries[host] = NetworkOutgoingEntry(
                host = host,
                purpose = purposeFor(host),
                allowedCount = (previous?.allowedCount ?: 0) + if (allowed) 1 else 0,
                blockedCount = (previous?.blockedCount ?: 0) + if (allowed) 0 else 1,
                lastAt = now
            )
            persistLocked()
        }
    }

    fun snapshot(): List<NetworkOutgoingEntry> = synchronized(lock) {
        loadLocked()
        entries.values.sortedWith(
            compareByDescending<NetworkOutgoingEntry> { it.lastAt }.thenBy { it.host }
        )
    }

    fun clear() = synchronized(lock) {
        entries.clear()
        persistLocked()
    }

    /** Propósito legible por host; desconocidos caen en un texto genérico. */
    fun purposeFor(host: String): String {
        val h = host.lowercase()
        return when {
            h.endsWith("audd.io") -> "Identificación de audio (AudD)"
            h.endsWith("acoustid.org") -> "Identificación de audio (AcoustID)"
            h.endsWith("musicbrainz.org") -> "Metadatos (MusicBrainz)"
            h.endsWith("coverartarchive.org") -> "Portadas (Cover Art Archive)"
            h.endsWith("deezer.com") -> "Metadatos y recomendaciones (Deezer)"
            h.contains("itunes.apple.com") || h == "itunes.apple.com" ->
                "Metadatos y recomendaciones (iTunes)"
            h.endsWith("spotify.com") -> "Spotify"
            h.endsWith("fanart.tv") -> "Imágenes de artista (Fanart.tv)"
            h.endsWith("theaudiodb.com") -> "Imágenes de artista (TheAudioDB)"
            h.endsWith("lrclib.net") -> "Letras (LRCLIB)"
            h.endsWith("music.163.com") -> "Letras y traducción (NetEase)"
            h.endsWith("nvidia.com") -> "IA de metadatos (NVIDIA)"
            h.endsWith("elevenlabs.io") -> "Voz DJ (ElevenLabs)"
            h.endsWith("listenbrainz.org") -> "Scrobbling (ListenBrainz)"
            h.endsWith("last.fm") || h.endsWith("audioscrobbler.com") ->
                "Scrobbling (Last.fm)"
            h.endsWith("huggingface.co") || h.endsWith("github.com") ||
                h.endsWith("githubusercontent.com") -> "Descarga de modelos"
            h.endsWith("sentry.io") -> "Reportes de errores"
            else -> "Otro servicio"
        }
    }

    private fun loadLocked() {
        loaded = true
        val raw = prefs?.getString(KEY_ENTRIES, null) ?: return
        if (entries.isNotEmpty()) return
        try {
            val array = JSONArray(raw)
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val host = obj.optString("host").trim().lowercase()
                if (host.isEmpty()) continue
                entries[host] = NetworkOutgoingEntry(
                    host = host,
                    purpose = obj.optString("purpose").ifBlank { purposeFor(host) },
                    allowedCount = obj.optInt("allowed", 0),
                    blockedCount = obj.optInt("blocked", 0),
                    lastAt = obj.optLong("lastAt", 0L)
                )
            }
        } catch (_: Exception) {
            entries.clear()
        }
    }

    private fun persistLocked() {
        val store = prefs ?: return
        val array = JSONArray()
        for (entry in entries.values) {
            array.put(
                JSONObject()
                    .put("host", entry.host)
                    .put("purpose", entry.purpose)
                    .put("allowed", entry.allowedCount)
                    .put("blocked", entry.blockedCount)
                    .put("lastAt", entry.lastAt)
            )
        }
        store.edit().putString(KEY_ENTRIES, array.toString()).apply()
    }
}
