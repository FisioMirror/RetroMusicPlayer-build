/*
 * Copyright (c) 2020 Hemanth Savarla.
 *
 * Licensed under the GNU General Public License v3
 *
 * This is free software: you can redistribute it and/or modify it
 * under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This software is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY;
 * without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.
 * See the GNU General Public License for more details.
 *
 */
package code.name.monkey.retromusic.fragments.stats

import android.content.res.ColorStateList
import android.graphics.Color
import android.os.Bundle
import android.os.SystemClock
import android.view.GestureDetector
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import code.name.monkey.retromusic.R
import code.name.monkey.retromusic.activities.LibraryHealthActivity
import code.name.monkey.retromusic.databinding.FragmentStatsBinding
import code.name.monkey.retromusic.fragments.base.AbsMainActivityFragment
import code.name.monkey.retromusic.repository.SongRepository
import code.name.monkey.retromusic.repository.StatsRepository
import code.name.monkey.retromusic.repository.TopGenreRow
import code.name.monkey.retromusic.service.djia.DayPart
import code.name.monkey.retromusic.service.djia.TasteProfile
import code.name.monkey.retromusic.service.djia.TasteWeight
import code.name.monkey.retromusic.extensions.applyHeroSurface
import code.name.monkey.retromusic.extensions.applyIconBadge
import code.name.monkey.retromusic.extensions.applyInsetPanel
import code.name.monkey.retromusic.extensions.applySectionCard
import code.name.monkey.retromusic.extensions.applyTileSurface
import code.name.monkey.retromusic.extensions.blendToward
import code.name.monkey.retromusic.extensions.dpToPx
import code.name.monkey.retromusic.extensions.fadeSlideIn
import code.name.monkey.retromusic.extensions.installPressSpring
import code.name.monkey.retromusic.extensions.installUi2ItemAnimator
import code.name.monkey.retromusic.extensions.popIn
import code.name.monkey.retromusic.extensions.retintPrimaryToAccent
import code.name.monkey.retromusic.extensions.roundedBg
import code.name.monkey.retromusic.extensions.showToast
import code.name.monkey.retromusic.extensions.uiPalette
import code.name.monkey.retromusic.glide.RetroGlideExtension
import code.name.monkey.retromusic.glide.RetroGlideExtension.songCoverOptions
import code.name.monkey.retromusic.model.Song
import code.name.monkey.retromusic.repository.TopAlbumRow
import code.name.monkey.retromusic.service.vault.isVaultContent
import code.name.monkey.retromusic.util.LibraryHealthPriority
import code.name.monkey.retromusic.util.LibraryHealthReport
import code.name.monkey.retromusic.util.MotionPreferences
import code.name.monkey.retromusic.util.scanLibraryHealth
import com.google.android.material.card.MaterialCardView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.bumptech.glide.Glide
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.android.ext.android.inject
import org.koin.androidx.viewmodel.ext.android.viewModel
import code.name.monkey.retromusic.repository.RemoteStatsRepository
import code.name.monkey.retromusic.service.stats.NameCount
import code.name.monkey.retromusic.service.stats.RemoteStats
import code.name.monkey.retromusic.util.ScrobbleKeyProvider
import code.name.monkey.retromusic.extensions.colorButtons
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.TimeZone

/**
 * Pantalla de estadísticas tipo Wrapped (MVP + D2 géneros + D3 emociones).
 *
 * - pública por defecto (sin canciones del baúl);
 * - privada con el gesto de tres toques o el botón visible de alternativa accesible;
 * - FAB para exportar la tarjeta como imagen PNG;
 * - overflow CSV/JSON (D5);
 * - selector de período (hoy/semana/mes/año) con transiciones entre tarjetas;
 * - D2: top géneros; D3: distribución de emociones (determinista, local).
 *
 * Las transiciones entre tarjetas usan [ViewPropertyAnimator] y se desactivan cuando el
 * sistema tiene "reducir movimiento" activado.
 */
class StatsFragment : AbsMainActivityFragment(R.layout.fragment_stats) {

    private var _binding: FragmentStatsBinding? = null
    private val binding get() = _binding!!

    private val statsViewModel: StatsViewModel by viewModel()
    private val statsRepository by inject<StatsRepository>()
    private val songRepository by inject<SongRepository>()
    private val remoteStatsRepository by inject<RemoteStatsRepository>()
    private val scrobbleKeys by inject<ScrobbleKeyProvider>()

    private val songsAdapter = SimpleTextAdapter()
    private val artistsAdapter = SimpleTextAdapter()
    private val albumsAdapter = AlbumAdapter()
    private val genresAdapter = GenreAdapter()
    private val emotionsAdapter = EmotionAdapter()

    /** Vista raíz del card de emociones (inflado vía <include> en el layout). */
    private val emotionsCard: View
        get() = binding.includeEmotions.root

