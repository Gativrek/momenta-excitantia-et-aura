package io.github.gativrek.momenta.pc

import io.github.gativrek.momenta.data.library.Track
import io.github.gativrek.momenta.data.moments.MomentEntity
import io.github.gativrek.momenta.sync.PcEvent
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.File
import java.util.Collections

class PlayerTest {
    /** Plays everything ten times as fast as real time. */
    private class FastOutput : AudioOutput {
        private var at = 0.0
        private var since = 0L
        private var running = false
        private var written = 0L

        override val framesPlayed: Long
            @Synchronized get() {
                move()
                return at.toLong()
            }

        private fun move() {
            val now = System.nanoTime()
            if (running) at = minOf(written.toDouble(), at + (now - since) * RATE * SPEED / 1e9)
            since = now
        }

        @Synchronized override fun start() {
            move()
            running = true
        }

        @Synchronized override fun stop() {
            move()
            running = false
        }

        @Synchronized override fun flush() {
            move()
            written = at.toLong()
        }

        override fun write(
            samples: ByteArray,
            length: Int,
        ) {
            while (written - framesPlayed > RATE / 5) Thread.sleep(1)
            synchronized(this) { written += length / FRAME_BYTES }
        }

        override fun close() = Unit
    }

    private val events: MutableList<PcEvent> = Collections.synchronizedList(mutableListOf())
    private val plays get() = events.toList().filterIsInstance<PcEvent.Play>()
    private var moments = listOf<MomentEntity>()
    private val opened: MutableList<String> = Collections.synchronizedList(mutableListOf())
    private var lengthMs = LENGTH_MS

    /** What the library says, right or wrong. */
    private var saidMs = LENGTH_MS
    private var badIsBack = false

    /** Every song is [LENGTH_MS] long, except "bad", which can't be read. */
    private val player =
        Player(
            decoder = { file, fromMs ->
                opened += file.name
                val left = if (file.name == "bad" && !badIsBack) 0 else (lengthMs - fromMs).coerceAtLeast(0)
                ByteArrayInputStream(ByteArray((left * RATE / 1000).toInt() * FRAME_BYTES))
            },
            output = FastOutput(),
            fileOf = { if (it.title == "gone") null else File(it.title) },
            momentsOf = { moments },
            onHeard = events::add,
        )

    @After fun tearDown() = player.close()

    private fun tracks(vararg names: String) =
        names.mapIndexed { i, name ->
            Track(i + 1L, name, null, null, 1, 1, saidMs, null, null, null, "Music/", "$name.mp3", 9, null, 0)
        }

    private fun until(condition: () -> Boolean) {
        val end = System.nanoTime() + 5_000_000_000
        while (!condition()) {
            assertTrue("Timed out: ${player.state.value} $events", System.nanoTime() < end)
            Thread.sleep(2)
        }
    }

    private val title get() =
        player.state.value.current
            ?.title

    @Test
    fun aQueuePlaysThroughAndEverySongCountsOnceInFull() {
        player.play(tracks("a", "b", "c"))
        until { plays.size == 3 && !player.state.value.playing }
        assertEquals(listOf("a.mp3", "b.mp3", "c.mp3"), plays.map { it.file })
        assertTrue(plays.all { it.completed })
        plays.forEach { assertEquals(LENGTH_MS.toDouble(), it.listenedMs.toDouble(), 120.0) }
        assertEquals(3, plays.map { it.id }.toSet().size)
        assertEquals("a", title)
    }

    @Test
    fun skippingCountsOnlyWhatWasHeard() {
        player.play(tracks("a", "b"))
        until { player.positionMs > 1_500 }
        player.next()
        until { plays.isNotEmpty() }
        assertFalse(plays.single().completed)
        assertTrue(plays.single().listenedMs in 1_400..LENGTH_MS - 1)
        assertEquals("b", title)
    }

    @Test
    fun seekingAddsNoListeningTime() {
        player.play(tracks("a"))
        player.seek(LENGTH_MS - 1_500)
        until { plays.isNotEmpty() }
        assertEquals(1_500.0, plays.single().listenedMs.toDouble(), 250.0)
    }

    @Test
    fun aPauseHoldsThePositionAndTheListen() {
        player.play(tracks("a"))
        until { player.positionMs > 1_000 }
        player.setPlaying(false)
        Thread.sleep(60)
        val at = player.positionMs
        Thread.sleep(100)
        assertEquals(at, player.positionMs)
        assertTrue(plays.isEmpty())
        player.setPlaying(true)
        until { plays.isNotEmpty() }
        assertEquals(LENGTH_MS.toDouble(), plays.single().listenedMs.toDouble(), 200.0)
    }

    @Test
    fun songsThatCantPlayAreSkippedAndDontCount() {
        player.play(tracks("bad", "gone", "a", "bad", "b"))
        until { plays.size == 2 }
        assertEquals(listOf("a.mp3", "b.mp3"), plays.map { it.file })
    }

