package com.pulseeq.app.audio

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothA2dp
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothCodecConfig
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
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Build
import android.os.SystemClock
import android.view.KeyEvent
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlin.concurrent.thread
import kotlin.math.PI
import kotlin.math.sin

enum class FinderChannel {
    NONE,
    LEFT,
    RIGHT,
    BOTH
}

data class HeadsetStatus(
    val isConnected: Boolean = false,
    val isAcefastW5: Boolean = false,
    val isAppleAirPods: Boolean = false,
    val deviceName: String = "في انتظار توصيل ACEFAST W5",
    val codecName: String = "SBC / AAC",
    val leftBattery: Int? = null,
    val rightBattery: Int? = null,
    val caseBattery: Int? = null,
    val genericBattery: Int? = null,
    val isLeftCharging: Boolean = false,
    val isRightCharging: Boolean = false,
    val isCaseCharging: Boolean = false,
    val hasBluetoothPermission: Boolean = false,
    val volumeRatio: Float = 0.5f,
    val finderChannel: FinderChannel = FinderChannel.NONE
)

class HeadsetController(
    private val context: Context,
    private val onHeadphonesConnectedChanged: (Boolean) -> Unit
) {
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val bluetoothManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    private val bluetoothAdapter: BluetoothAdapter? = bluetoothManager?.adapter

    private val _status = MutableStateFlow(HeadsetStatus())
    val status: StateFlow<HeadsetStatus> = _status.asStateFlow()

    private var a2dpProxy: BluetoothA2dp? = null
    private var bleScanner: BluetoothLeScanner? = null
    private var isScanning = false
    private var wasConnected = false

    @Volatile
    private var isFinderPlaying = false
    private var finderThread: Thread? = null
    private var finderTrack: AudioTrack? = null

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
                    a2dpProxy = proxy as? BluetoothA2dp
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
        var codec = "SBC / AAC"
        var connected = false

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

        if (hasRequiredPermissions()) {
            try {
                val proxy = a2dpProxy
                val connectedDevices = proxy?.connectedDevices.orEmpty()
                val first = connectedDevices.firstOrNull()
                if (first != null) {
                    connected = true
                    if (!first.name.isNullOrBlank()) {
                        btName = first.name
                    }
                    genericBatt = readStandardBatteryLevel(first)
                    codec = readActiveCodec(proxy, first) ?: codec
                }
            } catch (_: Exception) {
            }
        }

        val displayName = btName?.takeIf { it.isNotBlank() }
            ?: if (connected) "سماعة بلوتوث متصلة" else "في انتظار توصيل ACEFAST W5"
        val isAcefast = displayName.contains("acefast", ignoreCase = true) ||
            displayName.contains("w5", ignoreCase = true)
        val isAirPods = displayName.contains("airpod", ignoreCase = true)

        _status.update {
            it.copy(
                isConnected = connected,
                isAcefastW5 = isAcefast,
                isAppleAirPods = isAirPods,
                deviceName = displayName,
                codecName = if (connected) codec else "غير متصل",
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

        if (connected && hasRequiredPermissions() && isAirPods) {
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

    private fun readActiveCodec(proxy: BluetoothA2dp?, device: BluetoothDevice): String? {
        if (proxy == null) return null
        return try {
            val method = proxy.javaClass.getMethod("getCodecStatus", BluetoothDevice::class.java)
            val codecStatus = method.invoke(proxy, device) ?: return null
            val configMethod = codecStatus.javaClass.getMethod("getCodecConfig")
            val config = configMethod.invoke(codecStatus) as? BluetoothCodecConfig ?: return null
            when (config.codecType) {
                BluetoothCodecConfig.SOURCE_CODEC_TYPE_SBC -> "SBC (BT 5.4)"
                BluetoothCodecConfig.SOURCE_CODEC_TYPE_AAC -> "AAC HD (BT 5.4)"
                BluetoothCodecConfig.SOURCE_CODEC_TYPE_APTX -> "aptX"
                BluetoothCodecConfig.SOURCE_CODEC_TYPE_APTX_HD -> "aptX HD"
                BluetoothCodecConfig.SOURCE_CODEC_TYPE_LDAC -> "LDAC"
                else -> "AAC / SBC"
            }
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
        if (data.size < 15 || data[0] != 0x07.toByte()) return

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

    /**
     * Plays a high-visibility locating chime on Left, Right, or Both earbuds
     * to help find a misplaced ACEFAST W5 earbud.
     */
    fun toggleFinderTone(channel: FinderChannel) {
        if (channel == FinderChannel.NONE || _status.value.finderChannel == channel) {
            stopFinderTone()
            return
        }
        stopFinderTone()

        val sampleRate = 44100
        val minBuf = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_STEREO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(4096)

        try {
            val track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                        .build()
                )
                .setBufferSizeInBytes(minBuf * 2)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()

            finderTrack = track
            isFinderPlaying = true
            _status.update { it.copy(finderChannel = channel) }
            track.play()

            finderThread = thread(start = true, name = "W5-EarbudFinder") {
                val frames = 1024
                val buf = ShortArray(frames * 2)
                var sampleIdx = 0L

                while (isFinderPlaying) {
                    for (i in 0 until frames) {
                        val t = sampleIdx.toDouble() / sampleRate
                        // Pulsing 2.8kHz - 3.6kHz chirp (3 beeps per second)
                        val pulsePhase = (t * 3.0) % 1.0
                        val env = if (pulsePhase < 0.45) 0.9 else 0.0
                        val freq = if (pulsePhase < 0.22) 2800.0 else 3600.0
                        val sample = (sin(2.0 * PI * freq * t) * env * Short.MAX_VALUE * 0.85)
                            .toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()

                        buf[i * 2] = if (channel == FinderChannel.LEFT || channel == FinderChannel.BOTH) sample else 0
                        buf[i * 2 + 1] = if (channel == FinderChannel.RIGHT || channel == FinderChannel.BOTH) sample else 0
                        sampleIdx++
                    }
                    if (isFinderPlaying) {
                        track.write(buf, 0, buf.size)
                    }
                }
            }
        } catch (_: Exception) {
            stopFinderTone()
        }
    }

    fun stopFinderTone() {
        isFinderPlaying = false
        try {
            finderThread?.join(250)
        } catch (_: InterruptedException) {
        }
        finderThread = null
        try {
            finderTrack?.pause()
            finderTrack?.flush()
            finderTrack?.release()
        } catch (_: Exception) {
        }
        finderTrack = null
        _status.update { it.copy(finderChannel = FinderChannel.NONE) }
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
        stopFinderTone()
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
