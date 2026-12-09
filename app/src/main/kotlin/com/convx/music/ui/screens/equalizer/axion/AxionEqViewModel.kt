package com.convx.music.ui.screens.equalizer.axion

import android.content.Context
import android.content.SharedPreferences
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.convx.music.eq.EqualizerService
import com.convx.music.eq.data.EQProfileRepository
import com.convx.music.eq.data.FilterType
import com.convx.music.eq.data.ParametricEQBand
import com.convx.music.eq.data.SavedEQProfile
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import javax.inject.Inject

internal const val VIVI_EQ_PREFS_NAME = "vivi_eq_prefs"
internal const val VIVI_EQ_KEY_ENABLED = "enabled"

internal fun shouldAutoApplyAxionEq(enabledPref: Boolean, activeProfileId: String?): Boolean =
    enabledPref && (activeProfileId == null || activeProfileId == "vivi_tuning")

@HiltViewModel
class AxionEqViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val equalizerService: EqualizerService,
    private val eqProfileRepository: EQProfileRepository
) : ViewModel() {

    private val prefs = context.getSharedPreferences(VIVI_EQ_PREFS_NAME, Context.MODE_PRIVATE)

    private val _enabled = MutableStateFlow(prefs.getBoolean(VIVI_EQ_KEY_ENABLED, false))
    val enabled = _enabled.asStateFlow()

    private val prefsListener = SharedPreferences.OnSharedPreferenceChangeListener { sharedPrefs, key ->
        if (key == VIVI_EQ_KEY_ENABLED) {
            _enabled.value = sharedPrefs.getBoolean(VIVI_EQ_KEY_ENABLED, false)
        }
    }

    private val bandFrequencies = doubleArrayOf(31.0, 62.0, 125.0, 250.0, 500.0, 1000.0, 2000.0, 4000.0, 8000.0, 16000.0)
    
    private val _bandGains = MutableStateFlow(
        FloatArray(10) { prefs.getFloat("band_$it", 0f) }
    )
    val bandGains = _bandGains.asStateFlow()

    private val _mode = MutableStateFlow(prefs.getInt("mode", 0)) // 0: Simple, 1: Advanced
    val mode = _mode.asStateFlow()

    private val _isDirty = MutableStateFlow(false)
    val isDirty = _isDirty.asStateFlow()

    private var debounceJob: Job? = null
    private val persistScope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))
    private val persistMutex = Mutex()
    private val persistEpoch = java.util.concurrent.atomic.AtomicLong(0L)

    @Volatile
    private var lastPendingProfile: SavedEQProfile? = null

    @Volatile
    private var hasPendingDebounce: Boolean = false

    val customProfiles = eqProfileRepository.profiles.map { profiles ->
        profiles.filter { it.isCustom && it.id != "vivi_tuning" }
    }.stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    init {
        prefs.registerOnSharedPreferenceChangeListener(prefsListener)
        val activeProfile = eqProfileRepository.activeProfile.value
        if (shouldAutoApplyAxionEq(_enabled.value, activeProfile?.id)) {
            applyToService()
        }
    }

    fun setEnabled(enabled: Boolean) {
        _enabled.value = enabled
        prefs.edit().putBoolean("enabled", enabled).apply()
        if (enabled) {
            applyToService(debouncePersist = false)
        } else {
            val epoch = persistEpoch.incrementAndGet()
            hasPendingDebounce = false
            debounceJob?.cancel()
            debounceJob = null
            lastPendingProfile = null
            persistScope.launch {
                persistMutex.withLock {
                    if (persistEpoch.get() == epoch && !_enabled.value) {
                        runCatching { eqProfileRepository.setActiveProfile(null) }
                    }
                }
            }
            equalizerService.disable()
        }
    }

    fun setMode(mode: Int) {
        _mode.value = mode
        prefs.edit().putInt("mode", mode).apply()
        _isDirty.value = false // Reset dirty when switching modes
    }

    fun setBandGain(index: Int, gain: Float) {
        if (index !in 0 until bandFrequencies.size) return
        val safeGain = if (gain.isFinite()) gain else 0f
        val newGains = _bandGains.value.copyOf(bandFrequencies.size)
        newGains[index] = safeGain
        _bandGains.value = newGains
        prefs.edit().putFloat("band_$index", safeGain).apply()
        _isDirty.value = true
        if (_enabled.value) {
            applyToService()
        }
    }

    fun setBandsGains(gains: FloatArray, fromUser: Boolean = false) {
        val normalized = FloatArray(bandFrequencies.size) { index ->
            gains.getOrNull(index)?.takeIf { it.isFinite() } ?: 0f
        }
        _bandGains.value = normalized
        val editor = prefs.edit()
        normalized.forEachIndexed { index, f -> editor.putFloat("band_$index", f) }
        editor.apply()
        _isDirty.value = fromUser // Only dirty if coming from manual tuner moves
        if (_enabled.value) {
            applyToService()
        }
    }

    fun reset() {
        val flat = FloatArray(bandFrequencies.size) { 0f }
        setBandsGains(flat)
    }

    fun saveCustomProfile(name: String) {
        val snapshotGains = _bandGains.value
        val bands = (0 until minOf(snapshotGains.size, bandFrequencies.size)).map { index ->
            ParametricEQBand(
                frequency = bandFrequencies[index],
                gain = snapshotGains[index].toDouble() / 50.0,
                q = 1.41,
                filterType = FilterType.PK,
                enabled = true
            )
        }

        val maxBoost = bands.maxOfOrNull { it.gain } ?: 0.0
        val autoPreamp = if (maxBoost > 0.0) -maxBoost.coerceAtMost(12.0) else 0.0
        val id = "custom_${System.currentTimeMillis()}"
        val profile = SavedEQProfile(
            id = id,
            name = name,
            deviceModel = "Convx Equalizer",
            bands = bands,
            preamp = autoPreamp,
            isCustom = true,
            isActive = true
        )

        val epoch = persistEpoch.incrementAndGet()
        hasPendingDebounce = false
        debounceJob?.cancel()
        debounceJob = null
        lastPendingProfile = null
        _isDirty.value = false
        persistScope.launch {
            persistMutex.withLock {
                runCatching {
                    eqProfileRepository.saveProfile(profile)
                    if (persistEpoch.get() == epoch) {
                        eqProfileRepository.setActiveProfile(profile.id)
                    }
                }
            }
        }
    }

    fun deleteProfiles(ids: List<String>) {
        val activeId = eqProfileRepository.activeProfile.value?.id
        if (activeId != null && activeId in ids) {
            persistEpoch.incrementAndGet()
            hasPendingDebounce = false
            debounceJob?.cancel()
            debounceJob = null
            lastPendingProfile = null
            _enabled.value = false
            prefs.edit().putBoolean("enabled", false).apply()
            equalizerService.disable()
        }
        persistScope.launch {
            persistMutex.withLock {
                ids.forEach { id ->
                    runCatching { eqProfileRepository.deleteProfile(id) }
                }
            }
        }
    }

    private fun enqueuePersistTuning(profile: SavedEQProfile, epoch: Long) {
        persistScope.launch {
            persistMutex.withLock {
                if (persistEpoch.get() == epoch && _enabled.value) {
                    runCatching {
                        eqProfileRepository.saveProfile(profile)
                        eqProfileRepository.setActiveProfile(profile.id)
                        if (persistEpoch.get() == epoch) {
                            lastPendingProfile = null
                        }
                    }
                }
            }
        }
    }

    private fun applyToService(debouncePersist: Boolean = true) {
        val gains = _bandGains.value
        val bands = (0 until minOf(gains.size, bandFrequencies.size)).map { index ->
            ParametricEQBand(
                frequency = bandFrequencies[index],
                gain = gains[index].toDouble() / 50.0, // 600 / 50 = 12dB
                q = 1.41,
                filterType = FilterType.PK,
                enabled = true
            )
        }
        val maxBoost = bands.maxOfOrNull { it.gain } ?: 0.0
        val autoPreamp = if (maxBoost > 0.0) -maxBoost.coerceAtMost(12.0) else 0.0

        val profile = SavedEQProfile(
            id = "vivi_tuning",
            name = "Convx Tuning",
            deviceModel = "Convx Equalizer",
            bands = bands,
            preamp = autoPreamp,
            isCustom = false,
            isActive = true
        )

        // Apply immediately in memory for smooth real-time slider dragging,
        // and debounce disk persistence to prevent duplicate filter resets & I/O spam.
        equalizerService.applyProfile(profile)

        val epoch = persistEpoch.incrementAndGet()
        lastPendingProfile = profile
        hasPendingDebounce = false
        debounceJob?.cancel()
        debounceJob = null
        if (debouncePersist) {
            hasPendingDebounce = true
            debounceJob = viewModelScope.launch {
                delay(250L)
                hasPendingDebounce = false
                enqueuePersistTuning(profile, epoch)
            }
        } else {
            enqueuePersistTuning(profile, epoch)
        }
    }

    override fun onCleared() {
        prefs.unregisterOnSharedPreferenceChangeListener(prefsListener)
        super.onCleared()
        val pending = lastPendingProfile
        val epoch = persistEpoch.get()
        // ViewModelImpl.clear() cancels viewModelScope BEFORE onCleared() runs, so rely on
        // hasPendingDebounce instead of debounceJob?.isActive to detect an unflushed 250ms debounce.
        val shouldFlushDebounce = hasPendingDebounce && pending != null && _enabled.value
        hasPendingDebounce = false
        debounceJob?.cancel()
        debounceJob = null
        if (shouldFlushDebounce && pending != null) {
            enqueuePersistTuning(pending, epoch)
        }
        val inFlight = persistScope.coroutineContext[Job]?.children?.toList().orEmpty()
        persistScope.launch {
            try {
                withContext(NonCancellable) {
                    inFlight.forEach { child -> runCatching { child.join() } }
                }
            } finally {
                persistScope.cancel()
            }
        }
    }
}
