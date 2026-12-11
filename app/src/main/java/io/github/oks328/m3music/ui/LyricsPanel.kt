@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package io.github.oks328.m3music.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.oks328.m3music.music.LyricsRepository
import io.github.oks328.m3music.music.TrackLyrics
import io.github.oks328.m3music.playback.PlaybackState
import io.github.oks328.m3music.ui.theme.LocalMusicTypeStyles
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private enum class LyricsStatus { LOADING, READY, OFFLINE, UNAVAILABLE, FAILED }

@Composable
internal fun LyricsPanel(
    state: PlaybackState,
    online: Boolean,
    downloaded: Boolean,
    onSeek: (Long) -> Unit,
    playbackControls: (@Composable (Boolean) -> Unit)?,
) {
    val track = state.track ?: return
    val context = LocalContext.current
    val cacheDir = if (downloaded) context.filesDir else context.cacheDir
    val repository = remember(cacheDir) { LyricsRepository(File(cacheDir, "lyrics"), persistent = downloaded) }
    var lyrics by remember(track.id) { mutableStateOf<TrackLyrics?>(null) }
    var status by remember(track.id) { mutableStateOf(LyricsStatus.LOADING) }
    var retry by remember(track.id) { mutableIntStateOf(0) }
    LaunchedEffect(track.id, online, downloaded, retry) {
        if (lyrics != null) return@LaunchedEffect
        status = LyricsStatus.LOADING
        try {
            lyrics = withContext(Dispatchers.IO) {
                repository.cached(track)
                    ?: (if (downloaded) repository.restoreCached(track, File(context.cacheDir, "lyrics")) else null)
                    ?: if (online) repository.fetch(track) else null
            }
            status = when {
                lyrics != null -> LyricsStatus.READY
                !online -> LyricsStatus.OFFLINE
                else -> LyricsStatus.UNAVAILABLE
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            status = LyricsStatus.FAILED
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val compact = maxHeight < 470.dp || LocalDensity.current.fontScale >= 1.3f
        Column(Modifier.fillMaxSize().padding(bottom = if (playbackControls == null) 0.dp else if (compact) 16.dp else 24.dp)) {
            if (playbackControls != null) {
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Artwork(track.artworkUrl, Modifier.size(if (compact) 40.dp else 48.dp), state.offline, cornerRadius = 12.dp)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(track.title, style = MaterialTheme.typography.titleMedium,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (track.artist.isNotBlank()) {
                            Text(track.artist, style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                when (status) {
                    LyricsStatus.LOADING -> LoadingIndicator()
                    LyricsStatus.READY -> lyrics?.let {
                        key(track.id) { LyricsBody(it, state.positionMs, state.connected, onSeek) }
                    }
                    else -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(when (status) {
                            LyricsStatus.OFFLINE -> "Lyrics are unavailable offline until they have been saved for this song."
                            LyricsStatus.FAILED -> "Couldn’t load lyrics."
                            else -> "Lyrics aren’t available for this song."
                        }, textAlign = TextAlign.Center)
                        if (status == LyricsStatus.FAILED) TextButton(onClick = { retry++ }) { Text("Retry") }
                    }
                }
            }
            playbackControls?.invoke(compact)
        }
    }
}

@Composable
private fun LyricsBody(lyrics: TrackLyrics, positionMs: Long, canSeek: Boolean, onSeek: (Long) -> Unit) {
    val type = LocalMusicTypeStyles.current
    if (lyrics.lines.isEmpty()) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(vertical = 20.dp)) {
            item { Text(lyrics.plain, style = MaterialTheme.typography.bodyLarge) }
            item { LyricsCredit() }
        }
        return
    }

    val scroll = rememberLazyListState()
    val active = lyrics.activeLine(positionMs)
    var follow by remember { mutableStateOf(true) }
    val motionScale = rememberCoroutineScope().coroutineContext[MotionDurationScale]
    LaunchedEffect(scroll) {
        scroll.interactionSource.interactions.collect {
            if (it is DragInteraction.Start) follow = false
        }
    }
    Column(Modifier.fillMaxSize()) {
        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
            val anchor = (maxHeight * 0.26f).coerceAtMost(132.dp)
            val anchorPx = with(LocalDensity.current) { anchor.roundToPx() }
            LaunchedEffect(active, follow, anchorPx) {
                if (follow && active >= 0) {
                    if (motionScale?.scaleFactor == 0f) scroll.scrollToItem(active, -anchorPx)
                    else scroll.animateScrollToItem(active, -anchorPx)
                }
            }
            LazyColumn(
                state = scroll,
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                contentPadding = PaddingValues(top = 12.dp, bottom = if (follow) (maxHeight - anchor - 72.dp).coerceAtLeast(16.dp) else 16.dp),
            ) {
                items(lyrics.lines, key = { it.timeMs }) { line ->
                    if (line.text.isBlank()) {
                        Spacer(Modifier.height(16.dp))
                    } else {
                        val highlighted = lyrics.lines.getOrNull(active)?.timeMs == line.timeMs
                        val scheme = MaterialTheme.colorScheme
                        val effects = MaterialTheme.motionScheme.fastEffectsSpec<androidx.compose.ui.graphics.Color>()
                        val background by animateColorAsState(
                            if (highlighted) scheme.primaryContainer else scheme.primaryContainer.copy(alpha = 0f),
                            effects, label = "Lyric highlight",
                        )
                        val foreground by animateColorAsState(
                            if (highlighted) scheme.onPrimaryContainer else scheme.onSurfaceVariant,
                            effects, label = "Lyric text color",
                        )
                        Text(
                            line.text,
                            Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large).background(background)
                                .semantics { selected = highlighted }
                                .clickable(enabled = canSeek, onClickLabel = "Seek to line") {
                                    onSeek(line.timeMs)
                                    follow = true
                                }.heightIn(min = 48.dp).padding(horizontal = 16.dp, vertical = 12.dp),
                            style = if (highlighted) type.activeLyricLine else type.lyricLine,
                            color = foreground,
                        )
                    }
                }
                item { LyricsCredit() }
            }
        }
        if (!follow) {
            FilledTonalButton(onClick = { follow = true }, Modifier.align(Alignment.CenterHorizontally)) {
                Text("Follow song")
            }
        }
    }
}

@Composable
private fun LyricsCredit() {
    Text(
        "Lyrics from LRCLIB",
        Modifier.padding(horizontal = 16.dp, vertical = 16.dp),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}
