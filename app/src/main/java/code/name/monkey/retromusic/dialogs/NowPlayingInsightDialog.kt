package code.name.monkey.retromusic.dialogs

import android.app.Dialog
import android.os.Bundle
import android.view.View
import android.widget.LinearLayout
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.core.view.isVisible
import androidx.fragment.app.DialogFragment
import androidx.lifecycle.lifecycleScope
import code.name.monkey.retromusic.R
import code.name.monkey.retromusic.databinding.DialogNowPlayingInsightBinding
import code.name.monkey.retromusic.databinding.ItemInsightSectionBinding
import code.name.monkey.retromusic.db.DjAudioFeaturesDao
import code.name.monkey.retromusic.db.DjAudioFeaturesEntity
import code.name.monkey.retromusic.extensions.DjPalette
import code.name.monkey.retromusic.extensions.applyDjCardSurface
import code.name.monkey.retromusic.extensions.applyDjHeroSurface
import code.name.monkey.retromusic.extensions.dpToPx
import code.name.monkey.retromusic.extensions.roundedBg
import code.name.monkey.retromusic.extensions.djSpringIn
import code.name.monkey.retromusic.extensions.fadeSlideIn
import code.name.monkey.retromusic.extensions.installPressSpring
import code.name.monkey.retromusic.extensions.materialDialog
import code.name.monkey.retromusic.extensions.popIn
import code.name.monkey.retromusic.glide.RetroGlideExtension
import code.name.monkey.retromusic.glide.RetroGlideExtension.songCoverOptions
import com.bumptech.glide.Glide
import code.name.monkey.retromusic.helper.MusicPlayerRemote
import code.name.monkey.retromusic.model.Song
import code.name.monkey.retromusic.repository.SongRepository
import code.name.monkey.retromusic.repository.StatsRepository
import code.name.monkey.retromusic.service.djia.DayPart
import code.name.monkey.retromusic.service.djia.NowPlayingExplainer
import code.name.monkey.retromusic.service.djia.NowPlayingExplainer.Kind
import code.name.monkey.retromusic.service.djia.NowPlayingExplainer.Section
import code.name.monkey.retromusic.service.djia.RecommendationEngine
import code.name.monkey.retromusic.service.djia.TasteProfile
import code.name.monkey.retromusic.service.djia.TrackSimilarity
import code.name.monkey.retromusic.service.loudness.LoudnessNormalizer
import code.name.monkey.retromusic.service.loudness.LoudnessPlayback
import code.name.monkey.retromusic.service.vault.VaultSong
import code.name.monkey.retromusic.util.PreferenceUtil
import com.google.android.material.textview.MaterialTextView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.android.ext.android.inject
import java.util.TimeZone
import java.util.concurrent.TimeUnit

/**
 * N11 — "¿Por qué suena esta canción?" desde el menú del reproductor.
 *
 * Explica la pista actual con historial, gusto, transición desde la anterior, análisis DSP y
 * normalización (N6), y ofrece acciones: «Más como esta», «Sumar parecidas a la cola» y
 * «No me la recomiendes» (alimenta los descartes que ya usa el DJ-IA). Todo local.
 */
class NowPlayingInsightDialog : DialogFragment() {

    private var _binding: DialogNowPlayingInsightBinding? = null
    private val binding get() = _binding!!

    private val songRepository by inject<SongRepository>()
    private val statsRepository by inject<StatsRepository>()
    private val featuresDao by inject<DjAudioFeaturesDao>()

