package code.name.monkey.retromusic.service

import android.animation.Animator
import android.animation.ValueAnimator
import android.content.Context
import android.media.MediaPlayer
import androidx.core.animation.doOnEnd
import code.name.monkey.retromusic.service.playback.Playback
import code.name.monkey.retromusic.util.MotionPreferences
import code.name.monkey.retromusic.util.PreferenceUtil

class AudioFader {
    companion object {
        fun createFadeAnimator(
            context: Context,
            fadeInMp: MediaPlayer,
            fadeOutMp: MediaPlayer,
            endAction: (animator: Animator) -> Unit, /* Code to run when Animator Ends*/
            fadeDurationMs: Long? = null, // si es null, usa PreferenceUtil.crossFadeDuration (comportamiento por defecto)
            fadeInGain: Float = 1f, // N6: volumen final de la pista entrante (normalización/ambiente)
            fadeOutGain: Float = 1f, // N6: volumen inicial de la pista saliente
        ): Animator? {
            val animScale = MotionPreferences.animatorDurationScale(context)
            val baseDurationMs = fadeDurationMs ?: (PreferenceUtil.crossFadeDuration * 1000L)
            val duration = MotionPreferences.durationForAnimatorScale(baseDurationMs, animScale)
            return ValueAnimator.ofFloat(0f, 1f).apply {
                this.duration = duration
                if (duration == 0L) {
                    fadeInMp.setVolume(fadeInGain, fadeInGain)
                    fadeOutMp.setVolume(0f, 0f)
                }
                addUpdateListener { animation: ValueAnimator ->
                    val t = animation.animatedValue as Float
                    val inVol = t * fadeInGain
                    val outVol = (1 - t) * fadeOutGain
                    fadeInMp.setVolume(inVol, inVol)
                    fadeOutMp.setVolume(outVol, outVol)
                }
                doOnEnd {
                    endAction(it)
                }
            }
        }

        fun startFadeAnimator(
            playback: Playback,
            fadeIn: Boolean, /* fadeIn -> true  fadeOut -> false*/
            context: Context? = null,
            callback: Runnable? = null, /* Code to run when Animator Ends*/
        ) {
            val duration = PreferenceUtil.audioFadeDuration.toLong()
            if (duration == 0L || (context != null && MotionPreferences.shouldReduceMotion(context))) {
                playback.setVolume(if (fadeIn) 1f else 0f)
                callback?.run()
                return
            }
            val startValue = if (fadeIn) 0f else 1.0f
            val endValue = if (fadeIn) 1.0f else 0f
            val animator = ValueAnimator.ofFloat(startValue, endValue)
            animator.duration = duration
            animator.addUpdateListener { animation: ValueAnimator ->
                playback.setVolume(animation.animatedValue as Float)
            }
            animator.doOnEnd {
                callback?.run()
            }
            animator.start()
        }
    }
}