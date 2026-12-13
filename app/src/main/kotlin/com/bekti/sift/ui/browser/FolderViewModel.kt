package com.bekti.sift.ui.browser

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bekti.sift.smb.sourceError
import com.bekti.sift.source.Listing
import com.bekti.sift.source.Location
import com.bekti.sift.source.MediaSource
import com.bekti.sift.source.SortOrder
import com.bekti.sift.source.SourceError
import com.bekti.sift.source.sorted
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update

sealed interface FolderState {
    data object Loading : FolderState

    /** [listing] in [order]. */
    data class Loaded(val listing: Listing, val order: SortOrder) : FolderState

    data class Failed(val error: SourceError) : FolderState
}

/**
 * One folder's contents, or with [subfolders] the photos and videos of all its subfolders too, read
 * from listings already made when [cached], in the [order] set at the moment. Listed again on [retry] or
 * when [onAccessChanged] reports a change.
 */
class FolderViewModel(
    source: MediaSource,
    location: Location,
    subfolders: Boolean,
    order: Flow<SortOrder>,
    cached: Boolean = false,
    access: MediaAccess = MediaAccess.All
) : ViewModel() {
    private data class Trigger(val access: MediaAccess, val attempt: Int = 0)

    // MediaStore doesn't announce access changes, so a change lists the folder again.
    private val trigger = MutableStateFlow(Trigger(access))

    @OptIn(ExperimentalCoroutinesApi::class)
    val state: StateFlow<FolderState> = trigger
        .flatMapLatest {
            (if (subfolders) source.walk(location, cached) else source.listing(location))
                .combine(order) { listing, order -> FolderState.Loaded(listing.sorted(order), order) }
                .catch<FolderState> { emit(FolderState.Failed(sourceError(it))) }
        }
        // Sorting a scan of many subfolders takes a moment, so it stays off the main thread.
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), FolderState.Loading)

    fun onAccessChanged(access: MediaAccess) = trigger.update { it.copy(access = access) }

    fun retry() = trigger.update { it.copy(attempt = it.attempt + 1) }
}
