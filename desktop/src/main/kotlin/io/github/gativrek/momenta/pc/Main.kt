package io.github.gativrek.momenta.pc

import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import io.github.gativrek.momenta.pc.ui.App
import io.github.gativrek.momenta.pc.ui.Keys
import io.github.gativrek.momenta.ui.theme.ThemeSpec
import io.github.gativrek.momenta.ui.theme.colorSchemeFor
import io.github.gativrek.momenta.ui.theme.drawLogo
import java.awt.Dimension
import java.io.File
import java.io.RandomAccessFile
import javax.swing.JOptionPane
import javax.swing.UIManager
import kotlin.system.exitProcess

/** The logo on the theme's background, for the window and the taskbar. */
internal class LogoPainter(
    private val theme: ThemeSpec,
) : Painter() {
    private val colors = colorSchemeFor(theme)
    override val intrinsicSize = Size(256f, 256f)

    override fun DrawScope.onDraw() {
        val side = size.minDimension
        drawRoundRect(theme.background, cornerRadius = CornerRadius(side * 0.2f))
        // The logo's canvas has a wide margin for Android's icon shapes: cut most of it off.
        translate(-side * (ZOOM - 1) / 2, -side * (ZOOM - 1) / 2) {
            drawLogo(side * ZOOM, colors.primary, colors.onBackground)
        }
    }

    private companion object {
        const val ZOOM = 1.6f
    }
}

fun main() {
    UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName())
    val home = File(System.getenv("LOCALAPPDATA") ?: System.getProperty("user.home"), "Momenta")
    home.mkdirs()
    // One at a time: two would write into the same listening file.
    val lock = RandomAccessFile(File(home, "lock"), "rw").channel.tryLock()
    if (lock == null) {
        JOptionPane.showMessageDialog(null, "Momenta is already open.", "Momenta", JOptionPane.INFORMATION_MESSAGE)
        exitProcess(0)
    }
    val ffmpeg = File(System.getProperty("compose.application.resources.dir"), "ffmpeg/ffmpeg.exe")
    val momenta = MomentaPc(home, FfmpegDecoder(ffmpeg), SoundCard())
    // Signing out of Windows doesn't close the window first.
    val closing = Thread { momenta.close() }
    Runtime.getRuntime().addShutdownHook(closing)
    val covers = Covers(ffmpeg, File(home, "covers"))
    val keys = Keys(momenta.player)
    application {
        Window(
            onCloseRequest = ::exitApplication,
            title = "Momenta",
            onPreviewKeyEvent = keys::handle,
            icon = remember { LogoPainter(ThemeSpec.Default) },
            state = rememberWindowState(size = DpSize(1280.dp, 800.dp)),
        ) {
            remember { window.minimumSize = Dimension(820, 600) }
            App(momenta, covers, keys)
        }
    }
    exitProcess(0)
}
