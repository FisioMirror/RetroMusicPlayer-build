package code.name.monkey.retromusic.fragments.stats

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import code.name.monkey.retromusic.R
import code.name.monkey.retromusic.databinding.ActivityWrappedReplayBinding
import code.name.monkey.retromusic.databinding.ItemWrappedCardBinding
import org.koin.androidx.viewmodel.ext.android.viewModel
import java.util.Calendar
import java.util.Locale

/**
 * Wrapped / Replay de escucha (D2) con tarjetas verticales Material3 usando los atributos del
 * tema de RetroMusicPlayer. Cada página es una tarjeta (`item_wrapped_card`) apilada
 * verticalmente; los botones Anterior/Siguiente mueven el foco y hacen scroll suave.
 */
class WrappedReplayActivity : AppCompatActivity() {
    private lateinit var binding: ActivityWrappedReplayBinding
    private val statsViewModel: StatsViewModel by viewModel()
    private var pages = listOf<ReplayPage>()
    private var cardViews = listOf<ItemWrappedCardBinding>()
    private var pageIndex = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityWrappedReplayBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        binding.toolbar.setNavigationOnClickListener { finish() }
        binding.btnPrevious.setOnClickListener { showPage(pageIndex - 1) }
        binding.btnNext.setOnClickListener { showPage(pageIndex + 1) }
        binding.btnShare.setOnClickListener { sharePage() }

        statsViewModel.loading.observe(this) { loading ->
            binding.progress.visibility = if (loading == true) View.VISIBLE else View.GONE
        }
        statsViewModel.metrics.observe(this) { metrics ->
            if (metrics != null) render(metrics)
        }

