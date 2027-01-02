package code.name.monkey.retromusic.service.djia

import android.content.Context
import code.name.monkey.retromusic.db.DjIntroOutroMarkerDao
import code.name.monkey.retromusic.db.DjIntroOutroMarkerEntity
import code.name.monkey.retromusic.model.Song
import code.name.monkey.retromusic.service.vault.isVaultContent
import code.name.monkey.retromusic.util.PreferenceUtil
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.koin.java.KoinJavaComponent
import java.util.concurrent.ConcurrentHashMap

/**
 * DJ-A1 — Transiciones con marcadores reales de silencio.
 *
 * Antes los marcadores de intro/outro solo se calculaban a mano (botón en la sesión DJ) y
 * `CrossFadeMarkerSource` nunca recibía datos, así que el crossfade adaptativo no tenía efecto.
 * Este almacén:
 *  1. Lee de Room los marcadores de la pista actual y la siguiente (caché en memoria).
 *  2. Si faltan y el usuario lo permite, **los analiza en segundo plano** (30 s de cabeza y
 *     cola, igual que DJ-A4), nunca para canciones del baúl.
 *  3. Expone decisiones puras: cuándo empezar el crossfade (al inicio del silencio final, sin
 *     "aire muerto") y desde dónde arrancar la siguiente (saltando su silencio inicial).
 *
 * Nunca recorta ni modifica archivos (Regla 9): solo decide posiciones de reproducción.
 */
object CrossfadeMarkerStore {

    data class Edge(
        val songId: Long,
        val introMs: Long,
        val outroMs: Long,
        val durationMs: Long,
        val confidence: Float,
    ) {
        val tailSilenceMs: Long get() = (durationMs - outroMs).coerceAtLeast(0L)
    }

    /** Confianza mínima para mover posiciones (más estricta que para solo acortar rampas). */
    const val MIN_CONFIDENCE = 0.6f

    /** Silencios más cortos que esto se respetan: forman parte de la música. */
    const val MIN_TRIM_MS = 700L

    /** No se saltan intros "silenciosas" más largas que esto (probable intro suave real). */
    const val MAX_INTRO_SKIP_MS = 12_000L

    /** Margen previo al primer sonido para no comerse el ataque de la pista. */
    const val PRE_ROLL_MS = 150L

    private const val HEAD_SECONDS = 30
    private const val TAIL_SECONDS = 30

    private val NONE = Edge(-1L, 0L, 0L, 0L, 0f)
    private val cache = ConcurrentHashMap<Long, Edge>()
    private val inFlight = ConcurrentHashMap.newKeySet<Long>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun cached(songId: Long): Edge? = cache[songId]?.takeIf { it !== NONE }

    fun invalidate(songId: Long) {
        cache.remove(songId)
    }

    // ── Decisiones puras ──────────────────────────────────────────────────────

    /** Momento (ms) en que "termina la música" de la pista; [totalMs] si no hay datos fiables. */
    fun effectiveEndMs(edge: Edge?, totalMs: Long): Long {
        if (edge == null || totalMs <= 0L || edge.confidence < MIN_CONFIDENCE) return totalMs
        if (edge.durationMs > 0L && kotlin.math.abs(edge.durationMs - totalMs) > 3_000L) return totalMs
        if (edge.tailSilenceMs < MIN_TRIM_MS) return totalMs
        // Seguridad: nunca cortar más de la mitad de la pista ni dejar menos de 30 s.
        if (edge.outroMs < totalMs / 2 || edge.outroMs < 30_000L) return totalMs
        return edge.outroMs.coerceAtMost(totalMs)
    }

    /** Posición inicial (ms) de la pista entrante para saltar su silencio inicial; 0 si no aplica. */
    fun startOffsetMs(edge: Edge?): Long {
        if (edge == null || edge.confidence < MIN_CONFIDENCE) return 0L
        if (edge.introMs < MIN_TRIM_MS || edge.introMs > MAX_INTRO_SKIP_MS) return 0L
        return (edge.introMs - PRE_ROLL_MS).coerceAtLeast(0L)
    }

    /** Marcadores en el formato que espera [DjAdaptiveCrossfade.plan]. */
    fun planMarkers(outgoing: Edge?, incoming: Edge?): SilenceDetector.Markers? {
        if (outgoing == null && incoming == null) return null
        val conf = listOfNotNull(outgoing?.confidence, incoming?.confidence).minOrNull() ?: 0f
        return SilenceDetector.Markers(
            durationMs = incoming?.durationMs ?: 0L,
            introMs = incoming?.introMs ?: 0L,
            outroMs = outgoing?.tailSilenceMs ?: 0L,
            internalSilences = emptyList(),
            confidence = conf,
            effectiveThresholdDb = SilenceDetector.DEFAULT_THRESHOLD_DB,
            allSilent = false,
        )
    }

    // ── Carga / análisis ──────────────────────────────────────────────────────

    /** Asegura marcadores de [songs] en caché; idempotente y barato si ya están. */
    fun ensure(context: Context, vararg songs: Song?) {
        val app = context.applicationContext
        for (song in songs) {
            if (song == null || song.id <= 0L || song == Song.emptySong) continue
            if (cache.containsKey(song.id) || !inFlight.add(song.id)) continue
            scope.launch {
                try {
                    cache[song.id] = load(app, song) ?: NONE
                } catch (_: Throwable) {
                    cache[song.id] = NONE
                } finally {
                    inFlight.remove(song.id)
                }
            }
        }
    }

    private suspend fun load(context: Context, song: Song): Edge? {
        val dao = runCatching {
            KoinJavaComponent.get<DjIntroOutroMarkerDao>(DjIntroOutroMarkerDao::class.java)
        }.getOrNull() ?: return null
        dao.getForSong(song.id)?.let { return it.toEdge() }
        if (!PreferenceUtil.djA1AutoAnalyze) return null
        if (song.isVaultContent(context) || song.data.isBlank()) return null
        return analyze(song)?.also { dao.upsert(it) }?.toEdge()
    }

    private fun analyze(song: Song): DjIntroOutroMarkerEntity? {
        val config = SilenceDetector.Config(
            thresholdDb = PreferenceUtil.djA4ThresholdDb.toFloat(),
            minSilenceMs = PreferenceUtil.djA4MinSilenceMs
        )
        val head = AudioPcmDecoder.decodeToPcm16(song.data, HEAD_SECONDS)
            ?.let { SilenceDetector.detectPcm16(it.pcm, it.sampleRate, it.channels, config) }
        val tail = AudioPcmDecoder.decodeToPcm16Tail(song.data, TAIL_SECONDS)
            ?.let { SilenceDetector.detectPcm16(it.pcm, it.sampleRate, it.channels, config) }
        if (head == null && tail == null) return null
        val merged = SilenceEdgeMerger.merge(song.duration, head, tail, TAIL_SECONDS)
        return DjIntroOutroMarkerEntity(
            songId = song.id,
            introMs = merged.introMs,
            outroMs = merged.outroMs,
            durationMs = merged.durationMs,
            internalSilences = SilenceDetector.encodeRanges(head?.internalSilences ?: emptyList()),
            thresholdDb = merged.effectiveThresholdDb,
            minSilenceMs = PreferenceUtil.djA4MinSilenceMs,
            confidence = merged.confidence,
            source = "dsp",
            analyzedAt = System.currentTimeMillis()
        )
    }

    private fun DjIntroOutroMarkerEntity.toEdge() =
        Edge(songId, introMs, outroMs, durationMs, confidence)
}
