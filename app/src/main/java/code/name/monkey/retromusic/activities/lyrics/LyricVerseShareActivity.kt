package code.name.monkey.retromusic.activities.lyrics

import android.content.ClipData
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.core.os.BundleCompat
import androidx.core.view.drawToBitmap
import androidx.core.content.FileProvider
import code.name.monkey.retromusic.R
import code.name.monkey.retromusic.activities.base.AbsThemeActivity
import code.name.monkey.retromusic.databinding.ActivityLyricVerseShareBinding
import code.name.monkey.retromusic.glide.RetroGlideExtension
import code.name.monkey.retromusic.glide.RetroGlideExtension.songCoverOptions
import code.name.monkey.retromusic.model.Song
import code.name.monkey.retromusic.service.vault.isVaultContent
import com.bumptech.glide.Glide
import java.io.File

class LyricVerseShareActivity : AbsThemeActivity() {
    private lateinit var binding: ActivityLyricVerseShareBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityLyricVerseShareBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        binding.toolbar.setNavigationOnClickListener { onBackPressedDispatcher.onBackPressed() }

        val song = intent.extras?.let {
            BundleCompat.getParcelable(it, EXTRA_SONG, Song::class.java)
        }
        val verse = intent.getStringExtra(EXTRA_VERSE).orEmpty().trim()
        if (song == null || verse.isEmpty() || song.isVaultContent(this)) {
            Toast.makeText(this, R.string.lyrics_share_empty, Toast.LENGTH_LONG).show()
            finish()
            return
        }

        binding.shareTitle.text = song.title
        binding.shareArtist.text = song.artistName
        binding.shareVerse.text = verse
        Glide.with(this)
            .load(RetroGlideExtension.getSongModel(song))
            .songCoverOptions(song)
            .placeholder(R.drawable.default_album_art)
            .error(R.drawable.default_album_art)
            .into(binding.cover)
        binding.shareButton.setOnClickListener { shareCard() }
    }

    private fun shareCard() {
        try {
            val bitmap = binding.verseCard.drawToBitmap(Bitmap.Config.ARGB_8888)
            val file = File(cacheDir, "lyric-verse-${System.currentTimeMillis()}.jpg")
            file.outputStream().use { output ->
                check(bitmap.compress(Bitmap.CompressFormat.JPEG, 90, output)) {
                    "No se pudo comprimir la tarjeta"
                }
            }
            val uri: Uri = FileProvider.getUriForFile(this, packageName, file)
            val share = Intent(Intent.ACTION_SEND).apply {
                type = "image/jpeg"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(share, getString(R.string.lyrics_share_card_action)))
        } catch (e: Exception) {
            Toast.makeText(this, R.string.lyrics_share_card_error, Toast.LENGTH_LONG).show()
        }
    }

    companion object {
        const val EXTRA_SONG = "extra_song"
        const val EXTRA_VERSE = "extra_verse"
    }
}
