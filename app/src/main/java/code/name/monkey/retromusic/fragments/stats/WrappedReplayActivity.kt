package code.name.monkey.retromusic.fragments.stats

import android.animation.ValueAnimator
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.os.Bundle
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.LinearInterpolator
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.Toast
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.PagerSnapHelper
import code.name.monkey.retromusic.extensions.installDepthPaging
import code.name.monkey.retromusic.extensions.Ui2Spring
import code.name.monkey.retromusic.extensions.springAnimate
import androidx.recyclerview.widget.RecyclerView
import code.name.monkey.appthemehelper.util.ToolbarContentTintHelper
import code.name.monkey.retromusic.R
import code.name.monkey.retromusic.activities.base.AbsThemeActivity
import code.name.monkey.retromusic.databinding.ActivityWrappedReplayBinding
import code.name.monkey.retromusic.databinding.ItemWrappedPageBinding
import code.name.monkey.retromusic.databinding.ItemWrappedRowBinding
import code.name.monkey.retromusic.databinding.ItemWrappedStatBinding
import code.name.monkey.retromusic.extensions.applyHeroSurface
import code.name.monkey.retromusic.extensions.applyStatusChip
import code.name.monkey.retromusic.extensions.applyTileSurface
import code.name.monkey.retromusic.extensions.countUp
import code.name.monkey.retromusic.extensions.fadeSlideIn
import code.name.monkey.retromusic.extensions.floatGently
import code.name.monkey.retromusic.extensions.hapticConfirm
import code.name.monkey.retromusic.extensions.hapticTick
import code.name.monkey.retromusic.extensions.installPressSpring
import code.name.monkey.retromusic.extensions.motionEnabled
import code.name.monkey.retromusic.extensions.popIn
import code.name.monkey.retromusic.extensions.roundedBg
import code.name.monkey.retromusic.extensions.staggerIn
import code.name.monkey.retromusic.extensions.stopFloating
import code.name.monkey.retromusic.extensions.uiPalette
import code.name.monkey.retromusic.extensions.UiTones
import code.name.monkey.retromusic.extensions.withAlphaF
import code.name.monkey.retromusic.glide.RetroGlideExtension
import code.name.monkey.retromusic.glide.RetroGlideExtension.songCoverOptions
import code.name.monkey.retromusic.model.Song
import code.name.monkey.retromusic.repository.SongRepository
import code.name.monkey.retromusic.service.vault.VaultSong
import code.name.monkey.retromusic.views.wrapped.WrappedAmbientView
import com.bumptech.glide.Glide
import com.google.android.material.chip.Chip
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.android.ext.android.inject
import org.koin.androidx.viewmodel.ext.android.viewModel
import java.text.NumberFormat
import java.util.Calendar
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Wrapped / Replay de escucha (D2), rediseño UI Parte 2.
 *
 * Experiencia tipo "historias" (referencias: Spotify Wrapped, Apple Music Replay, YouTube Music
 * Recap) adaptada al lenguaje visual de Retro Music:
 * - Portada → capítulos numerados → cierre con tarjeta resumen y acciones.
 * - Barra segmentada superior y avance automático opcional (play/pausa); tocar el pager pausa.
 * - Tarjeta hero plana tintada con el acento (sin degradados) y fondo vivo
 *   [WrappedAmbientView] distinto por capítulo; contadores animados, portadas con flotación
 *   suave, mapa de calor interactivo, "antes y ahora" y espectro de emociones.
 * - Todo respeta movimiento reducido; háptica ligera al cambiar de página.
 * - Privacidad: las portadas de canciones del baúl nunca se cargan (se muestra el ícono).
 *
 * Los datos siguen saliendo de [StatsViewModel] sin cambios de lógica.
 */
class WrappedReplayActivity : AbsThemeActivity() {

    private lateinit var binding: ActivityWrappedReplayBinding
    private val statsViewModel: StatsViewModel by viewModel()
    private val songRepository: SongRepository by inject()
    private val pagerAdapter = WrappedPagerAdapter()
    private val snapHelper = PagerSnapHelper()
    private var pages: List<WrappedPage> = emptyList()
    private var currentPage = 0
    private var songsById: Map<Long, Song> = emptyMap()

    private var autoplay = false
    private var storyAnimator: ValueAnimator? = null

    private val density: Float get() = resources.displayMetrics.density

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityWrappedReplayBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        ToolbarContentTintHelper.colorBackButton(binding.toolbar)
        binding.toolbar.setNavigationOnClickListener { finish() }

        val layoutManager = LinearLayoutManager(this, RecyclerView.HORIZONTAL, false)
        binding.pager.layoutManager = layoutManager
        binding.pager.adapter = pagerAdapter
        binding.pager.setHasFixedSize(false)
        snapHelper.attachToRecyclerView(binding.pager)
        // Paso entre páginas con profundidad: la activa al frente, las vecinas se alejan.
        binding.pager.installDepthPaging()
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
        // Tocar o arrastrar el contenido pausa el avance automático (como en las historias).
        binding.pager.addOnItemTouchListener(object : RecyclerView.SimpleOnItemTouchListener() {
            override fun onInterceptTouchEvent(rv: RecyclerView, e: MotionEvent): Boolean {
                if (e.actionMasked == MotionEvent.ACTION_DOWN && autoplay) setAutoplay(false)
                return false
            }
        })

