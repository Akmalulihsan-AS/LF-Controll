package id.laprax.linefollower.ble

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.ParcelUuid
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import java.util.ArrayDeque
import java.util.UUID

/**
 * Pembungkus BLE GATT untuk robot LF.
 *
 * Catatan penting soal API Android:
 *  - Perintah harus dipotong <= (MTU - 3) byte, kalau tidak write gagal diam-diam.
 *  - Write harus satu per satu; mulai yang berikutnya hanya dari callback.
 *  - Notifikasi bisa terpotong, jadi byte diakumulasi sampai '\n'.
 *  - status 133 saat connect itu umum; kita tutup lalu coba sekali lagi.
 */
class LfBle(context: Context) {

    sealed interface State {
        data object Idle : State
        data object Scanning : State
        data class Connecting(val name: String) : State
        data class Connected(val name: String) : State
        data class Failed(val reason: String) : State
    }

    sealed interface Event {
        data class Found(val name: String, val address: String, val rssi: Int) : Event
        data object ScanDone : Event
        data class StateChanged(val state: State) : Event
        data class Line(val text: String) : Event
    }

    companion object {
        val SERVICE: UUID = UUID.fromString("0000ffe0-0000-1000-8000-00805f9b34fb")
        val RX: UUID = UUID.fromString("0000ffe1-0000-1000-8000-00805f9b34fb")
        val TX: UUID = UUID.fromString("0000ffe2-0000-1000-8000-00805f9b34fb")
        private val CCCD: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")

        private const val TARGET_MTU = 185
        private const val SCAN_TIMEOUT_MS = 12_000L
    }

    private val app = context.applicationContext
    private val manager = app.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    private val adapter: BluetoothAdapter? = manager?.adapter

    private val _events = MutableSharedFlow<Event>(extraBufferCapacity = 128)
    val events: SharedFlow<Event> = _events

    private var gatt: BluetoothGatt? = null
    private var deviceName: String = ""

    private val lock = Any()
    private val writeQueue = ArrayDeque<ByteArray>()
    private var writing = false
    private var mtu = 23
    private var retried = false
    private var ready = false

    private val rxBuffer = StringBuilder()

    private var scanning = false
    private var scanCallback: ScanCallback? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private val scanTimeoutRunnable = Runnable { stopScan() }

    // ------------------------------------------------------------- izin

