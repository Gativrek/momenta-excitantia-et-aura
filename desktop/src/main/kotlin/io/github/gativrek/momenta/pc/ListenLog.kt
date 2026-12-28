package io.github.gativrek.momenta.pc

import io.github.gativrek.momenta.sync.PcEvent
import io.github.gativrek.momenta.sync.PcSyncFormat
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.time.YearMonth

/** What was heard here, written where the phone picks it up: one line each, only ever added. */
class ListenLog(
    private val folder: () -> File?,
    /** This PC's own name in the files it writes. */
    private val pc: String,
    private val month: () -> YearMonth = YearMonth::now,
) {
    /** Not on disk yet: no folder, or it can't be written to right now. */
    private val waiting = mutableListOf<PcEvent>()

    /** Adds [event]. False if it couldn't be written; it is kept and tried again. */
    @Synchronized
    fun add(event: PcEvent): Boolean {
        waiting += event
        return retry()
    }

    @Synchronized
    fun retry(): Boolean {
        if (waiting.isEmpty()) return true
        val folder = folder()?.takeIf { it.isDirectory } ?: return false
        return try {
            RandomAccessFile(File(folder, PcSyncFormat.pcFile(month(), pc)), "rw").use { file ->
                val end = file.length()
                // A line cut off by a crash must not swallow the next one.
                var cut = false
                if (end > 0) {
                    file.seek(end - 1)
                    cut = file.read() != '\n'.code
                }
                file.seek(end)
                val lines = waiting.joinToString("") { PcSyncFormat.encode(it) + "\n" }
                file.write(((if (cut) "\n" else "") + lines).toByteArray())
            }
            waiting.clear()
            true
        } catch (e: IOException) {
            System.err.println("Couldn't write the listens: $e")
            false
        }
    }

    /** Everything heard on a PC so far, this one or another, from every month. */
    @Synchronized
    fun all(): List<PcEvent> {
        val files =
            folder()
                ?.listFiles { file -> PcSyncFormat.isPcFile(file.name) }
                .orEmpty()
                .sortedBy { it.name }
        val written =
            files.flatMap {
                try {
                    PcSyncFormat.decodeEvents(it.readText())
                } catch (_: IOException) {
                    emptyList()
                }
            }
        return written + waiting
    }
}
