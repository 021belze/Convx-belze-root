/**
 * Music Recognition Feature
 * 
 * This feature is based on the original MusicRecognizer project by Aleksey Saenko.
 * Original project: https://github.com/aleksey-saenko/MusicRecognizer
 * 
 * Special thanks to Aleksey Saenko for the music recognition implementation.
 */

package com.convx.music.recognition

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import androidx.core.content.ContextCompat
import com.music.shazamkit.Shazam
import com.music.shazamkit.models.RecognitionStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.util.concurrent.atomic.AtomicLong

/**
 * Service for recognizing music using audio fingerprinting.
 * Records audio from the microphone, generates a Shazam-compatible fingerprint,
 * and sends it to the Shazam API for recognition.
 */
object MusicRecognitionService {
    
    // Recording parameters
    private const val RECORDING_SAMPLE_RATE = 16000
    private const val FALLBACK_SAMPLE_RATE = 44100
    private const val CHANNEL_CONFIG = AudioFormat.CHANNEL_IN_MONO
    private const val AUDIO_FORMAT = AudioFormat.ENCODING_PCM_16BIT
    private const val RECORDING_DURATION_MS = 10000L
    
    private val _recognitionStatus = MutableStateFlow<RecognitionStatus>(RecognitionStatus.Ready)
    val recognitionStatus: StateFlow<RecognitionStatus> = _recognitionStatus.asStateFlow()

    private val sessionMutex = Mutex()
    private val sessionToken = AtomicLong(0L)
    @Volatile
    private var activeJob: kotlinx.coroutines.Job? = null
    
