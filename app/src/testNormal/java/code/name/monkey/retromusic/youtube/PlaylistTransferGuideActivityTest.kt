package code.name.monkey.retromusic.youtube

import android.widget.Button
import android.widget.EditText
import code.name.monkey.retromusic.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class PlaylistTransferGuideActivityTest {

    @Test
    fun playlistLinkIsForwardedToPoc() {
        val activity = Robolectric.buildActivity(PlaylistTransferGuideActivity::class.java)
            .setup()
            .get()
        val source = "https://www.youtube.com/playlist?list=PL123456"
        activity.findViewById<EditText>(R.id.guidePlaylistInput).setText(source)

        activity.findViewById<Button>(R.id.btnGuideOpenPoc).performClick()

        val intent = shadowOf(activity).nextStartedActivity
        assertNotNull(intent)
        assertEquals(YouTubeDownloadActivity::class.java.name, intent.component?.className)
        assertEquals(source, intent.getStringExtra(YouTubeDownloadActivity.EXTRA_SOURCE_TEXT))
    }

    @Test
    fun emptyInputOpensPocWithoutSource() {
        val activity = Robolectric.buildActivity(PlaylistTransferGuideActivity::class.java)
            .setup()
            .get()

        activity.findViewById<Button>(R.id.btnGuideOpenPoc).performClick()

        val intent = shadowOf(activity).nextStartedActivity
        assertNotNull(intent)
        assertEquals(YouTubeDownloadActivity::class.java.name, intent.component?.className)
        assertNull(intent.getStringExtra(YouTubeDownloadActivity.EXTRA_SOURCE_TEXT))
    }
}