    private val rvEmotions: RecyclerView
        get() = emotionsCard.findViewById(R.id.rv_emotions)
    private val tvEmotionsEmpty: TextView
        get() = emotionsCard.findViewById(R.id.tv_emotions_empty)

    /** Detector de gesto: 3 taps en <1200 ms → modo privado. */
    private lateinit var gestureDetector: GestureDetector
    private var lastTapTime = 0L
    private var tapCount = 0

    /** Rango previamente mostrado, para saber cuándo animar la transición entre tarjetas. */
    private var lastFromMs = 0L
    private var lastToMs = 0L

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentStatsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        mainActivity.setSupportActionBar(binding.toolbar)
        binding.collapsingToolbar.title = getString(R.string.stats_title)

        binding.rvTopSongs.layoutManager = LinearLayoutManager(requireContext())
        binding.rvTopSongs.adapter = songsAdapter
        binding.rvTopArtists.layoutManager = LinearLayoutManager(requireContext())
        binding.rvTopArtists.adapter = artistsAdapter
        binding.rvTopAlbums.layoutManager = LinearLayoutManager(requireContext())
        binding.rvTopAlbums.adapter = albumsAdapter
        loadAlbumCovers()

        binding.rvTopGenres.layoutManager = LinearLayoutManager(requireContext())
        binding.rvTopGenres.adapter = genresAdapter

        rvEmotions.layoutManager = LinearLayoutManager(requireContext())
        rvEmotions.adapter = emotionsAdapter

        binding.viewPrivateIndicator.visibility = View.GONE
        setupUiPolish()

        // Zona designada para los 3 toques: overlay transparente esquina superior derecha.
        gestureDetector = GestureDetector(
            requireContext(),
            object : GestureDetector.SimpleOnGestureListener() {
                override fun onSingleTapUp(e: MotionEvent): Boolean {
                    handleTap()
                    return true
                }
            }
        )
        // Triple toque (ráfaga <1200 ms) → modo privado de stats (J5).
        // Long press en la misma zona designada → abrir el baúl privado (F1/F4, oculto de menús).
        binding.viewGestureZone.setOnTouchListener { _, event ->
            gestureDetector.onTouchEvent(event)
            false // dejamos que la View procese también el long-press
        }
        binding.viewGestureZone.setOnLongClickListener {
            mainActivity.requestOpenVault()
            true
        }

        // FAB: exportar y compartir la tarjeta como imagen.
        binding.fabShare.setOnClickListener {
            StatsCardExporter.exportAndShare(requireActivity(), binding.root)
        }
        binding.btnPrivateMode.setOnClickListener {
            statsViewModel.togglePrivateMode()
        }
        binding.btnOpenVault.setOnClickListener {
            mainActivity.requestOpenVault()
        }
        binding.btnWrappedReplay.setOnClickListener {
            val period = when (binding.groupPeriod.checkedButtonId) {
                R.id.btn_period_day -> StatsViewModel.Period.DAY
                R.id.btn_period_week -> StatsViewModel.Period.WEEK
                R.id.btn_period_month -> StatsViewModel.Period.MONTH
                else -> StatsViewModel.Period.YEAR
            }
            startActivity(
                WrappedReplayActivity.newIntent(
                    requireContext(),
                    statsViewModel.fromMs.value ?: 0L,
                    statsViewModel.toMs.value ?: System.currentTimeMillis(),
                    period,
                    statsViewModel.includeVault.value ?: false
                )
            )
        }

        statsViewModel.metrics.observe(viewLifecycleOwner) { metrics ->
            if (metrics == null) return@observe

            val rangeChanged = metrics != null &&
                (lastFromMs != statsViewModel.fromMs.value ?: -1 ||
                 lastToMs != statsViewModel.toMs.value ?: -1)

            binding.tvTotalMinutes.text =
                getString(R.string.stats_minutes, metrics.totalMinutes)
            binding.tvSongs.text =
                getString(R.string.stats_songs_count, metrics.distinctSongs)
            binding.tvArtists.text =
                getString(R.string.stats_artists_count, metrics.distinctArtists)
            binding.tvDays.text =
                getString(R.string.stats_days_count, metrics.activeDays)
            binding.tvSkipRate.text =
                getString(R.string.stats_skip_rate, (metrics.skipRate * 100).toInt())

            val previous = metrics.previousPeriod
            binding.tvPeriodComparison.visibility = if (previous == null) View.GONE else View.VISIBLE
            if (previous != null) {
                binding.tvPeriodComparison.text = getString(
                    R.string.stats_period_comparison,
                    previous.countEvents,
                    previous.totalMinutes,
                    previous.distinctSongs,
                    metrics.countEvents,
                    metrics.totalMinutes,
                    metrics.distinctSongs
                )
            }

            songsAdapter.submit(
                metrics.topSongs.map { song ->
                    val mood = if (song.mood.isBlank() || song.moodConfidence <= 0f) {
                        ""
                    } else {
                        " · ${song.mood} ${(song.moodConfidence * 100).toInt()}%"
                    }
                    "${song.title} — ${song.artist} (${song.plays}x)$mood"
                }
            )
            artistsAdapter.submit(
                metrics.topArtists.map { "${it.artist} (${it.plays}x)" }
            )
            albumsAdapter.submit(metrics.topAlbums)

            // D2: top géneros.
            genresAdapter.submit(metrics.topGenres)

            // D3: distribución de emociones.
            emotionsAdapter.submit(metrics.emotionDistribution)
            tvEmotionsEmpty.visibility =
                if (metrics.emotionDistribution.isEmpty()) View.VISIBLE else View.GONE

            lastFromMs = statsViewModel.fromMs.value ?: 0L
            lastToMs = statsViewModel.toMs.value ?: 0L

            // Transición entre tarjetas al cambiar el rango/modo.
            if (rangeChanged) animateContentChange()
        }