        binding.btnPrevious.setOnClickListener { goTo(currentPage - 1) }
        binding.btnNext.setOnClickListener { goTo(currentPage + 1) }
        binding.btnShare.setOnClickListener { sharePage() }
        binding.btnAutoplay.setOnClickListener { setAutoplay(!autoplay) }
        listOf(binding.btnPrevious, binding.btnNext, binding.btnShare, binding.btnAutoplay)
            .forEach { it.installPressSpring() }
        applyChromeColors()

        statsViewModel.loading.observe(this) { loading ->
            val show = loading == true && pages.isEmpty()
            binding.progress.visibility = if (show) View.VISIBLE else View.GONE
            binding.loadingEq.setActive(show)
            binding.transportBar.alpha = if (show) 0.4f else 1f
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
        includeVault = intent.getBooleanExtra(EXTRA_INCLUDE_VAULT, false)
        currentPeriod = period
        binding.toolbar.subtitle = getString(periodLabel(period))
        // Tocar la barra (o el menú) permite cambiar de período sin salir de Wrapped.
        binding.toolbar.setOnClickListener { showPeriodPicker() }
        statsViewModel.setRange(from, to, period, includeVault = includeVault)
    }

    private var currentPeriod = StatsViewModel.Period.YEAR
    private var includeVault = false

    private fun periodLabel(period: StatsViewModel.Period): Int = when (period) {
        StatsViewModel.Period.DAY -> R.string.wrapped_period_day
        StatsViewModel.Period.WEEK -> R.string.wrapped_period_week
        StatsViewModel.Period.MONTH -> R.string.wrapped_period_month
        StatsViewModel.Period.YEAR -> R.string.wrapped_period_year
    }

    override fun onCreateOptionsMenu(menu: android.view.Menu): Boolean {
        menu.add(0, MENU_PERIOD, 0, R.string.wrapped_change_period)
            .setShowAsAction(android.view.MenuItem.SHOW_AS_ACTION_NEVER)
        return true
    }

    override fun onOptionsItemSelected(item: android.view.MenuItem): Boolean {
        if (item.itemId == MENU_PERIOD) { showPeriodPicker(); return true }
        return super.onOptionsItemSelected(item)
    }

    private fun showPeriodPicker() {
        setAutoplay(false)
        val periods = StatsViewModel.Period.values()
        val popup = androidx.appcompat.widget.PopupMenu(this, binding.toolbar, android.view.Gravity.END)
        periods.forEachIndexed { i, p ->
            popup.menu.add(0, i, i, periodLabel(p)).apply {
                isCheckable = true
                isChecked = p == currentPeriod
            }
        }
        popup.menu.setGroupCheckable(0, true, true)
        popup.setOnMenuItemClickListener { item ->
            val chosen = periods[item.itemId]
            if (chosen != currentPeriod) {
                currentPeriod = chosen
                binding.toolbar.hapticTick()
                binding.toolbar.subtitle = getString(periodLabel(chosen))
                val (from, to) = StatsViewModel.rangeFor(chosen)
                // Fundido corto del pager mientras llegan los nuevos datos.
                binding.pager.springAnimate(Ui2Spring.DEFAULT_EFFECTS) { alpha(0.35f) }
                statsViewModel.setRange(from, to, chosen, includeVault = includeVault)
            }
            true
        }
        popup.show()
    }

    override fun onPause() {
        setAutoplay(false)
        super.onPause()
    }

    override fun onDestroy() {
        storyAnimator?.cancel()
        super.onDestroy()
    }

    private fun applyChromeColors() {
        val p = uiPalette()
        binding.btnAutoplay.backgroundTintList = ColorStateList.valueOf(p.accent)
        binding.btnAutoplay.iconTint = ColorStateList.valueOf(p.onAccent)
        val icon = ColorStateList.valueOf(p.textPrimary)
        binding.btnPrevious.iconTint = icon
        binding.btnNext.iconTint = icon
        binding.btnShare.iconTint = icon
        binding.loadingEq.setColors(p.accent.withAlphaF(0.55f), p.accent)
        binding.storyProgress.resolveColors()
    }

    // ---------------------------------------------------------------------------------------
    // Navegación, historias y avance automático
    // ---------------------------------------------------------------------------------------

    private fun goTo(position: Int) {
        if (position !in pages.indices) return
        if (motionEnabled()) binding.pager.smoothScrollToPosition(position)
        else binding.pager.scrollToPosition(position)
        updateIndicator(position)
    }

    private fun setAutoplay(enabled: Boolean) {
        if (enabled && pages.size <= 1) return
        autoplay = enabled
        binding.btnAutoplay.setIconResource(if (enabled) R.drawable.ic_pause else R.drawable.ic_play_arrow)
        binding.btnAutoplay.contentDescription = getString(
            if (enabled) R.string.wrapped_autoplay_pause else R.string.wrapped_autoplay_play
        )
        if (enabled) {
            if (currentPage >= pages.lastIndex) goTo(0)
            startStoryTimer()
        } else {
            storyAnimator?.cancel()
            storyAnimator = null
            binding.storyProgress.progress = 1f
        }
    }

