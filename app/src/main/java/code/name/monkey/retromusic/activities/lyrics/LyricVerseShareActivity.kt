package code.name.monkey.retromusic.activities.lyrics

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.widget.ArrayAdapter
import android.widget.Toast
import androidx.core.content.FileProvider
import androidx.core.os.BundleCompat
import androidx.core.view.drawToBitmap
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
    private var selectedStyle = LyricVerseShareOptions.styles.first()
    private var selectedTheme = LyricVerseShareOptions.themes.first()
    private var selectedColor = LyricVerseShareOptions.colors.first()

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
        binding.shareVerse.setText(verse)
        Glide.with(this)
            .load(RetroGlideExtension.getSongModel(song))
            .songCoverOptions(song)
            .placeholder(R.drawable.default_album_art)
            .error(R.drawable.default_album_art)
            .into(binding.cover)
        setupOptions(verse)
        binding.shareButton.setOnClickListener { shareCard() }
    }

    private fun setupOptions(current: String) {
        val verses = LyricVerseShareOptions.verses(
            current,
            intent.getStringArrayExtra(EXTRA_VERSES)?.toList().orEmpty()
        )
        binding.verseSelector.adapter = spinnerAdapter(verses)
        binding.verseSelector.setSelection(0)
        binding.verseSelector.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: android.view.View?, position: Int, id: Long) {
                binding.shareVerse.setText(verses[position])
            }

            override fun onNothingSelected(parent: android.widget.AdapterView<*>?) = Unit
        }
        binding.styleSelector.adapter = spinnerAdapter(LyricVerseShareOptions.styles)
        binding.styleSelector.onItemSelectedListener = optionListener(LyricVerseShareOptions.styles) { selectedStyle = it; applyCardStyle() }
        binding.themeSelector.adapter = spinnerAdapter(LyricVerseShareOptions.themes)
        binding.themeSelector.onItemSelectedListener = optionListener(LyricVerseShareOptions.themes) { selectedTheme = it; applyCardStyle() }
        binding.colorSelector.adapter = spinnerAdapter(LyricVerseShareOptions.colors)
        binding.colorSelector.onItemSelectedListener = optionListener(LyricVerseShareOptions.colors) { selectedColor = it; applyCardStyle() }
        applyCardStyle()
    }

    private fun spinnerAdapter(values: List<String>): ArrayAdapter<String> =
        ArrayAdapter(this, android.R.layout.simple_spinner_item, values).also {
            it.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        }

    private fun optionListener(values: List<String>, onSelected: (String) -> Unit) = object : android.widget.AdapterView.OnItemSelectedListener {
        override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: android.view.View?, position: Int, id: Long) {
            onSelected(values[position])
        }

        override fun onNothingSelected(parent: android.widget.AdapterView<*>?) = Unit
    }

    private fun applyCardStyle() {
        val background = when (selectedTheme) {
            "Claro" -> Color.rgb(245, 245, 245)
            "Violeta" -> Color.rgb(55, 25, 85)
            "Oceano" -> Color.rgb(10, 55, 75)
            else -> Color.rgb(20, 20, 24)
        }
        var foreground = when (selectedColor) {
            "Dorado" -> Color.rgb(255, 215, 120)
            "Menta" -> Color.rgb(150, 255, 210)
            "Rosa" -> Color.rgb(255, 170, 205)
            else -> Color.WHITE
        }
        if (selectedTheme == "Claro" && selectedColor == "Blanco") foreground = Color.DKGRAY
        binding.verseCard.setBackgroundColor(background)
        binding.shareTitle.setTextColor(foreground)
        binding.shareArtist.setTextColor(foreground)
        binding.shareVerse.setTextColor(foreground)
        when (selectedStyle) {
            "Minimal" -> {
                binding.shareTitle.textSize = 24f
                binding.shareTitle.typeface = Typeface.DEFAULT
                binding.shareVerse.textSize = 22f
            }
            "Neón" -> {
                binding.shareTitle.textSize = 32f
                binding.shareTitle.typeface = Typeface.DEFAULT_BOLD
                binding.shareVerse.textSize = 26f
            }
            "Retró" -> {
                binding.shareTitle.textSize = 27f
                binding.shareTitle.typeface = Typeface.SERIF
                binding.shareVerse.textSize = 23f
            }
            else -> {
                binding.shareTitle.textSize = 28f
                binding.shareTitle.typeface = Typeface.DEFAULT_BOLD
                binding.shareVerse.textSize = 24f
            }
        }
    }

    private fun shareCard() {
        if (binding.shareVerse.text.toString().isBlank()) {
            Toast.makeText(this, R.string.lyrics_share_empty, Toast.LENGTH_LONG).show()
            return
        }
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
        } catch (_: Exception) {
            Toast.makeText(this, R.string.lyrics_share_card_error, Toast.LENGTH_LONG).show()
        }
    }

    companion object {
        const val EXTRA_SONG = "extra_song"
        const val EXTRA_VERSE = "extra_verse"
        const val EXTRA_VERSES = "extra_verses"
    }
}
