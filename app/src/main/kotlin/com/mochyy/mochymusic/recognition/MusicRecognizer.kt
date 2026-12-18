package com.mochyy.mochymusic.recognition

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import com.music.shazamkit.Shazam
import com.music.shazamkit.models.RecognitionResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.nio.ByteOrder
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
 * Records at hardware-native 44.1 kHz mono PCM16, resamples cleanly to 16 kHz via AudioResampler,
 * generates a Shazam fingerprint with VibraSignature, and queries Shazam without blocking mic reads.
 */
object MusicRecognizer {

    private const val RECORD_SAMPLE_RATE = 44_100
    private const val MAX_SECONDS = 8
    private const val MIN_SECONDS = 2

    private fun openBestAudioRecord(bufferSize: Int): AudioRecord? {
        val sources = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                add(MediaRecorder.AudioSource.UNPROCESSED)
            }
            add(MediaRecorder.AudioSource.CAMCORDER)
            add(MediaRecorder.AudioSource.MIC)
        }
        for (source in sources) {
            val rec = runCatching {
                AudioRecord(
                    source,
                    RECORD_SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    bufferSize,
                )
            }.getOrNull()
            if (rec != null && rec.state == AudioRecord.STATE_INITIALIZED) {
                return rec
            }
            runCatching { rec?.release() }
        }
        return null
    }

    @SuppressLint("MissingPermission")
    suspend fun captureAndRecognize(
        onState: (RecognizeUiState) -> Unit,
    ): RecognitionResult? = withContext(Dispatchers.IO) {
        val minBuf = AudioRecord.getMinBufferSize(
            RECORD_SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        )
        if (minBuf <= 0) {
            onState(RecognizeUiState.Failed("Thiết bị không hỗ trợ thu âm 44.1kHz PCM16"))
            return@withContext null
        }

        val recorder = openBestAudioRecord((minBuf * 2).coerceAtLeast(RECORD_SAMPLE_RATE / 2))
        if (recorder == null) {
            onState(RecognizeUiState.Failed("Không thể mở micro (có thể app khác đang dùng mic)"))
            return@withContext null
        }

        val targetBytes = RECORD_SAMPLE_RATE * 2 * MAX_SECONDS
        val pcmOut = ByteArrayOutputStream(targetBytes)
        val chunk = ShortArray(2048)
        val byteChunk = ByteArray(chunk.size * 2)
        var peakRms = 0f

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

                val rms = (sqrt(sumSq / read.coerceAtLeast(1)).toFloat() / 6000f).coerceIn(0f, 1f)
                if (rms > peakRms) peakRms = rms
                val recordedSec = pcmOut.size() / (RECORD_SAMPLE_RATE * 2f)
                val secLeft = (MAX_SECONDS - recordedSec).toInt().coerceIn(0, MAX_SECONDS)
                onState(RecognizeUiState.Listening(rms, secLeft))
            }
        } catch (t: Throwable) {
            onState(RecognizeUiState.Failed("Lỗi thu âm: ${t.message ?: "không xác định"}"))
            return@withContext null
        } finally {
            runCatching { recorder.stop() }
            runCatching { recorder.release() }
        }

        val rawBytes = pcmOut.toByteArray()
        if (rawBytes.size < RECORD_SAMPLE_RATE * 2 * MIN_SECONDS) {
            onState(RecognizeUiState.Failed("Âm thanh quá ngắn, hãy giữ yên micro gần nguồn nhạc"))
            return@withContext null
        }
        if (peakRms < 0.015f) {
            onState(RecognizeUiState.Failed("Micro quá nhỏ hoặc chưa bắt được nhạc — đưa gần loa hơn nhé"))
            return@withContext null
        }

        onState(RecognizeUiState.Matching)

        val decoded = DecodedAudio(
            data = rawBytes,
            channelCount = 1,
            sampleRate = RECORD_SAMPLE_RATE,
            pcmEncoding = AudioFormat.ENCODING_PCM_16BIT,
        )
        val resampled = AudioResampler.resample(decoded, VibraSignature.REQUIRED_SAMPLE_RATE)
            .getOrElse { err ->
                onState(RecognizeUiState.Failed("Lỗi xử lý âm thanh: ${err.message ?: "resample"}"))
                return@withContext null
            }

        if (resampled.data.isEmpty() || resampled.data.size % 2 != 0 || ByteOrder.nativeOrder() != ByteOrder.LITTLE_ENDIAN) {
            onState(RecognizeUiState.Failed("Định dạng âm thanh sau xử lý không hợp lệ"))
            return@withContext null
        }

        val signature = runCatching { VibraSignature.fromI16(resampled.data) }
            .getOrElse { err ->
                onState(RecognizeUiState.Failed("Không tạo được dấu vân tay âm thanh: ${err.message}"))
                return@withContext null
            }

        val durationMs = (resampled.data.size / 2L) * 1000L / VibraSignature.REQUIRED_SAMPLE_RATE
        val result = Shazam.recognize(signature, durationMs)
        result.fold(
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
}
