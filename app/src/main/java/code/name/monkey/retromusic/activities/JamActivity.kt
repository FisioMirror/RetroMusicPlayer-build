package code.name.monkey.retromusic.activities

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothServerSocket
import android.bluetooth.BluetoothSocket
import android.content.Intent
import android.content.pm.PackageManager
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
import code.name.monkey.retromusic.model.Song
import code.name.monkey.retromusic.network.transfer.JamProtocol
import code.name.monkey.retromusic.network.transfer.JamBluetoothTransport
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
        if (granted) loadDevices() else binding.tvJamStatus.setText(R.string.jam_permission)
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
        binding.btnJamHost.setOnClickListener { confirmHost() }
        binding.btnJamJoin.setOnClickListener { confirmJoin() }
        binding.btnJamCancel.setOnClickListener { cancelTransfer() }
        if (!transport.isSupported) {
            binding.tvJamStatus.setText(R.string.jam_status_unavailable)
        } else {
            ensureBluetoothPermission()
        }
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
            android.R.layout.simple_spinner_item,
            devices.map { it.name ?: it.address }
        )
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        binding.jamDevices.adapter = adapter
        binding.tvJamStatus.setText(
            if (devices.isEmpty()) R.string.jam_status_no_devices else R.string.jam_status_ready
        )
    }

    private fun confirmHost() {
        if (busy || !transport.isSupported) return
        lifecycleScope.launch {
            val songs = withContext(Dispatchers.IO) { publicSongs() }
            if (songs.isEmpty()) {
                binding.tvJamStatus.setText(R.string.jam_no_public)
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
                binding.tvJamStatus.setText(R.string.jam_waiting)
                val socket = withContext(Dispatchers.IO) { server.accept() }
                currentSocket = socket
                binding.tvJamStatus.setText(getString(R.string.jam_sending, 0, songs.size))
                val count = withContext(Dispatchers.IO) {
                    jamRepository.send(
                        socket = socket,
                        songs = songs,
                        shouldCancel = { cancelled.get() },
                        onProgress = { done, total -> updateProgress(done, total, R.string.jam_sending) }
                    ).tracks.size
                }
                binding.tvJamStatus.setText(getString(R.string.jam_sent, count))
            } catch (_: TransferCancelledException) {
                binding.tvJamStatus.setText(R.string.jam_cancelled)
            } catch (_: Exception) {
                binding.tvJamStatus.setText(R.string.jam_error)
            } finally {
                closeCurrent()
                setBusy(false)
            }
        }
    }

    private fun confirmJoin() {
        if (busy || !transport.isSupported) return
        val device = selectedDevice() ?: run {
            binding.tvJamStatus.setText(R.string.jam_status_no_devices)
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
                binding.tvJamStatus.setText(R.string.jam_connecting)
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
                    val entities = SmartMixPlaylistBuilder.buildSongEntities(matches, 0L)
                    if (entities.isNotEmpty()) {
                        withContext(Dispatchers.IO) {
                            appRepository.createPlaylistWithSongs(
                                PlaylistEntity(playlistName = "Jam ${manifest.sessionId.take(6)}"),
                                entities
                            )
                        }
                    }
                }
                binding.tvJamStatus.setText(getString(R.string.jam_received, manifest.tracks.size))
                if (matches.isNotEmpty()) {
                    binding.tvJamStatus.setText(getString(R.string.jam_playlist_created, matches.size))
                }
            } catch (_: TransferCancelledException) {
                binding.tvJamStatus.setText(R.string.jam_cancelled)
            } catch (_: Exception) {
                binding.tvJamStatus.setText(R.string.jam_error)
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
            binding.jamProgress.max = total
            binding.jamProgress.progress = done
            binding.tvJamStatus.setText(getString(message, done, total))
        }
    }

    private fun setBusy(value: Boolean) {
        busy = value
        if (value) cancelled.set(false)
        binding.jamProgress.visibility = if (value) View.VISIBLE else View.GONE
        binding.btnJamCancel.visibility = if (value) View.VISIBLE else View.GONE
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
