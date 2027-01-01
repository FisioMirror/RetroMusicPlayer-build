package code.name.monkey.retromusic.activities.lyrics

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.ArrayAdapter
import android.widget.Toast
import androidx.core.content.FileProvider
import androidx.core.os.BundleCompat
import code.name.monkey.retromusic.R
import code.name.monkey.retromusic.activities.base.AbsThemeActivity
import code.name.monkey.retromusic.databinding.ActivityLyricVerseShareBinding
import code.name.monkey.retromusic.extensions.applyDjChips
import code.name.monkey.retromusic.extensions.applyDjPrimary
import code.name.monkey.retromusic.extensions.applyFieldStyle
import code.name.monkey.retromusic.extensions.applySectionCard
import code.name.monkey.retromusic.extensions.blendToward
import code.name.monkey.retromusic.extensions.dpToPx
import code.name.monkey.retromusic.extensions.fadeSlideIn
import code.name.monkey.retromusic.extensions.hapticTick
import code.name.monkey.retromusic.extensions.installPressSpring
import code.name.monkey.retromusic.extensions.popIn
import code.name.monkey.retromusic.extensions.roundedBg
import code.name.monkey.retromusic.extensions.uiPalette
import code.name.monkey.retromusic.extensions.withAlphaF
import code.name.monkey.retromusic.glide.RetroGlideExtension
import code.name.monkey.retromusic.glide.RetroGlideExtension.songCoverOptions
import code.name.monkey.retromusic.model.Song
import code.name.monkey.retromusic.service.vault.isVaultContent
import com.bumptech.glide.Glide
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import java.io.File

class LyricVerseShareActivity : AbsThemeActivity() {
    private lateinit var binding: ActivityLyricVerseShareBinding
    private var selectedStyle = LyricVerseShareOptions.styles.first()
    private var selectedTheme = LyricVerseShareOptions.themes.first()
    private var selectedColor = LyricVerseShareOptions.colors.first()
    private var cardColor = Color.rgb(18, 18, 22)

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

