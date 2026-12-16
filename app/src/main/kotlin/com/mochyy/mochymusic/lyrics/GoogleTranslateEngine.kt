// Fast, resilient Google Translate engine for Dau xanh:
// - Deduplicates repeated lyric lines (choruses) to cut payload size ~40-60%
// - Uses HTTP POST (no URL truncation) with parallel batches and multi-endpoint fallback
// - Binary-split fallback on marker mismatch instead of flooding 50+ single-line requests
// - Always forces source="auto" when blank so any language translates cleanly to target (default "vi")

package com.mochyy.mochymusic.lyrics

import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.forms.submitForm
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.Parameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray

object GoogleTranslateEngine {

    private const val LineMarker = "\n§§§\n"
    private val MarkerSplitRegex = Regex("\\s*§{2,5}\\s*")

    /** Fits most full songs in 1-2 POST requests without truncation. */
    private const val BatchCharBudget = 2_400
    private const val BatchParallelism = 3
    private const val SplitParallelism = 6

    private val Endpoints = listOf(
        "https://translate.googleapis.com/translate_a/single" to "gtx",
        "https://clients5.google.com/translate_a/single" to "gtx",
        "https://translate.googleapis.com/translate_a/single" to "dict-chrome-ex",
    )

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    private val client by lazy {
        HttpClient(OkHttp) {
            engine { preconfigured = com.mochyy.mochymusic.utils.AppProxy.sharedClient }
            expectSuccess = false
            install(HttpTimeout) {
                requestTimeoutMillis = 8_000
                connectTimeoutMillis = 5_000
                socketTimeoutMillis = 8_000
            }
        }
    }

    /**
     * Translates [lines] into [targetLanguage] (defaults to Vietnamese "vi") preserving exact 1-to-1 order.
     * Optional [onPartialReady] emits partial results (index -> translated text) as each batch completes.
     */
    suspend fun translate(
        lines: List<String>,
        targetLanguage: String,
        sourceLanguage: String = "auto",
        onPartialReady: ((Map<Int, String>) -> Unit)? = null,
    ): List<String>? = withContext(Dispatchers.IO) {
        val target = targetLanguage.ifBlank { "vi" }
        val source = sourceLanguage.ifBlank { "auto" }
        if (lines.isEmpty()) return@withContext null

        // Deduplicate identical trimmed lines (choruses/refrains) to slash latency & avoid rate limits.
        val uniqueLines = ArrayList<String>(lines.size)
        val keyToUniqueIdx = HashMap<String, Int>(lines.size)
        val lineToUniqueIdx = IntArray(lines.size)
        val uniqueToOriginalIndices = ArrayList<MutableList<Int>>(lines.size)

        for (i in lines.indices) {
            val trimmed = lines[i].trim()
            val existing = keyToUniqueIdx[trimmed]
            if (existing != null) {
                lineToUniqueIdx[i] = existing
                uniqueToOriginalIndices[existing].add(i)
            } else {
                val uIdx = uniqueLines.size
                keyToUniqueIdx[trimmed] = uIdx
                uniqueLines.add(trimmed)
                lineToUniqueIdx[i] = uIdx
                uniqueToOriginalIndices.add(mutableListOf(i))
            }
        }

        // Partition unique lines into balanced batches.
        val batches = ArrayList<Pair<Int, List<String>>>()
        var startIdx = 0
        var current = ArrayList<String>()
        var budget = 0
        for (i in uniqueLines.indices) {
            val text = uniqueLines[i]
            if (budget + text.length > BatchCharBudget && current.isNotEmpty()) {
                batches.add(startIdx to current)
                startIdx = i
                current = ArrayList()
                budget = 0
            }
            current.add(text)
            budget += text.length + LineMarker.length
        }
        if (current.isNotEmpty()) {
            batches.add(startIdx to current)
        }

        val translatedUnique = arrayOfNulls<String>(uniqueLines.size)
        val batchGate = Semaphore(BatchParallelism)

        val allSucceeded = coroutineScope {
            batches.map { (offset, batchLines) ->
                async {
                    batchGate.withPermit {
                        val result = translateBatchResilient(batchLines, target, source)
                            ?: return@withPermit false
                        val partial = HashMap<Int, String>(result.size * 2)
                        for (j in result.indices) {
                            val uIdx = offset + j
                            val value = result[j]
                            translatedUnique[uIdx] = value
                            for (origIdx in uniqueToOriginalIndices[uIdx]) {
                                partial[origIdx] = value
                            }
                        }
                        if (onPartialReady != null && partial.isNotEmpty()) {
                            onPartialReady(partial)
                        }
                        true
                    }
                }
            }.awaitAll().all { it }
        }

        if (!allSucceeded) return@withContext null

        val out = ArrayList<String>(lines.size)
        for (i in lines.indices) {
            val value = translatedUnique[lineToUniqueIdx[i]] ?: return@withContext null
            out.add(value)
        }
        out
    }

