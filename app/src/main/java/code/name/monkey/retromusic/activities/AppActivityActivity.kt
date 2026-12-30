/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.activities

import android.os.Bundle
import android.view.LayoutInflater
import android.view.Menu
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
import code.name.monkey.retromusic.repository.AppActivityCategory
import code.name.monkey.retromusic.repository.AppActivityEntry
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
        supportActionBar?.title = getString(R.string.ux1_activity_title)
        binding.toolbar.setNavigationOnClickListener { finish() }
        binding.listActivity.adapter = adapter
        binding.btnMarkRead.setOnClickListener { markAllRead() }
        binding.btnClear.setOnClickListener { confirmClear() }
        refresh()
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menu.add(0, MENU_PREFERENCES, 0, R.string.ux1_activity_preferences)
            .setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId == android.R.id.home) {
            finish()
            return true
        }
        if (item.itemId == MENU_PREFERENCES) {
            showPreferencesDialog()
            return true
        }
        return super.onOptionsItemSelected(item)
    }

    /** UX1: el usuario elige qué categorías se muestran/registran en la bandeja. */
    private fun showPreferencesDialog() {
        val categories = AppActivityCategory.entries.toTypedArray()
        val checked = BooleanArray(categories.size) {
            activityRepository.isCategoryEnabled(categories[it])
        }
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.ux1_activity_preferences_title)
            .setMultiChoiceItems(
                categories.map { getString(categoryTitleRes(it)) }.toTypedArray(),
                checked
            ) { _, which, isChecked ->
                checked[which] = isChecked
            }
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                categories.forEachIndexed { index, category ->
                    activityRepository.setCategoryEnabled(category, checked[index])
                }
                refresh()
            }
            .show()
            .colorButtons()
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
                binding.tvEmpty.text = getString(R.string.ux1_activity_load_error)
                binding.btnMarkRead.isEnabled = false
                binding.btnClear.isEnabled = true
                Toast.makeText(
                    this@AppActivityActivity,
                    R.string.ux1_activity_load_error,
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
                    R.string.ux1_activity_save_error,
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    private fun confirmClear() {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.ux1_activity_clear)
            .setMessage(R.string.ux1_activity_clear_confirm)
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                lifecycleScope.launch {
                    try {
                        activityRepository.clear()
                        refresh()
                    } catch (e: IOException) {
                        Toast.makeText(
                            this@AppActivityActivity,
                            R.string.ux1_activity_save_error,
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
            val display = present(entry)
            val time = formatRelativeTimestamp(entry.createdAt)
            val ctx = holder.itemView.context
            // Título: custom si lo tiene, fallback por kind. Detalle idem, con la hora relativa.
            holder.title.text = display.customTitle?.takeIf { it.isNotBlank() }
                ?: ctx.getString(display.titleRes)
            holder.detail.text = display.customDetail?.takeIf { it.isNotBlank() }
                ?: "${ctx.getString(display.detailRes)} · $time"
            holder.title.setTypeface(
                holder.title.typeface,
                if (entry.read) android.graphics.Typeface.NORMAL else android.graphics.Typeface.BOLD
            )
        }

        class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
            val title: TextView = view.findViewById(android.R.id.text1)
            val detail: TextView = view.findViewById(android.R.id.text2)
        }
    }

    companion object {
        private const val MENU_PREFERENCES = 1001

        fun newIntent(context: android.content.Context) =
            android.content.Intent(context, AppActivityActivity::class.java)
    }
}