    private lateinit var song: Song
    private var previousSong: Song? = null
    private var similar: List<Song> = emptyList()
    private var similarLoaded = false
    private val autoPlaySimilar: Boolean
        get() = arguments?.getBoolean(EXTRA_AUTO_SIMILAR, false) == true

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        _binding = DialogNowPlayingInsightBinding.inflate(layoutInflater)
        // Lovable-UI-DJ: hero sólido teñido con el acento (sin degradado) y cierre propio.
        val accent = DjPalette.accent(requireContext())
        binding.insightHero.applyDjHeroSurface()
        binding.insightOverline.setTextColor(accent)
        binding.progress.setIndicatorColor(accent)
        binding.progress.trackColor = DjPalette.tint(requireContext(), 0.14f)
        binding.btnInsightClose.setColorFilter(DjPalette.onSurfaceVariant(requireContext()))
        binding.btnInsightClose.setOnClickListener { dismiss() }
        binding.btnInsightClose.installPressSpring(0.88f)
        binding.btnDismiss.setTextColor(DjPalette.onSurfaceVariant(requireContext()))
        binding.btnDismiss.iconTint =
            android.content.res.ColorStateList.valueOf(DjPalette.onSurfaceVariant(requireContext()))
        binding.insightCoverCard.popIn(80L)
        binding.btnDismiss.installPressSpring()
        val queue = MusicPlayerRemote.playingQueue
        val requestedId = arguments?.getLong(EXTRA_SONG_ID, -1L) ?: -1L
        val requestedIndex = if (requestedId > 0L) queue.indexOfFirst { it.id == requestedId } else -1
        if (requestedIndex >= 0) {
            song = queue[requestedIndex]
            previousSong = queue.getOrNull(requestedIndex - 1)
        } else {
            song = MusicPlayerRemote.currentSong
            val pos = MusicPlayerRemote.position
            previousSong = queue.getOrNull(pos - 1)?.takeIf { pos > 0 }
        }
        val dialog = materialDialog(R.string.why_playing_title)
            .setView(binding.root)
            .setPositiveButton(R.string.why_playing_more_like_this, null)
            .setNeutralButton(R.string.why_playing_add_similar, null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener { playSimilar(false) }
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener { playSimilar(true) }
            setActionsEnabled(false)
        }
        if (song == Song.emptySong || song.id <= 0L) {
            binding.progress.isVisible = false
            binding.insightCoverCard.visibility = View.GONE
            binding.headline.setText(R.string.why_playing_nothing)
        } else {
            binding.headline.text = getString(R.string.why_song_line, song.title, song.artistName)
            if (VaultSong.isVaultId(song.id)) {
                // Privacidad del baúl: ni la portada real ni su miniatura se cargan aquí.
                binding.insightCover.setImageDrawable(null)
                binding.insightCover.setBackgroundColor(DjPalette.tint(requireContext(), 0.22f))
                binding.insightCoverLock.isVisible = true
                binding.insightCoverLock.setColorFilter(accent)
            } else {
                Glide.with(this)
                    .load(RetroGlideExtension.getSongModel(song))
                    .songCoverOptions(song)
                    .into(binding.insightCover)
            }
            setupDismissButton()
            load()
        }
        return dialog
    }

    private fun setActionsEnabled(enabled: Boolean) {
        (dialog as? AlertDialog)?.let {
            it.getButton(AlertDialog.BUTTON_POSITIVE)?.isEnabled = enabled
            it.getButton(AlertDialog.BUTTON_NEUTRAL)?.isEnabled = enabled
        }
    }

    private fun setupDismissButton() {
        // Las canciones del baúl nunca entran a recomendaciones: no tiene sentido descartarlas.
        if (VaultSong.isVaultId(song.id)) return
        binding.btnDismiss.isVisible = true
        fun refresh() {
            binding.btnDismiss.setText(
                if (PreferenceUtil.isSongDismissed(song.id)) R.string.why_playing_undismiss
                else R.string.why_playing_dismiss
            )
        }
        refresh()
        binding.btnDismiss.setOnClickListener {
            if (PreferenceUtil.isSongDismissed(song.id)) {
                PreferenceUtil.undismissSong(song.id)
                Toast.makeText(requireContext(), R.string.why_playing_undismissed_toast, Toast.LENGTH_SHORT).show()
            } else {
                PreferenceUtil.dismissSong(song.id)
                Toast.makeText(requireContext(), R.string.why_playing_dismissed_toast, Toast.LENGTH_SHORT).show()
            }
            refresh()
        }
    }

    private fun load() {
        val current = song
        val previous = previousSong
        lifecycleScope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) { build(current, previous) }
            }
            val b = _binding ?: return@launch
            b.progress.isVisible = false
            result.onSuccess { (insight, songs) ->
                similar = songs
                similarLoaded = true
                render(insight)
                setActionsEnabled(true)
                if (autoPlaySimilar) playSimilar(false)
            }.onFailure {
                b.headline.setText(R.string.why_playing_error)
            }
        }
    }

    private suspend fun build(current: Song, previous: Song?): Pair<NowPlayingExplainer.Insight, List<Song>> {
        val now = System.currentTimeMillis()
        val inVault = VaultSong.isVaultId(current.id)
        val events = statsRepository.getEvents(now - TimeUnit.DAYS.toMillis(365), now, includeVault = inVault)
        val taste = TasteProfile.fromEvents(events, now, TimeZone.getDefault(), includeVault = inVault)
        val currentFeatures = featuresDao.getForSong(current.id)
        val previousFeatures = previous?.let { featuresDao.getForSong(it.id) }
        val insight = NowPlayingExplainer.explain(
            current = track(current, currentFeatures, events.firstOrNull { it.songId == current.id }?.genre),
            previous = previous?.let { track(it, previousFeatures, null) },
            events = events,
            taste = taste,
            dismissed = PreferenceUtil.isSongDismissed(current.id),
            nowMs = now,
        )

        // «Más como esta»: misma lógica que DJ-B3, sembrada con la pista actual.
        val library = songRepository.songs()
        val byId = library.associateBy { it.id }
        val featuresById = featuresDao.getAll().associateBy { it.songId }
        val seed = profile(current, currentFeatures)
        val recentIds = events.filter { now - it.startedAt < TimeUnit.HOURS.toMillis(6) }.map { it.songId }.toSet()
        val recs = RecommendationEngine.recommend(
            seed,
            library.map { RecommendationEngine.RecCandidate(it.id, profile(it, featuresById[it.id])) },
            RecommendationEngine.RecOptions(
                excludeSongIds = PreferenceUtil.dismissedSongIds + current.id,
                recentlyPlayedSongIds = recentIds,
                avoidRecentlyPlayed = true,
                limit = 30,
            )
        )
        // Anti-fatiga simple: como mucho 3 del mismo artista en la mezcla.
        val perArtist = HashMap<Long, Int>()
        val songs = recs.mapNotNull { byId[it.songId] }.filter {
            val n = perArtist.getOrDefault(it.artistId, 0)
            perArtist[it.artistId] = n + 1
            n < 3
        }.take(20)
        return insight to songs
    }

    private fun track(s: Song, f: DjAudioFeaturesEntity?, genre: String?) = NowPlayingExplainer.Track(
        songId = s.id,
        artistName = s.artistName,
        albumId = s.albumId,
        genre = genre.orEmpty(),
        features = f?.let {
            NowPlayingExplainer.Features(it.bpm, it.key, if (it.source == "tags" && it.energy == 0f) -1f else it.energy, it.mood, it.genre)
        },
    )

    private fun profile(s: Song, f: DjAudioFeaturesEntity?) = TrackSimilarity.Profile(
        bpm = f?.bpm ?: -1,
        energy = f?.energy ?: -1f,
        mood = f?.mood.orEmpty(),
        genre = f?.genre.orEmpty(),
        year = s.year.takeIf { it > 0 } ?: -1,
        artistId = s.artistId,
        albumId = s.albumId,
    )

    private fun render(insight: NowPlayingExplainer.Insight) {
        insight.headline?.let { binding.headline.text = text(it) }
        binding.sections.removeAllViews()
        val sections = listOf(
            Section.HISTORY to R.string.why_playing_section_history,
            Section.TASTE to R.string.why_playing_section_taste,
            Section.TRANSITION to R.string.why_playing_section_transition,
            Section.SOUND to R.string.why_playing_section_sound,
        )
        var cardIndex = 0
        for ((section, title) in sections) {
            val lines = insight.section(section).map(::text).toMutableList()
            if (section == Section.SOUND) loudnessLine()?.let(lines::add)
            if (lines.isEmpty()) continue
            addSection(getString(title), lines, cardIndex, sectionIcon(section))
            cardIndex++
        }
    }

    private fun sectionIcon(section: Section): Int = when (section) {
        Section.HISTORY -> R.drawable.ic_restore
        Section.TASTE -> R.drawable.ic_account
        Section.TRANSITION -> R.drawable.ic_arrow_forward
        Section.SOUND -> R.drawable.ic_equalizer
    }

    /**
     * Lovable-UI-DJ: cada sección es una tarjeta sólida con icono y título en el acento;
     * cada señal es una fila con un punto de acento (sin viñetas de texto ni emojis).
     */
    private fun addSection(title: String, lines: List<String>, index: Int, iconRes: Int) {
        val context = requireContext()
        val accent = DjPalette.accent(context)
        val card = ItemInsightSectionBinding.inflate(layoutInflater, binding.sections, false)
        card.root.applyDjCardSurface(0.05f)
        card.sectionTitle.text = title
        card.sectionTitle.setTextColor(accent)
        card.sectionIcon.setImageResource(iconRes)
        card.sectionIcon.setColorFilter(accent)
        lines.forEach { line ->
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.TOP
            }
            val dotSize = context.dpToPx(6)
            val dot = View(context).apply {
                background = context.roundedBg(accent, dotSize / 2f)
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
            val dotLp = LinearLayout.LayoutParams(dotSize, dotSize).apply {
                topMargin = context.dpToPx(8)
                marginStart = context.dpToPx(6)
                marginEnd = context.dpToPx(12)
            }
            row.addView(dot, dotLp)
            val tv = MaterialTextView(context)
            tv.setTextAppearance(R.style.TextViewBody2)
            tv.setTextColor(DjPalette.onSurface(context))
            tv.text = line
            tv.setLineSpacing(0f, 1.15f)
            row.addView(
                tv,
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            )
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            lp.topMargin = context.dpToPx(6)
            card.sectionLines.addView(row, lp)
        }
        binding.sections.addView(card.root)
        card.root.djSpringIn(60L + index * 60L, 12f, 0.96f)
    }

    private fun loudnessLine(): String? {
        val (id, decision) = LoudnessPlayback.lastDecision ?: return null
        if (id != song.id || LoudnessPlayback.mode == LoudnessNormalizer.Mode.OFF) return null
        val source = when (decision.source) {
            LoudnessNormalizer.Source.TRACK_TAG -> R.string.why_loudness_track
            LoudnessNormalizer.Source.ALBUM_TAG -> R.string.why_loudness_album
            LoudnessNormalizer.Source.R128_TRACK, LoudnessNormalizer.Source.R128_ALBUM -> R.string.why_loudness_r128
            LoudnessNormalizer.Source.MEASURED_LUFS -> R.string.why_loudness_measured
            LoudnessNormalizer.Source.NONE -> R.string.why_loudness_untagged
        }
        return getString(R.string.why_loudness, decision.appliedGainDb, getString(source))
    }

    private fun text(line: NowPlayingExplainer.Line): String {
        val n = line.number.toInt()
        return when (line.kind) {
            Kind.FIRST_TIME -> getString(R.string.why_first_time)
            Kind.PLAY_COUNT -> resources.getQuantityString(R.plurals.why_play_count, n, n)
            Kind.COMPLETION_RATE -> getString(R.string.why_completion_rate, n)
            Kind.OFTEN_SKIPPED -> resources.getQuantityString(R.plurals.why_often_skipped, n, n)
            Kind.LAST_PLAYED_DAYS -> if (n == 0) getString(R.string.why_last_played_today)
            else resources.getQuantityString(R.plurals.why_last_played_days, n, n)
            Kind.ON_REPEAT_TODAY -> getString(R.string.why_on_repeat, n)
            Kind.TOP_ARTIST -> getString(R.string.why_top_artist, n, line.text)
            Kind.TOP_GENRE -> getString(R.string.why_top_genre, n, line.text)
            Kind.DAY_PART_HABIT -> getString(R.string.why_day_part, getString(dayPart(line.text)))
            Kind.DISMISSED -> getString(R.string.why_dismissed)
            Kind.SAME_ARTIST_AS_PREVIOUS -> getString(R.string.why_same_artist)
            Kind.SAME_ALBUM_AS_PREVIOUS -> getString(R.string.why_same_album)
            Kind.BPM_CLOSE -> getString(R.string.why_bpm_close, line.text)
            Kind.BPM_JUMP -> getString(R.string.why_bpm_jump, line.text)
            Kind.ENERGY_UP -> getString(R.string.why_energy_up)
            Kind.ENERGY_DOWN -> getString(R.string.why_energy_down)
            Kind.ENERGY_SAME -> getString(R.string.why_energy_same)
            Kind.SAME_MOOD -> getString(R.string.why_same_mood, line.text)
            Kind.SIMILARITY -> getString(R.string.why_similarity, n)
            Kind.BPM -> getString(R.string.why_bpm, n)
            Kind.KEY -> getString(R.string.why_key, line.text)
            Kind.ENERGY -> getString(R.string.why_energy, n)
            Kind.MOOD -> getString(R.string.why_mood, line.text)
            Kind.GENRE -> getString(R.string.why_genre, line.text)
            Kind.NOT_ANALYZED -> getString(R.string.why_not_analyzed)
        }
    }

    private fun dayPart(name: String): Int = when (runCatching { DayPart.valueOf(name) }.getOrNull()) {
        DayPart.MADRUGADA -> R.string.why_day_part_madrugada
        DayPart.MANANA -> R.string.why_day_part_manana
        DayPart.TARDE -> R.string.why_day_part_tarde
        else -> R.string.why_day_part_noche
    }

    private fun playSimilar(enqueueOnly: Boolean) {
        if (!similarLoaded) return
        if (similar.isEmpty()) {
            Toast.makeText(requireContext(), R.string.why_playing_no_similar, Toast.LENGTH_LONG).show()
            return
        }
        if (enqueueOnly) {
            MusicPlayerRemote.playNext(similar)
            Toast.makeText(
                requireContext(), getString(R.string.why_playing_queued, similar.size), Toast.LENGTH_SHORT
            ).show()
        } else {
            // Arranca ya una mezcla de parecidas (la actual queda en el historial).
            MusicPlayerRemote.openQueue(similar, 0, true)
        }
        dismiss()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    companion object {
        const val TAG = "NowPlayingInsight"
        private const val EXTRA_SONG_ID = "song_id"
        private const val EXTRA_AUTO_SIMILAR = "auto_similar"

        /**
         * N11: abre la explicación de una pista concreta de la cola (o la actual si no se pasa).
         * Con [autoPlaySimilar] encadena directamente «Más como esta» al terminar de calcular.
         */
        fun newInstance(songId: Long, autoPlaySimilar: Boolean = false) =
            NowPlayingInsightDialog().apply {
                arguments = Bundle().apply {
                    putLong(EXTRA_SONG_ID, songId)
                    putBoolean(EXTRA_AUTO_SIMILAR, autoPlaySimilar)
                }
            }
    }
}