    private sealed interface BatchResult {
        data class Ok(val lines: List<String>) : BatchResult
        data object MarkerMismatch : BatchResult
        data object NetworkError : BatchResult
    }

    /**
     * Tries a single POST batch first; if markers are mangled, recursively bisects into halves
     * in parallel rather than flooding 50+ individual HTTP requests. Network errors fail fast.
     */
    private suspend fun translateBatchResilient(
        lines: List<String>,
        targetLanguage: String,
        sourceLanguage: String,
    ): List<String>? {
        if (lines.isEmpty()) return emptyList()
        when (val res = translateBatchPost(lines, targetLanguage, sourceLanguage)) {
            is BatchResult.Ok -> return res.lines
            is BatchResult.NetworkError -> return null
            is BatchResult.MarkerMismatch -> Unit
        }

        if (lines.size == 1) {
            return lines
        }

        val mid = lines.size / 2
        val left = lines.subList(0, mid)
        val right = lines.subList(mid, lines.size)

        return coroutineScope {
            val splitGate = Semaphore(SplitParallelism)
            val leftDef = async { splitGate.withPermit { translateBatchResilient(left, targetLanguage, sourceLanguage) } }
            val rightDef = async { splitGate.withPermit { translateBatchResilient(right, targetLanguage, sourceLanguage) } }
            val leftRes = leftDef.await() ?: return@coroutineScope null
            val rightRes = rightDef.await() ?: return@coroutineScope null
            leftRes + rightRes
        }
    }

    private suspend fun translateBatchPost(
        lines: List<String>,
        targetLanguage: String,
        sourceLanguage: String,
    ): BatchResult {
        val payload = if (lines.size == 1) lines[0] else lines.joinToString(LineMarker)

        for ((endpoint, clientTag) in Endpoints) {
            val body = runCatching {
                val response = client.submitForm(
                    url = endpoint,
                    formParameters = Parameters.build {
                        append("q", payload)
                    },
                ) {
                    parameter("client", clientTag)
                    parameter("sl", sourceLanguage)
                    parameter("tl", targetLanguage)
                    parameter("dt", "t")
                    header(HttpHeaders.UserAgent, "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/126.0 Mobile Safari/537.36")
                }
                if (response.status.value != 200) return@runCatching null
                response.bodyAsText()
            }.getOrNull() ?: continue

            val joined = parseTranslatedText(body) ?: continue
            if (lines.size == 1) {
                return BatchResult.Ok(listOf(joined.trim()))
            }

            val parts = joined.split(MarkerSplitRegex).map { it.trim() }
            return if (parts.size == lines.size) {
                BatchResult.Ok(parts)
            } else {
                BatchResult.MarkerMismatch
            }
        }

        return BatchResult.NetworkError
    }

    private fun parseTranslatedText(body: String): String? = runCatching {
        val root = json.parseToJsonElement(body).jsonArray
        val segments = root.getOrNull(0) as? JsonArray ?: return null
        buildString {
            for (segment in segments) {
                val piece = (segment as? JsonArray)?.getOrNull(0) as? JsonPrimitive ?: continue
                append(piece.content)
            }
        }
    }.getOrNull()
}
