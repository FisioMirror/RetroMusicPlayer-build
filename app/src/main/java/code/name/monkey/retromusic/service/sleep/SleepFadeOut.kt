package code.name.monkey.retromusic.service.sleep

import android.animation.ValueAnimator
import android.content.Context
import android.view.animation.DecelerateInterpolator
import androidx.core.animation.doOnEnd
import code.name.monkey.retromusic.util.respectReducedMotion

/**
 * N7 — Fundido de salida del temporizador. Curva desacelerada: el volumen baja rápido al
 * principio y muy suave al final, que es como se percibe natural al quedarse dormido.
 */
class SleepFadeOut(
    private val setVolume: (Float) -> Unit,
    private val onFinished: () -> Unit,
    private val context: Context? = null,
) {
    private var animator: ValueAnimator? = null
    private var cancelled = false

    val isRunning: Boolean get() = animator?.isRunning == true

    fun start(durationMs: Long) {
        cancel(restoreVolume = false)
        cancelled = false
        if (durationMs <= 0) {
            onFinished()
            return
        }
        animator = ValueAnimator.ofFloat(1f, 0f).apply {
            duration = durationMs
            interpolator = DecelerateInterpolator(1.6f)
            addUpdateListener { setVolume(it.animatedValue as Float) }
            doOnEnd {
                if (!cancelled) {
                    onFinished()
                    setVolume(1f)
                }
            }
            if (context != null) respectReducedMotion(context)
            start()
        }
    }

    fun cancel(restoreVolume: Boolean = true) {
        val wasRunning = animator != null
        cancelled = true
        animator?.cancel()
        animator = null
        if (restoreVolume && wasRunning) setVolume(1f)
    }
}
