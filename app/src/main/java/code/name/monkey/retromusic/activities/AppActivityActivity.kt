/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.activities

import android.content.res.ColorStateList
import android.graphics.Typeface
import java.util.Calendar
import android.os.Bundle
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import android.widget.Toast
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.RecyclerView
import code.name.monkey.retromusic.R
import code.name.monkey.retromusic.databinding.ActivityAppActivityBinding
import code.name.monkey.retromusic.databinding.ItemAppActivityBinding
import code.name.monkey.appthemehelper.util.ToolbarContentTintHelper
import code.name.monkey.retromusic.activities.base.AbsThemeActivity
import code.name.monkey.retromusic.databinding.ItemUi2SectionHeaderBinding
import code.name.monkey.retromusic.extensions.UiTones
import code.name.monkey.retromusic.extensions.blendToward
import code.name.monkey.retromusic.extensions.applyHeroSurface
import code.name.monkey.retromusic.extensions.applyStatusChip
import code.name.monkey.retromusic.extensions.applyTileSurface
import code.name.monkey.retromusic.extensions.breathe
import code.name.monkey.retromusic.extensions.countUp
import code.name.monkey.retromusic.extensions.hapticConfirm
import code.name.monkey.retromusic.extensions.stopBreathing
import code.name.monkey.retromusic.extensions.uiPalette
import code.name.monkey.retromusic.extensions.withAlphaF
import com.google.android.material.chip.Chip
import code.name.monkey.retromusic.extensions.colorButtons
import code.name.monkey.retromusic.extensions.hapticTick
import code.name.monkey.retromusic.extensions.dpToPx
import code.name.monkey.retromusic.extensions.fadeSlideIn
import code.name.monkey.retromusic.extensions.installPressSpring
import code.name.monkey.retromusic.extensions.installPressHighlight
import code.name.monkey.retromusic.extensions.installUi2ItemAnimator
import code.name.monkey.retromusic.extensions.motionEnabled
import code.name.monkey.retromusic.extensions.springAnimate
import code.name.monkey.retromusic.extensions.Ui2Spring
import code.name.monkey.retromusic.extensions.popIn
import code.name.monkey.retromusic.extensions.roundedBg
import code.name.monkey.retromusic.repository.AppActivityCategory
import code.name.monkey.retromusic.repository.AppActivityEntry
import code.name.monkey.retromusic.repository.AppActivityKind
import code.name.monkey.retromusic.repository.AppActivityRepository
import code.name.monkey.retromusic.repository.category
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.launch
import org.koin.android.ext.android.inject
import java.io.IOException

/**
 * Bandeja de actividad (UX1), rediseño UI Parte 2.
 * - Hero plano con contador animado de no leídas y punto "en vivo" que respira.
 * - Filtros por chip: Todo, Sin leer y una categoría por cada una con eventos.
 * - Lista agrupada por día (Hoy / Ayer / Esta semana / Anteriores) con entrada escalonada.
 * - Íconos tonales por categoría; errores en tono de error sobrio; chip de estado.
 * La lógica del repositorio no cambia.
 */
class AppActivityActivity : AbsThemeActivity() {
    private lateinit var binding: ActivityAppActivityBinding
    private val activityRepository by inject<AppActivityRepository>()
    private val adapter = ActivityEntryAdapter()
    private var allEntries: List<AppActivityEntry> = emptyList()
    private var filter: Filter = Filter.All
    private var firstLoad = true

    private sealed class Filter {
        object All : Filter()
        object Unread : Filter()
        data class Category(val category: AppActivityCategory) : Filter()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityAppActivityBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        supportActionBar?.title = getString(R.string.ux1_activity_title)
        ToolbarContentTintHelper.colorBackButton(binding.toolbar)
        binding.toolbar.setNavigationOnClickListener { finish() }
        binding.listActivity.adapter = adapter
        binding.listActivity.installUi2ItemAnimator()
        adapter.onEntryClick = { entry -> if (!entry.read) setEntryRead(entry, true) }
        adapter.onEntryLongClick = { anchor, entry -> showEntryMenu(anchor, entry) }
        installSwipeGestures()
        binding.activitySkeleton.visibility = View.VISIBLE
        binding.btnMarkRead.setOnClickListener { markAllRead() }
        binding.btnClear.setOnClickListener { confirmClear() }
        setupUiPolish()
        refresh()
    }

