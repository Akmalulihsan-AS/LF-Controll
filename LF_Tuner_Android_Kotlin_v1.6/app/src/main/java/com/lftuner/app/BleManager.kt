package com.lftuner.app

import android.annotation.SuppressLint
import android.bluetooth.*
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import java.util.ArrayDeque
import java.util.UUID

class BleManager(
    private val context: Context,
    private val listener: Listener
) {
    interface Listener {
        fun onDeviceFound(device: BluetoothDevice, rssi: Int, advertisedName: String?)
        fun onConnectionStateChanged(connected: Boolean, deviceName: String?)
        fun onLineReceived(line: String)
        fun onLog(message: String)
    }

    companion object {
        val SVC_UUID: UUID = UUID.fromString("6E400001-B5A3-F393-E0A9-E50E24DCCA9E")
        val RX_UUID: UUID = UUID.fromString("6E400002-B5A3-F393-E0A9-E50E24DCCA9E")
        val TX_UUID: UUID = UUID.fromString("6E400003-B5A3-F393-E0A9-E50E24DCCA9E")
        val CCCD_UUID: UUID = UUID.fromString("00002902-0000-1000-8000-00805F9B34FB")
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val btManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
    private val adapter: BluetoothAdapter? get() = btManager.adapter

    private var gatt: BluetoothGatt? = null
    private var rxChar: BluetoothGattCharacteristic? = null
    private var txChar: BluetoothGattCharacteristic? = null

    private val writeQueue = ArrayDeque<ByteArray>()
    private var isWriting = false
    private val rxBuffer = StringBuilder()
    private var isScanning = false
    private var connectedDeviceName: String? = null

    var isConnected: Boolean = false
        private set

    fun isBluetoothEnabled(): Boolean = adapter?.isEnabled == true

    private val scanCallback = object : ScanCallback() {
        @SuppressLint("MissingPermission")
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val dev = result.device ?: return
            val advName = result.scanRecord?.deviceName ?: dev.name
            mainHandler.post { listener.onDeviceFound(dev, result.rssi, advName) }
        }

        override fun onScanFailed(errorCode: Int) {
            isScanning = false
            mainHandler.post { listener.onLog("Scan BLE gagal (kode: $errorCode)") }
        }
    }

    @SuppressLint("MissingPermission")
    fun startScan() {
        val scanner = adapter?.bluetoothLeScanner
        if (scanner == null) {
            listener.onLog("Bluetooth belum aktif atau tidak didukung.")
            return
        }
        if (isScanning) return
        isScanning = true
        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .build()
        scanner.startScan(null, settings, scanCallback)
    }

    @SuppressLint("MissingPermission")
    fun stopScan() {
        if (!isScanning) return
        isScanning = false
        try {
            adapter?.bluetoothLeScanner?.stopScan(scanCallback)
        } catch (_: Exception) {
        }
    }

    @SuppressLint("MissingPermission")
    fun connect(device: BluetoothDevice, displayName: String? = null) {
        stopScan()
        disconnect()
        connectedDeviceName = displayName?.takeIf { it.isNotBlank() } ?: device.name ?: device.address
        listener.onLog("Menghubungkan ke $connectedDeviceName...")
        gatt = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            device.connectGatt(context, false, gattCallback, BluetoothDevice.TRANSPORT_LE)
        } else {
            device.connectGatt(context, false, gattCallback)
        }
    }

    @SuppressLint("MissingPermission")
    fun disconnect() {
        synchronized(writeQueue) {
            writeQueue.clear()
            isWriting = false
        }
        rxChar = null
        txChar = null
        val g = gatt
        gatt = null
        if (g != null) {
            try {
                g.disconnect()
                g.close()
            } catch (_: Exception) {
            }
        }
        if (isConnected) {
            isConnected = false
            mainHandler.post {
                listener.onConnectionStateChanged(false, null)
                listener.onLog("Terputus")
            }
        }
    }

    fun sendLine(cmd: String) {
        if (!isConnected || rxChar == null || gatt == null) return
        val bytes = (cmd + "\n").toByteArray(Charsets.UTF_8)
        synchronized(writeQueue) {
            var offset = 0
            while (offset < bytes.size) {
                val end = minOf(offset + 20, bytes.size)
                writeQueue.addLast(bytes.copyOfRange(offset, end))
                offset = end
            }
            if (!isWriting) {
                isWriting = true
                processNextWrite()
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun processNextWrite() {
        val chunk: ByteArray? = synchronized(writeQueue) {
            if (writeQueue.isEmpty()) {
                isWriting = false
                null
            } else {
                writeQueue.removeFirst()
            }
        }
        if (chunk == null) return

        val g = gatt
        val ch = rxChar
        if (g == null || ch == null) {
            synchronized(writeQueue) {
                writeQueue.clear()
                isWriting = false
            }
            return
        }

        val writeType = if ((ch.properties and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) != 0) {
            BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
        } else {
            BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
        }

        val ok = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            g.writeCharacteristic(ch, chunk, writeType) == BluetoothStatusCodes.SUCCESS
        } else {
            @Suppress("DEPRECATION")
            ch.writeType = writeType
            @Suppress("DEPRECATION")
            ch.value = chunk
            @Suppress("DEPRECATION")
            g.writeCharacteristic(ch)
        }

        if (!ok) {
            mainHandler.postDelayed({ processNextWrite() }, 25)
        }
    }

    private fun handleIncomingBytes(data: ByteArray) {
        val text = String(data, Charsets.UTF_8)
        synchronized(rxBuffer) {
            rxBuffer.append(text)
            while (true) {
                val idx = rxBuffer.indexOf("\n")
                if (idx < 0) break
                val line = rxBuffer.substring(0, idx).trim()
                rxBuffer.delete(0, idx + 1)
                if (line.isNotEmpty()) {
                    mainHandler.post { listener.onLineReceived(line) }
                }
            }
            if (rxBuffer.length > 512) {
                rxBuffer.clear()
            }
        }
    }

    private val gattCallback = object : BluetoothGattCallback() {
        @SuppressLint("MissingPermission")
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            if (status != BluetoothGatt.GATT_SUCCESS && newState != BluetoothProfile.STATE_CONNECTED) {
                mainHandler.post { listener.onLog("Koneksi GATT terputus (status: $status)") }
                disconnect()
                return
            }
            when (newState) {
                BluetoothProfile.STATE_CONNECTED -> {
                    mainHandler.post { listener.onLog("Terhubung, mencari service Nordic UART...") }
                    g.discoverServices()
                }
                BluetoothProfile.STATE_DISCONNECTED -> {
                    disconnect()
                }
            }
        }

        @SuppressLint("MissingPermission")
        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            if (status != BluetoothGatt.GATT_SUCCESS) {
                mainHandler.post { listener.onLog("Gagal discover service (status: $status)") }
                disconnect()
                return
            }
            val svc = g.getService(SVC_UUID)
            if (svc == null) {
                mainHandler.post { listener.onLog("Service Nordic UART tidak ditemukan di perangkat ini.") }
                disconnect()
                return
            }
            rxChar = svc.getCharacteristic(RX_UUID)
            txChar = svc.getCharacteristic(TX_UUID)
            if (rxChar == null || txChar == null) {
                mainHandler.post { listener.onLog("Karakteristik RX/TX BLE tidak ditemukan.") }
                disconnect()
                return
            }
            g.setCharacteristicNotification(txChar, true)
            val cccd = txChar?.getDescriptor(CCCD_UUID)
            if (cccd != null) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    g.writeDescriptor(cccd, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
                } else {
                    @Suppress("DEPRECATION")
                    cccd.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                    @Suppress("DEPRECATION")
                    g.writeDescriptor(cccd)
                }
            } else {
                markReady()
            }
        }

        override fun onDescriptorWrite(g: BluetoothGatt, descriptor: BluetoothGattDescriptor, status: Int) {
            if (descriptor.uuid == CCCD_UUID) {
                markReady()
            }
        }

        override fun onCharacteristicWrite(
            g: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            status: Int
        ) {
            processNextWrite()
        }

        override fun onCharacteristicChanged(
            g: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray
        ) {
            if (characteristic.uuid == TX_UUID) {
                handleIncomingBytes(value)
            }
        }

        @Deprecated("Deprecated in API 33")
        @Suppress("DEPRECATION")
        override fun onCharacteristicChanged(
            g: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic
        ) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU && characteristic.uuid == TX_UUID) {
                characteristic.value?.let { handleIncomingBytes(it) }
            }
        }
    }

    private fun markReady() {
        isConnected = true
        mainHandler.post {
            listener.onConnectionStateChanged(true, connectedDeviceName)
            listener.onLog("Siap! Terhubung ke $connectedDeviceName")
            sendLine("TEL,1")
            mainHandler.postDelayed({ sendLine("GET") }, 120)
        }
    }
}
