package com.convx.music.utils

import android.content.Context
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStreamWriter
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.Properties
import java.util.concurrent.ConcurrentHashMap

data class AuthSeedSnapshot(
    val cookie: String?,
    val visitorData: String?,
    val dataSyncId: String?,
    val useLoginForBrowse: Boolean,
)

/**
 * Pure-JVM atomic file mirror for the 4 startup auth keys in [Context.getNoBackupFilesDir].
 * Eliminates blocking DataStore reads on `App.onCreate()` without needing native MMKV binaries.
 */
class AuthSeedCache(private val file: File) {

    private val ioLock = Any()

    fun read(): AuthSeedSnapshot? = synchronized(ioLock) {
        if (!file.isFile) return@synchronized null
        val props = Properties()
        val loaded = runCatching {
            file.bufferedReader(Charsets.UTF_8).use { reader ->
                props.load(reader)
            }
            props
        }.getOrNull()

        if (loaded == null || loaded.getProperty(KEY_SEEDED) != "true") {
            runCatching { file.delete() }
            return@synchronized null
        }

        val useLoginRaw = loaded.getProperty(KEY_USE_LOGIN_FOR_BROWSE)
        if (useLoginRaw != null && useLoginRaw != "true" && useLoginRaw != "false") {
            runCatching { file.delete() }
            return@synchronized null
        }

        AuthSeedSnapshot(
            cookie = normalizeToken(loaded.getProperty(KEY_COOKIE)),
            visitorData = normalizeToken(loaded.getProperty(KEY_VISITOR_DATA)),
            dataSyncId = normalizeToken(loaded.getProperty(KEY_DATA_SYNC_ID)),
            useLoginForBrowse = useLoginRaw?.toBooleanStrictOrNull() ?: true,
        )
    }

    fun write(snapshot: AuthSeedSnapshot) = synchronized(ioLock) {
        val props = Properties().apply {
            setProperty(KEY_SEEDED, "true")
            setProperty(KEY_COOKIE, normalizeToken(snapshot.cookie).orEmpty())
            setProperty(KEY_VISITOR_DATA, normalizeToken(snapshot.visitorData).orEmpty())
            setProperty(KEY_DATA_SYNC_ID, normalizeToken(snapshot.dataSyncId).orEmpty())
            setProperty(KEY_USE_LOGIN_FOR_BROWSE, snapshot.useLoginForBrowse.toString())
        }
        val parent = file.parentFile
        if (parent != null && !parent.exists()) {
            parent.mkdirs()
        }
        val tmpFile = File(parent ?: File("."), "${file.name}.tmp")
        try {
            FileOutputStream(tmpFile).use { fos ->
                OutputStreamWriter(fos, Charsets.UTF_8).use { writer ->
                    props.store(writer, null)
                    writer.flush()
                }
                runCatching { fos.fd.sync() }
            }
            try {
                Files.move(
                    tmpFile.toPath(),
                    file.toPath(),
                    StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE,
                )
            } catch (_: Exception) {
                try {
                    Files.move(
                        tmpFile.toPath(),
                        file.toPath(),
                        StandardCopyOption.REPLACE_EXISTING,
                    )
                } catch (_: Exception) {
                    if (file.exists()) file.delete()
                    if (!tmpFile.renameTo(file)) {
                        tmpFile.copyTo(file, overwrite = true)
                    }
                }
            }
        } finally {
            if (tmpFile.exists()) {
                runCatching { tmpFile.delete() }
            }
        }
    }

    fun clear() = synchronized(ioLock) {
        val tmpFile = File(file.parentFile ?: File("."), "${file.name}.tmp")
        runCatching { if (file.exists()) file.delete() }
        runCatching { if (tmpFile.exists()) tmpFile.delete() }
    }

    companion object {
        private const val FILE_NAME = "auth_seed.properties"
        private const val KEY_SEEDED = "seeded"
        private const val KEY_COOKIE = "cookie"
        private const val KEY_VISITOR_DATA = "visitorData"
        private const val KEY_DATA_SYNC_ID = "dataSyncId"
        private const val KEY_USE_LOGIN_FOR_BROWSE = "useLoginForBrowse"

        private val instances = ConcurrentHashMap<String, AuthSeedCache>()

        fun normalizeToken(raw: String?): String? =
            raw?.takeIf { it.isNotBlank() && it != "null" }

        fun forContext(context: Context): AuthSeedCache {
            val appContext = context.applicationContext
            val target = File(appContext.noBackupFilesDir, FILE_NAME)
            return instances.getOrPut(target.absolutePath) { AuthSeedCache(target) }
        }
    }
}
