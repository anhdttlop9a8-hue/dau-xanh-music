// AudioResampler.kt

package com.mochyy.mochymusic.recognition

import android.media.AudioFormat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt

data class DecodedAudio(
    val data: ByteArray,
    val channelCount: Int,
    val sampleRate: Int,
    val pcmEncoding: Int,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (javaClass != other?.javaClass) return false
        other as DecodedAudio
        return data.contentEquals(other.data) &&
            channelCount == other.channelCount &&
            sampleRate == other.sampleRate &&
            pcmEncoding == other.pcmEncoding
    }

    override fun hashCode(): Int {
        var result = data.contentHashCode()
        result = 31 * result + channelCount
        result = 31 * result + sampleRate
        result = 31 * result + pcmEncoding
        return result
    }
}

/**
 * Deterministic PCM16 mono resampler with low-pass anti-aliasing, DC offset removal, and gentle
 * auto-gain normalization so quiet microphones still yield crisp Shazam spectral peaks.
 */
object AudioResampler {

    suspend fun resample(
        decodedAudio: DecodedAudio,
        outputSampleRate: Int,
    ): Result<DecodedAudio> = withContext(Dispatchers.Default) {
        runCatching {
            val raw = decodedAudio.data
            require(raw.size >= 2 && raw.size % 2 == 0) { "Empty or odd-sized PCM16 buffer" }
            val channels = decodedAudio.channelCount.coerceAtLeast(1)
            val totalShorts = raw.size / 2
            val frameCount = totalShorts / channels
            require(frameCount > 0) { "No audio frames to process" }

            // Decode little-endian PCM16 and downmix to mono
            val mono = DoubleArray(frameCount)
            val bb = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN)
            var dcSum = 0.0
            for (i in 0 until frameCount) {
                var acc = 0.0
                for (c in 0 until channels) {
                    acc += bb.short.toDouble()
                }
                val s = acc / channels
                mono[i] = s
                dcSum += s
            }

            // Remove DC bias so FFT low bins aren't polluted
            val dcMean = dcSum / frameCount
            for (i in 0 until frameCount) {
                mono[i] -= dcMean
            }

            val inRate = decodedAudio.sampleRate.coerceAtLeast(8_000)
            val outSamples: DoubleArray = if (inRate == outputSampleRate) {
                mono
            } else {
                // Simple 3-tap box/triangular anti-aliasing filter before decimation when downsampling
                val filtered = if (inRate > outputSampleRate) {
                    val radius = ((inRate.toDouble() / outputSampleRate) * 0.5).roundToInt().coerceIn(1, 3)
                    DoubleArray(frameCount) { idx ->
                        var sum = 0.0
                        var weightSum = 0.0
                        for (k in -radius..radius) {
                            val j = (idx + k).coerceIn(0, frameCount - 1)
                            val w = (radius + 1 - abs(k)).toDouble()
                            sum += mono[j] * w
                            weightSum += w
                        }
                        sum / weightSum
                    }
                } else {
                    mono
                }

                val ratio = inRate.toDouble() / outputSampleRate.toDouble()
                val outLen = ((frameCount - 1) / ratio).toInt().coerceAtLeast(1)
                DoubleArray(outLen) { outIdx ->
                    if (outIdx % 4096 == 0) ensureActive()
                    val srcPos = outIdx * ratio
                    val i0 = floor(srcPos).toInt().coerceIn(0, frameCount - 1)
                    val i1 = (i0 + 1).coerceAtMost(frameCount - 1)
                    val frac = srcPos - i0
                    filtered[i0] * (1.0 - frac) + filtered[i1] * frac
                }
            }

            // Peak auto-gain normalization to ~-3 dBFS (target peak 24000 / 32767) with cap at 12x to avoid pure noise boost
            var peak = 0.0
            for (v in outSamples) {
                val a = abs(v)
                if (a > peak) peak = a
            }
            val gain = if (peak > 40.0) (24_000.0 / peak).coerceIn(0.8, 12.0) else 1.0

            val outBytes = ByteArray(outSamples.size * 2)
            var bi = 0
            for (v in outSamples) {
                val sample = (v * gain).roundToInt().coerceIn(-32_768, 32_767)
                outBytes[bi++] = (sample and 0xFF).toByte()
                outBytes[bi++] = ((sample ushr 8) and 0xFF).toByte()
            }

            DecodedAudio(
                data = outBytes,
                channelCount = 1,
                sampleRate = outputSampleRate,
                pcmEncoding = AudioFormat.ENCODING_PCM_16BIT,
            )
        }
    }
}
