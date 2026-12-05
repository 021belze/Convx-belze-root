/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.convx.music.models

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import java.io.Serializable

@Immutable
data class PersistQueue(
    val title: String?,
    val items: List<MediaMetadata>,
    val mediaItemIndex: Int,
    val position: Long,
    val queueType: QueueType = QueueType.LIST,
    val queueData: QueueData? = null,
) : Serializable {
    companion object {
        private const val serialVersionUID: Long = 1L
    }
}

@Immutable
sealed class QueueType : Serializable {
    companion object {
        private const val serialVersionUID: Long = 1L
    }

    object LIST : QueueType() {
        private const val serialVersionUID: Long = 1L
        private fun readResolve(): Any = LIST
    }

    object YOUTUBE : QueueType() {
        private const val serialVersionUID: Long = 1L
        private fun readResolve(): Any = YOUTUBE
    }

    object YOUTUBE_ALBUM_RADIO : QueueType() {
        private const val serialVersionUID: Long = 1L
        private fun readResolve(): Any = YOUTUBE_ALBUM_RADIO
    }

    object LOCAL_ALBUM_RADIO : QueueType() {
        private const val serialVersionUID: Long = 1L
        private fun readResolve(): Any = LOCAL_ALBUM_RADIO
    }
}

@Stable
sealed class QueueData : Serializable {
    companion object {
        private const val serialVersionUID: Long = 1L
    }

    data class YouTubeData(
        val endpoint: String,
        val continuation: String? = null
    ) : QueueData() {
        companion object {
            private const val serialVersionUID: Long = 1L
        }
    }

    data class YouTubeAlbumRadioData(
        val playlistId: String,
        val albumSongCount: Int = 0,
        val continuation: String? = null,
        val firstTimeLoaded: Boolean = false
    ) : QueueData() {
        companion object {
            private const val serialVersionUID: Long = 1L
        }
    }

    data class LocalAlbumRadioData(
        val albumId: String,
        val startIndex: Int = 0,
        val playlistId: String? = null,
        val continuation: String? = null,
        val firstTimeLoaded: Boolean = false
    ) : QueueData() {
        companion object {
            private const val serialVersionUID: Long = 1L
        }
    }
}