    @Test
    fun nothingPlayableStopsWithTheReason() {
        player.play(tracks("gone", "bad"))
        until { !player.state.value.playing }
        until { player.state.value.problem is Problem.CantPlay }
        assertTrue(events.isEmpty())
    }

    @Test
    fun playTriesASongThatFailedAgain() {
        listOf("bad", "gone").forEach { name ->
            player.play(tracks(name))
            until { !player.state.value.playing && player.state.value.problem != null }
            player.clearProblem()
            player.togglePlaying()
            until { !player.state.value.playing && player.state.value.problem is Problem.CantPlay }
        }
        assertTrue(events.isEmpty())
        player.play(tracks("bad"))
        until { !player.state.value.playing && player.state.value.problem != null }
        badIsBack = true
        player.togglePlaying()
        until { plays.isNotEmpty() }
        assertEquals("bad.mp3", plays.single().file)
        assertTrue(plays.single().completed)
    }

    @Test
    fun repeatOneCountsEachTimeThrough() {
        player.setRepeat(Repeat.One)
        player.play(tracks("a", "b"))
        until { plays.size >= 2 }
        assertEquals("a", title)
        assertTrue(plays.all { it.file == "a.mp3" && it.completed })
    }

    @Test
    fun shuffleKeepsTheSongAndTurnsBackToTheListsOrder() {
        val names = ('a'..'z').map { it.toString() }.toTypedArray()
        player.play(tracks(*names), index = 5)
        player.setShuffle(true)
        assertEquals("f", title)
        assertEquals(0, player.state.value.position)
        assertEquals(
            names.toSet(),
            player.state.value.queue
                .map { it.track.title }
                .toSet(),
        )
        player.setShuffle(false)
        assertEquals(5, player.state.value.position)
        assertEquals(
            names.toList(),
            player.state.value.queue
                .map { it.track.title },
        )
    }

    @Test
    fun theQueueCanBeChangedWhilePlaying() {
        player.play(tracks("a", "b", "c"))
        player.playNext(tracks("x").first())
        player.addToQueue(tracks("y").first())
        player.remove(2)
        assertEquals(
            listOf("a", "x", "c", "y"),
            player.state.value.queue
                .map { it.track.title },
        )
        until { plays.size == 4 }
        assertEquals(listOf("a.mp3", "x.mp3", "c.mp3", "y.mp3"), plays.map { it.file })
    }

    @Test
    fun aMomentHeardThroughCounts() {
        // The 100 ms ticks see a second at a time here, so this one starts with the song.
        moments = listOf(MomentEntity(id = 1, songId = 1, startMs = 0, endMs = 1_700, createdAt = 0))
        player.play(tracks("a"))
        until { events.any { it is PcEvent.MomentHeard } }
        assertEquals(1_700, events.filterIsInstance<PcEvent.MomentHeard>().first().endMs)
    }

    @Test
    fun aSongFromSearchIsFollowedByTheWholeLibrary() {
        // The album of "a" and "b" leads eight times in ten; every other song is on one of its own.
        val names = ('a'..'z').map { it.toString() }.toTypedArray()
        val library =
            tracks(*names)
                .map { if (it.id > 2) it.copy(albumId = 100 + it.id) else it }
        listOf(false, true).forEach { shuffle ->
            player.setShuffle(shuffle)
            var led = 0
            repeat(100) {
                player.playFromSearch(library[0], library)
                val queue =
                    player.state.value.queue
                        .map { it.track }
                assertEquals(0, player.state.value.position)
                assertEquals("a", queue.first().title)
                assertEquals(library.toSet(), queue.toSet())
                assertEquals(library.size, queue.size)
                if (queue.indexOf(library[1]) in 1..2) led++
            }
            assertTrue("shuffle $shuffle: $led", led > 70)
            assertEquals(shuffle, player.state.value.shuffle)
        }
    }

    @Test
    fun theNextSongIsOnlyOpenedNearTheEnd() {
        lengthMs = 20_000
        saidMs = 20_000
        player.play(tracks("a", "b"))
        until { player.positionMs > 2_000 }
        assertEquals(listOf("a"), opened.toList())
        // Seeking keeps what follows.
        player.seek(8_000)
        until { plays.size == 2 }
        // After the last song the first is loaded again, paused.
        assertEquals(listOf("a", "a", "b"), opened.toList().take(3))
        assertEquals(listOf("a.mp3", "b.mp3"), plays.map { it.file })
        assertTrue(plays.all { it.completed })
    }

    @Test
    fun aSongShorterThanItSaysStillLeadsIntoTheNext() {
        saidMs = 60_000
        player.play(tracks("a", "b"))
        until { plays.size == 2 }
        assertEquals(listOf("a.mp3", "b.mp3"), plays.map { it.file })
    }

    @Test
    fun closingCountsTheListenThatWasOpen() {
        player.play(tracks("a"))
        until { player.positionMs > 1_500 }
        player.close()
        assertFalse(plays.single().completed)
    }

    private companion object {
        const val SPEED = 10
        const val LENGTH_MS = 4_000L
    }
}
