package com.auralis.app.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import com.auralis.app.model.AmbientSoundscape
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

/**
 * Lightweight, zero-asset procedural ambient soundscape generator (Soft Rain, Fireside Warmth,
 * Quiet Library, Morning Breeze) mixed gently beneath audiobook narration.
 */
class AmbientAudioMixer(private val scope: CoroutineScope) {

    private var playJob: Job? = null
    @Volatile
    private var currentVolume: Float = 0.18f

    fun start(soundscape: AmbientSoundscape, volume: Float) {
        stop()
        if (soundscape == AmbientSoundscape.NONE) return
        currentVolume = volume.coerceIn(0f, 0.7f)

        playJob = scope.launch(Dispatchers.Default) {
            val sampleRate = 22050
            val minBuf = AudioTrack.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(4096)

            val track = runCatching {
                AudioTrack.Builder()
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
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes(minBuf)
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build()
            }.getOrNull() ?: return@launch

            val buffer = ShortArray(minBuf / 2)
            val random = Random(42)
            var brown = 0.0
            var lowpass = 0.0
            var phase = 0.0

            try {
                track.play()
                while (isActive) {
                    val gain = currentVolume * 0.25f
                    for (i in buffer.indices) {
                        val white = random.nextDouble() * 2.0 - 1.0
                        val sample = when (soundscape) {
                            AmbientSoundscape.SOFT_RAIN -> {
                                // Smooth pink/rain filter
                                lowpass = lowpass * 0.86 + white * 0.14
                                lowpass
                            }
                            AmbientSoundscape.COZY_FIRE -> {
                                // Warm low rumble + occasional gentle crackle
                                brown = (brown + white * 0.04).coerceIn(-1.0, 1.0)
                                val crackle = if (random.nextDouble() < 0.0012) white * 0.9 else 0.0
                                brown * 0.7 + crackle * 0.35
                            }
                            AmbientSoundscape.CAFE_HUM -> {
                                // Deep warm room tone
                                brown = (brown + white * 0.025).coerceIn(-1.0, 1.0)
                                brown * 0.65
                            }
                            AmbientSoundscape.FOREST_BREEZE -> {
                                // Slowly undulating soft breeze
                                phase += 0.00018
                                val swell = 0.55 + 0.45 * sin(phase * 2.0 * PI)
                                lowpass = lowpass * 0.92 + white * 0.08
                                lowpass * swell
                            }
                            AmbientSoundscape.NONE -> 0.0
                        }
                        buffer[i] = (sample * gain * Short.MAX_VALUE)
                            .toInt()
                            .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                            .toShort()
                    }
                    track.write(buffer, 0, buffer.size)
                }
            } finally {
                runCatching {
                    track.stop()
                    track.release()
                }
            }
        }
    }

    fun setVolume(volume: Float) {
        currentVolume = volume.coerceIn(0f, 0.7f)
    }

    fun stop() {
        playJob?.cancel()
        playJob = null
    }
}
