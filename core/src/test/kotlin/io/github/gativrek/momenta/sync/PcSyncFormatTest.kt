package io.github.gativrek.momenta.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.YearMonth

class PcSyncFormatTest {
    private fun play(
        id: String,
        listenedMs: Long = 60_000,
    ) = PcEvent.Play(id, "Music/A/", "Song \"x\".mp3", 812, 201_000, 1_000, listenedMs, true)

    private val moment = PcEvent.MomentHeard("m", "Music/A/", "b.mp3", 1, 2_000, 100, 900, 5)

    @Test
    fun eventsSurviveTheFile() {
        val events = listOf(play("a"), moment, play("b"))
        val text = events.joinToString("") { PcSyncFormat.encode(it) + "\n" }
        assertEquals(4, text.split("\n").size)
        assertEquals(events, PcSyncFormat.decodeEvents(text))
    }

    @Test
    fun aCutOffLineIsLeftForTheNextRead() {
        val whole = PcSyncFormat.encode(play("a")) + "\n" + PcSyncFormat.encode(play("b"))
        assertEquals(listOf(play("a")), PcSyncFormat.decodeEvents(whole.dropLast(5)))
        assertEquals(2, PcSyncFormat.decodeEvents(whole).size)
    }

    @Test
    fun impossibleEventsAreLeftOut() {
        val lines = listOf(play("a", listenedMs = -1), play("b", listenedMs = Long.MAX_VALUE), play(" "))
        assertTrue(PcSyncFormat.decodeEvents(lines.joinToString("\n") { PcSyncFormat.encode(it) }).isEmpty())
        assertTrue(PcSyncFormat.decodeEvents("""{"kind":"other","id":"x"}""").isEmpty())
    }

    @Test
    fun filesFromEveryPcAreReadAndSoAreASyncToolsCopies() {
        listOf(
            PcSyncFormat.pcFile(YearMonth.of(2026, 12), "1a2b3c4d"),
            "momenta-pc-2026-12.jsonl",
            "momenta-pc-2026-12.sync-conflict-20261224-010101-ABC.jsonl",
            "momenta-pc-2026-12 (PC's conflicted copy 2026-12-24).jsonl",
        ).forEach { assertTrue(it, PcSyncFormat.isPcFile(it)) }
        listOf(
            PcSyncFormat.PHONE_FILE,
            // Syncthing's own, still being copied.
            ".syncthing.momenta-pc-2026-12.jsonl.tmp",
            "momenta-pc-2026-12.jsonl.tmp",
            "momenta-pc-notes.jsonl",
        ).forEach { assertFalse(it, PcSyncFormat.isPcFile(it)) }
    }

    @Test
    fun phoneFileRoundTripAndRefusals() {
        val data =
            PhoneData(
                writtenAt = 1,
                tracks = emptyList(),
                songs = listOf(PhoneSong(1, "Music/", "a.mp3", 1, 2, "A")),
                plays = listOf(PhonePlay(1, 2, 3, true)),
                moments = emptyList(),
                applied = listOf("e"),
            )
        val text = PcSyncFormat.encode(data)
        assertEquals(data, PcSyncFormat.decodePhone(text))
        assertNull(PcSyncFormat.decodePhone(text.dropLast(3)))
        assertNull(PcSyncFormat.decodePhone(text.replace("momenta-phone", "centa")))
        assertNull(PcSyncFormat.decodePhone(PcSyncFormat.encode(data.copy(version = 2))))
    }
}
