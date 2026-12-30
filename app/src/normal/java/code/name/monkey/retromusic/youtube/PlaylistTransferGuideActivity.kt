package code.name.monkey.retromusic.youtube

import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.core.net.toUri
import code.name.monkey.retromusic.R

class PlaylistTransferGuideActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_playlist_transfer_guide)
        setTitle(R.string.yt_guide_title)
        findViewById<android.view.View>(R.id.btnGuideTuneMyMusic)?.setOnClickListener {
            openUrl("https://www.tunemymusic.com/")
        }
        findViewById<android.view.View>(R.id.btnGuideSoundiiz)?.setOnClickListener {
            openUrl("https://soundiiz.com/")
        }
        findViewById<android.view.View>(R.id.btnGuideOpenPoc)?.setOnClickListener {
            startActivity(Intent(this, YouTubeDownloadActivity::class.java))
        }
    }

    private fun openUrl(url: String) {
        runCatching { startActivity(Intent(Intent.ACTION_VIEW, url.toUri())) }
    }
}
