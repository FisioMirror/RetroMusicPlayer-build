package code.name.monkey.retromusic.youtube

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.ListView
import android.widget.Spinner
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import code.name.monkey.retromusic.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Pantalla de búsqueda y descarga de música desde YouTube.
 *
 * Flujo:
 * 1. Usuario escribe una búsqueda (ej. "Queen Bohemian Rhapsody")
 * 2. Se muestran resultados con título, artista y duración (buscador NewPipe real)
 * 3. Usuario selecciona una canción y elige calidad de audio
 * 4. Se inicia la descarga en YouTubeDownloadService (foreground service, tipo dataSync)
 *
 * Todo se ejecuta en [lifecycleScope] con cancel automático al destruir la actividad.
 */
class YouTubeDownloadActivity : AppCompatActivity() {

    private lateinit var searchInput: EditText
    private lateinit var searchButton: Button
    private lateinit var resultsList: ListView
    private lateinit var qualitySpinner: Spinner
    private lateinit var downloadButton: Button
    private lateinit var statusText: TextView

    private val scope = CoroutineScope(Job() + Dispatchers.Main.immediate)
    private val searchProvider: YouTubeSearchProvider = NewPipeSearchProvider()

    private var lastResults: List<YouTubeSearchResult> = emptyList()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_youtube_download)

        searchInput = findViewById(R.id.yt_search_input)
        searchButton = findViewById(R.id.yt_search_button)
        resultsList = findViewById(R.id.yt_results_list)
        qualitySpinner = findViewById(R.id.yt_quality_spinner)
        downloadButton = findViewById(R.id.yt_download_button)
        statusText = findViewById(R.id.yt_status_text)

        // Calidades de audio (strings de strings_youtube.xml).
        val qualityLabels = AudioQuality.values().map { quality ->
            when (quality) {
                AudioQuality.BEST -> getString(R.string.yt_quality_best)
                AudioQuality.HIGH -> getString(R.string.yt_quality_high)
                AudioQuality.MEDIUM -> getString(R.string.yt_quality_medium)
                AudioQuality.LOW -> getString(R.string.yt_quality_low)
                AudioQuality.OPUS -> getString(R.string.yt_quality_opus)
            }
        }
        qualitySpinner.adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_dropdown_item,
            qualityLabels
        )

        // Accesibilidad del campo de búsqueda.
        searchInput.contentDescription = getString(R.string.yt_search_header)

        searchButton.setOnClickListener {
            val query = searchInput.text.toString()
            if (query.isNotBlank()) {
                scope.launch {
                    statusText.text = getString(R.string.yt_status_searching)
                    statusText.sendAccessibilityEvent(AccessibilityEvent.TYPE_ANNOUNCEMENT)
                    try {
                        lastResults = searchProvider.search(query, 20)
                        val titles = lastResults.map {
                            "${it.title} — ${it.artist} (${it.durationMs / 1000}s)"
                        }
                        resultsList.adapter = ArrayAdapter(
                            this@YouTubeDownloadActivity,
                            android.R.layout.simple_list_item_single_choice,
                            titles
                        )
                        statusText.text = getString(R.string.yt_status_results, lastResults.size)
                        statusText.sendAccessibilityEvent(AccessibilityEvent.TYPE_ANNOUNCEMENT)
                    } catch (e: Exception) {
                        lastResults = emptyList()
                        resultsList.adapter = null
                        statusText.text = getString(R.string.yt_error_search_failed)
                    }
                }
            }
        }

        downloadButton.setOnClickListener {
            val position = resultsList.checkedItemPosition
            if (position in 0 until lastResults.size) {
                val selected = lastResults[position]
                val quality = AudioQuality.values()[qualitySpinner.selectedItemPosition]
                val url = "https://www.youtube.com/watch?v=${selected.videoId}"

                val intent = Intent(this, YouTubeDownloadService::class.java).apply {
                    putExtra("url", url)
                    putExtra("quality", quality.name)
                    putExtra("title", selected.title)
                    putExtra("artist", selected.artist)
                }

                // startForegroundService (API 26+). En API < 26 startService es equivalente.
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    startForegroundService(intent)
                } else {
                    startService(intent)
                }

                statusText.text = getString(R.string.yt_status_downloading, selected.title)
            } else {
                statusText.text = getString(R.string.yt_status_select)
                statusText.sendAccessibilityEvent(AccessibilityEvent.TYPE_ANNOUNCEMENT)
            }
        }
    }

    override fun onDestroy() {
        scope.coroutineContext[Job]?.cancel()
        super.onDestroy()
    }

    companion object {
        fun start(context: Context) {
            context.startActivity(Intent(context, YouTubeDownloadActivity::class.java))
        }
    }
}
