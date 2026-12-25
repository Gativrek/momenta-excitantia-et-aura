package io.github.gativrek.momenta.pc

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.ColorPainter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.awt.Label
import java.awt.SystemTray
import java.awt.event.ActionEvent
import java.awt.event.MouseEvent

/** The real icon in the real tray, for a blink. Only runs when given a folder, like the other tests on screen. */
class TrayTest {
    @Test
    fun aClickOpensAndTheMenuExits() {
        assumeTrue(System.getProperty("momenta.music") != null && SystemTray.isSupported())
        val calls = mutableListOf<String>()
        val tray = Tray.add(ColorPainter(Color.Red), onOpen = { calls += "open" }, onExit = { calls += "exit" })!!
        val icon = SystemTray.getSystemTray().trayIcons.last()
        assertTrue(icon.toolTip == "Momenta")

        fun click(button: Int) {
            val event = MouseEvent(Label(), MouseEvent.MOUSE_CLICKED, 0, 0, 0, 0, 1, false, button)
            icon.mouseListeners.forEach { it.mouseClicked(event) }
        }
        click(MouseEvent.BUTTON3)
        assertEquals(emptyList<String>(), calls)
        click(MouseEvent.BUTTON1)
        val menu = icon.popupMenu
        val items = (0 until menu.itemCount).map(menu::getItem)
        assertEquals(listOf("Open Momenta", "-", "Exit"), items.map { it.label })
        items.forEach { item ->
            item.actionListeners.forEach { it.actionPerformed(ActionEvent(item, ActionEvent.ACTION_PERFORMED, "")) }
        }
        assertEquals(listOf("open", "open", "exit"), calls)
        tray.remove()
        assertFalse(icon in SystemTray.getSystemTray().trayIcons)
    }
}
