/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.activities

import android.graphics.Typeface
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
import code.name.monkey.retromusic.databinding.ItemAppActivityBinding
import code.name.monkey.retromusic.extensions.applyHeroGradient
import code.name.monkey.retromusic.extensions.colorButtons
import code.name.monkey.retromusic.extensions.dpToPx
import code.name.monkey.retromusic.extensions.fadeSlideIn
import code.name.monkey.retromusic.extensions.installPressSpring
import code.name.monkey.retromusic.extensions.popIn
import code.name.monkey.retromusic.extensions.roundedBg
import code.name.monkey.retromusic.extensions.themeColorAttr
import code.name.monkey.retromusic.repository.AppActivityCategory
import code.name.monkey.retromusic.repository.AppActivityEntry
import code.name.monkey.retromusic.repository.AppActivityKind
import code.name.monkey.retromusic.repository.AppActivityRepository
import code.name.monkey.retromusic.repository.category
import com.google.android.material.R as MaterialR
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
        setupUiPolish()
        refresh()
    }

    /** Rediseño UI/UX: hero con gradiente del tema, entrada escalonada y press spring. */
    private fun setupUiPolish() {
        binding.activityHero.applyHeroGradient(24)
        binding.activityHeroIcon.popIn(80L)
        binding.btnMarkRead.fadeSlideIn(120L, 12f)
        binding.btnClear.fadeSlideIn(160L, 12f)
        binding.btnMarkRead.installPressSpring()
        binding.btnClear.installPressSpring()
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
                binding.tvActivityCount.visibility =
                    if (entries.isEmpty()) View.GONE else View.VISIBLE
                binding.tvActivityCount.text = getString(
                    R.string.ux1_activity_count,
                    entries.size,
                    entries.count { !it.read }
                )
            } catch (e: IOException) {
                binding.tvEmpty.visibility = View.VISIBLE
                binding.listActivity.visibility = View.GONE
                binding.tvEmpty.text = getString(R.string.ux1_activity_load_error)
                binding.tvActivityCount.visibility = View.GONE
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
        private val animateIds = HashSet<String>()

        fun submit(newEntries: List<AppActivityEntry>) {
            entries.clear()
            entries.addAll(newEntries)
            animateIds.clear()
            animateIds.addAll(newEntries.map { it.id })
            notifyDataSetChanged()
        }

        override fun getItemCount(): Int = entries.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder =
            ViewHolder(
                ItemAppActivityBinding.inflate(
                    LayoutInflater.from(parent.context),
                    parent,
                    false
                )
            )

        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            val entry = entries[position]
            val display = present(entry)
            val time = formatRelativeTimestamp(entry.createdAt)
            val ctx = holder.itemView.context
            val b = holder.binding
            // Título: custom si lo tiene, fallback por kind. Detalle idem.
            b.entryTitle.text = display.customTitle?.takeIf { it.isNotBlank() }
                ?: ctx.getString(display.titleRes)
            b.entryDetail.text = display.customDetail?.takeIf { it.isNotBlank() }
                ?: ctx.getString(display.detailRes)
            b.entryTime.text = time
            b.entryTitle.setTypeface(
                b.entryTitle.typeface,
                if (entry.read) Typeface.NORMAL else Typeface.BOLD
            )

            val category = entry.kind.category()
            b.entryIcon.setImageResource(iconFor(category))
            val failed = isFailure(entry.kind)
            val cancelled = entry.kind == AppActivityKind.TASK_CANCELLED
            val (containerAttr, onContainerAttr) = when {
                failed -> MaterialR.attr.colorErrorContainer to MaterialR.attr.colorOnErrorContainer
                cancelled -> MaterialR.attr.colorSurfaceVariant to MaterialR.attr.colorOnSurfaceVariant
                else -> MaterialR.attr.colorPrimaryContainer to MaterialR.attr.colorOnPrimaryContainer
            }
            val container = ctx.themeColorAttr(containerAttr, MaterialR.attr.colorSurfaceVariant)
            val onContainer = ctx.themeColorAttr(onContainerAttr, MaterialR.attr.colorOnSurface)
            b.entryIcon.background = ctx.roundedBg(container, ctx.dpToPx(12).toFloat())
            b.entryIcon.setColorFilter(onContainer)

            val badgeBg = if (!entry.read) {
                ctx.themeColorAttr(MaterialR.attr.colorPrimaryContainer, MaterialR.attr.colorPrimary)
            } else {
                ctx.themeColorAttr(MaterialR.attr.colorSurfaceVariant, MaterialR.attr.colorSurface)
            }
            val badgeFg = if (!entry.read) {
                ctx.themeColorAttr(MaterialR.attr.colorOnPrimaryContainer, MaterialR.attr.colorOnSurface)
            } else {
                ctx.themeColorAttr(MaterialR.attr.colorOnSurfaceVariant, MaterialR.attr.colorOnSurface)
            }
            b.entryBadge.background = ctx.roundedBg(badgeBg, ctx.dpToPx(8).toFloat())
            b.entryBadge.setTextColor(badgeFg)
            b.entryBadge.setText(if (entry.read) R.string.ux1_activity_read else R.string.ux1_activity_unread)

            val dotColor = ctx.themeColorAttr(MaterialR.attr.colorPrimary, MaterialR.attr.colorOnSurface)
            b.unreadDot.background = ctx.roundedBg(dotColor, ctx.dpToPx(5).toFloat())
            b.unreadDot.visibility = if (entry.read) View.INVISIBLE else View.VISIBLE

            if (animateIds.remove(entry.id)) {
                b.root.fadeSlideIn(
                    delayMs = position.coerceAtMost(8) * 35L,
                    fromDp = 12f,
                    duration = 300L
                )
            }
        }

        private fun iconFor(category: AppActivityCategory): Int = when (category) {
            AppActivityCategory.BACKUP -> R.drawable.ic_backup
            AppActivityCategory.SCROBBLING -> R.drawable.ic_history
            AppActivityCategory.DJ_ANALYSIS -> R.drawable.ic_equalizer
            AppActivityCategory.METADATA -> R.drawable.ic_edit
            AppActivityCategory.MODELS -> R.drawable.ic_star
            AppActivityCategory.TASKS -> R.drawable.ic_dashboard
        }

        private fun isFailure(kind: AppActivityKind): Boolean = when (kind) {
            AppActivityKind.DJ_ANALYSIS_FAILED,
            AppActivityKind.ENRICHMENT_FAILED,
            AppActivityKind.ENRICHMENT_NO_MATCH,
            AppActivityKind.MODEL_DOWNLOAD_FAILED,
            AppActivityKind.TASK_FAILED,
            AppActivityKind.BACKUP_FAILED,
            AppActivityKind.SCROBBLE_FAILED -> true
            else -> false
        }

        class ViewHolder(val binding: ItemAppActivityBinding) :
            RecyclerView.ViewHolder(binding.root)
    }

    companion object {
        private const val MENU_PREFERENCES = 1001

        fun newIntent(context: android.content.Context) =
            android.content.Intent(context, AppActivityActivity::class.java)
    }
}
