package code.name.monkey.retromusic.activities

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.documentfile.provider.DocumentFile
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
    private var working = false
    private var cancelled = AtomicBoolean(false)

    private val directoryLauncher = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) startDownload(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityDriveCloudBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        binding.toolbar.setNavigationOnClickListener { finish() }
        binding.btnDriveConnect.setOnClickListener { toggleConnection() }
        binding.btnDriveUpload.setOnClickListener { confirmUpload() }
        binding.btnDriveDownload.setOnClickListener { confirmDownload() }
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
            refreshStatus()
            binding.tvDriveStatus.setText(R.string.drive_cloud_disconnected)
            return
        }
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(auth.createAuthorizationUrl())))
        } catch (_: ActivityNotFoundException) {
            binding.tvDriveStatus.setText(R.string.drive_cloud_not_connected)
        }
    }

    private fun confirmUpload() {
        if (working) return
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
        val token = auth.validAccessToken() ?: run {
            binding.tvDriveStatus.setText(R.string.drive_cloud_not_connected)
            return
        }
        beginOperation(songs.size)
        lifecycleScope.launch {
            try {
                val count = withContext(Dispatchers.IO) {
                    repository.uploadFiles(
                        accessToken = token,
                        files = songs.map { File(it.data) },
                        shouldCancel = { cancelled.get() },
                        onProgress = { done, total -> updateProgress(done, total, R.string.drive_cloud_uploading) }
                    )
                }
                binding.tvDriveStatus.setText(getString(R.string.drive_cloud_uploaded, count))
            } catch (_: TransferCancelledException) {
                binding.tvDriveStatus.setText(R.string.drive_cloud_cancelled)
            } catch (_: Exception) {
                showOperationError()
            } finally {
                finishOperation()
            }
        }
    }

    private fun confirmDownload() {
        if (working) return
        if (!auth.isConnected) {
            binding.tvDriveStatus.setText(R.string.drive_cloud_not_connected)
            return
        }
        directoryLauncher.launch(null)
    }

    private fun startDownload(uri: Uri) {
        val token = auth.validAccessToken() ?: run {
            binding.tvDriveStatus.setText(R.string.drive_cloud_not_connected)
            return
        }
        val directory = DocumentFile.fromTreeUri(this, uri) ?: return
        beginOperation(0)
        lifecycleScope.launch {
            try {
                val count = withContext(Dispatchers.IO) {
                    val folderId = repository.ensureFolder(token)
                    repository.downloadFiles(
                        context = this@DriveCloudActivity,
                        accessToken = token,
                        folderId = folderId,
                        directory = directory,
                        shouldCancel = { cancelled.get() },
                        onProgress = { done, total -> updateProgress(done, total, R.string.drive_cloud_downloading) }
                    )
                }
                binding.tvDriveStatus.setText(getString(R.string.drive_cloud_downloaded, count))
            } catch (_: TransferCancelledException) {
                binding.tvDriveStatus.setText(R.string.drive_cloud_cancelled)
            } catch (_: Exception) {
                showOperationError()
            } finally {
                finishOperation()
            }
        }
    }

    private fun beginOperation(total: Int) {
        working = true
        cancelled = AtomicBoolean(false)
        binding.driveProgress.visibility = View.VISIBLE
        binding.driveProgress.max = total
        binding.driveProgress.progress = 0
        binding.btnDriveCancel.visibility = View.VISIBLE
        refreshStatus()
    }

    private fun finishOperation() {
        working = false
        binding.driveProgress.visibility = View.GONE
        binding.btnDriveCancel.visibility = View.GONE
        binding.btnDriveUpload.isEnabled = auth.isConnected
        binding.btnDriveDownload.isEnabled = auth.isConnected
    }

    private fun updateProgress(done: Int, total: Int, message: Int) {
        runOnUiThread {
            binding.driveProgress.max = total
            binding.driveProgress.progress = done
            binding.tvDriveStatus.setText(getString(message, done, total))
        }
    }

    private fun showOperationError() {
        binding.tvDriveStatus.setText(
            getString(R.string.drive_cloud_error, getString(R.string.dj_contextual_error))
        )
    }

    private fun refreshStatus() {
        binding.btnDriveConnect.setText(
            if (auth.isConnected) R.string.drive_cloud_disconnect else R.string.drive_cloud_connect
        )
        binding.btnDriveUpload.isEnabled = auth.isConnected && !working
        binding.btnDriveDownload.isEnabled = auth.isConnected && !working
        if (!working) {
            binding.tvDriveStatus.setText(
                if (auth.isConnected) R.string.drive_cloud_connected else R.string.drive_cloud_not_connected
            )
        }
    }
}
