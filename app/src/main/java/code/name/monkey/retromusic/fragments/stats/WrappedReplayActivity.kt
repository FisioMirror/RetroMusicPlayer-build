package code.name.monkey.retromusic.fragments.stats

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.PagerSnapHelper
import androidx.recyclerview.widget.RecyclerView
import code.name.monkey.retromusic.R
import code.name.monkey.retromusic.databinding.ActivityWrappedReplayBinding
import code.name.monkey.retromusic.databinding.ItemWrappedPageBinding
import code.name.monkey.retromusic.databinding.ItemWrappedRowBinding
import code.name.monkey.retromusic.databinding.ItemWrappedStatBinding
import code.name.monkey.retromusic.extensions.fadeSlideIn
import code.name.monkey.retromusic.extensions.installPressSpring
import code.name.monkey.retromusic.extensions.popIn
import code.name.monkey.retromusic.extensions.staggerIn
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.google.android.material.R as MaterialR
import org.koin.androidx.viewmodel.ext.android.viewModel
import java.text.NumberFormat
import java.util.Calendar
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Wrapped / Replay de escucha (D2) con identidad editorial propia: pager horizontal con
 * tarjeta hero de gradiente derivado de los tokens Material 3 del tema, tiles de estadísticas,
 * mapa de calor 7×24, rankings con barras y chips de emociones.
 *
 * Todo se calcula localmente desde [StatsViewModel]; el botón compartir intenta exportar la
 * página visible con [StatsCardExporter] y cae a texto plano si la vista no está lista.
 */
class WrappedReplayActivity : AppCompatActivity() {

    private lateinit var binding: ActivityWrappedReplayBinding
    private val statsViewModel: StatsViewModel by viewModel()
    private val pagerAdapter = WrappedPagerAdapter()
    private val snapHelper = PagerSnapHelper()
    private var pages: List<WrappedPage> = emptyList()
    private var currentPage = 0

    private val density: Float get() = resources.displayMetrics.density

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityWrappedReplayBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        binding.toolbar.setNavigationOnClickListener { finish() }

