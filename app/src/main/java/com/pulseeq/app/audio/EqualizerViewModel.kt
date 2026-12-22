package com.pulseeq.app.audio

import android.app.Application
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import android.view.KeyEvent
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.roundToInt

class EqualizerViewModel(application: Application) : AndroidViewModel(application) {

    private val prefs = application.getSharedPreferences("pulse_eq_prefs", Context.MODE_PRIVATE)
    private val engine = EqualizerEngine()
    private val synthDemo = SynthDemoPlayer()
    private var mediaPlayer: MediaPlayer? = null
    private var progressJob: Job? = null

    private val _uiState = MutableStateFlow(EqualizerUiState())
    val uiState: StateFlow<EqualizerUiState> = _uiState.asStateFlow()

    private val headsetController = HeadsetController(application) { connected ->
        if (connected && _uiState.value.autoEqForW5) {
            val w5Preset = _uiState.value.presets.firstOrNull { it.id == "w5_signature" }
            if (w5Preset != null) {
                applyPreset(w5Preset)
            }
        }
    }

    init {
        loadSavedCustomPresets()
        attachGlobalSession()
        loadSavedSettings()
        headsetController.start()
        viewModelScope.launch {
            headsetController.status.collect { hsStatus ->
                _uiState.update { it.copy(headsetStatus = hsStatus) }
            }
        }
    }

    private fun attachGlobalSession() {
        val enabled = _uiState.value.isEnabled
        val bands = engine.attachToSession(0, enabled)
        _uiState.update {
            it.copy(
                audioMode = AudioMode.GLOBAL_MIX,
                bands = bands,
                bassSupported = engine.bassSupported,
                virtualizerSupported = engine.virtualizerSupported,
                loudnessSupported = engine.loudnessSupported,
                statusMessage = "متصل بصوت النظام (Global Mix)"
            )
        }
        applyCurrentEffectsToEngine()
    }

    fun togglePower() {
        val newEnabled = !_uiState.value.isEnabled
        engine.setEnabled(newEnabled)
        _uiState.update {
            it.copy(
                isEnabled = newEnabled,
                statusMessage = if (newEnabled) "المعادل مفعّل" else "المعادل متوقف (Bypass)"
            )
        }
        if (newEnabled && _uiState.value.audioMode == AudioMode.GLOBAL_MIX) {
            startForegroundService()
        } else if (!newEnabled) {
            stopForegroundService()
        }
        saveSettings()
    }

    fun switchMode(mode: AudioMode) {
        if (mode == _uiState.value.audioMode) return
        if (mode == AudioMode.GLOBAL_MIX) {
            stopDemo()
            stopTrack()
            attachGlobalSession()
            if (_uiState.value.isEnabled) startForegroundService()
        } else {
            stopForegroundService()
            _uiState.update {
                it.copy(
                    audioMode = AudioMode.BUILT_IN_PLAYER,
                    statusMessage = "وضع المشغل الداخلي — اختر ملفاً أو شغّل الصوت التجريبي"
                )
            }
        }
    }

    fun setBandLevel(bandIndex: Int, levelMb: Int) {
        val updatedBands = _uiState.value.bands.map { band ->
            if (band.index == bandIndex) {
                val clamped = levelMb.coerceIn(band.minMb, band.maxMb)
                engine.setBandLevel(bandIndex, clamped)
                band.copy(levelMb = clamped)
            } else {
                band
            }
        }
        _uiState.update {
            it.copy(bands = updatedBands, activePresetId = "custom_unsaved")
        }
        saveSettings()
    }

    fun setBassBoost(ratio: Float) {
        val clamped = ratio.coerceIn(0f, 1f)
        engine.setBassStrength(clamped)
        _uiState.update { it.copy(bassBoost = clamped, activePresetId = "custom_unsaved") }
        saveSettings()
    }

    fun setVirtualizer(ratio: Float) {
        val clamped = ratio.coerceIn(0f, 1f)
        engine.setVirtualizerStrength(clamped)
        _uiState.update { it.copy(virtualizer = clamped, activePresetId = "custom_unsaved") }
        saveSettings()
    }

