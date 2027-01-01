/*
 * Copyright (c) 2027 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.playerlook

import android.Manifest
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.isVisible
import code.name.monkey.appthemehelper.util.ToolbarContentTintHelper
import code.name.monkey.retromusic.R
import code.name.monkey.retromusic.activities.base.AbsThemeActivity
import code.name.monkey.retromusic.databinding.ActivityPlayerLookStudioBinding
import code.name.monkey.retromusic.extensions.applyFlatSurface
import code.name.monkey.retromusic.extensions.applyHeroSurface
import code.name.monkey.retromusic.extensions.applyInsetPanel
import code.name.monkey.retromusic.extensions.blendToward
import code.name.monkey.retromusic.extensions.crossfadeText
import code.name.monkey.retromusic.extensions.dpToPx
import code.name.monkey.retromusic.extensions.fadeSlideIn
import code.name.monkey.retromusic.extensions.hapticTick
import code.name.monkey.retromusic.extensions.installPressSpring
import code.name.monkey.retromusic.extensions.pulseOnce
import code.name.monkey.retromusic.extensions.uiPalette
import code.name.monkey.retromusic.extensions.withAlphaF
import code.name.monkey.retromusic.fragments.NowPlayingScreen
import code.name.monkey.retromusic.playerlook.visualizer.PlayerVisualizerEngine
import code.name.monkey.retromusic.playerlook.visualizer.PlayerVisualizerView
import code.name.monkey.retromusic.util.PreferenceUtil
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.google.android.material.slider.Slider
import com.google.android.material.switchmaterial.SwitchMaterial

/**
 * «Estudio de apariencia» (Ajustes > Personalizar). Un solo lugar para:
 * - elegir los temas propios del reproductor (Estudio, Vinilo, Casete) y sus ajustes finos;
 * - configurar el visualizador con vista previa en vivo (estilo, ubicación, color, intensidad);
 * - elegir estilo/fondo de la notificación y los dos botones extra de la sesión multimedia.
 * Superficies planas con `uiPalette()`: responde a tema claro/oscuro/negro y al acento de Retro.
 */
class PlayerLookStudioActivity : AbsThemeActivity(), PlayerVisualizerEngine.StateListener {

