package code.name.monkey.retromusic.activities

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothServerSocket
import android.bluetooth.BluetoothSocket
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.ArrayAdapter
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.documentfile.provider.DocumentFile
import code.name.monkey.retromusic.R
import code.name.monkey.retromusic.databinding.ActivityJamBinding
import code.name.monkey.retromusic.db.PlaylistEntity
import code.name.monkey.retromusic.extensions.UiTones
import code.name.monkey.retromusic.extensions.animateProgressTo
import code.name.monkey.retromusic.extensions.applyDjOutlined
import code.name.monkey.retromusic.extensions.applyDjPrimary
import code.name.monkey.retromusic.extensions.applyDjTonal
import code.name.monkey.retromusic.extensions.applyFieldStyle
import code.name.monkey.retromusic.extensions.applyHeroSurface
import code.name.monkey.retromusic.extensions.applyIconBadge
import code.name.monkey.retromusic.extensions.applySectionCard
import code.name.monkey.retromusic.extensions.hapticTick
import code.name.monkey.retromusic.extensions.installPressSpring
import code.name.monkey.retromusic.extensions.setVisibleAnimated
import code.name.monkey.retromusic.extensions.staggerIn
import code.name.monkey.retromusic.extensions.uiPalette
import code.name.monkey.retromusic.extensions.withAlphaF
import code.name.monkey.retromusic.model.Song
import code.name.monkey.retromusic.network.transfer.JamBluetoothTransport
import code.name.monkey.retromusic.network.transfer.JamProtocol
import code.name.monkey.retromusic.network.transfer.JamTransferRepository
import code.name.monkey.retromusic.network.transfer.TransferCancelledException
import code.name.monkey.retromusic.repository.Repository
import code.name.monkey.retromusic.repository.SongRepository
import code.name.monkey.retromusic.service.djia.SmartMixPlaylistBuilder
import code.name.monkey.retromusic.service.vault.isVaultContent
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.android.ext.android.inject
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

@SuppressLint("MissingPermission")
class JamActivity : AppCompatActivity() {
    private lateinit var binding: ActivityJamBinding
    private val songRepository by inject<SongRepository>()
    private val appRepository by inject<Repository>()
    private val transport by lazy { JamBluetoothTransport() }
    private val jamRepository by lazy { JamTransferRepository() }
    private val cancelled = AtomicBoolean(false)
    private var devices = listOf<BluetoothDevice>()
    private var pendingDevice: BluetoothDevice? = null
    private var receiveDirectory: DocumentFile? = null
    private var currentServer: BluetoothServerSocket? = null
    private var currentSocket: BluetoothSocket? = null
    private var busy = false

