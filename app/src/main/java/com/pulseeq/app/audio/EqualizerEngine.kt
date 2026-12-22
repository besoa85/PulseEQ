package com.pulseeq.app.audio

import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.media.audiofx.Virtualizer

/**
 * Manages Android AudioEffect instances (Equalizer, BassBoost, Virtualizer, LoudnessEnhancer)
 * bound to a given audio session ID (0 for global output mix, or a specific player session ID).
 */
class EqualizerEngine {
    private var equalizer: Equalizer? = null
    private var bassBoost: BassBoost? = null
    private var virtualizer: Virtualizer? = null
    private var loudnessEnhancer: LoudnessEnhancer? = null

    var currentSessionId: Int = 0
        private set

    var bassSupported: Boolean = false
        private set
    var virtualizerSupported: Boolean = false
        private set
    var loudnessSupported: Boolean = false
        private set

    fun attachToSession(sessionId: Int, enabled: Boolean): List<EqBand> {
        release()
        currentSessionId = sessionId

        val bands = mutableListOf<EqBand>()
        try {
            val eq = Equalizer(0, sessionId)
            eq.enabled = enabled
            equalizer = eq

            val numBands = eq.numberOfBands.toInt()
            val range = eq.bandLevelRange
            val minMb = range[0].toInt()
            val maxMb = range[1].toInt()

            for (i in 0 until numBands) {
                val bandIdx = i.toShort()
                val centerHz = eq.getCenterFreq(bandIdx) / 1000
                val level = eq.getBandLevel(bandIdx).toInt()
                bands.add(
                    EqBand(
                        index = i,
                        centerFreqHz = centerHz,
                        levelMb = level,
                        minMb = minMb,
                        maxMb = maxMb
                    )
                )
            }
        } catch (_: Exception) {
            // Fallback 5-band virtual model if device restricts session 0
            val defaultFreqs = listOf(60, 230, 910, 3600, 14000)
            defaultFreqs.forEachIndexed { idx, freq ->
                bands.add(EqBand(idx, freq, 0, -1500, 1500))
            }
        }

        bassSupported = try {
            val bb = BassBoost(0, sessionId)
            bb.enabled = enabled
            bassBoost = bb
            bb.strengthSupported
        } catch (_: Exception) {
            false
        }

        virtualizerSupported = try {
            val vz = Virtualizer(0, sessionId)
            vz.enabled = enabled
            virtualizer = vz
            vz.strengthSupported
        } catch (_: Exception) {
            false
        }

        loudnessSupported = try {
            val le = LoudnessEnhancer(sessionId)
            le.enabled = enabled
            loudnessEnhancer = le
            true
        } catch (_: Exception) {
            false
        }

        return bands
    }

    fun setEnabled(enabled: Boolean) {
        try { equalizer?.enabled = enabled } catch (_: Exception) {}
        try { bassBoost?.enabled = enabled } catch (_: Exception) {}
        try { virtualizer?.enabled = enabled } catch (_: Exception) {}
        try { loudnessEnhancer?.enabled = enabled } catch (_: Exception) {}
    }

    fun setBandLevel(bandIndex: Int, levelMb: Int) {
        try {
            equalizer?.setBandLevel(bandIndex.toShort(), levelMb.toShort())
        } catch (_: Exception) {
        }
    }

    fun setBassStrength(ratio: Float) {
        try {
            val strength = (ratio.coerceIn(0f, 1f) * 1000f).toInt().toShort()
            bassBoost?.setStrength(strength)
        } catch (_: Exception) {
        }
    }

    fun setVirtualizerStrength(ratio: Float) {
        try {
            val strength = (ratio.coerceIn(0f, 1f) * 1000f).toInt().toShort()
            virtualizer?.setStrength(strength)
        } catch (_: Exception) {
        }
    }

    fun setLoudnessGain(ratio: Float) {
        try {
            // Up to +1200 mB (+12 dB)
            val gainMb = (ratio.coerceIn(0f, 1f) * 1200f).toInt()
            loudnessEnhancer?.setTargetGain(gainMb)
        } catch (_: Exception) {
        }
    }

    fun release() {
        try { equalizer?.release() } catch (_: Exception) {}
        try { bassBoost?.release() } catch (_: Exception) {}
        try { virtualizer?.release() } catch (_: Exception) {}
        try { loudnessEnhancer?.release() } catch (_: Exception) {}
        equalizer = null
        bassBoost = null
        virtualizer = null
        loudnessEnhancer = null
    }
}
