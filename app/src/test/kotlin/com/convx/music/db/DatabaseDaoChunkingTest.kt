package com.convx.music.db

import android.database.Cursor
import androidx.room.Query
import androidx.room.Transaction
import androidx.sqlite.db.SupportSQLiteDatabase
import com.convx.music.db.entities.Song
import com.convx.music.db.entities.SongEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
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

    @Test
    fun getSongsByIdsBlockingChunksAtOrBelow900AndHandlesEmpty() {
        val recordedChunkSizes = mutableListOf<Int>()
        val dao = createProxyDao(
            getSongsByIdsBlockingChunkHandler = { chunk ->
                recordedChunkSizes.add(chunk.size)
                chunk.map { id -> Song(SongEntity(id = id, title = id), emptyList(), null, null) }
            }
        )

        assertEquals(emptyList<Song>(), dao.getSongsByIdsBlocking(emptyList()))
        assertTrue(recordedChunkSizes.isEmpty())

        val ids = (1..2000).map { "album_song_$it" } + listOf("album_song_1", "album_song_2")
        val result = dao.getSongsByIdsBlocking(ids)
        assertEquals(listOf(900, 900, 200), recordedChunkSizes)
        assertEquals(2000, result.size)
    }

    @Test
    fun allByNameQueriesUseCollateNocase() {
        val daoFile = listOf(
            File("src/main/kotlin/com/convx/music/db/DatabaseDao.kt"),
            File("app/src/main/kotlin/com/convx/music/db/DatabaseDao.kt"),
        ).firstOrNull { it.exists() }
            ?: error("Could not locate DatabaseDao.kt from working dir ${File(".").absolutePath}")

        val source = daoFile.readText()
        // Room's @Query uses BINARY retention (invisible to runtime reflection), so parse the
        // actual @Query annotations attached to every *ByNameAsc / *ByNameDesc DAO method.
        val funRegex = Regex("""fun\s+(\w+ByName(?:Asc|Desc))\s*\(""")
        val matches = funRegex.findAll(source).toList()
        assertEquals(
            "Expected all 17 *ByNameAsc/Desc DAO methods",
            17,
            matches.size,
        )

        val missingCollate = matches.mapNotNull { match ->
            val methodName = match.groupValues[1]
            val before = source.substring(0, match.range.first)
            val queryStart = before.lastIndexOf("@Query(")
            val queryBlock = if (queryStart >= 0) before.substring(queryStart) else ""
            val belongsToThisMethod = queryStart >= 0 && !queryBlock.contains("fun ")
            if (!belongsToThisMethod || !queryBlock.contains("COLLATE NOCASE", ignoreCase = true)) {
                "$methodName: ${queryBlock.trim()}"
            } else {
                null
            }
        }
        assertTrue(
            "All *ByNameAsc/Desc SQL queries must use COLLATE NOCASE: $missingCollate",
            missingCollate.isEmpty(),
        )
    }

    @Test
    fun migrations5To6And6To7UseParameterizedQueriesSafeForApostrophes() {
        val unsafeExecSqlCalls = mutableListOf<String>()
        val safeExecSqlCalls = mutableListOf<Pair<String, List<Any?>>>()

        fun createFakeCursor(rows: List<Array<Any?>>): Cursor {
            var index = -1
            return Proxy.newProxyInstance(
                Cursor::class.java.classLoader,
                arrayOf(Cursor::class.java),
            ) { _, method, args ->
                when (method.name) {
                    "moveToNext" -> {
                        index++
                        index < rows.size
                    }
                    "getString" -> rows[index][args[0] as Int] as String?
                    "getLong" -> (rows[index][args[0] as Int] as Number).toLong()
                    "close" -> Unit
                    else -> error("Unexpected Cursor method: ${method.name}")
                }
            } as Cursor
        }

        fun createFakeDb(rows: List<Array<Any?>>): SupportSQLiteDatabase =
            Proxy.newProxyInstance(
                SupportSQLiteDatabase::class.java.classLoader,
                arrayOf(SupportSQLiteDatabase::class.java),
            ) { _, method, args ->
                when (method.name) {
                    "query" -> createFakeCursor(rows)
                    "execSQL" -> {
                        val sql = args[0] as String
                        if (args.size == 1) {
                            unsafeExecSqlCalls.add(sql)
                        } else {
                            @Suppress("UNCHECKED_CAST")
                            val bindArgs = (args[1] as Array<Any?>).toList()
                            safeExecSqlCalls.add(sql to bindArgs)
                        }
                        Unit
                    }
                    else -> error("Unexpected SupportSQLiteDatabase method: ${method.name}")
                }
            } as SupportSQLiteDatabase

        val apostrophePlaylistId = "PL'rock'n'roll'123"
        Migration5To6().onPostMigrate(createFakeDb(listOf(arrayOf(apostrophePlaylistId))))

        val apostropheSongId = "song'o'clock'456"
        Migration6To7().onPostMigrate(createFakeDb(listOf(arrayOf(apostropheSongId, 1700000000L))))

        assertTrue("Migrations must never use 1-arg interpolated execSQL: $unsafeExecSqlCalls", unsafeExecSqlCalls.isEmpty())
        assertEquals(2, safeExecSqlCalls.size)
        assertEquals("UPDATE playlist SET browseId = ? WHERE id = ?", safeExecSqlCalls[0].first)
        assertEquals(listOf<Any?>(apostrophePlaylistId, apostrophePlaylistId), safeExecSqlCalls[0].second)
        assertEquals("UPDATE song SET inLibrary = ? WHERE id = ?", safeExecSqlCalls[1].first)
        assertEquals(listOf<Any?>(1700000000L, apostropheSongId), safeExecSqlCalls[1].second)
    }

    private fun createProxyDao(
        playlistDuplicatesChunkHandler: (String, List<String>) -> List<String> = { _, _ -> emptyList() },
        songsByIdsChunkHandler: (List<String>) -> Any = { _ -> flowOf(emptyList<Song>()) },
        randomLikedSongIdsHandler: (Int) -> List<String> = { emptyList() },
        getSongsByIdsChunkHandler: (List<String>) -> List<Song> = { emptyList() },
        getSongsByIdsBlockingChunkHandler: (List<String>) -> List<Song> = { emptyList() },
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
                "getSongsByIdsBlockingChunk" -> {
                    @Suppress("UNCHECKED_CAST")
                    getSongsByIdsBlockingChunkHandler(args[0] as List<String>)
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
