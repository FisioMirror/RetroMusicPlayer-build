package code.name.monkey.retromusic.service.tagflow

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import code.name.monkey.retromusic.R
import code.name.monkey.retromusic.util.PreferenceUtil

/**
 * Reproduce previews de 30 s (Deezer/iTunes) para confirmar coincidencias de metadatos.
 *
 * Reglas de diseño:
 * - **No usa** [code.name.monkey.retromusic.helper.MusicPlayerRemote]: el preview se superpone
 *   a la reproducción principal y **no la interrumpe**.
 * - Solo hay un preview activo a la vez: invocar [play] detiene el previo si lo hubiera.
 * - [stop] / [releaseCurrent] son idempotentes.
 * - Al salir de la activity/pantalla, llamá a [stop] para liberar el [MediaPlayer].
 */
object PreviewPlayer {

    @Volatile private var current: MediaPlayer? = null

    /**
     * Reproduce [url]. Si ya hay un preview sonando, lo detiene antes de empezar el nuevo.
     * [onStarted] se invoca cuando el preview empieza a reproducirse; [onError] si falla.
     */
    fun play(
        context: Context,
        url: String,
        onStarted: () -> Unit,
        onError: (String?) -> Unit
    ) {
        stop()
        val remote = url.startsWith("http://", ignoreCase = true) ||
            url.startsWith("https://", ignoreCase = true)
        if (remote && !PreferenceUtil.networkMetadataEnabled) {
            onError(context.getString(R.string.network_metadata_disabled))
            return
        }
        val mp = MediaPlayer().apply {
            setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
        }
        try {
            mp.setDataSource(url)
        } catch (e: Exception) {
            onError(e.message)
            mp.release()
            return
        }
        mp.setOnPreparedListener { prepared ->
            // Si entre tanto se pidió otro preview (o se detuvo), no arrancar este.
            if (current !== mp) return@setOnPreparedListener
            prepared.start()
            onStarted()
        }
        mp.setOnCompletionListener { completed ->
            if (current === completed) {
                current = null
            }
            completed.release()
        }
        mp.setOnErrorListener { _, what, extra ->
            onError("MediaPlayer error ($what/$extra)")
            if (current === mp) {
                current = null
            }
            mp.release()
            true
        }
        current = mp
        try {
            mp.prepareAsync()
        } catch (e: Exception) {
            onError(e.message)
            if (current === mp) {
                current = null
            }
            mp.release()
        }
    }

    /** Detiene y libera el preview actual, si lo hay. Idempotente. */
    fun stop() {
        current?.let { release(it) }
        current = null
    }

    /** Alias idempotente de [stop]. */
    fun releaseCurrent() = stop()

    /** Indica si hay un preview reproduciéndose en este momento. */
    val isPlaying: Boolean
        get() = current?.isPlaying == true

    private fun release(mp: MediaPlayer) {
        mp.setOnPreparedListener(null)
        mp.setOnCompletionListener(null)
        mp.setOnErrorListener(null)
        try {
            mp.stop()
        } catch (_: IllegalStateException) {
            // Ya detenido o nunca preparado: nada que liberar más allá de release().
        }
        mp.release()
    }
}
