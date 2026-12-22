package com.pulseeq.app.audio

enum class AudioMode {
    GLOBAL_MIX,
    BUILT_IN_PLAYER
}

data class EqBand(
    val index: Int,
    val centerFreqHz: Int,
    val levelMb: Int,
    val minMb: Int,
    val maxMb: Int
) {
    val label: String
        get() = if (centerFreqHz >= 1000) {
            val khz = centerFreqHz / 1000f
            if (khz == khz.toInt().toFloat()) "${khz.toInt()}k" else String.format("%.1fk", khz)
        } else {
            "$centerFreqHz"
        }

    val dbValue: Float
        get() = levelMb / 100f
}

data class EqPreset(
    val id: String,
    val name: String,
    val nameAr: String,
    val bandRatios: List<Float>, // -1.0f .. 1.0f mapped to minMb..maxMb
    val bassBoost: Float,        // 0f .. 1f
    val virtualizer: Float,      // 0f .. 1f
    val loudness: Float,         // 0f .. 1f
    val isCustom: Boolean = false
)

object DefaultPresets {
    val all = listOf(
        EqPreset("w5_signature", "W5 Signature", "توازن W5", listOf(0.35f, 0.15f, 0.05f, 0.3f, 0.45f), 0.35f, 0.35f, 0.15f),
        EqPreset("w5_bass", "W5 Deep Bass", "بيس W5 عميق", listOf(0.85f, 0.55f, 0f, 0.15f, 0.3f), 0.8f, 0.3f, 0.25f),
        EqPreset("w5_gaming", "W5 Gaming", "ألعاب W5", listOf(-0.25f, 0.1f, 0.45f, 0.7f, 0.55f), 0.1f, 0.65f, 0.3f),
        EqPreset("w5_vocal", "W5 Calls/Vocal", "مكالمات W5", listOf(-0.3f, -0.05f, 0.65f, 0.55f, 0.2f), 0.05f, 0.2f, 0.35f),
        EqPreset("w5_cinema", "W5 Cinema 3D", "سينما W5", listOf(0.6f, 0.25f, 0.1f, 0.4f, 0.55f), 0.5f, 0.85f, 0.25f),
        EqPreset("flat", "Flat", "متوازن", listOf(0f, 0f, 0f, 0f, 0f), 0f, 0f, 0f),
        EqPreset("rock", "Rock", "روك", listOf(0.55f, 0.2f, -0.25f, 0.35f, 0.65f), 0.45f, 0.4f, 0.2f),
        EqPreset("pop", "Pop", "بوب", listOf(-0.15f, 0.35f, 0.6f, 0.35f, -0.1f), 0.25f, 0.35f, 0.3f),
        EqPreset("jazz", "Jazz", "جاز", listOf(0.35f, 0.15f, -0.2f, 0.3f, 0.45f), 0.3f, 0.5f, 0.15f),
        EqPreset("hiphop", "Hip-Hop", "هيب هوب", listOf(0.8f, 0.45f, 0f, 0.15f, 0.4f), 0.8f, 0.3f, 0.35f)
    )
}

data class EqualizerUiState(
    val isEnabled: Boolean = true,
    val audioMode: AudioMode = AudioMode.GLOBAL_MIX,
    val bands: List<EqBand> = emptyList(),
    val bassBoost: Float = 0.35f,
    val virtualizer: Float = 0.35f,
    val loudness: Float = 0.15f,
    val activePresetId: String = "w5_signature",
    val presets: List<EqPreset> = DefaultPresets.all,
    val isDemoPlaying: Boolean = false,
    val isTrackPlaying: Boolean = false,
    val trackName: String? = null,
    val trackProgress: Float = 0f,
    val statusMessage: String = "جاهز لـ ACEFAST W5",
    val bassSupported: Boolean = true,
    val virtualizerSupported: Boolean = true,
    val loudnessSupported: Boolean = true,
    val headsetStatus: HeadsetStatus = HeadsetStatus(),
    val autoEqForW5: Boolean = true
)
