package io.github.oks328.m3music.ui

import androidx.compose.foundation.layout.*
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.core.Animatable
import androidx.activity.compose.BackHandler
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import io.github.oks328.m3music.ui.theme.LocalMusicAppearance
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import io.github.oks328.m3music.ui.theme.LocalMusicTypeStyles
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest

import androidx.compose.ui.platform.LocalContext
import io.github.oks328.m3music.downloads.DownloadsState
import io.github.oks328.m3music.downloads.DownloadEntry
import io.github.oks328.m3music.downloads.DownloadedCollection
import io.github.oks328.m3music.downloads.DownloadStatus
import io.github.oks328.m3music.R
import io.github.oks328.m3music.music.SearchState
import io.github.oks328.m3music.music.Track
import io.github.oks328.m3music.playback.PlaybackState
import io.github.oks328.m3music.library.LibraryState
import io.github.oks328.m3music.account.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

@Composable
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
fun MusicScreen(
    search: SearchState,
    playback: PlaybackState,
    onSearch: (String) -> Unit,
    onPlay: (Track) -> Unit,
    onTogglePlayback: () -> Unit,
    onSeek: (Long) -> Unit,
    onRetryPlayback: () -> Unit,
    downloads: DownloadsState = DownloadsState(loading = false),
    onDownload: (Track) -> Unit = {},
    onRemoveDownload: (String) -> Unit = {},
    onWifiOnlyChanged: (Boolean) -> Unit = {},
    library: LibraryState = LibraryState(loading = false),
    onFavorite: (Track, Boolean) -> Unit = { _, _ -> },
    onDismissLibraryError: () -> Unit = {},
    onPlayPlaylist: (List<Track>, Int) -> Unit = { _, _ -> },
    onPlayDownloadedPlaylist: (List<Track>, Int) -> Unit = onPlayPlaylist,
    onPrevious: () -> Unit = {},
    onNext: () -> Unit = {},
    account: AccountState = AccountState(initializing = false),
    accountActions: AccountActions = AccountActions(),
    onQueueItem: (Int) -> Unit = {},
    onMoveQueueItem: (Int, Int) -> Unit = { _, _ -> },
    onRemoveQueueItem: (Int) -> (() -> Unit)? = { null },
    queueTracksForPlaylist: () -> List<Track> = { playback.queue },
    onEnqueue: (Track) -> Unit = {},
    onQueueTracks: (List<Track>, Boolean) -> Unit = { tracks, _ -> tracks.forEach(onEnqueue) },
    onShuffle: () -> Unit = {},
    onAutoplay: () -> Unit = {},
    onRepeat: () -> Unit = {},
    searchHistory: List<String> = emptyList(),
    onClearSearchHistory: () -> Unit = {},
    onRememberSearch: (String) -> Unit = {},
    loadDiscovery: suspend () -> List<DiscoveryShelf> = { emptyList() },
    online: Boolean = true,
    guest: Boolean = false,
    homeNetworkKey: Long? = null,
    loadDiscoveryCollection: suspend (String) -> AccountPage = { AccountPage() },
    findArtist: (suspend (String) -> AccountItem?)? = null,
    findTrackArtists: (suspend (Track) -> List<AccountItem>)? = null,
    findSongCollection: (suspend (Track, AccountItemKind) -> AccountItem?)? = null,
    loadSongRadio: (suspend (Track) -> List<Track>)? = null,
    onDownloadAlbum: (DownloadedCollection, List<Track>) -> Unit = { _, tracks -> tracks.forEach(onDownload) },
    onDownloadPlaylist: (DownloadedCollection, List<Track>) -> Unit = { _, tracks -> tracks.forEach(onDownload) },
    loadCollectionTracks: suspend (String, AccountPage, Boolean) -> List<Track> = { _, page, _ ->
        page.items.mapNotNull { it.track }
    },
) {
    var query by rememberSaveable { mutableStateOf(search.query) }
    var destination by rememberSaveable { mutableStateOf("Home") }
    var librarySection by rememberSaveable { mutableStateOf("YouTube Music") }
    val showDownloads = destination == "Library" && librarySection == "Downloads"
    val showAccountLibrary = destination == "Library" && !showDownloads
    val showLibrary = destination == "Library"
    var selectedDownload by rememberSaveable { mutableStateOf<String?>(null) }
    val libraryDetail = if (showDownloads) selectedDownload != null else account.collection != null
    val libraryContentAlpha = remember { Animatable(1f) }
    val libraryEffects = MaterialTheme.motionScheme.fastEffectsSpec<Float>()
    val libraryMotionScope = rememberCoroutineScope()
    var libraryReturning by remember { mutableStateOf(false) }
    val returnFromLibraryDetail: (() -> Unit) -> Unit = { back ->
        if (!libraryReturning) {
            libraryReturning = true
            libraryMotionScope.launch {
                try {
                    // Keep both the detail and its artwork mounted until the outgoing frame has faded.
                    libraryContentAlpha.animateTo(0f, libraryEffects)
                    back()
                    withFrameNanos { }
                    libraryContentAlpha.animateTo(1f, libraryEffects)
                } finally {
                    libraryReturning = false
                }
            }
        }
    }
    val showHome = destination == "Home"
    var searchFilter by rememberSaveable { mutableStateOf("All") }
    var searchCollectionId by rememberSaveable { mutableStateOf<String?>(null) }
    val searchCollection = search.collections.firstOrNull { it.id == searchCollectionId }
    val searchResultsScroll = androidx.compose.foundation.lazy.rememberLazyListState()
    var showAccount by rememberSaveable { mutableStateOf(false) }
    val tabState = rememberSaveableStateHolder()
    var expandedPlayer by rememberSaveable { mutableStateOf(false) }
    val playerMotion = remember { PlayerContainerMotion(expandedPlayer) }
    val playerScope = rememberCoroutineScope()
    val playerSpring = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    val settlePlayer: (Boolean, Float) -> Unit = { open, velocity ->
        expandedPlayer = open
        playerMotion.settle(playerScope, open, playerSpring, velocity)
    }
    val overlayPresent by remember { derivedStateOf { playerMotion.progress > 0f } }
    val showCompactFace by remember { derivedStateOf { playerMotion.progress < 0.45f } }
    val playerFullyOpen by remember { derivedStateOf {
        playerMotion.progress >= 0.999f && playerMotion.anchor != null
    } }
    BackHandler(!showHome && !showAccount && !expandedPlayer) {
        if (destination == "Library" && librarySection != "YouTube Music") librarySection = "YouTube Music"
        else destination = "Home"
    }
    var youtubeAddTrack by remember { mutableStateOf<Track?>(null) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var openedCatalog by remember { mutableStateOf<AccountItem?>(null) }
    var radioSeed by remember { mutableStateOf<Track?>(null) }
    var returnToPlayer by remember { mutableStateOf(false) }
    var lookingUpSongCollection by remember { mutableStateOf(false) }
    val openSongCollection: (Track, AccountItemKind) -> Unit = { track, kind ->
        if (!lookingUpSongCollection) {
            val source = destination to librarySection
            lookingUpSongCollection = true
            scope.launch {
                val label = if (kind == AccountItemKind.ARTIST) "artist" else "album"
                val error = try {
                    val collection = findSongCollection?.invoke(track, kind)
                    if (collection != null && source == (destination to librarySection)) {
                        returnToPlayer = false
                        openedCatalog = collection
                        null
                    } else if (collection == null && source == (destination to librarySection)) {
                        "Couldn't find the $label for ${track.title}."
                    } else null
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    "Couldn't open the $label. Try again."
                } finally {
                    lookingUpSongCollection = false
                }
                if (error != null) snackbar.showSnackbar(error)
            }
        }
    }
    var lookingUpArtist by remember { mutableStateOf(false) }
    val playerSnackbar = remember { SnackbarHostState() }
    var savingQueue by remember { mutableStateOf<List<Track>?>(null) }
    var queueSavePending by remember { mutableStateOf(false) }
    LaunchedEffect(account.mutating, account.message, account.error) {
        if (queueSavePending && !account.mutating) {
            val feedback = account.error ?: account.message?.let { "Queue saved to YouTube Music" }
            if (feedback != null) {
                queueSavePending = false
                playerSnackbar.showSnackbar(feedback)
            }
        }
    }
    var artistChoices by remember(playback.track?.id) { mutableStateOf(emptyList<AccountItem>()) }
    val showPlayerArtist: (AccountItem) -> Unit = { artist ->
        artistChoices = emptyList()
        returnToPlayer = true
        openedCatalog = artist
        settlePlayer(false, 0f)
    }
    var preparingCollection by remember { mutableStateOf<String?>(null) }
    val downloadCollection: (AccountItem, AccountPage, Boolean) -> Unit = { item, page, fromLibrary ->
        if (preparingCollection == null) {
            preparingCollection = item.id
            scope.launch {
                val message = try {
                    val tracks = loadCollectionTracks(item.id, page, fromLibrary)
                    if (tracks.isEmpty()) "No downloadable songs in this collection."
                    else {
                        val collection = DownloadedCollection(item.id, item.title, page.albumArtist ?: item.albumArtist,
                            page.artworkUrl ?: item.artworkUrl ?: tracks.first().artworkUrl,
                            tracks.map { it.id }.distinct())
                        if (item.kind == AccountItemKind.ALBUM) onDownloadAlbum(collection, tracks)
                        else onDownloadPlaylist(collection, tracks)
                        "Download requested. Check Library > Downloads for progress."
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    "Couldn't load all songs. Try downloading the collection again."
                } finally {
                    preparingCollection = null
                }
                snackbar.showSnackbar(message)
            }
        }
    }
    val collectionDownloadButton: @Composable (AccountItem, AccountPage, Boolean) -> Unit = { item, page, fromLibrary ->
        val kind = if (item.kind == AccountItemKind.ALBUM) "album" else "playlist"
        CollectionDownloadButton(kind, page.items.mapNotNull { it.track }, page.continuation != null, downloads,
            preparingCollection != null, collectionId = item.id) {
            downloadCollection(item, page, fromLibrary)
        }
    }
    var loadingQueueCollection by remember { mutableStateOf(false) }
    fun queueTracks(tracks: List<Track>, next: Boolean) {
        onQueueTracks(tracks, next)
        scope.launch { snackbar.showSnackbar(if (next) "Playing next" else "Added to queue") }
    }
    @Composable
    fun CollectionSongOptions(track: Track, play: () -> Unit,
        extra: @Composable (() -> Unit) -> Unit = {},
    ) {
        val entry = downloads.items.firstOrNull { it.track.id == track.id }
        SongOptionsMenu(
            if (showDownloads) "Options for ${track.title}" else "More options for ${track.title}",
            playback.connected, entry, lookingUpSongCollection || !online,
            onPlay = play,
            onEnqueue = { queueTracks(listOf(track), false) },
            onPlayNext = { queueTracks(listOf(track), true) },
            onAddToPlaylist = { youtubeAddTrack = track },
            onArtist = { openSongCollection(track, AccountItemKind.ARTIST) },
            onAlbum = { openSongCollection(track, AccountItemKind.ALBUM) },
            onDownload = { onDownload(track) },
            onRemoveDownload = { onRemoveDownload(track.id) },
            extraActions = extra,
        )
    }

    fun queueCollection(item: AccountItem, page: AccountPage, fromLibrary: Boolean, next: Boolean) {
        if (loadingQueueCollection) return
        loadingQueueCollection = true
        scope.launch {
            try {
                val tracks = loadCollectionTracks(item.id, page, fromLibrary)
                if (tracks.isEmpty()) snackbar.showSnackbar("No songs to add to the queue")
                else queueTracks(tracks, next)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                snackbar.showSnackbar("Couldn't load songs for the queue")
            } finally {
                loadingQueueCollection = false
            }
        }
    }
    LaunchedEffect(library.error) {
        library.error?.let { snackbar.showSnackbar(it); onDismissLibraryError() }
    }
    val keyboard = LocalSoftwareKeyboardController.current
    val searchFocus = remember { FocusRequester() }
    var focusSearch by remember { mutableStateOf(false) }
    LaunchedEffect(focusSearch) {
        if (focusSearch) {
            searchFocus.requestFocus()
            keyboard?.show()
            focusSearch = false
        }
    }
    val searchTerm = query.trim()
    var requestedTerm by remember { mutableStateOf(search.query) }
    val currentOnSearch by rememberUpdatedState(onSearch)
    fun requestSearch(term: String) {
        requestedTerm = term
        searchFilter = "All"
        scope.launch { searchResultsScroll.scrollToItem(0) }
        currentOnSearch(term)
    }
    LaunchedEffect(destination, searchTerm) {
        if (destination == "Search" && searchTerm != requestedTerm) {
            if (searchTerm.isNotEmpty()) delay(350)
            if (searchTerm != requestedTerm) requestSearch(searchTerm)
        }
    }
    val submit: (String) -> Unit = { term ->
        keyboard?.hide()
        onRememberSearch(term)
        if (term != requestedTerm || search.error != null || search.offline) requestSearch(term)
    }
    val openDownloads = {
        keyboard?.hide()
        openedCatalog = null
        librarySection = "Downloads"
        destination = "Library"
    }
    BoxWithConstraints(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
    val wideWindow = maxWidth >= 600.dp
    val navigate: (String) -> Unit = { label ->
        openedCatalog = null
        if (label == "Search" && destination == "Search") {
            searchCollectionId = null
            focusSearch = true
        }
        destination = label
    }
    val tabletWindow = maxWidth >= 840.dp && maxHeight >= 480.dp && maxWidth > maxHeight
    val playerPaneWidth = (maxWidth * 0.36f).coerceIn(320.dp, 420.dp)
    val dockedPlayer = tabletWindow && expandedPlayer && playback.track != null
    val returningToRadioPlayer = expandedPlayer && returnToPlayer &&
        openedCatalog?.id?.startsWith("radio:") == true
    LaunchedEffect(returningToRadioPlayer, tabletWindow) {
        if (returningToRadioPlayer) {
            if (!tabletWindow) snapshotFlow { playerMotion.progress }.first { it >= 0.999f }
            openedCatalog = null
            radioSeed = null
            returnToPlayer = false
        }
    }
    val playerContent: @Composable (Track, Boolean) -> Unit = { currentTrack, docked ->
            ExpressivePlayer(playback, library.favorites.any { it.id == currentTrack.id }, onTogglePlayback,
                onSeek, onRetryPlayback, onPrevious, onNext, onQueueItem,
                onMoveQueueItem = onMoveQueueItem,
                onRemoveQueueItem = { index ->
                    onRemoveQueueItem(index)?.let { undo ->
                        playerSnackbar.currentSnackbarData?.dismiss()
                        scope.launch {
                            if (playerSnackbar.showSnackbar("Removed from queue", actionLabel = "Undo",
                                    withDismissAction = true, duration = SnackbarDuration.Short) == SnackbarResult.ActionPerformed
                            ) undo()
                        }
                    }
                },
                onSaveQueue = if (account.profile != null && !account.expired && !account.mutating) {
                    { savingQueue = queueTracksForPlaylist().takeIf { it.isNotEmpty() } }
                } else null,
                onFavorite = { onFavorite(currentTrack, library.favorites.none { it.id == currentTrack.id }) },
                onAddToPlaylist = { youtubeAddTrack = currentTrack },
                onStartRadio = if (!online || loadSongRadio == null) null else {
                    {
                        radioSeed = currentTrack
                        openedCatalog = AccountItem(
                            "radio:${currentTrack.id}", "Radio of ${currentTrack.title}",
                            kind = AccountItemKind.PLAYLIST, artworkUrl = currentTrack.artworkUrl,
                        )
                        returnToPlayer = true
                        settlePlayer(false, 0f)
                    }
                },
                onDownload = { onDownload(currentTrack) },
                downloadEntry = downloads.items.firstOrNull { it.track.id == currentTrack.id },
                online = online,
                edgeToEdge = !docked,
                onShuffle = onShuffle, onRepeat = onRepeat, onAutoplay = onAutoplay, onClose = { settlePlayer(false, 0f) },
                swipeModifier = { enabled ->
                    if (docked) Modifier else Modifier.playerSwipe(playerMotion, expandedPlayer, enabled, settlePlayer)
                },
                onArtist = if (findTrackArtists == null && findArtist == null || lookingUpArtist) null else { name ->
                    lookingUpArtist = true
                    scope.launch {
                        val artists = try {
                            findTrackArtists?.invoke(currentTrack) ?: listOfNotNull(findArtist?.invoke(name))
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: Exception) {
                            emptyList()
                        } finally {
                            lookingUpArtist = false
                        }
                        if (expandedPlayer) when (artists.size) {
                            0 -> playerSnackbar.showSnackbar("Couldn't open an artist page for $name.")
                            1 -> showPlayerArtist(artists.single())
                            else -> artistChoices = artists
                        }
                    }
                })
    }
    Row(Modifier.fillMaxSize()) {
    val showBottomBar = tabletWindow || !expandedPlayer || playback.track == null || !playerFullyOpen
    val backdrop = rememberHazeState().takeIf { LocalMusicAppearance.current.translucent && showBottomBar }
    val collectionArtwork = remember { mutableStateOf<CollectionArtwork?>(null) }
    Scaffold(modifier = Modifier.weight(1f).fillMaxHeight(),
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            if (showBottomBar) {
                Box(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp),
                    contentAlignment = Alignment.Center) {
                    Column(Modifier.widthIn(max = 448.dp).fillMaxWidth().padding(bottom = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (playback.track != null && !dockedPlayer) {
                            CompactPlayer(playback, onTogglePlayback, onNext = onNext, onPrevious = onPrevious,
                                onExpand = { settlePlayer(true, 0f) },
                                backdrop = backdrop,
                                modifier = Modifier.onGloballyPositioned { coordinates ->
                                    playerMotion.anchor = Rect(coordinates.positionInRoot(), coordinates.size.toSize())
                                }.graphicsLayer { alpha = if (!tabletWindow && playerMotion.progress > 0f) 0f else 1f }
                                    .playerSwipe(playerMotion, expanded = false, settle = settlePlayer))
                        }
                        MusicBottomNavigation(destination, navigate, backdrop)
                    }
                }
            }
        }) { insets ->
        val source = if (backdrop == null) Modifier else Modifier.hazeSource(backdrop)
        Box(Modifier.fillMaxSize().then(source).musicContentFade(destination)
            .graphicsLayer { alpha = if (showLibrary) libraryContentAlpha.value.coerceIn(0f, 1f) else 1f }
            .collectionMotion(openedCatalog?.id ?: searchCollectionId.takeIf { destination == "Search" }), contentAlignment = Alignment.TopCenter) {
        val artwork = collectionArtwork.value.takeIf { !showLibrary || libraryDetail || openedCatalog != null }
        val showLibraryChrome = !libraryDetail || !LocalMusicAppearance.current.translucent
        artwork?.let { CollectionArtworkBackdrop(it, Modifier.matchParentSize()) }
        CompositionLocalProvider(LocalCollectionArtwork provides collectionArtwork) {
        Column(Modifier.fillMaxHeight().padding(
            start = insets.calculateStartPadding(androidx.compose.ui.platform.LocalLayoutDirection.current),
            top = insets.calculateTopPadding(),
            end = insets.calculateEndPadding(androidx.compose.ui.platform.LocalLayoutDirection.current),
        ).widthIn(max = if (wideWindow && showHome) 1100.dp else 720.dp).fillMaxWidth()
            .padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (if (showLibrary && openedCatalog == null) showLibraryChrome else artwork == null) Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(if (showHome) stringResource(R.string.app_name) else destination,
                    style = if (showHome) LocalMusicTypeStyles.current.brandTitle else MaterialTheme.typography.titleLarge)
            }
                if (showAccountLibrary && openedCatalog == null && account.collection == null &&
                    account.profile != null && !account.expired
                ) {
                    IconButton(onClick = accountActions.refresh, enabled = !account.loading && !account.mutating) {
                        Icon(painterResource(R.drawable.ic_refresh), "Refresh account library")
                    }
                }
                FilledTonalIconButton(onClick = { showAccount = true }, modifier = Modifier.size(48.dp)) {
                    Icon(painterResource(R.drawable.ic_account), "Account")
                }
            }
            if (showLibraryChrome && openedCatalog == null && showLibrary) {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("YouTube Music", "Downloads").forEach { section ->
                        FilterChip(selected = librarySection == section, onClick = { librarySection = section },
                            label = { Text(section) })
                    }
                }
            }
            if (!showHome && !showLibrary && searchCollection == null && openedCatalog == null) TextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth().focusRequester(searchFocus)
                    .semantics { contentDescription = "Search music" },
                placeholder = { Text("Search music") },
                singleLine = true,
                shape = RoundedCornerShape(28.dp),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    focusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent,
                    unfocusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent,
                ),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { submit(searchTerm) }),
                leadingIcon = {
                    IconButton(onClick = {
                        if (searchTerm.isEmpty()) {
                            searchFocus.requestFocus()
                            keyboard?.show()
                        } else submit(searchTerm)
                    }) {
                        Icon(painterResource(R.drawable.ic_search), "Submit search")
                    }
                },
                trailingIcon = if (query.isEmpty()) null else {
                    {
                        IconButton(onClick = { query = ""; requestSearch("") }) {
                            Icon(painterResource(R.drawable.ic_clear), "Clear search text")
                        }
                    }
                },
            )
            if (openedCatalog == null && destination == "Search" && searchCollection == null && query.isNotBlank() &&
                search.query == searchTerm && search.hasSearched && search.error == null && !search.offline
            ) {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("All", "Songs", "Albums", "Artists", "Community playlists").forEach { filter ->
                        FilterChip(selected = searchFilter == filter, onClick = {
                            searchFilter = filter
                            scope.launch { searchResultsScroll.scrollToItem(0) }
                        }, label = { Text(filter) })
                    }
                }
            }
            tabState.SaveableStateProvider(if (openedCatalog != null) "Opened catalog" else if (showLibrary) librarySection else destination) {
            val artist = openedCatalog
            if (artist != null) {
                val seed = radioSeed?.takeIf { artist.id == "radio:${it.id}" }
                val load: suspend (String) -> AccountPage = if (seed == null) loadDiscoveryCollection else {
                    { AccountPage(loadSongRadio?.invoke(seed).orEmpty().map { track ->
                        AccountItem(track.id, track.title, kind = AccountItemKind.SONG, track = track)
                    }) }
                }
                CatalogCollectionPanel(artist, load, playback, onPlayPlaylist,
                    showDownload = seed == null,
                    songOptions = { track, play -> CollectionSongOptions(track, play) },
                    bottomClearance = insets.calculateBottomPadding(),
                    collectionDownload = { item, page -> collectionDownloadButton(item, page, false) },
                    queueCollection = { item, page, next -> queueCollection(item, page, false, next) },
                    onBack = {
                        if (returnToPlayer && playback.track != null && seed != null) {
                            settlePlayer(true, 0f)
                        } else {
                            openedCatalog = null
                            settlePlayer(returnToPlayer && playback.track != null, 0f)
                            returnToPlayer = false
                        }
                    }, modifier = Modifier.weight(1f).fillMaxWidth())
            } else if (showHome && !online) {
                OfflineNotice(onOpenDownloads = openDownloads)
            } else if (showHome) {
                DiscoveryPanel(account, loadDiscovery, loadDiscoveryCollection, playback, onPlayPlaylist,
                    insets.calculateBottomPadding(),
                    networkKey = homeNetworkKey,
                    recentTracks = if (guest) library.history.take(12) else emptyList(),
                    songOptions = { track, play -> CollectionSongOptions(track, play) },
                    collectionDownload = { item, page -> collectionDownloadButton(item, page, false) },
                    queueCollection = { item, page, next -> queueCollection(item, page, false, next) },
                    modifier = Modifier.weight(1f).fillMaxWidth())
            } else if (showAccountLibrary) {
                AccountPanel(account, accountActions, playbackConnected = playback.connected,
                    onBack = { returnFromLibraryDetail(accountActions.back) },
                    onPlaySongs = onPlayPlaylist, songOptions = { track, play, extra -> CollectionSongOptions(track, play, extra) },
                    collectionDownload = { item, page -> collectionDownloadButton(item, page, true) },
                    queueCollection = { item, page, next -> queueCollection(item, page, true, next) },
                    candidates = (search.tracks + library.favorites + downloads.items.map { it.track } + library.history).distinctBy { it.id },
                    playingTrackId = playback.track?.id,
                    bottomClearance = insets.calculateBottomPadding(),
                    modifier = Modifier.weight(1f).fillMaxWidth())
            } else if (!showLibrary && searchCollection != null) {
                CatalogCollectionPanel(searchCollection, loadDiscoveryCollection, playback, onPlayPlaylist,
                    insets.calculateBottomPadding(),
                    collectionDownload = { item, page -> collectionDownloadButton(item, page, false) },
                    queueCollection = { item, page, next -> queueCollection(item, page, false, next) },
                    songOptions = { track, play -> CollectionSongOptions(track, play) },
                    onBack = { searchCollectionId = null }, modifier = Modifier.weight(1f).fillMaxWidth())
            } else if (showDownloads) {
                DownloadsPanel(downloads, playback, onPlayDownloadedPlaylist, onDownload, onRemoveDownload,
                    { track, play -> CollectionSongOptions(track, play) },
                    insets.calculateBottomPadding(),
                    selected = selectedDownload,
                    onSelect = { selectedDownload = it },
                    onBack = { returnFromLibraryDetail { selectedDownload = null } },
                    modifier = Modifier.weight(1f).fillMaxWidth())
            } else LazyColumn(Modifier.weight(1f).fillMaxWidth()
                .consumeWindowInsets(PaddingValues(bottom = insets.calculateBottomPadding())),
                state = searchResultsScroll,
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 16.dp + insets.calculateBottomPadding())) {
                when {
                    searchTerm.isEmpty() -> {
                        if (searchHistory.isNotEmpty()) {
                            item {
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("Recent searches", style = MaterialTheme.typography.titleMedium)
                                    TextButton(onClick = onClearSearchHistory) { Text("Clear history") }
                                }
                            }
                            items(searchHistory, key = { it }) { term ->
                                Surface(onClick = {
                                    query = term
                                    submit(term)
                                }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerLow) {
                                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                        Icon(painterResource(R.drawable.ic_search), null)
                                        Text(term)
                                    }
                                }
                            }
                        } else item {
                            Text("Search for songs, albums, and artists on YouTube Music.",
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    search.query != searchTerm || search.loading -> item {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            LoadingIndicator()
                            Text("Searching YouTube Music…", style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    search.offline -> item { OfflineNotice(onOpenDownloads = openDownloads) }
                    search.error != null -> item {
                        Text(search.error, color = MaterialTheme.colorScheme.error)
                        TextButton(onClick = { requestSearch(searchTerm) }) { Text("Try again") }
                    }
                    else -> {
                        val songs = if (searchFilter in listOf("All", "Songs")) search.tracks else emptyList()
                        val groups = listOf("Albums" to AccountItemKind.ALBUM, "Artists" to AccountItemKind.ARTIST,
                            "Community playlists" to AccountItemKind.PLAYLIST)
                            .filter { (label, _) -> searchFilter == "All" || searchFilter == label }
                            .map { (label, kind) -> label to search.collections.filter { it.kind == kind } }
                        search.partialError?.let { message -> item {
                            Text(message, color = MaterialTheme.colorScheme.error)
                            TextButton(onClick = { requestSearch(searchTerm) }) { Text("Try again") }
                        } }
                        if (songs.isEmpty() && groups.all { it.second.isEmpty() } && search.partialError == null) {
                            item { Text("No results found. Try a different search.") }
                        }
                        if (songs.isNotEmpty() && searchFilter == "All") item {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Songs", style = MaterialTheme.typography.titleMedium)
                                if (songs.size > 3) TextButton(onClick = {
                                    searchFilter = "Songs"
                                    scope.launch { searchResultsScroll.scrollToItem(0) }
                                }) { Text("See all") }
                            }
                        }
                        items(if (searchFilter == "All") songs.take(3) else songs, key = { it.id }) { track ->
                            val entry = downloads.items.firstOrNull { it.track.id == track.id }
                            SearchSongResult(track, playback, entry, lookingUpSongCollection,
                                onPlay = {
                                    onRememberSearch(searchTerm)
                                    onPlay(track)
                                },
                                onPlayNext = { queueTracks(listOf(track), true) },
                                onEnqueue = {
                                    onEnqueue(track)
                                    scope.launch { snackbar.showSnackbar("Added to queue") }
                                },
                                onAddToPlaylist = { youtubeAddTrack = track },
                                onArtist = { openSongCollection(track, AccountItemKind.ARTIST) },
                                onAlbum = { openSongCollection(track, AccountItemKind.ALBUM) },
                                onDownload = { onDownload(track) })
                        }
                        groups.filter { it.second.isNotEmpty() }.forEach { (label, results) ->
                            if (searchFilter == "All") item {
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(label, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleMedium)
                                    if (results.size > 3) TextButton(onClick = {
                                        searchFilter = label
                                        scope.launch { searchResultsScroll.scrollToItem(0) }
                                    }) { Text("See all") }
                                }
                            }
                            items(if (searchFilter == "All") results.take(3) else results, key = { "${it.kind}:${it.id}" }) { item ->
                                CatalogResultRow(item) {
                                    onRememberSearch(searchTerm)
                                    keyboard?.hide()
                                    searchCollectionId = item.id
                                }
                            }
                        }
                    }
                }
                item(key = "search-ime-clearance") {
                    Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.ime))
                }
            }
            }
            if (destination == "Search" && downloads.error != null) {
                Text(downloads.error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
            if (!playback.connected) {
                Text(playback.error ?: "Starting the player…",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(4.dp))
        }
        }
    }
    }
    if (tabletWindow) AnimatedVisibility(
        visible = dockedPlayer,
        enter = expandHorizontally(MaterialTheme.motionScheme.defaultSpatialSpec(), expandFrom = Alignment.End) +
            fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()),
        exit = shrinkHorizontally(MaterialTheme.motionScheme.defaultSpatialSpec(), shrinkTowards = Alignment.End) +
            fadeOut(MaterialTheme.motionScheme.defaultEffectsSpec()),
    ) {
        playback.track?.let { track ->
            Surface(
                Modifier.width(playerPaneWidth)
                    .fillMaxHeight().safeDrawingPadding().padding(end = 12.dp, top = 8.dp, bottom = 8.dp),
                shape = RoundedCornerShape(28.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
            ) {
                Box {
                    playerContent(track, true)
                    SnackbarHost(playerSnackbar, Modifier.align(Alignment.BottomCenter).padding(bottom = 16.dp))
                }
            }
        }
    }
    }
    savingQueue?.let { tracks ->
        PlaylistNameDialog("", false, onDismiss = { savingQueue = null },
            onConfirm = { name ->
                savingQueue = null
                queueSavePending = true
                accountActions.perform(AccountAction.CreatePlaylist(name, tracks.map { it.id }))
            }, createTitle = "Save queue as playlist")
    }
    if (showAccount) AccountSettingsDialog(account, accountActions, downloads.wifiOnly, onWifiOnlyChanged) { showAccount = false }
    val currentTrack = playback.track
    if (currentTrack != null) {
        BackHandler(expandedPlayer) { settlePlayer(false, 0f) }
        if (!tabletWindow && (expandedPlayer || overlayPresent)) {
            val colors = MaterialTheme.colorScheme
            Box(Modifier.fillMaxSize().playerContainer(playerMotion, colors.secondaryContainer, colors.surfaceContainerLow)) {
                Box(Modifier.fillMaxSize().graphicsLayer {
                    val p = playerMotion.progress
                    alpha = ((p - 0.24f) / 0.62f).coerceIn(0f, 1f)
                    translationY = (playerMotion.anchor?.top ?: size.height) * (1f - p) * 0.58f
                }) {
                    CompositionLocalProvider(LocalContentColor provides colors.onSurface) {
                        playerContent(currentTrack, false)
                    }
                    SnackbarHost(playerSnackbar, Modifier.align(Alignment.BottomCenter)
                        .navigationBarsPadding().padding(bottom = 64.dp))
                }
                val mini = playerMotion.anchor
                if (showCompactFace && mini != null) {
                    val width = with(LocalDensity.current) { mini.width.toDp() }
                    Box(Modifier.width(width).graphicsLayer {
                        val p = playerMotion.progress
                        translationX = mini.left * (1f - p)
                        translationY = mini.top * (1f - p)
                        alpha = (1f - p / 0.38f).coerceIn(0f, 1f)
                    }.clearAndSetSemantics {}) {
                        CompactPlayer(playback, onToggle = {}, onNext = {}, onExpand = {},
                            modifier = Modifier.playerSwipe(playerMotion, expandedPlayer, settle = settlePlayer),
                            inTransform = true)
                    }
                }
            }
        }
    }
    }
    if (expandedPlayer && artistChoices.isNotEmpty()) {
        AlertDialog(onDismissRequest = { artistChoices = emptyList() }, title = { Text("Go to artist") },
            text = {
                LazyColumn(Modifier.heightIn(max = 320.dp)) {
                    items(artistChoices, key = { it.id }) { artist ->
                        TextButton(onClick = { showPlayerArtist(artist) }, modifier = Modifier.fillMaxWidth()) {
                            Text(artist.title)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { artistChoices = emptyList() }) { Text("Cancel") } })
    }
    youtubeAddTrack?.let { track ->
        if (guest) {
            AlertDialog(
                onDismissRequest = { youtubeAddTrack = null },
                title = { Text("Connect Google account") },
                text = { Text("Sign in to add songs to your YouTube Music playlists.") },
                confirmButton = {
                    TextButton(onClick = { youtubeAddTrack = null; accountActions.signIn() }) { Text("Sign in") }
                },
                dismissButton = { TextButton(onClick = { youtubeAddTrack = null }) { Text("Cancel") } },
            )
        } else YouTubePlaylistPicker(track, accountActions, onDismiss = { youtubeAddTrack = null })
    }

}

@Composable
internal fun SongRow(track: Track, selected: Boolean, enabled: Boolean, offline: Boolean = false, onClick: () -> Unit,
    containerColor: androidx.compose.ui.graphics.Color? = null, compact: Boolean = false) {
    Surface(onClick = onClick, enabled = enabled,
        modifier = Modifier.fillMaxWidth().semantics {
            contentDescription = "Play ${track.title} by ${track.artist}"
        },
        shape = RoundedCornerShape(16.dp),
        color = if (selected) MaterialTheme.colorScheme.secondaryContainer
            else containerColor ?: MaterialTheme.colorScheme.surfaceContainerLow) {
        Row(Modifier.padding(if (compact) 8.dp else 12.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Artwork(track.artworkUrl, Modifier.size(if (compact) 44.dp else 56.dp), offline)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(if (compact) 2.dp else 4.dp)) {
                Text(track.title, style = MaterialTheme.typography.titleMedium,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(track.artist, style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (track.durationSeconds > 0) {
                Text(formatTime(track.durationSeconds * 1000), style = LocalMusicTypeStyles.current.playbackTime)
            }
        }
    }
}

@Composable
private fun PlaylistNameDialog(
    initialName: String,
    editing: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
    createTitle: String = "New playlist",
) {
    var name by remember(initialName) { mutableStateOf(initialName) }
    AlertDialog(onDismissRequest = onDismiss,
        title = { Text(if (editing) "Rename playlist" else createTitle) },
        text = {
            OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Playlist name") },
                singleLine = true, isError = name.trim().length > 80,
                supportingText = { Text("${name.trim().length}/80") })
        },
        confirmButton = { TextButton(onClick = { onConfirm(name.trim()) },
            enabled = name.isNotBlank() && name.trim().length <= 80) { Text(if (editing) "Save" else "Create") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } })
}

@Composable
internal fun Artwork(url: String?, modifier: Modifier, offline: Boolean = false, large: Boolean = false, cornerRadius: androidx.compose.ui.unit.Dp = 12.dp) {
    val context = LocalContext.current
    val saved = remember(url, offline) { if (offline && url != null) savedCover(context, url) else null }
    var localCover by remember(saved) { mutableStateOf(saved?.takeIf { it.isFile }) }
    LaunchedEffect(saved, large) {
        if (saved == null || localCover != null || !large || url == null) return@LaunchedEffect
        try {
            localCover = saveCover(context, url)
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // The normal image request still provides the original thumbnail as a fallback.
        }
    }
    var useOriginal by remember(url, large, offline) { mutableStateOf(false) }
    val requested = if (large && !useOriginal) largeArtworkUrl(url) else url
    Surface(modifier = modifier.clip(RoundedCornerShape(cornerRadius)),
        color = MaterialTheme.colorScheme.surfaceContainerHighest) {
        if (url != null) AsyncImage(model = ImageRequest.Builder(context).data(localCover ?: requested)
            .build(), contentDescription = null,
            contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize(),
            error = painterResource(R.drawable.ic_music_note), onError = { if (requested != url) useOriginal = true })
        else Box(contentAlignment = Alignment.Center) {
            Icon(painterResource(R.drawable.ic_music_note), null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
internal fun DownloadActions(entry: DownloadEntry, state: DownloadsState, onDownload: () -> Unit, onRemove: () -> Unit) {
    Column {
        if (entry.status == DownloadStatus.DOWNLOADING) {
            entry.percent?.let { percent -> LinearWavyProgressIndicator(progress = { (percent / 100f).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth()) }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            val label = when (entry.status) {
                DownloadStatus.COMPLETED -> "Saved · ${formatBytes(entry.bytes)}"
                DownloadStatus.PREPARING -> "Preparing download…"
                DownloadStatus.DOWNLOADING -> "Downloading ${entry.percent?.let { "$it%" }.orEmpty()} · ${formatBytes(entry.bytes)}"
                DownloadStatus.QUEUED -> if (state.waitingForNetwork)
                    if (state.wifiOnly) "Waiting for Wi-Fi" else "Waiting for connection" else "Queued"
                DownloadStatus.FAILED -> "Download failed. Check connection or storage."
                DownloadStatus.REMOVING -> "Removing…"
                DownloadStatus.PAUSED -> "Download paused"
            }
            Text(label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall,
                color = if (entry.status == DownloadStatus.FAILED) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
            if (entry.status == DownloadStatus.FAILED) TextButton(onClick = onDownload) { Text("Retry") }
            TextButton(onClick = onRemove, enabled = entry.status != DownloadStatus.REMOVING,
                modifier = Modifier.semantics { contentDescription = "Remove download of ${entry.track.title}" }) {
                Text(if (entry.status in listOf(DownloadStatus.COMPLETED, DownloadStatus.FAILED)) "Remove" else "Cancel")
            }
        }
    }
}

private fun formatBytes(bytes: Long): String = "%.1f MB".format(bytes / 1_000_000.0)

private fun formatTime(milliseconds: Long): String {
    val seconds = milliseconds.coerceAtLeast(0) / 1000
    return "%d:%02d".format(seconds / 60, seconds % 60)
}
