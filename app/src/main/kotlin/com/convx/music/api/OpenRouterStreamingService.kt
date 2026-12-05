/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.convx.music.api

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.concurrent.TimeUnit
import kotlinx.serialization.json.*
import timber.log.Timber

object OpenRouterStreamingService {
    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()
    private val JSON = "application/json; charset=utf-8".toMediaType()
    private val json = Json { ignoreUnknownKeys = true }

    /**
     * Stream translation from OpenRouter with real-time updates
     */
    fun streamTranslation(
        text: String,
        targetLanguage: String,
        apiKey: String,
        baseUrl: String,
        model: String,
        mode: String,
        provider: String = "OpenRouter",
    ): Flow<StreamChunk> = flow {
        if (text.isBlank()) {
            emit(StreamChunk.Error("Input text is empty"))
            return@flow
        }

        val lines = text.lines()
        val lineCount = lines.size
        val resolvedUrl = baseUrl.ifBlank { "https://openrouter.ai/api/v1/chat/completions" }
        val isClaude = provider.equals("Claude", ignoreCase = true) ||
            resolvedUrl.contains("api.anthropic.com", ignoreCase = true)
        
        Timber.d("Starting streaming translation for $lineCount lines (claude=$isClaude)")

        try {
            val systemPrompt = """You are a precise lyrics translation assistant. Your output must ALWAYS be a valid JSON array of strings.

CRITICAL RULES:
1. Output ONLY a JSON array: ["line1", "line2", "line3"]
2. NO explanations, NO questions, NO additional text
3. Each input line maps to exactly one output line
4. Preserve empty lines as empty strings ""
5. Return EXACTLY $lineCount items in the array
6. If uncertain, provide best approximation but maintain line count"""

            val userPrompt = when (mode) {
                "Romanized" -> """Romanize/transliterate the following $lineCount lines into simple Latin script using ONLY basic English letters (a-z, A-Z).

CRITICAL REQUIREMENTS:
- Use ONLY simple ASCII characters (a-z, A-Z, 0-9, basic punctuation)
- NO special characters like ā, ī, ū, ñ, ç, etc.
- NO diacritics or accent marks
- If text is already in Latin script, return it UNCHANGED
- For non-Latin scripts (Hindi, Chinese, Japanese, Korean, Cyrillic, etc.), provide simple romanization
- DO NOT translate meaning, only convert script to simple English letters
- Keep all punctuation and formatting
- Preserve line-by-line structure exactly

Input ($lineCount lines):
$text

Output MUST be a JSON array with EXACTLY $lineCount strings using ONLY simple ASCII characters."""

                "Transcribed" -> """Transcribe/transliterate the following $lineCount lines phonetically into $targetLanguage script.

CRITICAL REQUIREMENTS:
- Convert the SOUND/PRONUNCIATION of the original text into $targetLanguage script
- DO NOT translate the meaning - only represent how the original words SOUND
- Use the native script of $targetLanguage
- Preserve the original pronunciation as closely as possible
- Keep punctuation and formatting

Input ($lineCount lines):
$text

Output MUST be a JSON array with EXACTLY $lineCount strings."""

                else -> """Translate the following $lineCount lines to $targetLanguage.

IMPORTANT:
- Provide natural, accurate translation
- Maintain poetic flow and meaning
- Keep punctuation appropriate for target language
- Preserve line-by-line structure exactly

Input ($lineCount lines):
$text

Output MUST be a JSON array with EXACTLY $lineCount strings."""
            }

            val cappedMaxTokens = (lineCount * 100).coerceIn(512, 8192)

            val jsonBody = if (isClaude) {
                JSONObject().apply {
                    put("model", model.ifBlank { "claude-3-5-haiku-latest" })
                    put("system", systemPrompt)
                    put(
                        "messages",
                        JSONArray().apply {
                            put(
                                JSONObject().apply {
                                    put("role", "user")
                                    put("content", userPrompt)
                                }
                            )
                        }
                    )
                    put("stream", true)
                    put("temperature", 0.3)
                    put("max_tokens", cappedMaxTokens)
                }
            } else {
                val messages = JSONArray().apply {
                    put(JSONObject().apply {
                        put("role", "system")
                        put("content", systemPrompt)
                    })
                    put(JSONObject().apply {
                        put("role", "user")
                        put("content", userPrompt)
                    })
                }
                JSONObject().apply {
                    if (model.isNotBlank()) {
                        put("model", model)
                    }
                    put("messages", messages)
                    put("stream", true)
                    put("temperature", 0.3)
                    put("max_tokens", cappedMaxTokens)
                }
            }

            val request = Request.Builder()
                .url(resolvedUrl)
                .apply {
                    if (isClaude) {
                        if (apiKey.isNotBlank()) {
                            addHeader("x-api-key", apiKey.trim())
                        }
                        addHeader("anthropic-version", "2023-06-01")
                    } else {
                        if (apiKey.isNotBlank()) {
                            addHeader("Authorization", "Bearer ${apiKey.trim()}")
                        }
                        addHeader("HTTP-Referer", "https://github.com/cosmictaserdev-creator/Convx")
                        addHeader("X-Title", "Convx")
                    }
                }
                .addHeader("Content-Type", "application/json")
                .post(jsonBody.toString().toRequestBody(JSON))
                .build()

            client.newCall(request).execute().use { response ->
                Timber.d("Got streaming response: ${response.code}")
                
                if (!response.isSuccessful) {
                    val errorMsg = try {
                        JSONObject(response.body?.string() ?: "")
                            .optJSONObject("error")?.optString("message")
                            ?: "HTTP ${response.code}: ${response.message}"
                    } catch (e: Exception) {
                        "HTTP ${response.code}: ${response.message}"
                    }
                    emit(StreamChunk.Error("Translation failed: $errorMsg"))
                    return@flow
                }

                val stream = response.body?.byteStream()
                if (stream == null) {
                    emit(StreamChunk.Error("Empty response stream"))
                    return@flow
                }

                BufferedReader(InputStreamReader(stream)).use { reader ->
                    var line: String?
                    val contentBuilder = StringBuilder()
                    var chunkCount = 0

                    while (reader.readLine().also { line = it } != null) {
                        line?.let { currentLine ->
                            if (currentLine.startsWith("data:")) {
                                val data = currentLine.removePrefix("data:").trim()
                                if (data.isEmpty()) return@let
                                if (data == "[DONE]") {
                                    Timber.d("Streaming complete, received $chunkCount chunks")
                                    val fullContent = contentBuilder.toString()
                                    val result = parseTranslationContent(fullContent, lineCount)
                                    result.onSuccess { translatedLines ->
                                        emit(StreamChunk.Complete(translatedLines))
                                    }.onFailure { error ->
                                        Timber.e(error, "Failed to parse translation")
                                        emit(StreamChunk.Error(error.message ?: "Parsing failed"))
                                    }
                                    return@flow
                                }

                                try {
                                    val jsonObject = json.parseToJsonElement(data).jsonObject
                                    if (isClaude) {
                                        val eventType = jsonObject["type"]?.takeIf { it !is JsonNull }?.jsonPrimitive?.contentOrNull
                                        if (eventType == "message_stop") {
                                            val fullContent = contentBuilder.toString()
                                            val result = parseTranslationContent(fullContent, lineCount)
                                            result.onSuccess { translatedLines ->
                                                emit(StreamChunk.Complete(translatedLines))
                                            }.onFailure { error ->
                                                emit(StreamChunk.Error(error.message ?: "Parsing failed"))
                                            }
                                            return@flow
                                        }
                                        val deltaText = jsonObject["delta"]
                                            ?.takeIf { it !is JsonNull }
                                            ?.jsonObject
                                            ?.get("text")
                                            ?.takeIf { it !is JsonNull }
                                            ?.jsonPrimitive
                                            ?.contentOrNull
                                        if (!deltaText.isNullOrEmpty()) {
                                            contentBuilder.append(deltaText)
                                            chunkCount++
                                            emit(StreamChunk.Content(deltaText))
                                        }
                                    } else {
                                        val choices = jsonObject["choices"]?.takeIf { it !is JsonNull }?.jsonArray
                                        val firstChoice = choices?.firstOrNull()?.takeIf { it !is JsonNull }?.jsonObject
                                        val delta = firstChoice?.get("delta")?.takeIf { it !is JsonNull }?.jsonObject
                                        val content = delta?.get("content")
                                            ?.takeIf { it !is JsonNull }
                                            ?.jsonPrimitive
                                            ?.contentOrNull

                                        if (!content.isNullOrEmpty()) {
                                            contentBuilder.append(content)
                                            chunkCount++
                                            emit(StreamChunk.Content(content))
                                        }
                                    }
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (e: Exception) {
                                    Timber.v("Ignored malformed chunk: ${e.message}")
                                }
                            }
                        }
                    }

                    // If we got here without seeing [DONE]/message_stop, try to parse what we have
                    if (contentBuilder.isNotEmpty()) {
                        Timber.w("Stream ended without terminal marker, attempting to parse content")
                        val fullContent = contentBuilder.toString()
                        val result = parseTranslationContent(fullContent, lineCount)
                        result.onSuccess { translatedLines ->
                            emit(StreamChunk.Complete(translatedLines))
                        }.onFailure { error ->
                            emit(StreamChunk.Error(error.message ?: "Parsing failed"))
                        }
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Timber.e(e, "Streaming error")
            emit(StreamChunk.Error(e.message ?: "Unknown error"))
        }
    }.flowOn(Dispatchers.IO)

    private fun parseTranslationContent(content: String, expectedLineCount: Int): Result<List<String>> {
        var translatedLines: List<String>? = null

        // Strategy 1: Try direct JSON parsing
        try {
            val jsonArray = JSONArray(content.trim())
            translatedLines = (0 until jsonArray.length()).map { jsonArray.optString(it) }
        } catch (e: Exception) {
            // Strategy 2: Extract JSON from markdown code blocks
            var cleanedContent = content.replace("```json", "").replace("```", "").trim()

            try {
                val jsonArray = JSONArray(cleanedContent)
                translatedLines = (0 until jsonArray.length()).map { jsonArray.optString(it) }
            } catch (e2: Exception) {
                // Strategy 3: Find first [ and last ]
                val startIdx = cleanedContent.indexOf('[')
                val endIdx = cleanedContent.lastIndexOf(']')

                if (startIdx != -1 && endIdx != -1 && endIdx > startIdx) {
                    val jsonString = cleanedContent.substring(startIdx, endIdx + 1)
                    try {
                        val jsonArray = JSONArray(jsonString)
                        translatedLines = (0 until jsonArray.length()).map { jsonArray.optString(it) }
                    } catch (e3: Exception) {
                        // Strategy 4: Manual line-by-line parsing as last resort
                        translatedLines = cleanedContent.lines()
                            .filter { it.trim().isNotEmpty() }
                            .map { it.trim().removeSurrounding("\"").removeSurrounding("'") }
                    }
                }
            }
        }

        if (translatedLines == null) {
            return Result.failure(Exception("Failed to parse translation"))
        }

        // Adjust line count
        return when {
            translatedLines.size == expectedLineCount -> Result.success(translatedLines)
            translatedLines.size > expectedLineCount -> Result.success(translatedLines.take(expectedLineCount))
            else -> {
                val paddedLines = translatedLines.toMutableList()
                while (paddedLines.size < expectedLineCount) {
                    paddedLines.add("")
                }
                Result.success(paddedLines)
            }
        }
    }

    sealed class StreamChunk {
        data class Content(val text: String) : StreamChunk()
        data class Complete(val translatedLines: List<String>) : StreamChunk()
        data class Error(val message: String) : StreamChunk()
    }
}
