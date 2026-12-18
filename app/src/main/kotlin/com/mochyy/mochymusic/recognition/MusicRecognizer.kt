package com.mochyy.mochymusic.recognition

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import com.music.shazamkit.Shazam
import com.music.shazamkit.models.RecognitionResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import kotlin.coroutines.coroutineContext
import kotlin.math.sqrt

sealed interface RecognizeUiState {
    data object Idle : RecognizeUiState
    data class Listening(val level: Float, val secondsLeft: Int) : RecognizeUiState
    data object Matching : RecognizeUiState
    data class Matched(val result: RecognitionResult) : RecognizeUiState
    data class Failed(val message: String) : RecognizeUiState
}

/**
 * Records short 16 kHz mono mic samples and identifies ambient songs using the bundled shazamkit engine.
 * Requires RECORD_AUDIO permission before calling.
 */
object MusicRecognizer {

    private const val SAMPLE_RATE = 16_000
    private const val MAX_SECONDS = 8
    private const val EARLY_TRY_SECONDS = 5

    @SuppressLint("MissingPermission")
    suspend fun captureAndRecognize(
        onState: (RecognizeUiState) -> Unit,
    ): RecognitionResult? = withContext(Dispatchers.IO) {
        val minBuf = AudioRecord.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        ).coerceAtLeast(SAMPLE_RATE / 2)

        val recorder = runCatching {
            AudioRecord(
                MediaRecorder.AudioSource.MIC,
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                minBuf * 2,
            )
        }.getOrNull()

        if (recorder == null || recorder.state != AudioRecord.STATE_INITIALIZED) {
            recorder?.release()
            onState(RecognizeUiState.Failed("Không thể mở micro trên thiết bị này"))
            return@withContext null
        }

        val pcmOut = ByteArrayOutputStream(SAMPLE_RATE * 2 * MAX_SECONDS)
        val chunk = ShortArray(2048)
        val byteChunk = ByteArray(chunk.size * 2)
        val totalTargetBytes = SAMPLE_RATE * 2 * MAX_SECONDS
        val earlyTargetBytes = SAMPLE_RATE * 2 * EARLY_TRY_SECONDS
        var triedEarly = false

        try {
            recorder.startRecording()
            onState(RecognizeUiState.Listening(0f, MAX_SECONDS))

            while (coroutineContext.isActive && pcmOut.size() < totalTargetBytes) {
                val read = recorder.read(chunk, 0, chunk.size)
                if (read <= 0) break

                var sumSq = 0.0
                for (i in 0 until read) {
                    val sample = chunk[i].toInt()
                    sumSq += (sample * sample).toDouble()
                    byteChunk[i * 2] = (sample and 0xff).toByte()
                    byteChunk[i * 2 + 1] = ((sample ushr 8) and 0xff).toByte()
                }
                pcmOut.write(byteChunk, 0, read * 2)

                val rms = sqrt(sumSq / read.coerceAtLeast(1)).toFloat() / 6000f
                val recordedSec = pcmOut.size() / (SAMPLE_RATE * 2f)
                val secLeft = (MAX_SECONDS - recordedSec).toInt().coerceIn(0, MAX_SECONDS)
                onState(RecognizeUiState.Listening(rms.coerceIn(0f, 1f), secLeft))

                if (!triedEarly && pcmOut.size() >= earlyTargetBytes) {
                    triedEarly = true
                    val earlyMatch = querySignature(pcmOut.toByteArray(), (recordedSec * 1000).toLong())
                    if (earlyMatch != null) {
                        onState(RecognizeUiState.Matched(earlyMatch))
                        return@withContext earlyMatch
                    }
                }
            }
        } catch (t: Throwable) {
            onState(RecognizeUiState.Failed("Lỗi thu âm: ${t.message ?: "không xác định"}"))
            return@withContext null
        } finally {
            runCatching { recorder.stop() }
            runCatching { recorder.release() }
        }

        val bytes = pcmOut.toByteArray()
        if (bytes.size < SAMPLE_RATE * 2) {
            onState(RecognizeUiState.Failed("Âm thanh quá ngắn, hãy giữ yên micro gần nguồn nhạc"))
            return@withContext null
        }

        onState(RecognizeUiState.Matching)
        val durationMs = (bytes.size * 1000L) / (SAMPLE_RATE * 2L)
        val finalMatch = querySignature(bytes, durationMs)
        if (finalMatch != null) {
            onState(RecognizeUiState.Matched(finalMatch))
            return@withContext finalMatch
        }

        onState(RecognizeUiState.Failed("Không nhận diện được bài hát, thử lại gần loa hơn nhé"))
        null
    }

    private suspend fun querySignature(pcmBytes: ByteArray, sampleDurationMs: Long): RecognitionResult? {
        if (pcmBytes.size < 2 || pcmBytes.size % 2 != 0) return null
        val sig = runCatching { ShazamSignatureGenerator.fromI16(pcmBytes) }.getOrNull() ?: return null
        return runCatching { Shazam.recognize(sig, sampleDurationMs).getOrNull() }.getOrNull()
    }
}
