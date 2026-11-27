package com.example.pulse.ui.components

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.ui.theme.LocalIsDarkTheme

/**
 * Monochrome Blurred Album Art Backdrop Component.
 * Adapts seamlessly between OLED Black and Pure White monochrome backgrounds.
 */
@Composable
fun DynamicBlurredBackdrop(
    albumArtUri: String?,
    isPlaying: Boolean,
    trackTitle: String,
    modifier: Modifier = Modifier
) {
    val isDarkTheme = LocalIsDarkTheme.current
    val baseBg = MaterialTheme.colorScheme.background

    val infiniteTransition = rememberInfiniteTransition(label = "BackdropPulse")
    val backdropScale by infiniteTransition.animateFloat(
        initialValue = 1.18f,
        targetValue = if (isPlaying) 1.28f else 1.18f,
        animationSpec = infiniteRepeatable(
            animation = tween(8000, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "BackdropScale"
    )

    val monochromeFilter = remember {
        ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) })
    }

    val ambientColors = remember(isDarkTheme, trackTitle) {
        if (isDarkTheme) {
            listOf(Color(0xFF262626), Color(0xFF141414))
        } else {
            listOf(Color(0xFFE5E5EA), Color(0xFFF2F2F7))
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(baseBg)
            .testTag("dynamic_blurred_backdrop")
    ) {
        Crossfade(
            targetState = albumArtUri,
            animationSpec = tween(600, easing = FastOutSlowInEasing),
            label = "BackdropCrossfade",
            modifier = Modifier.fillMaxSize()
        ) { artUri ->
            if (!artUri.isNullOrBlank()) {
                AsyncImage(
                    model = artUri,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    colorFilter = monochromeFilter,
                    modifier = Modifier
                        .fillMaxSize()
                        .scale(backdropScale)
                        .alpha(if (isDarkTheme) 0.55f else 0.16f)
                        .blur(
                            radius = 72.dp,
                            edgeTreatment = BlurredEdgeTreatment.Unbounded
                        )
                )
            } else {
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .scale(backdropScale)
                        .blur(
                            radius = 80.dp,
                            edgeTreatment = BlurredEdgeTreatment.Unbounded
                        )
                ) {
                    val width = size.width
                    val height = size.height

                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                ambientColors[0].copy(alpha = 0.45f),
                                Color.Transparent
                            ),
                            center = Offset(width * 0.35f, height * 0.25f),
                            radius = width * 0.8f
                        ),
                        radius = width * 0.75f,
                        center = Offset(width * 0.35f, height * 0.25f)
                    )

                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                ambientColors[1].copy(alpha = 0.35f),
                                Color.Transparent
                            ),
                            center = Offset(width * 0.75f, height * 0.7f),
                            radius = width * 0.9f
                        ),
                        radius = width * 0.8f,
                        center = Offset(width * 0.75f, height * 0.7f)
                    )
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.0f to baseBg.copy(alpha = 0.80f),
                        0.30f to baseBg.copy(alpha = 0.55f),
                        0.65f to baseBg.copy(alpha = 0.74f),
                        1.0f to baseBg.copy(alpha = 0.96f)
                    )
                )
        )
    }
}