    private lateinit var binding: ActivityPlayerLookStudioBinding
    private lateinit var preview: PlayerVisualizerView
    private lateinit var previewState: TextView
    private lateinit var grantButton: TextView
    private val themeCards = mutableMapOf<NowPlayingScreen, View>()
    private var toneGroup: ChipGroup? = null
    private var sectionIndex = 0

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (!granted) {
                Toast.makeText(this, R.string.look_visualizer_permission_denied, Toast.LENGTH_SHORT).show()
            }
            PlayerVisualizerEngine.refresh()
            onStateChanged(PlayerVisualizerEngine.state)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityPlayerLookStudioBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        ToolbarContentTintHelper.colorBackButton(binding.toolbar)
        binding.toolbar.setNavigationOnClickListener { finish() }
        buildHero()
        buildThemes()
        buildThemeOptions()
        buildVisualizer()
        buildNotification()
    }

    override fun onStart() {
        super.onStart()
        PlayerVisualizerEngine.addStateListener(this)
        refreshThemeSelection(animate = false)
    }

    override fun onStop() {
        PlayerVisualizerEngine.removeStateListener(this)
        super.onStop()
    }

    // ── Construcción ─────────────────────────────────────────────────────────────────────

    private val content: LinearLayout get() = binding.studioContent

    private fun buildHero() {
        val p = uiPalette()
        val hero = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dpToPx(20), dpToPx(20), dpToPx(20), dpToPx(16))
            applyHeroSurface(28)
        }
        hero.addView(text(getString(R.string.look_studio_overline), 12f, p.accentText, bold = true).apply {
            letterSpacing = 0.12f
        })
        hero.addView(text(getString(R.string.look_studio_hero_title), 24f, p.textPrimary, bold = true).apply {
            setPadding(0, dpToPx(4), 0, 0)
        })
        hero.addView(text(getString(R.string.look_studio_hero_subtitle), 14f, p.textSecondary).apply {
            setPadding(0, dpToPx(6), 0, dpToPx(14))
        })
        preview = PlayerVisualizerView(this).apply {
            forceEnabled = true
            setPadding(dpToPx(14), dpToPx(12), dpToPx(14), dpToPx(12))
            applyInsetPanel(18)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        hero.addView(preview, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dpToPx(112)))
        val stateRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dpToPx(10), 0, 0)
        }
        previewState = text("", 13f, p.textSecondary)
        stateRow.addView(previewState, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        grantButton = text(getString(R.string.look_visualizer_grant), 14f, p.onAccent, bold = true).apply {
            setPadding(dpToPx(16), dpToPx(8), dpToPx(16), dpToPx(8))
            applyFlatSurface(p.accent, 999)
            isVisible = false
            setOnClickListener { permissionLauncher.launch(Manifest.permission.RECORD_AUDIO) }
            installPressSpring()
        }
        stateRow.addView(grantButton)
        hero.addView(stateRow)
        addSection(hero)
    }

    private fun buildThemes() {
        sectionTitle(R.string.look_section_themes)
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val themes = listOf(
            Triple(NowPlayingScreen.Studio, R.drawable.np_look_studio, R.string.look_theme_studio_desc),
            Triple(NowPlayingScreen.Vinyl, R.drawable.np_look_vinyl, R.string.look_theme_vinyl_desc),
            Triple(NowPlayingScreen.Cassette, R.drawable.np_look_cassette, R.string.look_theme_cassette_desc)
        )
        for ((i, t) in themes.withIndex()) {
            val card = themeCard(t.first, t.second, t.third)
            val lp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            if (i > 0) lp.marginStart = dpToPx(10)
            row.addView(card, lp)
            themeCards[t.first] = card
        }
        addSection(row)
    }

    private fun themeCard(screen: NowPlayingScreen, preview: Int, desc: Int): View {
        val p = uiPalette()
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dpToPx(8), dpToPx(8), dpToPx(8), dpToPx(12))
            isClickable = true
            isFocusable = true
            contentDescription = getString(screen.titleRes) + ". " + getString(desc)
        }
        val image = ImageView(this).apply {
            setImageResource(preview)
            scaleType = ImageView.ScaleType.CENTER_CROP
            clipToOutline = true
            background = null
            outlineProvider = object : android.view.ViewOutlineProvider() {
                override fun getOutline(view: View, outline: android.graphics.Outline) {
                    outline.setRoundRect(0, 0, view.width, view.height, dpToPx(14).toFloat())
                }
            }
        }
        card.addView(image, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dpToPx(196)))
        card.addView(text(getString(screen.titleRes), 15f, p.textPrimary, bold = true).apply {
            setPadding(dpToPx(4), dpToPx(10), dpToPx(4), 0)
        })
        card.addView(text(getString(desc), 12f, p.textSecondary).apply {
            setPadding(dpToPx(4), dpToPx(2), dpToPx(4), 0)
            maxLines = 3
        })
        card.addView(text(getString(R.string.look_theme_current), 11f, p.onAccent, bold = true).apply {
            tag = TAG_BADGE
            setPadding(dpToPx(8), dpToPx(3), dpToPx(8), dpToPx(3))
            applyFlatSurface(p.accent, 999)
            (layoutParams as? LinearLayout.LayoutParams)?.topMargin = dpToPx(8)
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dpToPx(8)
            marginStart = dpToPx(4)
        })
        card.installPressSpring(0.96f)
        card.setOnClickListener {
            if (PreferenceUtil.nowPlayingScreen == screen) return@setOnClickListener
            PreferenceUtil.nowPlayingScreen = screen
            it.hapticTick()
            refreshThemeSelection(animate = true)
            Toast.makeText(this, getString(R.string.look_theme_applied, getString(screen.titleRes)), Toast.LENGTH_SHORT).show()
        }
        return card
    }

    private fun refreshThemeSelection(animate: Boolean) {
        val p = uiPalette()
        val current = PreferenceUtil.nowPlayingScreen
        for ((screen, card) in themeCards) {
            val selected = screen == current
            card.applyFlatSurface(
                if (selected) p.surface.blendToward(p.accent, if (p.isDark) 0.16f else 0.10f) else p.tint,
                20,
                if (selected) p.accent else p.hairline
            )
            card.findViewWithTag<View>(TAG_BADGE)?.visibility = if (selected) View.VISIBLE else View.INVISIBLE
            card.isSelected = selected
            if (selected && animate) card.pulseOnce(1.04f)
        }
    }

    private fun buildThemeOptions() {
        sectionTitle(R.string.look_section_theme_options)
        val card = card()
        card.addView(label(R.string.look_vinyl_speed))
        card.addView(chips(
            VinylSpeed.values().toList(),
            PlayerLookPrefs.vinylSpeed(this),
            {
                when (it) {
                    VinylSpeed.CALM -> getString(R.string.look_vinyl_speed_calm)
                    VinylSpeed.RPM_33 -> getString(R.string.look_vinyl_speed_33)
                    VinylSpeed.RPM_45 -> getString(R.string.look_vinyl_speed_45)
                }
            }
        ) { PlayerLookPrefs.setVinylSpeed(this, it) })
        card.addView(switchRow(
            R.string.look_vinyl_scratch, R.string.look_vinyl_scratch_summary,
            PlayerLookPrefs.vinylScratch(this)
        ) { PlayerLookPrefs.setVinylScratch(this, it) })
        card.addView(switchRow(
            R.string.look_studio_breathe, R.string.look_studio_breathe_summary,
            PlayerLookPrefs.studioBreathe(this)
        ) { PlayerLookPrefs.setStudioBreathe(this, it) })
        addSection(card)
    }

    private fun buildVisualizer() {
        sectionTitle(R.string.look_section_visualizer)
        val card = card()
        card.addView(switchRow(
            R.string.look_visualizer_enable, R.string.look_visualizer_enable_summary,
            PlayerLookPrefs.visualizerEnabled(this)
        ) { enabled ->
            PlayerLookPrefs.setVisualizerEnabled(this, enabled)
            if (enabled && !PlayerVisualizerEngine.hasPermission(this)) {
                permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            }
        })
        card.addView(label(R.string.look_visualizer_style))
        card.addView(chips(VisualizerLookStyle.values().toList(), PlayerLookPrefs.visualizerStyle(this), {
            getString(
                when (it) {
                    VisualizerLookStyle.BARS -> R.string.look_visualizer_style_bars
                    VisualizerLookStyle.MIRROR -> R.string.look_visualizer_style_mirror
                    VisualizerLookStyle.WAVE -> R.string.look_visualizer_style_wave
                    VisualizerLookStyle.LINE -> R.string.look_visualizer_style_line
                    VisualizerLookStyle.DOTS -> R.string.look_visualizer_style_dots
                }
            )
        }) { PlayerLookPrefs.setVisualizerStyle(this, it) })
        card.addView(label(R.string.look_visualizer_placement))
        card.addView(chips(VisualizerPlacement.values().toList(), PlayerLookPrefs.visualizerPlacement(this), {
            getString(
                if (it == VisualizerPlacement.COVER_BOTTOM) R.string.look_visualizer_placement_bottom
                else R.string.look_visualizer_placement_full
            )
        }) { PlayerLookPrefs.setVisualizerPlacement(this, it) })
        card.addView(label(R.string.look_visualizer_color))
        card.addView(chips(VisualizerColorSource.values().toList(), PlayerLookPrefs.visualizerColor(this), {
            getString(
                when (it) {
                    VisualizerColorSource.ACCENT -> R.string.look_visualizer_color_accent
                    VisualizerColorSource.COVER -> R.string.look_visualizer_color_cover
                    VisualizerColorSource.MONO -> R.string.look_visualizer_color_mono
                }
            )
        }) { PlayerLookPrefs.setVisualizerColor(this, it) })
        card.addView(label(R.string.look_visualizer_bands))
        card.addView(chips(PlayerLookPrefs.BAND_OPTIONS, PlayerLookPrefs.visualizerBands(this), { it.toString() }) {
            PlayerLookPrefs.setVisualizerBands(this, it)
        })
        card.addView(label(R.string.look_visualizer_intensity))
        val p = uiPalette()
        card.addView(Slider(this).apply {
            valueFrom = 10f
            valueTo = 100f
            stepSize = 5f
            value = (PlayerLookPrefs.visualizerIntensity(this@PlayerLookStudioActivity) / 5 * 5).toFloat().coerceIn(10f, 100f)
            thumbTintList = ColorStateList.valueOf(p.accent)
            trackActiveTintList = ColorStateList.valueOf(p.accent)
            trackInactiveTintList = ColorStateList.valueOf(p.accent.withAlphaF(0.24f))
            haloTintList = ColorStateList.valueOf(p.accent.withAlphaF(0.16f))
            contentDescription = getString(R.string.look_visualizer_intensity)
            addOnChangeListener { _, v, fromUser ->
                if (fromUser) PlayerLookPrefs.setVisualizerIntensity(this@PlayerLookStudioActivity, v.toInt())
            }
        })
        addSection(card)
    }

    private fun buildNotification() {
        sectionTitle(R.string.look_section_notification)
        val card = card()
        card.addView(label(R.string.look_notification_style))
        card.addView(chips(NotificationLookStyle.values().toList(), PlayerLookPrefs.notificationStyle(this), {
            getString(
                when (it) {
                    NotificationLookStyle.RETRO -> R.string.look_notification_style_retro
                    NotificationLookStyle.SYSTEM -> R.string.look_notification_style_system
                    NotificationLookStyle.COVER -> R.string.look_notification_style_cover
                    NotificationLookStyle.MINIMAL -> R.string.look_notification_style_minimal
                }
            )
        }) {
            PlayerLookPrefs.setNotificationStyle(this, it)
            updateToneEnabled(it)
        })
        card.addView(label(R.string.look_notification_tone))
        val tones = chips(NotificationTone.values().toList(), PlayerLookPrefs.notificationTone(this), {
            getString(
                when (it) {
                    NotificationTone.THEME -> R.string.look_notification_tone_theme
                    NotificationTone.COVER -> R.string.look_notification_tone_cover
                    NotificationTone.NEUTRAL -> R.string.look_notification_tone_neutral
                }
            )
        }) { PlayerLookPrefs.setNotificationTone(this, it) }
        toneGroup = tones
        card.addView(tones)
        card.addView(text(getString(R.string.look_notification_tone_hint), 12f, uiPalette().textSecondary).apply {
            setPadding(0, dpToPx(2), 0, 0)
        })
        updateToneEnabled(PlayerLookPrefs.notificationStyle(this))
        val slots = NotificationSlotAction.values().toList()
        val slotLabel: (NotificationSlotAction) -> String = {
            getString(
                when (it) {
                    NotificationSlotAction.REPEAT -> R.string.look_slot_repeat
                    NotificationSlotAction.SHUFFLE -> R.string.look_slot_shuffle
                    NotificationSlotAction.FAVORITE -> R.string.look_slot_favorite
                    NotificationSlotAction.REWIND_10 -> R.string.look_slot_rewind
                    NotificationSlotAction.FORWARD_10 -> R.string.look_slot_forward
                    NotificationSlotAction.CLOSE -> R.string.look_slot_close
                    NotificationSlotAction.NONE -> R.string.look_slot_none
                }
            )
        }
        card.addView(label(R.string.look_notification_slot_1))
        card.addView(chips(slots, PlayerLookPrefs.notificationSlot(this, 1), slotLabel) {
            PlayerLookPrefs.setNotificationSlot(this, 1, it)
        })
        card.addView(label(R.string.look_notification_slot_2))
        card.addView(chips(slots, PlayerLookPrefs.notificationSlot(this, 2), slotLabel) {
            PlayerLookPrefs.setNotificationSlot(this, 2, it)
        })
        val note = text(getString(R.string.look_notification_modern_note), 12f, uiPalette().textSecondary).apply {
            setPadding(dpToPx(12), dpToPx(10), dpToPx(12), dpToPx(10))
            applyInsetPanel(14)
        }
        card.addView(note, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dpToPx(14)
        })
        addSection(card)
    }

    private fun updateToneEnabled(style: NotificationLookStyle) {
        val group = toneGroup ?: return
        val enabled = style.usesLookLayouts
        group.alpha = if (enabled) 1f else 0.45f
        for (i in 0 until group.childCount) group.getChildAt(i).isEnabled = enabled
    }

    // ── Estado del visualizador ──────────────────────────────────────────────────────────

    override fun onStateChanged(state: PlayerVisualizerEngine.State) {
        if (!::previewState.isInitialized) return
        val msg = when (state) {
            PlayerVisualizerEngine.State.ACTIVE -> R.string.look_visualizer_state_active
            PlayerVisualizerEngine.State.NO_PERMISSION -> R.string.look_visualizer_state_permission
            PlayerVisualizerEngine.State.PRIVATE -> R.string.look_visualizer_state_private
            PlayerVisualizerEngine.State.UNAVAILABLE -> R.string.look_visualizer_state_unavailable
            PlayerVisualizerEngine.State.IDLE -> R.string.look_visualizer_state_idle
        }
        previewState.crossfadeText(getString(msg))
        grantButton.isVisible = state == PlayerVisualizerEngine.State.NO_PERMISSION
    }

    // ── Piezas ───────────────────────────────────────────────────────────────────────────

    private fun addSection(view: View) {
        val lp = (view.layoutParams as? LinearLayout.LayoutParams)
            ?: LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        lp.topMargin = dpToPx(if (content.childCount == 0) 4 else 10)
        content.addView(view, lp)
        view.fadeSlideIn(60L + 45L * sectionIndex++, 16f)
    }

    private fun sectionTitle(res: Int) {
        val p = uiPalette()
        val t = text(getString(res), 18f, p.textPrimary, bold = true).apply {
            setPadding(dpToPx(4), dpToPx(18), dpToPx(4), dpToPx(2))
            isFocusable = true
            accessibilityHeading()
        }
        addSection(t)
    }

    private fun TextView.accessibilityHeading() {
        if (android.os.Build.VERSION.SDK_INT >= 28) isAccessibilityHeading = true
    }

    private fun card(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dpToPx(16), dpToPx(8), dpToPx(16), dpToPx(16))
        val p = uiPalette()
        applyFlatSurface(p.tint, 22, p.hairline)
    }

    private fun label(res: Int): TextView =
        text(getString(res), 13f, uiPalette().textSecondary, bold = true).apply {
            setPadding(0, dpToPx(14), 0, dpToPx(4))
        }

    private fun text(value: String, sp: Float, color: Int, bold: Boolean = false) = TextView(this).apply {
        text = value
        setTextSize(TypedValue.COMPLEX_UNIT_SP, sp)
        setTextColor(color)
        if (bold) typeface = Typeface.create(typeface, Typeface.BOLD)
    }

    private fun switchRow(title: Int, summary: Int, checked: Boolean, onChange: (Boolean) -> Unit): View {
        val p = uiPalette()
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dpToPx(12), 0, 0)
        }
        val texts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        texts.addView(text(getString(title), 15f, p.textPrimary))
        texts.addView(text(getString(summary), 12f, p.textSecondary))
        row.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val sw = SwitchMaterial(this).apply {
            isChecked = checked
            val states = arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf())
            thumbTintList = ColorStateList(states, intArrayOf(p.accent, p.textSecondary))
            trackTintList = ColorStateList(states, intArrayOf(p.accent.withAlphaF(0.45f), p.hairline))
            contentDescription = getString(title)
            setOnCheckedChangeListener { v, isChecked ->
                v.hapticTick()
                onChange(isChecked)
            }
        }
        row.addView(sw)
        row.setOnClickListener { sw.toggle() }
        return row
    }

    /** Grupo de chips de selección única, con acento de Retro y texto legible. */
    private fun <T> chips(values: List<T>, current: T, label: (T) -> String, onPick: (T) -> Unit): ChipGroup {
        val p = uiPalette()
        val group = ChipGroup(this).apply {
            isSingleSelection = true
            isSelectionRequired = true
            chipSpacingHorizontal = dpToPx(8)
        }
        val states = arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf())
        val bg = ColorStateList(states, intArrayOf(p.accent, p.surface))
        val fg = ColorStateList(states, intArrayOf(p.onAccent, p.textPrimary))
        val stroke = ColorStateList(states, intArrayOf(p.accent, p.hairline))
        for (value in values) {
            val chip = Chip(this).apply {
                text = label(value)
                isCheckable = true
                isCheckedIconVisible = false
                chipBackgroundColor = bg
                setTextColor(fg)
                chipStrokeColor = stroke
                chipStrokeWidth = dpToPx(1).toFloat()
                rippleColor = ColorStateList.valueOf(p.accent.withAlphaF(0.18f))
                id = View.generateViewId()
                isChecked = value == current
                setOnClickListener {
                    if (!isChecked) isChecked = true
                    hapticTick()
                    onPick(value)
                }
            }
            group.addView(chip)
        }
        return group
    }

    private companion object {
        const val TAG_BADGE = "look_badge"
    }
}
