package com.convx.music.utils

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class AuthSeedCacheTest {

    @Test
    fun `read returns null when file does not exist yet`() {
        val dir = Files.createTempDirectory("auth_seed_missing").toFile()
        try {
            val cache = AuthSeedCache(File(dir, "auth_seed.properties"))
            assertNull(cache.read())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `atomic write and read preserves all four auth keys and leaves no temp file`() {
        val dir = Files.createTempDirectory("auth_seed_rw").toFile()
        try {
            val file = File(dir, "auth_seed.properties")
            val cache = AuthSeedCache(file)
            val expected = AuthSeedSnapshot(
                cookie = "SAPISID=abc123; HSID=xyz",
                visitorData = "CgtdemoVisitor123%3D%3D",
                dataSyncId = "1234567890||987654321",
                useLoginForBrowse = false,
            )

            cache.write(expected)

            assertEquals(expected, cache.read())
            assertFalse(File(dir, "auth_seed.properties.tmp").exists())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `write normalizes blank and literal null tokens while remaining seeded`() {
        val dir = Files.createTempDirectory("auth_seed_norm").toFile()
        try {
            val cache = AuthSeedCache(File(dir, "auth_seed.properties"))
            cache.write(
                AuthSeedSnapshot(
                    cookie = "  ",
                    visitorData = "guest_visitor_1",
                    dataSyncId = "null",
                    useLoginForBrowse = true,
                )
            )

            val readBack = cache.read()
            assertNotNull(readBack)
            assertEquals(
                AuthSeedSnapshot(
                    cookie = null,
                    visitorData = "guest_visitor_1",
                    dataSyncId = null,
                    useLoginForBrowse = true,
                ),
                readBack,
            )
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `corrupt or unseeded file recovers safely to null and deletes bad file`() {
        val dir = Files.createTempDirectory("auth_seed_corrupt").toFile()
        try {
            val file = File(dir, "auth_seed.properties")
            file.writeText("cookie=stale\n") // missing seeded sentinel
            val cache = AuthSeedCache(file)

            assertNull(cache.read())
            assertFalse(file.exists())

            file.writeText("seeded=true\nuseLoginForBrowse=not_a_boolean\n")
            assertNull(cache.read())
            assertFalse(file.exists())

            val healthy = AuthSeedSnapshot("SID=ok", "vis", "sync", true)
            cache.write(healthy)
            assertEquals(healthy, cache.read())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `clear wipes persisted auth seed and temp files on logout`() {
        val dir = Files.createTempDirectory("auth_seed_clear").toFile()
        try {
            val file = File(dir, "auth_seed.properties")
            val tmpFile = File(dir, "auth_seed.properties.tmp")
            val cache = AuthSeedCache(file)

            cache.write(AuthSeedSnapshot("SID=1", "v1", "d1", true))
            tmpFile.writeText("leftover")

            cache.clear()

            assertFalse(file.exists())
            assertFalse(tmpFile.exists())
            assertNull(cache.read())
        } finally {
            dir.deleteRecursively()
        }
    }
}
