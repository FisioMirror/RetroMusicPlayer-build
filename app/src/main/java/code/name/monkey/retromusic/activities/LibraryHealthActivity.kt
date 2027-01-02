package code.name.monkey.retromusic.activities

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.View
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import code.name.monkey.retromusic.R
import code.name.monkey.retromusic.activities.tageditor.AbsTagEditorActivity
import code.name.monkey.retromusic.activities.tageditor.SongTagEditorActivity
import code.name.monkey.retromusic.service.djia.HealthIssueActionPlanner
import code.name.monkey.retromusic.service.djia.filterHealthIssues
import code.name.monkey.retromusic.service.djia.LibraryHealthAnalyzer
import code.name.monkey.retromusic.service.tasks.LibraryHealthTaskManager
import code.name.monkey.retromusic.service.tasks.TaskCenter
import code.name.monkey.retromusic.service.tasks.TaskKind
import com.google.android.material.color.MaterialColors
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.koin.android.ext.android.inject

/** DJ-D2 — scanner adicional de solo lectura, priorizado por severidad. */
class LibraryHealthActivity : AppCompatActivity() {

    private val taskManager by inject<LibraryHealthTaskManager>()
    private val taskCenter by inject<TaskCenter>()
    private val coverScan: Boolean get() = intent.getBooleanExtra(EXTRA_COVER_SCAN, false)

    private lateinit var progressBar: ProgressBar
    private lateinit var tvStatus: TextView
    private lateinit var tvSummary: TextView
    private lateinit var containerIssues: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_library_health)

        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        supportActionBar?.title = getString(
            if (coverScan) R.string.tag_tool_covers else R.string.library_health_title
        )

        progressBar = findViewById(R.id.progress_health)
        tvStatus = findViewById(R.id.tv_health_status)
        tvSummary = findViewById(R.id.tv_health_summary)
        containerIssues = findViewById(R.id.container_health_issues)

        observeAnalysis()
        lifecycleScope.launch {
            taskCenter.historyReady.first { it }
            if (
                taskManager.report.value == null &&
                taskManager.error.value == null &&
                !taskManager.interrupted.value &&
                !taskCenter.hasInterrupted(TaskKind.LIBRARY_HEALTH)
            ) {
                taskManager.start()
            }
        }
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
        lifecycleScope.launch {
            taskManager.interrupted.collect { interrupted ->
                if (interrupted) {
                    progressBar.visibility = View.GONE
                    tvStatus.text = getString(R.string.task_interrupted)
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
            containerIssues.addView(
                TextView(this@LibraryHealthActivity).apply {
                    text = getString(R.string.library_health_limited, MAX_VISIBLE_ISSUES)
                    setPadding(dp(16), dp(16), dp(16), dp(16))
                }
            )
        }
    }

    private fun showIssues(issues: List<LibraryHealthAnalyzer.HealthIssue>) {
        if (issues.isEmpty()) {
            containerIssues.addView(
                TextView(this).apply {
                    text = getString(R.string.library_health_no_issues)
                    setPadding(dp(16), dp(32), dp(16), dp(16))
                    textSize = 16f
                }
            )
            return
        }

        for (issue in issues) {
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(16), dp(12), dp(16), dp(12))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { setMargins(0, 0, 0, dp(8)) }
            }

            val severityLabel = when (issue.severity) {
                LibraryHealthAnalyzer.Severity.CRITICAL ->
                    getString(R.string.library_health_severity_critical)
                LibraryHealthAnalyzer.Severity.WARNING ->
                    getString(R.string.library_health_severity_warning)
                LibraryHealthAnalyzer.Severity.INFO ->
                    getString(R.string.library_health_severity_info)
            }
            val severityColorAttr = when (issue.severity) {
                LibraryHealthAnalyzer.Severity.CRITICAL ->
                    com.google.android.material.R.attr.colorError
                LibraryHealthAnalyzer.Severity.WARNING ->
                    com.google.android.material.R.attr.colorSecondary
                LibraryHealthAnalyzer.Severity.INFO ->
                    com.google.android.material.R.attr.colorPrimary
            }

            card.addView(
                TextView(this).apply {
                    text = severityLabel
                    textSize = 10f
                    setTextColor(
                        MaterialColors.getColor(
                            this@LibraryHealthActivity,
                            severityColorAttr,
                            Color.DKGRAY
                        )
                    )
                }
            )
            card.addView(
                TextView(this).apply {
                    text = "${issue.title} — ${issue.artist}"
                    setTypeface(typeface, android.graphics.Typeface.BOLD)
                    textSize = 14f
                }
            )
            card.addView(
                TextView(this).apply {
                    text = issue.detail
                    textSize = 12f
                }
            )

            // D5b: acciones recomendadas desde el planificador puro (sin navegar ni editar aquí).
            val plan = HealthIssueActionPlanner.planForIssue(issue)
            if (plan.actions.isNotEmpty()) {
                card.addView(
                    TextView(this).apply {
                        text = getString(R.string.library_health_actions) + ": " +
                            plan.actions.joinToString(" • ") { it.label }
                        textSize = 11f
                        setPadding(0, dp(4), 0, 0)
                        setTextColor(
                            MaterialColors.getColor(
                                this@LibraryHealthActivity,
                                com.google.android.material.R.attr.colorOnSurface,
                                Color.GRAY
                            )
                        )
                    }
                )
            }

            if (coverScan) {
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
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    companion object {
        const val EXTRA_COVER_SCAN = "cover_scan"
        private const val MAX_VISIBLE_ISSUES = 200

        fun intent(context: Context, coverScan: Boolean = false): Intent =
            Intent(context, LibraryHealthActivity::class.java).putExtra(EXTRA_COVER_SCAN, coverScan)
    }
}
