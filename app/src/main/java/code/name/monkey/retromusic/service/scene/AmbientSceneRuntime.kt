package code.name.monkey.retromusic.service.scene

import android.Manifest
import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import code.name.monkey.retromusic.util.PreferenceUtil

/**
 * C3 — Cableado real de la escena ambiente al volumen de reproducción.
 *
 * Antes [AmbientSceneController] existía pero nadie lo instanciaba y el factor de volumen
 * nunca llegaba al reproductor. Este runtime:
 *  - Escucha solo si el usuario activó C3, hay permiso de micrófono, **la música suena y la
 *    app está en primer plano** (Android restringe el micrófono en segundo plano y así nunca
 *    se escucha a escondidas).
 *  - Pasa cada análisis por [AmbientSceneController] (histéresis + debounce + piso 0.30).
 *  - Aplica el factor con una rampa suave al reproductor activo vía [sink].
 *  - Al pausar, salir de primer plano o desactivar C3, vuelve a 1.0 (sin atenuación).
 */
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

    /** Llamar una vez desde el servicio. [volumeSink] recibe el factor 0.30–1.0. */
    fun attach(context: Context, volumeSink: (Float) -> Unit) {
        sink = volumeSink
        if (app == null) {
            app = context.applicationContext as? Application
            app?.registerActivityLifecycleCallbacks(lifecycle)
            // El servicio puede arrancar con una actividad ya visible.
            startedActivities = 1
        }
    }

    fun detach() {
        stopListening()
        app?.unregisterActivityLifecycleCallbacks(lifecycle)
        app = null
        sink = null
    }

    fun onPlayStateChanged(isPlaying: Boolean) {
        playing = isPlaying
        reevaluate()
    }

    /** Re-evaluar tras cambiar la preferencia o conceder el permiso. */
    fun reevaluate() {
        main.post {
            val ctx = app ?: return@post
            val allowed = PreferenceUtil.sceneAmbientEnabled && playing && startedActivities > 0 &&
                ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
            if (allowed) startListening(ctx) else stopListening()
        }
    }

    private fun startListening(ctx: Context) {
        if (controller?.isActive == true) return
        val config = SceneConfig(enabled = true)
        val detector = MediaPipeAmbientSceneDetector(config)
        val ctrl = AmbientSceneController(ctx, detector).also { controller = it }
        ctrl.onFactorChanged = { factor ->
            main.post { setTarget(factor) }
        }
        ctrl.start()
        this.detector = detector
    }

    private fun stopListening() {
        controller?.stop()
        controller = null
        detector = null
        setTarget(1f)
    }

    private fun setTarget(value: Float) {
        target = value.coerceIn(SceneVolumePolicy.MIN_VOLUME_FACTOR, 1f)
        main.removeCallbacks(ramp)
        main.post(ramp)
    }
}
