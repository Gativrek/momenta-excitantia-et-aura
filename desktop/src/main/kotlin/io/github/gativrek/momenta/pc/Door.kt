package io.github.gativrek.momenta.pc

import java.io.File
import java.io.IOException
import java.net.StandardProtocolFamily
import java.net.UnixDomainSocketAddress
import java.nio.channels.ServerSocketChannel
import java.nio.channels.SocketChannel
import kotlin.concurrent.thread

/**
 * How a second start tells the one already running to show its window: a socket that is a
 * file at [path], so nothing outside this PC, or outside this user's folder, can reach it.
 */
class Door(
    private val path: File,
) {
    /** True if somebody was in. */
    fun knock(): Boolean =
        try {
            SocketChannel.open(UnixDomainSocketAddress.of(path.path)).close()
            true
        } catch (_: IOException) {
            false
        } catch (_: UnsupportedOperationException) {
            false
        }

    /** Calls [onKnock] for every knock from now on, on a thread of its own. */
    fun answer(onKnock: () -> Unit) {
        val door =
            try {
                path.delete() // Left over from last time.
                ServerSocketChannel.open(StandardProtocolFamily.UNIX).bind(UnixDomainSocketAddress.of(path.path))
            } catch (e: IOException) {
                System.err.println("A second start won't find this one: $e")
                return
            } catch (_: UnsupportedOperationException) {
                return
            }
        thread(name = "door", isDaemon = true) {
            try {
                while (true) {
                    door.accept().close()
                    onKnock()
                }
            } catch (e: IOException) {
                System.err.println("A second start won't find this one: $e")
            }
        }
    }
}
