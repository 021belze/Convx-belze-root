/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.convx.music.lyrics

import com.convx.music.constants.PreferredLyricsProvider

/**
 * Central registry for all lyrics providers.
 * Maps provider names (used for persistence) to provider objects,
 * and handles serialization/deserialization of the custom priority order.
 */
object LyricsProviderRegistry {
    val providerMap = mapOf<String, LyricsProvider>(
        "LrcLib"           to LrcLibLyricsProvider,
        "YouTubeMusic"     to YouTubeLyricsProvider,
        "YouTube Music"    to YouTubeLyricsProvider,
        "YouTubeSubtitle"  to YouTubeSubtitleLyricsProvider,
        "YouTube Subtitle" to YouTubeSubtitleLyricsProvider,
    )

    val providerNames = listOf(
        "LrcLib",
        "YouTubeMusic",
        "YouTubeSubtitle",
    )

    const val MANUAL_PREFIX = "Manual:"

    val allKnownProviders: Set<String> = providerMap.keys + setOf("Manual", "Unknown")

    fun isManualProvider(provider: String?): Boolean =
        provider == "Manual" || provider?.startsWith(MANUAL_PREFIX) == true

    fun baseProviderName(provider: String): String =
        if (provider.startsWith(MANUAL_PREFIX)) {
            provider.removePrefix(MANUAL_PREFIX).ifBlank { "Manual" }
        } else {
            provider
        }

    fun getProviderByName(name: String): LyricsProvider? = providerMap[name]

    private val canonicalNameMap = mapOf(
        "LrcLib" to "LrcLib",
        "YouTubeMusic" to "YouTubeMusic",
        "YouTube Music" to "YouTubeMusic",
        "YouTubeSubtitle" to "YouTubeSubtitle",
        "YouTube Subtitle" to "YouTubeSubtitle",
    )

    fun deserializeProviderOrder(orderString: String): List<String> {
        val defaults = getDefaultProviderOrder()
        if (orderString.isBlank()) return defaults
        val normalized = orderString.split(",")
            .mapNotNull { canonicalNameMap[it.trim()] }
            .distinct()
        if (normalized.isEmpty()) return defaults
        val missing = defaults.filter { it !in normalized }
        return normalized + missing
    }

    fun serializeProviderOrder(providers: List<String>): String =
        providers.mapNotNull { canonicalNameMap[it.trim()] }.distinct().joinToString(",")

    fun getDefaultProviderOrder(): List<String> = listOf(
        "LrcLib",
        "YouTubeMusic",
        "YouTubeSubtitle",
    )

    fun getOrderedProviders(orderString: String): List<LyricsProvider> =
        deserializeProviderOrder(orderString).mapNotNull { getProviderByName(it) }

    /** Maps a [PreferredLyricsProvider] enum value to its registry name, used for migration. */
    fun getProviderNameForEnum(enum: PreferredLyricsProvider): String = when (enum) {
        PreferredLyricsProvider.LRCLIB        -> "LrcLib"
        PreferredLyricsProvider.SIMPMUSIC,
        PreferredLyricsProvider.KUGOU,
        PreferredLyricsProvider.BETTER_LYRICS,
        PreferredLyricsProvider.YOULYPLUS,
        PreferredLyricsProvider.PAXSENIX      -> "LrcLib"
    }

    /** Returns the human-readable display name for a registry provider key. */
    fun getDisplayName(name: String): String = when (name) {
        "LrcLib"                              -> "LrcLib (Karaoke)"
        "YouTubeMusic", "YouTube Music"       -> "YouTube Music (Official)"
        "YouTubeSubtitle", "YouTube Subtitle" -> "YouTube Subtitle (CC)"
        else                                  -> name
    }
}
