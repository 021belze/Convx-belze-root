package com.convx.music.db

import androidx.room.Query
import androidx.room.Transaction
import com.convx.music.db.entities.Song
import com.convx.music.db.entities.SongEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.invoke.MethodHandles
import java.lang.reflect.Proxy
import kotlin.coroutines.Continuation

class DatabaseDaoChunkingTest {

    @Test
    fun noTransactionalRoomQueryUsesRandom() {
        val offenders = DatabaseDao::class.java.declaredMethods.mapNotNull { method ->
            val query = method.getAnnotation(Query::class.java)?.value ?: return@mapNotNull null
            val hasTransaction = method.isAnnotationPresent(Transaction::class.java)
            if (hasTransaction && query.contains("RANDOM(", ignoreCase = true)) {
                "${method.name}: $query"
            } else {
                null
            }
        }
        assertTrue(
            "Room @Transaction @Query must never use ORDER BY RANDOM() (two-pass _stmt.reset() crashes): $offenders",
            offenders.isEmpty(),
        )
    }

    @Test
    fun getRandomLikedSongsHydratesDeterministicallyAndPreservesOrder() = runBlocking {
        val fetchedIdBatches = mutableListOf<List<String>>()
        val songA = Song(SongEntity(id = "id_a", title = "A"), emptyList(), null, null)
        val songB = Song(SongEntity(id = "id_b", title = "B"), emptyList(), null, null)

        val dao = createProxyDao(
            randomLikedSongIdsHandler = { limit ->
                assertEquals(5, limit)
                // Include a concurrently deleted id ("id_deleted") to verify safe skipping.
                listOf("id_b", "id_deleted", "id_a")
            },
            getSongsByIdsChunkHandler = { chunk ->
                fetchedIdBatches.add(chunk)
                // Return in different DB order than requested; helper must restore random order.
                listOf(songA, songB)
            },
        )

        assertEquals(emptyList<Song>(), dao.getRandomLikedSongs(0))
        assertTrue(fetchedIdBatches.isEmpty())

        val result = dao.getRandomLikedSongs(5)
        assertEquals(listOf("id_b", "id_a"), result.map { it.id })
        assertEquals(listOf(listOf("id_b", "id_deleted", "id_a")), fetchedIdBatches)
    }

    @Test
    fun playlistDuplicatesChunksQueriesAtOrBelow900() {
        val recordedChunkSizes = mutableListOf<Int>()
        val dao = createProxyDao(
            playlistDuplicatesChunkHandler = { _, chunk ->
                recordedChunkSizes.add(chunk.size)
                listOf(chunk.first())
            }
        )

        assertEquals(emptyList<String>(), dao.playlistDuplicates("pl_1", emptyList()))
        assertTrue(recordedChunkSizes.isEmpty())

        val ids = (1..2100).map { "song_$it" }
        val duplicates = dao.playlistDuplicates("pl_1", ids)

        assertEquals(listOf(900, 900, 300), recordedChunkSizes)
        assertEquals(listOf("song_1", "song_901", "song_1801"), duplicates)
    }

    @Test
    fun songsByIdsChunksFlowQueriesAtOrBelow900() = runBlocking {
        val recordedChunkSizes = mutableListOf<Int>()
        val dao = createProxyDao(
            songsByIdsChunkHandler = { chunk ->
                recordedChunkSizes.add(chunk.size)
                flowOf(emptyList<Song>())
            }
        )

        val empty = dao.songsByIds(emptyList()).first()
        assertEquals(emptyList<Song>(), empty)
        assertTrue(recordedChunkSizes.isEmpty())

        val ids = (1..1900).map { "track_$it" }
        val combined = dao.songsByIds(ids).first()
        assertEquals(emptyList<Song>(), combined)
        assertEquals(listOf(900, 900, 100), recordedChunkSizes)
    }

    private fun createProxyDao(
        playlistDuplicatesChunkHandler: (String, List<String>) -> List<String> = { _, _ -> emptyList() },
        songsByIdsChunkHandler: (List<String>) -> Any = { _ -> flowOf(emptyList<Song>()) },
        randomLikedSongIdsHandler: (Int) -> List<String> = { emptyList() },
        getSongsByIdsChunkHandler: (List<String>) -> List<Song> = { emptyList() },
    ): DatabaseDao {
        val defaultImpls = runCatching {
            Class.forName("com.convx.music.db.DatabaseDao\$DefaultImpls")
        }.getOrNull()

        return Proxy.newProxyInstance(
            DatabaseDao::class.java.classLoader,
            arrayOf(DatabaseDao::class.java),
        ) { proxy, method, args ->
            when (method.name) {
                "playlistDuplicatesChunk" -> {
                    @Suppress("UNCHECKED_CAST")
                    playlistDuplicatesChunkHandler(args[0] as String, args[1] as List<String>)
                }
                "songsByIdsChunk" -> {
                    @Suppress("UNCHECKED_CAST")
                    songsByIdsChunkHandler(args[0] as List<String>)
                }
                "randomLikedSongIds" -> {
                    randomLikedSongIdsHandler(args[0] as Int)
                }
                "getSongsByIdsChunk" -> {
                    @Suppress("UNCHECKED_CAST")
                    getSongsByIdsChunkHandler(args[0] as List<String>)
                }
                else -> {
                    if (method.isDefault) {
                        val lookup = MethodHandles.privateLookupIn(DatabaseDao::class.java, MethodHandles.lookup())
                        lookup.unreflectSpecial(method, DatabaseDao::class.java)
                            .bindTo(proxy)
                            .invokeWithArguments(*(args ?: emptyArray()))
                    } else if (defaultImpls != null) {
                        val paramTypes = arrayOf(DatabaseDao::class.java, *method.parameterTypes)
                        val staticMethod = defaultImpls.getMethod(method.name, *paramTypes)
                        val staticArgs = arrayOf(proxy, *(args ?: emptyArray()))
                        staticMethod.invoke(null, *staticArgs)
                    } else {
                        error("Unexpected unmocked DAO method: ${method.name}")
                    }
                }
            }
        } as DatabaseDao
    }
}
