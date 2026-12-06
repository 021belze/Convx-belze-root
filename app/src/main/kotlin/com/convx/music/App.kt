/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.convx.music

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import android.os.StrictMode
import android.widget.Toast
import androidx.datastore.preferences.core.edit
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.svg.SvgDecoder
import coil3.disk.DiskCache
import coil3.disk.directory
import coil3.gif.AnimatedImageDecoder
import coil3.gif.GifDecoder
import coil3.memory.MemoryCache
import coil3.request.CachePolicy
import android.graphics.Bitmap
import coil3.request.allowHardware
import coil3.request.bitmapConfig
import coil3.request.crossfade
import com.music.innertube.YouTube
import com.music.innertube.models.IpVersion
import com.music.innertube.models.YouTubeLocale
import com.music.lastfm.LastFM
import com.convx.music.constants.*
import com.convx.music.di.ApplicationScope
import com.convx.music.extensions.toEnum
import com.convx.music.extensions.toInetSocketAddress
import com.convx.music.utils.AuthSeedCache
import com.convx.music.utils.AuthSeedSnapshot
import com.convx.music.utils.CrashHandler
import com.convx.music.utils.DebugLogs
import com.convx.music.utils.cipher.CipherDeobfuscator
import com.convx.music.utils.dataStore
import com.convx.music.utils.get
import com.convx.music.utils.reportException
import com.convx.music.utils.warmPreferenceMirror
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Credentials
import timber.log.Timber
import java.net.Authenticator
import java.net.PasswordAuthentication
import java.net.Proxy
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject

@HiltAndroidApp
class App : Application(), SingletonImageLoader.Factory {

    @Inject
    @ApplicationScope
    lateinit var applicationScope: CoroutineScope

