package com.bekti.sift.ui.browser

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bekti.sift.diag.Logger
import com.bekti.sift.smb.sourceError
import com.bekti.sift.source.Listing
import com.bekti.sift.source.Location
import com.bekti.sift.source.MediaSource
import com.bekti.sift.source.SortBy
import com.bekti.sift.source.SortOrder
import com.bekti.sift.source.SourceError
import com.bekti.sift.source.sorted
import com.bekti.sift.thumb.TakenDates
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update

sealed interface FolderState {
    data object Loading : FolderState

    /** [listing] in [order]. While dates taken are read before sorting by them, [dating] counts them. */
    data class Loaded(val listing: Listing, val order: SortOrder, val dating: Progress? = null) : FolderState

    data class Failed(val error: SourceError) : FolderState
}

data class Progress(val done: Int, val total: Int)

/**
 * One folder's contents, or with [subfolders] the photos and videos of all its subfolders too, read
 * from listings already made when [cached], in the [order] set at the moment. Listed again on [retry] or
 * when [onAccessChanged] reports a change. Sorting network photos by date taken first reads the dates
 * [dates] doesn't know yet.
 */
class FolderViewModel(
    source: MediaSource,
    location: Location,
    subfolders: Boolean,
    order: Flow<SortOrder>,
    cached: Boolean = false,
    access: MediaAccess = MediaAccess.All,
    private val dates: TakenDates? = null
) : ViewModel() {
    private data class Trigger(val access: MediaAccess, val attempt: Int = 0)

    // MediaStore doesn't announce access changes, so a change lists the folder again.
    private val trigger = MutableStateFlow(Trigger(access))

    @OptIn(ExperimentalCoroutinesApi::class)
    val state: StateFlow<FolderState> = trigger
        .flatMapLatest {
            (if (subfolders) source.walk(location, cached) else source.listing(location))
                .combine(order) { listing, order -> listing to order }
                .flatMapLatest { (listing, order) -> sorted(listing, order) }
                .catch<FolderState> { emit(FolderState.Failed(sourceError(it))) }
        }
        // Sorting a scan of many subfolders takes a moment, so it stays off the main thread.
        .flowOn(Dispatchers.Default)
        // Kept while the screen is on the back stack. Listing again on return from the viewer would restart a scan
        // of subfolders from its first partial result, and the grid would lose its place.
        .stateIn(viewModelScope, SharingStarted.Lazily, FolderState.Loading)

    fun onAccessChanged(access: MediaAccess) = trigger.update { it.copy(access = access) }

    fun retry() = trigger.update { it.copy(attempt = it.attempt + 1) }

    // [listing] in [order]. By date taken, unread network dates are read first, and the listing shows meanwhile in
    // the order it came in; it is sorted once, so nothing moves while the dates arrive.
    private fun sorted(listing: Listing, order: SortOrder): Flow<FolderState> = channelFlow {
        if (order.by != SortBy.Taken || dates == null) {
            send(FolderState.Loaded(listing.sorted(order), order))
            return@channelFlow
        }
        var (dated, missing) = dates.known(listing.media)
        // During a scan of subfolders, the dates are read once it is done.
        if (missing > 0 && listing.complete) {
            val reading = listing.copy(media = dated)
            send(FolderState.Loaded(reading, order, Progress(0, missing)))
            try {
                dates.read(listing.media) { done -> send(FolderState.Loaded(reading, order, Progress(done, missing))) }
            } catch (stopped: CancellationException) {
                throw stopped
            } catch (failure: Exception) {
                // Sorted with the dates read so far; the rest go by date modified.
                log.info("reading dates stopped: ${failure.javaClass.simpleName}")
            }
            dated = dates.known(listing.media).first
        }
        send(FolderState.Loaded(listing.copy(media = dated).sorted(order), order))
    }

    private companion object {
        val log = Logger("folder")
    }
}