        val defaultRange = StatsViewModel.defaultRange()
        val from = intent.getLongExtra(EXTRA_FROM, defaultRange.first)
        val to = intent.getLongExtra(EXTRA_TO, defaultRange.second)
        val period = intent.getStringExtra(EXTRA_PERIOD)
            ?.let { runCatching { StatsViewModel.Period.valueOf(it) }.getOrNull() }
            ?: StatsViewModel.Period.YEAR
        statsViewModel.setRange(
            from,
            to,
            period,
            includeVault = intent.getBooleanExtra(EXTRA_INCLUDE_VAULT, false)
        )
    }

    private fun render(metrics: StatsViewModel.Metrics) {
        val summaryDetail = buildString {
            append(getString(R.string.stats_songs_count, metrics.distinctSongs))
            append('\n')
            append(getString(R.string.stats_artists_count, metrics.distinctArtists))
            append('\n')
            append(getString(R.string.stats_days_count, metrics.activeDays))
            append('\n')
            append(getString(R.string.stats_skip_rate, (metrics.skipRate * 100).toInt()))
        }
        val artistsDetail = if (metrics.topArtists.isEmpty()) {
            getString(R.string.wrapped_empty)
        } else {
            metrics.topArtists.joinToString("\n") { artist ->
                "• ${artist.artist} · ${getString(R.string.stats_album_plays, artist.plays, artist.minutes)}"
            }
        }
        val songsDetail = if (metrics.topSongs.isEmpty()) {
            getString(R.string.wrapped_empty)
        } else {
            metrics.topSongs.joinToString("\n") { song ->
                "• ${song.title} — ${song.artist} · ${getString(R.string.stats_album_plays, song.plays, song.minutes)}"
            }
        }
        val genresDetail = buildString {
            if (metrics.topGenres.isEmpty()) append(getString(R.string.wrapped_empty))
            else {
                append(metrics.topGenres.joinToString("\n") { genre ->
                    "• ${genre.genre} · ${getString(R.string.stats_album_plays, genre.plays, genre.minutes)}"
                })
            }
            if (metrics.emotionDistribution.isNotEmpty()) {
                append('\n')
                append(metrics.emotionDistribution.entries.joinToString(", ") { "${it.key}: ${it.value.toInt()}%" })
            }
        }
        val previous = metrics.previousPeriod
        val comparisonDetail = if (previous == null) {
            getString(R.string.wrapped_empty)
        } else {
            getString(
                R.string.stats_period_comparison,
                previous.countEvents,
                previous.totalMinutes,
                previous.distinctSongs,
                metrics.countEvents,
                metrics.totalMinutes,
                metrics.distinctSongs
            )
        }

        val wrapped = metrics.wrapped
        val streak = wrapped?.streak
        val streakDetail = buildString {
            if (streak == null || (streak.currentDays == 0 && streak.longestDays == 0)) {
                append(getString(R.string.wrapped_empty))
            } else {
                append(getString(R.string.wrapped_streak_longest, streak.longestDays))
                wrapped.topDay?.let { top ->
                    append('\n')
                    append(getString(R.string.wrapped_top_day, formatDay(top.dayStartMs), top.minutes))
                }
            }
        }
        val heatmapDetail = if (wrapped == null || wrapped.heatmap.isEmpty()) {
            getString(R.string.wrapped_empty)
        } else {
            buildString {
                wrapped.topDayOfWeek?.let { dow ->
                    append(getString(R.string.wrapped_top_day_of_week, dayOfWeekName(dow)))
                    append('\n')
                }
                val topCells = wrapped.heatmap.sortedByDescending { it.plays }.take(6)
                append(topCells.joinToString("\n") { cell ->
                    "• ${dayOfWeekName(cell.dayOfWeek)} ${String.format(Locale.getDefault(), "%02d", cell.hour)}:00 · ${cell.plays}"
                })
            }
        }
        val daysDetail = if (wrapped == null || wrapped.minutesByDay.isEmpty()) {
            getString(R.string.wrapped_empty)
        } else {
            wrapped.minutesByDay.sortedByDescending { it.minutes }.take(10).joinToString("\n") { day ->
                "• ${formatDay(day.dayStartMs)} · ${getString(R.string.stats_minutes, day.minutes)}"
            }
        }
        val discoveries = wrapped?.discoveries
        val discoveriesDetail = if (discoveries == null ||
            (discoveries.artists.isEmpty() && discoveries.songs.isEmpty() && discoveries.albums.isEmpty())
        ) {
            getString(R.string.wrapped_empty)
        } else {
            buildString {
                if (discoveries.artists.isNotEmpty()) {
                    append(getString(R.string.wrapped_new_artists))
                    append(": ")
                    append(discoveries.artists.take(5).joinToString(", "))
                    append('\n')
                }
                if (discoveries.albums.isNotEmpty()) {
                    append(getString(R.string.wrapped_new_albums))
                    append(": ")
                    append(discoveries.albums.take(5).joinToString(", "))
                    append('\n')
                }
                if (discoveries.songs.isNotEmpty()) {
                    append(getString(R.string.wrapped_new_songs))
                    append(": ")
                    append(discoveries.songs.take(5).joinToString("; "))
                }
            }
        }
        val notableAlbums = wrapped?.notableAlbums.orEmpty()
        val albumsDetail = if (notableAlbums.isEmpty()) {
            getString(R.string.wrapped_empty)
        } else {
            notableAlbums.joinToString("\n") { album ->
                "• ${album.album} — ${album.artist} · ${album.playedTracks}/${album.totalTracks} (${(album.ratio * 100).toInt()} %)"
            }
        }

        pages = listOf(
            ReplayPage(
                getString(R.string.wrapped_page_summary),
                getString(R.string.stats_minutes, metrics.totalMinutes),
                summaryDetail
            ),
            ReplayPage(
                getString(R.string.wrapped_page_streak),
                getString(R.string.wrapped_streak_days, streak?.currentDays ?: 0),
                streakDetail
            ),
            ReplayPage(
                getString(R.string.wrapped_page_heatmap),
                wrapped?.topHour?.let { String.format(Locale.getDefault(), "%02d:00", it) }
                    ?: getString(R.string.wrapped_no_data),
                heatmapDetail
            ),
            ReplayPage(
                getString(R.string.wrapped_page_days),
                wrapped?.topDay?.let { getString(R.string.stats_minutes, it.minutes) }
                    ?: getString(R.string.wrapped_no_data),
                daysDetail
            ),
            ReplayPage(
                getString(R.string.wrapped_page_artists),
                metrics.topArtists.firstOrNull()?.artist ?: getString(R.string.wrapped_no_data),
                artistsDetail
            ),
            ReplayPage(
                getString(R.string.wrapped_page_songs),
                metrics.topSongs.firstOrNull()?.title ?: getString(R.string.wrapped_no_data),
                songsDetail
            ),
            ReplayPage(
                getString(R.string.wrapped_page_albums),
                notableAlbums.firstOrNull()?.album ?: getString(R.string.wrapped_no_data),
                albumsDetail
            ),
            ReplayPage(
                getString(R.string.wrapped_page_genres),
                metrics.topGenres.firstOrNull()?.genre ?: getString(R.string.wrapped_no_data),
                genresDetail
            ),
            ReplayPage(
                getString(R.string.wrapped_page_discoveries),
                (
                    (discoveries?.artists?.size ?: 0) +
                        (discoveries?.songs?.size ?: 0) +
                        (discoveries?.albums?.size ?: 0)
                    ).toString(),
                discoveriesDetail
            ),
            ReplayPage(
                getString(R.string.wrapped_page_comparison),
                getString(R.string.stats_skip_rate, (metrics.skipRate * 100).toInt()),
                comparisonDetail
            )
        )
        buildCards()
        pageIndex = 0
        showPage(0)
    }

    /** Construye una tarjeta vertical por página (tarjetas Material3 con tema de la app). */
    private fun buildCards() {
        binding.cardsContainer.removeAllViews()
        val inflater = LayoutInflater.from(this)
        cardViews = pages.mapIndexed { index, page ->
            val card = ItemWrappedCardBinding.inflate(inflater, binding.cardsContainer, false)
            card.cardNumber.text = getString(R.string.wrapped_page_indicator, index + 1, pages.size)
            card.pageTitle.text = page.title
            card.pageValue.text = page.value
            card.pageDetail.text = page.detail
            binding.cardsContainer.addView(card.root)
            card
        }
    }

    private fun showPage(index: Int) {
        if (pages.isEmpty()) return
        pageIndex = index.coerceIn(0, pages.lastIndex)
        binding.pageIndicator.text = getString(R.string.wrapped_page_indicator, pageIndex + 1, pages.size)
        binding.btnPrevious.isEnabled = pageIndex > 0
        binding.btnNext.isEnabled = pageIndex < pages.lastIndex
        cardViews.forEachIndexed { cardIndex, card ->
            card.root.alpha = if (cardIndex == pageIndex) 1f else 0.72f
        }
        val target = cardViews.getOrNull(pageIndex)?.root ?: return
        binding.cardsScroll.post {
            binding.cardsScroll.smoothScrollTo(0, target.top)
        }
    }

    private fun formatDay(dayStartMs: Long): String {
        val calendar = Calendar.getInstance().apply { timeInMillis = dayStartMs }
        return String.format(
            Locale.getDefault(),
            "%02d/%02d/%d",
            calendar.get(Calendar.DAY_OF_MONTH),
            calendar.get(Calendar.MONTH) + 1,
            calendar.get(Calendar.YEAR)
        )
    }

    private fun dayOfWeekName(dayOfWeek: Int): String {
        val names = arrayOf("dom", "lun", "mar", "mié", "jue", "vie", "sáb")
        val index = (dayOfWeek - 1).coerceIn(0, names.lastIndex)
        return names[index]
    }

    private fun sharePage() {
        val page = pages.getOrNull(pageIndex) ?: return
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, page.title)
            putExtra(Intent.EXTRA_TEXT, "${page.title}\n${page.value}\n\n${page.detail}")
        }
        startActivity(Intent.createChooser(intent, getString(R.string.wrapped_share)))
    }

    private data class ReplayPage(val title: String, val value: String, val detail: String)

    companion object {
        private const val EXTRA_FROM = "from"
        private const val EXTRA_TO = "to"
        private const val EXTRA_PERIOD = "period"
        private const val EXTRA_INCLUDE_VAULT = "include_vault"

        fun newIntent(
            context: Context,
            from: Long,
            to: Long,
            period: StatsViewModel.Period,
            includeVault: Boolean
        ): Intent = Intent(context, WrappedReplayActivity::class.java).apply {
            putExtra(EXTRA_FROM, from)
            putExtra(EXTRA_TO, to)
            putExtra(EXTRA_PERIOD, period.name)
            putExtra(EXTRA_INCLUDE_VAULT, includeVault)
        }
    }
}
