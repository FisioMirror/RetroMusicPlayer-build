package code.name.monkey.retromusic.util

import android.animation.Animator
import android.content.Context
import android.provider.Settings
import android.view.ViewPropertyAnimator

object MotionPreferences {
    fun animatorDurationScale(context: Context): Float = try {
        Settings.Global.getFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f
        )
    } catch (_: Exception) {
        1f
    }

    fun shouldReduceMotion(context: Context): Boolean = animatorDurationScale(context) <= 0f

    internal fun durationForAnimatorScale(baseDurationMs: Long, animatorScale: Float): Long =
        if (baseDurationMs <= 0L || animatorScale <= 0f) {
            0L
        } else {
            (baseDurationMs.toFloat() / animatorScale).toLong().coerceAtLeast(0L)
        }
}

fun <T : Animator> T.respectReducedMotion(context: Context): T {
    if (MotionPreferences.shouldReduceMotion(context)) duration = 0L
    return this
}

fun ViewPropertyAnimator.respectReducedMotion(context: Context): ViewPropertyAnimator {
    if (MotionPreferences.shouldReduceMotion(context)) setDuration(0L)
    return this
}
