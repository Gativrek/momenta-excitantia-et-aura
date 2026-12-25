package io.github.gativrek.momenta.pc.ui

import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.draw
import io.github.gativrek.momenta.ui.theme.ThemeSpec
import io.github.gativrek.momenta.ui.theme.themeBackdrop
import kotlinx.coroutines.delay
import kotlin.math.ceil

/**
 * The phone's backdrop, drawn once and kept as a picture: the window is drawn by the processor,
 * and gradients over all of it are most of the work. Only while a Moment hits is it drawn anew.
 */
@Composable
fun Backdrop(
    spec: ThemeSpec,
    modifier: Modifier,
    glow: () -> Float,
) {
    val reacting by remember(glow) { derivedStateOf { glow() > 0f } }
    var seconds by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(reacting) {
        if (!reacting) return@LaunchedEffect
        val start = System.nanoTime()
        while (true) {
            seconds = (System.nanoTime() - start) / 1e9f
            delay(BREATH_MS)
        }
    }
    Spacer(
        modifier
            .drawWithCache {
                var picture: ImageBitmap? = null
                onDrawWithContent {
                    if (glow() > 0f) {
                        drawContent()
                        return@onDrawWithContent
                    }
                    val kept =
                        picture ?: ImageBitmap(
                            ceil(size.width).toInt().coerceAtLeast(1),
                            ceil(size.height).toInt().coerceAtLeast(1),
                        ).also {
                            draw(this, layoutDirection, Canvas(it), size) { this@onDrawWithContent.drawContent() }
                            picture = it
                        }
                    drawImage(kept)
                }
            }.themeBackdrop(spec, glow) { seconds },
    )
}

/** The breathing is slow: 15 times a second is smooth enough. */
private const val BREATH_MS = 66L
