package code.name.monkey.retromusic.service

import android.animation.Animator
import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.net.Uri
import android.os.PowerManager
import android.util.Log
import androidx.core.net.toUri
import code.name.monkey.retromusic.R
import code.name.monkey.retromusic.extensions.showToast
import code.name.monkey.retromusic.helper.MusicPlayerRemote
import code.name.monkey.retromusic.model.Song
import code.name.monkey.retromusic.service.AudioFader.Companion.createFadeAnimator
import code.name.monkey.retromusic.service.playback.Playback.PlaybackCallbacks
import code.name.monkey.retromusic.service.vault.VaultCryptoStore
import code.name.monkey.retromusic.service.vault.playbackUri
import code.name.monkey.retromusic.service.djia.AlbumTransitionDetector
import code.name.monkey.retromusic.service.djia.CrossfadeMarkerStore
import code.name.monkey.retromusic.service.djia.DjAdaptiveCrossfade
import code.name.monkey.retromusic.service.djia.SilenceDetector
import code.name.monkey.retromusic.service.loudness.LoudnessPlayback
import code.name.monkey.retromusic.util.PreferenceUtil
import code.name.monkey.retromusic.util.PreferenceUtil.playbackPitch
import code.name.monkey.retromusic.util.PreferenceUtil.playbackSpeed
import code.name.monkey.retromusic.util.logE
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/** @author Prathamesh M */

