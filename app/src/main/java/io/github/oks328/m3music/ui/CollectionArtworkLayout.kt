package io.github.oks328.m3music.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import io.github.oks328.m3music.ui.theme.LocalMusicAppearance

internal data class CollectionArtwork(val url: String, val offline: Boolean, val list: LazyListState)
internal val LocalCollectionArtwork = staticCompositionLocalOf<MutableState<CollectionArtwork?>?> { null }

@Composable
internal fun CollectionArtworkLayout(
    artworkUrl: String?,
    modifier: Modifier,
    listState: LazyListState,
    offline: Boolean = false,
    content: @Composable (Modifier) -> Unit,
) {
    val target = LocalCollectionArtwork.current
    val enabled = LocalMusicAppearance.current.translucent
    DisposableEffect(target, enabled, artworkUrl, offline, listState) {
        val artwork = if (enabled && !artworkUrl.isNullOrBlank()) CollectionArtwork(artworkUrl, offline, listState) else null
        if (artwork != null) target?.value = artwork
        onDispose { if (artwork != null && target?.value === artwork) target.value = null }
    }
    content(modifier)
}

@Composable
internal fun CollectionArtworkBackdrop(artwork: CollectionArtwork, modifier: Modifier = Modifier) {
    BoxWithConstraints(modifier.clipToBounds()) {
        val height = (maxWidth * 0.85f).coerceIn(280.dp, 540.dp)
        val heightPx = with(LocalDensity.current) { height.toPx() }
        Box(Modifier.fillMaxWidth().height(height).graphicsLayer {
            val collapse = if (artwork.list.firstVisibleItemIndex > 0) 1f
                else (artwork.list.firstVisibleItemScrollOffset / heightPx).coerceIn(0f, 1f)
            translationY = -heightPx * collapse * 0.42f
            alpha = 1f - ((collapse - 0.15f) / 0.85f).coerceIn(0f, 1f)
        }) {
            FrostedArtwork(
                artwork.url, Modifier.fillMaxSize(), offline = artwork.offline, preserveTop = true,
                sharpFadeStart = 0.65f, sharpFadeEnd = 0.94f,
            )
            val surface = MaterialTheme.colorScheme.surface
            Box(Modifier.matchParentSize().background(Brush.verticalGradient(
                0f to surface.copy(alpha = 0.82f),
                0.18f to surface.copy(alpha = 0.24f),
                0.66f to surface.copy(alpha = 0.08f),
                0.96f to surface.copy(alpha = 0.94f),
                1f to surface,
            )))
        }
    }
}
