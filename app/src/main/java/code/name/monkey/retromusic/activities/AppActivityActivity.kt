/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.activities

import android.os.Bundle
import android.text.format.DateUtils
import android.view.LayoutInflater
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.RecyclerView
import code.name.monkey.retromusic.R
import code.name.monkey.retromusic.databinding.ActivityAppActivityBinding
import code.name.monkey.retromusic.extensions.colorButtons
import code.name.monkey.retromusic.repository.AppActivityEntry
import code.name.monkey.retromusic.repository.AppActivityKind
import code.name.monkey.retromusic.repository.AppActivityRepository
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.launch
import org.koin.android.ext.android.inject
import java.io.IOException

class AppActivityActivity : AppCompatActivity() {
    private lateinit var binding: ActivityAppActivityBinding
    private val activityRepository by inject<AppActivityRepository>()
    private val adapter = ActivityEntryAdapter()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityAppActivityBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        supportActionBar?.title = getString(R.string.app_activity_title)
        binding.toolbar.setNavigationOnClickListener { finish() }
        binding.listActivity.adapter = adapter
        binding.btnMarkRead.setOnClickListener { markAllRead() }
        binding.btnClear.setOnClickListener { confirmClear() }
        refresh()
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId == android.R.id.home) {
            finish()
            return true
        }
        return super.onOptionsItemSelected(item)
    }

    private fun refresh() {
        lifecycleScope.launch {
            try {
                val entries = activityRepository.entries()
                adapter.submit(entries)
                binding.tvEmpty.visibility = if (entries.isEmpty()) View.VISIBLE else View.GONE
                binding.listActivity.visibility = if (entries.isEmpty()) View.GONE else View.VISIBLE
                binding.btnMarkRead.isEnabled = entries.any { !it.read }
                binding.btnClear.isEnabled = entries.isNotEmpty()
            } catch (e: IOException) {
                binding.tvEmpty.visibility = View.VISIBLE
                binding.listActivity.visibility = View.GONE
                binding.tvEmpty.text = getString(R.string.app_activity_load_error)
                binding.btnMarkRead.isEnabled = false
                binding.btnClear.isEnabled = true
                Toast.makeText(
                    this@AppActivityActivity,
                    R.string.app_activity_load_error,
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    private fun markAllRead() {
        lifecycleScope.launch {
            try {
                activityRepository.markAllRead()
                refresh()
            } catch (e: IOException) {
                Toast.makeText(
                    this@AppActivityActivity,
                    R.string.app_activity_save_error,
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    private fun confirmClear() {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.app_activity_clear)
            .setMessage(R.string.app_activity_clear_confirm)
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                lifecycleScope.launch {
                    try {
                        activityRepository.clear()
                        refresh()
                    } catch (e: IOException) {
                        Toast.makeText(
                            this@AppActivityActivity,
                            R.string.app_activity_save_error,
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            }
            .show()
            .colorButtons()
    }

    private class ActivityEntryAdapter : RecyclerView.Adapter<ActivityEntryAdapter.ViewHolder>() {
        private val entries = mutableListOf<AppActivityEntry>()

        fun submit(newEntries: List<AppActivityEntry>) {
            entries.clear()
            entries.addAll(newEntries)
            notifyDataSetChanged()
        }

        override fun getItemCount(): Int = entries.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder =
            ViewHolder(
                LayoutInflater.from(parent.context)
                    .inflate(android.R.layout.simple_list_item_2, parent, false)
            )

        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            val entry = entries[position]
            holder.title.text = holder.itemView.context.getString(entry.kind.titleRes)
            holder.title.setTypeface(
                holder.title.typeface,
                if (entry.read) android.graphics.Typeface.NORMAL else android.graphics.Typeface.BOLD
            )
            holder.detail.text = holder.itemView.context.getString(
                entry.kind.detailRes,
                DateUtils.getRelativeTimeSpanString(
                    entry.createdAt,
                    System.currentTimeMillis(),
                    DateUtils.MINUTE_IN_MILLIS
                )
            )
        }

        class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
            val title: TextView = view.findViewById(android.R.id.text1)
            val detail: TextView = view.findViewById(android.R.id.text2)
        }
    }

    companion object {
        fun newIntent(context: android.content.Context) =
            android.content.Intent(context, AppActivityActivity::class.java)
    }
}

private val AppActivityKind.titleRes: Int
    get() = when (this) {
        AppActivityKind.DJ_ANALYSIS_COMPLETED -> R.string.app_activity_analysis_complete_title
        AppActivityKind.DJ_ANALYSIS_FAILED -> R.string.app_activity_analysis_failed_title
        AppActivityKind.METADATA_SUGGESTION_READY -> R.string.app_activity_metadata_ready_title
        AppActivityKind.ENRICHMENT_FAILED -> R.string.app_activity_enrichment_failed_title
        AppActivityKind.ENRICHMENT_NO_MATCH -> R.string.app_activity_enrichment_no_match_title
        AppActivityKind.ARTIST_MISMATCH_SUGGESTED -> R.string.app_activity_artist_mismatch_title
        AppActivityKind.MODEL_DOWNLOAD_COMPLETED -> R.string.app_activity_model_download_complete_title
        AppActivityKind.MODEL_DOWNLOAD_FAILED -> R.string.app_activity_model_download_failed_title
    }

private val AppActivityKind.detailRes: Int
    get() = when (this) {
        AppActivityKind.DJ_ANALYSIS_COMPLETED -> R.string.app_activity_analysis_complete_detail
        AppActivityKind.DJ_ANALYSIS_FAILED -> R.string.app_activity_analysis_failed_detail
        AppActivityKind.METADATA_SUGGESTION_READY -> R.string.app_activity_metadata_ready_detail
        AppActivityKind.ENRICHMENT_FAILED -> R.string.app_activity_enrichment_failed_detail
        AppActivityKind.ENRICHMENT_NO_MATCH -> R.string.app_activity_enrichment_no_match_detail
        AppActivityKind.ARTIST_MISMATCH_SUGGESTED -> R.string.app_activity_artist_mismatch_detail
        AppActivityKind.MODEL_DOWNLOAD_COMPLETED -> R.string.app_activity_model_download_complete_detail
        AppActivityKind.MODEL_DOWNLOAD_FAILED -> R.string.app_activity_model_download_failed_detail
    }