        statsViewModel.includeVault.observe(viewLifecycleOwner) { isPrivate ->
            binding.viewPrivateIndicator.visibility =
                if (isPrivate == true) View.VISIBLE else View.GONE
            binding.btnPrivateMode.setText(
                if (isPrivate == true) R.string.stats_show_public else R.string.stats_show_private
            )
            // Cambiar de modo público↔privado también implica transición de tarjetas.
            animateContentChange()
        }

        // D2: selector de período. Se marca «Año» primero (que es el rango por defecto)
        // y recién después se engancha el listener, para no disparar un setRange doble.
        binding.groupPeriod.check(R.id.btn_period_year)
        binding.groupPeriod.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (!isChecked) return@addOnButtonCheckedListener
            val period = when (checkedId) {
                R.id.btn_period_day -> StatsViewModel.Period.DAY
                R.id.btn_period_week -> StatsViewModel.Period.WEEK
                R.id.btn_period_month -> StatsViewModel.Period.MONTH
                else -> StatsViewModel.Period.YEAR
            }
            val (from, to) = StatsViewModel.rangeFor(period)
            statsViewModel.setRange(from, to, period)
        }

        // Rango predeterminado: último año.
        val (from, to) = StatsViewModel.defaultRange()
        statsViewModel.setRange(from, to, StatsViewModel.Period.YEAR)

        // Panel de salud: análisis explícito, nunca automático al abrir.
        binding.btnAnalyzeHealth.setOnClickListener { runHealthScan() }

        // Perfil de gustos (DJ-D1): análisis manual, nunca automático; excluye el baúl.
        binding.btnTasteProfile.setOnClickListener { runTasteProfile() }

        // D6: historial remoto de ListenBrainz (opt-in, nunca fetch automático al abrir).
        setupRemoteStats()
    }

    /**
     * Pase UI/UX 6: superficies planas con el acento de Retro (sin degradados ni emojis),
     * jerarquía tipográfica del tema, íconos en lugar del reloj textual y entrada escalonada.
     * Todo el movimiento pasa por los helpers que respetan "reducir movimiento".
     */
    private fun setupUiPolish() {
        val p = requireContext().uiPalette()
        binding.root.retintPrimaryToAccent()

        // Barra superior con tinte plano del acento (sin scrim de color fijo).
        binding.appBar.setBackgroundColor(p.tint)
        binding.collapsingToolbar.setBackgroundColor(p.tint)
        binding.collapsingToolbar.setContentScrimColor(p.tintStrong)
        binding.collapsingToolbar.setStatusBarScrimColor(p.tint)
        binding.collapsingToolbar.setExpandedTitleColor(p.textPrimary)
        binding.collapsingToolbar.setCollapsedTitleTextColor(p.textPrimary)
        binding.ivHero.setColorFilter(p.accent)
        binding.ivHero.alpha = if (p.isDark) 0.14f else 0.08f

        binding.cardMinutes.applyHeroSurface(22)
        binding.ivMinutesIcon.applyIconBadge(0.18f, 14, filled = true)
        binding.cardSongs.applyTileSurface(18)
        binding.cardArtists.applyTileSurface(18)
        binding.cardDays.applyTileSurface(18)
        binding.cardSkip.applyTileSurface(18)
        binding.cardHealth.applySectionCard(20, 0.04f)
        binding.cardTaste.applySectionCard(20, 0.04f)
        binding.cardRemoteStats.applySectionCard(20, 0.04f)
        (emotionsCard as? MaterialCardView)?.applySectionCard(20, 0.04f)
        binding.tvPeriodComparison.applyInsetPanel(14)

        binding.fabShare.backgroundTintList = ColorStateList.valueOf(p.accent)
        binding.fabShare.imageTintList = ColorStateList.valueOf(p.onAccent)

        binding.rvTopSongs.installUi2ItemAnimator()
        binding.rvTopArtists.installUi2ItemAnimator()
        binding.rvTopAlbums.installUi2ItemAnimator()
        binding.rvTopGenres.installUi2ItemAnimator()
        rvEmotions.installUi2ItemAnimator()

        listOf(
            binding.btnPeriodDay,
            binding.btnPeriodWeek,
            binding.btnPeriodMonth,
            binding.btnPeriodYear,
            binding.btnWrappedReplay,
            binding.btnPrivateMode,
            binding.btnOpenVault,
            binding.btnAnalyzeHealth,
            binding.btnHealthDetails,
            binding.btnTasteProfile,
            binding.btnRemoteSync,
            binding.fabShare
        ).forEach { it.installPressSpring() }

        listOf(
            binding.groupPeriod,
            binding.btnWrappedReplay,
            binding.btnPrivateMode,
            binding.btnOpenVault,
            binding.cardMinutes,
            binding.tvSectionTopSongs,
            binding.rvTopSongs,
            binding.tvSectionTopArtists,
            binding.rvTopArtists,
            binding.tvSectionTopAlbums,
            binding.rvTopAlbums,
            binding.cardSkip,
            binding.cardHealth,
            binding.cardTaste,
            binding.tvSectionTopGenres,
            binding.rvTopGenres,
            emotionsCard
        ).forEachIndexed { index, view ->
            view.fadeSlideIn(40L + index * 28L, 12f)
        }
        binding.ivMinutesIcon.popIn(160L)
    }

    /**
     * Transición entre tarjetas al cambiar el rango de período o el modo público/privado.
     *
     * Usa [ViewPropertyAnimator] (alpha + escala suave). Si el sistema tiene "reducir
     * movimiento" activado, la duración es 0 (sin animación), respetando la preferencia
     * de accesibilidad del usuario. No hay librerías nuevas.
     */
    private fun animateContentChange() {
        val reduceMotion = MotionPreferences.shouldReduceMotion(requireContext())
        val duration = if (reduceMotion) 0 else 300L
        val target = binding.root
        target.animate().cancel()
        if (duration == 0L) {
            // Sin animación: aplicar estado final inmediatamente (reducir movimiento).
            target.alpha = 1f
            return
        }
        target.alpha = 0f
        target.animate().alpha(1f).setDuration(duration).start()
    }

    /**
     * Gesto de tres toques: activa/desactiva el modo privado.
     *
     * La zona ya está garantizada por [binding.viewGestureZone]; aquí solo se cuenta
     * la ráfaga dentro de una ventana de 1200 ms. El botón visible ofrece la misma acción
     * de forma accesible y el indicador sutil muestra el estado activo.
     */
    private fun handleTap() {
        val now = SystemClock.uptimeMillis()
        tapCount = if (lastTapTime == 0L || now - lastTapTime > 1200) 1 else tapCount + 1
        lastTapTime = now

        if (tapCount >= 3) {
            tapCount = 0
            lastTapTime = 0L
            statsViewModel.togglePrivateMode()
        }
    }

    // MenuProvider heredado de AbsMainActivityFragment: el PNG lo cubre el FAB y
    // acá van las dos salidas de datos (D5).
    override fun onCreateMenu(menu: android.view.Menu, menuInflater: android.view.MenuInflater) {
        menuInflater.inflate(R.menu.menu_stats, menu)
    }

    override fun onMenuItemSelected(menuItem: android.view.MenuItem): Boolean =
        when (menuItem.itemId) {
            R.id.action_export_csv -> {
                exportData(asJson = false)
                true
            }
            R.id.action_export_json -> {
                exportData(asJson = true)
                true
            }
            else -> false
        }

    /**
     * Arma y comparte el archivo. Usa el MISMO rango y el MISMO modo público/privado
     * que la pantalla muestra, para que lo exportado coincida con lo que se ve.
     */
    private fun exportData(asJson: Boolean) {
        val from = statsViewModel.fromMs.value ?: 0L
        val to = statsViewModel.toMs.value ?: System.currentTimeMillis()
        val includeVault = statsViewModel.includeVault.value ?: false
        val activity = requireActivity()
        lifecycleScope.launch {
            val events = statsRepository.getEvents(from, to, includeVault)
            if (events.isEmpty()) {
                showToast(R.string.stats_export_empty, Toast.LENGTH_LONG)
                return@launch
            }
            if (asJson) {
                StatsDataExporter.exportJson(
                    activity,
                    events,
                    statsViewModel.metrics.value,
                    from,
                    to,
                    includeVault
                )
            } else {
                StatsDataExporter.exportCsv(activity, events, from, to, includeVault)
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    private fun loadAlbumCovers() {
        val appContext = requireContext().applicationContext
        viewLifecycleOwner.lifecycleScope.launch {
            val songs = withContext(Dispatchers.IO) {
                songRepository.songs().filterNot { it.isVaultContent(appContext) }
            }
            val byAlbum = songs
                .filter { it.albumName.isNotBlank() }
                .groupBy { it.albumName }
                .mapValues { it.value.first() }
            albumsAdapter.setSongs(byAlbum)
        }
    }

    /**
     * Ejecuta el análisis de salud de la biblioteca a petición explícita del usuario.
     *
     * Se corre en [Dispatchers.IO] y nunca se dispara automáticamente al abrir la pantalla.
     * Mientras corre, el botón queda deshabilitado y se muestra "Analizando…".
     */
    private fun runHealthScan() {
        binding.btnAnalyzeHealth.isEnabled = false
        binding.btnHealthDetails.visibility = View.GONE
        binding.tvHealthStatus.text = getString(R.string.stats_health_analyzing)
        binding.tvHealthResult.text = ""

        val appContext = requireContext().applicationContext
        // viewLifecycleOwner: si el usuario sale de la pantalla, la corrutina se cancela
        // y no se toca un binding ya destruido.
        viewLifecycleOwner.lifecycleScope.launch {
            val report = withContext(Dispatchers.IO) {
                val songs = songRepository.songs()
                scanLibraryHealth(appContext, songs) { done, total ->
                    // El callback llega desde IO: el binding solo se toca en el hilo principal
                    // y únicamente si la vista sigue viva (al salir se cancela el escaneo).
                    activity?.runOnUiThread {
                        _binding?.tvHealthStatus?.text =
                            appContext.getString(R.string.stats_health_progress, done, total)
                    }
                }
            }
            binding.tvHealthStatus.text = getString(R.string.stats_health_ready)
            binding.tvHealthResult.text = getString(
                R.string.stats_health_result,
                report.totalSongs,
                report.missingYear,
                report.duplicateCount,
                report.missingMetadata,
                report.missingGenre,
                report.missingBpm,
                report.missingLyrics,
                report.missingCover,
                report.unreadable,
                report.dirtyTitleCount,
                report.cleanDuplicateCount,
                report.versionCount
            )
            val priority = LibraryHealthPriority.priorities(report)
            val topPriority = priority.items.firstOrNull()?.let { priorityItemLabel(it.id) }
                ?: getString(R.string.stats_priority_none)
            binding.tvHealthResult.append(
                "\n" + getString(
                    R.string.stats_priority_summary,
                    priority.scorePercent,
                    topPriority
                )
            )
            val hasSamples = report.dirtyTitleSamples.isNotEmpty() ||
                report.versionSamples.isNotEmpty() ||
                report.duplicateSamples.isNotEmpty()
            binding.btnHealthDetails.visibility =
                if (hasSamples || priority.items.isNotEmpty()) View.VISIBLE else View.GONE
            binding.btnHealthDetails.setOnClickListener { showHealthSamples(report) }
            binding.btnAnalyzeHealth.isEnabled = true
        }
    }

    /** Muestra hasta 10 ejemplos por categoría del último análisis de salud. */
    private fun showHealthSamples(report: LibraryHealthReport) {
        val sections = ArrayList<String>()
        val priority = LibraryHealthPriority.priorities(report)
        if (priority.items.isNotEmpty()) {
            sections += getString(R.string.stats_priority_section) + "\n" +
                priority.items.joinToString("\n") { item ->
                    getString(R.string.stats_priority_item, priorityItemLabel(item.id), item.count)
                }
        }
        if (report.dirtyTitleSamples.isNotEmpty()) {
            sections += getString(R.string.stats_health_samples_dirty) + "\n" +
                report.dirtyTitleSamples.joinToString("\n") { "• $it" }
        }
        if (report.versionSamples.isNotEmpty()) {
            sections += getString(R.string.stats_health_samples_version) + "\n" +
                report.versionSamples.joinToString("\n") { "• $it" }
        }
        if (report.duplicateSamples.isNotEmpty()) {
            sections += getString(R.string.stats_health_samples_duplicate) + "\n" +
                report.duplicateSamples.joinToString("\n") { "• $it" }
        }
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.stats_priority_details_title)
            .setMessage(sections.joinToString("\n\n"))
            .setNeutralButton(R.string.ui7_health_open_radar) { _, _ ->
                startActivity(LibraryHealthActivity.intent(requireContext()))
            }
            .setPositiveButton(android.R.string.ok, null)
            .show()
    }

    /** Etiqueta visible de cada categoría del índice de salud priorizado (DJ-D2). */
    private fun priorityItemLabel(id: String): String = when (id) {
        LibraryHealthPriority.ID_UNREADABLE -> getString(R.string.stats_priority_unreadable)
        LibraryHealthPriority.ID_MISSING_METADATA ->
            getString(R.string.stats_priority_missing_metadata)
        LibraryHealthPriority.ID_DUPLICATE -> getString(R.string.stats_priority_duplicate)
        LibraryHealthPriority.ID_CLEAN_DUPLICATE ->
            getString(R.string.stats_priority_clean_duplicate)
        LibraryHealthPriority.ID_MISSING_COVER -> getString(R.string.stats_priority_missing_cover)
        LibraryHealthPriority.ID_MISSING_LYRICS -> getString(R.string.stats_priority_missing_lyrics)
        LibraryHealthPriority.ID_MISSING_GENRE -> getString(R.string.stats_priority_missing_genre)
        LibraryHealthPriority.ID_MISSING_BPM -> getString(R.string.stats_priority_missing_bpm)
        LibraryHealthPriority.ID_DIRTY_TITLE -> getString(R.string.stats_priority_dirty_title)
        LibraryHealthPriority.ID_MISSING_YEAR -> getString(R.string.stats_priority_missing_year)
        LibraryHealthPriority.ID_VERSION -> getString(R.string.stats_priority_version)
        else -> id
    }

    /** Ventana del perfil de gustos: últimos 90 días. */
    private val tasteProfileWindowMs = 90L * 24L * 60L * 60L * 1000L

    /**
     * DJ-D1 — Perfil de gustos local (contadores simples).
     *
     * Lee los últimos 90 días de `play_events` en modo público (Regla 8: nunca el baúl),
     * calcula [TasteProfile] en [Dispatchers.IO] y muestra el resultado en un diálogo.
     * Se ejecuta a pedido del usuario, nunca al abrir la pantalla.
     */
    private fun runTasteProfile() {
        val now = System.currentTimeMillis()
        val from = now - tasteProfileWindowMs
        binding.btnTasteProfile.isEnabled = false
        viewLifecycleOwner.lifecycleScope.launch {
            val profile = withContext(Dispatchers.IO) {
                val events = statsRepository.getEvents(from, now, includeVault = false)
                TasteProfile.fromEvents(events, nowMs = now)
            }
            binding.btnTasteProfile.isEnabled = true
            showTasteProfile(profile)
        }
    }

    /** Diálogo con el resumen del perfil de gustos. */
    private fun showTasteProfile(profile: TasteProfile) {
        if (profile.totalEvents == 0) {
            MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.stats_taste_title)
                .setMessage(R.string.stats_taste_empty)
                .setPositiveButton(android.R.string.ok, null)
                .show()
            return
        }
        val sections = ArrayList<String>()
        sections += getString(R.string.stats_taste_window)
        sections += getString(
            R.string.stats_taste_events,
            profile.totalEvents,
            profile.completedEvents,
            profile.quickSkippedEvents
        )
        sections += getString(R.string.stats_taste_top_artists) + "\n" +
            formatTasteWeights(profile.topArtists)
        sections += getString(R.string.stats_taste_top_genres) + "\n" +
            formatTasteWeights(profile.topGenres)
        profile.mainDayPart?.let { part ->
            sections += getString(R.string.stats_taste_daypart, dayPartLabel(part))
        }
        sections += getString(
            R.string.stats_taste_streaks,
            profile.currentStreakDays,
            profile.longestStreakDays,
            profile.activeDays
        )
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.stats_taste_title)
            .setMessage(sections.joinToString("\n\n"))
            .setPositiveButton(android.R.string.ok, null)
            .show()
    }

    private fun formatTasteWeights(weights: List<TasteWeight>): String =
        if (weights.isEmpty()) {
            getString(R.string.stats_taste_none)
        } else {
            weights.joinToString("\n") {
                val value = String.format(Locale.ROOT, "%.1f", it.weight)
                "• ${it.name} ($value)"
            }
        }

    private fun dayPartLabel(part: DayPart): String = when (part) {
        DayPart.MADRUGADA -> getString(R.string.stats_taste_daypart_madrugada)
        DayPart.MANANA -> getString(R.string.stats_taste_daypart_manana)
        DayPart.TARDE -> getString(R.string.stats_taste_daypart_tarde)
        DayPart.NOCHE -> getString(R.string.stats_taste_daypart_noche)
    }

    // ════════════════════════════════════════════════════════════════════════════════
    // ═════════════════════════════════════════════════════════════════════════════════
    // D6 — Historial remoto de ListenBrainz (opt-in, nunca fetch automático al abrir).
    // ═════════════════════════════════════════════════════════════════════════════════

    /** Configura la sección de historial remoto según si hay ListenBrainz + usuario. */
    private fun setupRemoteStats() {
        val show = scrobbleKeys.hasListenBrainz() && scrobbleKeys.hasListenBrainzUsername()
        binding.cardRemoteStats.visibility = if (show) View.VISIBLE else View.GONE
        if (!show) return
        binding.tvRemoteLastSync.text = getString(
            R.string.stats_remote_last_sync,
            formatSyncTime(remoteStatsRepository.lastSyncEpochSec())
        )
        binding.btnRemoteSync.setOnClickListener { runRemoteSync() }
    }

    /** Sincronización manual (opt-in) del historial de ListenBrainz. */
    private fun runRemoteSync() {
        if (!scrobbleKeys.hasListenBrainzUsername()) {
            showToast(R.string.stats_remote_no_user)
            return
        }
        binding.btnRemoteSync.isEnabled = false
        binding.tvRemoteLastSync.text = getString(R.string.stats_remote_syncing)
        viewLifecycleOwner.lifecycleScope.launch {
            val stats = withContext(Dispatchers.IO) { remoteStatsRepository.sync() }
            binding.btnRemoteSync.isEnabled = true
            if (stats == null) {
                showToast(R.string.stats_remote_error)
                return@launch
            }
            showToast(R.string.stats_remote_sync_done)
            binding.tvRemoteLastSync.text = getString(
                R.string.stats_remote_last_sync,
                formatSyncTime(remoteStatsRepository.lastSyncEpochSec())
            )
            showRemoteStatsDialog(stats)
        }
    }

    /** Diálogo con los agregados del historial remoto (total, período, top 5, días). */
    private fun showRemoteStatsDialog(stats: RemoteStats) {
        val sb = StringBuilder()
        sb.append(getString(R.string.stats_remote_total, stats.totalListens)).append("\n\n")
        sb.append(periodText(stats)).append("\n\n")
        sb.append(getString(R.string.stats_remote_days, stats.dailyCounts.size)).append("\n\n")
        sb.append(getString(R.string.stats_remote_top_artists)).append("\n")
        sb.append(topLines(stats.topArtists)).append("\n\n")
        sb.append(getString(R.string.stats_remote_top_tracks)).append("\n")
        sb.append(topLines(stats.topTracks)).append("\n\n")
        sb.append(getString(R.string.stats_remote_top_albums)).append("\n")
        sb.append(topLines(stats.topAlbums))
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.stats_remote_title)
            .setMessage(sb.toString())
            .setPositiveButton(android.R.string.ok, null)
            .show()
            .colorButtons()
    }

    private fun periodText(stats: RemoteStats): String =
        if (stats.periodFromEpochSec == null || stats.periodToEpochSec == null) {
            getString(R.string.stats_remote_period_unknown)
        } else {
            getString(
                R.string.stats_remote_period,
                formatDate(stats.periodFromEpochSec!!),
                formatDate(stats.periodToEpochSec!!)
            )
        }

    private fun topLines(top: List<NameCount>): String =
        if (top.isEmpty()) getString(R.string.stats_remote_empty)
        else top.take(5).joinToString("\n") { "• ${it.name} (${it.count}x)" }

    private fun formatDate(epochSec: Long): String {
        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC"), Locale.getDefault())
        cal.timeInMillis = epochSec * 1000
        return SimpleDateFormat("dd/MM/yyyy", Locale.getDefault()).apply {
            timeZone = cal.timeZone
        }.format(cal.time)
    }

    private fun formatSyncTime(epochSec: Long): String =
        if (epochSec <= 0) getString(R.string.stats_remote_empty) else formatDate(epochSec)

    // Adapters internos (una fila por ítem, colores del tema, sin hardcodear).
    // ════════════════════════════════════════════════════════════════════════════════

    private class AlbumAdapter : RecyclerView.Adapter<AlbumAdapter.RowHolder>() {
        private val items = mutableListOf<TopAlbumRow>()
        private var songsByAlbum: Map<String, Song> = emptyMap()

        fun submit(newItems: List<TopAlbumRow>) {
            items.clear()
            items.addAll(newItems)
            notifyDataSetChanged()
        }

        fun setSongs(newSongs: Map<String, Song>) {
            songsByAlbum = newSongs
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RowHolder {
            val context = parent.context
            val view = LayoutInflater.from(context)
                .inflate(R.layout.item_stat_album, parent, false)
            (view as MaterialCardView).applyTileSurface(16)
            val holder = RowHolder(view)
            holder.cover.background = context.roundedBg(
                Color.TRANSPARENT,
                context.dpToPx(12).toFloat()
            )
            holder.cover.clipToOutline = true
            holder.plays.setTextColor(context.uiPalette().accentText)
            return holder
        }

        override fun onBindViewHolder(holder: RowHolder, position: Int) {
            val row = items[position]
            val context = holder.itemView.context
            holder.title.text = row.album
            holder.artist.text = row.artist
            holder.plays.text = context.getString(R.string.stats_album_plays, row.plays, row.minutes)
            val song = songsByAlbum[row.album]
            if (song == null) {
                Glide.with(context)
                    .load(R.drawable.default_album_art)
                    .into(holder.cover)
            } else {
                Glide.with(context)
                    .load(RetroGlideExtension.getSongModel(song))
                    .songCoverOptions(song)
                    .into(holder.cover)
            }
        }

        override fun getItemCount(): Int = items.size

        class RowHolder(view: View) : RecyclerView.ViewHolder(view) {
            val cover: ImageView = view.findViewById(R.id.iv_album_cover)
            val title: TextView = view.findViewById(R.id.tv_album_title)
            val artist: TextView = view.findViewById(R.id.tv_album_artist)
            val plays: TextView = view.findViewById(R.id.tv_album_plays)
        }
    }

    /** Adapter mínimo de una columna de texto para las listas "Top". */
    private class SimpleTextAdapter : RecyclerView.Adapter<SimpleTextAdapter.RowHolder>() {

        private val items = mutableListOf<String>()

        fun submit(newItems: List<String>) {
            items.clear()
            items.addAll(newItems)
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RowHolder {
            val context = parent.context
            val view = LayoutInflater.from(context)
                .inflate(R.layout.item_stat_text, parent, false)
            val holder = RowHolder(view)
            val p = context.uiPalette()
            holder.rank.background = context.roundedBg(
                p.tintStrong,
                context.dpToPx(14).toFloat()
            )
            holder.rank.setTextColor(p.accentText)
            return holder
        }

        override fun onBindViewHolder(holder: RowHolder, position: Int) {
            holder.rank.text = (position + 1).toString()
            holder.text.text = items[position]
        }

        override fun getItemCount(): Int = items.size

        class RowHolder(view: View) : RecyclerView.ViewHolder(view) {
            val rank: TextView = view.findViewById(R.id.tv_stat_rank)
            val text: TextView = view.findViewById(R.id.tv_stat_text)
        }
    }

    /** D2: adapter de top géneros (usa item_stat_genre.xml, colores del tema). */
    private class GenreAdapter : RecyclerView.Adapter<GenreAdapter.RowHolder>() {

        private val items = mutableListOf<TopGenreRow>()

        fun submit(newItems: List<TopGenreRow>) {
            items.clear()
            items.addAll(newItems)
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RowHolder {
            val context = parent.context
            val view = LayoutInflater.from(context)
                .inflate(R.layout.item_stat_genre, parent, false)
            (view as MaterialCardView).applyTileSurface(16)
            val holder = RowHolder(view)
            val p = context.uiPalette()
            holder.rank.background = context.roundedBg(
                p.tintStrong,
                context.dpToPx(14).toFloat()
            )
            holder.rank.setTextColor(p.accentText)
            return holder
        }

        override fun onBindViewHolder(holder: RowHolder, position: Int) {
            val g = items[position]
            holder.rank.text = (position + 1).toString()
            holder.tvGenre.text = g.genre.capitalize()
            holder.tvPlays.text = "${g.plays} reproducciones · ${g.minutes} min"
        }

        override fun getItemCount(): Int = items.size

        class RowHolder(view: View) : RecyclerView.ViewHolder(view) {
            val rank: TextView = view.findViewById(R.id.tv_genre_rank)
            val tvGenre: TextView = view.findViewById(R.id.tv_genre)
            val tvPlays: TextView = view.findViewById(R.id.tv_genre_plays)
        }
    }

    /** D3: adapter de emociones con barra de progreso (usa item_stat_emotion.xml). */
    private class EmotionAdapter : RecyclerView.Adapter<EmotionAdapter.RowHolder>() {

        private val items = mutableListOf<Map.Entry<String, Float>>()

        fun submit(newDistribution: Map<String, Float>) {
            items.clear()
            items.addAll(newDistribution.entries.sortedByDescending { it.value })
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RowHolder {
            val context = parent.context
            val view = LayoutInflater.from(context)
                .inflate(R.layout.item_stat_emotion, parent, false)
            val holder = RowHolder(view)
            val p = context.uiPalette()
            holder.progress.progressTintList = ColorStateList.valueOf(p.accent)
            holder.progress.progressBackgroundTintList = ColorStateList.valueOf(
                p.surface.blendToward(p.textPrimary, if (p.isDark) 0.12f else 0.08f)
            )
            return holder
        }

        override fun onBindViewHolder(holder: RowHolder, position: Int) {
            val (key, pct) = items[position]
            holder.tvName.text = emotionLabel(key)
            holder.tvPct.text = "${pct.toInt()}%"
            holder.progress.max = 100
            holder.progress.progress = pct.coerceIn(0f, 100f).toInt()
            // colorPrimary y colorSurface ya vienen del tema en el layout (progressTint).
        }

        override fun getItemCount(): Int = items.size

        /** Convierte la clave de mood (ej. "energetic") en un label legible para el usuario. */
        private fun emotionLabel(key: String): String = when (key.lowercase()) {
            "happy" -> "Feliz"
            "sad" -> "Triste"
            "calm" -> "Tranquila"
            "energetic" -> "Enérgica"
            "aggressive" -> "Intensa"
            "romantic" -> "Romántica"
            else -> key.capitalize()
        }

        class RowHolder(view: View) : RecyclerView.ViewHolder(view) {
            val tvName: TextView = view.findViewById(R.id.tv_emotion_name)
            val tvPct: TextView = view.findViewById(R.id.tv_emotion_pct)
            val progress: ProgressBar = view.findViewById(R.id.pb_emotion)
        }
    }

    /** Primera letra mayúscula, resto igual. */
    private fun String.capitalize(): String =
        if (isEmpty()) this else this[0].uppercase() + substring(1)
}
