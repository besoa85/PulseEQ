package com.pulseeq.app.audio

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.SystemClock
import android.view.KeyEvent
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class AirPodsStatus(
    val isConnected: Boolean = false,
    val isAppleAirPods: Boolean = false,
    val deviceName: String = "لا توجد سماعة متصلة",
    val leftBattery: Int? = null,
    val rightBattery: Int? = null,
    val caseBattery: Int? = null,
    val genericBattery: Int? = null,
    val isLeftCharging: Boolean = false,
    val isRightCharging: Boolean = false,
    val isCaseCharging: Boolean = false,
    val hasBluetoothPermission: Boolean = false,
    val volumeRatio: Float = 0.5f
)

class AirPodsController(
    private val context: Context,
    private val onHeadphonesConnectedChanged: (Boolean) -> Unit
) {
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val bluetoothManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    private val bluetoothAdapter: BluetoothAdapter? = bluetoothManager?.adapter

    private val _status = MutableStateFlow(AirPodsStatus())
    val status: StateFlow<AirPodsStatus> = _status.asStateFlow()

    private var a2dpProxy: BluetoothProfile? = null
    private var bleScanner: BluetoothLeScanner? = null
    private var isScanning = false
    private var wasConnected = false

    private val audioDeviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
            refreshConnectedDevices()
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
            refreshConnectedDevices()
        }
    }

    private val scanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            parseAppleProximityPacket(result)
        }
    }

    fun start() {
        updatePermissionState()
        refreshVolume()
        try {
            audioManager.registerAudioDeviceCallback(audioDeviceCallback, null)
        } catch (_: Exception) {
        }
        setupA2dpProxy()
        refreshConnectedDevices()
    }

    fun updatePermissionState() {
        val granted = hasRequiredPermissions()
        _status.update { it.copy(hasBluetoothPermission = granted) }
        if (granted) {
            setupA2dpProxy()
            refreshConnectedDevices()
            startBleBatteryScan()
        }
    }

    fun hasRequiredPermissions(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED
        } else {
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH) == PackageManager.PERMISSION_GRANTED
        }
    }

    @SuppressLint("MissingPermission")
    private fun setupA2dpProxy() {
        if (!hasRequiredPermissions()) return
        try {
            bluetoothAdapter?.getProfileProxy(context, object : BluetoothProfile.ServiceListener {
                override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
                    a2dpProxy = proxy
                    refreshConnectedDevices()
                }

                override fun onServiceDisconnected(profile: Int) {
                    a2dpProxy = null
                }
            }, BluetoothProfile.A2DP)
        } catch (_: Exception) {
        }
    }

    @SuppressLint("MissingPermission")
    fun refreshConnectedDevices() {
        var btName: String? = null
        var genericBatt: Int? = null
        var connected = false

        // 1. Check AudioManager output devices (works even without BLUETOOTH_CONNECT on many devices)
        try {
            val outputs = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            val btDevice = outputs.firstOrNull {
                it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                    it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                    (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && it.type == AudioDeviceInfo.TYPE_BLE_HEADSET)
            }
            if (btDevice != null) {
                connected = true
                btName = btDevice.productName?.toString()
            }
        } catch (_: Exception) {
        }

        // 2. Enrich with A2DP connected device info & standard battery level
        if (hasRequiredPermissions()) {
            try {
                val connectedDevices = a2dpProxy?.connectedDevices.orEmpty()
                val first = connectedDevices.firstOrNull()
                if (first != null) {
                    connected = true
                    if (!first.name.isNullOrBlank()) {
                        btName = first.name
                    }
                    genericBatt = readStandardBatteryLevel(first)
                }
            } catch (_: Exception) {
            }
        }

        val displayName = btName?.takeIf { it.isNotBlank() }
            ?: if (connected) "سماعة بلوتوث متصلة" else "لا توجد سماعة متصلة"
        val isAirPods = displayName.contains("airpod", ignoreCase = true)

        _status.update {
            it.copy(
                isConnected = connected,
                isAppleAirPods = isAirPods,
                deviceName = displayName,
                genericBattery = if (connected) genericBatt else null,
                leftBattery = if (connected) it.leftBattery else null,
                rightBattery = if (connected) it.rightBattery else null,
                caseBattery = if (connected) it.caseBattery else null
            )
        }

        if (connected != wasConnected) {
            wasConnected = connected
            onHeadphonesConnectedChanged(connected)
        }

        if (connected && hasRequiredPermissions()) {
            startBleBatteryScan()
        } else if (!connected) {
            stopBleBatteryScan()
        }
    }

    private fun readStandardBatteryLevel(device: BluetoothDevice): Int? {
        return try {
            val method = device.javaClass.getMethod("getBatteryLevel")
            val level = method.invoke(device) as? Int ?: -1
            if (level in 0..100) level else null
        } catch (_: Exception) {
            null
        }
    }

    @SuppressLint("MissingPermission")
    fun startBleBatteryScan() {
        if (isScanning || !hasRequiredPermissions()) return
        val adapter = bluetoothAdapter ?: return
        if (!adapter.isEnabled) return

        try {
            val scanner = adapter.bluetoothLeScanner ?: return
            bleScanner = scanner
            val filter = ScanFilter.Builder()
                .setManufacturerData(0x004C, byteArrayOf(0x07))
                .build()
            val settings = ScanSettings.Builder()
                .setScanMode(ScanSettings.SCAN_MODE_LOW_POWER)
                .build()
            scanner.startScan(listOf(filter), settings, scanCallback)
            isScanning = true
        } catch (_: Exception) {
        }
    }

    @SuppressLint("MissingPermission")
    fun stopBleBatteryScan() {
        if (!isScanning) return
        try {
            bleScanner?.stopScan(scanCallback)
        } catch (_: Exception) {
        }
        isScanning = false
    }

    private fun parseAppleProximityPacket(result: ScanResult) {
        val data = result.scanRecord?.getManufacturerSpecificData(0x004C) ?: return
        // Apple Proximity Pairing packet: byte 0 = 0x07, length >= 15
        if (data.size < 15 || data[0] != 0x07.toByte()) return

        // Byte 6: Left & Right battery nibbles (0..10 -> 0..100%, 15 = disconnected)
        // Byte 7: Case battery (lower nibble) & charging flags (upper nibble)
        val battByte = data[6].toInt() and 0xFF
        val caseAndChargeByte = data[7].toInt() and 0xFF

        val rawLeft = battByte and 0x0F
        val rawRight = (battByte shr 4) and 0x0F
        val rawCase = caseAndChargeByte and 0x0F

        val leftPct = if (rawLeft in 0..10) rawLeft * 10 else null
        val rightPct = if (rawRight in 0..10) rawRight * 10 else null
        val casePct = if (rawCase in 0..10) rawCase * 10 else null

        val chargeFlags = (caseAndChargeByte shr 4) and 0x0F
        val leftCharging = (chargeFlags and 0x01) != 0
        val rightCharging = (chargeFlags and 0x02) != 0
        val caseCharging = (chargeFlags and 0x04) != 0

        if (leftPct != null || rightPct != null || casePct != null) {
            _status.update {
                it.copy(
                    isAppleAirPods = true,
                    leftBattery = leftPct ?: it.leftBattery,
                    rightBattery = rightPct ?: it.rightBattery,
                    caseBattery = casePct ?: it.caseBattery,
                    isLeftCharging = leftCharging,
                    isRightCharging = rightCharging,
                    isCaseCharging = caseCharging
                )
            }
        }
    }

    fun sendMediaKey(keyCode: Int) {
        try {
            val eventTime = SystemClock.uptimeMillis()
            val downEvent = KeyEvent(eventTime, eventTime, KeyEvent.ACTION_DOWN, keyCode, 0)
            val upEvent = KeyEvent(eventTime, eventTime, KeyEvent.ACTION_UP, keyCode, 0)
            audioManager.dispatchMediaKeyEvent(downEvent)
            audioManager.dispatchMediaKeyEvent(upEvent)
        } catch (_: Exception) {
        }
    }

    fun refreshVolume() {
        try {
            val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
            val current = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
            _status.update { it.copy(volumeRatio = (current.toFloat() / max.toFloat()).coerceIn(0f, 1f)) }
        } catch (_: Exception) {
        }
    }

    fun setMediaVolume(ratio: Float) {
        try {
            val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
            val target = (ratio.coerceIn(0f, 1f) * max).toInt().coerceIn(0, max)
            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
            _status.update { it.copy(volumeRatio = ratio.coerceIn(0f, 1f)) }
        } catch (_: Exception) {
        }
    }

    fun release() {
        stopBleBatteryScan()
        try {
            audioManager.unregisterAudioDeviceCallback(audioDeviceCallback)
        } catch (_: Exception) {
        }
        try {
            bluetoothAdapter?.closeProfileProxy(BluetoothProfile.A2DP, a2dpProxy)
        } catch (_: Exception) {
        }
    }
}