        setupUiPolish()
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
        binding.shareButton.setOnClickListener {
            it.hapticTick()
            shareCard()
        }
    }

    /** Pase UI/UX 2: tarjetas tonales, campo de verso con chevron y botón principal del acento. */
    private fun setupUiPolish() {
        val p = uiPalette()
        binding.shareTextCard.applySectionCard(24)
        binding.shareDesignCard.applySectionCard(24)
        binding.verseSelector.applyFieldStyle()
        binding.cover.background = roundedBg(p.tint, dpToPx(22).toFloat())
        binding.cover.clipToOutline = true
        binding.shareButton.applyDjPrimary()
        binding.shareButton.installPressSpring()
        binding.verseCard.popIn(0L, 360L)
        binding.shareTextCard.fadeSlideIn(80L, 14f, 320L)
        binding.shareDesignCard.fadeSlideIn(140L, 14f, 320L)
        binding.shareButton.fadeSlideIn(200L, 14f, 320L)
    }

    private fun setupOptions(current: String) {
        val verses = LyricVerseShareOptions.verses(
            current,
            intent.getStringArrayExtra(EXTRA_VERSES)?.toList().orEmpty()
        )
        val adapter = ArrayAdapter(this, R.layout.item_ui2_spinner_selected, verses).also {
            it.setDropDownViewResource(R.layout.item_ui2_spinner_dropdown)
        }
        binding.verseSelector.adapter = adapter
        binding.verseSelector.setSelection(0)
        binding.verseSelector.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: View?, position: Int, id: Long) {
                binding.shareVerse.setText(verses[position])
            }

            override fun onNothingSelected(parent: android.widget.AdapterView<*>?) = Unit
        }
        bindChips(binding.styleChips, LyricVerseShareOptions.styles, selectedStyle) { index ->
            selectedStyle = LyricVerseShareOptions.styles[index]
            applyCardStyle()
        }
        bindChips(binding.themeChips, LyricVerseShareOptions.themes, selectedTheme) { index ->
            selectedTheme = LyricVerseShareOptions.themes[index]
            applyCardStyle()
        }
        bindChips(binding.colorChips, LyricVerseShareOptions.colors, selectedColor) { index ->
            selectedColor = LyricVerseShareOptions.colors[index]
            applyCardStyle()
        }
        applyCardStyle()
    }

    /**
     * Reemplaza los Spinner planos por chips tipo píldora (estilo Apple Music / YouTube Music):
     * una sola opción activa por grupo, con el acento sólido como estado seleccionado.
     */
    private fun bindChips(
        group: ChipGroup,
        values: List<String>,
        selected: String,
        onSelected: (Int) -> Unit
    ) {
        group.removeAllViews()
        values.forEachIndexed { index, value ->
            val chip = Chip(this).apply {
                id = View.generateViewId()
                text = value
                isCheckable = true
                isCheckedIconVisible = false
                chipMinHeight = dpToPx(38).toFloat()
                setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_LabelLarge)
                tag = index
            }
            group.addView(chip)
        }
        group.applyDjChips()
        val selectedIndex = values.indexOf(selected).coerceAtLeast(0)
        (group.getChildAt(selectedIndex) as? Chip)?.isChecked = true
        group.setOnCheckedStateChangeListener { chipGroup, checkedIds ->
            val id = checkedIds.firstOrNull() ?: return@setOnCheckedStateChangeListener
            val index = (chipGroup.findViewById<View>(id)?.tag as? Int) ?: return@setOnCheckedStateChangeListener
            if (index in values.indices) {
                chipGroup.hapticTick()
                onSelected(index)
            }
        }
    }

    private fun applyCardStyle() {
        val background = when (selectedTheme) {
            "Claro" -> Color.rgb(246, 243, 236)
            "Pizarra" -> Color.rgb(30, 38, 50)
            "Oceano" -> Color.rgb(12, 52, 68)
            else -> Color.rgb(18, 18, 22)
        }
        cardColor = background
        var foreground = when (selectedColor) {
            "Dorado" -> Color.rgb(240, 200, 120)
            "Menta" -> Color.rgb(158, 224, 190)
            "Rosa" -> Color.rgb(236, 170, 180)
            else -> Color.WHITE
        }
        if (selectedTheme == "Claro") {
            foreground = if (selectedColor == "Blanco") Color.rgb(28, 28, 32)
            else foreground.blendToward(Color.BLACK, 0.32f)
        }
        binding.verseCard.background = roundedBg(background, dpToPx(28).toFloat())
        binding.shareTitle.setTextColor(foreground)
        binding.shareArtist.setTextColor(foreground.withAlphaF(0.72f))
        binding.shareVerse.setTextColor(foreground)
        binding.shareDivider.setBackgroundColor(foreground.withAlphaF(0.30f))
        binding.tvShareFooter.setTextColor(foreground.withAlphaF(0.55f))
        when (selectedStyle) {
            "Minimal" -> {
                binding.shareTitle.textSize = 22f
                binding.shareTitle.typeface = Typeface.DEFAULT
                binding.shareTitle.letterSpacing = 0.02f
                binding.shareVerse.textSize = 20f
            }
            "Impacto" -> {
                binding.shareTitle.textSize = 32f
                binding.shareTitle.typeface = Typeface.DEFAULT_BOLD
                binding.shareTitle.letterSpacing = 0f
                binding.shareVerse.textSize = 26f
            }
            "Retró" -> {
                binding.shareTitle.textSize = 27f
                binding.shareTitle.typeface = Typeface.SERIF
                binding.shareTitle.letterSpacing = 0.03f
                binding.shareVerse.textSize = 23f
            }
            else -> {
                binding.shareTitle.textSize = 28f
                binding.shareTitle.typeface = Typeface.DEFAULT_BOLD
                binding.shareTitle.letterSpacing = 0.01f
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
            val card = binding.verseCard
            val width = card.width
            val height = card.height
            check(width > 0 && height > 0) { "La tarjeta todavía no se dibujó" }
            // Rellenamos con el color sólido de la tarjeta para que las esquinas redondeadas
            // no queden negras al guardar en JPEG (que no tiene transparencia).
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            canvas.drawColor(cardColor)
            card.draw(canvas)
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
