package code.name.monkey.retromusic.activities

import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.os.Bundle
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import code.name.monkey.retromusic.R
import code.name.monkey.retromusic.activities.tageditor.AbsTagEditorActivity
import code.name.monkey.retromusic.activities.tageditor.SongTagEditorActivity
import code.name.monkey.retromusic.extensions.applyHeroSurface
import code.name.monkey.retromusic.extensions.applyIconBadge
import code.name.monkey.retromusic.extensions.applyInsetPanel
import code.name.monkey.retromusic.extensions.applySectionCard
import code.name.monkey.retromusic.extensions.applyStatusChip
import code.name.monkey.retromusic.extensions.applyTileSurface
import code.name.monkey.retromusic.extensions.fadeSlideIn
import code.name.monkey.retromusic.extensions.popIn
import code.name.monkey.retromusic.extensions.retintPrimaryToAccent
import code.name.monkey.retromusic.extensions.uiPalette
import code.name.monkey.retromusic.extensions.uiTones
import code.name.monkey.retromusic.service.djia.HealthIssueActionPlanner
import code.name.monkey.retromusic.service.djia.LibraryHealthAnalyzer
import code.name.monkey.retromusic.service.djia.filterHealthIssues
import code.name.monkey.retromusic.service.tasks.LibraryHealthTaskManager
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.card.MaterialCardView
import kotlinx.coroutines.launch
import org.koin.android.ext.android.inject

/** DJ-D2 — scanner adicional de solo lectura, priorizado por severidad. */
class LibraryHealthActivity : AppCompatActivity() {

    private val taskManager by inject<LibraryHealthTaskManager>()
    private val coverScan: Boolean get() = intent.getBooleanExtra(EXTRA_COVER_SCAN, false)

