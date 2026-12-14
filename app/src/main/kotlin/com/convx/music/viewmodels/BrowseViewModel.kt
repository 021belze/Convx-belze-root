/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.convx.music.viewmodels

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.music.innertube.YouTube
import com.music.innertube.models.YTItem
import com.convx.music.utils.reportException
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class BrowseViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle
) : ViewModel() {
    private val browseId: String? = savedStateHandle.get<String>("browseId")

    val items = MutableStateFlow<List<YTItem>?>(null)
    val title = MutableStateFlow<String?>("")
    val error = MutableStateFlow(false)
    private var fetchJob: Job? = null

    init {
        refresh()
    }

    fun refresh() {
        fetchJob?.cancel()
        val id = browseId
        if (id.isNullOrBlank()) {
            error.value = true
            items.value = emptyList()
            return
        }
        fetchJob = viewModelScope.launch {
            error.value = false
            items.value = null
            YouTube.browse(id, null).onSuccess { result ->
                title.value = result.title
                val allItems = result.items.flatMap { it.items }.distinctBy { it.id }
                items.value = allItems
            }.onFailure {
                if (it is CancellationException) throw it
                reportException(it)
                error.value = true
                items.value = emptyList()
            }
        }
    }
}