    override fun onDestroy() {
        if (::binding.isInitialized) binding.heroLiveDot.stopBreathing()
        super.onDestroy()
    }

    private fun setupUiPolish() {
        val p = uiPalette()
        binding.activityHero.applyHeroSurface(24)
        binding.heroOverline.setTextColor(p.accent)
        binding.activityHeroIcon.background = roundedBg(p.accent, dpToPx(28).toFloat())
        binding.activityHeroIcon.setColorFilter(p.onAccent)
        binding.heroLiveDot.background = roundedBg(UiTones.ERROR, dpToPx(5).toFloat())
        binding.emptyIcon.background = roundedBg(p.tintStrong, dpToPx(36).toFloat())
        binding.emptyIcon.setColorFilter(p.accent)
        binding.activityHeroIcon.popIn(80L)
        binding.btnMarkRead.fadeSlideIn(120L, 12f)
        binding.btnClear.fadeSlideIn(160L, 12f)
        binding.btnMarkRead.installPressSpring()
        binding.btnClear.installPressSpring()
        val tint = ColorStateList.valueOf(p.accent)
        binding.btnMarkRead.setTextColor(tint)
        binding.btnMarkRead.iconTint = tint
        binding.btnClear.setTextColor(ColorStateList.valueOf(p.textSecondary))
        binding.btnClear.iconTint = ColorStateList.valueOf(p.textSecondary)
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menu.add(0, MENU_PREFERENCES, 0, R.string.ux1_activity_preferences)
            .setIcon(R.drawable.ic_settings)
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
                allEntries = entries
                val unread = entries.count { !it.read }
                binding.btnMarkRead.isEnabled = unread > 0
                binding.btnClear.isEnabled = entries.isNotEmpty()
                binding.btnMarkRead.alpha = if (unread > 0) 1f else 0.4f
                binding.btnClear.alpha = if (entries.isNotEmpty()) 1f else 0.4f
                hideSkeleton()
                bindHero(entries.size, unread)
                rebuildFilters()
                applyFilter()
            } catch (e: IOException) {
                hideSkeleton()
                allEntries = emptyList()
                adapter.submit(emptyList(), animate = false)
                showEmpty(getString(R.string.ux1_activity_load_error), "")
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

    /** El esqueleto se funde y la lista entra con resorte (sin salto de contenido). */
    private fun hideSkeleton() {
        val sk = binding.activitySkeleton
        if (sk.visibility != View.VISIBLE) return
        sk.springAnimate(Ui2Spring.DEFAULT_EFFECTS) {
            alpha(0f)
            withEndAction { sk.visibility = View.GONE; sk.alpha = 1f }
        }
    }

    private fun bindHero(total: Int, unread: Int) {
        if (firstLoad) binding.heroUnreadNumber.countUp(unread.toLong(), duration = 700L, delayMs = 120L)
        else binding.heroUnreadNumber.text = unread.toString()
        firstLoad = false
        binding.heroUnreadLabel.text = getString(
            if (unread > 0) R.string.ui2_activity_unread_label else R.string.ui2_activity_all_read
        )
        binding.heroUnreadNumber.visibility = if (unread > 0) View.VISIBLE else View.GONE
        binding.tvActivityCount.visibility = if (total == 0) View.GONE else View.VISIBLE
        binding.tvActivityCount.text = getString(R.string.ux1_activity_count, total, unread)
        if (unread > 0) {
            binding.heroLiveDot.visibility = View.VISIBLE
            binding.heroLiveDot.breathe(0.35f, 1800L)
        } else {
            binding.heroLiveDot.stopBreathing()
            binding.heroLiveDot.visibility = View.GONE
        }
    }

    private fun rebuildFilters() {
        val group = binding.filterChips
        group.setOnCheckedStateChangeListener(null)
        group.removeAllViews()
        val p = uiPalette()
        val present = allEntries.map { it.kind.category() }.toSet()
        val options = buildList {
            add(Filter.All to getString(R.string.ui2_filter_all))
            add(Filter.Unread to getString(R.string.ui2_filter_unread))
            AppActivityCategory.entries.filter { it in present }.forEach {
                add(Filter.Category(it) to getString(categoryTitleRes(it)))
            }
        }
        if (options.none { it.first == filter }) filter = Filter.All
        val states = arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf())
        options.forEach { (option, label) ->
            val chip = Chip(this).apply {
                id = View.generateViewId()
                text = label
                isCheckable = true
                isCheckedIconVisible = false
                chipStrokeWidth = 0f
                chipBackgroundColor = ColorStateList(states, intArrayOf(p.accent, p.tint))
                setTextColor(ColorStateList(states, intArrayOf(p.onAccent, p.textPrimary)))
                if (option is Filter.Category) {
                    chipIcon = androidx.core.content.ContextCompat.getDrawable(context, iconForCategory(option.category))
                    chipIconTint = ColorStateList(states, intArrayOf(p.onAccent, p.accent))
                    isChipIconVisible = true
                }
                tag = option
                isChecked = option == filter
            }
            group.addView(chip)
        }
        group.setOnCheckedStateChangeListener { g, ids ->
            val chip = ids.firstOrNull()?.let { g.findViewById<Chip>(it) } ?: return@setOnCheckedStateChangeListener
            val selected = chip.tag as? Filter ?: return@setOnCheckedStateChangeListener
            if (selected != filter) {
                filter = selected
                chip.hapticTick()
                applyFilter()
            }
        }
    }