    private lateinit var progressBar: ProgressBar
    private lateinit var tvStatus: TextView
    private lateinit var tvSummary: TextView
    private lateinit var containerIssues: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_library_health)

        setSupportActionBar(findViewById<MaterialToolbar>(R.id.toolbar))
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        val titleText = getString(
            if (coverScan) R.string.tag_tool_covers else R.string.library_health_title
        )
        supportActionBar?.title = titleText
        findViewById<TextView>(R.id.tv_health_hero_title).text = titleText

        progressBar = findViewById(R.id.progress_health)
        tvStatus = findViewById(R.id.tv_health_status)
        tvSummary = findViewById(R.id.tv_health_summary)
        containerIssues = findViewById(R.id.container_health_issues)
        setupUiPolish()

        observeAnalysis()
        if (taskManager.report.value == null && taskManager.error.value == null) {
            taskManager.start()
        }
    }

    /** Pase UI/UX 6: toolbar real, cabecera plana, estado y hallazgos en tarjetas del tema. */
    private fun setupUiPolish() {
        val p = uiPalette()
        val root = findViewById<View>(R.id.healthRoot)
        root.retintPrimaryToAccent()
        val hero = findViewById<MaterialCardView>(R.id.healthHero).apply {
            applyHeroSurface(24)
            fadeSlideIn(50L, 14f)
        }
        findViewById<ImageView>(R.id.healthHeroIcon).apply {
            applyIconBadge(0.18f, 14, filled = true)
            popIn(80L)
        }
        findViewById<MaterialCardView>(R.id.healthStatusCard).apply {
            applySectionCard(20, 0.04f)
            fadeSlideIn(120L, 12f)
        }
        progressBar.indeterminateTintList = ColorStateList.valueOf(p.accent)
        tvSummary.setTextColor(p.textSecondary)
        hero.contentDescription = null
    }

    override fun onSupportNavigateUp(): Boolean {
        onBackPressed()
        return true
    }

    private fun observeAnalysis() {
        progressBar.visibility = View.VISIBLE
        tvStatus.text = getString(R.string.library_health_scanning)
        tvSummary.text = ""
        containerIssues.removeAllViews()
        lifecycleScope.launch {
            taskManager.report.collect { report ->
                if (report != null) showReport(report)
            }
        }
        lifecycleScope.launch {
            taskManager.error.collect { error ->
                if (error != null) {
                    progressBar.visibility = View.GONE
                    tvStatus.text = error
                }
            }
        }
        taskManager.report.value?.let(::showReport)
        taskManager.error.value?.let { error ->
            progressBar.visibility = View.GONE
            tvStatus.text = error
        }
    }

    private fun showReport(report: LibraryHealthAnalyzer.HealthReport) {
        progressBar.visibility = View.GONE
        tvStatus.text = getString(R.string.library_health_done)
        val filteredIssues = filterHealthIssues(report.issues, coverScan)
        tvSummary.text = getString(
            R.string.library_health_summary,
            report.totalSongs,
            filteredIssues.count { it.severity == LibraryHealthAnalyzer.Severity.CRITICAL },
            filteredIssues.count { it.severity == LibraryHealthAnalyzer.Severity.WARNING },
            filteredIssues.count { it.severity == LibraryHealthAnalyzer.Severity.INFO }
        ) + "\n" + getString(
            R.string.library_health_score,
            report.healthScore,
            report.flags.songsWithIssues
        )
        containerIssues.removeAllViews()
        val visibleIssues = filteredIssues.take(MAX_VISIBLE_ISSUES)
        showIssues(visibleIssues)
        if (visibleIssues.size < filteredIssues.size) {
            containerIssues.addView(noteView(getString(R.string.library_health_limited, MAX_VISIBLE_ISSUES)))
        }
    }

    private fun showIssues(issues: List<LibraryHealthAnalyzer.HealthIssue>) {
        if (issues.isEmpty()) {
            containerIssues.addView(noteView(getString(R.string.library_health_no_issues)))
            return
        }

        val p = uiPalette()
        val tones = uiTones()
        issues.forEachIndexed { index, issue ->
            val severityLabel = when (issue.severity) {
                LibraryHealthAnalyzer.Severity.CRITICAL ->
                    getString(R.string.library_health_severity_critical)
                LibraryHealthAnalyzer.Severity.WARNING ->
                    getString(R.string.library_health_severity_warning)
                LibraryHealthAnalyzer.Severity.INFO ->
                    getString(R.string.library_health_severity_info)
            }
            val severityColor = when (issue.severity) {
                LibraryHealthAnalyzer.Severity.CRITICAL -> tones.error
                LibraryHealthAnalyzer.Severity.WARNING -> tones.warn
                LibraryHealthAnalyzer.Severity.INFO -> tones.info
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
            content.addView(
                TextView(this).apply {
                    text = severityLabel
                    textSize = 11f
                    letterSpacing = 0.06f
                    setTypeface(typeface, Typeface.BOLD)
                    applyStatusChip(severityColor)
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    )
                }
            )
            content.addView(
                TextView(this).apply {
                    text = "${issue.title} — ${issue.artist}"
                    setTypeface(typeface, Typeface.BOLD)
                    textSize = 15f
                    setTextColor(p.textPrimary)
                    setPadding(0, dp(8), 0, 0)
                }
            )
            content.addView(
                TextView(this).apply {
                    text = issue.detail
                    textSize = 13f
                    setTextColor(p.textSecondary)
                    setPadding(0, dp(2), 0, 0)
                }
            )

            // D5b: acciones recomendadas desde el planificador puro (sin navegar ni editar aquí).
            val plan = HealthIssueActionPlanner.planForIssue(issue)
            if (plan.actions.isNotEmpty()) {
                content.addView(
                    TextView(this).apply {
                        text = getString(R.string.library_health_actions) + ": " +
                            plan.actions.joinToString(" • ") { it.label }
                        textSize = 12f
                        setPadding(0, dp(6), 0, 0)
                        setTextColor(p.accentText)
                    }
                )
            }

            card.addView(content)
            if (coverScan) {
                card.isClickable = true
                card.isFocusable = true
                card.contentDescription = getString(R.string.tag_tool_edit_issue, issue.title)
                card.setOnClickListener {
                    startActivity(
                        Intent(this@LibraryHealthActivity, SongTagEditorActivity::class.java).apply {
                            putExtra(AbsTagEditorActivity.EXTRA_ID, issue.songId)
                        }
                    )
                }
            }
            containerIssues.addView(card)
            if (index < STAGGER_LIMIT) {
                card.fadeSlideIn(index * 26L, 10f)
            }
        }
    }

    /** Nota o estado vacío en una ranura sobria, alineado al lenguaje del resto de la pantalla. */
    private fun noteView(message: String): TextView {
        val p = uiPalette()
        return TextView(this).apply {
            text = message
            textSize = 14f
            gravity = android.view.Gravity.CENTER
            setTextColor(p.textSecondary)
            setLineSpacing(0f, 1.15f)
            setPadding(dp(16), dp(18), dp(16), dp(18))
            applyInsetPanel(16)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8) }
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    companion object {
        const val EXTRA_COVER_SCAN = "cover_scan"
        private const val MAX_VISIBLE_ISSUES = 200
        private const val STAGGER_LIMIT = 12

        fun intent(context: Context, coverScan: Boolean = false): Intent =
            Intent(context, LibraryHealthActivity::class.java).putExtra(EXTRA_COVER_SCAN, coverScan)
    }
}
