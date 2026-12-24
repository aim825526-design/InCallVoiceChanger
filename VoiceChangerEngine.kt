package com.example.incallvoicechanger.audio

import android.annotation.SuppressLint
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.os.Process
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Singleton audio loopback engine capturing from the microphone, applying [VoiceProcessor],
 * and playing back via [AudioTrack].
 *
 * NOTE: On unrooted Android devices (Android 9+), third-party apps cannot directly inject
 * processed audio into the cellular GSM/VoLTE uplink stream. This engine works for:
 *  - Live headphone monitoring & testing
 *  - Integration as the audio stage inside your own VoIP (WebRTC/SIP) calling app
 *  - Acoustic speakerphone / external audio interface routing
 */
object VoiceChangerEngine {

    private const val SAMPLE_RATE = 44100
    private val processor = VoiceProcessor(SAMPLE_RATE)

    private val running = AtomicBoolean(false)
    private var audioThread: Thread? = null

    private val _isRunning = MutableStateFlow(false)
    val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

    private val _audioLevel = MutableStateFlow(0f)
    val audioLevel: StateFlow<Float> = _audioLevel.asStateFlow()

    private val _selectedPreset = MutableStateFlow(VoicePreset.NORMAL)
    val selectedPreset: StateFlow<VoicePreset> = _selectedPreset.asStateFlow()

    private val _pitchFactor = MutableStateFlow(1.0f)
    val pitchFactor: StateFlow<Float> = _pitchFactor.asStateFlow()

    private val _echoMix = MutableStateFlow(0.0f)
    val echoMix: StateFlow<Float> = _echoMix.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    fun selectPreset(preset: VoicePreset) {
        _selectedPreset.value = preset
        _pitchFactor.value = preset.defaultPitch
        _echoMix.value = preset.defaultEcho
        processor.preset = preset
        processor.pitchFactor = preset.defaultPitch
        processor.echoMix = preset.defaultEcho
    }

    fun setPitch(value: Float) {
        val clamped = value.coerceIn(0.5f, 2.0f)
        _pitchFactor.value = clamped
        processor.pitchFactor = clamped
    }

    fun setEcho(value: Float) {
        val clamped = value.coerceIn(0f, 0.75f)
        _echoMix.value = clamped
        processor.echoMix = clamped
    }

    @SuppressLint("MissingPermission")
    fun start() {
        if (!running.compareAndSet(false, true)) return
        _errorMessage.value = null
        processor.reset()

        audioThread = Thread({
            Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)

            val minRecordBuf = AudioRecord.getMinBufferSize(
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            )
            val minTrackBuf = AudioTrack.getMinBufferSize(
                SAMPLE_RATE,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            )

            if (minRecordBuf <= 0 || minTrackBuf <= 0) {
                _errorMessage.value = "Audio hardware does not support 44.1 kHz PCM16 mono."
                stopInternal()
                return@Thread
            }

            val frameSize = 512
            val recordBufSize = maxOf(minRecordBuf * 2, frameSize * 4)
            val trackBufSize = maxOf(minTrackBuf * 2, frameSize * 4)

            val recorder = AudioRecord(
                MediaRecorder.AudioSource.MIC,
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                recordBufSize
            )

            val track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(SAMPLE_RATE)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(trackBufSize)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()

            if (recorder.state != AudioRecord.STATE_INITIALIZED ||
                track.state != AudioTrack.STATE_INITIALIZED
            ) {
                _errorMessage.value = "Could not initialize microphone or audio output."
                runCatching { recorder.release() }
                runCatching { track.release() }
                stopInternal()
                return@Thread
            }

            val buffer = ShortArray(frameSize)

            try {
                recorder.startRecording()
                track.play()
                _isRunning.value = true

                while (running.get()) {
                    val read = recorder.read(buffer, 0, buffer.size)
                    if (read > 0) {
                        val rms = processor.processInPlace(buffer, read)
                        _audioLevel.value = rms
                        track.write(buffer, 0, read)
                    }
                }
            } catch (e: Exception) {
                _errorMessage.value = e.message ?: "Audio processing error."
            } finally {
                runCatching { recorder.stop() }
                runCatching { recorder.release() }
                runCatching { track.stop() }
                runCatching { track.release() }
                stopInternal()
            }
        }, "VoiceChangerAudioThread").also { it.start() }
    }

    fun stop() {
        running.set(false)
        audioThread?.join(500)
        audioThread = null
        stopInternal()
    }

    private fun stopInternal() {
        running.set(false)
        _isRunning.value = false
        _audioLevel.value = 0f
    }
}