    fun hasRecordPermission(context: Context): Boolean {
        return ContextCompat.checkSelfPermission(
            context, 
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
    }
    
    /**
     * Start the music recognition process.
     * Records audio, generates fingerprint, and queries Shazam API.
     */
    @SuppressLint("MissingPermission")
    suspend fun recognize(context: Context): RecognitionStatus = withContext(Dispatchers.IO) {
        val myToken = sessionToken.incrementAndGet()
        activeJob?.cancel()
        val currentJob = coroutineContext[kotlinx.coroutines.Job]
        activeJob = currentJob

        fun publishIfCurrent(status: RecognitionStatus): RecognitionStatus {
            if (sessionToken.get() == myToken) {
                _recognitionStatus.value = status
            }
            return status
        }

        sessionMutex.withLock {
            if (sessionToken.get() != myToken || !isActive) {
                return@withLock _recognitionStatus.value
            }

            if (!hasRecordPermission(context)) {
                return@withLock publishIfCurrent(RecognitionStatus.Error("Microphone permission not granted"))
            }

            publishIfCurrent(RecognitionStatus.Listening)

            try {
                // Step 1: Record audio (prefer 16kHz directly to eliminate resampling distortion)
                var actualSampleRate = RECORDING_SAMPLE_RATE
                val audioData = try {
                    recordAudio(RECORDING_SAMPLE_RATE, myToken)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    if (sessionToken.get() != myToken || !isActive) throw CancellationException("Session superseded")
                    actualSampleRate = FALLBACK_SAMPLE_RATE
                    recordAudio(FALLBACK_SAMPLE_RATE, myToken)
                }

                if (sessionToken.get() != myToken || !isActive) return@withLock _recognitionStatus.value

                if (audioData.isEmpty()) {
                    return@withLock publishIfCurrent(RecognitionStatus.Error("No audio recorded from microphone"))
                }

                publishIfCurrent(RecognitionStatus.Processing)

                // Step 2: Ensure 16kHz PCM
                val pcmData = if (actualSampleRate == VibraSignature.REQUIRED_SAMPLE_RATE) {
                    audioData
                } else {
                    val decodedAudio = DecodedAudio(
                        data = audioData,
                        channelCount = 1,
                        sampleRate = actualSampleRate,
                        pcmEncoding = AUDIO_FORMAT
                    )
                    val resampled = AudioResampler.resample(
                        decodedAudio,
                        VibraSignature.REQUIRED_SAMPLE_RATE
                    ).getOrElse { error ->
                        return@withLock publishIfCurrent(RecognitionStatus.Error("Failed to resample audio: ${error.message}"))
                    }
                    resampled.data
                }

                // Verify format
                require(
                    pcmData.isNotEmpty() &&
                        pcmData.size % 2 == 0
                ) { "Invalid audio format for fingerprint generation" }

                // Step 3: Generate fingerprint using pure Kotlin signature generator
                val signature = try {
                    VibraSignature.fromI16(pcmData)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    return@withLock publishIfCurrent(RecognitionStatus.Error("Failed to generate fingerprint: ${e.message}"))
                }

                if (sessionToken.get() != myToken || !isActive) return@withLock _recognitionStatus.value

                // Step 4: Send to Shazam API
                val sampleDurationMs = (pcmData.size / 2) * 1000L / VibraSignature.REQUIRED_SAMPLE_RATE

                val result = Shazam.recognize(signature, sampleDurationMs)

                if (sessionToken.get() != myToken || !isActive) return@withLock _recognitionStatus.value

                result.fold(
                    onSuccess = { recognitionResult ->
                        publishIfCurrent(RecognitionStatus.Success(recognitionResult))
                    },
                    onFailure = { error ->
                        if (error is CancellationException) throw error
                        val message = error.message ?: "Unknown error"
                        publishIfCurrent(
                            if (message.contains("No match", ignoreCase = true)) {
                                RecognitionStatus.NoMatch("No matches found. Try again with clearer audio.")
                            } else {
                                RecognitionStatus.Error(message)
                            }
                        )
                    }
                )
            } catch (e: CancellationException) {
                if (sessionToken.get() == myToken) {
                    _recognitionStatus.value = RecognitionStatus.Ready
                }
                throw e
            } catch (e: Exception) {
                publishIfCurrent(RecognitionStatus.Error(e.message ?: "Recognition failed"))
            } finally {
                if (activeJob === currentJob) {
                    activeJob = null
                }
            }
        }
    }
    
    @SuppressLint("MissingPermission")
    private suspend fun recordAudio(sampleRate: Int, expectedToken: Long): ByteArray = withContext(Dispatchers.IO) {
        val minBufferSize = AudioRecord.getMinBufferSize(
            sampleRate, 
            CHANNEL_CONFIG, 
            AUDIO_FORMAT
        )
        require(minBufferSize > 0) { "Unsupported sample rate or buffer size: $sampleRate" }
        val bufferSize = maxOf(minBufferSize * 2, 4096)
        
        val audioRecord = AudioRecord(
            MediaRecorder.AudioSource.MIC,
            sampleRate,
            CHANNEL_CONFIG,
            AUDIO_FORMAT,
            bufferSize
        )

        check(audioRecord.state == AudioRecord.STATE_INITIALIZED) {
            try { audioRecord.release() } catch (_: Exception) {}
            "AudioRecord not initialized for $sampleRate Hz"
        }
        
        val outputStream = ByteArrayOutputStream()
        val buffer = ByteArray(bufferSize)
        val startTime = System.currentTimeMillis()
        
        try {
            audioRecord.startRecording()
            
            while (System.currentTimeMillis() - startTime < RECORDING_DURATION_MS &&
                isActive &&
                sessionToken.get() == expectedToken
            ) {
                val bytesRead = audioRecord.read(buffer, 0, buffer.size)
                if (bytesRead < 0) {
                    throw IllegalStateException("AudioRecord.read failed with error code $bytesRead")
                }
                if (bytesRead > 0) {
                    outputStream.write(buffer, 0, bytesRead)
                }
            }
        } finally {
            try { audioRecord.stop() } catch (_: Exception) {}
            try { audioRecord.release() } catch (_: Exception) {}
        }
        
        outputStream.toByteArray()
    }
    
    fun reset() {
        sessionToken.incrementAndGet()
        activeJob?.cancel()
        activeJob = null
        _recognitionStatus.value = RecognitionStatus.Ready
    }
}