    fun setLoudness(ratio: Float) {
        val clamped = ratio.coerceIn(0f, 1f)
        engine.setLoudnessGain(clamped)
        _uiState.update { it.copy(loudness = clamped, activePresetId = "custom_unsaved") }
        saveSettings()
    }

    fun applyPreset(preset: EqPreset) {
        val currentBands = _uiState.value.bands
        val updatedBands = currentBands.mapIndexed { idx, band ->
            val ratio = if (preset.bandRatios.isNotEmpty()) {
                val mappedIdx = (idx.toFloat() / currentBands.size.coerceAtLeast(1) * preset.bandRatios.size)
                    .toInt().coerceIn(0, preset.bandRatios.lastIndex)
                preset.bandRatios[mappedIdx]
            } else 0f

            val targetMb = if (ratio >= 0f) {
                (ratio * band.maxMb).roundToInt()
            } else {
                (-ratio * band.minMb).roundToInt()
            }.coerceIn(band.minMb, band.maxMb)

            engine.setBandLevel(band.index, targetMb)
            band.copy(levelMb = targetMb)
        }

        engine.setBassStrength(preset.bassBoost)
        engine.setVirtualizerStrength(preset.virtualizer)
        engine.setLoudnessGain(preset.loudness)

        _uiState.update {
            it.copy(
                bands = updatedBands,
                bassBoost = preset.bassBoost,
                virtualizer = preset.virtualizer,
                loudness = preset.loudness,
                activePresetId = preset.id,
                statusMessage = "تم تطبيق وضع: ${preset.nameAr}"
            )
        }
        saveSettings()
    }

    fun saveCustomPreset(name: String) {
        val cleanName = name.trim().ifEmpty { "إعداد مخصص" }
        val state = _uiState.value
        val ratios = state.bands.map { band ->
            if (band.levelMb >= 0 && band.maxMb > 0) band.levelMb.toFloat() / band.maxMb
            else if (band.levelMb < 0 && band.minMb < 0) -(band.levelMb.toFloat() / band.minMb)
            else 0f
        }
        val newPreset = EqPreset(
            id = "custom_${System.currentTimeMillis()}",
            name = cleanName,
            nameAr = cleanName,
            bandRatios = ratios,
            bassBoost = state.bassBoost,
            virtualizer = state.virtualizer,
            loudness = state.loudness,
            isCustom = true
        )
        val updated = state.presets + newPreset
        _uiState.update {
            it.copy(
                presets = updated,
                activePresetId = newPreset.id,
                statusMessage = "تم حفظ الإعداد: $cleanName"
            )
        }
        persistCustomPresets(updated.filter { it.isCustom })
    }

    fun deleteCustomPreset(presetId: String) {
        val updated = _uiState.value.presets.filterNot { it.id == presetId && it.isCustom }
        _uiState.update {
            it.copy(
                presets = updated,
                activePresetId = if (it.activePresetId == presetId) "flat" else it.activePresetId
            )
        }
        persistCustomPresets(updated.filter { it.isCustom })
    }

    fun toggleDemoSynth() {
        if (_uiState.value.isDemoPlaying) {
            stopDemo()
            if (_uiState.value.audioMode == AudioMode.GLOBAL_MIX) {
                attachGlobalSession()
            }
        } else {
            stopTrack()
            synthDemo.start { sessionId ->
                val bands = engine.attachToSession(sessionId, _uiState.value.isEnabled)
                _uiState.update {
                    it.copy(
                        audioMode = AudioMode.BUILT_IN_PLAYER,
                        bands = mergeBandLevels(bands, it.bands),
                        isDemoPlaying = true,
                        bassSupported = engine.bassSupported,
                        virtualizerSupported = engine.virtualizerSupported,
                        loudnessSupported = engine.loudnessSupported,
                        statusMessage = "تشغيل الصوت التجريبي (Synth Demo)"
                    )
                }
                applyCurrentEffectsToEngine()
            }
        }
    }

    private fun stopDemo() {
        if (_uiState.value.isDemoPlaying) {
            synthDemo.stop()
            _uiState.update { it.copy(isDemoPlaying = false) }
        }
    }

