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
 * Reliable 2-stage progressive Shazam recognizer:
 * - Prefers standard MIC / VOICE_RECOGNITION (avoids ultra-quiet UNPROCESSED gain on Xiaomi/Redmi).
 * - Tries native 16 kHz PCM16 first, falling back cleanly to 44.1 / 48 kHz + anti-aliased AudioResampler.
 * - Probes Shazam once at ~4.5s for fast matches, then extends to ~9s if needed.
 */
object MusicRecognizer {

    private const val FIRST_PROBE_SECONDS = 4.5f
    private const val MAX_SECONDS = 9
    private const val MIN_SECONDS = 2

    private data class OpenedRecorder(val recorder: AudioRecord, val sampleRate: Int)

    @SuppressLint("MissingPermission")
    private fun openBestAudioRecord(): OpenedRecorder? {
        val rates = intArrayOf(16_000, 44_100, 48_000)
        val sources = intArrayOf(
            MediaRecorder.AudioSource.MIC,
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            MediaRecorder.AudioSource.CAMCORDER,
        )
        for (rate in rates) {
            val minBuf = AudioRecord.getMinBufferSize(
                rate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
            )
            if (minBuf <= 0) continue
            val bufSize = (minBuf * 3).coerceAtLeast(rate / 2)
            for (source in sources) {
                val rec = runCatching {
                    AudioRecord(
                        source,
                        rate,
                        AudioFormat.CHANNEL_IN_MONO,
                        AudioFormat.ENCODING_PCM_16BIT,
                        bufSize,
                    )
                }.getOrNull()
                if (rec != null && rec.state == AudioRecord.STATE_INITIALIZED) {
                    return OpenedRecorder(rec, rate)
                }
                runCatching { rec?.release() }
            }
        }
        return null
    }

    @SuppressLint("MissingPermission")
    suspend fun captureAndRecognize(
        onState: (RecognizeUiState) -> Unit,
    ): RecognitionResult? = withContext(Dispatchers.IO) {
        val opened = openBestAudioRecord()
        if (opened == null) {
            onState(RecognizeUiState.Failed("Không thể mở micro (kiểm tra quyền hoặc đóng app đang dùng mic)"))
            return@withContext null
        }

        val recorder = opened.recorder
        val sampleRate = opened.sampleRate
        val bytesPerSec = sampleRate * 2
        val firstProbeBytes = (bytesPerSec * FIRST_PROBE_SECONDS).toInt()
        val targetBytes = bytesPerSec * MAX_SECONDS
        val pcmOut = ByteArrayOutputStream(targetBytes)
        val chunk = ShortArray(1024)
        val byteChunk = ByteArray(chunk.size * 2)
        var peakRms = 0f
        var probedEarly = false
        var earlyMatch: RecognitionResult? = null

        try {
            recorder.startRecording()
            if (recorder.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
                onState(RecognizeUiState.Failed("Không thể bắt đầu ghi âm từ micro"))
                return@withContext null
            }
            onState(RecognizeUiState.Listening(0f, MAX_SECONDS))

            while (coroutineContext.isActive && pcmOut.size() < targetBytes) {
                val read = recorder.read(chunk, 0, chunk.size)
                if (read < 0) {
                    onState(RecognizeUiState.Failed("Lỗi đọc micro (mã $read)"))
                    return@withContext null
                }
                if (read == 0) continue

                var sumSq = 0.0
                for (i in 0 until read) {
                    val sample = chunk[i].toInt()
                    sumSq += (sample * sample).toDouble()
                    byteChunk[i * 2] = (sample and 0xff).toByte()
                    byteChunk[i * 2 + 1] = ((sample ushr 8) and 0xff).toByte()
                }
                pcmOut.write(byteChunk, 0, read * 2)

                val rms = (sqrt(sumSq / read.coerceAtLeast(1)).toFloat() / 4200f).coerceIn(0f, 1f)
                if (rms > peakRms) peakRms = rms
                val recordedSec = pcmOut.size() / bytesPerSec.toFloat()
                val secLeft = (MAX_SECONDS - recordedSec).toInt().coerceIn(0, MAX_SECONDS)
                onState(RecognizeUiState.Listening(rms, secLeft))

                // Fast pass at ~4.5s when signal is audible
                if (!probedEarly && pcmOut.size() >= firstProbeBytes && peakRms >= 0.012f) {
                    probedEarly = true
                    val snapshot = pcmOut.toByteArray()
                    val quick = probeShazam(snapshot, sampleRate).getOrNull()
                    if (quick != null) {
                        earlyMatch = quick
                        break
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

        if (earlyMatch != null) {
            onState(RecognizeUiState.Matched(earlyMatch))
            return@withContext earlyMatch
        }

        val rawBytes = pcmOut.toByteArray()
        if (rawBytes.size < bytesPerSec * MIN_SECONDS) {
            onState(RecognizeUiState.Failed("Âm thanh quá ngắn, hãy giữ yên micro gần nguồn nhạc"))
            return@withContext null
        }
        if (peakRms < 0.008f) {
            onState(RecognizeUiState.Failed("Micro quá nhỏ hoặc chưa bắt được nhạc — đưa gần loa hơn nhé"))
            return@withContext null
        }

        onState(RecognizeUiState.Matching)

        val finalRes = probeShazam(rawBytes, sampleRate)
        finalRes.fold(
            onSuccess = { match ->
                onState(RecognizeUiState.Matched(match))
                match
            },
            onFailure = { err ->
                val raw = err.message.orEmpty()
                val friendly = when {
                    raw.contains("No match", ignoreCase = true) || raw.contains("404") ->
                        "Không tìm thấy bài hát khớp — thử để gần loa hơn hoặc đoạn có lời rõ nhé"
                    raw.contains("429") || raw.contains("Too many", ignoreCase = true) ->
                        "Shazam đang giới hạn lượt gọi, chờ vài giây rồi thử lại"
                    raw.contains("timeout", ignoreCase = true) || raw.contains("Unable to resolve", ignoreCase = true) ->
                        "Không kết nối được máy chủ Shazam (kiểm tra mạng)"
                    else -> "Lỗi nhận diện: ${raw.ifBlank { "không rõ nguyên nhân" }}"
                }
                onState(RecognizeUiState.Failed(friendly))
                null
            },
        )
    }

    private suspend fun probeShazam(rawBytes: ByteArray, sampleRate: Int): Result<RecognitionResult> {
        val decoded = DecodedAudio(
            data = rawBytes,
            channelCount = 1,
            sampleRate = sampleRate,
            pcmEncoding = AudioFormat.ENCODING_PCM_16BIT,
        )
        val resampled = AudioResampler.resample(decoded, VibraSignature.REQUIRED_SAMPLE_RATE)
            .getOrElse { return Result.failure(it) }
        val signature = runCatching { VibraSignature.fromI16(resampled.data) }
            .getOrElse { return Result.failure(it) }
        val durationMs = (resampled.data.size / 2L) * 1000L / VibraSignature.REQUIRED_SAMPLE_RATE
        return Shazam.recognize(signature, durationMs)
    }
}