    private fun applyFilter() {
        val filtered = when (val f = filter) {
            Filter.All -> allEntries
            Filter.Unread -> allEntries.filter { !it.read }
            is Filter.Category -> allEntries.filter { it.kind.category() == f.category }
        }
        adapter.submit(filtered, animate = true)
        if (filtered.isEmpty()) {
            when {
                allEntries.isEmpty() -> showEmpty(
                    getString(R.string.ux1_activity_empty),
                    getString(R.string.ux1_activity_empty_subtitle)
                )
                filter == Filter.Unread -> showEmpty(getString(R.string.ui2_activity_unread_empty), "")
                else -> showEmpty(
                    getString(R.string.ui2_activity_filter_empty),
                    getString(R.string.ui2_activity_filter_empty_hint)
                )
            }
        } else {
            binding.emptyState.visibility = View.GONE
            binding.listActivity.visibility = View.VISIBLE
        }
    }

    private fun showEmpty(title: String, hint: String) {
        binding.tvEmpty.text = title
        binding.tvEmptyHint.text = hint
        binding.tvEmptyHint.visibility = if (hint.isBlank()) View.GONE else View.VISIBLE
        binding.listActivity.visibility = View.GONE
        if (binding.emptyState.visibility != View.VISIBLE) {
            binding.emptyState.visibility = View.VISIBLE
            binding.emptyIcon.popIn(60L)
            binding.tvEmpty.fadeSlideIn(120L, 10f)
        }
    }

    // ── Gestos por entrada (estilo bandeja de correo / notificaciones de Apple Music) ──

    private fun setEntryRead(entry: AppActivityEntry, read: Boolean) {
        lifecycleScope.launch {
            runCatching { activityRepository.setRead(entry.id, read) }
            refresh()
        }
    }

    private fun deleteEntry(entry: AppActivityEntry) {
        lifecycleScope.launch {
            val removed = runCatching { activityRepository.delete(entry.id) }.getOrNull()
            refresh()
            if (removed != null) {
                com.google.android.material.snackbar.Snackbar
                    .make(binding.root, R.string.ui2_activity_deleted, com.google.android.material.snackbar.Snackbar.LENGTH_LONG)
                    .setAction(R.string.ui2_activity_undo) {
                        lifecycleScope.launch {
                            runCatching { activityRepository.restore(removed) }
                            refresh()
                        }
                    }
                    .setActionTextColor(uiPalette().accent)
                    .show()
            }
        }
    }

