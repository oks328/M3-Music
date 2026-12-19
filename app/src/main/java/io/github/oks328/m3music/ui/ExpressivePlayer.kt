@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package io.github.oks328.m3music.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.platform.LocalDensity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.ui.graphics.Brush
import io.github.oks328.m3music.ui.theme.LocalMusicAppearance
import io.github.oks328.m3music.ui.theme.musicDarkColorScheme
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.onClick
import io.github.oks328.m3music.playback.RepeatMode
import io.github.oks328.m3music.downloads.DownloadEntry
import io.github.oks328.m3music.downloads.DownloadStatus
import io.github.oks328.m3music.downloads.active
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.IntOffset
import androidx.graphics.shapes.Morph
import io.github.oks328.m3music.R
import io.github.oks328.m3music.ui.theme.LocalMusicTypeStyles
import io.github.oks328.m3music.playback.PlaybackState

private enum class PlayerPanel { PLAYER, QUEUE, LYRICS }

@Composable
internal fun ExpressivePlayer(state: PlaybackState, favorite: Boolean, onToggle: () -> Unit, onSeek: (Long) -> Unit,
    onRetry: () -> Unit, onPrevious: () -> Unit, onNext: () -> Unit, onQueueItem: (Int) -> Unit,
    onFavorite: () -> Unit, onDownload: () -> Unit, downloadEntry: DownloadEntry? = null, onShuffle: () -> Unit, onRepeat: () -> Unit, onAutoplay: () -> Unit = {}, onClose: () -> Unit = {},
    swipeModifier: @Composable (Boolean) -> Modifier = { Modifier },
    onArtist: ((String) -> Unit)? = null,
    onAddToPlaylist: () -> Unit = {},
    onMoveQueueItem: (Int, Int) -> Unit = { _, _ -> },
    onRemoveQueueItem: (Int) -> Unit = {},
    onSaveQueue: (() -> Unit)? = null,
    online: Boolean = true,
    edgeToEdge: Boolean = false,
    onStartRadio: (() -> Unit)? = null,
) {
    val track = state.track ?: return
    val (swipe, swipeLayer, skipPrevious, skipNext) = rememberTrackSwipe(
        state.queueEntryIds.getOrNull(state.queueIndex) ?: track.id,
        state.canPrevious, state.canNext, onPrevious, onNext)
    val type = LocalMusicTypeStyles.current
    val playbackControls: @Composable (Boolean) -> Unit = { compact ->
        PlayerPlaybackControls(state, onSeek, onToggle, skipPrevious, skipNext, onShuffle, onRepeat, compact)
    }
    var panel by remember { mutableStateOf(PlayerPanel.PLAYER) }
    val queueVisible = panel == PlayerPanel.QUEUE
    val showingPlayer = panel == PlayerPanel.PLAYER
    BackHandler(!showingPlayer) { panel = PlayerPanel.PLAYER }
    val appearance = LocalMusicAppearance.current
    val translucent = appearance.translucent
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    val artworkColors = remember(context, appearance.wallpaperColors) {
        musicDarkColorScheme(context, appearance.wallpaperColors)
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val showBackdrop = translucent && track.artworkUrl != null
        val showCoverClearly = maxHeight > maxWidth
        val immersiveCover = showBackdrop && showCoverClearly
        val panelTint by animateFloatAsState(
            targetValue = if (showingPlayer) 0f else 1f,
            animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
            label = "Player backdrop tint",
        )
        val queueTint by animateFloatAsState(
            targetValue = if (queueVisible) 1f else 0f,
            animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
            label = "Queue backdrop tint",
        )
        if (showBackdrop) {
            FrostedArtwork(track.artworkUrl, Modifier.matchParentSize(),
                offline = state.offline || downloadEntry?.status == DownloadStatus.COMPLETED,
                preserveTop = showCoverClearly,
                sharpLayerAlpha = { 1f - panelTint },
                sharpFadeStart = if (showCoverClearly) 0.48f else 0.43f,
                sharpFadeEnd = if (showCoverClearly) 0.68f else 0.72f)
            val base = colors.surface
            if (immersiveCover) {
                val scrimBase = artworkColors.surface
                Box(Modifier.matchParentSize().background(Brush.verticalGradient(
                    0f to Color.Black.copy(alpha = 0.56f * (1f - panelTint)),
                    0.10f to Color.Black.copy(alpha = 0.36f * (1f - panelTint)),
                    0.20f to Color.Transparent,
                    0.46f to Color.Transparent,
                    0.62f to scrimBase.copy(alpha = 0.48f * (1f - panelTint)),
                    0.82f to scrimBase.copy(alpha = 0.70f * (1f - panelTint)),
                    1f to scrimBase.copy(alpha = 0.80f * (1f - panelTint)),
                )))
                if (panelTint > 0f) {
                    Box(Modifier.matchParentSize().background(Brush.verticalGradient(
                        0f to base.copy(alpha = 0.80f * panelTint),
                        0.22f to base.copy(alpha = 0.72f * panelTint),
                        0.62f to base.copy(alpha = 0.84f * panelTint),
                        1f to base.copy(alpha = 0.92f * panelTint),
                    )))
                }
            } else {
                Box(Modifier.matchParentSize().background(Brush.verticalGradient(
                    0f to base.copy(alpha = 0.96f - 0.16f * panelTint),
                    0.22f to base.copy(alpha = 0.96f - 0.24f * panelTint),
                    0.62f to base.copy(alpha = 0.95f - 0.11f * panelTint),
                    1f to base.copy(alpha = 1f - 0.08f * panelTint),
                )))
            }
            if (queueTint > 0f) {
                Box(Modifier.matchParentSize().background(base.copy(alpha = 0.70f * queueTint)))
            }
        }
        val useImmersiveHeader = immersiveCover && showingPlayer
        val headerColor = if (useImmersiveHeader) Color.White else colors.onSurface
        val headerStyle = if (useImmersiveHeader) {
            MaterialTheme.typography.titleLarge.copy(
                shadow = Shadow(Color.Black.copy(alpha = 0.65f), Offset(0f, 1f), 10f)
            )
        } else MaterialTheme.typography.titleLarge
        Column(Modifier.fillMaxSize().then(swipeModifier(showingPlayer))
            .then(if (edgeToEdge) Modifier.statusBarsPadding() else Modifier)
            .padding(horizontal = 24.dp).navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(top = if (useImmersiveHeader) 4.dp else 0.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(if (useImmersiveHeader) 8.dp else 0.dp)) {
                if (!showingPlayer) BackIconButton(onClick = { panel = PlayerPanel.PLAYER }, description = "Back to player")
                else IconButton(
                    onClick = onClose,
                    colors = if (useImmersiveHeader) IconButtonDefaults.iconButtonColors(
                        containerColor = Color.Black.copy(alpha = 0.36f),
                        contentColor = Color.White,
                    ) else IconButtonDefaults.iconButtonColors(),
                ) { Icon(painterResource(R.drawable.ic_collapse), "Close now playing") }
                Text(when (panel) {
                    PlayerPanel.PLAYER -> "Now playing"
                    PlayerPanel.QUEUE -> if (state.shuffle) "Queue" else "Up next"
                    PlayerPanel.LYRICS -> "Lyrics"
                }, style = headerStyle, color = headerColor, modifier = Modifier.weight(1f))
                if (queueVisible && onSaveQueue != null && state.queue.isNotEmpty()) {
                    IconButton(onClick = onSaveQueue) {
                        Icon(painterResource(R.drawable.ic_add_playlist), "Save queue as playlist")
                    }
                }
                if (!showingPlayer) IconButton(onClick = onClose) { Icon(painterResource(R.drawable.ic_collapse), "Close now playing") }
            }
            if (queueVisible && state.queue.isNotEmpty()) {
                Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large,
                    color = if (state.autoplay) MaterialTheme.colorScheme.secondaryContainer
                        else MaterialTheme.colorScheme.surfaceContainer) {
                    Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text("Autoplay", style = MaterialTheme.typography.titleMedium)
                            Text(when {
                                state.downloadQueue -> "Unavailable for Downloads queues"
                                state.repeat != RepeatMode.OFF -> "Starts when Repeat is off"
                                else -> "Keep playing similar songs"
                            }, style = MaterialTheme.typography.bodySmall)
                        }
                        Switch(checked = state.autoplay && !state.downloadQueue, onCheckedChange = { onAutoplay() },
                            enabled = !state.downloadQueue,
                            modifier = Modifier.semantics { contentDescription = "Autoplay" })
                    }
                }
            }
            val panelTravel = with(LocalDensity.current) { 72.dp.roundToPx() }
            val spatial = MaterialTheme.motionScheme.fastSpatialSpec<IntOffset>()
            val effects = MaterialTheme.motionScheme.fastEffectsSpec<Float>()
            AnimatedContent(
                targetState = panel,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                transitionSpec = {
                    val direction = if (targetState == PlayerPanel.PLAYER) -1 else 1
                    (slideInVertically(spatial) { direction * panelTravel } + fadeIn(effects)) togetherWith
                        (slideOutVertically(spatial) { -direction * panelTravel } + fadeOut(effects))
                },
                label = "Player panel",
            ) { activePanel ->
                BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    val split = maxWidth >= 600.dp && maxWidth > maxHeight
                    if (activePanel != PlayerPanel.PLAYER) {
                        val panelContent: @Composable () -> Unit = {
                            if (activePanel == PlayerPanel.QUEUE) {
                                ReorderableQueue(state, onQueueItem, onMoveQueueItem, Modifier.fillMaxSize(), onRemoveQueueItem,
                                    onPullDown = { panel = PlayerPanel.PLAYER })
                            } else {
                                LyricsPanel(state, online, downloadEntry?.status == DownloadStatus.COMPLETED,
                                    onSeek, if (split) null else playbackControls)
                            }
                        }
                        if (split) {
                            Row(Modifier.widthIn(max = 1100.dp).fillMaxSize(),
                                horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                                Column(Modifier.weight(0.85f).fillMaxHeight(),
                                    horizontalAlignment = Alignment.CenterHorizontally) {
                                    BoxWithConstraints(Modifier.fillMaxWidth().weight(1f).padding(bottom = 8.dp),
                                        contentAlignment = Alignment.Center) {
                                        val coverSize = minOf(maxWidth, maxHeight, 280.dp)
                                        if (coverSize >= 48.dp) {
                                            Artwork(track.artworkUrl, Modifier.size(coverSize), state.offline,
                                                large = true, cornerRadius = 24.dp)
                                        }
                                    }
                                    Text(track.title, style = MaterialTheme.typography.titleMedium,
                                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    if (track.artist.isNotBlank()) {
                                        Text(track.artist, style = MaterialTheme.typography.bodyMedium,
                                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    playbackControls(true)
                                }
                                Box(Modifier.weight(1.15f).fillMaxHeight()) { panelContent() }
                            }
                        } else panelContent()
                    } else {
                        val titleLines = if (maxHeight < 380.dp) 1 else 2
                        val compact = maxHeight < 470.dp || maxWidth < 300.dp || LocalDensity.current.fontScale >= 1.3f
                        val wide = split
                        val tallTablet = maxWidth >= 600.dp && !split
                        val artwork: @Composable (Modifier) -> Unit = { modifier ->
                            BoxWithConstraints(modifier.padding(vertical = 4.dp).then(swipe),
                                contentAlignment = Alignment.Center) {
                                val artworkSize = minOf(maxWidth, maxHeight, 420.dp)
                                if (artworkSize >= 48.dp && (!showBackdrop || !showCoverClearly || wide)) {
                                    Artwork(track.artworkUrl, Modifier.size(artworkSize).then(swipeLayer), state.offline || downloadEntry?.status == DownloadStatus.COMPLETED, large = true,
                                        cornerRadius = 28.dp)
                                }
                            }
                        }
                        val controls: @Composable () -> Unit = {
                            Column(Modifier.fillMaxWidth().then(swipe).then(swipeLayer)
                                .padding(top = 12.dp, bottom = 4.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(track.title, style = if (compact) type.condensedPlayerTitle else type.expandedTrackTitle,
                                    maxLines = titleLines, overflow = TextOverflow.Ellipsis)
                                if (track.artist.isNotBlank()) {
                                    val opensArtist = onArtist != null
                                    Text(track.artist, style = MaterialTheme.typography.titleMedium, maxLines = 1,
                                        modifier = if (opensArtist) Modifier.clickable(
                                            onClickLabel = "Open artist page", onClick = { onArtist?.invoke(track.artist) }
                                        ).heightIn(min = 32.dp).wrapContentHeight(Alignment.CenterVertically) else Modifier,
                                        overflow = TextOverflow.Ellipsis,
                                        color = if (opensArtist) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.onSurfaceVariant)
                                }

                                if (state.resolving || state.buffering) {
                                    Row(verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        LoadingIndicator(Modifier.size(24.dp))
                                        Text("Loading your music", style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                                state.error?.let {
                                    Text(it, color = MaterialTheme.colorScheme.error)
                                    TextButton(onClick = onRetry) { Text("Retry playback") }
                                }
                            }
                            playbackControls(compact)
                            Column(
                                Modifier.widthIn(max = 420.dp).fillMaxWidth()
                                    .padding(top = if (compact) 4.dp else 12.dp, bottom = 4.dp),
                                verticalArrangement = Arrangement.spacedBy(if (compact) 0.dp else 4.dp),
                            ) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    val outer = 24.dp
                                    val inner = 8.dp
                                    val leading = RoundedCornerShape(outer, inner, inner, outer)
                                    val trailing = RoundedCornerShape(inner, outer, outer, inner)
                                    val action = Modifier.weight(1f).heightIn(min = 48.dp)
                                    val actionPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
                                val actionColors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = if (translucent) 0.72f else 1f),
                                )
                                    FilledTonalButton(onClick = { panel = PlayerPanel.QUEUE }, action, shape = leading,
                                        colors = actionColors, contentPadding = actionPadding) {
                                        Text("Queue")
                                    }
                                    FilledTonalButton(onClick = { panel = PlayerPanel.LYRICS }, action,
                                        shape = if (onStartRadio == null) trailing else RoundedCornerShape(inner),
                                        colors = actionColors, contentPadding = actionPadding) {
                                        Text("Lyrics")
                                    }
                                    if (onStartRadio != null) {
                                        FilledTonalButton(onClick = onStartRadio, modifier = action
                                            .clearAndSetSemantics {
                                                contentDescription = "Start radio"
                                                role = androidx.compose.ui.semantics.Role.Button
                                                onClick { onStartRadio(); true }
                                            }, shape = trailing, colors = actionColors, contentPadding = actionPadding) {
                                            Text("Radio")
                                        }
                                    }
                                }
                                Row(
                                    Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceEvenly,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    val downloaded = downloadEntry?.status == DownloadStatus.COMPLETED
                                    val downloading = downloadEntry?.active == true
                                    val downloadLabel = when {
                                        downloaded -> "Downloaded"
                                        downloading -> "Downloading"
                                        else -> "Download"
                                    }
                                    IconButton(onClick = onDownload, enabled = !downloaded && !downloading,
                                        modifier = Modifier.semantics { contentDescription = downloadLabel }) {
                                        if (downloading) DownloadProgressRing(downloadEntry?.percent?.div(100f))
                                        else Icon(painterResource(if (downloaded) R.drawable.ic_download_done else R.drawable.ic_download), null,
                                            tint = if (downloaded) MaterialTheme.colorScheme.primary else LocalContentColor.current)
                                    }
                                    IconButton(onClick = onAddToPlaylist) {
                                        Icon(painterResource(R.drawable.ic_add_playlist), "Add to playlist")
                                    }
                                    IconToggleButton(checked = favorite, onCheckedChange = { onFavorite() }) {
                                        Icon(painterResource(R.drawable.ic_heart),
                                            if (favorite) "Remove local favorite" else "Save to local favorites",
                                            tint = if (favorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                        val playerBody: @Composable () -> Unit = {
                            if (wide) {
                                Row(Modifier.widthIn(max = 1100.dp).fillMaxSize(),
                                    horizontalArrangement = Arrangement.spacedBy(24.dp),
                                    verticalAlignment = Alignment.CenterVertically) {
                                    artwork(Modifier.weight(1f).fillMaxHeight())
                                    Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()),
                                        verticalArrangement = Arrangement.Center,
                                        horizontalAlignment = Alignment.CenterHorizontally) {
                                        controls()
                                    }
                                }
                            } else {
                                Column(Modifier.widthIn(max = 520.dp).fillMaxSize(), verticalArrangement = Arrangement.Center,
                                    horizontalAlignment = Alignment.CenterHorizontally) {
                                    artwork(Modifier.fillMaxWidth().weight(1f, fill = !tallTablet))
                                    controls()
                                }
                            }
                        }
                        if (immersiveCover) {
                            MaterialTheme(colorScheme = artworkColors) {
                                CompositionLocalProvider(LocalContentColor provides artworkColors.onSurface) {
                                    playerBody()
                                }
                            }
                        } else playerBody()
                    }
                }
            }

        }
    }
}

@Composable
private fun PlayerPlaybackControls(
    state: PlaybackState,
    onSeek: (Long) -> Unit,
    onToggle: () -> Unit,
    skipPrevious: () -> Unit,
    skipNext: () -> Unit,
    onShuffle: () -> Unit,
    onRepeat: () -> Unit,
    compact: Boolean,
) {
    val track = state.track ?: return
    val type = LocalMusicTypeStyles.current
    val motionScale = rememberCoroutineScope().coroutineContext[MotionDurationScale]
    var scrub by remember(track.id) { mutableStateOf<Float?>(null) }
    val morph = remember { Morph(MaterialShapes.Cookie4Sided, MaterialShapes.Circle) }
    val progress by animateFloatAsState(if (state.playing) 0f else 1f, MaterialTheme.motionScheme.fastSpatialSpec(), label = "Playback shape")
    val buttonShape = remember(progress) { GenericShape { size, _ ->
        val path = morph.toPath(progress.coerceIn(0f, 1f))
        path.transform(Matrix().apply { scale(size.width, size.height) }); addPath(path)
    } }
    val maximum = state.durationMs.coerceAtLeast(1).toFloat()
    val position = (scrub ?: state.positionMs.toFloat()).coerceIn(0f, maximum)
    val sliderState = remember(track.id, maximum) { SliderState(position, trackRange = 0f..maximum) }
    SideEffect { sliderState.value = position }
    val activeColor = MaterialTheme.colorScheme.primary
    val translucent = LocalMusicAppearance.current.translucent
    val trackColor = if (translucent) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.27f)
        else MaterialTheme.colorScheme.secondaryContainer
    Column {
        Slider(state = sliderState, onValueChange = { scrub = it }, onValueChangeFinished = { scrub?.let { onSeek(it.toLong()) }; scrub = null },
            enabled = state.durationMs > 0 && state.connected,
            colors = SliderDefaults.colors(thumbColor = activeColor),
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Song position" },
            track = {
                val moving = state.playing && !state.buffering && scrub == null && motionScale?.scaleFactor != 0f
                val amplitude = animateFloatAsState(
                    if (moving) 0.65f else 0f,
                    MaterialTheme.motionScheme.fastEffectsSpec(),
                    label = "Seek wave amplitude",
                )
                LinearWavyProgressIndicator(
                    progress = { (sliderState.value / maximum).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth().height(16.dp).clearAndSetSemantics {},
                    color = activeColor,
                    trackColor = trackColor,
                    amplitude = { amplitude.value },
                    wavelength = 32.dp,
                    waveSpeed = if (moving) 32.dp else 0.dp,
                )
            })
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(time(position.toLong()), style = type.playbackTime)
            Text(time(state.durationMs), style = type.playbackTime)
        }
    }
    BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 8.dp)) {
        val mainButtonSize = (maxWidth - 192.dp).coerceIn(48.dp, if (compact) 64.dp else 80.dp)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceEvenly) {
            FilledTonalIconToggleButton(
                checked = state.shuffle, onCheckedChange = { onShuffle() },
                enabled = state.connected && state.queueSize > 1,
            ) { Icon(painterResource(R.drawable.ic_shuffle), "Shuffle") }
            IconButton(onClick = skipPrevious, enabled = state.canPrevious, modifier = Modifier.size(48.dp),
                colors = IconButtonDefaults.iconButtonColors(containerColor = if (translucent)
                    MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f) else androidx.compose.ui.graphics.Color.Transparent)) {
                Icon(painterResource(R.drawable.ic_previous), "Previous", Modifier.size(32.dp))
            }
            Surface(onClick = onToggle, enabled = state.connected && !state.resolving && state.error == null,
                shape = buttonShape, color = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.size(mainButtonSize).semantics { contentDescription = if (state.playing) "Pause" else "Play" }) {
                Box(contentAlignment = Alignment.Center) {
                    Crossfade(targetState = state.playing,
                        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
                        label = "Playback icon") { playing ->
                        Icon(painterResource(if (playing) R.drawable.ic_pause else R.drawable.ic_play),
                            null, Modifier.size(40.dp))
                    }
                }
            }
            IconButton(onClick = skipNext, enabled = state.canNext, modifier = Modifier.size(48.dp),
                colors = IconButtonDefaults.iconButtonColors(containerColor = if (translucent)
                    MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f) else androidx.compose.ui.graphics.Color.Transparent)) {
                Icon(painterResource(R.drawable.ic_next), "Next", Modifier.size(32.dp))
            }
            val repeatLabel = when (state.repeat) {
                RepeatMode.OFF -> "Repeat off"
                RepeatMode.ALL -> "Repeat queue"
                RepeatMode.ONE -> "Repeat song"
            }
            FilledTonalIconButton(
                onClick = onRepeat, enabled = state.connected && state.queueSize > 0,
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = if (state.repeat == RepeatMode.OFF) MaterialTheme.colorScheme.secondaryContainer
                        else MaterialTheme.colorScheme.primaryContainer,
                    contentColor = if (state.repeat == RepeatMode.OFF) MaterialTheme.colorScheme.onSecondaryContainer
                        else MaterialTheme.colorScheme.onPrimaryContainer,
                ),
            ) {
                Icon(painterResource(if (state.repeat == RepeatMode.ONE) R.drawable.ic_repeat_one else R.drawable.ic_repeat), repeatLabel)
            }
        }
    }
}

private fun time(ms: Long): String = "%d:%02d".format(ms.coerceAtLeast(0) / 60000, ms.coerceAtLeast(0) / 1000 % 60)
