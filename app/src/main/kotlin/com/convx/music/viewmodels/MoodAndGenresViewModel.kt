/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.convx.music.viewmodels

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.music.innertube.YouTube
import com.music.innertube.pages.MoodAndGenres
import com.convx.music.utils.reportException
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class MoodAndGenresViewModel
@Inject
constructor() : ViewModel() {
    val moodAndGenres = MutableStateFlow<List<MoodAndGenres>?>(null)
    val error = MutableStateFlow(false)
    private var fetchJob: Job? = null

    init {
        refresh()
    }

    /** Re-fetches the mood/genre list. Bound to the pull-to-refresh gesture & retry button. */
    fun refresh() {
        fetchJob?.cancel()
        fetchJob = viewModelScope.launch {
            error.value = false
            if (moodAndGenres.value.isNullOrEmpty()) {
                moodAndGenres.value = null
            }
            YouTube
                .moodAndGenres()
                .onSuccess {
                    moodAndGenres.value = it
                }.onFailure {
                    if (it is CancellationException) throw it
                    reportException(it)
                    error.value = true
                    if (moodAndGenres.value == null) moodAndGenres.value = emptyList()
                }
        }
    }
}
