package code.name.monkey.retromusic.activities

import android.content.Intent
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import code.name.monkey.retromusic.R
import code.name.monkey.retromusic.databinding.ActivityReleaseRadarBinding
import code.name.monkey.retromusic.repository.ReleaseRadarRepository
import code.name.monkey.retromusic.service.metadata.ReleaseRadarPlanner
import code.name.monkey.retromusic.service.metadata.ReleaseRadarRelease
import code.name.monkey.retromusic.service.metadata.ReleaseRadarResult
import code.name.monkey.retromusic.util.PreferenceUtil
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.koin.android.ext.android.inject

class ReleaseRadarActivity : AppCompatActivity() {
    private lateinit var binding: ActivityReleaseRadarBinding
    private val repository by inject<ReleaseRadarRepository>()
    private val artists = mutableListOf<String>()
    private val selectedArtists = linkedSetOf<String>()
    private var searchJob: Job? = null
    private var busy = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityReleaseRadarBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        binding.toolbar.setNavigationOnClickListener { finish() }

        binding.releaseRadarEnabled.isChecked = PreferenceUtil.releaseRadarEnabled
        binding.releaseRadarEnabled.setOnCheckedChangeListener { _, checked ->
            PreferenceUtil.releaseRadarEnabled = checked
            binding.containerReleaseRadarResults.removeAllViews()
            updateStatus()
        }
        binding.btnReleaseRadarArtists.setOnClickListener { showArtistPicker() }
        binding.btnReleaseRadarSearch.setOnClickListener { confirmSearch() }
        updateArtistButton()
        updateStatus()
        loadArtists()
    }

    private fun loadArtists() {
        setBusy(true)
        binding.tvReleaseRadarStatus.setText(R.string.release_radar_loading_artists)
        lifecycleScope.launch {
            try {
                val loaded = repository.loadArtists()
                artists.clear()
                artists.addAll(loaded)
                selectedArtists.retainAll(artists)
                if (selectedArtists.isEmpty()) selectedArtists += artists.take(1)
                setBusy(false)
                updateArtistButton()
                updateStatus()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                setBusy(false)
                binding.tvReleaseRadarStatus.setText(R.string.release_radar_error)
            }
        }
    }

    private fun showArtistPicker() {
        if (artists.isEmpty() || busy) return
        val checked = BooleanArray(artists.size) { selectedArtists.contains(artists[it]) }
        val pending = selectedArtists.toMutableSet()
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.release_radar_select_artists)
            .setMultiChoiceItems(artists.toTypedArray(), checked) { _, which, isChecked ->
                val artist = artists[which]
                if (isChecked) {
                    if (pending.size >= ReleaseRadarPlanner.MAX_ARTISTS && artist !in pending) {
                        checked[which] = false
                        return@setMultiChoiceItems
                    }
                    pending += artist
                } else {
                    pending -= artist
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                selectedArtists.clear()
                selectedArtists.addAll(pending)
                binding.containerReleaseRadarResults.removeAllViews()
                updateArtistButton()
                updateStatus()
            }
            .show()
    }

    private fun confirmSearch() {
        if (busy) return
        if (!PreferenceUtil.releaseRadarEnabled) {
            binding.tvReleaseRadarStatus.setText(R.string.release_radar_opt_in_required)
            return
        }
        if (!PreferenceUtil.networkMetadataEnabled) {
            binding.tvReleaseRadarStatus.setText(R.string.release_radar_network_disabled)
            return
        }
        if (selectedArtists.isEmpty()) {
            binding.tvReleaseRadarStatus.setText(R.string.release_radar_select_required)
            return
        }
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.release_radar_confirm_title)
            .setMessage(
                resources.getQuantityString(
                    R.plurals.release_radar_confirm_message,
                    selectedArtists.size,
                    selectedArtists.size
                )
            )
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.release_radar_confirm) { _, _ -> search() }
            .show()
    }

    private fun search() {
        setBusy(true)
        binding.containerReleaseRadarResults.removeAllViews()
        binding.tvReleaseRadarStatus.setText(R.string.release_radar_searching)
        searchJob = lifecycleScope.launch {
            try {
                val result = repository.search(selectedArtists.toList())
                setBusy(false)
                showResult(result)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                setBusy(false)
                binding.tvReleaseRadarStatus.setText(R.string.release_radar_error)
            }
        }
    }

    private fun showResult(result: ReleaseRadarResult) {
        binding.containerReleaseRadarResults.removeAllViews()
        if (result.releases.isEmpty()) {
            binding.tvReleaseRadarStatus.setText(
                if (result.failedArtists > 0) R.string.release_radar_partial_error
                else R.string.release_radar_no_releases
            )
            return
        }
        binding.tvReleaseRadarStatus.text = if (result.failedArtists > 0) {
            resources.getQuantityString(
                R.plurals.release_radar_results_with_errors,
                result.releases.size,
                result.releases.size,
                getString(R.string.release_radar_partial_error)
            )
        } else {
            resources.getQuantityString(
                R.plurals.release_radar_results,
                result.releases.size,
                result.releases.size
            )
        }
        result.releases.forEach { release ->
            binding.containerReleaseRadarResults.addView(releaseCard(release))
        }
    }

    private fun releaseCard(release: ReleaseRadarRelease): MaterialCardView {
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(12))
        }
        content.addView(
            TextView(this).apply {
                text = release.title
                setTypeface(typeface, Typeface.BOLD)
                textSize = 16f
            }
        )
        val date = release.date ?: getString(R.string.release_radar_date_unknown)
        val detail = listOfNotNull(
            release.artist.takeIf { it.isNotBlank() },
            release.type?.takeIf { it.isNotBlank() },
            date
        ).joinToString(" · ")
        content.addView(
            TextView(this).apply {
                text = detail
                textSize = 13f
                setPadding(0, dp(4), 0, 0)
            }
        )
        val target = release.id?.takeIf { isValidMusicBrainzId(it) }?.let { "release" to it }
            ?: release.releaseGroupId?.takeIf { isValidMusicBrainzId(it) }?.let { "release-group" to it }
        target?.let { (path, id) ->
            content.addView(
                MaterialButton(this).apply {
                    text = getString(R.string.release_radar_open_release)
                    minHeight = dp(48)
                    setOnClickListener {
                        val uri = Uri.Builder()
                            .scheme("https")
                            .authority("musicbrainz.org")
                            .appendPath(path)
                            .appendPath(id)
                            .build()
                        startActivity(Intent(Intent.ACTION_VIEW, uri))
                    }
                }
            )
        }
        return MaterialCardView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, 0, 0, dp(8)) }
            radius = dp(12).toFloat()
            cardElevation = dp(2).toFloat()
            useCompatPadding = true
            addView(content)
        }
    }

    private fun isValidMusicBrainzId(value: String?): Boolean =
        value != null && Regex("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$")
            .matches(value)

    private fun updateArtistButton() {
        binding.btnReleaseRadarArtists.text = if (selectedArtists.isEmpty()) {
            getString(R.string.release_radar_select_artists)
        } else {
            resources.getQuantityString(
                R.plurals.release_radar_artists_selected,
                selectedArtists.size,
                selectedArtists.size
            )
        }
    }

    private fun updateStatus() {
        if (busy) return
        binding.tvReleaseRadarStatus.setText(
            when {
                !PreferenceUtil.releaseRadarEnabled -> R.string.release_radar_opt_in_required
                !PreferenceUtil.networkMetadataEnabled -> R.string.release_radar_network_disabled
                artists.isEmpty() -> R.string.release_radar_no_artists
                selectedArtists.isEmpty() -> R.string.release_radar_select_required
                else -> R.string.release_radar_select_artists
            }
        )
    }

    private fun setBusy(value: Boolean) {
        busy = value
        binding.releaseRadarProgress.visibility = if (value) View.VISIBLE else View.GONE
        binding.btnReleaseRadarSearch.isEnabled = !value
        binding.btnReleaseRadarArtists.isEnabled = !value
        binding.releaseRadarEnabled.isEnabled = !value
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    override fun onDestroy() {
        searchJob?.cancel()
        super.onDestroy()
    }
}
