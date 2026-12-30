package code.name.monkey.retromusic.youtube

import android.content.Context
import android.content.Intent
import android.widget.EditText
import android.widget.TextView
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class YouTubeDownloadActivityIntentTest {
    private lateinit var context: Context

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        YouTubeDownloadPrefs.setEnabled(context, true)
    }

    @After
    fun tearDown() {
        YouTubeDownloadPrefs.setEnabled(context, false)
    }

    @Test
    fun sourceTextIsPreloadedWithoutStartingASearch() {
        val intent = Intent(context, YouTubeDownloadActivity::class.java)
            .putExtra(YouTubeDownloadActivity.EXTRA_SOURCE_TEXT, "rock instrumental")
        val activity = Robolectric.buildActivity(YouTubeDownloadActivity::class.java, intent)
            .setup()
            .get()

        assertEquals(
            "rock instrumental",
            activity.findViewById<EditText>(code.name.monkey.retromusic.R.id.yt_search_input)
                .text.toString()
        )
        assertEquals(
            activity.getString(code.name.monkey.retromusic.R.string.yt_status_input_loaded),
            activity.findViewById<TextView>(code.name.monkey.retromusic.R.id.yt_status_text)
                .text.toString()
        )
    }
}
