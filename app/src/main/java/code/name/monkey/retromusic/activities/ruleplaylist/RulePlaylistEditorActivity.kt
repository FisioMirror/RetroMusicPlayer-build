/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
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
 * You should have received a copy of the GNU General Public License along with this program.
 * If not, see <https://www.gnu.org/licenses/>.
 */
package code.name.monkey.retromusic.activities.ruleplaylist

import android.os.Bundle
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import androidx.appcompat.app.AppCompatActivity
import code.name.monkey.retromusic.R
import code.name.monkey.retromusic.databinding.ActivityRulePlaylistEditorBinding
import code.name.monkey.retromusic.extensions.applyFieldStyle
import code.name.monkey.retromusic.extensions.retintPrimaryToAccent
import code.name.monkey.retromusic.extensions.showToast
import code.name.monkey.retromusic.model.ruleplaylist.RulePlaylist
import code.name.monkey.retromusic.model.ruleplaylist.RuleSort
import code.name.monkey.retromusic.repository.RulePlaylistStore

/** G4 — Alta/edición de una lista inteligente por reglas. */
class RulePlaylistEditorActivity : AppCompatActivity() {

    private lateinit var binding: ActivityRulePlaylistEditorBinding
    private lateinit var store: RulePlaylistStore
    private var ruleId: Long = -1L
    private var selectedSort: RuleSort = RuleSort.TITLE_ASC

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityRulePlaylistEditorBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.root.retintPrimaryToAccent()
        store = RulePlaylistStore(this)
        ruleId = intent.getLongExtra(EXTRA_RULE_ID, -1L)

        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        binding.toolbar.setNavigationOnClickListener { onBackPressedDispatcher.onBackPressed() }

        val editing = ruleId >= 0L && store.get(ruleId) != null
        supportActionBar?.title = getString(
            if (editing) R.string.rule_playlist_editor_edit_title
            else R.string.rule_playlist_editor_title
        )

        val sorts = RuleSort.values().toList()
        val labels = sorts.map { getString(it.labelRes) }
        binding.ruleSort.applyFieldStyle()
        binding.ruleSort.adapter = ArrayAdapter(
            this,
            R.layout.item_ui2_spinner_selected,
            labels
        ).apply {
            setDropDownViewResource(R.layout.item_ui2_spinner_dropdown)
        }
        binding.ruleSort.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                selectedSort = sorts.getOrElse(position) { RuleSort.TITLE_ASC }
            }

            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        }

        store.get(ruleId)?.let { rule ->
            ruleId = rule.id
            selectedSort = rule.sort
            binding.ruleName.setText(rule.name)
            binding.ruleText.setText(rule.text)
            binding.ruleArtist.setText(rule.artist)
            binding.ruleAlbum.setText(rule.album)
            binding.ruleYearMin.setText(rule.yearMin?.toString().orEmpty())
            binding.ruleYearMax.setText(rule.yearMax?.toString().orEmpty())
            binding.ruleDurationMin.setText(rule.durationMinSec?.toString().orEmpty())
            binding.ruleDurationMax.setText(rule.durationMaxSec?.toString().orEmpty())
            binding.ruleLimit.setText(if (rule.limit > 0) rule.limit.toString() else "")
            binding.ruleSort.setSelection(sorts.indexOf(selectedSort).coerceAtLeast(0), false)
        }

        binding.btnSave.setOnClickListener { saveRule() }
    }

    private fun saveRule() {
        val name = binding.ruleName.text?.toString()?.trim().orEmpty()
        if (name.isEmpty()) {
            showToast(R.string.rule_playlist_name_required, android.widget.Toast.LENGTH_LONG)
            return
        }
        val parsed = parseOptionalNumbers() ?: return
        val yearMin = parsed[0]
        val yearMax = parsed[1]
        val durationMin = parsed[2]
        val durationMax = parsed[3]
        val limit = parsed[4] ?: 0
        if (yearMin != null && yearMax != null && yearMin > yearMax) {
            showToast(R.string.rule_playlist_invalid_range, android.widget.Toast.LENGTH_LONG)
            return
        }
        if (durationMin != null && durationMax != null && durationMin > durationMax) {
            showToast(R.string.rule_playlist_invalid_range, android.widget.Toast.LENGTH_LONG)
            return
        }
        val existing = store.get(ruleId)
        val rule = RulePlaylist(
            id = existing?.id ?: 0L,
            name = name,
            text = binding.ruleText.text?.toString()?.trim().orEmpty(),
            artist = binding.ruleArtist.text?.toString()?.trim().orEmpty(),
            album = binding.ruleAlbum.text?.toString()?.trim().orEmpty(),
            yearMin = yearMin,
            yearMax = yearMax,
            durationMinSec = durationMin,
            durationMaxSec = durationMax,
            sort = selectedSort,
            limit = limit.coerceAtLeast(0)
        )
        store.save(rule)
        showToast(R.string.rule_playlist_saved)
        finish()
    }

    /** Devuelve [yearMin, yearMax, durationMin, durationMax, limit] o null si algún campo no es número. */
    private fun parseOptionalNumbers(): Array<Int?>? {
        fun parse(value: CharSequence?): Int? {
            val raw = value?.toString()?.trim().orEmpty()
            if (raw.isEmpty()) return null
            return raw.toIntOrNull()
        }
        val yearMin = parse(binding.ruleYearMin.text)
        val yearMax = parse(binding.ruleYearMax.text)
        val durationMin = parse(binding.ruleDurationMin.text)
        val durationMax = parse(binding.ruleDurationMax.text)
        val limit = parse(binding.ruleLimit.text)
        val invalid = listOf(
            binding.ruleYearMin.text to yearMin,
            binding.ruleYearMax.text to yearMax,
            binding.ruleDurationMin.text to durationMin,
            binding.ruleDurationMax.text to durationMax,
            binding.ruleLimit.text to limit
        ).any { (raw, parsed) -> !raw.isNullOrBlank() && (parsed == null || parsed < 0) }
        if (invalid) {
            showToast(R.string.rule_playlist_invalid_number, android.widget.Toast.LENGTH_LONG)
            return null
        }
        return arrayOf(yearMin, yearMax, durationMin, durationMax, limit)
    }

    companion object {
        const val EXTRA_RULE_ID = "extra_rule_id"
    }
}