    private fun startStoryTimer() {
        storyAnimator?.cancel()
        if (!autoplay) return
        storyAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = STORY_DURATION_MS
            interpolator = LinearInterpolator()
            addUpdateListener { binding.storyProgress.progress = it.animatedValue as Float }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                private var cancelled = false
                override fun onAnimationCancel(animation: android.animation.Animator) {
                    cancelled = true
                }

                override fun onAnimationEnd(animation: android.animation.Animator) {
                    if (cancelled || !autoplay) return
                    if (currentPage < pages.lastIndex) goTo(currentPage + 1) else setAutoplay(false)
                }
            })
            start()
        }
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
        binding.storyProgress.segments = pages.size
        binding.storyProgress.visibility = if (pages.size > 1) View.VISIBLE else View.INVISIBLE
        binding.btnAutoplay.visibility = if (pages.size > 1) View.VISIBLE else View.GONE
        rebuildDots()
        currentPage = -1
        updateIndicator(0)
        resolveCovers(metrics)
        if (binding.pager.alpha < 1f) binding.pager.springAnimate(Ui2Spring.DEFAULT_EFFECTS) { alpha(1f) }
    }

    /** Resuelve las canciones del top fuera del hilo principal para mostrar sus portadas. */
    private fun resolveCovers(metrics: StatsViewModel.Metrics) {
        val ids = metrics.topSongs.map { it.songId }.filterNot { VaultSong.isVaultId(it) }.distinct()
        if (ids.isEmpty()) return
        lifecycleScope.launch {
            val resolved = withContext(Dispatchers.IO) {
                ids.mapNotNull { id ->
                    runCatching { songRepository.song(id) }.getOrNull()
                        ?.takeIf { it.id == id }
                        ?.let { id to it }
                }.toMap()
            }
            if (resolved.isEmpty()) return@launch
            songsById = resolved
            pages.forEachIndexed { index, page ->
                if (page.heroSongId != null || page.rows.any { it.songId != null }) {
                    pagerAdapter.notifyItemChanged(index, PAYLOAD_COVERS)
                }
            }
        }
    }

    private fun updateIndicator(position: Int) {
        val target = position.coerceIn(0, (pages.size - 1).coerceAtLeast(0))
        val changed = target != currentPage
        currentPage = target
        binding.pageIndicator.text = getString(
            R.string.wrapped_page_indicator,
            currentPage + 1,
            pages.size.coerceAtLeast(1)
        )
        binding.btnPrevious.isEnabled = currentPage > 0
        binding.btnNext.isEnabled = currentPage < pages.lastIndex
        binding.btnPrevious.alpha = if (binding.btnPrevious.isEnabled) 1f else 0.35f
        binding.btnNext.alpha = if (binding.btnNext.isEnabled) 1f else 0.35f
        binding.storyProgress.current = currentPage
        binding.storyProgress.progress = if (autoplay) 0f else 1f
        updateDots()
        if (changed) {
            binding.pager.hapticTick()
            if (autoplay) startStoryTimer()
        }
    }

    private fun rebuildDots() {
        binding.dotsContainer.removeAllViews()
        binding.dotsContainer.visibility = if (pages.size > 1) View.VISIBLE else View.GONE
        if (pages.size <= 1) return
        repeat(pages.size) {
            val dot = View(this)
            binding.dotsContainer.addView(dot, LinearLayout.LayoutParams(dp(6), dp(6)).apply {
                gravity = android.view.Gravity.CENTER_VERTICAL
                marginStart = dp(2)
                marginEnd = dp(2)
            })
        }
    }

    private fun updateDots() {
        val p = uiPalette()
        val inactive = p.textPrimary.withAlphaF(0.25f)
        for (index in 0 until binding.dotsContainer.childCount) {
            val dot = binding.dotsContainer.getChildAt(index)
            val params = dot.layoutParams as? LinearLayout.LayoutParams ?: continue
            val isActive = index == currentPage
            val targetWidth = dp(if (isActive) 18 else 6)
            if (params.width != targetWidth) {
                params.width = targetWidth
                dot.layoutParams = params
            }
            dot.background = roundedBg(if (isActive) p.accent else inactive, dp(3).toFloat())
        }
    }

    // ---------------------------------------------------------------------------------------
    // Modelo de páginas
    // ---------------------------------------------------------------------------------------

    private enum class PageKind(val iconRes: Int) {
        INTRO(R.drawable.ic_play_arrow),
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
        PERSONA(R.drawable.ic_face),
        OUTRO(R.drawable.ic_share),
        EMPTY(R.drawable.ic_music_note_off)
    }

    private data class StatTile(val value: String, val label: String)

    private data class RankRow(
        val title: String,
        val subtitle: String,
        val value: String,
        val progress: Int? = null,
        val songId: Long? = null
    )

    private data class HeatmapData(
        val cells: Map<Pair<Int, Int>, Int>,
        val maxPlays: Int
    )

    private data class CompareData(val previousMinutes: Long, val currentMinutes: Long)

    private data class EmotionChip(val label: String, val percent: Float)

    private data class WrappedPage(
        val kind: PageKind,
        val title: String,
        val heroValue: String,
        val heroSubtitle: String,
        val kicker: String = "",
        /** Si no es nulo, [heroValue] se anima contando hasta este número. */
        val heroNumber: Long? = null,
        val heroNumberFormat: ((Long) -> String)? = null,
        val heroSongId: Long? = null,
        val badge: String? = null,
        val badgeUp: Boolean = true,
        val ambient: WrappedAmbientView.Style = WrappedAmbientView.Style.RINGS,
        val stats: List<StatTile> = emptyList(),
        val rowsHeader: String? = null,
        val rows: List<RankRow> = emptyList(),
        val heatmap: HeatmapData? = null,
        val compare: CompareData? = null,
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
                    heroSubtitle = getString(R.string.wrapped_empty_hint),
                    ambient = WrappedAmbientView.Style.RINGS
                )
            )
        }

        val wrapped = m.wrapped
        val previous = m.previousPeriod
        val previousHasData = previous != null && (previous.countEvents > 0L || previous.totalMinutes > 0L)
        val deltaText = deltaText(m, previous, previousHasData)
        val result = mutableListOf<WrappedPage>()
        val deltaPctOrNull = if (previousHasData && previous != null && previous.totalMinutes > 0L) {
            ((m.totalMinutes - previous.totalMinutes) * 100f / previous.totalMinutes).roundToInt()
        } else null

        // 0. Portada / intro (tipo apertura de Apple Music Replay)
        result += WrappedPage(
            kind = PageKind.INTRO,
            title = getString(R.string.wrapped_intro_title),
            kicker = getString(R.string.wrapped_intro_kicker),
            heroValue = minutesValue(m.totalMinutes),
            heroNumber = m.totalMinutes,
            heroSubtitle = getString(R.string.wrapped_intro_hint),
            ambient = WrappedAmbientView.Style.RINGS
        )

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
            heroNumber = m.totalMinutes,
            heroSubtitle = summarySubtitle,
            badge = deltaPctOrNull?.let { badgeFor(it) },
            badgeUp = (deltaPctOrNull ?: 0) >= 0,
            ambient = WrappedAmbientView.Style.ORBIT,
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
                heroNumber = streak.currentDays.toLong(),
                heroNumberFormat = { getString(R.string.wrapped_streak_days, it.toInt()) },
                heroSubtitle = subtitle,
                ambient = WrappedAmbientView.Style.WAVES,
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
                rows = hourRows,
                ambient = WrappedAmbientView.Style.GRID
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
                heroNumber = top?.minutes,
                heroSubtitle = top?.let {
                    getString(R.string.wrapped_top_day, formatDay(it.dayStartMs), it.minutes)
                } ?: "",
                ambient = WrappedAmbientView.Style.WAVES,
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
                ambient = WrappedAmbientView.Style.ORBIT,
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
                heroSongId = first.songId,
                ambient = WrappedAmbientView.Style.RINGS,
                rows = m.topSongs.map { song ->
                    RankRow(
                        songId = song.songId,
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
                ambient = WrappedAmbientView.Style.ORBIT,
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
                ambient = WrappedAmbientView.Style.WAVES,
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
                    heroNumber = total.toLong(),
                    heroSubtitle = getString(R.string.wrapped_label_new_total),
                    ambient = WrappedAmbientView.Style.GRID,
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
                compare = CompareData(previous.totalMinutes, m.totalMinutes),
                ambient = WrappedAmbientView.Style.ORBIT,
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

        // 10 bis. Perfil de escucha (como la "personalidad" de Spotify Wrapped), calculado
        // solo con datos locales del período.
        buildPersonaPage(m)?.let { result += it }

        // 11. Cierre: tarjeta resumen lista para compartir
        val topSong = m.topSongs.firstOrNull()
        result += WrappedPage(
            kind = PageKind.OUTRO,
            title = getString(R.string.wrapped_outro_title),
            kicker = getString(R.string.wrapped_outro_kicker),
            heroValue = minutesValue(m.totalMinutes),
            heroNumber = m.totalMinutes,
            heroSubtitle = getString(R.string.wrapped_outro_hint),
            heroSongId = topSong?.songId,
            ambient = WrappedAmbientView.Style.RINGS,
            rows = buildList {
                m.topArtists.firstOrNull()?.let {
                    add(RankRow(getString(R.string.wrapped_outro_top_artist), it.artist, playsLabel(it.plays)))
                }
                topSong?.let {
                    add(RankRow(getString(R.string.wrapped_outro_top_song), "${it.title} · ${it.artist}", playsLabel(it.plays), songId = it.songId))
                }
                m.topGenres.firstOrNull()?.let {
                    add(RankRow(getString(R.string.wrapped_outro_top_genre), it.genre, minutesValue(it.minutes)))
                }
            },
            stats = listOf(
                StatTile(fmt(m.distinctSongs.toLong()), getString(R.string.wrapped_label_songs)),
                StatTile(fmt(m.activeDays.toLong()), getString(R.string.wrapped_label_days))
            ),
            showRank = false
        )

        // Numeración editorial "Capítulo N" para las páginas intermedias.
        var chapter = 0
        return result.map { page ->
            if (page.kind == PageKind.INTRO || page.kind == PageKind.OUTRO || page.kind == PageKind.EMPTY) page
            else page.copy(kicker = getString(R.string.wrapped_kicker_chapter, ++chapter))
        }
    }

    private data class Trait(val nameRes: Int, val descRes: Int, val score: Float)

    /** Puntúa rasgos 0..1 a partir de las métricas; devuelve null si hay muy pocos datos. */
    private fun buildPersonaPage(m: StatsViewModel.Metrics): WrappedPage? {
        if (m.countEvents < 10) return null
        val w = m.wrapped
        val traits = buildList {
            val newSongs = w?.discoveries?.songs?.size ?: 0
            if (m.distinctSongs > 0) {
                add(Trait(R.string.wrapped_persona_explorer, R.string.wrapped_persona_explorer_desc,
                    (newSongs.toFloat() / m.distinctSongs / 0.6f).coerceIn(0f, 1f)))
            }
            m.topArtists.firstOrNull()?.let { top ->
                add(Trait(R.string.wrapped_persona_loyal, R.string.wrapped_persona_loyal_desc,
                    (top.plays.toFloat() / m.countEvents / 0.35f).coerceIn(0f, 1f)))
            }
            w?.topHour?.let { h ->
                val night = when (h) { in 22..23, in 0..1 -> 0.9f; in 2..4 -> 1f; 21 -> 0.6f; else -> 0f }
                val early = when (h) { in 5..7 -> 1f; 8 -> 0.8f; 9 -> 0.55f; else -> 0f }
                if (night > 0f) add(Trait(R.string.wrapped_persona_night, R.string.wrapped_persona_night_desc, night))
                if (early > 0f) add(Trait(R.string.wrapped_persona_early, R.string.wrapped_persona_early_desc, early))
            }
            val days = w?.minutesByDay?.size ?: m.activeDays
            val longest = w?.streak?.longestDays ?: 0
            if (days > 0) {
                val span = ((w?.minutesByDay?.let { list ->
                    if (list.size < 2) 1L else (list.last().dayStartMs - list.first().dayStartMs) / 86_400_000L + 1
                }) ?: days.toLong()).coerceAtLeast(1L)
                val regularity = (m.activeDays.toFloat() / span).coerceIn(0f, 1f)
                val streakBoost = (longest / 14f).coerceIn(0f, 1f)
                add(Trait(R.string.wrapped_persona_marathon, R.string.wrapped_persona_marathon_desc,
                    (regularity * 0.7f + streakBoost * 0.3f).coerceIn(0f, 1f)))
            }
            add(Trait(R.string.wrapped_persona_picky, R.string.wrapped_persona_picky_desc,
                (m.skipRate / 0.45f).coerceIn(0f, 1f)))
            if (m.topGenres.size >= 3) {
                val total = m.topGenres.sumOf { it.minutes }.coerceAtLeast(1L)
                val topShare = m.topGenres.first().minutes.toFloat() / total
                val spread = (m.topGenres.size.coerceAtMost(8) / 8f) * (1f - topShare)
                add(Trait(R.string.wrapped_persona_eclectic, R.string.wrapped_persona_eclectic_desc,
                    (spread / 0.55f).coerceIn(0f, 1f)))
            }
        }.sortedByDescending { it.score }
        val best = traits.firstOrNull()
        val main = if (best == null || best.score < 0.45f) {
            Trait(R.string.wrapped_persona_balanced, R.string.wrapped_persona_balanced_desc, 0.5f)
        } else best
        return WrappedPage(
            kind = PageKind.PERSONA,
            title = getString(R.string.wrapped_persona_title),
            heroValue = getString(main.nameRes),
            heroSubtitle = getString(main.descRes),
            ambient = WrappedAmbientView.Style.ORBIT,
            rowsHeader = getString(R.string.wrapped_persona_rows_header),
            rows = traits.take(4).map { t ->
                val pct = (t.score * 100).roundToInt()
                RankRow(
                    title = getString(t.nameRes),
                    subtitle = getString(R.string.wrapped_persona_match, pct),
                    value = "",
                    progress = pct
                )
            },
            showRank = false
        )
    }

    private fun badgeFor(deltaPct: Int): String = if (deltaPct >= 0) {
        getString(R.string.wrapped_badge_delta_up, deltaPct)
    } else {
        getString(R.string.wrapped_badge_delta_down, -deltaPct)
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

        override fun onBindViewHolder(holder: PageViewHolder, position: Int, payloads: MutableList<Any>) {
            if (payloads.contains(PAYLOAD_COVERS)) {
                holder.bindCovers(pages[position])
            } else {
                super.onBindViewHolder(holder, position, payloads)
            }
        }

        override fun onViewRecycled(holder: PageViewHolder) {
            holder.binding.heroCover.stopFloating()
            super.onViewRecycled(holder)
        }

        override fun getItemCount(): Int = pages.size

        inner class PageViewHolder(
            val binding: ItemWrappedPageBinding
        ) : RecyclerView.ViewHolder(binding.root) {

            private val rowBindings = mutableListOf<Pair<RankRow, ItemWrappedRowBinding>>()

            fun bind(page: WrappedPage) {
                val p = uiPalette()
                binding.pageKicker.text = page.kicker
                binding.pageKicker.visibility = if (page.kicker.isBlank()) View.GONE else View.VISIBLE
                binding.pageKicker.setTextColor(p.accent)
                binding.pageTitle.text = page.title
                binding.heroIcon.setImageResource(page.kind.iconRes)
                binding.heroIcon.imageTintList = ColorStateList.valueOf(p.onAccent)
                binding.heroIconBadge.background = roundedBg(p.accent, dp(18).toFloat())
                binding.heroSubtitle.text = page.heroSubtitle
                binding.heroSubtitle.visibility = if (page.heroSubtitle.isBlank()) View.GONE else View.VISIBLE
                binding.heroCard.applyHeroSurface(28, strong = page.kind == PageKind.INTRO || page.kind == PageKind.OUTRO)
                binding.heroAmbient.style = page.ambient
                binding.heroAmbient.intensity = if (page.kind == PageKind.INTRO) 0.9f else 0.55f
                bindHeroValue(page)
                bindBadge(page)
                listOf(binding.heatmapContainer, binding.compareContainer, binding.chipsContainer)
                    .forEach { it.applyTileSurface(22) }
                bindStats(page, binding)
                bindHeatmap(page, binding)
                bindCompare(page, binding)
                bindRows(page, binding)
                bindEmotions(page, binding)
                bindOutro(page)
                bindCovers(page)
                animatePage(binding)
            }

            private fun bindHeroValue(page: WrappedPage) {
                val number = page.heroNumber
                if (number != null && number > 0L) {
                    val format = page.heroNumberFormat ?: { n: Long -> minutesValue(n) }
                    binding.heroValue.contentDescription = page.heroValue
                    binding.heroValue.countUp(number, duration = 1100L, delayMs = 180L, format = format)
                } else {
                    binding.heroValue.contentDescription = null
                    binding.heroValue.text = page.heroValue
                }
            }

            private fun bindBadge(page: WrappedPage) {
                val badge = page.badge
                if (badge.isNullOrBlank()) {
                    binding.heroBadge.visibility = View.GONE
                    return
                }
                binding.heroBadge.visibility = View.VISIBLE
                binding.heroBadge.text = badge
                binding.heroBadge.applyStatusChip(if (page.badgeUp) UiTones.OK else UiTones.WARN)
            }

            fun bindCovers(page: WrappedPage) {
                val heroSong = page.heroSongId?.let { songsById[it] }
                if (heroSong != null) {
                    binding.heroCover.visibility = View.VISIBLE
                    loadCover(heroSong, binding.heroCover)
                    binding.heroCover.floatGently(3.5f)
                } else {
                    binding.heroCover.stopFloating()
                    binding.heroCover.visibility = View.GONE
                }
                rowBindings.forEach { (row, rb) ->
                    val song = row.songId?.let { songsById[it] }
                    if (song != null) {
                        rb.rowCover.visibility = View.VISIBLE
                        loadCover(song, rb.rowCover)
                    } else if (row.songId != null && VaultSong.isVaultId(row.songId)) {
                        // Contenido privado: nunca se carga su portada real.
                        rb.rowCover.visibility = View.VISIBLE
                        rb.rowCover.setImageResource(R.drawable.default_audio_art)
                    } else {
                        rb.rowCover.visibility = View.GONE
                    }
                }
            }

            private fun bindOutro(page: WrappedPage) {
                val isOutro = page.kind == PageKind.OUTRO
                binding.outroActions.visibility = if (isOutro) View.VISIBLE else View.GONE
                if (!isOutro) return
                binding.btnReplayAgain.setOnClickListener {
                    it.hapticConfirm()
                    goTo(0)
                }
                binding.btnShareCard.setOnClickListener { sharePage() }
                binding.btnReplayAgain.installPressSpring()
                binding.btnShareCard.installPressSpring()
                val p = uiPalette()
                binding.btnShareCard.backgroundTintList = ColorStateList.valueOf(p.accent)
                binding.btnShareCard.setTextColor(p.onAccent)
                binding.btnShareCard.iconTint = ColorStateList.valueOf(p.onAccent)
            }

            private fun bindRows(page: WrappedPage, binding: ItemWrappedPageBinding) {
                rowBindings.clear()
                binding.rowsHeader.text = page.rowsHeader ?: ""
                binding.rowsHeader.visibility =
                    if (page.rowsHeader.isNullOrBlank() || page.rows.isEmpty()) View.GONE else View.VISIBLE
                binding.rowsContainer.removeAllViews()
                binding.rowsContainer.visibility = if (page.rows.isEmpty()) View.GONE else View.VISIBLE
                if (page.rows.isEmpty()) return
                val p = uiPalette()
                val inflater = LayoutInflater.from(this@WrappedReplayActivity)
                page.rows.forEachIndexed { index, rowData ->
                    val row = ItemWrappedRowBinding.inflate(inflater, binding.rowsContainer, false)
                    row.rowRoot.applyTileSurface(18)
                    row.rank.text = String.format(Locale.getDefault(), "%02d", index + 1)
                    row.rank.visibility = if (page.showRank) View.VISIBLE else View.GONE
                    // El #1 se destaca con el acento; el resto en tono secundario.
                    row.rank.setTextColor(if (index == 0) p.accent else p.textSecondary)
                    row.rowTitle.text = rowData.title
                    row.rowSubtitle.text = rowData.subtitle
                    row.rowSubtitle.visibility = if (rowData.subtitle.isBlank()) View.GONE else View.VISIBLE
                    row.rowValue.text = rowData.value
                    row.rowValue.visibility = if (rowData.value.isBlank()) View.GONE else View.VISIBLE
                    row.root.contentDescription = getString(
                        R.string.wrapped_rank_description,
                        index + 1,
                        rowData.title,
                        rowData.subtitle,
                        rowData.value
                    )
                    if (rowData.progress != null) {
                        row.rowBar.visibility = View.VISIBLE
                        row.rowBar.setIndicatorColor(if (index == 0) p.accent else p.accent.withAlphaF(0.7f))
                        row.rowBar.trackColor = p.textPrimary.withAlphaF(if (p.isDark) 0.10f else 0.07f)
                        if (!page.showRank) {
                            (row.rowBar.layoutParams as? ViewGroup.MarginLayoutParams)?.marginStart = 0
                        }
                        row.rowBar.setProgressCompat(0, false)
                        val target = rowData.progress.coerceIn(0, 100)
                        if (motionEnabled()) {
                            row.rowBar.postDelayed({ row.rowBar.setProgressCompat(target, true) }, 160L + index * 40L)
                        } else {
                            row.rowBar.setProgressCompat(target, false)
                        }
                    } else {
                        row.rowBar.visibility = View.GONE
                    }
                    binding.rowsContainer.addView(row.root)
                    rowBindings += rowData to row
                }
            }

            private fun animatePage(binding: ItemWrappedPageBinding) {
                if (!motionEnabled()) return
                binding.heroCard.fadeSlideIn(0L, 14f, 420L)
                val statViews = (0 until binding.statsGrid.childCount).map {
                    binding.statsGrid.getChildAt(it)
                }
                statViews.forEachIndexed { index, view ->
                    if (view.visibility == View.VISIBLE) view.popIn(90L + index * 50L, 300L)
                }
                listOf(binding.heatmapContainer, binding.compareContainer).forEach {
                    if (it.visibility == View.VISIBLE) it.fadeSlideIn(100L, 12f, 360L)
                }
                if (binding.rowsHeader.visibility == View.VISIBLE) {
                    binding.rowsHeader.fadeSlideIn(100L, 10f, 320L)
                }
                val rowViews = (0 until binding.rowsContainer.childCount).map {
                    binding.rowsContainer.getChildAt(it)
                }
                rowViews.staggerIn(stepMs = 40L, fromDp = 14f, startDelay = 140L)
                if (binding.chipsContainer.visibility == View.VISIBLE) {
                    binding.chipsContainer.fadeSlideIn(180L, 12f, 360L)
                }
                if (binding.outroActions.visibility == View.VISIBLE) {
                    binding.outroActions.popIn(320L, 320L)
                }
            }
        }
    }

    private fun loadCover(song: Song, target: android.widget.ImageView) {
        Glide.with(target)
            .load(RetroGlideExtension.getSongModel(song))
            .songCoverOptions(song)
            .into(target)
    }

    private fun bindStats(page: WrappedPage, binding: ItemWrappedPageBinding) {
        binding.statsGrid.removeAllViews()
        binding.statsGrid.visibility = if (page.stats.isEmpty()) View.GONE else View.VISIBLE
        if (page.stats.isEmpty()) return
        binding.statsGrid.columnCount = if (page.stats.size == 3) 3 else 2
        val inflater = LayoutInflater.from(this)
        page.stats.forEach { tile ->
            val item = ItemWrappedStatBinding.inflate(inflater, binding.statsGrid, false)
            item.statRoot.applyTileSurface(20)
            item.statValue.text = tile.value
            item.statLabel.text = tile.label
            item.statRoot.contentDescription = "${tile.value} ${tile.label}"
            val numeric = tile.value.filter { it.isDigit() }.toLongOrNull()
            if (numeric != null && tile.value.all { it.isDigit() || it == '.' || it == ',' }) {
                item.statValue.countUp(numeric, duration = 800L, delayMs = 220L)
            }
            val params = GridLayout.LayoutParams(
                GridLayout.spec(GridLayout.UNDEFINED),
                GridLayout.spec(GridLayout.UNDEFINED, 1f)
            ).apply {
                width = 0
                setMargins(dp(4), dp(4), dp(4), dp(4))
            }
            binding.statsGrid.addView(item.root, params)
        }
    }

    private fun bindHeatmap(page: WrappedPage, binding: ItemWrappedPageBinding) {
        val data = page.heatmap
        if (data == null) {
            binding.heatmapContainer.visibility = View.GONE
            return
        }
        binding.heatmapContainer.visibility = View.VISIBLE
        val days = resources.getStringArray(R.array.wrapped_heatmap_days_short)
        binding.heatmapView.dayLabels = days
        binding.heatmapView.setData(data.cells, data.maxPlays)
        binding.heatmapDetail.text = getString(R.string.wrapped_heatmap_tap_hint)
        binding.heatmapView.onCellSelected = { dayOfWeek, hour, plays ->
            val hourText = String.format(Locale.getDefault(), "%02d:00", hour)
            val day = dayOfWeekName(dayOfWeek).replaceFirstChar { it.titlecase(Locale.getDefault()) }
            binding.heatmapDetail.text = if (plays > 0) {
                getString(R.string.wrapped_heatmap_detail, day, hourText, playsLabel(plays))
            } else {
                getString(R.string.wrapped_heatmap_detail_none, day, hourText)
            }
        }
        // Leyenda de 5 escalones tonales (planos).
        val p = uiPalette()
        val legend = binding.heatmapLegend
        legend.removeAllViews()
        legend.addView(legendLabel(getString(R.string.wrapped_heatmap_legend_less)))
        for (index in 0..4) {
            val color = if (index == 0) p.textPrimary.withAlphaF(if (p.isDark) 0.06f else 0.05f)
            else p.step(0.25f + 0.1875f * index)
            val swatch = View(this).apply { background = roundedBg(color, dp(3).toFloat()) }
            legend.addView(swatch, LinearLayout.LayoutParams(dp(12), dp(12)).apply {
                marginStart = dp(3)
                marginEnd = dp(3)
            })
        }
        legend.addView(legendLabel(getString(R.string.wrapped_heatmap_legend_more)))
    }

    private fun bindCompare(page: WrappedPage, binding: ItemWrappedPageBinding) {
        val data = page.compare
        if (data == null) {
            binding.compareContainer.visibility = View.GONE
            return
        }
        binding.compareContainer.visibility = View.VISIBLE
        binding.compareView.setData(
            previous = data.previousMinutes,
            current = data.currentMinutes,
            previousLabel = getString(R.string.wrapped_compare_before),
            currentLabel = getString(R.string.wrapped_compare_now),
            previousValue = minutesValue(data.previousMinutes),
            currentValue = minutesValue(data.currentMinutes)
        )
    }

    private fun legendLabel(text: String): android.widget.TextView = android.widget.TextView(this).apply {
        this.text = text
        setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 10f)
        setTextColor(uiPalette().textSecondary)
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            marginStart = dp(4)
            marginEnd = dp(4)
        }
    }

    private fun bindEmotions(page: WrappedPage, binding: ItemWrappedPageBinding) {
        if (page.emotions.isEmpty()) {
            binding.chipsContainer.visibility = View.GONE
            return
        }
        binding.chipsContainer.visibility = View.VISIBLE
        val spectrum = binding.moodSpectrum
        spectrum.setParts(page.emotions.map { it.percent })
        binding.moodLegend.removeAllViews()
        val p = uiPalette()
        page.emotions.forEachIndexed { index, emotion ->
            val swatch = spectrum.colorFor(index, page.emotions.size)
            val chip = Chip(this).apply {
                text = "${emotion.label} · ${percentValue(emotion.percent.roundToInt())}"
                isClickable = false
                isCheckable = false
                isFocusable = false
                chipMinHeight = dp(30).toFloat()
                chipBackgroundColor = ColorStateList.valueOf(swatch.withAlphaF(0.16f))
                chipStrokeWidth = 0f
                setTextColor(p.textPrimary)
                chipIcon = roundedBg(swatch, dp(5).toFloat()).apply { setSize(dp(10), dp(10)) }
                isChipIconVisible = true
                chipIconSize = dp(10).toFloat()
            }
            binding.moodLegend.addView(chip)
        }
    }

    // ---------------------------------------------------------------------------------------
    // Utilidades
    // ---------------------------------------------------------------------------------------

    /**
     * Exporta la página visible completa (pageContent incluye la firma al pie) como PNG.
     * Si la vista no está lista cae a texto plano.
     */
    private fun sharePage() {
        val page = pages.getOrNull(currentPage) ?: return
        setAutoplay(false)
        binding.btnShare.hapticConfirm()
        val holder = binding.pager.findViewHolderForAdapterPosition(currentPage) as? WrappedPagerAdapter.PageViewHolder
        val content = holder?.binding?.pageContent
        if (content != null && content.width > 0 && content.height > 0) {
            Toast.makeText(this, R.string.wrapped_share_preparing, Toast.LENGTH_SHORT).show()
            val shared = runCatching { StatsCardExporter.exportAndShare(this, content) }.isSuccess
            if (shared) return
        }
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, page.title)
            putExtra(Intent.EXTRA_TEXT, pageAsText(page))
        }
        runCatching {
            startActivity(Intent.createChooser(intent, getString(R.string.wrapped_share)))
        }.onFailure {
            Toast.makeText(this, R.string.wrapped_share_error, Toast.LENGTH_SHORT).show()
        }
    }

    private fun pageAsText(page: WrappedPage): String = buildString {
        append(page.title).append('\n')
        append(page.heroValue)
        if (page.heroSubtitle.isNotBlank()) {
            append('\n').append(page.heroSubtitle)
        }
        page.stats.forEach { tile ->
            append('\n').append("· ${tile.value} ${tile.label}")
        }
        page.rows.forEach { row ->
            append('\n').append("· ${row.title}")
            if (row.subtitle.isNotBlank()) append(" — ${row.subtitle}")
            if (row.value.isNotBlank()) append(" (${row.value})")
        }
        page.emotions.forEach { emotion ->
            append('\n').append("· ${emotion.label}: ${percentValue(emotion.percent.roundToInt())}")
        }
        append("\n\n").append(getString(R.string.wrapped_brand))
    }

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
        private const val MENU_PERIOD = 0x5752
        private const val EXTRA_INCLUDE_VAULT = "include_vault"
        private const val STORY_DURATION_MS = 7_000L
        private const val PAYLOAD_COVERS = "covers"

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
