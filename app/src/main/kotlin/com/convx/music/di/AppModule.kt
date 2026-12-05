/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.convx.music.di

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.media3.database.DatabaseProvider
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.NoOpCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.room.Room
import com.convx.music.constants.MaxSongCacheSizeKey
import com.convx.music.db.InternalDatabase
import com.convx.music.db.MusicDatabase
import com.convx.music.listentogether.ListenTogetherClient
import com.convx.music.listentogether.ListenTogetherManager
import com.convx.music.utils.NetworkConnectivityObserver
import com.convx.music.utils.dataStore
import com.convx.music.utils.get
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    @Provides
    @Singleton
    @ApplicationScope
    fun provideApplicationScope(): CoroutineScope {
        return CoroutineScope(SupervisorJob() + Dispatchers.Default)
    }

    @Singleton
    @Provides
    fun provideDao(
        database: InternalDatabase,
    ) = database.dao

    // Both of these come from InternalDatabase.newInstance, which is the ONLY
    // place the builder is configured. This provider used to run its own bare
    // Room.databaseBuilder(...).build() on the same DB_NAME — no addMigrations,
    // no destructive fallback. Whichever builder opened song.db first won, so on
    // a schema upgrade the app crashed with "A migration from 35 to 36 was
    // required but not found" whenever this one got there first, and migrated
    // fine when the configured one did. That race is why it looked intermittent.
    @Singleton
    @Provides
    fun provideDatabase(
        @ApplicationContext context: Context,
    ): MusicDatabase = InternalDatabase.newInstance(context)

    @Singleton
    @Provides
    fun provideInternalDatabase(
        database: MusicDatabase,
    ): InternalDatabase = database.delegate

    @Singleton
    @Provides
    fun provideDatabaseProvider(
        @ApplicationContext context: Context,
    ): DatabaseProvider = object : StandaloneDatabaseProvider(context) {
        override fun onConfigure(db: SQLiteDatabase) {
            super.onConfigure(db)
            runCatching { db.enableWriteAheadLogging() }
        }
    }

    @Singleton
    @Provides
    fun providePlayerCacheEvictor(): com.convx.music.playback.DynamicLruCacheEvictor {
        // Start unlimited (-1L) so cold-start SimpleCache initialization never trims >1 GiB user caches
        // before MusicService asynchronously applies the persisted MaxSongCacheSizeKey preference.
        return com.convx.music.playback.DynamicLruCacheEvictor(-1L)
    }

    @Singleton
    @Provides
    @PlayerCache
    fun providePlayerCache(
        @ApplicationContext context: Context,
        databaseProvider: DatabaseProvider,
        playerCacheEvictor: com.convx.music.playback.DynamicLruCacheEvictor,
    ): SimpleCache {
        return SimpleCache(
            context.filesDir.resolve("exoplayer"),
            playerCacheEvictor,
            databaseProvider,
        )
    }

    @Singleton
    @Provides
    @DownloadCache
    fun provideDownloadCache(
        @ApplicationContext context: Context,
        databaseProvider: DatabaseProvider,
    ): SimpleCache {
        return SimpleCache(
            context.filesDir.resolve("download"),
            NoOpCacheEvictor(),
            databaseProvider
        )
    }

    @Singleton
    @Provides
    fun provideListenTogetherClient(
        @ApplicationContext context: Context,
        connectivityObserver: NetworkConnectivityObserver,
    ): ListenTogetherClient = ListenTogetherClient(context, connectivityObserver)

    @Singleton
    @Provides
    fun provideListenTogetherManager(
        @ApplicationContext context: Context,
        client: ListenTogetherClient,
    ): ListenTogetherManager = ListenTogetherManager(client, context)
}
