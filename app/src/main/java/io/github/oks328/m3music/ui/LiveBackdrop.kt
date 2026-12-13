package io.github.oks328.m3music.ui

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeInputScale
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect

internal fun Modifier.frostedBackdrop(
    state: HazeState?,
    shape: Shape,
    tint: Color,
    strongerFrost: Boolean = false,
): Modifier {
    if (state == null) return this
    return clip(shape).hazeEffect(
        state = state,
        style = HazeStyle(
            backgroundColor = tint,
            tint = HazeTint(tint.copy(alpha = if (strongerFrost) 0.78f else 0.65f)),
            fallbackTint = HazeTint(tint.copy(alpha = 0.96f)),
            blurRadius = if (strongerFrost) 42.dp else 28.dp,
            noiseFactor = 0f,
        ),
    ) {
        // Blur only needs low-frequency detail. Keep the controls at full resolution.
        inputScale = HazeInputScale.Fixed(0.5f)
    }
}