    fun requiredPermissions(): Array<String> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
        } else {
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
        }

    fun hasPermissions(): Boolean = requiredPermissions().all {
        ContextCompat.checkSelfPermission(app, it) == PackageManager.PERMISSION_GRANTED
    }

    // -------------------------------------------------------------- scan

    @SuppressLint("MissingPermission")
    fun startScan() {
        if (!hasPermissions()) {
            emitState(State.Failed("Izin Bluetooth belum diberikan"))
            return
        }
        val bt = adapter
        if (bt == null || !bt.isEnabled) {
            emitState(State.Failed("Bluetooth mati"))
            return
        }
        if (scanning) return

        val scanner = bt.bluetoothLeScanner
        if (scanner == null) {
            emitState(State.Failed("Scanner BLE tidak tersedia"))
            return
        }

        val filters = listOf(
            ScanFilter.Builder().setServiceUuid(ParcelUuid(SERVICE)).build()
        )
        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .build()

        val cb = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                val name = result.device?.name ?: return
                if (!name.startsWith("LF-")) return
                _events.tryEmit(
                    Event.Found(name, result.device.address, result.rssi)
                )
            }

            override fun onScanFailed(errorCode: Int) {
                mainHandler.removeCallbacks(scanTimeoutRunnable)
                scanning = false
                emitState(State.Failed("Scan gagal (kode $errorCode)"))
            }
        }

        scanCallback = cb
        scanning = true
        scanner.startScan(filters, settings, cb)
        mainHandler.removeCallbacks(scanTimeoutRunnable)
        mainHandler.postDelayed(scanTimeoutRunnable, SCAN_TIMEOUT_MS)
        emitState(State.Scanning)
    }

    @SuppressLint("MissingPermission")
    fun stopScan() {
        mainHandler.removeCallbacks(scanTimeoutRunnable)
        val cb = scanCallback
        scanCallback = null
        if (!scanning) return

        scanning = false
        runCatching { adapter?.bluetoothLeScanner?.stopScan(cb) }
        _events.tryEmit(Event.ScanDone)
        if (gatt == null) emitState(State.Idle)
    }

    // ----------------------------------------------------------- connect

    @SuppressLint("MissingPermission")
    fun connect(address: String) {
        if (!hasPermissions()) {
            emitState(State.Failed("Izin Bluetooth belum diberikan"))
            return
        }
        stopScan()

        val bt = adapter ?: run {
            emitState(State.Failed("Bluetooth tidak tersedia"))
            return
        }

        val device = runCatching { bt.getRemoteDevice(address) }.getOrNull()
        if (device == null) {
            emitState(State.Failed("Alamat tidak valid"))
            return
        }

        closeGatt()
        retried = false
        ready = false
        deviceName = runCatching { device.name }.getOrNull() ?: "LF"
        emitState(State.Connecting(deviceName))

        gatt = device.connectGatt(app, false, gattCallback, BluetoothDevice.TRANSPORT_LE)
    }

    @SuppressLint("MissingPermission")
    fun disconnect() {
        closeGatt()
        emitState(State.Idle)
    }

    @SuppressLint("MissingPermission")
    private fun closeGatt() {
        val g = gatt ?: return
        gatt = null
        runCatching { g.disconnect() }
        runCatching { g.close() }
        synchronized(lock) {
            writeQueue.clear()
            writing = false
        }
        synchronized(rxBuffer) {
            rxBuffer.setLength(0)
        }
    }

    // ------------------------------------------------------------- tulis

    /** Antrikan satu perintah. Baris diakhiri '\n' otomatis. */
    fun send(command: String) {
        val g = gatt ?: return
        val text = if (command.endsWith("\n")) command else "$command\n"
        val bytes = text.toByteArray(Charsets.UTF_8)

        synchronized(lock) {
            var offset = 0
            val chunkMax = (mtu - 3).coerceAtLeast(20)
            while (offset < bytes.size) {
                val end = minOf(offset + chunkMax, bytes.size)
                writeQueue.addLast(bytes.copyOfRange(offset, end))
                offset = end
            }
        }
        writeNext(g)
    }

    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    private fun writeNext(g: BluetoothGatt) {
        val chunk: ByteArray
        synchronized(lock) {
            if (writing) return
            chunk = writeQueue.pollFirst() ?: return
            writing = true
        }

        val ch = g.getService(SERVICE)?.getCharacteristic(RX)
        if (ch == null) {
            synchronized(lock) { writing = false }
            emitState(State.Failed("Karakteristik RX tidak ditemukan"))
            return
        }

        ch.writeType = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
        val ok = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            g.writeCharacteristic(ch, chunk, BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT) ==
                BluetoothGatt.GATT_SUCCESS
        } else {
            ch.value = chunk
            g.writeCharacteristic(ch)
        }

        if (!ok) {
            synchronized(lock) {
                writeQueue.clear()
                writing = false
            }
        }
    }

    // ------------------------------------------------------------ callback

    private val gattCallback = object : BluetoothGattCallback() {

        @SuppressLint("MissingPermission")
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            if (newState == BluetoothProfile.STATE_CONNECTED) {
                runCatching { g.requestMtu(TARGET_MTU) }
                return
            }

            if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                // Status 133 (GATT_ERROR) saat connect itu gangguan stack yang
                // umum. Coba sekali lagi, tapi hanya kalau sesi ini belum pernah
                // benar-benar siap — kalau sudah, itu putus sungguhan.
                if (!ready && !retried) {
                    retried = true
                    val address = g.device.address
                    runCatching { g.close() }
                    gatt = null
                    emitState(State.Connecting(deviceName))
                    connectAfterRetry(address)
                    return
                }

                closeGatt()
                emitState(State.Idle)
            }
        }

        @SuppressLint("MissingPermission")
        override fun onMtuChanged(g: BluetoothGatt, newMtu: Int, status: Int) {
            if (status == BluetoothGatt.GATT_SUCCESS) {
                mtu = newMtu.coerceAtLeast(23)
            }
            runCatching { g.discoverServices() }
        }

        @SuppressLint("MissingPermission")
        @Suppress("DEPRECATION")
        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            if (status != BluetoothGatt.GATT_SUCCESS) {
                emitState(State.Failed("GATT discovery gagal ($status)"))
                return
            }

            val service = g.getService(SERVICE)
            val tx = service?.getCharacteristic(TX)
            val rx = service?.getCharacteristic(RX)

            if (tx == null || rx == null) {
                emitState(State.Failed("Service FFE0 tidak lengkap"))
                return
            }

            if (!g.setCharacteristicNotification(tx, true)) {
                emitState(State.Failed("Gagal berlangganan notifikasi"))
                return
            }

            val desc = tx.getDescriptor(CCCD)
            if (desc == null) {
                emitState(State.Failed("CCCD tidak ada"))
                return
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                g.writeDescriptor(desc, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
            } else {
                desc.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                g.writeDescriptor(desc)
            }
        }

        override fun onDescriptorWrite(
            g: BluetoothGatt,
            descriptor: BluetoothGattDescriptor,
            status: Int,
        ) {
            if (descriptor.uuid != CCCD) return
            if (status != BluetoothGatt.GATT_SUCCESS) {
                emitState(State.Failed("Langganan notifikasi ditolak ($status)"))
                return
            }
            ready = true
            emitState(State.Connected(deviceName))
            send("ver")
        }

        override fun onCharacteristicWrite(
            g: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            status: Int,
        ) {
            synchronized(lock) { writing = false }
            writeNext(g)
        }

        @Suppress("DEPRECATION")
        override fun onCharacteristicChanged(
            g: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
        ) {
            val data = characteristic.value ?: return
            feedBytes(characteristic.uuid, data)
        }

        override fun onCharacteristicChanged(
            g: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray,
        ) {
            feedBytes(characteristic.uuid, value)
        }
    }

    // -------------------------------------------------------------- baris

    private fun feedBytes(uuid: UUID, data: ByteArray) {
        if (uuid != TX) return

        val text = String(data, Charsets.UTF_8)
        synchronized(rxBuffer) {
            for (c in text) {
                when (c) {
                    '\n' -> {
                        val line = rxBuffer.toString()
                        rxBuffer.setLength(0)
                        if (line.isNotEmpty()) _events.tryEmit(Event.Line(line))
                    }
                    '\r' -> Unit
                    else -> if (rxBuffer.length < 512) rxBuffer.append(c)
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun connectAfterRetry(address: String) {
        val bt = adapter ?: return
        val device = runCatching { bt.getRemoteDevice(address) }.getOrNull() ?: return
        gatt = device.connectGatt(app, false, gattCallback, BluetoothDevice.TRANSPORT_LE)
    }

    private fun emitState(state: State) {
        _events.tryEmit(Event.StateChanged(state))
    }
}