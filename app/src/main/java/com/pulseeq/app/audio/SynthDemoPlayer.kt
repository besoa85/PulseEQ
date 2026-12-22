package com.pulseeq.app.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlin.concurrent.thread
import kotlin.math.PI
import kotlin.math.sin

/**
 * Generates a warm, pleasant ambient synth chord loop + sub-bass pulse
 * so the user can test EQ bands, Bass Boost, and Virtualizer immediately.
 */
class SynthDemoPlayer {
    private var audioTrack: AudioTrack? = null
    @Volatile
    private var isPlaying = false
    private var workerThread: Thread? = null

    val sessionId: Int
        get() = audioTrack?.audioSessionId ?: 0

    fun start(onReady: (Int) -> Unit) {
        if (isPlaying) return
        val sampleRate = 44100
        val minBuf = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_STEREO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(4096)

        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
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

        audioTrack = track
        isPlaying = true
        track.play()
        onReady(track.audioSessionId)

        workerThread = thread(start = true, name = "PulseEQ-SynthDemo") {
            val framesPerChunk = 1024
            val buffer = ShortArray(framesPerChunk * 2)
            var sampleIndex = 0L

            // Minor 7th chord progression frequencies (Hz)
            val chords = arrayOf(
                doubleArrayOf(65.41, 130.81, 196.00, 233.08, 311.13, 392.00), // Cm7
                doubleArrayOf(58.27, 116.54, 174.61, 207.65, 261.63, 349.23), // Bb7
                doubleArrayOf(51.91, 103.83, 155.56, 196.00, 233.08, 311.13), // Abmaj7
                doubleArrayOf(49.00, 98.00, 146.83, 174.61, 233.08, 293.66)   // Gm7
            )

            while (isPlaying) {
                for (i in 0 until framesPerChunk) {
                    val t = sampleIndex.toDouble() / sampleRate
                    val chordIdx = ((t / 2.0).toInt()) % chords.size
                    val chord = chords[chordIdx]

                    // Subtle rhythmic bass pulse (120 BPM = 2 beats/sec)
                    val beatPhase = (t * 2.0) % 1.0
                    val bassEnv = kotlin.math.exp(-beatPhase * 4.5)

                    var left = 0.0
                    var right = 0.0

                    // Sub-bass + bass harmonics
                    left += sin(2.0 * PI * chord[0] * t) * 0.35 * (0.4 + 0.6 * bassEnv)
                    right += sin(2.0 * PI * chord[0] * t) * 0.35 * (0.4 + 0.6 * bassEnv)

                    // Warm mid/high pad with slight stereo detune
                    for (c in 1 until chord.size) {
                        val freq = chord[c]
                        val amp = 0.12 / c
                        val pan = if (c % 2 == 0) 0.65 else 0.35
                        val waveL = sin(2.0 * PI * freq * t)
                        val waveR = sin(2.0 * PI * (freq * 1.003) * t)
                        left += waveL * amp * pan
                        right += waveR * amp * (1.0 - pan)
                    }

                    // Soft hi-hat shimmer on off-beats for high-frequency EQ testing
                    val shimmerPhase = (t * 4.0) % 1.0
                    if (shimmerPhase < 0.05) {
                        val hiFreq = 6200.0 + (sampleIndex % 17) * 180.0
                        val hi = sin(2.0 * PI * hiFreq * t) * 0.05 * (1.0 - shimmerPhase / 0.05)
                        left += hi
                        right += hi
                    }

                    val sL = (left.coerceIn(-0.95, 0.95) * Short.MAX_VALUE).toInt().toShort()
                    val sR = (right.coerceIn(-0.95, 0.95) * Short.MAX_VALUE).toInt().toShort()
                    buffer[i * 2] = sL
                    buffer[i * 2 + 1] = sR
                    sampleIndex++
                }
                if (isPlaying) {
                    track.write(buffer, 0, buffer.size)
                }
            }
        }
    }

    fun stop() {
        isPlaying = false
        try {
            workerThread?.join(300)
        } catch (_: InterruptedException) {
        }
        workerThread = null
        try {
            audioTrack?.pause()
            audioTrack?.flush()
            audioTrack?.release()
        } catch (_: Exception) {
        }
        audioTrack = null
    }
}
