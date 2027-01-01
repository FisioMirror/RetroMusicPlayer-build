package code.name.monkey.retromusic.activities

import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.res.ColorStateList
import android.net.Uri
import android.os.Bundle
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.documentfile.provider.DocumentFile
import androidx.lifecycle.lifecycleScope
import code.name.monkey.retromusic.R
import code.name.monkey.retromusic.databinding.ActivityDriveCloudBinding
import code.name.monkey.retromusic.extensions.UiTones
import code.name.monkey.retromusic.extensions.animateProgressTo
import code.name.monkey.retromusic.extensions.applyDjOutlined
import code.name.monkey.retromusic.extensions.applyDjPrimary
import code.name.monkey.retromusic.extensions.applyDjTonal
import code.name.monkey.retromusic.extensions.applyHeroSurface
import code.name.monkey.retromusic.extensions.applyIconBadge
import code.name.monkey.retromusic.extensions.applySectionCard
import code.name.monkey.retromusic.extensions.applyStatusChip
import code.name.monkey.retromusic.extensions.hapticTick
import code.name.monkey.retromusic.extensions.installPressSpring
import code.name.monkey.retromusic.extensions.setVisibleAnimated
import code.name.monkey.retromusic.extensions.staggerIn
import code.name.monkey.retromusic.extensions.uiPalette
import code.name.monkey.retromusic.extensions.withAlphaF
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
        setupUiPolish()
        binding.btnDriveConnect.setOnClickListener {
            it.hapticTick()
            toggleConnection()
        }
        binding.btnDriveUpload.setOnClickListener {
            it.hapticTick()
            confirmUpload()
        }
        binding.btnDriveDownload.setOnClickListener {
            it.hapticTick()
            confirmDownload()
        }
        binding.btnDriveCancel.setOnClickListener {
            it.hapticTick()
            cancelled.set(true)
        }
        refreshStatus()
    }

    /** Pase UI/UX 2: hero tonal, tarjetas de acciones y progreso, entrada escalonada. */
    private fun setupUiPolish() {
        val p = uiPalette()
        binding.driveHero.applyHeroSurface(28, strong = false)
        binding.icDriveHero.applyIconBadge(0.16f, 13)
        binding.driveActionsCard.applySectionCard(24)
        binding.driveProgressCard.applySectionCard(24)
        binding.icDriveProgress.imageTintList = ColorStateList.valueOf(p.accent)
        binding.btnDriveUpload.applyDjPrimary()
        binding.btnDriveDownload.applyDjTonal(0.14f)
        binding.btnDriveConnect.applyDjOutlined()
        binding.btnDriveCancel.applyDjOutlined()
        binding.driveProgress.progressTintList = ColorStateList.valueOf(p.accent)
        binding.driveProgress.progressBackgroundTintList =
            ColorStateList.valueOf(p.textSecondary.withAlphaF(0.20f))
        listOf(binding.btnDriveUpload, binding.btnDriveDownload, binding.btnDriveConnect, binding.btnDriveCancel)
            .forEach { it.installPressSpring() }
        listOf(binding.driveHero, binding.driveActionsCard).staggerIn(60L, 16f, 30L)
    }

    private fun setStatus(text: CharSequence, tone: Int? = null) {
        val p = uiPalette()
        binding.tvDriveStatus.text = text
        binding.tvDriveStatus.setTextColor(tone ?: p.textPrimary)
    }

    private fun toggleConnection() {
        if (!auth.isConfigured) {
            setStatus(getString(R.string.drive_cloud_not_configured), UiTones.WARN)
            return
        }
        if (auth.isConnected) {
            auth.logout()
            refreshStatus()
            setStatus(getString(R.string.drive_cloud_disconnected), UiTones.WARN)
            return
        }
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(auth.createAuthorizationUrl())))
        } catch (_: ActivityNotFoundException) {
            setStatus(getString(R.string.drive_cloud_not_connected), UiTones.WARN)
        }
    }

    private fun confirmUpload() {
        if (working) return
        if (!auth.isConnected) {
            setStatus(getString(R.string.drive_cloud_not_connected), UiTones.WARN)
            return
        }
        lifecycleScope.launch {
            val songs = withContext(Dispatchers.IO) {
                songRepository.songs().filter { song ->
                    !song.isVaultContent(this@DriveCloudActivity) && File(song.data).isFile
                }
            }
            if (songs.isEmpty()) {
                setStatus(getString(R.string.drive_cloud_no_public), UiTones.WARN)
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
            setStatus(getString(R.string.drive_cloud_not_connected), UiTones.WARN)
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
                setStatus(getString(R.string.drive_cloud_uploaded, count))
            } catch (_: TransferCancelledException) {
                setStatus(getString(R.string.drive_cloud_cancelled), UiTones.WARN)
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
            setStatus(getString(R.string.drive_cloud_not_connected), UiTones.WARN)
            return
        }
        directoryLauncher.launch(null)
    }

    private fun startDownload(uri: Uri) {
        val token = auth.validAccessToken() ?: run {
            setStatus(getString(R.string.drive_cloud_not_connected), UiTones.WARN)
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
                setStatus(getString(R.string.drive_cloud_downloaded, count))
            } catch (_: TransferCancelledException) {
                setStatus(getString(R.string.drive_cloud_cancelled), UiTones.WARN)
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
        // La tarjeta de progreso incluye el botón Cancelar: animarla alcanza.
        binding.driveProgressCard.setVisibleAnimated(true)
        binding.driveProgress.max = total.coerceAtLeast(1)
        binding.driveProgress.progress = 0
        refreshStatus()
    }

    private fun finishOperation() {
        working = false
        binding.driveProgressCard.setVisibleAnimated(false)
        binding.btnDriveUpload.isEnabled = auth.isConnected
        binding.btnDriveDownload.isEnabled = auth.isConnected
    }

    private fun updateProgress(done: Int, total: Int, message: Int) {
        runOnUiThread {
            binding.driveProgressCard.setVisibleAnimated(true)
            binding.driveProgress.max = total.coerceAtLeast(1)
            binding.driveProgress.animateProgressTo(done.coerceIn(0, total.coerceAtLeast(1)))
            setStatus(getString(message, done, total))
        }
    }

    private fun showOperationError() {
        setStatus(
            getString(R.string.drive_cloud_error, getString(R.string.dj_contextual_error)),
            UiTones.ERROR
        )
    }

    private fun refreshStatus() {
        val connected = auth.isConnected
        binding.btnDriveConnect.setText(
            if (connected) R.string.drive_cloud_disconnect else R.string.drive_cloud_connect
        )
        binding.btnDriveUpload.isEnabled = connected && !working
        binding.btnDriveDownload.isEnabled = connected && !working
        binding.tvDriveState.setText(
            if (connected) R.string.ui2_drive_state_connected else R.string.ui2_drive_state_offline
        )
        binding.tvDriveState.applyStatusChip(if (connected) UiTones.OK else UiTones.WARN)
        if (!working) {
            setStatus(
                getString(
                    if (connected) R.string.drive_cloud_connected else R.string.drive_cloud_not_connected
                ),
                if (connected) null else UiTones.WARN
            )
        }
    }
}
