package io.github.gativrek.momenta.pc.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import kotlinx.coroutines.delay
import java.io.File

/** A disc with a hole through it: what's behind shows in the middle. */
private object DiscShape : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline {
        val r = size.minDimension / 2
        val c = Rect(0f, 0f, size.width, size.height).center
        return Outline.Generic(
            Path().apply {
                fillType = PathFillType.EvenOdd
                addOval(Rect(c, r))
                addOval(Rect(c, r * HOLE))
            },
        )
    }
}

/** The cover as a CD. While music plays it takes a turn now and then; paused, it rests where it is. */
@Composable
fun Disc(
    file: File?,
    playing: Boolean,
    size: Dp,
    modifier: Modifier = Modifier,
) {
    val angle = remember { Animatable(0f) }
    LaunchedEffect(playing) {
        if (!playing) return@LaunchedEffect
        // Finish a turn that a pause cut short.
        if (angle.value % 360f != 0f) angle.animateTo(360f, tween(TURN_MS / 2, easing = Turn))
        while (true) {
            angle.snapTo(0f)
            angle.animateTo(360f, tween(TURN_MS, easing = Turn))
            delay(REST_MS)
        }
    }
    val accent = MaterialTheme.colorScheme.primary
    Box(
        modifier =
            modifier
                .size(size)
                .graphicsLayer { rotationZ = angle.value }
                .clip(DiscShape)
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .drawWithContent {
                    drawContent()
                    val r = this.size.minDimension / 2
                    // Light caught on opposite sides, as on a real disc; it is what shows the turn on plain covers.
                    drawCircle(
                        Brush.sweepGradient(
                            0f to Color.Transparent,
                            0.08f to Color.White.copy(alpha = SHEEN),
                            0.16f to Color.Transparent,
                            0.5f to Color.Transparent,
                            0.58f to Color.White.copy(alpha = SHEEN),
                            0.66f to Color.Transparent,
                        ),
                    )
                    drawCircle(Color.Black.copy(alpha = 0.35f), r * CLAMP, style = Stroke(r * 0.02f))
                    drawCircle(accent, r * (HOLE + 0.015f), style = Stroke(r * 0.03f))
                    drawCircle(accent, r * 0.985f, style = Stroke(r * 0.03f))
                },
        contentAlignment = Alignment.Center,
    ) {
        val picture = cover(file, large = true)
        if (picture != null) {
            Image(
                picture,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Icon(
                icon("nav_songs"),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier =
                    Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = size * 0.08f)
                        .size(size / 4),
            )
        }
    }
}

private const val HOLE = 0.2f
private const val CLAMP = 0.32f
private const val SHEEN = 0.22f
private const val TURN_MS = 3_200
private const val REST_MS = 9_000L
private val Turn = CubicBezierEasing(0.45f, 0f, 0.2f, 1f)
