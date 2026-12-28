/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.activities

import android.os.Bundle
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.preference.PreferenceManager
import code.name.monkey.retromusic.R
import code.name.monkey.retromusic.network.NetworkOutgoingEntry
import code.name.monkey.retromusic.network.NetworkOutgoingLog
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
    private lateinit var containerEntries: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_network_outgoing)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        supportActionBar?.title = getString(R.string.network_outgoing_title)

        switchNetwork = findViewById(R.id.switch_network_enabled)
        tvSummary = findViewById(R.id.tv_network_outgoing_summary)
        tvEmpty = findViewById(R.id.tv_network_outgoing_empty)
        containerEntries = findViewById(R.id.container_network_outgoing)

        val prefs = PreferenceManager.getDefaultSharedPreferences(this)
        switchNetwork.isChecked = prefs.getBoolean(KEY_NETWORK_ENABLED, true)
        switchNetwork.setOnCheckedChangeListener { _, checked ->
            prefs.edit().putBoolean(KEY_NETWORK_ENABLED, checked).apply()
            render()
        }
        findViewById<View>(R.id.btn_network_outgoing_clear).setOnClickListener {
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
        for (entry in entries) {
            containerEntries.addView(buildRow(entry))
        }
    }

    private fun buildRow(entry: NetworkOutgoingEntry): View {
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
        return TextView(this).apply {
            text = getString(R.string.network_outgoing_entry, entry.host, entry.purpose, counts, date)
            textSize = 14f
            setPadding(dp(16), dp(10), dp(16), dp(10))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private companion object {
        const val KEY_NETWORK_ENABLED = "network_metadata_enabled"
    }
}
