package com.example.incallvoicechanger.audio

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

/**
 * Lightweight, zero-dependency real-time PCM16 DSP processor.
 * Runs fully on-device inside the audio thread with no allocations per buffer.
 *
 * For production VoIP quality (formant preservation, ultra-low latency),
 * you can swap the pitch shifter stage with Google Oboe + SoundTouch or Signalsmith Stretch.
 */
class VoiceProcessor(private val sampleRate: Int) {

    @Volatile
    var preset: VoicePreset = VoicePreset.NORMAL

    @Volatile
    var pitchFactor: Float = 1.0f // 0.5f .. 2.0f

    @Volatile
    var echoMix: Float = 0.0f // 0.0f .. 0.75f

    // Dual-head granular pitch-shift ring buffer (window = ~40ms)
    private val pitchBufSize = (sampleRate * 0.08f).toInt().coerceAtLeast(1024)
    private val pitchBuffer = FloatArray(pitchBufSize)
    private var writePos = 0
    private var readPhase = 0f

    // Delay line for echo (~190ms)
    private val delaySize = (sampleRate * 0.19f).toInt().coerceAtLeast(1024)
    private val delayBuffer = FloatArray(delaySize)
    private var delayIdx = 0

    // Robot ring-modulation phase
    private var modPhase = 0.0

    // Simple 1-pole high-pass / low-pass state for Radio preset
    private var hpPrevIn = 0f
    private var hpPrevOut = 0f
    private var lpPrevOut = 0f

    fun processInPlace(samples: ShortArray, count: Int): Float {
        if (count <= 0) return 0f

        val activePreset = preset
        val pitch = pitchFactor.coerceIn(0.5f, 2.0f)
        val echo = echoMix.coerceIn(0f, 0.75f)
        val robotHz = activePreset.robotModFreqHz
        val useRadio = activePreset.radioFilter

        var sumSquares = 0.0
        val halfBuf = pitchBufSize * 0.5f

        for (i in 0 until count) {
            val input = samples[i] / 32768f

            // Write raw sample into pitch ring buffer
            pitchBuffer[writePos] = input

            // 1. Pitch Shifting (dual-tap crossfaded delay line)
            var out = if (abs(pitch - 1.0f) < 0.02f) {
                input
            } else {
                val offsetA = readPhase
                val offsetB = (readPhase + halfBuf) % pitchBufSize

                val sA = readInterpolated(writePos - offsetA)
                val sB = readInterpolated(writePos - offsetB)

                // Triangular crossfade window keeps taps glitch-free
                val norm = offsetA / pitchBufSize
                val weightA = 1f - abs(2f * norm - 1f)
                val weightB = 1f - weightA

                readPhase += (1.0f - pitch)
                while (readPhase < 0f) readPhase += pitchBufSize
                while (readPhase >= pitchBufSize) readPhase -= pitchBufSize

                sA * weightA + sB * weightB
            }

            writePos = (writePos + 1) % pitchBufSize

            // 2. Optional Robot Ring Modulation
            if (robotHz > 0f) {
                val carrier = sin(2.0 * PI * modPhase).toFloat()
                out *= (0.35f + 0.65f * carrier)
                modPhase += robotHz / sampleRate.toDouble()
                if (modPhase >= 1.0) modPhase -= 1.0
            }

            // 3. Optional Radio / Walkie-Talkie Bandpass + Soft Saturation
            if (useRadio) {
                val hp = 0.86f * (hpPrevOut + out - hpPrevIn)
                hpPrevIn = out
                hpPrevOut = hp

                val lp = lpPrevOut + 0.34f * (hp - lpPrevOut)
                lpPrevOut = lp

                out = tanh((lp * 2.1f).toDouble()).toFloat() * 0.9f
            }

            // 4. Optional Echo / Delay Feedback
            if (echo > 0.01f) {
                val delayed = delayBuffer[delayIdx]
                val combined = out + delayed * echo
                delayBuffer[delayIdx] = (out + delayed * (echo * 0.55f)).coerceIn(-1f, 1f)
                delayIdx = (delayIdx + 1) % delaySize
                out = combined
            } else {
                delayBuffer[delayIdx] = 0f
                delayIdx = (delayIdx + 1) % delaySize
            }

            val clipped = out.coerceIn(-0.98f, 0.98f)
            samples[i] = (clipped * 32767f).toInt().toShort()
            sumSquares += (clipped * clipped)
        }

        return sqrt(sumSquares / count).toFloat().coerceIn(0f, 1f)
    }

    private fun readInterpolated(index: Float): Float {
        var wrapped = index % pitchBufSize
        if (wrapped < 0f) wrapped += pitchBufSize
        val idx0 = wrapped.toInt()
        val idx1 = (idx0 + 1) % pitchBufSize
        val frac = wrapped - idx0
        return pitchBuffer[idx0] * (1f - frac) + pitchBuffer[idx1] * frac
    }

    fun reset() {
        pitchBuffer.fill(0f)
        delayBuffer.fill(0f)
        writePos = 0
        readPhase = 0f
        delayIdx = 0
        modPhase = 0.0
        hpPrevIn = 0f
        hpPrevOut = 0f
        lpPrevOut = 0f
    }
}