    private val bluetoothPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) loadDevices() else setStatus(getString(R.string.jam_permission), UiTones.WARN)
    }

    private val directoryLauncher = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri == null) return@registerForActivityResult
        receiveDirectory = DocumentFile.fromTreeUri(this, uri)
        pendingDevice?.let(::startJoin)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityJamBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        binding.toolbar.setNavigationOnClickListener { finish() }
        setupUiPolish()
        binding.btnJamHost.setOnClickListener {
            it.hapticTick()
            confirmHost()
        }
        binding.btnJamJoin.setOnClickListener {
            it.hapticTick()
            confirmJoin()
        }
        binding.btnJamCancel.setOnClickListener {
            it.hapticTick()
            cancelTransfer()
        }
        if (!transport.isSupported) {
            setStatus(getString(R.string.jam_status_unavailable), UiTones.WARN)
        } else {
            ensureBluetoothPermission()
        }
    }

    /** Pase UI/UX 2: hero, campo de dispositivos, acciones y progreso con el acento del tema. */
    private fun setupUiPolish() {
        val p = uiPalette()
        binding.jamHero.applyHeroSurface(28, strong = false)
        binding.icJamHero.applyIconBadge(0.16f, 13)
        binding.jamDeviceCard.applySectionCard(24)
        binding.jamActionsCard.applySectionCard(24)
        binding.jamProgressCard.applySectionCard(24)
        binding.icJamProgress.imageTintList = ColorStateList.valueOf(p.accent)
        binding.jamDevices.applyFieldStyle()
        binding.btnJamHost.applyDjPrimary()
        binding.btnJamJoin.applyDjTonal(0.14f)
        binding.btnJamCancel.applyDjOutlined()
        binding.jamProgress.progressTintList = ColorStateList.valueOf(p.accent)
        binding.jamProgress.progressBackgroundTintList =
            ColorStateList.valueOf(p.textSecondary.withAlphaF(0.20f))
        listOf(binding.btnJamHost, binding.btnJamJoin, binding.btnJamCancel).forEach {
            it.installPressSpring()
        }
        listOf(binding.jamHero, binding.jamDeviceCard, binding.jamActionsCard).staggerIn(60L, 16f, 30L)
    }

    private fun setStatus(text: CharSequence, tone: Int? = null) {
        val p = uiPalette()
        binding.tvJamStatus.text = text
        binding.tvJamStatus.setTextColor(tone ?: p.textPrimary)
    }

    private fun ensureBluetoothPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED
        ) {
            bluetoothPermission.launch(Manifest.permission.BLUETOOTH_CONNECT)
        } else {
            loadDevices()
        }
    }

    private fun loadDevices() {
        devices = BluetoothAdapter.getDefaultAdapter()?.bondedDevices?.toList().orEmpty()
        val adapter = ArrayAdapter(
            this,
            R.layout.item_ui2_spinner_selected,
            devices.map { it.name ?: it.address }
        )
        adapter.setDropDownViewResource(R.layout.item_ui2_spinner_dropdown)
        binding.jamDevices.adapter = adapter
        if (devices.isEmpty()) {
            setStatus(getString(R.string.jam_status_no_devices), UiTones.WARN)
        } else {
            setStatus(getString(R.string.jam_status_ready))
        }
    }

    private fun confirmHost() {
        if (busy || !transport.isSupported) return
        lifecycleScope.launch {
            val songs = withContext(Dispatchers.IO) { publicSongs() }
            if (songs.isEmpty()) {
                setStatus(getString(R.string.jam_no_public), UiTones.WARN)
                return@launch
            }
            MaterialAlertDialogBuilder(this@JamActivity)
                .setTitle(R.string.jam_host)
                .setMessage(getString(R.string.jam_confirm_host, songs.size))
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.jam_host) { _, _ -> startHost(songs) }
                .show()
        }
    }

    private fun startHost(songs: List<Song>) {
        setBusy(true)
        lifecycleScope.launch {
            try {
                val server = withContext(Dispatchers.IO) { transport.listen() }
                currentServer = server
                setStatus(getString(R.string.jam_waiting))
                val socket = withContext(Dispatchers.IO) { server.accept() }
                currentSocket = socket
                setStatus(getString(R.string.jam_sending, 0, songs.size))
                val count = withContext(Dispatchers.IO) {
                    jamRepository.send(
                        socket = socket,
                        songs = songs,
                        shouldCancel = { cancelled.get() },
                        onProgress = { done, total -> updateProgress(done, total, R.string.jam_sending) }
                    ).tracks.size
                }
                setStatus(getString(R.string.jam_sent, count), UiTones.OK)
            } catch (_: TransferCancelledException) {
                setStatus(getString(R.string.jam_cancelled), UiTones.WARN)
            } catch (_: Exception) {
                setStatus(getString(R.string.jam_error), UiTones.ERROR)
            } finally {
                closeCurrent()
                setBusy(false)
            }
        }
    }

    private fun confirmJoin() {
        if (busy || !transport.isSupported) return
        val device = selectedDevice() ?: run {
            setStatus(getString(R.string.jam_status_no_devices), UiTones.WARN)
            return
        }
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.jam_join)
            .setMessage(R.string.jam_confirm_join)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.jam_join) { _, _ ->
                pendingDevice = device
                directoryLauncher.launch(null)
            }
            .show()
    }

    private fun startJoin(device: BluetoothDevice) {
        val directory = receiveDirectory ?: return
        setBusy(true)
        lifecycleScope.launch {
            try {
                val publicSongs = withContext(Dispatchers.IO) { publicSongs() }
                setStatus(getString(R.string.jam_connecting))
                val socket = withContext(Dispatchers.IO) {
                    transport.connect(device).also { it.connect() }
                }
                currentSocket = socket
                val manifest = withContext(Dispatchers.IO) {
                    jamRepository.receive(
                        context = this@JamActivity,
                        socket = socket,
                        directory = directory,
                        shouldCancel = { cancelled.get() },
                        onProgress = { done, total -> updateProgress(done, total, R.string.jam_receiving) }
                    )
                }
                val matches = JamProtocol.matchingSongs(publicSongs, manifest.tracks)
                if (matches.isNotEmpty()) {
                    withContext(Dispatchers.IO) {
                        val playlistId = appRepository.createPlaylist(
                            PlaylistEntity(playlistName = "Jam ${manifest.sessionId.take(6)}")
                        )
                        appRepository.insertSongs(SmartMixPlaylistBuilder.buildSongEntities(matches, playlistId))
                    }
                }
                setStatus(getString(R.string.jam_received, manifest.tracks.size), UiTones.OK)
                if (matches.isNotEmpty()) {
                    setStatus(getString(R.string.jam_playlist_created, matches.size), UiTones.OK)
                }
            } catch (_: TransferCancelledException) {
                setStatus(getString(R.string.jam_cancelled), UiTones.WARN)
            } catch (_: Exception) {
                setStatus(getString(R.string.jam_error), UiTones.ERROR)
            } finally {
                closeCurrent()
                setBusy(false)
            }
        }
    }

    private suspend fun publicSongs(): List<Song> = withContext(Dispatchers.IO) {
        songRepository.songs().filter { song ->
            !song.isVaultContent(this@JamActivity) && File(song.data).isFile
        }
    }

    private fun selectedDevice(): BluetoothDevice? =
        devices.getOrNull(binding.jamDevices.selectedItemPosition)

    private fun updateProgress(done: Int, total: Int, message: Int) {
        runOnUiThread {
            binding.jamProgressCard.setVisibleAnimated(true)
            binding.jamProgress.max = total.coerceAtLeast(1)
            binding.jamProgress.animateProgressTo(done.coerceIn(0, total.coerceAtLeast(1)))
            setStatus(getString(message, done, total))
        }
    }

    private fun setBusy(value: Boolean) {
        busy = value
        if (value) {
            cancelled.set(false)
            binding.jamProgress.max = 1
            binding.jamProgress.progress = 0
        }
        binding.jamProgressCard.setVisibleAnimated(value)
        binding.btnJamHost.isEnabled = !value
        binding.btnJamJoin.isEnabled = !value
    }

    private fun cancelTransfer() {
        cancelled.set(true)
        closeCurrent()
    }

    private fun closeCurrent() {
        runCatching { currentSocket?.close() }
        runCatching { currentServer?.close() }
        currentSocket = null
        currentServer = null
    }

    override fun onDestroy() {
        closeCurrent()
        super.onDestroy()
    }
}
