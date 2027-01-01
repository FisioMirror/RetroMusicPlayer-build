package code.name.monkey.retromusic.activities

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import code.name.monkey.retromusic.R
import code.name.monkey.retromusic.databinding.ActivityDriveCloudBinding
import code.name.monkey.retromusic.model.Song
import code.name.monkey.retromusic.network.transfer.DriveCloudRepository
import code.name.monkey.retromusic.network.transfer.GoogleDriveOAuthService
import code.name.monkey.retromusic.network.transfer.TransferCancelledException
import code.name.monkey.retromusic.repository.SongRepository
import code.name.monkey.retromusic.service.vault.isVaultContent
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.android.ext.android.inject
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

class DriveCloudActivity : AppCompatActivity() {
    private lateinit var binding: ActivityDriveCloudBinding
    private val songRepository by inject<SongRepository>()
    private val auth by lazy { GoogleDriveOAuthService(this) }
    private val repository by lazy { DriveCloudRepository() }
    private var uploading = false
    private var cancelled = AtomicBoolean(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityDriveCloudBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        binding.toolbar.setNavigationOnClickListener { finish() }
        binding.btnDriveConnect.setOnClickListener { toggleConnection() }
        binding.btnDriveUpload.setOnClickListener { confirmUpload() }
        binding.btnDriveCancel.setOnClickListener { cancelled.set(true) }
        refreshStatus()
    }

    private fun toggleConnection() {
        if (!auth.isConfigured) {
            binding.tvDriveStatus.setText(R.string.drive_cloud_not_configured)
            return
        }
        if (auth.isConnected) {
            auth.logout()
            binding.tvDriveStatus.setText(R.string.drive_cloud_disconnected)
            refreshStatus()
            return
        }
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(auth.createAuthorizationUrl())))
        } catch (_: ActivityNotFoundException) {
            binding.tvDriveStatus.setText(R.string.drive_cloud_not_connected)
        }
    }

    private fun confirmUpload() {
        if (uploading) return
        if (!auth.isConnected) {
            binding.tvDriveStatus.setText(R.string.drive_cloud_not_connected)
            return
        }
        lifecycleScope.launch {
            val songs = withContext(Dispatchers.IO) {
                songRepository.songs().filter { song ->
                    !song.isVaultContent(this@DriveCloudActivity) && File(song.data).isFile
                }
            }
            if (songs.isEmpty()) {
                binding.tvDriveStatus.setText(R.string.drive_cloud_no_public)
                return@launch
            }
            MaterialAlertDialogBuilder(this@DriveCloudActivity)
                .setTitle(R.string.drive_cloud_confirm_title)
                .setMessage(getString(R.string.drive_cloud_confirm_message, songs.size))
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.drive_cloud_upload) { _, _ -> startUpload(songs) }
                .show()
        }
    }

    private fun startUpload(songs: List<Song>) {
        val token = auth.validAccessToken()
        if (token == null) {
            binding.tvDriveStatus.setText(R.string.drive_cloud_not_connected)
            return
        }
        uploading = true
        cancelled = AtomicBoolean(false)
        binding.driveProgress.visibility = View.VISIBLE
        binding.driveProgress.max = songs.size
        binding.driveProgress.progress = 0
        binding.btnDriveCancel.visibility = View.VISIBLE
        refreshStatus()
        lifecycleScope.launch {
            try {
                val count = withContext(Dispatchers.IO) {
                    repository.uploadFiles(
                        accessToken = token,
                        files = songs.map { File(it.data) },
                        shouldCancel = { cancelled.get() },
                        onProgress = { done, total ->
                            runOnUiThread {
                                binding.driveProgress.progress = done
                                binding.tvDriveStatus.setText(
                                    getString(R.string.drive_cloud_uploading, done, total)
                                )
                            }
                        }
                    )
                }
                binding.tvDriveStatus.setText(getString(R.string.drive_cloud_uploaded, count))
            } catch (_: TransferCancelledException) {
                binding.tvDriveStatus.setText(R.string.drive_cloud_cancelled)
            } catch (_: Exception) {
                binding.tvDriveStatus.setText(
                    getString(R.string.drive_cloud_error, getString(R.string.dj_contextual_error))
                )
            } finally {
                uploading = false
                binding.driveProgress.visibility = View.GONE
                binding.btnDriveCancel.visibility = View.GONE
                binding.btnDriveUpload.isEnabled = auth.isConnected
            }
        }
    }

    private fun refreshStatus() {
        binding.btnDriveConnect.setText(
            if (auth.isConnected) R.string.drive_cloud_disconnect else R.string.drive_cloud_connect
        )
        binding.btnDriveUpload.isEnabled = auth.isConnected && !uploading
        if (!uploading) {
            binding.tvDriveStatus.setText(
                if (auth.isConnected) R.string.drive_cloud_connected else R.string.drive_cloud_not_connected
            )
        }
    }
}
