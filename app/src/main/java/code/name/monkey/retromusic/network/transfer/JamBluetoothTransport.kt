package code.name.monkey.retromusic.network.transfer

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothServerSocket
import android.bluetooth.BluetoothSocket

@SuppressLint("MissingPermission")
class JamBluetoothTransport(
    private val adapter: BluetoothAdapter? = BluetoothAdapter.getDefaultAdapter()
) {
    val isSupported: Boolean get() = adapter?.isEnabled == true

    fun listen(): BluetoothServerSocket {
        val bluetooth = adapter ?: throw IllegalStateException("Bluetooth no disponible")
        return bluetooth.listenUsingRfcommWithServiceRecord(JamProtocol.SERVICE_NAME, JamProtocol.SERVICE_UUID)
    }

    fun connect(device: BluetoothDevice): BluetoothSocket =
        device.createRfcommSocketToServiceRecord(JamProtocol.SERVICE_UUID)
}
