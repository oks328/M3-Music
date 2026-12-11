@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package io.github.oks328.m3music

import android.app.Application
import android.content.ComponentName
import android.os.Bundle
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import io.github.oks328.m3music.music.SearchController
import io.github.oks328.m3music.music.Track
import io.github.oks328.m3music.music.YouTubeMusicRepository
import io.github.oks328.m3music.playback.PlaybackService
import io.github.oks328.m3music.playback.PlaybackState
import io.github.oks328.m3music.playback.RepeatMode
import io.github.oks328.m3music.playback.AutoplayEnabled
import io.github.oks328.m3music.playback.AutoplayPreferences
import io.github.oks328.m3music.playback.QueueEntryId
import io.github.oks328.m3music.playback.InsertShuffledQueue
import io.github.oks328.m3music.playback.isDownloadQueue
import io.github.oks328.m3music.playback.queueItem
import io.github.oks328.m3music.playback.queueOrder
import io.github.oks328.m3music.downloads.OfflineDownloads
import io.github.oks328.m3music.downloads.DownloadedCollection
import io.github.oks328.m3music.downloads.DownloadStatus
import io.github.oks328.m3music.library.LocalLibrary
import io.github.oks328.m3music.music.LyricsRepository
import io.github.oks328.m3music.ui.saveCover
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class MusicViewModel(application: Application) : AndroidViewModel(application) {
    private val localLibrary = LocalLibrary.get(application)
    val library = localLibrary.state
    private val offlineDownloads = OfflineDownloads.get(application)
    val downloads = offlineDownloads.state
    private val catalog = io.github.oks328.m3music.account.YouTubeAccountClient()
    private val connectivity = application.getSystemService(ConnectivityManager::class.java)
    private fun isOnline(): Boolean = connectivity?.let { manager ->
        manager.getNetworkCapabilities(manager.activeNetwork)
            ?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    } == true

    private fun validatedNetwork(): Network? = connectivity?.let { manager ->
        manager.activeNetwork?.takeIf { network ->
            manager.getNetworkCapabilities(network)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
        }
    }

    val homeNetwork = callbackFlow {
        val manager = connectivity
        if (manager == null) {
            close()
            return@callbackFlow
        }
        val callback = object : ConnectivityManager.NetworkCallback() {
            private var active: Network? = null

            override fun onAvailable(network: Network) {
                active = network
            }

            override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
                if (network == active) {
                    trySend(network.takeIf { capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) })
                }
            }

            override fun onLost(network: Network) {
                if (network == active) {
                    active = null
                    trySend(null)
                }
            }
        }
        trySend(validatedNetwork())
        manager.registerDefaultNetworkCallback(callback)
        awaitClose { manager.unregisterNetworkCallback(callback) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), validatedNetwork())

    private val searchController = SearchController(viewModelScope, catalog::searchCollections,
        isOnline = ::isOnline, searchPlaylists = catalog::searchCommunityPlaylists,
        searchCatalog = YouTubeMusicRepository::search)
    val search = searchController.state
    suspend fun findTrackArtists(track: Track) = catalog.findTrackArtists(track)
    suspend fun findSongCollection(track: Track, kind: io.github.oks328.m3music.account.AccountItemKind) =
        catalog.findSongCollection(track, kind)
    private val playbackPreferences = application.getSharedPreferences(AutoplayPreferences, 0)
    private val mutablePlayback = MutableStateFlow(PlaybackState(
        autoplay = playbackPreferences.getBoolean(AutoplayEnabled, false)))
    val playback = combine(mutablePlayback, PlaybackService.autoplayPreview) { state, preview ->
        state.copy(autoplayTracks = preview.tracks, autoplayLoading = preview.loading)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, mutablePlayback.value)
    private var controller: MediaController? = null
    private var queueGeneration = 0
    private val controllerFuture = MediaController.Builder(application,
        SessionToken(application, ComponentName(application, PlaybackService::class.java)))
        .setListener(object : MediaController.Listener {
            override fun onDisconnected(controller: MediaController) {
                mutablePlayback.value = mutablePlayback.value.copy(
                    connected = false, playing = false, resolving = false, buffering = false,
                    error = "Playback disconnected. Close and reopen the app to reconnect.")
            }
        }).buildAsync()
    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) = updatePlayback()
    }

    private fun prepareDownloadExtras(application: Application) {
        viewModelScope.launch(Dispatchers.IO) {
            val lyrics = LyricsRepository(File(application.filesDir, "lyrics"), persistent = true)
            val lyricCache = File(application.cacheDir, "lyrics")
            var existing: Set<String>? = null
            val checkedLyrics = mutableSetOf<String>()
            val checkedCovers = mutableSetOf<String>()
            combine(downloads.map { state -> state.copy(
                items = state.items.filter { it.status == DownloadStatus.COMPLETED },
                waitingForNetwork = false, error = null,
            ) }.distinctUntilChanged(), homeNetwork) { state, network -> state to network }
                .collectLatest { (state, network) ->
                    if (state.loading) return@collectLatest
                    val tracks = state.items.map { it.track }
                    val previous = existing ?: tracks.map { it.id }.toSet().also { existing = it }
                    if (network == null || (state.wifiOnly && connectivity?.isActiveNetworkMetered != false)) {
                        checkedCovers.clear()
                        checkedLyrics.clear()
                        return@collectLatest
                    }
                    val covers = tracks.mapNotNull { it.artworkUrl } +
                        (state.albums + state.playlists).mapNotNull { it.artworkUrl }
                    for (url in covers.distinct()) {
                        if (url in checkedCovers) continue
                        try {
                            saveCover(application, url)
                            checkedCovers.add(url)
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: Exception) {
                            checkedCovers.add(url)
                        }
                    }
                    for (track in tracks) {
                        if (track.id in previous || track.id in checkedLyrics) continue
                        try {
                            lyrics.cached(track) ?: lyrics.restoreCached(track, lyricCache) ?: lyrics.fetch(track)
                            checkedLyrics.add(track.id)
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: Exception) {
                            checkedLyrics.add(track.id)
                        }
                    }
                }
        }
    }

    init {
        prepareDownloadExtras(application)
        controllerFuture.addListener({
            if (!controllerFuture.isCancelled) {
                try {
                    controller = controllerFuture.get().also { it.addListener(listener) }
                    updatePlayback()
                } catch (_: Exception) {
                    mutablePlayback.value = PlaybackState(error = "Couldn't start the player. Close and reopen the app to retry.")
                }
            }
        }, ContextCompat.getMainExecutor(application))
        viewModelScope.launch {
            while (true) {
                delay(500)
                updatePlayback()
            }
        }
    }

    private val searchPreferences = application.getSharedPreferences("search_history", 0)
    private val recentSearches = kotlinx.coroutines.flow.MutableStateFlow(
        runCatching {
            val saved = org.json.JSONArray(searchPreferences.getString("queries", "[]"))
            List(saved.length()) { saved.getString(it) }
        }.getOrDefault(emptyList())
    )
    val searchHistory: kotlinx.coroutines.flow.StateFlow<List<String>> = recentSearches

    fun clearSearchHistory() {
        recentSearches.value = emptyList()
        searchPreferences.edit().remove("queries").apply()
    }

    fun search(query: String) = searchController.search(query)

    fun rememberSearch(query: String) {
        val term = query.trim()
        if (term.isNotEmpty()) {
            val history = (listOf(term) + recentSearches.value.filterNot { it.equals(term, ignoreCase = true) }).take(20)
            recentSearches.value = history
            searchPreferences.edit().putString("queries", org.json.JSONArray(history).toString()).apply()
        }
    }

    fun play(track: Track) = playPlaylist(listOf(track))

    fun stopPlaying() {
        controller?.let { player ->
            player.stop()
            player.clearMediaItems()
        }
        mutablePlayback.value = PlaybackState(connected = controller != null, autoplay = mutablePlayback.value.autoplay)
    }

    fun togglePlayback() {
        val player = controller ?: return
        if (player.isPlaying || player.playWhenReady) player.pause() else {
            if (player.playbackState == Player.STATE_ENDED) player.seekTo(0)
            if (player.playbackState == Player.STATE_IDLE) player.prepare()
            player.play()
        }
        updatePlayback()
    }

    fun seek(positionMs: Long) {
        controller?.seekTo(positionMs.coerceAtLeast(0))
        updatePlayback()
    }

    fun retryPlayback() {
        if ((controller?.mediaItemCount ?: 0) > 1) {
            mutablePlayback.value = mutablePlayback.value.copy(error = null)
            controller?.prepare()
            controller?.play()
        } else mutablePlayback.value.track?.let(::play)
    }

    fun playPlaylist(tracks: List<Track>, startIndex: Int = 0) =
        startQueue(tracks, startIndex, downloadQueue = false)

    fun playDownloadedPlaylist(tracks: List<Track>, startIndex: Int) =
        startQueue(tracks, startIndex, downloadQueue = true)

    private fun startQueue(tracks: List<Track>, startIndex: Int, downloadQueue: Boolean) {
        if (tracks.isEmpty() || startIndex !in tracks.indices) return
        val player = controller ?: return
        queueGeneration++
        player.stop()
        val saved = savedTrackIds()
        val items = tracks.map { it.queueItem(it.id in saved, downloadQueue = downloadQueue) }
        mutablePlayback.value = PlaybackState(connected = true, track = tracks[startIndex], offline = tracks[startIndex].id in saved, autoplay = mutablePlayback.value.autoplay)
        player.setMediaItems(items, startIndex, 0)
        player.prepare()
        player.play()
        updatePlayback()
    }

    fun enqueue(track: Track) = enqueueTracks(listOf(track), playNext = false)

    fun enqueueTracks(tracks: List<Track>, playNext: Boolean) {
        val player = controller ?: return
        if (tracks.isEmpty() || !player.isCommandAvailable(Player.COMMAND_CHANGE_MEDIA_ITEMS)) return
        if (player.mediaItemCount == 0) player.pause()
        val saved = savedTrackIds()
        val index = if (playNext && player.mediaItemCount > 0) player.currentMediaItemIndex + 1
            else player.mediaItemCount
        val items = tracks.map { it.queueItem(it.id in saved) }
        if (player.shuffleModeEnabled && player.mediaItemCount > 0) {
            player.sendCustomCommand(InsertShuffledQueue, Bundle().apply {
                putBoolean("next", playNext)
                putParcelableArrayList("items", ArrayList(items.map { it.toBundleIncludeLocalConfiguration() }))
            })
        } else player.addMediaItems(index, items)
        updatePlayback()
    }

    fun queueTracksForPlaylist(): List<Track> {
        val player = controller ?: return emptyList()
        return player.currentTimeline.queueOrder(player.shuffleModeEnabled).map { index ->
            val item = player.getMediaItemAt(index)
            Track(item.mediaId, item.mediaMetadata.title?.toString().orEmpty(),
                item.mediaMetadata.artist?.toString().orEmpty(), item.mediaMetadata.artworkUri?.toString(), 0)
        }
    }

    fun removeQueueItem(index: Int): (() -> Unit)? {
        val player = controller ?: return null
        if (index !in 0 until player.mediaItemCount || index == player.currentMediaItemIndex ||
            !player.isCommandAvailable(Player.COMMAND_CHANGE_MEDIA_ITEMS)) return null
        val item = player.getMediaItemAt(index)
        val current = player.currentMediaItem
        val successor = if (index + 1 < player.mediaItemCount) player.getMediaItemAt(index + 1) else null
        val generation = queueGeneration
        player.removeMediaItem(index)
        updatePlayback()
        return undo@{
            if (controller !== player || !player.isConnected || queueGeneration != generation ||
                !player.isCommandAvailable(Player.COMMAND_CHANGE_MEDIA_ITEMS)) return@undo
            val remaining = (0 until player.mediaItemCount).map(player::getMediaItemAt)
            if (item in remaining || (current !in remaining && (successor == null || successor !in remaining))) return@undo
            val restoreIndex = remaining.indexOf(successor).takeIf { it >= 0 }
                ?: index.coerceAtMost(remaining.size)
            player.addMediaItem(restoreIndex, item)
            updatePlayback()
        }
    }

    fun moveQueueItem(from: Int, to: Int) {
        val player = controller ?: return
        if (from == to || from !in 0 until player.mediaItemCount || to !in 0 until player.mediaItemCount ||
            !player.isCommandAvailable(Player.COMMAND_CHANGE_MEDIA_ITEMS)) return
        player.moveMediaItem(from, to)
        updatePlayback()
    }

    private fun savedTrackIds() = downloads.value.items
        .filter { it.status == DownloadStatus.COMPLETED }.map { it.track.id }.toSet()

    suspend fun loadSongRadio(seed: Track): List<Track> {
        val recommendations = catalog.songRadio(seed.id).filterNot { it.id == seed.id }
        return if (recommendations.isEmpty()) emptyList() else listOf(seed) + recommendations
    }

    fun toggleAutoplay() {
        val enabled = !mutablePlayback.value.autoplay
        playbackPreferences.edit().putBoolean(AutoplayEnabled, enabled).apply()
        mutablePlayback.value = mutablePlayback.value.copy(autoplay = enabled)
    }

    fun previous() { controller?.seekToPreviousMediaItem(); updatePlayback() }
    fun next() { controller?.seekToNextMediaItem(); updatePlayback() }
    fun toggleShuffle() {
        val player = controller ?: return
        if (player.isCommandAvailable(Player.COMMAND_SET_SHUFFLE_MODE)) {
            player.shuffleModeEnabled = !player.shuffleModeEnabled
        }
    }

    fun cycleRepeat() {
        val player = controller ?: return
        if (player.isCommandAvailable(Player.COMMAND_SET_REPEAT_MODE)) {
            player.repeatMode = when (player.repeatMode) {
                Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                else -> Player.REPEAT_MODE_OFF
            }
        }
    }

    fun playQueueItem(index: Int) {
        val player = controller ?: return
        if (index !in 0 until player.mediaItemCount) return
        player.seekTo(index, 0); player.prepare(); player.play(); updatePlayback()
    }
    fun setFavorite(track: Track, favorite: Boolean) { localLibrary.setFavorite(track, favorite) }
    fun createPlaylist(name: String, track: Track?) { localLibrary.createPlaylist(name, track) }
    fun renamePlaylist(id: String, name: String) { localLibrary.renamePlaylist(id, name) }
    fun deletePlaylist(id: String) { localLibrary.deletePlaylist(id) }
    fun addToPlaylist(id: String, track: Track) { localLibrary.addToPlaylist(id, track) }
    fun removeFromPlaylist(id: String, trackId: String) { localLibrary.removeFromPlaylist(id, trackId) }
    fun movePlaylistSong(id: String, trackId: String, direction: Int) { localLibrary.moveTrack(id, trackId, direction) }
    fun clearHistory() { localLibrary.clearHistory() }
    fun dismissLibraryError() = localLibrary.dismissError()

    fun downloadAlbum(album: DownloadedCollection, tracks: List<Track>) = offlineDownloads.downloadAlbum(album, tracks)

    fun downloadPlaylist(playlist: DownloadedCollection, tracks: List<Track>) = offlineDownloads.downloadPlaylist(playlist, tracks)
    fun download(track: Track) = offlineDownloads.download(track)
    fun setWifiOnly(enabled: Boolean) = offlineDownloads.setWifiOnly(enabled)
    fun removeDownload(id: String) {
        if (mutablePlayback.value.offline && mutablePlayback.value.track?.id == id) {
            controller?.stop()
            controller?.clearMediaItems()
            mutablePlayback.value = PlaybackState(connected = controller?.isConnected == true, autoplay = mutablePlayback.value.autoplay)
        }
        offlineDownloads.remove(id)
    }

    private var queueTimeline: androidx.media3.common.Timeline? = null
    private var cachedDownloadQueue = false
    private var cachedQueue: List<Track> = emptyList()
    private var cachedQueueEntryIds: List<String> = emptyList()

    private fun updatePlayback() {
        val player = controller ?: return
        if (!player.isConnected) return
        val previous = mutablePlayback.value
        val item = player.currentMediaItem
        val track = item?.let {
            Track(it.mediaId, it.mediaMetadata.title?.toString().orEmpty(),
                it.mediaMetadata.artist?.toString().orEmpty(),
                it.mediaMetadata.artworkUri?.toString(), player.duration.coerceAtLeast(0) / 1000)
        } ?: previous.track
        val timeline = player.currentTimeline
        if (queueTimeline !== timeline) {
            val mediaItems = List(player.mediaItemCount, player::getMediaItemAt)
            cachedDownloadQueue = mediaItems.isDownloadQueue()
            cachedQueueEntryIds = mediaItems.mapIndexed { index, queued ->
                queued.mediaMetadata.extras?.getString(QueueEntryId) ?: "external:${queued.mediaId}:$index"
            }
            cachedQueue = mediaItems.map { queued ->
                Track(queued.mediaId, queued.mediaMetadata.title?.toString().orEmpty(),
                    queued.mediaMetadata.artist?.toString().orEmpty(), queued.mediaMetadata.artworkUri?.toString(), 0)
            }
            queueTimeline = timeline
        }
        mutablePlayback.value = previous.copy(
            connected = true,
            track = track,
            playing = player.isPlaying,
            buffering = player.playbackState == Player.STATE_BUFFERING,
            positionMs = player.currentPosition.coerceAtLeast(0),
            durationMs = player.duration.coerceAtLeast(0),
            offline = item?.localConfiguration?.uri?.scheme == "offline" ||
                (item?.mediaId == previous.track?.id && previous.offline),
            canPrevious = player.hasPreviousMediaItem(),
            canNext = player.hasNextMediaItem(),
            queueIndex = player.currentMediaItemIndex.coerceAtLeast(0),
            queueSize = player.mediaItemCount,
            shuffle = player.shuffleModeEnabled,
            repeat = when (player.repeatMode) {
                Player.REPEAT_MODE_ONE -> RepeatMode.ONE
                Player.REPEAT_MODE_ALL -> RepeatMode.ALL
                else -> RepeatMode.OFF
            },
            queue = cachedQueue,
            downloadQueue = cachedDownloadQueue,
            queueEntryIds = cachedQueueEntryIds,
            error = if (player.playerError != null && previous.offline)
                "Couldn't read this download. Remove it and download the song again."
            else if (player.playerError != null) "Playback stopped. Check your connection, then try again."
            else if (item?.mediaId != previous.track?.id) null else previous.error,
        )
    }

    override fun onCleared() {
        controller?.removeListener(listener)
        MediaController.releaseFuture(controllerFuture)
        super.onCleared()
    }
}
