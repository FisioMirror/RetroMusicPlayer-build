/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.activities.tageditor

import android.app.Activity
import android.text.InputType
import android.view.View
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import code.name.monkey.retromusic.R
import code.name.monkey.retromusic.service.tagclean.CleanMarker
import code.name.monkey.retromusic.service.tagclean.FeatMode
import code.name.monkey.retromusic.service.tagclean.TagCleanPrefs
import code.name.monkey.retromusic.service.tagclean.TitleCleanEngine
import code.name.monkey.retromusic.service.tagclean.TitleCleanRules
import code.name.monkey.retromusic.util.TitleCleaner

/**
 * A1 — Diálogo para configurar las reglas de limpieza de títulos: marcadores opcionales,
 * tratamiento de «feat.», frases propias y excepciones. Incluye una prueba en vivo para
 * ver el efecto sobre un título de ejemplo antes de guardar.
 */
object TitleCleanRulesDialog {

    fun show(activity: Activity, onSaved: (TitleCleanRules) -> Unit = {}) {
        val current = TitleCleaner.rules
        val density = activity.resources.displayMetrics.density
        val pad = (20 * density).toInt()

        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad / 2, pad, 0)
        }

        fun header(textRes: Int) = TextView(activity).apply {
            setText(textRes)
            setPadding(0, pad / 2, 0, pad / 4)
            androidx.core.widget.TextViewCompat.setTextAppearance(this, R.style.TextViewSubtitle2)
        }

        root.addView(header(R.string.tag_clean_rules_markers))
        val markerBoxes = CleanMarker.values().map { marker ->
            CheckBox(activity).apply {
                text = activity.getString(labelFor(marker))
                isChecked = marker in current.enabledMarkers
            }.also { root.addView(it) }
        }
        root.addView(TextView(activity).apply {
            setText(R.string.tag_clean_rules_versions_note)
            alpha = 0.7f
        })

        root.addView(header(R.string.tag_clean_rules_feat))
        val featGroup = RadioGroup(activity).apply { orientation = RadioGroup.VERTICAL }
        val featButtons = FeatMode.values().map { mode ->
            RadioButton(activity).apply {
                id = View.generateViewId()
                text = activity.getString(
                    when (mode) {
                        FeatMode.KEEP -> R.string.tag_clean_feat_keep
                        FeatMode.REMOVE -> R.string.tag_clean_feat_remove
                        FeatMode.MOVE_TO_ARTIST -> R.string.tag_clean_feat_move
                    }
                )
            }.also { featGroup.addView(it) }
        }
        featGroup.check(featButtons[FeatMode.values().indexOf(current.featMode)].id)
        root.addView(featGroup)

        root.addView(header(R.string.tag_clean_rules_custom))
        val customInput = multiLine(activity, R.string.tag_clean_rules_custom_hint, current.customMarkers)
        root.addView(customInput)

        root.addView(header(R.string.tag_clean_rules_exceptions))
        val exceptionsInput = multiLine(activity, R.string.tag_clean_rules_exceptions_hint, current.exceptions)
        root.addView(exceptionsInput)

        root.addView(header(R.string.tag_clean_rules_try))
        val sampleInput = EditText(activity).apply {
            setHint(R.string.tag_clean_rules_try_hint)
            inputType = InputType.TYPE_CLASS_TEXT
        }
        val sampleResult = TextView(activity).apply { setPadding(0, 0, 0, pad) }
        root.addView(sampleInput)
        root.addView(sampleResult)

        fun collect(): TitleCleanRules = TitleCleanRules(
            enabledMarkers = CleanMarker.values().filterIndexed { i, _ -> markerBoxes[i].isChecked }.toSet(),
            featMode = FeatMode.values()[featButtons.indexOfFirst { it.isChecked }.coerceAtLeast(0)],
            customMarkers = TagCleanPrefs.splitLines(customInput.text?.toString()),
            exceptions = TagCleanPrefs.splitLines(exceptionsInput.text?.toString())
        )

        fun refreshSample() {
            val sample = sampleInput.text?.toString().orEmpty()
            if (sample.isBlank()) {
                sampleResult.text = ""
                return
            }
            val result = TitleCleanEngine.clean(sample, collect(), includeVersionMarkers = true)
            sampleResult.text = when {
                result.protectedByException -> activity.getString(R.string.tag_clean_rules_try_protected)
                result.featuredArtists.isNotEmpty() -> activity.getString(
                    R.string.tag_clean_rules_try_result_feat,
                    result.title,
                    result.featuredArtists.joinToString(", ")
                )
                else -> activity.getString(R.string.tag_clean_rules_try_result, result.title)
            }
        }
        val watcher = object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: android.text.Editable?) = refreshSample()
        }
        sampleInput.addTextChangedListener(watcher)
        customInput.addTextChangedListener(watcher)
        exceptionsInput.addTextChangedListener(watcher)
        markerBoxes.forEach { box -> box.setOnCheckedChangeListener { _, _ -> refreshSample() } }
        featGroup.setOnCheckedChangeListener { _, _ -> refreshSample() }

        val dialog = AlertDialog.Builder(activity)
            .setTitle(R.string.tag_clean_rules_title)
            .setView(ScrollView(activity).apply { addView(root) })
            .setNegativeButton(R.string.action_cancel, null)
            .setNeutralButton(R.string.tag_clean_rules_reset, null)
            .setPositiveButton(R.string.tag_clean_rules_save, null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val rules = collect()
                val invalid = rules.customMarkers.firstOrNull { TitleCleanEngine.validateCustomMarker(it) != null }
                if (invalid != null) {
                    Toast.makeText(
                        activity,
                        activity.getString(
                            R.string.tag_clean_rules_invalid,
                            invalid,
                            TitleCleanEngine.validateCustomMarker(invalid).orEmpty()
                        ),
                        Toast.LENGTH_LONG
                    ).show()
                    return@setOnClickListener
                }
                TagCleanPrefs.write(activity, rules)
                Toast.makeText(activity, R.string.tag_clean_rules_saved, Toast.LENGTH_SHORT).show()
                dialog.dismiss()
                onSaved(rules)
            }
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
                AlertDialog.Builder(activity)
                    .setMessage(R.string.tag_clean_rules_reset_confirm)
                    .setNegativeButton(R.string.action_cancel, null)
                    .setPositiveButton(R.string.tag_clean_rules_reset) { _, _ ->
                        TagCleanPrefs.reset(activity)
                        dialog.dismiss()
                        onSaved(TitleCleanRules.DEFAULT)
                    }
                    .show()
            }
        }
        dialog.show()
    }

    private fun multiLine(activity: Activity, hintRes: Int, values: List<String>) = EditText(activity).apply {
        setHint(hintRes)
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
        minLines = 2
        setText(values.joinToString("\n"))
    }

    private fun labelFor(marker: CleanMarker): Int = when (marker) {
        CleanMarker.PREVIEW -> R.string.tag_clean_marker_preview
        CleanMarker.PLATFORM -> R.string.tag_clean_marker_platform
        CleanMarker.EXPLICIT -> R.string.tag_clean_marker_explicit
        CleanMarker.NIGHTCORE -> R.string.tag_clean_marker_nightcore
        CleanMarker.EIGHT_D -> R.string.tag_clean_marker_8d
        CleanMarker.SLOWED_REVERB -> R.string.tag_clean_marker_slowed
        CleanMarker.REMASTERED -> R.string.tag_clean_marker_remastered
        CleanMarker.REMIX -> R.string.tag_clean_marker_remix
        CleanMarker.LIVE -> R.string.tag_clean_marker_live
    }
}
