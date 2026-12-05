/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.convx.music.ai

import android.content.Context
import com.music.innertube.YouTube
import com.music.innertube.models.SongItem
import com.convx.music.constants.AiProviderKey
import com.convx.music.constants.OpenRouterApiKey
import com.convx.music.constants.OpenRouterBaseUrlKey
import com.convx.music.constants.OpenRouterModelKey
import com.convx.music.db.InternalDatabase
import com.convx.music.db.MusicDatabase
import com.convx.music.db.entities.PlaylistSong
import com.convx.music.db.entities.PlaylistSongMap
import com.convx.music.models.toMediaMetadata
import com.convx.music.utils.dataStore
import com.convx.music.utils.get
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

object AiPlaylistModifier {
    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    suspend fun modifyPlaylist(
        context: Context,
        playlistId: String,
        currentSongs: List<PlaylistSong>,
        userPrompt: String,
        onLog: suspend (String) -> Unit,
        database: MusicDatabase? = null,
    ): Boolean = withContext(Dispatchers.IO) {
        val ownsDatabase = database == null
        val db = database ?: InternalDatabase.newInstance(context)
        try {
            onLog("Connecting to AI Provider...")

            val aiProvider = context.dataStore.get(AiProviderKey, "OpenRouter")

            val currentPlaylistJson = JSONArray().apply {
                currentSongs.forEach { playlistSong ->
                    put(JSONObject().apply {
                        put("id", playlistSong.map.id)
                        put("title", playlistSong.song.song.title)
                        put("artist", playlistSong.song.artists.joinToString { it.name })
                    })
                }
            }.toString()

            val systemPrompt = """
                You are a highly accurate and strict music historian. The user wants to modify an existing playlist based on a specific prompt.
                The user will provide an INSTRUCTION.
                The CURRENT playlist is:
                $currentPlaylistJson

                You must output ONLY a valid JSON object containing exactly two arrays: "remove_ids" (list of internal IDs to remove) and "additions" (list of objects with "title" and "artist").
                
                CRITICAL RULES:
                1. YOU MUST VERIFY THE RELEASE YEAR, MOVIE, AND ARTIST/ACTOR for EVERY SINGLE TRACK you add or remove.
                2. For removals, ONLY include the "id" from the CURRENT playlist that match the user's removal instruction.
                3. For additions, ONLY include songs that match the user's addition instruction.
                4. You MUST output ONLY raw JSON. Do NOT include any markdown formatting (like ```json), explanations, or conversational text.
                
                Example format:
                {
                  "remove_ids": [123, 456],
                  "additions": [
                    {"title": "Song Name", "artist": "Artist Name"}
                  ]
                }
            """.trimIndent()

            val jsonOutput = if (aiProvider == "Puter") {
                onLog("Puter is not implemented yet.")
                return@withContext false
            } else {
                val apiKey = context.dataStore.get(OpenRouterApiKey, "").trim()
                val baseUrl = context.dataStore.get(OpenRouterBaseUrlKey, "https://openrouter.ai/api/v1/chat/completions").trim()
                val model = context.dataStore.get(OpenRouterModelKey, "google/gemini-2.5-flash-lite").trim()

                if (apiKey.isEmpty()) {
                    onLog("API Key is missing. Please set it in Settings.")
                    return@withContext false
                }
                if (baseUrl.isEmpty()) {
                    onLog("Base URL is missing. Please configure it in AI Settings.")
                    return@withContext false
                }

                val isClaude = aiProvider.equals("Claude", ignoreCase = true) ||
                    baseUrl.contains("api.anthropic.com", ignoreCase = true)

                try {
                    val requestBodyJson = if (isClaude) {
                        JSONObject().apply {
                            put("model", model.ifBlank { "claude-3-5-haiku-latest" })
                            put("system", systemPrompt)
                            put("max_tokens", 4096)
                            put("messages", JSONArray().apply {
                                put(JSONObject().apply {
                                    put("role", "user")
                                    put("content", userPrompt)
                                })
                            })
                        }
                    } else {
                        JSONObject().apply {
                            if (model.isNotBlank()) put("model", model)
                            put("messages", JSONArray().apply {
                                put(JSONObject().apply {
                                    put("role", "system")
                                    put("content", systemPrompt)
                                })
                                put(JSONObject().apply {
                                    put("role", "user")
                                    put("content", userPrompt)
                                })
                            })
                        }
                    }
                    val requestBody = requestBodyJson.toString()
                        .toRequestBody("application/json; charset=utf-8".toMediaType())

                    val request = Request.Builder()
                        .url(baseUrl)
                        .apply {
                            if (isClaude) {
                                addHeader("x-api-key", apiKey)
                                addHeader("anthropic-version", "2023-06-01")
                            } else {
                                addHeader("Authorization", "Bearer $apiKey")
                            }
                        }
                        .post(requestBody)
                        .build()

                    client.newCall(request).execute().use { response ->
                        if (!response.isSuccessful) {
                            onLog("AI Request failed: HTTP ${response.code}")
                            return@withContext false
                        }

                        val responseString = response.body?.string()
                        if (responseString.isNullOrBlank()) {
                            onLog("AI returned an empty response.")
                            return@withContext false
                        }
                        val responseJson = JSONObject(responseString)
                        if (isClaude) {
                            val blocks = responseJson.optJSONArray("content")
                            blocks?.optJSONObject(0)?.optString("text") ?: "{}"
                        } else {
                            val choices = responseJson.optJSONArray("choices")
                            choices?.optJSONObject(0)?.optJSONObject("message")?.optString("content") ?: "{}"
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    onLog("Network error: ${e.message}")
                    return@withContext false
                }
            }

            onLog("Parsing AI response...")
            val cleanJsonStr = jsonOutput.replace("```json", "").replace("```", "").trim().let { raw ->
                val start = raw.indexOf('{')
                val end = raw.lastIndexOf('}')
                if (start != -1 && end > start) raw.substring(start, end + 1) else raw
            }

            val parsedJson = try {
                JSONObject(cleanJsonStr)
            } catch (e: Exception) {
                onLog("Failed to parse AI output.")
                return@withContext false
            }

            val removeIdsArray = parsedJson.optJSONArray("remove_ids")
            val additionsArray = parsedJson.optJSONArray("additions")

            val idsToRemove = mutableSetOf<Int>()
            val totalToRemove = removeIdsArray?.length() ?: 0
            if (totalToRemove > 0) {
                onLog("Removing $totalToRemove songs...")
                for (i in 0 until totalToRemove) {
                    val idToRemove = removeIdsArray?.optInt(i, -1) ?: -1
                    if (idToRemove != -1) {
                        idsToRemove.add(idToRemove)
                    }
                }
            }

            val totalToAdd = additionsArray?.length() ?: 0
            val resolvedSongs = mutableListOf<SongItem>()
            if (totalToAdd > 0) {
                onLog("Searching for $totalToAdd new songs on InnerTube...")
                for (i in 0 until totalToAdd) {
                    val item = additionsArray?.optJSONObject(i) ?: continue
                    val title = item.optString("title")
                    val artist = item.optString("artist")
                    if (title.isNotEmpty()) {
                        onLog("Searching [${i + 1}/$totalToAdd]: $title - $artist")
                        val searchQuery = "$title $artist"
                        val result = YouTube.search(searchQuery, YouTube.SearchFilter.FILTER_SONG).getOrNull()
                        val topResult = result?.items?.firstOrNull() as? SongItem
                        if (topResult != null) {
                            resolvedSongs.add(topResult)
                        }
                    }
                }
                if (resolvedSongs.isEmpty()) {
                    onLog("Failed to find any of the suggested additions.")
                } else {
                    onLog("Adding ${resolvedSongs.size} songs to playlist...")
                }
            }

            if (idsToRemove.isNotEmpty() || resolvedSongs.isNotEmpty()) {
                db.withTransaction {
                    val keptMaps = mutableListOf<PlaylistSongMap>()
                    currentSongs
                        .sortedBy { it.map.position }
                        .forEach { playlistSong ->
                            if (playlistSong.map.id in idsToRemove) {
                                delete(playlistSong.map)
                            } else {
                                keptMaps.add(playlistSong.map)
                            }
                        }

                    // Reindex kept songs sequentially so deletions never leave position gaps
                    keptMaps.forEachIndexed { index, map ->
                        if (map.position != index) {
                            update(map.copy(position = index))
                        }
                    }

                    // Insert resolved songs with full metadata (including artists & album)
                    resolvedSongs.forEachIndexed { index, songItem ->
                        insert(songItem.toMediaMetadata())
                        insert(
                            PlaylistSongMap(
                                playlistId = playlistId,
                                songId = songItem.id,
                                position = keptMaps.size + index
                            )
                        )
                    }
                }
            }

            if (totalToRemove == 0 && totalToAdd == 0) {
                onLog("No modifications requested by AI.")
            } else {
                onLog("Done! Playlist modified.")
            }
            true
        } finally {
            if (ownsDatabase) {
                runCatching { db.close() }
            }
        }
    }
}
