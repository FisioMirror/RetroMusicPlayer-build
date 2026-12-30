package code.name.monkey.retromusic.fragments.stats

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import code.name.monkey.retromusic.R
import code.name.monkey.retromusic.databinding.ActivityWrappedReplayBinding
import org.koin.androidx.viewmodel.ext.android.viewModel

class WrappedReplayActivity : AppCompatActivity() {
    private lateinit var binding: ActivityWrappedReplayBinding
    private val statsViewModel: StatsViewModel by viewModel()
    private var pages = listOf<ReplayPage>()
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
        pages = listOf(
            ReplayPage(
                getString(R.string.wrapped_page_summary),
                getString(R.string.stats_minutes, metrics.totalMinutes),
                summaryDetail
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
                getString(R.string.wrapped_page_genres),
                metrics.topGenres.firstOrNull()?.genre ?: getString(R.string.wrapped_no_data),
                genresDetail
            ),
            ReplayPage(
                getString(R.string.wrapped_page_comparison),
                getString(R.string.stats_skip_rate, (metrics.skipRate * 100).toInt()),
                comparisonDetail
            )
        )
        pageIndex = 0
        showPage(0)
    }

    private fun showPage(index: Int) {
        if (pages.isEmpty()) return
        pageIndex = index.coerceIn(0, pages.lastIndex)
        val page = pages[pageIndex]
        binding.pageIndicator.text = getString(R.string.wrapped_page_indicator, pageIndex + 1, pages.size)
        binding.pageTitle.text = page.title
        binding.pageValue.text = page.value
        binding.pageDetail.text = page.detail
        binding.btnPrevious.isEnabled = pageIndex > 0
        binding.btnNext.isEnabled = pageIndex < pages.lastIndex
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