/*
* To make Crossfade work we need two MediaPlayer's
* Basically, we switch back and forth between those two mp's
* e.g. When song is about to end (Reaches Crossfade duration) we let current mediaplayer
* play but with decreasing volume and start the player with the next song with increasing volume
* and vice versa for upcoming song and so on.
*/
class CrossFadePlayer(context: Context) : AudioManagerPlayback(context),
    MediaPlayer.OnErrorListener, MediaPlayer.OnCompletionListener {

    private var currentPlayer: CurrentPlayer = CurrentPlayer.NOT_SET
    private var player1 = MediaPlayer()
    private var player2 = MediaPlayer()
    private var durationListener = DurationListener()
    private var mIsInitialized = false
    private var hasDataSource: Boolean = false /* Whether first player has DataSource */
    private var nextDataSource: String? = null
    private var crossFadeAnimator: Animator? = null
    private val vaultPlaybackCopies = ConcurrentHashMap<MediaPlayer, File>()
    override var callbacks: PlaybackCallbacks? = null
    private var crossFadeDuration = PreferenceUtil.crossFadeDuration
    var isCrossFading = false

    /** N6 — factor de normalización (ReplayGain/R128/LUFS) de la pista cargada en cada MediaPlayer. */
    private val loudnessGains = ConcurrentHashMap<MediaPlayer, Float>()

    /** N6 — songs cargadas en cada MediaPlayer, para recalcular si cambian los ajustes. */
    private val loadedSongs = ConcurrentHashMap<MediaPlayer, Song>()

    /** Último volumen pedido por el fader/ducking (antes de aplicar ambiente y normalización). */
    private var requestedVolume = 1f

    private val loudnessListener: () -> Unit = {
        loadedSongs.forEach { (mp, song) ->
            loudnessGains[mp] = LoudnessPlayback.resolve(context, song, vaultPlaybackCopies[mp]).factor
        }
        if (!isCrossFading) applyVolume(requestedVolume)
    }

    private fun loudnessGain(mp: MediaPlayer?): Float = mp?.let { loudnessGains[it] } ?: 1f

    init {
        player1.setWakeMode(context, PowerManager.PARTIAL_WAKE_LOCK)
        player2.setWakeMode(context, PowerManager.PARTIAL_WAKE_LOCK)
        currentPlayer = CurrentPlayer.PLAYER_ONE
        LoudnessPlayback.addListener(loudnessListener)
    }

    override fun start(): Boolean {
        super.start()
        durationListener.start()
        resumeFade()
        return try {
            getCurrentPlayer()?.start()
            if (isCrossFading) {
                getNextPlayer()?.start()
            }
            true
        } catch (e: IllegalStateException) {
            e.printStackTrace()
            false
        }
    }

    override fun release() {
        stop()
        cancelFade()
        getCurrentPlayer()?.release()
        getNextPlayer()?.release()
        clearVaultPlaybackCopies()
        durationListener.cancel()
        LoudnessPlayback.removeListener(loudnessListener)
        loudnessGains.clear()
        loadedSongs.clear()
    }

    override fun stop() {
        super.stop()
        getCurrentPlayer()?.let {
            it.reset()
            releaseVaultPlaybackCopy(it)
        }
        mIsInitialized = false
    }

    override fun pause(): Boolean {
        super.pause()
        durationListener.stop()
        pauseFade()
        getCurrentPlayer()?.let {
            if (it.isPlaying) {
                it.pause()
            }
        }
        getNextPlayer()?.let {
            if (it.isPlaying) {
                it.pause()
            }
        }
        return true
    }

    override fun seek(whereto: Int, force: Boolean): Int {
        if (force) {
            endFade()
        }
        getNextPlayer()?.stop()
        return try {
            getCurrentPlayer()?.seekTo(whereto)
            whereto
        } catch (e: java.lang.IllegalStateException) {
            e.printStackTrace()
            -1
        }
    }

    /** Factor de volumen de la escena ambiente (1.0f = sin atenuación). Se puede actualizar
     * desde [AmbientSceneController.currentVolumeFactor()] para aplicar C3 (escena ambiente). */
    var ambientVolumeFactor: Float = 1f
        set(value) {
            field = value.coerceIn(0f, 1f)
            // C3: aplicar en vivo salvo durante un crossfade (el fader ya usa el factor).
            if (!isCrossFading) applyVolume(requestedVolume)
        }

    override fun setVolume(vol: Float): Boolean {
        cancelFade()
        requestedVolume = vol
        return applyVolume(vol)
    }

    private fun applyVolume(vol: Float): Boolean {
        val effectiveVol = vol * ambientVolumeFactor * loudnessGain(getCurrentPlayer())
        return try {
            getCurrentPlayer()?.setVolume(effectiveVol, effectiveVol)
            true
        } catch (e: IllegalStateException) {
            e.printStackTrace()
            false
        }
    }

    override val isInitialized: Boolean
        get() = mIsInitialized

    override val isPlaying: Boolean
        get() = mIsInitialized && getCurrentPlayer()?.isPlaying == true

    override fun setDataSource(
        song: Song,
        force: Boolean,
        completion: (success: Boolean) -> Unit,
    ) {
        if (force) hasDataSource = false
        mIsInitialized = false
        /* We've already set DataSource if initialized is true in setNextDataSource */
        if (!hasDataSource) {
            getCurrentPlayer()?.let {
                // setDataSourceImpl descifra VaultSong a una caché privada temporal; el resto
                // sigue usando las rutas habituales de MediaStore o archivos locales.
                setDataSourceImpl(it, song.playbackUri().toString(), song) { success ->
                    mIsInitialized = success
                    completion(success)
                }
            }
            hasDataSource = true
        } else {
            completion(true)
            mIsInitialized = true
        }
    }

    override fun setNextDataSource(path: Uri?) {
        // Store the next song path in nextDataSource, we'll need this just in case
        // if the user closes the app, then we can't get the nextSong from musicService
        // As MusicPlayerRemote won't have access to the musicService
        nextDataSource = path.toString()
    }

    override fun setAudioSessionId(sessionId: Int): Boolean {
        return try {
            getCurrentPlayer()?.audioSessionId = sessionId
            true
        } catch (e: IllegalArgumentException) {
            e.printStackTrace()
            false
        } catch (e: IllegalStateException) {
            e.printStackTrace()
            false
        }
    }

    override val audioSessionId: Int
        get() = getCurrentPlayer()?.audioSessionId!!

    /**
     * Gets the duration of the file.
     *
     * @return The duration in milliseconds
     */
    override fun duration(): Int {
        return if (!mIsInitialized) {
            -1
        } else try {
            getCurrentPlayer()?.duration!!
        } catch (e: IllegalStateException) {
            e.printStackTrace()
            -1
        }
    }

    /**
     * Gets the current position in audio.
     * @return The position in milliseconds
     */
    override fun position(): Int {
        return if (!mIsInitialized) {
            -1
        } else try {
            getCurrentPlayer()?.currentPosition!!
        } catch (e: IllegalStateException) {
            e.printStackTrace()
            -1
        }
    }

    override fun onCompletion(mp: MediaPlayer?) {
        mp?.let(::releaseVaultPlaybackCopy)
        if (mp == getCurrentPlayer()) {
            callbacks?.onTrackEnded()
        }
    }

    private fun getCurrentPlayer(): MediaPlayer? {
        return when (currentPlayer) {
            CurrentPlayer.PLAYER_ONE -> {
                player1
            }

            CurrentPlayer.PLAYER_TWO -> {
                player2
            }

            CurrentPlayer.NOT_SET -> {
                null
            }
        }
    }

    private fun getNextPlayer(): MediaPlayer? {
        return when (currentPlayer) {
            CurrentPlayer.PLAYER_ONE -> {
                player2
            }

            CurrentPlayer.PLAYER_TWO -> {
                player1
            }

            CurrentPlayer.NOT_SET -> {
                null
            }
        }
    }

    private fun crossFade(fadeInMp: MediaPlayer, fadeOutMp: MediaPlayer, markers: SilenceDetector.Markers? = null) {
        isCrossFading = true
        // Opt-in DJ-A1: crossfade adaptativo según marcadores de silencio.
        // Si no está habilitado o el crossfade base está apagado (duration == 0),
        // se usa el comportamiento por defecto de createFadeAnimator.
        var fadeDurationMs: Long? = null
        if (PreferenceUtil.djA1AdaptiveCrossfade && PreferenceUtil.isCrossfadeEnabled) {
            // Usar los marcadores pasados explícitamente, o los marcadores pendientes
            // establecidos vía CrossFadeMarkerSource, o null si no hay datos.
            // DJ-A1: marcadores reales de Room/análisis automático de la saliente y la entrante.
            val effectiveMarkers = markers ?: CrossFadeMarkerSource.markers
                ?: CrossfadeMarkerStore.planMarkers(
                    outgoing = loadedSongs[fadeOutMp]?.let { CrossfadeMarkerStore.cached(it.id) },
                    incoming = loadedSongs[fadeInMp]?.let { CrossfadeMarkerStore.cached(it.id) }
                )
            CrossFadeMarkerSource.markers = null // consumir y limpiar
            val plan = DjAdaptiveCrossfade.plan(
                markers = effectiveMarkers,
                enabled = true,
                defaultFadeMs = PreferenceUtil.crossFadeDuration * 1000L
            )
            fadeDurationMs = plan.fadeInMs
        }
        crossFadeAnimator = createFadeAnimator(
            context = context,
            fadeInMp = fadeInMp,
            fadeOutMp = fadeOutMp,
            fadeDurationMs = fadeDurationMs,
            fadeInGain = loudnessGain(fadeInMp) * ambientVolumeFactor,
            fadeOutGain = loudnessGain(fadeOutMp) * ambientVolumeFactor,
            endAction = {
                crossFadeAnimator = null
                durationListener.start()
                isCrossFading = false
            }
        )
        crossFadeAnimator?.start()
    }

    private fun endFade() {
        crossFadeAnimator?.end()
        crossFadeAnimator = null
    }

    private fun cancelFade() {
        crossFadeAnimator?.cancel()
        crossFadeAnimator = null
    }

    private fun pauseFade() {
        crossFadeAnimator?.pause()
    }

    private fun resumeFade() {
        if (crossFadeAnimator?.isPaused == true) {
            crossFadeAnimator?.resume()
        }
    }

    override fun onError(mp: MediaPlayer?, what: Int, extra: Int): Boolean {
        mIsInitialized = false
        player1.release()
        player2.release()
        clearVaultPlaybackCopies()
        player1 = MediaPlayer()
        player2 = MediaPlayer()
        player1.setWakeMode(context, PowerManager.PARTIAL_WAKE_LOCK)
        player2.setWakeMode(context, PowerManager.PARTIAL_WAKE_LOCK)
        mIsInitialized = true
        context.showToast(R.string.unplayable_file)
        logE(what.toString() + extra)
        return false
    }

    enum class CurrentPlayer {
        PLAYER_ONE,
        PLAYER_TWO,
        NOT_SET
    }

    inner class DurationListener : CoroutineScope by crossFadeScope() {

        private var job: Job? = null

        fun start() {
            job?.cancel()
            job = launch {
                while (isActive) {
                    delay(250)
                    onDurationUpdated(position(), duration())
                }
            }
        }

        fun stop() {
            job?.cancel()
        }
    }

    fun onDurationUpdated(progress: Int, total: Int) {
        // DJ-A1: con marcadores fiables, la transición arranca donde termina la música
        // (inicio del silencio final) en vez de al final del archivo.
        val adaptive = PreferenceUtil.djA1AdaptiveCrossfade && PreferenceUtil.isCrossfadeEnabled
        val end = if (adaptive) {
            val current = MusicPlayerRemote.currentSong
            CrossfadeMarkerStore.ensure(context, current, MusicPlayerRemote.nextSong)
            if (PreferenceUtil.djA1TrimSilence) {
                CrossfadeMarkerStore.effectiveEndMs(
                    CrossfadeMarkerStore.cached(current.id), total.toLong()
                ).toInt()
            } else total
        } else total
        if (total > 0 && !isCrossFading && (end - progress).div(1000) == crossFadeDuration) {
            getNextPlayer()?.let { player ->
                val nextSong = MusicPlayerRemote.nextSong
                // Switch to other player (Crossfade) only if next song exists
                // If we get an empty song it's can be because the app was cleared from background
                // And MusicPlayerRemote don't have access to MusicService
                if (nextSong != null && nextSong != Song.emptySong) {
                    val currentSong = MusicPlayerRemote.currentSong
                    val currentAlbumTrackCount = MusicPlayerRemote.playingQueue
                        .count { it.albumId > 0L && it.albumId == currentSong.albumId }
                        .takeIf { currentSong.albumId > 0L }
                    if (PreferenceUtil.protectContinuousAlbums &&
                        !AlbumTransitionDetector.shouldCrossfade(
                            currentSong,
                            nextSong,
                            currentAlbumTrackCount
                        )
                    ) {
                        return
                    }
                    nextDataSource = null
                    setDataSourceImpl(player, nextSong.playbackUri().toString(), nextSong) { success ->
                        if (success) {
                            // DJ-A1: saltar el silencio inicial de la entrante (sin tocar el archivo).
                            if (adaptive && PreferenceUtil.djA1TrimSilence) {
                                val offset = CrossfadeMarkerStore.startOffsetMs(
                                    CrossfadeMarkerStore.cached(nextSong.id)
                                )
                                if (offset > 0L) runCatching { player.seekTo(offset.toInt()) }
                            }
                            switchPlayer()
                        }
                    }

                }
                // So we have to use the previously stored nextDataSource value
                else if (!nextDataSource.isNullOrEmpty()) {
                    setDataSourceImpl(player, nextDataSource!!) { success ->
                        if (success) switchPlayer()
                        nextDataSource = null
                    }
                }
            }
        }
    }

    private fun switchPlayer() {
        getNextPlayer()?.start()
        crossFade(getNextPlayer()!!, getCurrentPlayer()!!)
        currentPlayer =
            if (currentPlayer == CurrentPlayer.PLAYER_ONE || currentPlayer == CurrentPlayer.NOT_SET) {
                CurrentPlayer.PLAYER_TWO
            } else {
                CurrentPlayer.PLAYER_ONE
            }
        callbacks?.onTrackEndedWithCrossfade()
    }

    override fun setCrossFadeDuration(duration: Int) {
        crossFadeDuration = duration
    }

    override fun setPlaybackSpeedPitch(speed: Float, pitch: Float) {
        getCurrentPlayer()?.setPlaybackSpeedPitch(speed, pitch)
        if (getNextPlayer()?.isPlaying == true) {
            getNextPlayer()?.setPlaybackSpeedPitch(speed, pitch)
        }
    }

    private fun setDataSourceImpl(
        player: MediaPlayer,
        path: String,
        song: Song? = null,
        completion: (success: Boolean) -> Unit,
    ) {
        player.reset()
        releaseVaultPlaybackCopy(player)
        try {
            val sourceUri = path.toUri()
            val sourceFile = sourceUri.path?.let { File(it) }
            val vaultFile = sourceFile?.takeIf { VaultCryptoStore.isVaultFile(context, it) }
            val playbackFile = vaultFile?.let {
                VaultCryptoStore.createPlaybackCopy(context, it)
            }
            if (playbackFile != null) {
                vaultPlaybackCopies[player] = playbackFile
                player.setDataSource(context, Uri.fromFile(playbackFile))
            } else if (sourceUri.scheme == "content" || sourceUri.scheme == "file") {
                // MediaStore and ordinary local files continue through their existing URI path.
                player.setDataSource(context, sourceUri)
            } else {
                player.setDataSource(path)
            }
            player.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            player.playbackParams =
                PlaybackParams().setSpeed(playbackSpeed).setPitch(playbackPitch)
            // N6: normalización por pista (solo lectura de tags; nunca toca el archivo).
            if (song != null) {
                loadedSongs[player] = song
                loudnessGains[player] =
                    LoudnessPlayback.resolve(context, song, playbackFile).factor
            } else {
                loadedSongs.remove(player)
                loudnessGains.remove(player)
            }
            if (player == getCurrentPlayer() && !isCrossFading) {
                val v = requestedVolume * ambientVolumeFactor * loudnessGain(player)
                player.setVolume(v, v)
            }

            player.setOnPreparedListener {
                player.setOnPreparedListener(null)
                completion(true)
            }
            player.prepare()
        } catch (e: Exception) {
            runCatching { player.reset() }
            releaseVaultPlaybackCopy(player)
            completion(false)
            e.printStackTrace()
        }
        player.setOnCompletionListener(this)
        player.setOnErrorListener(this)
    }

    private fun releaseVaultPlaybackCopy(player: MediaPlayer) {
        val copy = vaultPlaybackCopies[player] ?: return
        if (!copy.exists() || copy.delete()) {
            vaultPlaybackCopies.remove(player, copy)
        } else {
            Log.e(TAG, "Could not remove a temporary private playback cache")
        }
    }

    private fun clearVaultPlaybackCopies() {
        vaultPlaybackCopies.keys.toList().forEach(::releaseVaultPlaybackCopy)
    }

    companion object {
        val TAG: String = CrossFadePlayer::class.java.simpleName
    }
}

internal fun crossFadeScope(): CoroutineScope = CoroutineScope(Job() + Dispatchers.Default)

fun MediaPlayer.setPlaybackSpeedPitch(speed: Float, pitch: Float) {
    val wasPlaying = isPlaying
    playbackParams = PlaybackParams().setSpeed(speed).setPitch(pitch)
    if (!wasPlaying) {
        pause()
    }
}

/**
 * E1/DJ-A1 — Fuente de marcadores de silencio para el crossfade adaptativo.
 *
 * Permite establecer los marcadores de silencio del próximo track desde fuera de
 * [CrossFadePlayer] (por ejemplo, desde [MainModule] con acceso a Room). Los marcadores
 * se consumen automáticamente en la próxima llamada a [CrossFadePlayer.crossFade] y se
 * limpian después de usarlos, evitando fugas de estado entre transiciones.
 */
object CrossFadeMarkerSource {
    /**
     * Marcadores de silencio del próximo track, o null si no hay datos disponibles.
     * El setter de la propiedad (`markers = ...` / `CrossFadeMarkerSource.markers = ...`) establece
     * los marcadores; no hace falta un `fun setMarkers` aparte (colisionaba en la JVM).
     */
    var markers: SilenceDetector.Markers? = null
}