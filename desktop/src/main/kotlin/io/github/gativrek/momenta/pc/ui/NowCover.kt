package io.github.gativrek.momenta.pc.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.gativrek.momenta.ui.theme.Edge
import io.github.gativrek.momenta.ui.theme.LocalThemeSpec
import java.io.File

/** The cover of the song that's playing, all of it: a wide or tall one keeps its shape within [side]. */
@Composable
fun NowCover(
    file: File?,
    side: Dp,
) {
    Box(Modifier.size(side), contentAlignment = Alignment.Center) {
        val picture = cover(file, large = true)
        if (picture == null) {
            Artwork(null, side)
            return@Box
        }
        val sharp = LocalThemeSpec.current.edge == Edge.Sharp
        val longest = maxOf(picture.width, picture.height).toFloat()
        Image(
            picture,
            contentDescription = null,
            contentScale = ContentScale.FillBounds,
            modifier =
                Modifier
                    .size(side * (picture.width / longest), side * (picture.height / longest))
                    .clip(if (sharp) CutCornerShape(8.dp) else RoundedCornerShape(8.dp)),
        )
    }
}