    /** Menú accesible (TalkBack / pulsación larga) con las mismas acciones que los gestos. */
    private fun showEntryMenu(anchor: View, entry: AppActivityEntry) {
        anchor.hapticTick()
        val popup = androidx.appcompat.widget.PopupMenu(this, anchor)
        popup.menu.add(0, 1, 0, if (entry.read) R.string.ui2_activity_mark_unread else R.string.ui2_activity_mark_read)
        popup.menu.add(0, 2, 1, R.string.ui2_activity_delete)
        popup.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                1 -> setEntryRead(entry, !entry.read)
                2 -> deleteEntry(entry)
            }
            true
        }
        popup.show()
    }

    private fun installSwipeGestures() {
        val p = uiPalette()
        val d = resources.displayMetrics.density
        val readIcon = androidx.core.content.ContextCompat.getDrawable(this, R.drawable.ic_check_circle)?.mutate()
        val deleteIcon = androidx.core.content.ContextCompat.getDrawable(this, R.drawable.ic_delete)?.mutate()
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        val rect = android.graphics.RectF()
        var armed = false
        val callback = object : androidx.recyclerview.widget.ItemTouchHelper.SimpleCallback(
            0, androidx.recyclerview.widget.ItemTouchHelper.LEFT or androidx.recyclerview.widget.ItemTouchHelper.RIGHT
        ) {
            override fun getSwipeDirs(rv: RecyclerView, vh: RecyclerView.ViewHolder): Int =
                if (adapter.entryAt(vh.bindingAdapterPosition) == null) 0 else super.getSwipeDirs(rv, vh)

            override fun onMove(rv: RecyclerView, vh: RecyclerView.ViewHolder, target: RecyclerView.ViewHolder) = false

            override fun getSwipeThreshold(vh: RecyclerView.ViewHolder): Float = 0.35f

            override fun onSwiped(vh: RecyclerView.ViewHolder, direction: Int) {
                val entry = adapter.entryAt(vh.bindingAdapterPosition) ?: return
                vh.itemView.hapticConfirm()
                if (direction == androidx.recyclerview.widget.ItemTouchHelper.RIGHT) setEntryRead(entry, !entry.read)
                else deleteEntry(entry)
            }

            override fun onChildDraw(
                c: android.graphics.Canvas, rv: RecyclerView, vh: RecyclerView.ViewHolder,
                dX: Float, dY: Float, actionState: Int, isCurrentlyActive: Boolean
            ) {
                val v = vh.itemView
                if (dX != 0f) {
                    val right = dX > 0
                    val progress = (kotlin.math.abs(dX) / (v.width * 0.35f)).coerceIn(0f, 1f)
                    // Fondo plano: se intensifica al acercarse al umbral (sin degradado).
                    val base = if (right) p.accent else UiTones.ERROR
                    paint.color = p.surface.blendToward(base, 0.18f + 0.62f * progress)
                    val inset = 4f * d
                    rect.set(v.left + inset, v.top + inset, v.right - inset, v.bottom - inset)
                    c.drawRoundRect(rect, 18f * d, 18f * d, paint)
                    val icon = if (right) readIcon else deleteIcon
                    icon?.let {
                        val size = (24f * d * (0.8f + 0.25f * progress)).toInt()
                        val cy = (v.top + v.bottom) / 2
                        val margin = (24f * d).toInt()
                        val left = if (right) v.left + margin else v.right - margin - size
                        it.setBounds(left, cy - size / 2, left + size, cy + size / 2)
                        it.setTint(if (progress >= 1f) p.onAccent.let { on ->
                            if (right) on else android.graphics.Color.WHITE
                        } else base)
                        it.alpha = (120 + 135 * progress).toInt()
                        it.draw(c)
                    }
                    // Un "tic" háptico al cruzar el umbral, como en Mail / Gmail.
                    val nowArmed = progress >= 1f
                    if (isCurrentlyActive && nowArmed != armed) {
                        armed = nowArmed
                        if (nowArmed) v.hapticTick()
                    }
                }
                super.onChildDraw(c, rv, vh, dX, dY, actionState, isCurrentlyActive)
            }

            override fun clearView(rv: RecyclerView, vh: RecyclerView.ViewHolder) {
                armed = false
                super.clearView(rv, vh)
            }
        }
        androidx.recyclerview.widget.ItemTouchHelper(callback).attachToRecyclerView(binding.listActivity)
        binding.listActivity.contentDescription = getString(R.string.ui2_activity_swipe_hint)
    }

    private fun markAllRead() {
        binding.btnMarkRead.hapticConfirm()
        lifecycleScope.launch {
            try {
                activityRepository.markAllRead()
                refresh()
                Toast.makeText(this@AppActivityActivity, R.string.ui2_activity_marked_read, Toast.LENGTH_SHORT).show()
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
                        Toast.makeText(this@AppActivityActivity, R.string.ui2_activity_cleared, Toast.LENGTH_SHORT).show()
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

    /** Ítems de la lista: encabezado de día o evento. */
    private sealed class Row {
        data class Header(val titleRes: Int) : Row()
        data class Item(val entry: AppActivityEntry) : Row()
    }

    private class ActivityEntryAdapter : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        private val rows = mutableListOf<Row>()
        private val animatePositions = HashSet<Int>()
        var onEntryClick: ((AppActivityEntry) -> Unit)? = null
        var onEntryLongClick: ((View, AppActivityEntry) -> Unit)? = null

        fun entryAt(position: Int): AppActivityEntry? = (rows.getOrNull(position) as? Row.Item)?.entry

        fun submit(newEntries: List<AppActivityEntry>, animate: Boolean) {
            rows.clear()
            animatePositions.clear()
            var lastSection = -1
            newEntries.sortedByDescending { it.createdAt }.forEach { entry ->
                val section = sectionFor(entry.createdAt)
                if (section != lastSection) {
                    rows += Row.Header(section)
                    lastSection = section
                }
                rows += Row.Item(entry)
            }
            if (animate) animatePositions.addAll(rows.indices.take(14))
            notifyDataSetChanged()
        }

        private fun sectionFor(createdAt: Long): Int {
            val today = Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            }.timeInMillis
            val day = 24L * 60 * 60 * 1000
            return when {
                createdAt >= today -> R.string.ui2_section_today
                createdAt >= today - day -> R.string.ui2_section_yesterday
                createdAt >= today - 6 * day -> R.string.ui2_section_week
                else -> R.string.ui2_section_older
            }
        }

        override fun getItemCount(): Int = rows.size

        override fun getItemViewType(position: Int): Int =
            if (rows[position] is Row.Header) TYPE_HEADER else TYPE_ITEM

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            val inflater = LayoutInflater.from(parent.context)
            return if (viewType == TYPE_HEADER) {
                HeaderHolder(ItemUi2SectionHeaderBinding.inflate(inflater, parent, false))
            } else {
                ViewHolder(ItemAppActivityBinding.inflate(inflater, parent, false)).also {
                    it.itemView.installPressHighlight()
                }
            }
        }

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            val ctx = holder.itemView.context
            val p = ctx.uiPalette()
            when (val row = rows[position]) {
                is Row.Header -> {
                    val h = holder as HeaderHolder
                    h.binding.sectionTitle.setText(row.titleRes)
                    h.binding.sectionTitle.setTextColor(p.accent)
                }
                is Row.Item -> {
                    bindEntry(holder as ViewHolder, row.entry, p)
                    holder.itemView.setOnClickListener { onEntryClick?.invoke(row.entry) }
                    holder.itemView.setOnLongClickListener { v ->
                        onEntryLongClick?.invoke(v, row.entry); onEntryLongClick != null
                    }
                }
            }
            if (animatePositions.remove(position)) {
                holder.itemView.springEnter(position)
            }
        }

        private fun bindEntry(holder: ViewHolder, entry: AppActivityEntry, p: code.name.monkey.retromusic.extensions.UiPalette) {
            val display = present(entry)
            val time = formatRelativeTimestamp(entry.createdAt)
            val ctx = holder.itemView.context
            val b = holder.binding
            val title = display.customTitle?.takeIf { it.isNotBlank() } ?: ctx.getString(display.titleRes)
            val detail = display.customDetail?.takeIf { it.isNotBlank() } ?: ctx.getString(display.detailRes)
            b.entryTitle.text = title
            b.entryDetail.text = detail
            b.entryTime.text = time
            b.entryTitle.setTypeface(
                b.entryTitle.typeface,
                if (entry.read) Typeface.NORMAL else Typeface.BOLD
            )
            b.entryRoot.applyTileSurface(18)
            if (!entry.read) {
                b.entryRoot.background = ctx.roundedBg(
                    p.tint, ctx.dpToPx(18).toFloat(), ctx.dpToPx(1), p.accent.withAlphaF(0.18f)
                )
            }

            val category = entry.kind.category()
            b.entryIcon.setImageResource(iconForCategory(category))
            val failed = isFailure(entry.kind)
            val cancelled = entry.kind == AppActivityKind.TASK_CANCELLED
            val tone = when {
                failed -> UiTones.ERROR
                cancelled -> p.textSecondary
                else -> p.accent
            }
            b.entryIcon.background = ctx.roundedBg(tone.withAlphaF(0.16f), ctx.dpToPx(14).toFloat())
            b.entryIcon.setColorFilter(tone)

            val badgeText = when {
                failed -> R.string.ui2_activity_failed
                cancelled -> R.string.ui2_activity_cancelled
                entry.read -> R.string.ux1_activity_read
                else -> R.string.ux1_activity_unread
            }
            b.entryBadge.setText(badgeText)
            b.entryBadge.applyStatusChip(
                when {
                    failed -> UiTones.ERROR
                    cancelled || entry.read -> p.textSecondary
                    else -> p.accent
                }
            )

            b.unreadDot.background = ctx.roundedBg(p.accent, ctx.dpToPx(5).toFloat())
            b.unreadDot.visibility = if (entry.read) View.INVISIBLE else View.VISIBLE
            b.root.contentDescription = ctx.getString(
                R.string.ui2_activity_entry_description,
                title, detail, time, ctx.getString(badgeText)
            )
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

        class HeaderHolder(val binding: ItemUi2SectionHeaderBinding) :
            RecyclerView.ViewHolder(binding.root)

        companion object {
            private const val TYPE_HEADER = 0
            private const val TYPE_ITEM = 1
        }
    }

    companion object {
        private const val MENU_PREFERENCES = 1001

        fun newIntent(context: android.content.Context) =
            android.content.Intent(context, AppActivityActivity::class.java)
    }
}

internal fun iconForCategory(category: AppActivityCategory): Int = when (category) {
    AppActivityCategory.BACKUP -> R.drawable.ic_backup
    AppActivityCategory.SCROBBLING -> R.drawable.ic_history
    AppActivityCategory.DJ_ANALYSIS -> R.drawable.ic_equalizer
    AppActivityCategory.METADATA -> R.drawable.ic_edit
    AppActivityCategory.MODELS -> R.drawable.ic_star
    AppActivityCategory.TASKS -> R.drawable.ic_dashboard
}


/** Entrada de fila con resorte espacial M3 (sube 14 dp, escala 0,98 → 1) en cascada. */
private fun View.springEnter(position: Int) {
    if (!context.motionEnabled()) return
    alpha = 0f
    translationY = 14f * resources.displayMetrics.density
    scaleX = 0.98f
    scaleY = 0.98f
    springAnimate(Ui2Spring.DEFAULT_SPATIAL, position.coerceAtMost(10) * 30L) {
        alpha(1f); translationY(0f); scaleX(1f); scaleY(1f)
    }
}
