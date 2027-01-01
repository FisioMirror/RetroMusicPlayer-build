package code.name.monkey.retromusic.service.audio

import android.media.audiofx.DynamicsProcessing
import android.os.Build
import androidx.annotation.RequiresApi

@RequiresApi(Build.VERSION_CODES.P)
internal class PlatformDynamicsController(sessionId: Int) {
    private val effect = DynamicsProcessing(sessionId)

    fun apply(settings: DynamicsSettings) {
        val channel = effect.getChannelByChannelIndex(0) ?: return
        val limiter = channel.limiter
        limiter.isEnabled = settings.enabled
        limiter.threshold = settings.thresholdDb
        limiter.ratio = settings.ratio
        limiter.attackTime = settings.attackMs / 1000f
        limiter.releaseTime = settings.releaseMs / 1000f
        limiter.postGain = settings.makeupGainDb
        effect.setAllChannelsTo(channel)
        effect.setEnabled(settings.enabled)
    }

    fun release() {
        effect.release()
    }
}