        val layoutManager = LinearLayoutManager(this, RecyclerView.HORIZONTAL, false)
        binding.pager.layoutManager = layoutManager
        binding.pager.adapter = pagerAdapter
        binding.pager.setHasFixedSize(false)
        snapHelper.attachToRecyclerView(binding.pager)
        binding.pager.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                syncCurrentPageFromScroll(recyclerView)
            }

            override fun onScrollStateChanged(recyclerView: RecyclerView, newState: Int) {
                if (newState == RecyclerView.SCROLL_STATE_IDLE) {
                    syncCurrentPageFromScroll(recyclerView)
                }
            }
        })

        binding.btnPrevious.setOnClickListener {
            if (currentPage > 0) binding.pager.smoothScrollToPosition(currentPage - 1)
        }
        binding.btnNext.setOnClickListener {
            if (currentPage < pages.lastIndex) binding.pager.smoothScrollToPosition(currentPage + 1)
        }
        binding.btnShare.setOnClickListener { sharePage() }
        binding.btnPrevious.installPressSpring()
        binding.btnNext.installPressSpring()
        binding.btnShare.installPressSpring()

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

    private fun syncCurrentPageFromScroll(recyclerView: RecyclerView) {
        val layoutManager = recyclerView.layoutManager as? LinearLayoutManager ?: return
        val snapView = snapHelper.findSnapView(layoutManager) ?: return
        val position = layoutManager.getPosition(snapView)
        if (position in pages.indices && position != currentPage) {
            updateIndicator(position)
        }
    }

    private fun render(metrics: StatsViewModel.Metrics) {
        pages = buildPages(metrics)
        pagerAdapter.notifyDataSetChanged()
        binding.pager.scrollToPosition(0)
        rebuildDots()
        updateIndicator(0)
    }

    private fun updateIndicator(position: Int) {
        currentPage = position.coerceIn(0, (pages.size - 1).coerceAtLeast(0))
        binding.pageIndicator.text = getString(
            R.string.wrapped_page_indicator,
            currentPage + 1,
            pages.size.coerceAtLeast(1)
        )
        binding.btnPrevious.isEnabled = currentPage > 0
        binding.btnNext.isEnabled = currentPage < pages.lastIndex
        updateDots()
    }

    private fun rebuildDots() {
        binding.dotsContainer.removeAllViews()
        binding.dotsContainer.visibility = if (pages.size > 1) View.VISIBLE else View.GONE
        if (pages.size <= 1) return
        val inactive = withAlpha(colorOf(MaterialR.attr.colorOnSurfaceVariant, MaterialR.attr.colorOnSurface), 0.35f)
        repeat(pages.size) {
            val dot = View(this)
            binding.dotsContainer.addView(dot, LinearLayout.LayoutParams(dp(8), dp(8)).apply {
                gravity = Gravity.CENTER_VERTICAL
                marginStart = dp(2)
                marginEnd = dp(2)
            })
            dot.background = dotBackground(inactive)
        }
        binding.dotsContainer.contentDescription = getString(
            R.string.wrapped_dots_description,
            currentPage + 1,
            pages.size
        )
    }

    private fun updateDots() {
        val active = colorOf(MaterialR.attr.colorPrimary, MaterialR.attr.colorOnSurface)
        val inactive = withAlpha(colorOf(MaterialR.attr.colorOnSurfaceVariant, MaterialR.attr.colorOnSurface), 0.35f)
        for (index in 0 until binding.dotsContainer.childCount) {
            val dot = binding.dotsContainer.getChildAt(index)
            val params = dot.layoutParams as? LinearLayout.LayoutParams ?: continue
            val isActive = index == currentPage
            val targetWidth = dp(if (isActive) 20 else 8)
            if (params.width != targetWidth) {
                params.width = targetWidth
                dot.layoutParams = params
            }
            dot.background = dotBackground(if (isActive) active else inactive)
        }
        if (pages.isNotEmpty()) {
            binding.dotsContainer.contentDescription = getString(
                R.string.wrapped_dots_description,
                currentPage + 1,
                pages.size
            )
        }
    }

    private fun dotBackground(color: Int): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = dp(4).toFloat()
        setColor(color)
    }

    // ---------------------------------------------------------------------------------------
    // Modelo de páginas
    // ---------------------------------------------------------------------------------------

    private enum class PageKind(val iconRes: Int) {
        SUMMARY(R.drawable.ic_history),
        STREAK(R.drawable.ic_trending_up),
        HEATMAP(R.drawable.ic_dashboard),
        DAYS(R.drawable.ic_grid_size),
        ARTISTS(R.drawable.ic_artist),
        SONGS(R.drawable.ic_audiotrack),
        ALBUMS(R.drawable.ic_album),
        GENRES(R.drawable.ic_palette),
        DISCOVERIES(R.drawable.ic_star),
        COMPARISON(R.drawable.ic_trending_up),
        EMPTY(R.drawable.ic_music_note_off)
    }

    private data class StatTile(val value: String, val label: String)

    private data class RankRow(
        val title: String,
        val subtitle: String,
        val value: String,
        val progress: Int? = null
    )

    private data class HeatmapData(
        val cells: Map<Pair<Int, Int>, Int>,
        val maxPlays: Int
    )

    private data class EmotionChip(val label: String, val percent: Float)

    private data class WrappedPage(
        val kind: PageKind,
        val title: String,
        val heroValue: String,
        val heroSubtitle: String,
        val stats: List<StatTile> = emptyList(),
        val rowsHeader: String? = null,
        val rows: List<RankRow> = emptyList(),
        val heatmap: HeatmapData? = null,
        val emotions: List<EmotionChip> = emptyList(),
        val showRank: Boolean = true
    )

    private fun buildPages(m: StatsViewModel.Metrics): List<WrappedPage> {
        if (m.countEvents == 0L) {
            return listOf(
                WrappedPage(
                    kind = PageKind.EMPTY,
                    title = getString(R.string.wrapped_empty_title),
                    heroValue = minutesValue(0L),
                    heroSubtitle = getString(R.string.wrapped_empty_hint)
                )
            )
        }

        val wrapped = m.wrapped
        val previous = m.previousPeriod
        val previousHasData = previous != null && (previous.countEvents > 0L || previous.totalMinutes > 0L)
        val deltaText = deltaText(m, previous, previousHasData)
        val result = mutableListOf<WrappedPage>()

        // 1. Resumen
        val topArtist = m.topArtists.firstOrNull()?.artist
        val summarySubtitle = buildList {
            add(getString(R.string.wrapped_summary_subtitle))
            if (!topArtist.isNullOrBlank()) {
                add(getString(R.string.wrapped_summary_top_artist, topArtist))
            }
            add(deltaText)
        }.joinToString("\n")
        result += WrappedPage(
            kind = PageKind.SUMMARY,
            title = getString(R.string.wrapped_page_summary),
            heroValue = minutesValue(m.totalMinutes),
            heroSubtitle = summarySubtitle,
            stats = listOf(
                StatTile(fmt(m.distinctSongs.toLong()), getString(R.string.wrapped_label_songs)),
                StatTile(fmt(m.distinctArtists.toLong()), getString(R.string.wrapped_label_artists)),
                StatTile(fmt(m.activeDays.toLong()), getString(R.string.wrapped_label_days)),
                StatTile(
                    percentValue((m.skipRate * 100f).roundToInt().coerceIn(0, 100)),
                    getString(R.string.wrapped_label_skipped)
                )
            )
        )

        // 2. Rachas
        val streak = wrapped?.streak
        if (wrapped != null && streak != null) {
            val topDay = wrapped.topDay
            val subtitle = if (streak.currentDays == 0 && streak.longestDays == 0) {
                getString(R.string.wrapped_streak_none)
            } else buildString {
                append(getString(R.string.wrapped_streak_longest, streak.longestDays))
                if (topDay != null) {
                    append('\n')
                    append(getString(R.string.wrapped_top_day, formatDay(topDay.dayStartMs), topDay.minutes))
                }
            }
            result += WrappedPage(
                kind = PageKind.STREAK,
                title = getString(R.string.wrapped_page_streak),
                heroValue = getString(R.string.wrapped_streak_days, streak.currentDays),
                heroSubtitle = subtitle,
                stats = listOf(
                    StatTile(streak.currentDays.toString(), getString(R.string.wrapped_label_current_streak)),
                    StatTile(streak.longestDays.toString(), getString(R.string.wrapped_label_longest_streak)),
                    StatTile(
                        topDay?.let { fmt(it.minutes) } ?: getString(R.string.wrapped_no_data),
                        getString(R.string.wrapped_label_top_day)
                    )
                )
            )
        }

        // 3. Mapa de calor horario
        if (wrapped != null && wrapped.heatmap.isNotEmpty()) {
            val maxPlays = wrapped.heatmap.maxOf { it.plays }.coerceAtLeast(1)
            val playsByHour = wrapped.heatmap
                .groupBy { it.hour }
                .mapValues { entry -> entry.value.sumOf { it.plays } }
                .entries
                .sortedByDescending { it.value }
            val maxHourPlays = playsByHour.firstOrNull()?.value?.coerceAtLeast(1) ?: 1
            val hourRows = playsByHour.take(5).map { (hour, plays) ->
                RankRow(
                    title = String.format(Locale.getDefault(), "%02d:00 – %02d:00", hour, (hour + 1) % 24),
                    subtitle = playsLabel(plays),
                    value = fmt(plays.toLong()),
                    progress = (plays * 100f / maxHourPlays).roundToInt()
                )
            }
            result += WrappedPage(
                kind = PageKind.HEATMAP,
                title = getString(R.string.wrapped_page_heatmap),
                heroValue = wrapped.topHour?.let { String.format(Locale.getDefault(), "%02d:00", it) }
                    ?: getString(R.string.wrapped_no_data),
                heroSubtitle = wrapped.topDayOfWeek?.let {
                    getString(R.string.wrapped_top_day_of_week, dayOfWeekName(it))
                } ?: "",
                heatmap = HeatmapData(
                    cells = wrapped.heatmap.associate { (it.dayOfWeek to it.hour) to it.plays },
                    maxPlays = maxPlays
                ),
                rowsHeader = getString(R.string.wrapped_top_hours_title),
                rows = hourRows
            )
        }

        // 4. Minutos por día
        if (wrapped != null && wrapped.minutesByDay.isNotEmpty()) {
            val maxMinutes = wrapped.minutesByDay.maxOf { it.minutes }.coerceAtLeast(1L)
            val top = wrapped.topDay
            result += WrappedPage(
                kind = PageKind.DAYS,
                title = getString(R.string.wrapped_page_days),
                heroValue = top?.let { minutesValue(it.minutes) } ?: getString(R.string.wrapped_no_data),
                heroSubtitle = top?.let {
                    getString(R.string.wrapped_top_day, formatDay(it.dayStartMs), it.minutes)
                } ?: "",
                rows = wrapped.minutesByDay
                    .sortedByDescending { it.minutes }
                    .take(10)
                    .map { day ->
                        RankRow(
                            title = formatDay(day.dayStartMs),
                            subtitle = playsLabel(day.plays),
                            value = minutesValue(day.minutes),
                            progress = (day.minutes * 100f / maxMinutes).roundToInt().coerceIn(0, 100)
                        )
                    }
            )
        }

        // 5. Artistas
        if (m.topArtists.isNotEmpty()) {
            val maxPlays = m.topArtists.maxOf { it.plays }.coerceAtLeast(1)
            val first = m.topArtists.first()
            result += WrappedPage(
                kind = PageKind.ARTISTS,
                title = getString(R.string.wrapped_page_artists),
                heroValue = first.artist,
                heroSubtitle = getString(R.string.stats_album_plays, first.plays, first.minutes),
                rows = m.topArtists.map { artist ->
                    RankRow(
                        title = artist.artist,
                        subtitle = playsLabel(artist.plays),
                        value = minutesValue(artist.minutes),
                        progress = (artist.plays * 100f / maxPlays).roundToInt().coerceIn(0, 100)
                    )
                }
            )
        }

        // 6. Canciones
        if (m.topSongs.isNotEmpty()) {
            val maxPlays = m.topSongs.maxOf { it.plays }.coerceAtLeast(1)
            val first = m.topSongs.first()
            result += WrappedPage(
                kind = PageKind.SONGS,
                title = getString(R.string.wrapped_page_songs),
                heroValue = first.title,
                heroSubtitle = "${first.artist} · ${playsLabel(first.plays)}",
                rows = m.topSongs.map { song ->
                    RankRow(
                        title = song.title,
                        subtitle = "${song.artist} · ${playsLabel(song.plays)}",
                        value = minutesValue(song.minutes),
                        progress = (song.plays * 100f / maxPlays).roundToInt().coerceIn(0, 100)
                    )
                }
            )
        }

        // 7. Álbumes completos (≥70 %)
        val notableAlbums = wrapped?.notableAlbums.orEmpty()
        if (notableAlbums.isNotEmpty()) {
            val first = notableAlbums.first()
            result += WrappedPage(
                kind = PageKind.ALBUMS,
                title = getString(R.string.wrapped_page_albums),
                heroValue = first.album,
                heroSubtitle = "${first.artist} · ${albumCompletion(first.playedTracks, first.totalTracks)}",
                rows = notableAlbums.map { album ->
                    RankRow(
                        title = album.album,
                        subtitle = "${album.artist} · ${albumCompletion(album.playedTracks, album.totalTracks)}",
                        value = percentValue((album.ratio * 100f).roundToInt().coerceIn(0, 100)),
                        progress = (album.ratio * 100f).roundToInt().coerceIn(0, 100)
                    )
                }
            )
        }

        // 8. Géneros y emociones
        val emotions = m.emotionDistribution.entries
            .sortedByDescending { it.value }
            .map { EmotionChip(moodLabel(it.key), it.value) }
        if (m.topGenres.isNotEmpty() || emotions.isNotEmpty()) {
            val firstGenre = m.topGenres.firstOrNull()
            val maxPlays = m.topGenres.maxOfOrNull { it.plays }?.coerceAtLeast(1) ?: 1
            val heroValue = firstGenre?.genre ?: emotions.first().label
            val subtitle = when {
                firstGenre != null -> getString(R.string.stats_album_plays, firstGenre.plays, firstGenre.minutes)
                else -> "${emotions.first().label} · ${percentValue(emotions.first().percent.roundToInt())}"
            }
            result += WrappedPage(
                kind = PageKind.GENRES,
                title = getString(R.string.wrapped_page_genres),
                heroValue = heroValue,
                heroSubtitle = subtitle,
                rows = m.topGenres.map { genre ->
                    RankRow(
                        title = genre.genre,
                        subtitle = playsLabel(genre.plays),
                        value = minutesValue(genre.minutes),
                        progress = (genre.plays * 100f / maxPlays).roundToInt().coerceIn(0, 100)
                    )
                },
                emotions = emotions
            )
        }

        // 9. Descubrimientos
        val discoveries = wrapped?.discoveries
        if (discoveries != null) {
            val total = discoveries.artists.size + discoveries.albums.size + discoveries.songs.size
            if (total > 0) {
                val rows = buildList {
                    if (discoveries.artists.isNotEmpty()) {
                        add(
                            RankRow(
                                title = getString(R.string.wrapped_artists_new_title),
                                subtitle = discoveries.artists.take(5).joinToString(", "),
                                value = discoveries.artists.size.toString()
                            )
                        )
                    }
                    if (discoveries.albums.isNotEmpty()) {
                        add(
                            RankRow(
                                title = getString(R.string.wrapped_albums_new_title),
                                subtitle = discoveries.albums.take(5).joinToString(", "),
                                value = discoveries.albums.size.toString()
                            )
                        )
                    }
                    if (discoveries.songs.isNotEmpty()) {
                        add(
                            RankRow(
                                title = getString(R.string.wrapped_songs_new_title),
                                subtitle = discoveries.songs.take(5).joinToString("; "),
                                value = discoveries.songs.size.toString()
                            )
                        )
                    }
                }
                result += WrappedPage(
                    kind = PageKind.DISCOVERIES,
                    title = getString(R.string.wrapped_page_discoveries),
                    heroValue = fmt(total.toLong()),
                    heroSubtitle = getString(R.string.wrapped_label_new_total),
                    stats = listOf(
                        StatTile(discoveries.artists.size.toString(), getString(R.string.wrapped_label_new_artists)),
                        StatTile(discoveries.albums.size.toString(), getString(R.string.wrapped_label_new_albums)),
                        StatTile(discoveries.songs.size.toString(), getString(R.string.wrapped_label_new_songs))
                    ),
                    rows = rows,
                    showRank = false
                )
            }
        }

        // 10. Comparación con el período anterior
        if (previous != null && previousHasData) {
            val deltaPct = if (previous.totalMinutes > 0L) {
                ((m.totalMinutes - previous.totalMinutes) * 100f / previous.totalMinutes).roundToInt()
            } else null
            val heroValue = when {
                deltaPct == null -> "—"
                deltaPct > 0 -> "+${percentValue(deltaPct)}"
                deltaPct < 0 -> "-${percentValue(-deltaPct)}"
                else -> percentValue(0)
            }
            result += WrappedPage(
                kind = PageKind.COMPARISON,
                title = getString(R.string.wrapped_page_comparison),
                heroValue = heroValue,
                heroSubtitle = deltaText,
                rows = listOf(
                    RankRow(
                        title = getString(R.string.wrapped_metric_minutes),
                        subtitle = getString(
                            R.string.wrapped_compare_previous,
                            minutesValue(previous.totalMinutes),
                            minutesValue(m.totalMinutes)
                        ),
                        value = "",
                        progress = sharePct(previous.totalMinutes, m.totalMinutes)
                    ),
                    RankRow(
                        title = getString(R.string.wrapped_metric_events),
                        subtitle = getString(
                            R.string.wrapped_compare_previous,
                            fmt(previous.countEvents),
                            fmt(m.countEvents)
                        ),
                        value = "",
                        progress = sharePct(previous.countEvents, m.countEvents)
                    ),
                    RankRow(
                        title = getString(R.string.wrapped_metric_songs),
                        subtitle = getString(
                            R.string.wrapped_compare_previous,
                            previous.distinctSongs.toString(),
                            m.distinctSongs.toString()
                        ),
                        value = "",
                        progress = sharePct(
                            previous.distinctSongs.toLong(),
                            m.distinctSongs.toLong()
                        )
                    )
                ),
                showRank = false
            )
        }

        return result
    }

    private fun deltaText(
        metrics: StatsViewModel.Metrics,
        previous: StatsViewModel.PreviousPeriodMetrics?,
        previousHasData: Boolean
    ): String {
        if (!previousHasData || previous == null || previous.totalMinutes <= 0L) {
            return getString(R.string.wrapped_delta_new)
        }
        val delta = ((metrics.totalMinutes - previous.totalMinutes) * 100f / previous.totalMinutes).roundToInt()
        return when {
            delta > 0 -> getString(R.string.wrapped_delta_up, delta)
            delta < 0 -> getString(R.string.wrapped_delta_down, -delta)
            else -> getString(R.string.wrapped_delta_same)
        }
    }

    private fun sharePct(previous: Long, current: Long): Int {
        val max = maxOf(previous, current)
        if (max <= 0L) return 0
        return (current * 100f / max).roundToInt().coerceIn(0, 100)
    }

    // ---------------------------------------------------------------------------------------
    // Adaptador y binding de cada página
    // ---------------------------------------------------------------------------------------

    private inner class WrappedPagerAdapter : RecyclerView.Adapter<WrappedPagerAdapter.PageViewHolder>() {
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): PageViewHolder {
            val binding = ItemWrappedPageBinding.inflate(
                LayoutInflater.from(parent.context),
                parent,
                false
            )
            return PageViewHolder(binding)
        }

        override fun onBindViewHolder(holder: PageViewHolder, position: Int) {
            holder.bind(pages[position])
        }

        override fun getItemCount(): Int = pages.size

        inner class PageViewHolder(
            val binding: ItemWrappedPageBinding
        ) : RecyclerView.ViewHolder(binding.root) {

            fun bind(page: WrappedPage) {
                binding.pageTitle.text = page.title
                binding.heroIcon.setImageResource(page.kind.iconRes)
                binding.heroValue.text = page.heroValue
                binding.heroSubtitle.text = page.heroSubtitle
                binding.heroSubtitle.visibility = if (page.heroSubtitle.isBlank()) View.GONE else View.VISIBLE
                applyHeroGradient(binding.heroCard)
                bindStats(page, binding)
                bindHeatmap(page, binding)
                bindRows(page, binding)
                bindEmotions(page, binding)
                animatePage(binding)
            }

            private fun animatePage(binding: ItemWrappedPageBinding) {
                if (binding.heroCard.visibility == View.VISIBLE) {
                    binding.heroCard.fadeSlideIn(0L, 14f, 420L)
                }
                val statViews = (0 until binding.statsGrid.childCount).map {
                    binding.statsGrid.getChildAt(it)
                }
                statViews.forEachIndexed { index, view ->
                    if (view.visibility == View.VISIBLE) view.popIn(70L + index * 45L, 300L)
                }
                if (binding.heatmapContainer.visibility == View.VISIBLE) {
                    binding.heatmapContainer.fadeSlideIn(80L, 12f, 360L)
                }
                if (binding.rowsHeader.visibility == View.VISIBLE) {
                    binding.rowsHeader.fadeSlideIn(80L, 10f, 320L)
                }
                val rowViews = (0 until binding.rowsContainer.childCount).map {
                    binding.rowsContainer.getChildAt(it)
                }
                rowViews.staggerIn(stepMs = 35L, fromDp = 12f, startDelay = 110L)
                if (binding.chipsContainer.visibility == View.VISIBLE) {
                    binding.chipsContainer.fadeSlideIn(160L, 12f, 360L)
                }
            }
        }
    }

    private fun applyHeroGradient(target: View) {
        val primary = colorOf(MaterialR.attr.colorPrimaryContainer, MaterialR.attr.colorPrimary)
        val secondary = colorOf(MaterialR.attr.colorSecondaryContainer, MaterialR.attr.colorPrimary)
        val surface = colorOf(MaterialR.attr.colorSurface, MaterialR.attr.colorPrimary)
        val middle = blendColors(primary, secondary, 0.55f)
        val end = blendColors(primary, surface, 0.35f)
        val drawable = GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(primary, middle, end)
        ).apply {
            cornerRadius = dp(28).toFloat()
        }
        target.background = drawable
    }

    private fun bindStats(page: WrappedPage, binding: ItemWrappedPageBinding) {
        binding.statsGrid.removeAllViews()
        binding.statsGrid.visibility = if (page.stats.isEmpty()) View.GONE else View.VISIBLE
        if (page.stats.isEmpty()) return
        val inflater = LayoutInflater.from(this)
        page.stats.forEach { tile ->
            val item = ItemWrappedStatBinding.inflate(inflater, binding.statsGrid, false)
            item.statValue.text = tile.value
            item.statLabel.text = tile.label
            val params = item.root.layoutParams as? GridLayout.LayoutParams
            if (params != null) {
                params.width = 0
                params.columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                item.root.layoutParams = params
            }
            binding.statsGrid.addView(item.root)
        }
    }

    private fun bindHeatmap(page: WrappedPage, binding: ItemWrappedPageBinding) {
        val container = binding.heatmapContainer
        container.removeAllViews()
        val data = page.heatmap
        if (data == null) {
            container.visibility = View.GONE
            return
        }
        container.visibility = View.VISIBLE

        val primary = colorOf(MaterialR.attr.colorPrimary, MaterialR.attr.colorOnSurface)
        val surfaceVariant = colorOf(MaterialR.attr.colorSurfaceVariant, MaterialR.attr.colorSurface)
        val onSurfaceVariant = colorOf(MaterialR.attr.colorOnSurfaceVariant, MaterialR.attr.colorOnSurface)

        container.addView(sectionTitle(getString(R.string.wrapped_heatmap_title), primary))

        val grid = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            contentDescription = getString(R.string.wrapped_heatmap_description)
        }
        val dayLabels = arrayOf("dom", "lun", "mar", "mié", "jue", "vie", "sáb")
        for (dayOfWeek in 1..7) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            row.addView(TextView(this).apply {
                text = dayLabels[(dayOfWeek - 1).coerceIn(0, dayLabels.lastIndex)]
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
                setTextColor(onSurfaceVariant)
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(dp(26), dp(16))
            })
            for (hour in 0..23) {
                val plays = data.cells[dayOfWeek to hour] ?: 0
                val fraction = if (data.maxPlays <= 0) 0f else plays.toFloat() / data.maxPlays
                val color = if (plays <= 0) {
                    surfaceVariant
                } else {
                    blendColors(surfaceVariant, primary, 0.25f + 0.75f * fraction)
                }
                val cell = View(this).apply {
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.RECTANGLE
                        cornerRadius = dp(3).toFloat()
                        setColor(color)
                    }
                }
                row.addView(cell, LinearLayout.LayoutParams(0, dp(14), 1f).apply {
                    marginStart = dp(1)
                    marginEnd = dp(1)
                })
            }
            grid.addView(row, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(2) })
        }
        container.addView(grid)

        val legend = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL or Gravity.END
        }
        legend.addView(legendLabel(getString(R.string.wrapped_heatmap_legend_less), onSurfaceVariant))
        for (index in 0..4) {
            val fraction = index / 4f
            val color = if (index == 0) surfaceVariant else blendColors(surfaceVariant, primary, 0.25f + 0.75f * fraction)
            val swatch = View(this).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = dp(3).toFloat()
                    setColor(color)
                }
            }
            legend.addView(swatch, LinearLayout.LayoutParams(dp(12), dp(12)).apply {
                marginStart = dp(3)
                marginEnd = dp(3)
            })
        }
        legend.addView(legendLabel(getString(R.string.wrapped_heatmap_legend_more), onSurfaceVariant))
        container.addView(legend, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(8) })
    }

    private fun sectionTitle(text: String, color: Int): TextView = TextView(this).apply {
        this.text = text
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
        setTypeface(typeface, Typeface.BOLD)
        setTextColor(color)
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            topMargin = dp(20)
            bottomMargin = dp(8)
        }
    }

    private fun legendLabel(text: String, color: Int): TextView = TextView(this).apply {
        this.text = text
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
        setTextColor(color)
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            marginStart = dp(4)
            marginEnd = dp(4)
        }
    }

    private fun bindRows(page: WrappedPage, binding: ItemWrappedPageBinding) {
        binding.rowsHeader.text = page.rowsHeader ?: ""
        binding.rowsHeader.visibility =
            if (page.rowsHeader.isNullOrBlank() || page.rows.isEmpty()) View.GONE else View.VISIBLE
        binding.rowsContainer.removeAllViews()
        binding.rowsContainer.visibility = if (page.rows.isEmpty()) View.GONE else View.VISIBLE
        if (page.rows.isEmpty()) return
        val inflater = LayoutInflater.from(this)
        page.rows.forEachIndexed { index, rowData ->
            val row = ItemWrappedRowBinding.inflate(inflater, binding.rowsContainer, false)
            row.rank.text = String.format(Locale.getDefault(), "%02d", index + 1)
            row.rank.visibility = if (page.showRank) View.VISIBLE else View.GONE
            row.rowTitle.text = rowData.title
            row.rowSubtitle.text = rowData.subtitle
            row.rowSubtitle.visibility = if (rowData.subtitle.isBlank()) View.GONE else View.VISIBLE
            row.rowValue.text = rowData.value
            row.rowValue.visibility = if (rowData.value.isBlank()) View.GONE else View.VISIBLE
            if (rowData.progress != null) {
                row.rowBar.visibility = View.VISIBLE
                if (!page.showRank) {
                    (row.rowBar.layoutParams as? ViewGroup.MarginLayoutParams)?.let {
                        it.marginStart = 0
                    }
                }
                row.rowBar.setProgressCompat(0, false)
                val target = rowData.progress.coerceIn(0, 100)
                row.rowBar.post { row.rowBar.setProgressCompat(target, true) }
            } else {
                row.rowBar.visibility = View.GONE
            }
            binding.rowsContainer.addView(row.root)
        }
    }

    private fun bindEmotions(page: WrappedPage, binding: ItemWrappedPageBinding) {
        val container = binding.chipsContainer
        container.removeAllViews()
        if (page.emotions.isEmpty()) {
            container.visibility = View.GONE
            return
        }
        container.visibility = View.VISIBLE
        val primary = colorOf(MaterialR.attr.colorPrimary, MaterialR.attr.colorOnSurface)
        container.addView(sectionTitle(getString(R.string.wrapped_emotions_title), primary))
        val group = ChipGroup(this).apply {
            isSingleLine = false
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }
        page.emotions.forEach { emotion ->
            val chip = Chip(this).apply {
                text = "${emotion.label} · ${percentValue(emotion.percent.roundToInt())}"
                isClickable = false
                isCheckable = false
                isFocusable = false
                chipMinHeight = dp(32).toFloat()
            }
            group.addView(chip)
        }
        container.addView(group)
    }

    // ---------------------------------------------------------------------------------------
    // Utilidades
    // ---------------------------------------------------------------------------------------

    private fun sharePage() {
        val page = pages.getOrNull(currentPage) ?: return
        val holder = binding.pager.findViewHolderForAdapterPosition(currentPage) as? WrappedPagerAdapter.PageViewHolder
        val root = holder?.binding?.root
        if (root != null && root.width > 0 && root.height > 0) {
            val shared = runCatching { StatsCardExporter.exportAndShare(this, root) }.isSuccess
            if (shared) return
        }
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, page.title)
            putExtra(Intent.EXTRA_TEXT, pageAsText(page))
        }
        runCatching {
            startActivity(Intent.createChooser(intent, getString(R.string.wrapped_share)))
        }
    }

    private fun pageAsText(page: WrappedPage): String = buildString {
        append(page.title).append('\n')
        append(page.heroValue)
        if (page.heroSubtitle.isNotBlank()) {
            append('\n').append(page.heroSubtitle)
        }
        page.stats.forEach { tile ->
            append('\n').append("• ${tile.value} ${tile.label}")
        }
        page.rows.forEach { row ->
            append('\n').append("• ${row.title}")
            if (row.subtitle.isNotBlank()) append(" — ${row.subtitle}")
            if (row.value.isNotBlank()) append(" (${row.value})")
        }
        page.emotions.forEach { emotion ->
            append('\n').append("• ${emotion.label}: ${percentValue(emotion.percent.roundToInt())}")
        }
    }

    private fun colorOf(attrRes: Int, fallbackAttr: Int): Int {
        val value = TypedValue()
        if (theme.resolveAttribute(attrRes, value, true)) return value.data
        if (theme.resolveAttribute(fallbackAttr, value, true)) return value.data
        return Color.GRAY
    }

    private fun blendColors(from: Int, to: Int, fraction: Float): Int {
        val f = fraction.coerceIn(0f, 1f)
        return Color.rgb(
            (Color.red(from) + (Color.red(to) - Color.red(from)) * f).roundToInt(),
            (Color.green(from) + (Color.green(to) - Color.green(from)) * f).roundToInt(),
            (Color.blue(from) + (Color.blue(to) - Color.blue(from)) * f).roundToInt()
        )
    }

    private fun withAlpha(color: Int, alpha: Float): Int = Color.argb(
        (alpha.coerceIn(0f, 1f) * 255f).roundToInt(),
        Color.red(color),
        Color.green(color),
        Color.blue(color)
    )

    private fun fmt(value: Long): String = NumberFormat.getIntegerInstance().format(value)

    private fun minutesValue(minutes: Long): String =
        getString(R.string.wrapped_minutes_value, fmt(minutes))

    private fun percentValue(percent: Int): String =
        getString(R.string.wrapped_percent_value, percent)

    private fun playsLabel(plays: Int): String =
        resources.getQuantityString(R.plurals.wrapped_plays, plays, plays)

    private fun albumCompletion(played: Int, total: Int): String =
        getString(R.string.wrapped_album_completion, played, total)

    private fun dp(value: Int): Int = (value * density).roundToInt()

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

    /** [dayOfWeek] usa la convención de Calendar (1=domingo … 7=sábado). */
    private fun dayOfWeekName(dayOfWeek: Int): String {
        val names = arrayOf("domingo", "lunes", "martes", "miércoles", "jueves", "viernes", "sábado")
        val index = (dayOfWeek - 1).coerceIn(0, names.lastIndex)
        return names[index]
    }

    private fun moodLabel(key: String): String = when (key.uppercase(Locale.getDefault())) {
        "HAPPY" -> getString(R.string.wrapped_mood_happy)
        "SAD" -> getString(R.string.wrapped_mood_sad)
        "CALM" -> getString(R.string.wrapped_mood_calm)
        "ENERGETIC" -> getString(R.string.wrapped_mood_energetic)
        "AGGRESSIVE" -> getString(R.string.wrapped_mood_aggressive)
        "ROMANTIC" -> getString(R.string.wrapped_mood_romantic)
        "UNKNOWN" -> getString(R.string.wrapped_mood_unknown)
        else -> key.lowercase(Locale.getDefault()).replaceFirstChar { it.titlecase(Locale.getDefault()) }
    }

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
