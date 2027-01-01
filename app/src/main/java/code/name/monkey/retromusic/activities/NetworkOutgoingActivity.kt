/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.activities

import android.content.res.ColorStateList
import android.graphics.Typeface
import android.os.Bundle
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.preference.PreferenceManager
import code.name.monkey.retromusic.R
import code.name.monkey.retromusic.extensions.applyAccentSwitch
import code.name.monkey.retromusic.extensions.applyHeroSurface
import code.name.monkey.retromusic.extensions.applyIconBadge
import code.name.monkey.retromusic.extensions.applyInsetPanel
import code.name.monkey.retromusic.extensions.applySectionCard
import code.name.monkey.retromusic.extensions.applyStatusChip
import code.name.monkey.retromusic.extensions.applyTileSurface
import code.name.monkey.retromusic.extensions.fadeSlideIn
import code.name.monkey.retromusic.extensions.installPressSpring
import code.name.monkey.retromusic.extensions.popIn
import code.name.monkey.retromusic.extensions.retintPrimaryToAccent
import code.name.monkey.retromusic.extensions.uiPalette
import code.name.monkey.retromusic.extensions.uiTones
import code.name.monkey.retromusic.network.NetworkOutgoingEntry
import code.name.monkey.retromusic.network.NetworkOutgoingLog
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import java.text.DateFormat
import java.util.Date

/**
 * N14 — «Qué sale del teléfono»: muestra los hosts que la app contactó (host, propósito,
 * cantidad de pedidos y último intento) sin exponer rutas, tokens ni contenido. Permite
 * cortar o restablecer todas las conexiones en línea en el momento.
 */
class NetworkOutgoingActivity : AppCompatActivity() {

    private lateinit var switchNetwork: MaterialSwitch
    private lateinit var tvSummary: TextView
    private lateinit var tvEmpty: TextView
    private lateinit var btnClear: MaterialButton
    private lateinit var containerEntries: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_network_outgoing)
        setSupportActionBar(findViewById<MaterialToolbar>(R.id.toolbar))
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        supportActionBar?.title = getString(R.string.network_outgoing_title)

        switchNetwork = findViewById(R.id.switch_network_enabled)
        tvSummary = findViewById(R.id.tv_network_outgoing_summary)
        tvEmpty = findViewById(R.id.tv_network_outgoing_empty)
        btnClear = findViewById(R.id.btn_network_outgoing_clear)
        containerEntries = findViewById(R.id.container_network_outgoing)
        setupUiPolish()

        val prefs = PreferenceManager.getDefaultSharedPreferences(this)
        switchNetwork.isChecked = prefs.getBoolean(KEY_NETWORK_ENABLED, true)
        switchNetwork.setOnCheckedChangeListener { _, checked ->
            prefs.edit().putBoolean(KEY_NETWORK_ENABLED, checked).apply()
            render()
        }
        btnClear.setOnClickListener {
            MaterialAlertDialogBuilder(this)
                .setTitle(R.string.network_outgoing_clear_title)
                .setMessage(R.string.network_outgoing_clear_message)
                .setPositiveButton(R.string.network_outgoing_clear_confirm) { _, _ ->
                    NetworkOutgoingLog.clear()
                    render()
                }
                .setNegativeButton(android.R.string.cancel, null)
                .show()
        }
        render()
    }

    /** Pase UI/UX 6: toolbar real, hero plano con acento de Retro, interruptor y filas en tarjeta. */
    private fun setupUiPolish() {
        val p = uiPalette()
        findViewById<View>(R.id.networkRoot).retintPrimaryToAccent()
        findViewById<MaterialCardView>(R.id.networkHero).apply {
            applyHeroSurface(24)
            fadeSlideIn(50L, 14f)
        }
        findViewById<ImageView>(R.id.networkHeroIcon).apply {
            applyIconBadge(0.18f, 14, filled = true)
            popIn(80L)
        }
        findViewById<MaterialCardView>(R.id.networkSwitchCard).apply {
            applySectionCard(20, 0.04f)
            fadeSlideIn(110L, 12f)
        }
        switchNetwork.applyAccentSwitch(p.accent)
        tvSummary.applyInsetPanel(14)
        tvSummary.setTextColor(p.textPrimary)
        tvSummary.fadeSlideIn(160L, 10f)
        tvEmpty.applyInsetPanel(16)
        tvEmpty.setTextColor(p.textSecondary)
        btnClear.iconTint = ColorStateList.valueOf(p.accent)
        btnClear.installPressSpring()
        btnClear.fadeSlideIn(210L, 10f)
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    override fun onSupportNavigateUp(): Boolean {
        onBackPressed()
        return true
    }

    private fun render() {
        val entries = NetworkOutgoingLog.snapshot()
        val allowed = entries.sumOf { it.allowedCount }
        val blocked = entries.sumOf { it.blockedCount }
        tvSummary.text = if (switchNetwork.isChecked) {
            getString(R.string.network_outgoing_summary_enabled, entries.size, allowed, blocked)
        } else {
            getString(R.string.network_outgoing_summary_disabled, blocked)
        }
        containerEntries.removeAllViews()
        tvEmpty.visibility = if (entries.isEmpty()) View.VISIBLE else View.GONE
        entries.forEachIndexed { index, entry ->
            val row = buildRow(entry)
            containerEntries.addView(row)
            if (index < ROW_STAGGER_LIMIT) {
                row.fadeSlideIn(index * 24L, 10f)
            }
        }
    }

    private fun buildRow(entry: NetworkOutgoingEntry): View {
        val p = uiPalette()
        val tones = uiTones()
        val date = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
            .format(Date(entry.lastAt))
        val counts = if (entry.blockedCount > 0) {
            getString(
                R.string.network_outgoing_counts_with_blocked,
                entry.allowedCount,
                entry.blockedCount
            )
        } else {
            getString(R.string.network_outgoing_counts, entry.allowedCount)
        }

        val card = MaterialCardView(this).apply {
            applyTileSurface(16)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8) }
        }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(12))
        }

        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
        }
        top.addView(
            TextView(this).apply {
                text = entry.host
                textSize = 15f
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(p.textPrimary)
                maxLines = 2
                layoutParams = LinearLayout.LayoutParams(
                    0,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    1f
                )
            }
        )
        if (entry.blockedCount > 0) {
            top.addView(
                TextView(this).apply {
                    text = getString(R.string.ui6_network_blocked_chip, entry.blockedCount)
                    textSize = 11f
                    setTypeface(typeface, Typeface.BOLD)
                    applyStatusChip(tones.warn)
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { marginStart = dp(8) }
                }
            )
        }
        content.addView(top)
        content.addView(
            TextView(this).apply {
                text = entry.purpose
                textSize = 13f
                setTextColor(p.textSecondary)
                setPadding(0, dp(2), 0, 0)
            }
        )

        val bottom = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
            setPadding(0, dp(8), 0, 0)
        }
        bottom.addView(
            TextView(this).apply {
                text = counts
                textSize = 12f
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(p.accentText)
                layoutParams = LinearLayout.LayoutParams(
                    0,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    1f
                )
            }
        )
        bottom.addView(
            TextView(this).apply {
                text = getString(R.string.ui6_network_last_seen, date)
                textSize = 12f
                setTextColor(p.textSecondary)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { marginStart = dp(8) }
            }
        )
        content.addView(bottom)
        card.addView(content)
        return card
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private companion object {
        const val KEY_NETWORK_ENABLED = "network_metadata_enabled"
        const val ROW_STAGGER_LIMIT = 10
    }
}
