package code.name.monkey.retromusic.service.scene

import android.Manifest
import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.pm.PackageManager
import android.media.projection.MediaProjection
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import code.name.monkey.retromusic.util.PreferenceUtil

object AmbientSceneRuntime {

    private val main = Handler(Looper.getMainLooper())
    private var app: Application? = null
    private var sink: ((Float) -> Unit)? = null
    private var detector: AmbientSceneDetector? = null
    private var controller: AmbientSceneController? = null
    private var startedActivities = 0
    private var playing = false
    private var applied = 1f
    private var target = 1f
    private var playbackProjection: MediaProjection? = null
    private var playbackProjectionCallback: MediaProjection.Callback? = null
    private var detectorUsesPlayback = false
    private const val RAMP_STEP = 0.05f
    private const val RAMP_TICK_MS = 60L

    private val ramp = object : Runnable {
        override fun run() {
            val diff = target - applied
            applied = if (kotlin.math.abs(diff) <= RAMP_STEP) target
            else applied + RAMP_STEP * kotlin.math.sign(diff)
            sink?.invoke(applied)
            if (applied != target) main.postDelayed(this, RAMP_TICK_MS)
        }
    }

    private val lifecycle = object : Application.ActivityLifecycleCallbacks {
        override fun onActivityStarted(activity: Activity) { startedActivities++; reevaluate() }
        override fun onActivityStopped(activity: Activity) {
            startedActivities = (startedActivities - 1).coerceAtLeast(0); reevaluate()
        }
        override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
        override fun onActivityResumed(activity: Activity) = Unit
        override fun onActivityPaused(activity: Activity) = Unit
        override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
        override fun onActivityDestroyed(activity: Activity) = Unit
    }

    fun attach(context: Context, volumeSink: (Float) -> Unit) {
        sink = volumeSink
        if (app == null) {
            app = context.applicationContext as? Application
            app?.registerActivityLifecycleCallbacks(lifecycle)
            startedActivities = 1
        }
        reevaluate()
    }

    fun detach() {
        stopListening()
        val projection = playbackProjection
        val callback = playbackProjectionCallback
        playbackProjection = null
        playbackProjectionCallback = null
        if (projection != null) {
            callback?.let(projection::unregisterCallback)
            projection.stop()
        }
        app?.unregisterActivityLifecycleCallbacks(lifecycle)
        app?.let(PlaybackCaptureService::stop)
        app = null
        sink = null
    }

    fun onPlayStateChanged(isPlaying: Boolean) {
        playing = isPlaying
        reevaluate()
    }

    fun setPlaybackProjection(projection: MediaProjection?) {
        val previous = playbackProjection
        if (previous === projection) {
            reevaluate()
            return
        }
        val previousCallback = playbackProjectionCallback
        playbackProjection = null
        playbackProjectionCallback = null
        stopListening()
        if (previous != null) {
            previousCallback?.let(previous::unregisterCallback)
            previous.stop()
        }
        playbackProjection = projection
        if (projection != null) registerProjectionCallback(projection)
        reevaluate()
    }

    private fun registerProjectionCallback(projection: MediaProjection) {
        val callback = object : MediaProjection.Callback() {
            override fun onStop() {
                if (playbackProjection !== projection) return
                playbackProjection = null
                playbackProjectionCallback = null
                PreferenceUtil.scenePlaybackCaptureEnabled = false
                stopListening()
                app?.let(PlaybackCaptureService::stop)
                reevaluate()
            }
        }
        playbackProjectionCallback = callback
        projection.registerCallback(callback, main)
    }

    fun clearPlaybackProjection() = setPlaybackProjection(null)

    fun hasPlaybackProjection(): Boolean = playbackProjection != null

    fun reevaluate() {
        main.post {
            val ctx = app ?: return@post
            val foreground = playing && startedActivities > 0
            val playbackAllowed = PreferenceUtil.scenePlaybackCaptureEnabled && foreground &&
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && playbackProjection != null &&
                ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
            val microphoneAllowed = PreferenceUtil.sceneAmbientEnabled && foreground &&
                ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
            when {
                playbackAllowed -> startPlaybackListening(ctx)
                microphoneAllowed -> startMicrophoneListening(ctx)
                else -> stopListening()
            }
        }
    }

    private fun startMicrophoneListening(ctx: Context) {
        if (controller?.isActive == true && !detectorUsesPlayback) return
        if (controller?.isActive == true) stopListening()
        val config = SceneConfig(enabled = true)
        val detector = MediaPipeAmbientSceneDetector(config)
        val ctrl = AmbientSceneController(ctx, detector, config = config).also { controller = it }
        ctrl.onFactorChanged = { factor -> main.post { setTarget(factor) } }
        ctrl.start()
        this.detector = detector
        detectorUsesPlayback = false
    }

    private fun startPlaybackListening(ctx: Context) {
        val projection = playbackProjection ?: return
        if (controller?.isActive == true && detectorUsesPlayback) return
        if (controller?.isActive == true) stopListening()
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        val config = SceneConfig(enabled = true)
        val detector = MediaPipeAmbientSceneDetector(config, projection)
        val ctrl = AmbientSceneController(ctx, detector).also { controller = it }
        ctrl.onFactorChanged = { factor -> main.post { setTarget(factor) } }
        ctrl.start()
        this.detector = detector
        detectorUsesPlayback = true
    }

    private fun stopListening() {
        controller?.stop()
        controller = null
        detector = null
        detectorUsesPlayback = false
        setTarget(1f)
    }

    private fun setTarget(value: Float) {
        target = value.coerceIn(SceneVolumePolicy.MIN_VOLUME_FACTOR, 1f)
        main.removeCallbacks(ramp)
        main.post(ramp)
    }
}
