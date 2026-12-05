/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.convx.music.utils

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.platform.LocalContext
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.preferencesDataStore
import com.convx.music.extensions.toEnum
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlin.properties.ReadOnlyProperty

val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

/**
 * Last known full [Preferences] snapshot, kept current by a single process-wide collector.
 *
 * Serves both synchronous [get] lookups and reactive [rememberPreference] /
 * [rememberEnumPreference] sites (via [preferenceSnapshotState] + [derivedStateOf]),
 * reducing ~100 concurrent DataStore Flow collectors across MainActivity/Player/Lyrics
 * down to ONE collector for the entire app.
 */
private val preferenceSnapshot = AtomicReference<Preferences?>(null)
private val preferenceSnapshotState = mutableStateOf<Preferences?>(null)
private val snapshotPublishLock = Any()

private val preferenceMirrorStarted = AtomicBoolean(false)

private fun publishPreferenceSnapshot(prefs: Preferences) {
    synchronized(snapshotPublishLock) {
        preferenceSnapshot.set(prefs)
        Snapshot.withMutableSnapshot {
            preferenceSnapshotState.value = prefs
        }
    }
}

private fun DataStore<Preferences>.startPreferenceMirror() {
    if (!preferenceMirrorStarted.compareAndSet(false, true)) return
    CoroutineScope(Dispatchers.IO + SupervisorJob()).launch {
        try {
            data.collect { publishPreferenceSnapshot(it) }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Throwable) {
            // Allow subsequent reads to restart the mirror if collection fails.
        } finally {
            preferenceMirrorStarted.set(false)
        }
    }
}

/** Starts the process-wide DataStore mirror on IO so early reads avoid blocking Main. */
fun DataStore<Preferences>.warmPreferenceMirror() = startPreferenceMirror()

private fun DataStore<Preferences>.snapshot(): Preferences {
    startPreferenceMirror()
    preferenceSnapshot.get()?.let { return it }
    val loaded = runBlocking(Dispatchers.IO) { data.first() }
    synchronized(snapshotPublishLock) {
        if (preferenceSnapshot.compareAndSet(null, loaded)) {
            Snapshot.withMutableSnapshot {
                if (preferenceSnapshotState.value == null) {
                    preferenceSnapshotState.value = loaded
                }
            }
        }
    }
    return preferenceSnapshot.get() ?: loaded
}

@PublishedApi
internal fun DataStore<Preferences>.ensureSnapshotState(): State<Preferences?> {
    startPreferenceMirror()
    return preferenceSnapshotState
}

@PublishedApi
internal fun updatePreferenceSnapshot(prefs: Preferences) {
    publishPreferenceSnapshot(prefs)
}

operator fun <T> DataStore<Preferences>.get(key: Preferences.Key<T>): T? =
    snapshot()[key]

fun <T> DataStore<Preferences>.get(
    key: Preferences.Key<T>,
    defaultValue: T,
): T = snapshot()[key] ?: defaultValue

fun <T> preference(
    context: Context,
    key: Preferences.Key<T>,
    defaultValue: T,
) = ReadOnlyProperty<Any?, T> { _, _ -> context.dataStore[key] ?: defaultValue }

inline fun <reified T : Enum<T>> enumPreference(
    context: Context,
    key: Preferences.Key<String>,
    defaultValue: T,
) = ReadOnlyProperty<Any?, T> { _, _ -> context.dataStore[key].toEnum(defaultValue) }

@Composable
fun <T> rememberPreference(
    key: Preferences.Key<T>,
    defaultValue: T,
): MutableState<T> {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    val prefsState = remember(context) { context.dataStore.ensureSnapshotState() }
    val state = remember(key, defaultValue, prefsState) {
        derivedStateOf { prefsState.value?.get(key) ?: defaultValue }
    }

    return remember(key, state) {
        object : MutableState<T> {
            override var value: T
                get() = state.value
                set(value) {
                    coroutineScope.launch {
                        context.dataStore.edit {
                            it[key] = value
                        }
                    }
                }

            override fun component1() = value

            override fun component2(): (T) -> Unit = { value = it }
        }
    }
}

@Composable
inline fun <reified T : Enum<T>> rememberEnumPreference(
    key: Preferences.Key<String>,
    defaultValue: T,
): MutableState<T> {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    val prefsState = remember(context) { context.dataStore.ensureSnapshotState() }
    val state = remember(key, defaultValue, prefsState) {
        derivedStateOf { prefsState.value?.get(key).toEnum(defaultValue = defaultValue) }
    }

    return remember(key, state) {
        object : MutableState<T> {
            override var value: T
                get() = state.value
                set(value) {
                    coroutineScope.launch {
                        context.dataStore.edit {
                            it[key] = value.name
                        }
                    }
                }

            override fun component1() = value

            override fun component2(): (T) -> Unit = { value = it }
        }
    }
}
