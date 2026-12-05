/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.convx.music.api

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.concurrent.TimeUnit

object DeepLService {
    private const val MAX_TEXTS_PER_REQUEST = 50
    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()
    private val JSON = "application/json; charset=utf-8".toMediaType()

    suspend fun translate(
        text: String,
        targetLanguage: String,
        apiKey: String,
        formality: String = "default",
        maxRetries: Int = 3
    ): Result<List<String>> = withContext(Dispatchers.IO) {
        // Validate input
        if (text.isBlank()) {
            return@withContext Result.failure(Exception("Input text is empty"))
        }

        val trimmedKey = apiKey.trim()
        val lines = text.lines()
        val lineCount = lines.size

        // Resolve "system" / blank to current locale before mapping to DeepL language codes
        val normalizedTarget = targetLanguage.trim().lowercase(Locale.ROOT).let { raw ->
            if (raw.isBlank() || raw == "system") {
                Locale.getDefault().toLanguageTag().lowercase(Locale.ROOT)
            } else {
                raw
            }
        }
        val deeplLangCode = when {
            normalizedTarget in setOf("zh-tw", "zh-hant", "zh-hk") || normalizedTarget.startsWith("zh-hant") -> "ZH-HANT"
            normalizedTarget in setOf("zh", "zh-cn", "zh-hans") || normalizedTarget.startsWith("zh") -> "ZH-HANS"
            normalizedTarget == "en-gb" -> "EN-GB"
            normalizedTarget == "en" || normalizedTarget.startsWith("en-") -> "EN-US"
            normalizedTarget == "pt-br" -> "PT-BR"
            normalizedTarget == "pt" || normalizedTarget.startsWith("pt-") -> "PT-PT"
            else -> normalizedTarget.substringBefore('-').uppercase(Locale.ROOT).take(2).ifBlank { "EN-US" }
        }

        // Determine if using free or pro API (must trim before checking :fx suffix)
        val baseUrl = if (trimmedKey.endsWith(":fx")) {
            "https://api-free.deepl.com/v2/translate"
        } else {
            "https://api.deepl.com/v2/translate"
        }

        val allTranslated = mutableListOf<String>()
        for (chunk in lines.chunked(MAX_TEXTS_PER_REQUEST)) {
            val chunkResult = translateChunk(
                chunk = chunk,
                deeplLangCode = deeplLangCode,
                trimmedKey = trimmedKey,
                baseUrl = baseUrl,
                formality = formality,
                maxRetries = maxRetries,
            )
            if (chunkResult.isFailure) {
                return@withContext chunkResult
            }
            allTranslated.addAll(chunkResult.getOrThrow())
        }

        return@withContext when {
            allTranslated.size == lineCount -> Result.success(allTranslated)
            allTranslated.size > lineCount -> Result.success(allTranslated.take(lineCount))
            else -> {
                val padded = allTranslated.toMutableList()
                while (padded.size < lineCount) padded.add("")
                Result.success(padded)
            }
        }
    }

    private suspend fun translateChunk(
        chunk: List<String>,
        deeplLangCode: String,
        trimmedKey: String,
        baseUrl: String,
        formality: String,
        maxRetries: Int,
    ): Result<List<String>> {
        var currentAttempt = 0
        while (currentAttempt < maxRetries) {
            try {
                val jsonBody = JSONObject().apply {
                    put("text", JSONArray().apply {
                        chunk.forEach { put(it) }
                    })
                    put("target_lang", deeplLangCode)
                    if (formality != "default") {
                        put("formality", formality)
                    }
                    put("preserve_formatting", true)
                }

                val request = Request.Builder()
                    .url(baseUrl)
                    .addHeader("Authorization", "DeepL-Auth-Key $trimmedKey")
                    .addHeader("Content-Type", "application/json")
                    .post(jsonBody.toString().toRequestBody(JSON))
                    .build()

                var isSuccessful = false
                var statusCode = 0
                var statusMessage = ""
                val responseBody = client.newCall(request).execute().use { response ->
                    isSuccessful = response.isSuccessful
                    statusCode = response.code
                    statusMessage = response.message
                    response.body?.string()
                }

                if (!isSuccessful) {
                    if (statusCode >= 500) {
                        currentAttempt++
                        kotlinx.coroutines.delay(1000L * currentAttempt)
                        continue
                    }
                    val errorMsg = try {
                        JSONObject(responseBody ?: "").optString("message").takeIf { it.isNotBlank() }
                            ?: "HTTP $statusCode: $statusMessage"
                    } catch (e: Exception) {
                        "HTTP $statusCode: $statusMessage"
                    }
                    return Result.failure(Exception("Translation failed: $errorMsg"))
                }

                if (responseBody == null) {
                    currentAttempt++
                    continue
                }

                val jsonResponse = JSONObject(responseBody)
                val translations = jsonResponse.optJSONArray("translations")
                if (translations != null && translations.length() > 0) {
                    val translatedChunk = (0 until translations.length()).map { i ->
                        translations.getJSONObject(i).optString("text", "")
                    }
                    return when {
                        translatedChunk.size == chunk.size -> Result.success(translatedChunk)
                        translatedChunk.size > chunk.size -> Result.success(translatedChunk.take(chunk.size))
                        else -> {
                            val padded = translatedChunk.toMutableList()
                            while (padded.size < chunk.size) padded.add("")
                            Result.success(padded)
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (currentAttempt == maxRetries - 1) {
                    return Result.failure(e)
                }
            }
            currentAttempt++
            kotlinx.coroutines.delay(1000L * currentAttempt)
        }
        return Result.failure(Exception("Max retries exceeded"))
    }
}
