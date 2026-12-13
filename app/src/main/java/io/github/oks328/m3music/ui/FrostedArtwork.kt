package io.github.oks328.m3music.ui

import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp

@Composable
internal fun FrostedArtwork(
    artworkUrl: String?,
    modifier: Modifier,
    offline: Boolean,
    preserveTop: Boolean,
    large: Boolean = true,
    sharpLayerAlpha: () -> Float = { 1f },
    sharpFadeStart: Float = 0.43f,
    sharpFadeEnd: Float = 0.72f,
) {
    val canBlur = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    Box(modifier) {
        Artwork(artworkUrl, Modifier.fillMaxSize().then(if (canBlur) Modifier.blur(28.dp) else Modifier),
            offline = offline, large = large, cornerRadius = 0.dp)
        if (canBlur && preserveTop) {
            Artwork(artworkUrl, Modifier.matchParentSize()
                .graphicsLayer {
                    alpha = sharpLayerAlpha()
                    compositingStrategy = CompositingStrategy.Offscreen
                }
                .drawWithContent {
                    drawContent()
                    drawRect(Brush.verticalGradient(
                        0f to Color.Black,
                        sharpFadeStart to Color.Black,
                        sharpFadeEnd to Color.Transparent,
                    ), blendMode = BlendMode.DstIn)
                }, offline = offline, large = large, cornerRadius = 0.dp)
        }
    }
}

@Composable
internal fun frostedEdge(): BorderStroke =
    BorderStroke(1.dp, Brush.verticalGradient(listOf(
        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.14f),
        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.05f),
    )))