    fun playAudioUri(uri: Uri) {
        stopDemo()
        stopTrack()

        val ctx = getApplication<Application>()
        val fileName = queryFileName(ctx, uri) ?: "ملف صوتي"

        try {
            val mp = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                setDataSource(ctx, uri)
                isLooping = true
                prepare()
                start()
            }
            mediaPlayer = mp
            val bands = engine.attachToSession(mp.audioSessionId, _uiState.value.isEnabled)
            _uiState.update {
                it.copy(
                    audioMode = AudioMode.BUILT_IN_PLAYER,
                    bands = mergeBandLevels(bands, it.bands),
                    isTrackPlaying = true,
                    trackName = fileName,
                    trackProgress = 0f,
                    bassSupported = engine.bassSupported,
                    virtualizerSupported = engine.virtualizerSupported,
                    loudnessSupported = engine.loudnessSupported,
                    statusMessage = "جاري تشغيل: $fileName"
                )
            }
            applyCurrentEffectsToEngine()
            startProgressTracker()
        } catch (e: Exception) {
            _uiState.update {
                it.copy(statusMessage = "تعذّر تشغيل الملف: ${e.localizedMessage ?: "خطأ"}")
            }
        }
    }

    fun toggleTrackPlayPause() {
        val mp = mediaPlayer ?: return
        if (mp.isPlaying) {
            mp.pause()
            _uiState.update { it.copy(isTrackPlaying = false, statusMessage = "متوقف مؤقتاً") }
        } else {
            mp.start()
            _uiState.update { it.copy(isTrackPlaying = true, statusMessage = "جاري تشغيل: ${it.trackName}") }
        }
    }

    fun seekTrack(progress: Float) {
        val mp = mediaPlayer ?: return
        if (mp.duration > 0) {
            mp.seekTo((progress.coerceIn(0f, 1f) * mp.duration).toInt())
            _uiState.update { it.copy(trackProgress = progress) }
        }
    }

    private fun stopTrack() {
        progressJob?.cancel()
        progressJob = null
        try {
            mediaPlayer?.stop()
            mediaPlayer?.release()
        } catch (_: Exception) {
        }
        mediaPlayer = null
        _uiState.update { it.copy(isTrackPlaying = false, trackName = null, trackProgress = 0f) }
    }

    private fun startProgressTracker() {
        progressJob?.cancel()
        progressJob = viewModelScope.launch {
            while (isActive) {
                val mp = mediaPlayer
                if (mp != null && mp.isPlaying && mp.duration > 0) {
                    val p = mp.currentPosition.toFloat() / mp.duration.toFloat()
                    _uiState.update { it.copy(trackProgress = p.coerceIn(0f, 1f)) }
                }
                delay(250)
            }
        }
    }

    private fun mergeBandLevels(newBands: List<EqBand>, oldBands: List<EqBand>): List<EqBand> {
        if (oldBands.isEmpty()) return newBands
        return newBands.mapIndexed { idx, band ->
            val old = oldBands.getOrNull(idx)
            if (old != null) band.copy(levelMb = old.levelMb.coerceIn(band.minMb, band.maxMb)) else band
        }
    }

    private fun applyCurrentEffectsToEngine() {
        val s = _uiState.value
        engine.setEnabled(s.isEnabled)
        s.bands.forEach { engine.setBandLevel(it.index, it.levelMb) }
        engine.setBassStrength(s.bassBoost)
        engine.setVirtualizerStrength(s.virtualizer)
        engine.setLoudnessGain(s.loudness)
    }

    private fun startForegroundService() {
        val ctx = getApplication<Application>()
        val intent = Intent(ctx, EqualizerForegroundService::class.java)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                ctx.startForegroundService(intent)
            } else {
                ctx.startService(intent)
            }
        } catch (_: Exception) {
        }
    }

    private fun stopForegroundService() {
        val ctx = getApplication<Application>()
        try {
            ctx.stopService(Intent(ctx, EqualizerForegroundService::class.java))
        } catch (_: Exception) {
        }
    }

    private fun queryFileName(context: Context, uri: Uri): String? {
        return try {
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (cursor.moveToFirst() && nameIndex >= 0) cursor.getString(nameIndex) else null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun saveSettings() {
        val s = _uiState.value
        prefs.edit()
            .putBoolean("enabled", s.isEnabled)
            .putFloat("bass", s.bassBoost)
            .putFloat("virt", s.virtualizer)
            .putFloat("loud", s.loudness)
            .putString("preset", s.activePresetId)
            .putString("bands", s.bands.joinToString(",") { it.levelMb.toString() })
            .apply()
    }

    private fun loadSavedSettings() {
        val enabled = prefs.getBoolean("enabled", true)
        val bass = prefs.getFloat("bass", 0.25f)
        val virt = prefs.getFloat("virt", 0.2f)
        val loud = prefs.getFloat("loud", 0.1f)
        val presetId = prefs.getString("preset", "flat") ?: "flat"
        val savedBandsStr = prefs.getString("bands", null)
        val savedLevels = savedBandsStr?.split(",")?.mapNotNull { it.toIntOrNull() }

        val updatedBands = _uiState.value.bands.mapIndexed { idx, band ->
            val lvl = savedLevels?.getOrNull(idx)?.coerceIn(band.minMb, band.maxMb) ?: band.levelMb
            band.copy(levelMb = lvl)
        }

        _uiState.update {
            it.copy(
                isEnabled = enabled,
                bassBoost = bass,
                virtualizer = virt,
                loudness = loud,
                activePresetId = presetId,
                bands = updatedBands
            )
        }
        applyCurrentEffectsToEngine()
    }

    private fun persistCustomPresets(customs: List<EqPreset>) {
        val arr = JSONArray()
        customs.forEach { p ->
            val obj = JSONObject().apply {
                put("id", p.id)
                put("name", p.name)
                put("bass", p.bassBoost.toDouble())
                put("virt", p.virtualizer.toDouble())
                put("loud", p.loudness.toDouble())
                put("ratios", JSONArray(p.bandRatios.map { it.toDouble() }))
            }
            arr.put(obj)
        }
        prefs.edit().putString("custom_presets", arr.toString()).apply()
    }

    private fun loadSavedCustomPresets() {
        val raw = prefs.getString("custom_presets", null) ?: return
        try {
            val arr = JSONArray(raw)
            val customs = mutableListOf<EqPreset>()
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val ratiosArr = obj.getJSONArray("ratios")
                val ratios = List(ratiosArr.length()) { idx -> ratiosArr.getDouble(idx).toFloat() }
                customs.add(
                    EqPreset(
                        id = obj.getString("id"),
                        name = obj.getString("name"),
                        nameAr = obj.getString("name"),
                        bandRatios = ratios,
                        bassBoost = obj.getDouble("bass").toFloat(),
                        virtualizer = obj.getDouble("virt").toFloat(),
                        loudness = obj.getDouble("loud").toFloat(),
                        isCustom = true
                    )
                )
            }
            _uiState.update { it.copy(presets = DefaultPresets.all + customs) }
        } catch (_: Exception) {
        }
    }

    fun onBluetoothPermissionUpdated() {
        headsetController.updatePermissionState()
    }

    fun refreshHeadset() {
        headsetController.refreshConnectedDevices()
        headsetController.refreshVolume()
    }

    fun toggleAutoEqForW5() {
        val next = !_uiState.value.autoEqForW5
        _uiState.update { it.copy(autoEqForW5 = next) }
        prefs.edit().putBoolean("auto_eq_w5", next).apply()
    }

    fun toggleFinderTone(channel: FinderChannel) = headsetController.toggleFinderTone(channel)

    fun sendMediaPrevious() = headsetController.sendMediaKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS)

    fun sendMediaPlayPause() = headsetController.sendMediaKey(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)

    fun sendMediaNext() = headsetController.sendMediaKey(KeyEvent.KEYCODE_MEDIA_NEXT)

    fun setMediaVolume(ratio: Float) = headsetController.setMediaVolume(ratio)

    override fun onCleared() {
        super.onCleared()
        stopDemo()
        stopTrack()
        headsetController.release()
        engine.release()
    }
}
