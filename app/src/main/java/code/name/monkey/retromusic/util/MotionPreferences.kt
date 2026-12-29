package code.name.monkey.retromusic.util

import android.content.Context
import android.provider.Settings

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
