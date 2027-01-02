/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.activities.tageditor

import android.app.Activity
import android.content.Context
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import code.name.monkey.retromusic.R
import code.name.monkey.retromusic.service.metadata.ConfidenceLevel
import code.name.monkey.retromusic.service.metadata.ConfidenceReport
import code.name.monkey.retromusic.service.metadata.MatchConfidencePrefs
import code.name.monkey.retromusic.service.metadata.SignalKind
import kotlin.math.roundToInt

/** A2/C6 — Texto del score combinado y diálogo para ajustar el umbral. */
object ConfidenceUi {

    fun describe(context: Context, report: ConfidenceReport, threshold: Int): String {
        val level = levelLabel(context, report.level)
        val parts = report.contributions.joinToString(" · ") { c ->
            context.getString(labelFor(c.kind)) + " " + (c.value * 100).roundToInt()
        }
        return buildString {
            append(context.getString(R.string.tag_confidence_line, report.score, level))
            if (parts.isNotEmpty()) append('\n').append(parts)
            if (SignalKind.DURATION in report.vetoes) {
                append('\n').append(context.getString(R.string.tag_confidence_veto_duration))
            }
            if (SignalKind.FINGERPRINT in report.vetoes) {
                append('\n').append(context.getString(R.string.tag_confidence_veto_fingerprint))
            }
            if (!report.passes(threshold)) {
                append('\n').append(context.getString(R.string.tag_confidence_below, threshold))
            }
        }
    }

    fun levelLabel(context: Context, level: ConfidenceLevel): String = context.getString(
        when (level) {
            ConfidenceLevel.HIGH -> R.string.tag_confidence_high
            ConfidenceLevel.MEDIUM -> R.string.tag_confidence_medium
            ConfidenceLevel.LOW -> R.string.tag_confidence_low
        }
    )

    fun showThresholdDialog(activity: Activity, onChanged: (Int) -> Unit = {}) {
        val current = MatchConfidencePrefs.threshold(activity)
        val pad = (20 * activity.resources.displayMetrics.density).toInt()
        val label = TextView(activity).apply {
            text = activity.getString(R.string.tag_confidence_threshold_value, current)
        }
        val seek = SeekBar(activity).apply {
            max = 100
            progress = current
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, value: Int, fromUser: Boolean) {
                    label.text = activity.getString(R.string.tag_confidence_threshold_value, value)
                }

                override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: SeekBar?) {}
            })
        }
        val container = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad / 2, pad, 0)
            addView(TextView(activity).apply { setText(R.string.tag_confidence_threshold_note) })
            addView(label)
            addView(seek)
        }
        AlertDialog.Builder(activity)
            .setTitle(R.string.tag_confidence_threshold_title)
            .setView(container)
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                MatchConfidencePrefs.setThreshold(activity, seek.progress)
                onChanged(seek.progress)
            }
            .show()
    }

    private fun labelFor(kind: SignalKind): Int = when (kind) {
        SignalKind.FINGERPRINT -> R.string.tag_confidence_sig_fingerprint
        SignalKind.TITLE -> R.string.tag_confidence_sig_title
        SignalKind.ARTIST -> R.string.tag_confidence_sig_artist
        SignalKind.DURATION -> R.string.tag_confidence_sig_duration
        SignalKind.ALBUM_SIBLINGS -> R.string.tag_confidence_sig_siblings
        SignalKind.FOLDER -> R.string.tag_confidence_sig_folder
        SignalKind.COVER -> R.string.tag_confidence_sig_cover
        SignalKind.LYRICS -> R.string.tag_confidence_sig_lyrics
    }
}
