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
import code.name.monkey.retromusic.repository.SongRepository
import code.name.monkey.retromusic.service.djia.HealthIssueActionPlanner
import code.name.monkey.retromusic.service.djia.LibraryHealthAnalyzer
import code.name.monkey.retromusic.util.filterPublicLibraryHealthSongs
import com.google.android.material.color.MaterialColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.android.ext.android.inject

/** DJ-D2 — scanner adicional de solo lectura, priorizado por severidad. */
class LibraryHealthActivity : AppCompatActivity() {

    private val songRepository by inject<SongRepository>()

    private lateinit var progressBar: ProgressBar
    private lateinit var tvStatus: TextView
    private lateinit var tvSummary: TextView
    private lateinit var containerIssues: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_library_health)

        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        supportActionBar?.title = getString(R.string.library_health_title)

        progressBar = findViewById(R.id.progress_health)
        tvStatus = findViewById(R.id.tv_health_status)
        tvSummary = findViewById(R.id.tv_health_summary)
        containerIssues = findViewById(R.id.container_health_issues)

        runAnalysis()
    }

    override fun onSupportNavigateUp(): Boolean {
        onBackPressed()
        return true
    }

    private fun runAnalysis() {
        progressBar.visibility = View.VISIBLE
        tvStatus.text = getString(R.string.library_health_scanning)
        tvSummary.text = ""
        containerIssues.removeAllViews()

        lifecycleScope.launch {
            try {
                val songs = withContext(Dispatchers.IO) {
                    filterPublicLibraryHealthSongs(songRepository.songs(), applicationContext)
                }
                val report = LibraryHealthAnalyzer.analyzeLibrary(applicationContext, songs)

                progressBar.visibility = View.GONE
                tvStatus.text = getString(R.string.library_health_done)
                tvSummary.text = getString(
                    R.string.library_health_summary,
                    report.totalSongs,
                    report.criticalCount,
                    report.warningCount,
                    report.infoCount
                ) + "\n" + getString(
                    R.string.library_health_score,
                    report.healthScore,
                    report.flags.songsWithIssues
                )
                val visibleIssues = report.issues.take(MAX_VISIBLE_ISSUES)
                showIssues(visibleIssues)
                if (visibleIssues.size < report.issues.size) {
                    containerIssues.addView(
                        TextView(this@LibraryHealthActivity).apply {
                            text = getString(R.string.library_health_limited, MAX_VISIBLE_ISSUES)
                            setPadding(dp(16), dp(16), dp(16), dp(16))
                        }
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                progressBar.visibility = View.GONE
                tvStatus.text = getString(R.string.library_health_analysis_error)
            }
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

            containerIssues.addView(card)
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    companion object {
        private const val MAX_VISIBLE_ISSUES = 200

        fun intent(context: Context): Intent =
            Intent(context, LibraryHealthActivity::class.java)
    }
}
