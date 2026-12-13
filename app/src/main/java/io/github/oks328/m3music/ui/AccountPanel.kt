@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package io.github.oks328.m3music.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.res.painterResource
import io.github.oks328.m3music.R
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.oks328.m3music.account.*
import io.github.oks328.m3music.music.Track
import kotlinx.coroutines.CancellationException

data class AccountActions(
    val signIn: () -> Unit = {},
    val disconnect: () -> Unit = {},
    val category: (AccountCategory) -> Unit = {},
    val open: (AccountItem) -> Unit = {},
    val back: () -> Unit = {},
    val refresh: () -> Unit = {},
    val more: () -> Unit = {},
    val perform: (AccountAction) -> Unit = {},
    val suggestions: suspend (String, String?) -> List<Track> = { _, _ -> emptyList() },
    val searchSongs: suspend (String) -> List<Track> = { emptyList() },
    val editablePlaylists: suspend (String?) -> AccountPage = { AccountPage() },
    val savePlaylistTrack: suspend (AccountItem, Track) -> Boolean = { _, _ -> false },
)

@Composable
internal fun AccountPanel(
    state: AccountState,
    actions: AccountActions,
    onBack: () -> Unit,
    playbackConnected: Boolean,
    onPlaySongs: (List<Track>, Int) -> Unit,
    songOptions: @Composable (Track, () -> Unit, @Composable (() -> Unit) -> Unit) -> Unit,
    collectionDownload: @Composable (AccountItem, AccountPage) -> Unit,
    queueCollection: (AccountItem, AccountPage, Boolean) -> Unit = { _, _, _ -> },
    candidates: List<Track>,
    playingTrackId: String? = null,
    modifier: Modifier = Modifier,
    bottomClearance: androidx.compose.ui.unit.Dp = 0.dp,
) {
    var deleting by remember { mutableStateOf<AccountItem?>(null) }
    var removing by remember { mutableStateOf<AccountItem?>(null) }
    var naming by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    val collection = state.collection
    val page = if (collection == null) state.page else state.detail
    val editable = collection?.kind == AccountItemKind.PLAYLIST && (collection.editable || page.editable)
    var adding by rememberSaveable(collection?.id) { mutableStateOf(false) }
    val currentIds = remember(page.items) { page.items.mapNotNull { it.track?.id }.toSet() }
    val addSong: (Track) -> Unit = { track ->
        if (collection != null && editable && !state.mutating && track.id !in currentIds) {
            actions.perform(AccountAction.AddSong(collection.id, track.id))
        }
    }
    var suggestions by remember(collection?.id, state.expired) { mutableStateOf<List<Track>?>(null) }
    val token = page.suggestionsToken
    LaunchedEffect(collection?.id, token, editable, state.loading, state.expired) {
        if (collection != null && editable && !state.loading && !state.expired) {
            suggestions = try {
                actions.suggestions(collection.id, token)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                emptyList()
            }
        }
    }
    val browseScroll = key(state.category) { rememberLazyListState() }
    val detailScroll = key(collection?.id) { rememberLazyListState() }
    val listState = if (collection == null) browseScroll else detailScroll
    BackHandler(collection != null, onBack = onBack)
    LaunchedEffect(state.profile, state.expired) {
        if (state.profile != null && !state.expired) actions.refresh()
    }
    if (adding && collection != null && editable && !state.expired) {
        PlaylistSongPicker(collection.title, actions.searchSongs, currentIds, state.mutating || state.loading,
            state.error, onAdd = addSong, onBack = { adding = false }, bottomClearance = bottomClearance, modifier = modifier)
        return
    }
    val artwork = collection?.takeIf {
        !state.expired && it.kind in listOf(AccountItemKind.ALBUM, AccountItemKind.PLAYLIST, AccountItemKind.ARTIST)
    }?.let { page.artworkUrl ?: it.artworkUrl }
    CollectionArtworkLayout(artwork, modifier.fillMaxWidth().collectionMotion(collection?.id), listState) { listModifier ->
        LazyColumn(listModifier, state = listState, verticalArrangement = Arrangement.spacedBy(4.dp),
            contentPadding = PaddingValues(bottom = 16.dp + bottomClearance)) {
            when {
                state.initializing -> item { LinearWavyProgressIndicator(Modifier.fillMaxWidth()) }
                state.profile == null -> item {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Surface(shape = RoundedCornerShape(32.dp), color = MaterialTheme.colorScheme.secondaryContainer) {
                            Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                                Text("All your music.\nRight at home.", style = MaterialTheme.typography.headlineLarge)
                                Text("Bring your YouTube Music playlists, liked songs, and favorite artists together.")
                                Button(onClick = actions.signIn, enabled = !state.connecting) { Text("Connect Google account") }
                            }
                        }
                        state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    }
                }
                else -> {
                    if (state.expired) item {
                        Text("Your session has expired. Reconnect to load account music.", color = MaterialTheme.colorScheme.error)
                        Button(onClick = actions.signIn) { Text("Reconnect Google account") }
                    } else {
                        if (collection == null) item {
                            LibraryFilters(AccountCategory.entries, state.category,
                                label = { if (it == AccountCategory.ARTISTS) "Artists" else it.label },
                                onSelect = actions.category)
                        }
                        if (collection != null) item {
                            CollectionHeader(collection.copy(artworkUrl = page.artworkUrl ?: collection.artworkUrl), page.items.mapNotNull { it.track }, page.continuation != null,
                                playbackConnected, editable, state.loading || state.mutating, onBack, onPlaySongs,
                                actions.refresh, onAdd = { adding = true }, onRename = { name = collection.title; naming = true },
                                onDelete = { deleting = collection },
                                downloadAction = if (collection.kind in listOf(AccountItemKind.ALBUM, AccountItemKind.PLAYLIST)) {
                                    { collectionDownload(collection, page) }
                                } else null,
                                onQueue = if (playbackConnected && (page.items.any { it.track != null } || page.continuation != null) &&
                                    collection.kind in listOf(AccountItemKind.ALBUM, AccountItemKind.PLAYLIST)) {
                                    { next -> queueCollection(collection, page, next) }
                                } else null)
                        }
                        else when (state.category) {
                            AccountCategory.PLAYLISTS -> item {
                                NewLibraryPlaylistButton(onClick = { name = ""; naming = true }, enabled = !state.mutating)
                            }
                            AccountCategory.LIKED_SONGS -> item {
                                val songs = page.items.mapNotNull { it.track }
                                val hasMore = page.continuation != null
                                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    LibraryCollectionTitle("Liked songs", artwork = null, showArtwork = false,
                                        metadata = songs.takeIf { it.isNotEmpty() }?.let {
                                            "${it.size} ${if (it.size == 1) "song" else "songs"}${if (hasMore) " loaded" else ""}"
                                        })
                                    CollectionPlaybackButtons(songs, hasMore, playbackConnected && !state.loading, onPlaySongs)
                                    Spacer(Modifier.height(4.dp))
                                }
                            }
                            else -> Unit
                        }
                        if (editable) item {
                            TextButton(onClick = { adding = true }, enabled = !state.mutating) {
                                Icon(painterResource(R.drawable.ic_add_playlist), null, Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Add a song")
                            }
                        }
                        state.message?.let { message -> item { Text(message, style = MaterialTheme.typography.bodySmall) } }
                        state.error?.let { message -> item {
                            Text(message, color = MaterialTheme.colorScheme.error)
                            TextButton(onClick = actions.refresh, enabled = !state.loading) { Text("Retry account request") }
                        } }
                        if (!state.loading && state.error == null && page.items.isEmpty()) item {
                            Text(if (collection == null) "Nothing here yet. Try another category or refresh."
                                else if (editable) "No songs in this playlist yet."
                                else "No songs are available in this collection.")
                        }
                        if (collection == null && page.items.isNotEmpty() && page.items.all { it.track == null }) {
                            itemsIndexed(page.items, key = { _, entry -> entry.key }) { index, entry ->
                                LibraryCollectionRow(entry.title, entry.subtitle, entry.artworkUrl,
                                    artist = entry.kind == AccountItemKind.ARTIST,
                                    first = index == 0, last = index == page.items.lastIndex,
                                    onClick = { actions.open(entry) })
                            }
                        } else if (page.items.isNotEmpty() && page.items.all { it.track == null }) {
                            items(page.items.chunked(2), key = { it.first().key }) { pair ->
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    pair.forEach { entry -> CollectionCard(entry, { actions.open(entry) }, Modifier.weight(1f)) }
                                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                                }
                            }
                        } else itemsIndexed(page.items, key = { _, item -> item.key }) { index, item ->
                            val track = item.track
                            if (track != null) {
                                CollectionSongRow(track, track.id == playingTrackId, playbackConnected, state.mutating,
                                    unlike = collection == null && state.category == AccountCategory.LIKED_SONGS,
                                    removable = editable && !item.setVideoId.isNullOrBlank(), onPlay = {
                                        val songs = page.items.mapNotNull { it.track }
                                        onPlaySongs(songs, page.items.take(index).count { it.track != null })
                                    }, songOptions = songOptions,
                                    onLike = { actions.perform(AccountAction.LikeSong(track.id, !(collection == null && state.category == AccountCategory.LIKED_SONGS))) },
                                    onRemove = { removing = item })
                            } else {
                                CollectionCard(item, { actions.open(item) }, Modifier.fillMaxWidth())
                            }
                        }
                        if (state.loading || state.mutating) item { LinearWavyProgressIndicator(Modifier.fillMaxWidth()) }
                        if (page.continuation != null) item {
                            Button(onClick = actions.more, enabled = !state.loading && !state.mutating) { Text("Load more") }
                        }
                        if (editable) {
                            val suggested = (suggestions?.takeIf { it.isNotEmpty() } ?: candidates)
                                .asSequence().filter { it.id !in currentIds }.distinctBy { it.id }.take(8).toList()
                            if (suggested.isNotEmpty()) {
                                item {
                                    Text("Suggestions", style = MaterialTheme.typography.headlineSmall)
                                    if (suggestions.isNullOrEmpty()) {
                                        Text("From your listening and searches", style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                                items(suggested, key = { "suggestion:${it.id}" }) { track ->
                                    PlaylistAddSongRow(track, added = false, enabled = !state.mutating && !state.loading,
                                        onAdd = { addSong(track) })
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    if (naming) AlertDialog(onDismissRequest = { naming = false },
        title = { Text(if (collection == null) "New private YouTube playlist" else "Rename YouTube playlist") },
        text = { OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("YouTube playlist name") }, singleLine = true) },
        confirmButton = { TextButton(enabled = name.isNotBlank() && name.trim().length <= 80, onClick = {
            actions.perform(if (collection == null) AccountAction.CreatePlaylist(name.trim()) else AccountAction.RenamePlaylist(collection.id, name.trim()))
            naming = false
        }) { Text(if (collection == null) "Create on YouTube" else "Save on YouTube") } },
        dismissButton = { TextButton(onClick = { naming = false }) { Text("Cancel") } })
    deleting?.let { target -> AlertDialog(onDismissRequest = { deleting = null }, title = { Text("Delete ${target.title} on YouTube?") },
        text = { Text("This deletes the playlist from your YouTube Music account. Local playlists and downloads stay.") },
        confirmButton = { TextButton(onClick = { actions.perform(AccountAction.DeletePlaylist(target.id)); deleting = null }) { Text("Delete on YouTube") } },
        dismissButton = { TextButton(onClick = { deleting = null }) { Text("Keep playlist") } }) }
    removing?.let { target -> AlertDialog(onDismissRequest = { removing = null }, title = { Text("Remove ${target.title}?") },
        text = { Text("Remove this song from ${collection?.title} on YouTube Music? Its downloaded copy stays.") },
        confirmButton = { TextButton(onClick = {
            collection?.let { actions.perform(AccountAction.RemoveSong(it.id, target.id, requireNotNull(target.setVideoId))) }
            removing = null
        }) { Text("Remove on YouTube") } }, dismissButton = { TextButton(onClick = { removing = null }) { Text("Cancel") } }) }
}
