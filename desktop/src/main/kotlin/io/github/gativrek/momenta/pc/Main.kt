package io.github.gativrek.momenta.pc

import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import io.github.gativrek.momenta.pc.ui.Place
import io.github.gativrek.momenta.ui.theme.ThemeSpec
import io.github.gativrek.momenta.ui.theme.colorSchemeFor
import io.github.gativrek.momenta.ui.theme.drawLogo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.awt.Dimension
import java.io.File
import java.io.RandomAccessFile
import javax.swing.JOptionPane
import javax.swing.SwingUtilities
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
    val door = Door(File(home, "door"))
    if (lock == null) {
        // Most likely in the tray: have that one show its window.
        if (!door.knock()) {
            JOptionPane.showMessageDialog(null, "Momenta is already open.", "Momenta", JOptionPane.INFORMATION_MESSAGE)
        }
        exitProcess(0)
    }
    val ffmpeg = File(System.getProperty("compose.application.resources.dir"), "ffmpeg/ffmpeg.exe")
    val momenta = MomentaPc(home, FfmpegDecoder(ffmpeg), SoundCard())
    // Signing out of Windows doesn't close the window first.
    val closing = Thread { momenta.close() }
    Runtime.getRuntime().addShutdownHook(closing)
    val covers = Covers(ffmpeg, File(home, "covers"))
    val keys = Keys(momenta.player)
    val place = Place()
    // Packaging opens the app once, to learn which classes a start needs (see :desktop:startupCache).
    val closeAfter = System.getProperty("momenta.closeAfterMs")?.toLongOrNull()
    application {
        var open by remember { mutableStateOf(true) }
        var asked by remember { mutableStateOf(0) }
        val size = rememberWindowState(size = DpSize(1280.dp, 800.dp))
        val show = {
            size.isMinimized = false
            open = true
            asked++
        }
        val tray =
            remember {
                // Drawn here, once: the tray wants a picture.
                Tray.add(LogoPainter(ThemeSpec.Default), onOpen = { show() }, onExit = ::exitApplication)
            }
        LaunchedEffect(Unit) {
            door.answer { SwingUtilities.invokeLater { show() } }
            if (closeAfter == null) awaitCancellation() // Without a window, this is what keeps the app going.
            delay(closeAfter)
            exitApplication()
        }
        DisposableEffect(Unit) { onDispose { tray?.remove() } }
        LaunchedEffect(open) {
            momenta.windowOpen(open)
            if (!open) {
                // The window is gone, and with it most of what was in memory.
                covers.forget()
                delay(1_000)
                withContext(Dispatchers.IO) { System.gc() }
            }
        }
        if (open) {
            Window(
                // Music goes on in the tray; its menu is the way out. With nothing playing, or no tray, this is the end.
                onCloseRequest = {
                    if (tray != null && momenta.player.state.value.playing) open = false else exitApplication()
                },
                title = "Momenta",
                onPreviewKeyEvent = keys::handle,
                icon = remember { LogoPainter(ThemeSpec.Default) },
                state = size,
            ) {
                remember { window.minimumSize = Dimension(820, 600) }
                LaunchedEffect(asked) {
                    if (asked == 0) return@LaunchedEffect
                    // Windows only lets the app in use raise a window; staying on top for a moment gets around that.
                    window.isAlwaysOnTop = true
                    window.toFront()
                    window.requestFocus()
                    window.isAlwaysOnTop = false
                }
                App(momenta, covers, keys, place)
            }
        }
    }
    exitProcess(0)
}
