package io.github.gativrek.momenta.sync

import org.junit.Assert.assertEquals
import org.junit.Test

class PcAuraTest {
    private val phone =
        PhoneData(
            writtenAt = 0,
            tracks = emptyList(),
            songs = listOf(PhoneSong(4, "Music/", "a.mp3", 1, 2, "A", "Artist")),
            plays = listOf(PhonePlay(4, 100, 10, true)),
            moments = listOf(PhoneMoment(1, 4, 10, 20, null, 0, 0, 7, 0)),
            applied = emptyList(),
        )

    private fun play(
        id: String,
        file: String,
    ) = PcEvent.Play(id, "Music/", file, 1, 2, 50, 5, true)

    @Test
    fun theTotalIsTheSameBeforeAndAfterThePhoneTakesAListen() {
        val event = play("x", "a.mp3")
        val before = PcAura.listens(phone, PcAura.waiting(phone, listOf(event, event)))
        val synced = phone.copy(plays = phone.plays + PhonePlay(4, 50, 5, true), applied = listOf("x"))
        assertEquals(before, PcAura.listens(synced, PcAura.waiting(synced, listOf(event))))
        assertEquals(15L, before.sumOf { it.listenedMs })
    }

    @Test
    fun songsThePhoneHasNeverPlayedAreOneSongEach() {
        val listens = PcAura.listens(phone, listOf(play("1", "b.mp3"), play("2", "b.mp3"), play("3", "c.mp3")))
        assertEquals(3, listens.distinctBy { it.songId }.size)
    }

    @Test
    fun momentsHeardHereAreAdded() {
        val heard = PcEvent.MomentHeard("m", "Music/", "a.mp3", 1, 2, 10, 20, 0)
        assertEquals(8, PcAura.moments(phone, listOf(heard)).single().heardCount)
    }
}
