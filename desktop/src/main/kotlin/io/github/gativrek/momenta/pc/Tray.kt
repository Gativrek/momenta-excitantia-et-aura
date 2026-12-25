package io.github.gativrek.momenta.pc

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import java.awt.AWTException
import java.awt.MenuItem
import java.awt.PopupMenu
import java.awt.SystemTray
import java.awt.TrayIcon
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent

/** The icon by the clock: a click opens the window, a right click has the menu with Exit. */
class Tray private constructor(
    private val icon: TrayIcon,
) {
    fun remove() = SystemTray.getSystemTray().remove(icon)

    companion object {
        /** Null where there is no tray. */
        fun add(
            logo: Painter,
            onOpen: () -> Unit,
            onExit: () -> Unit,
        ): Tray? {
            if (!SystemTray.isSupported()) return null
            val tray = SystemTray.getSystemTray()
            val side = tray.trayIconSize.width * 2f
            val picture = logo.toAwtImage(Density(1f), LayoutDirection.Ltr, Size(side, side))
            val icon = TrayIcon(picture, "Momenta", menu(onOpen, onExit))
            icon.isImageAutoSize = true
            icon.addMouseListener(
                object : MouseAdapter() {
                    override fun mouseClicked(e: MouseEvent) {
                        if (e.button == MouseEvent.BUTTON1) onOpen()
                    }
                },
            )
            return try {
                tray.add(icon)
                Tray(icon)
            } catch (_: AWTException) {
                null
            }
        }

        internal fun menu(
            onOpen: () -> Unit,
            onExit: () -> Unit,
        ) = PopupMenu().apply {
            add(MenuItem("Open Momenta").apply { addActionListener { onOpen() } })
            addSeparator()
            add(MenuItem("Exit").apply { addActionListener { onExit() } })
        }
    }
}
