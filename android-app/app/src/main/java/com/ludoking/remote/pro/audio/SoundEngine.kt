package com.ludoking.remote.pro.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import java.util.concurrent.Executors
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

class SoundEngine(private val context: Context) {

    @Volatile
    var soundEnabled: Boolean = true

    @Volatile
    var hapticEnabled: Boolean = true

    private val executor = Executors.newSingleThreadExecutor()
    private val sampleRate = 22050

    private val diceClip: ShortArray = buildSequence(
        listOf(
            ToneSpec(240.0, 0.055, 0.35, Wave.TRIANGLE),
            ToneSpec(320.0, 0.055, 0.35, Wave.TRIANGLE),
            ToneSpec(280.0, 0.055, 0.35, Wave.TRIANGLE),
            ToneSpec(360.0, 0.055, 0.35, Wave.TRIANGLE),
            ToneSpec(430.0, 0.065, 0.38, Wave.TRIANGLE)
        )
    )
    private val hopClips: List<ShortArray> = (0..5).map { idx ->
        buildTone(430.0 + idx * 45.0, 0.075, 0.42, Wave.SINE)
    }
    private val unlockClip: ShortArray = buildSequence(
        listOf(
            ToneSpec(523.25, 0.08, 0.42, Wave.TRIANGLE),
            ToneSpec(659.25, 0.11, 0.45, Wave.TRIANGLE)
        )
    )
    private val captureClip: ShortArray = buildSequence(
        listOf(
            ToneSpec(360.0, 0.09, 0.42, Wave.SAW),
            ToneSpec(220.0, 0.13, 0.45, Wave.SAW),
            ToneSpec(587.33, 0.12, 0.42, Wave.TRIANGLE)
        )
    )
    private val homeClip: ShortArray = buildSequence(
        listOf(
            ToneSpec(523.25, 0.09, 0.45, Wave.TRIANGLE),
            ToneSpec(659.25, 0.09, 0.45, Wave.TRIANGLE),
            ToneSpec(783.99, 0.16, 0.50, Wave.TRIANGLE)
        )
    )
    private val victoryClip: ShortArray = buildSequence(
        listOf(
            ToneSpec(523.25, 0.13, 0.46, Wave.TRIANGLE),
            ToneSpec(659.25, 0.13, 0.46, Wave.TRIANGLE),
            ToneSpec(783.99, 0.13, 0.48, Wave.TRIANGLE),
            ToneSpec(1046.50, 0.28, 0.54, Wave.TRIANGLE)
        )
    )
    private val tapClip: ShortArray = buildTone(690.0, 0.042, 0.28, Wave.SINE)

    fun playDiceRoll() = playClip(diceClip)
    fun playHop(step: Int) = playClip(hopClips[step.coerceAtLeast(0) % hopClips.size])
    fun playUnlock() = playClip(unlockClip)
    fun playCapture() = playClip(captureClip)
    fun playHome() = playClip(homeClip)
    fun playVictory() = playClip(victoryClip)
    fun playRemoteTap() = playClip(tapClip)

    fun haptic(ms: Int = 18) {
        if (!hapticEnabled) return
        val duration = ms.coerceIn(5, 120).toLong()
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val mgr = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                mgr?.defaultVibrator?.vibrate(
                    VibrationEffect.createOneShot(duration, VibrationEffect.DEFAULT_AMPLITUDE)
                )
            } else {
                @Suppress("DEPRECATION")
                val vib = context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    vib?.vibrate(VibrationEffect.createOneShot(duration, VibrationEffect.DEFAULT_AMPLITUDE))
                } else {
                    @Suppress("DEPRECATION")
                    vib?.vibrate(duration)
                }
            }
        } catch (_: Throwable) {
        }
    }

    private fun playClip(samples: ShortArray) {
        if (!soundEnabled) return
        executor.execute {
            var track: AudioTrack? = null
            try {
                val byteCount = samples.size * 2
                track = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_GAME)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(sampleRate)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes(byteCount)
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .build()

                track.write(samples, 0, samples.size)
                track.play()
                val sleepMs = (samples.size * 1000L / sampleRate) + 25L
                Thread.sleep(sleepMs)
            } catch (_: Throwable) {
            } finally {
                try {
                    track?.stop()
                    track?.release()
                } catch (_: Throwable) {
                }
            }
        }
    }

    fun release() {
        executor.shutdownNow()
    }

    private enum class Wave { SINE, TRIANGLE, SAW }

    private data class ToneSpec(val freq: Double, val sec: Double, val amp: Double, val wave: Wave)

    private fun buildTone(freq: Double, sec: Double, amp: Double, wave: Wave): ShortArray {
        val count = (sampleRate * sec).toInt().coerceAtLeast(1)
        val out = ShortArray(count)
        for (i in 0 until count) {
            val t = i.toDouble() / sampleRate
            val env = exp(-5.0 * i / count)
            val phase = (t * freq) % 1.0
            val raw = when (wave) {
                Wave.SINE -> sin(2.0 * PI * phase)
                Wave.TRIANGLE -> 1.0 - 4.0 * kotlin.math.abs(phase - 0.5)
                Wave.SAW -> (2.0 * phase - 1.0) * 0.7 + (Random.nextDouble() - 0.5) * 0.08
            }
            val sample = (raw * env * amp * Short.MAX_VALUE).toInt().coerceIn(
                Short.MIN_VALUE.toInt(),
                Short.MAX_VALUE.toInt()
            )
            out[i] = sample.toShort()
        }
        return out
    }

    private fun buildSequence(specs: List<ToneSpec>): ShortArray {
        val parts = specs.map { buildTone(it.freq, it.sec, it.amp, it.wave) }
        val total = parts.sumOf { it.size }
        val out = ShortArray(total)
        var offset = 0
        for (p in parts) {
            p.copyInto(out, offset)
            offset += p.size
        }
        return out
    }
}
