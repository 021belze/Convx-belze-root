package com.music.innertube.pages

import com.music.innertube.models.AlbumItem
import com.music.innertube.models.Artist
import com.music.innertube.models.MusicTwoRowItemRenderer
import com.music.innertube.models.oddElements
import com.music.innertube.models.splitBySeparator

object NewReleaseAlbumPage {
    fun fromMusicTwoRowItemRenderer(renderer: MusicTwoRowItemRenderer): AlbumItem? {
        if (renderer.isPlaylist || renderer.isArtist || renderer.isSong) return null
        val browseId = renderer.navigationEndpoint.browseEndpoint?.browseId ?: return null
        if (browseId.startsWith("VL") || browseId.startsWith("UC")) return null
        val playlistId =
            renderer.thumbnailOverlay
                ?.musicItemThumbnailOverlayRenderer
                ?.content
                ?.musicPlayButtonRenderer
                ?.playNavigationEndpoint
                ?.anyWatchEndpoint
                ?.playlistId
                ?: renderer.menu?.menuRenderer?.items?.firstNotNullOfOrNull { item ->
                    item.menuNavigationItemRenderer?.navigationEndpoint?.anyWatchEndpoint?.playlistId
                        ?: item.menuServiceItemRenderer?.serviceEndpoint?.queueAddEndpoint?.queueTarget?.playlistId
                }
                ?: browseId
        val subtitleSegments = renderer.subtitle?.runs?.splitBySeparator().orEmpty()
        fun isPureYearSegment(segment: List<com.music.innertube.models.Run>): Boolean =
            segment.size == 1 && segment.firstOrNull()?.text?.trim()?.toIntOrNull() != null
        val artistRuns = when {
            subtitleSegments.size >= 3 -> subtitleSegments[1]
            subtitleSegments.size == 2 -> {
                if (isPureYearSegment(subtitleSegments[1])) {
                    subtitleSegments[0].takeIf { runs ->
                        runs.any { it.navigationEndpoint?.browseEndpoint != null }
                    }.orEmpty()
                } else {
                    subtitleSegments[1]
                }
            }
            subtitleSegments.size == 1 -> {
                val only = subtitleSegments[0]
                if (isPureYearSegment(only)) emptyList() else only
            }
            else -> emptyList()
        }
        return AlbumItem(
            browseId = browseId,
            playlistId = playlistId,
            title =
                renderer.title.runs
                    ?.firstOrNull()
                    ?.text ?: return null,
            artists =
                artistRuns.oddElements().map {
                    Artist(
                        name = it.text,
                        id = it.navigationEndpoint?.browseEndpoint?.browseId,
                    )
                },
            year =
                renderer.subtitle
                    ?.runs
                    ?.lastOrNull()
                    ?.text
                    ?.toIntOrNull(),
            thumbnail = renderer.thumbnailRenderer.musicThumbnailRenderer?.getThumbnailUrl() ?: return null,
            explicit =
                renderer.subtitleBadges?.find {
                    it.musicInlineBadgeRenderer?.icon?.iconType == "MUSIC_EXPLICIT_BADGE"
                } != null,
        )
    }
}
