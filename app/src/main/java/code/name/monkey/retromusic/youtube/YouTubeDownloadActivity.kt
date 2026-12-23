package code.name.monkey.retromusic.youtube

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.ListView
import android.widget.Spinner
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import code.name.monkey.retromusic.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Pantalla principal del PoC de descarga de YouTube.
 *
 * Flujo:
 * 1. Usuario escribe una búsqueda (ej. "Queen Bohemian Rhapsody")
 * 2. Se muestran resultados con título, artista y duración
 * 3. Usuario selecciona una canción y elige calidad de audio
 * 4. Se inicia la descarga en YouTubeDownloadService
 */
class YouTubeDownloadActivity : AppCompatActivity() {

    private lateinit var searchInput: EditText
    private lateinit var searchButton: Button
    private lateinit var resultsList: ListView
    private lateinit var qualitySpinner: Spinner
    private lateinit var downloadButton: Button
    private lateinit var statusText: TextView

    private val scope = CoroutineScope(Dispatchers.Main)
    private val searchProvider = NewPipeSearchProvider() // TODO: cambiar a implementación real cuando se agregue la dependencia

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

        // Llenar spinner de calidades
        val qualities = AudioQuality.values().map { it.label }
        qualitySpinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, qualities)

        searchButton.setOnClickListener {
            val query = searchInput.text.toString()
            if (query.isNotBlank()) {
                scope.launch {
                    statusText.text = "Buscando…"
                    lastResults = searchProvider.search(query, 20)
                    val titles = lastResults.map { "${it.title} — ${it.artist} (${it.durationMs / 1000}s)" }
                    resultsList.adapter = ArrayAdapter(this@YouTubeDownloadActivity, android.R.layout.simple_list_item_1, titles)
                    statusText.text = "${lastResults.size} resultados"
                }
            }
        }

        downloadButton.setOnClickListener {
            val position = resultsList.checkedItemPosition
            if (position >= 0 && position < lastResults.size) {
                val selected = lastResults[position]
                val quality = AudioQuality.values()[qualitySpinner.selectedItemPosition]
                val url = "https://www.youtube.com/watch?v=${selected.videoId}"

                val intent = Intent(this, YouTubeDownloadService::class.java)
                intent.putExtra("url", url)
                intent.putExtra("quality", quality.name)
                startService(intent)

                statusText.text = "Descargando: ${selected.title}"
            } else {
                statusText.text = "Seleccioná una canción de la lista"
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
    }

    companion object {
        fun start(context: Context) {
            context.startActivity(Intent(context, YouTubeDownloadActivity::class.java))
        }
    }
}