    private fun currentProcessName(): String {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            return Application.getProcessName()
        }
        return runCatching {
            java.io.File("/proc/self/cmdline").readText().trim { it <= ' ' || it == '\u0000' }
        }.getOrElse { "" }
    }

    override fun onCreate() {
        super.onCreate()
        if (currentProcessName().endsWith(":crash")) return

        // Start warming the process-wide DataStore snapshot asynchronously before anything reads it.
        dataStore.warmPreferenceMirror()

        // Restored synchronously from pure-JVM atomic properties file (<1ms) before MusicService
        // can start playback and hit the guest-session fallback. Falls back once to DataStore
        // when auth_seed.properties has not been seeded yet.
        val authSeedCache = AuthSeedCache.forContext(this)
        val seededAuth = authSeedCache.read()
        if (seededAuth != null) {
            YouTube.cookie = seededAuth.cookie
            YouTube.visitorData = seededAuth.visitorData
            YouTube.dataSyncId = seededAuth.dataSyncId
            YouTube.useLoginForBrowse = seededAuth.useLoginForBrowse
        } else {
            val cookie = dataStore.get(InnerTubeCookieKey, "").takeIf { it.isNotBlank() && it != "null" }
            val visitorData = dataStore.get(VisitorDataKey, "").takeIf { it.isNotBlank() && it != "null" }
            val dataSyncId = dataStore.get(DataSyncIdKey, "").takeIf { it.isNotBlank() && it != "null" }
            val useLoginForBrowse = dataStore.get(UseLoginForBrowse, true)
            YouTube.cookie = cookie
            YouTube.visitorData = visitorData
            YouTube.dataSyncId = dataSyncId
            YouTube.useLoginForBrowse = useLoginForBrowse
            applicationScope.launch(Dispatchers.IO) {
                authSeedCache.write(
                    AuthSeedSnapshot(
                        cookie = cookie,
                        visitorData = visitorData,
                        dataSyncId = dataSyncId,
                        useLoginForBrowse = useLoginForBrowse,
                    )
                )
            }
        }

        // StrictMode in debug builds only: logs main-thread IO/closable leaks without affecting release.
        if (BuildConfig.DEBUG) {
            StrictMode.setThreadPolicy(
                StrictMode.ThreadPolicy.Builder()
                    .detectDiskReads()
                    .detectDiskWrites()
                    .detectNetwork()
                    .detectCustomSlowCalls()
                    .penaltyLog()
                    .build()
            )
            StrictMode.setVmPolicy(
                StrictMode.VmPolicy.Builder()
                    .detectLeakedClosableObjects()
                    .detectActivityLeaks()
                    .penaltyLog()
                    .build()
            )
        }

        // Install crash handler first
        CrashHandler.install(this)

        // Initialize cipher deobfuscator for WEB_REMIX streaming
        CipherDeobfuscator.initialize(this)

        if (BuildConfig.DEBUG) {
            Timber.plant(Timber.DebugTree())
            Timber.plant(DebugLogs.tree(this))
        }

        // Load the coil cache size on a background thread so the first image
        // render never blocks on a DataStore read. Mirror into lightweight
        // SharedPreferences and rebuild if newImageLoader() already ran with a
        // different fallback size.
        applicationScope.launch(Dispatchers.IO) {
            val resolved = dataStore.data.map { it[MaxImageCacheSizeKey] ?: 512 }.first()
            writePersistedCoilCacheSizeMb(resolved)
            cachedCoilCacheSize = resolved
            if (appliedCoilCacheSize != null && appliedCoilCacheSize != resolved) {
                applyImageCacheSize(resolved)
            }
        }

        // تهيئة إعدادات التطبيق عند الإقلاع
        applicationScope.launch(Dispatchers.IO) {
            initializeSettings()
            observeSettingsChanges()
        }
    }

    private val postFirstDrawPrewarmStarted = AtomicBoolean(false)

    internal fun schedulePostFirstDrawPrewarm() {
        if (!postFirstDrawPrewarmStarted.compareAndSet(false, true)) return
        applicationScope.launch(Dispatchers.IO) {
            CipherDeobfuscator.prewarm()
        }
    }

    private suspend fun initializeSettings() {
        val settings = dataStore.data.first()
        val locale = Locale.getDefault()
        val languageTag = locale.language

        YouTube.locale = YouTubeLocale(
            gl = settings[ContentCountryKey]?.takeIf { it != SYSTEM_DEFAULT }
                ?: locale.country.takeIf { it in CountryCodeToName }
                ?: "US",
            hl = settings[ContentLanguageKey]?.takeIf { it != SYSTEM_DEFAULT }
                ?: locale.language.takeIf { it in LanguageCodeToName }
                ?: languageTag.takeIf { it in LanguageCodeToName }
                ?: "en"
        )

        // Initialize LastFM with API keys from BuildConfig (GitHub Secrets)
        LastFM.initialize(
            apiKey = BuildConfig.LASTFM_API_KEY.takeIf { it.isNotEmpty() } ?: "",
            secret = BuildConfig.LASTFM_SECRET.takeIf { it.isNotEmpty() } ?: ""
        )

        applyProxySettings(settings)

        YouTube.useLoginForBrowse = settings[UseLoginForBrowse] ?: true
        YouTube.ipVersion = settings[IpVersionKey]?.toEnum(defaultValue = IpVersion.AUTO) ?: IpVersion.AUTO

        val channel = NotificationChannel(
            "updates",
            getString(R.string.update_channel_name),
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = getString(R.string.update_channel_desc)
        }
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(channel)
    }

    private fun observeSettingsChanges() {
        applicationScope.launch(Dispatchers.IO) {
            dataStore.data
                .map { it[VisitorDataKey] }
                .distinctUntilChanged()
                .collect { visitorData ->
                    // A blank value is not "no account", it is a broken one: it still
                    // gets sent as an empty X-Goog-Visitor-Id and YouTube rejects every
                    // request. Treat it as absent so a fresh one is fetched and stored.
                    YouTube.visitorData = visitorData?.takeIf { it.isNotBlank() && it != "null" }
                        ?: YouTube.visitorData().getOrNull()?.also { newVisitorData ->
                            dataStore.edit { settings ->
                                settings[VisitorDataKey] = newVisitorData
                            }
                        }
                }
        }

        applicationScope.launch(Dispatchers.IO) {
            dataStore.data
                .map { it[DataSyncIdKey] }
                .distinctUntilChanged()
                .collect { dataSyncId ->
                    // Assigned raw: blank/"null"/"||" handling lives in
                    // InnerTube.dataSyncId's setter so every path that assigns it
                    // (login, this collector, channel switch, token import) gets the
                    // same normalization. Truncating here — and keeping the wrong
                    // half of "||" — is what silently reverted channel switches back
                    // to primary, since this collector re-fires on every write.
                    YouTube.dataSyncId = dataSyncId
                }
        }

        applicationScope.launch(Dispatchers.IO) {
            dataStore.data
                .map { it[InnerTubeCookieKey] }
                .distinctUntilChanged()
                .collect { cookie ->
                    try {
                        YouTube.cookie = cookie?.takeIf { it.isNotBlank() && it != "null" }
                    } catch (e: Exception) {
                        Timber.e(e, "Could not parse cookie. Clearing existing cookie.")
                        forgetAccount(this@App)
                    }
                }
        }

        applicationScope.launch(Dispatchers.IO) {
            dataStore.data
                .map { it[LastFMSessionKey] }
                .distinctUntilChanged()
                .collect { session ->
                    try {
                        LastFM.sessionKey = session
                    } catch (e: Exception) {
                        Timber.e("Error while loading last.fm session key. %s", e.message)
                    }
                }
        }

        applicationScope.launch(Dispatchers.IO) {
            dataStore.data
                .map { Triple(it[ContentCountryKey], it[ContentLanguageKey], it[AppLanguageKey]) }
                .distinctUntilChanged()
                .collect { (contentCountry, contentLanguage, appLanguage) ->
                    val systemLocale = Locale.getDefault()
                    val effectiveAppLocale = appLanguage
                        ?.takeUnless { it == SYSTEM_DEFAULT }
                        ?.let { Locale.forLanguageTag(it) }
                        ?: systemLocale

                    YouTube.locale = YouTubeLocale(
                        gl = contentCountry?.takeIf { it != SYSTEM_DEFAULT }
                            ?: effectiveAppLocale.country.takeIf { it in CountryCodeToName }
                            ?: systemLocale.country.takeIf { it in CountryCodeToName }
                            ?: "US",
                        hl = contentLanguage?.takeIf { it != SYSTEM_DEFAULT }
                            ?: effectiveAppLocale.toLanguageTag().takeIf { it in LanguageCodeToName }
                            ?: effectiveAppLocale.language.takeIf { it in LanguageCodeToName }
                            ?: "en"
                    )
                }
        }

        applicationScope.launch(Dispatchers.IO) {
            dataStore.data
                .map { it[IpVersionKey] }
                .distinctUntilChanged()
                .collect { ipVersion ->
                    YouTube.ipVersion = ipVersion?.toEnum(defaultValue = IpVersion.AUTO) ?: IpVersion.AUTO
                }
        }

        applicationScope.launch(Dispatchers.IO) {
            val authSeedCache = AuthSeedCache.forContext(this@App)
            dataStore.data
                .map { prefs ->
                    AuthSeedSnapshot(
                        cookie = prefs[InnerTubeCookieKey]?.takeIf { it.isNotBlank() && it != "null" },
                        visitorData = prefs[VisitorDataKey]?.takeIf { it.isNotBlank() && it != "null" },
                        dataSyncId = prefs[DataSyncIdKey]?.takeIf { it.isNotBlank() && it != "null" },
                        useLoginForBrowse = prefs[UseLoginForBrowse] ?: true,
                    )
                }
                .distinctUntilChanged()
                .collect { snapshot ->
                    YouTube.useLoginForBrowse = snapshot.useLoginForBrowse
                    authSeedCache.write(snapshot)
                }
        }

        applicationScope.launch(Dispatchers.IO) {
            dataStore.data
                .map { prefs ->
                    listOf(
                        prefs[ProxyEnabledKey],
                        prefs[ProxyUrlKey],
                        prefs[ProxyTypeKey],
                        prefs[ProxyUsernameKey],
                        prefs[ProxyPasswordKey],
                    )
                }
                .distinctUntilChanged()
                .drop(1)
                .collect {
                    applyProxySettings(dataStore.data.first())
                }
        }
    }

    private suspend fun applyProxySettings(settings: androidx.datastore.preferences.core.Preferences) {
        if (settings[ProxyEnabledKey] != true) {
            YouTube.proxy = null
            YouTube.proxyAuth = null
            Authenticator.setDefault(null)
            return
        }

        val username = settings[ProxyUsernameKey].orEmpty()
        val password = settings[ProxyPasswordKey].orEmpty()
        val type = settings[ProxyTypeKey].toEnum(defaultValue = Proxy.Type.HTTP)

        if (username.isNotEmpty() || password.isNotEmpty()) {
            if (type == Proxy.Type.HTTP) {
                YouTube.proxyAuth = Credentials.basic(username, password)
                Authenticator.setDefault(null)
            } else {
                YouTube.proxyAuth = null
                Authenticator.setDefault(object : Authenticator() {
                    override fun getPasswordAuthentication(): PasswordAuthentication =
                        PasswordAuthentication(username, password.toCharArray())
                })
            }
        } else {
            YouTube.proxyAuth = null
            Authenticator.setDefault(null)
        }

        try {
            YouTube.proxy = settings[ProxyUrlKey]
                ?.takeIf { it.isNotBlank() }
                ?.let { Proxy(type, it.toInetSocketAddress()) }
        } catch (e: Exception) {
            YouTube.proxy = null
            withContext(Dispatchers.Main) {
                Toast.makeText(this@App, getString(R.string.failed_to_parse_proxy), Toast.LENGTH_SHORT).show()
            }
            reportException(e)
        }
    }

    private val coilResetScope =
        CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.IO.limitedParallelism(1))
    private val coilResetGeneration = java.util.concurrent.atomic.AtomicLong(0L)

    private fun readPersistedCoilCacheSizeMb(): Int {
        val prefs = getSharedPreferences("coil_cache_prefs", MODE_PRIVATE)
        return if (prefs.contains("max_image_cache_mb")) {
            prefs.getInt("max_image_cache_mb", 512)
        } else {
            512
        }
    }

    private fun writePersistedCoilCacheSizeMb(sizeMb: Int) {
        getSharedPreferences("coil_cache_prefs", MODE_PRIVATE)
            .edit()
            .putInt("max_image_cache_mb", sizeMb)
            .apply()
    }

    @OptIn(coil3.annotation.DelicateCoilApi::class, coil3.annotation.ExperimentalCoilApi::class)
    fun applyImageCacheSize(newSizeMb: Int, onRebuilt: () -> Unit = {}) {
        cachedCoilCacheSize = newSizeMb
        writePersistedCoilCacheSizeMb(newSizeMb)
        val gen = coilResetGeneration.incrementAndGet()
        coilResetScope.launch {
            if (coilResetGeneration.get() != gen) return@launch
            val oldLoader = runCatching { SingletonImageLoader.get(this@App) }.getOrNull()
            if (newSizeMb == 0) {
                // New loader uses diskCache(null), so reset the singleton first: live image loads
                // immediately get a healthy loader while oldLoader + filesDir/coil are cleaned up.
                SingletonImageLoader.reset()
                runCatching { oldLoader?.diskCache?.clear() }
                runCatching { oldLoader?.shutdown() }
                runCatching { oldLoader?.diskCache?.shutdown() }
                if (coilResetGeneration.get() == gen) {
                    runCatching { filesDir.resolve("coil").deleteRecursively() }
                }
            } else {
                // Release old DiskCache journal before the replacement loader opens filesDir/coil,
                // then swap the singleton before shutting down oldLoader's coroutine scope so no
                // concurrent load receives a shut-down loader.
                runCatching { oldLoader?.diskCache?.shutdown() }
                SingletonImageLoader.reset()
                runCatching { oldLoader?.shutdown() }
            }
            if (coilResetGeneration.get() == gen) {
                withContext(Dispatchers.Main) {
                    onRebuilt()
                }
            }
        }
    }

    @OptIn(coil3.annotation.ExperimentalCoilApi::class)
    fun clearImageCache(
        protectedKeysProvider: suspend () -> Set<String> = { emptySet() },
        onCleared: (Long) -> Unit = {},
    ) {
        coilResetScope.launch {
            val protectedKeys = try {
                protectedKeysProvider()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                emptySet()
            }
            val loader = runCatching { SingletonImageLoader.get(this@App) }.getOrNull()
            val diskCache = loader?.diskCache
            if (diskCache != null) {
                if (protectedKeys.isEmpty()) {
                    runCatching { diskCache.clear() }
                } else {
                    val tempDir = cacheDir.resolve("coil_preserve_tmp")
                    runCatching {
                        tempDir.deleteRecursively()
                        tempDir.mkdirs()
                        val preserved = mutableListOf<Triple<String, java.io.File, java.io.File>>()
                        protectedKeys.forEachIndexed { idx, key ->
                            runCatching {
                                diskCache.openSnapshot(key)?.use { snap ->
                                    val metaTmp = tempDir.resolve("${idx}.meta")
                                    val dataTmp = tempDir.resolve("${idx}.data")
                                    snap.metadata.toFile().copyTo(metaTmp, overwrite = true)
                                    snap.data.toFile().copyTo(dataTmp, overwrite = true)
                                    preserved.add(Triple(key, metaTmp, dataTmp))
                                }
                            }
                        }
                        diskCache.clear()
                        preserved.forEach { (key, metaTmp, dataTmp) ->
                            runCatching {
                                val editor = diskCache.openEditor(key) ?: return@runCatching
                                try {
                                    metaTmp.copyTo(editor.metadata.toFile(), overwrite = true)
                                    dataTmp.copyTo(editor.data.toFile(), overwrite = true)
                                    editor.commit()
                                } catch (e: Exception) {
                                    runCatching { editor.abort() }
                                }
                            }
                        }
                    }.onFailure {
                        runCatching { diskCache.clear() }
                    }
                    runCatching { tempDir.deleteRecursively() }
                }
            } else {
                runCatching { filesDir.resolve("coil").deleteRecursively() }
            }
            val updatedSize = runCatching { loader?.diskCache?.size ?: 0L }.getOrDefault(0L)
            withContext(Dispatchers.Main) {
                onCleared(updatedSize)
            }
        }
    }

    @Volatile
    private var cachedCoilCacheSize: Int? = null

    @Volatile
    private var appliedCoilCacheSize: Int? = null

    override fun newImageLoader(context: PlatformContext): ImageLoader {
        val cacheSize = cachedCoilCacheSize ?: readPersistedCoilCacheSizeMb()
        appliedCoilCacheSize = cacheSize
        return ImageLoader.Builder(this).apply {
            crossfade(false)
            // Use HARDWARE bitmap configuration for direct zero-copy GPU texture uploads
            allowHardware(true)
            bitmapConfig(Bitmap.Config.HARDWARE)
            // Animated GIF backgrounds (Home background picker allows GIF): the
            // platform decoder needs API 28+, GifDecoder covers everything below.
            components {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    add(AnimatedImageDecoder.Factory())
                } else {
                    add(GifDecoder.Factory())
                }
                // User-supplied SVGs (player icons, DIY stickers). Vectors rasterise at the
                // size they are drawn at, so a custom icon never goes soft when scaled up.
                add(SvgDecoder.Factory())
            }
            // Memory cache for fast image loading (prevents network requests on recomposition)
            // Optimized to 10% heap (~15-25MB on mid-range devices like Galaxy A23 5G) to keep RAM usage low
            memoryCache {
                MemoryCache.Builder()
                    .maxSizePercent(context, 0.10)
                    .build()
            }
            if (cacheSize == 0) {
                diskCachePolicy(CachePolicy.DISABLED)
                diskCache(null)
            } else {
                diskCache {
                    DiskCache.Builder()
                        // filesDir, not cacheDir. cacheDir is reclaimable storage: the OS
                        // empties it whenever the device runs low, and any "clear cache"
                        // wipes it outright — which is why artwork kept vanishing after a
                        // while, downloaded songs included, since DownloadUtil pre-caches
                        // their thumbnails here too. Eviction there is driven by device
                        // pressure, not by size, so raising maxSizeBytes never helped.
                        // Growth is still bounded: Coil LRU-evicts against the cap below,
                        // which StorageSettings exposes and can clear on demand.
                        .directory(filesDir.resolve("coil"))
                        .maxSizeBytes(cacheSize * 1024 * 1024L)
                        .build()
                }
            }
        }.build()
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= TRIM_MEMORY_BACKGROUND) {
            SingletonImageLoader.get(this).memoryCache?.clear()
        }
    }

    override fun onLowMemory() {
        super.onLowMemory()
        SingletonImageLoader.get(this).memoryCache?.clear()
    }

    companion object {
        suspend fun forgetAccount(context: Context) {
            Timber.d("forgetAccount: Starting logout process")

            // Clear DataStore preferences
            Timber.d("forgetAccount: Clearing DataStore preferences")
            context.dataStore.edit { settings ->
                settings.remove(InnerTubeCookieKey)
                settings.remove(VisitorDataKey)
                settings.remove(DataSyncIdKey)
                settings.remove(AccountNameKey)
                settings.remove(AccountEmailKey)
                settings.remove(AccountChannelHandleKey)
                settings.remove(SavedAccountsKey)
            }
            withContext(Dispatchers.IO) {
                AuthSeedCache.forContext(context).clear()
            }
            Timber.d("forgetAccount: DataStore preferences cleared")

            // Immediately clear YouTube object's auth state
            Timber.d("forgetAccount: Clearing YouTube object auth state")
            Timber.d("forgetAccount: Before - hasCookie=${YouTube.cookie != null}, hasVisitorData=${YouTube.visitorData != null}, hasDataSyncId=${YouTube.dataSyncId != null}")
            YouTube.cookie = null
            YouTube.visitorData = null
            YouTube.dataSyncId = null
            Timber.d("forgetAccount: After - hasCookie=${YouTube.cookie != null}, hasVisitorData=${YouTube.visitorData != null}, hasDataSyncId=${YouTube.dataSyncId != null}")

            // Clear WebView cookies to prevent auto-relogin
            Timber.d("forgetAccount: Clearing WebView CookieManager")
            withContext(Dispatchers.Main) {
                android.webkit.CookieManager.getInstance().apply {
                    removeAllCookies { removed ->
                        Timber.d("forgetAccount: CookieManager.removeAllCookies callback: removed=$removed")
                    }
                    flush()
                }
            }
            Timber.d("forgetAccount: Logout process complete")
        }
    }
}
