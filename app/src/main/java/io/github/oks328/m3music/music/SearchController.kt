package io.github.oks328.m3music.music

import io.github.oks328.m3music.account.AccountItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

data class Track(
    val id: String,
    val title: String,
    val artist: String,
    val artworkUrl: String?,
    val durationSeconds: Long,
)

data class SearchState(
    val query: String = "",
    val tracks: List<Track> = emptyList(),
    val loading: Boolean = false,
    val hasSearched: Boolean = false,
    val error: String? = null,
    val collections: List<AccountItem> = emptyList(),
    val partialError: String? = null,
    val offline: Boolean = false,
)

class SearchController(
    private val scope: CoroutineScope,
    private val searchCollections: suspend (String) -> List<AccountItem> = { emptyList() },
    private val isOnline: () -> Boolean = { true },
    private val searchPlaylists: suspend (String) -> List<AccountItem> = { emptyList() },
    private val searchCatalog: suspend (String) -> List<Track>,
) {
    private val mutableState = MutableStateFlow(SearchState())
    val state = mutableState.asStateFlow()
    private var searchJob: Job? = null

    private suspend fun <T> searchPart(load: suspend () -> T): Result<T> = try {
        Result.success(load())
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Exception) {
        Result.failure(failure)
    }

    fun search(query: String) {
        searchJob?.cancel()
        val normalized = query.trim()
        if (normalized.isEmpty()) {
            mutableState.value = SearchState()
            return
        }
        if (!isOnline()) {
            mutableState.value = SearchState(query = normalized, hasSearched = true, offline = true)
            return
        }
        mutableState.value = SearchState(query = normalized, loading = true)
        searchJob = scope.launch {
            try {
                val songRequest = async { searchPart { searchCatalog(normalized) } }
                val collectionRequest = async { searchPart { searchCollections(normalized) } }
                val playlistRequest = async { searchPart { searchPlaylists(normalized) } }
                val songs = songRequest.await()
                val collections = collectionRequest.await()
                val playlists = playlistRequest.await()
                ensureActive()
                val entries = collections.getOrDefault(emptyList()) + playlists.getOrDefault(emptyList())
                if (songs.isFailure && entries.isEmpty()) throw requireNotNull(songs.exceptionOrNull())
                val unavailable = buildList {
                    if (songs.isFailure) add("songs")
                    if (collections.isFailure) add("albums and artists")
                    if (playlists.isFailure) add("community playlists")
                }
                val partialError = unavailable.takeIf { it.isNotEmpty() }
                    ?.joinToString(", ", prefix = "Couldn't load ", postfix = ".")
                mutableState.value = SearchState(normalized, songs.getOrDefault(emptyList()), hasSearched = true,
                    collections = entries, partialError = partialError)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                ensureActive()
                val offline = !isOnline()
                mutableState.value = SearchState(
                    query = normalized,
                    offline = offline,
                    hasSearched = true,
                    error = if (offline) null else if (failure is java.io.IOException)
                        "Couldn't reach YouTube Music. Check your connection and try again."
                    else "YouTube Music couldn't complete this search. Please try again later.",
                )
            }
        }
    }
}
