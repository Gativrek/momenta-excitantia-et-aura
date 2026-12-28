package io.github.gativrek.momenta.data.sync

import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.gativrek.momenta.data.aura.AuraStats
import io.github.gativrek.momenta.data.library.FolderChoices
import io.github.gativrek.momenta.data.library.Track
import io.github.gativrek.momenta.data.moments.MomentEntity
import io.github.gativrek.momenta.data.playlists.MomentaDatabase
import io.github.gativrek.momenta.data.playlists.PlaylistEntity
import io.github.gativrek.momenta.data.playlists.TrackMatcher
import io.github.gativrek.momenta.sync.PcEvent
import io.github.gativrek.momenta.sync.PcSyncFormat
import io.github.gativrek.momenta.sync.PhonePlaylist
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.YearMonth
import java.time.ZoneOffset

/** Exchanges with the PC against a real SQLite database, and the upgrade that makes them possible. */
@RunWith(AndroidJUnit4::class)
class PcSyncTest {
    @get:Rule
    val migrations = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), MomentaDatabase::class.java)

    private class MemoryFolder : SyncFolder {
        val files = mutableMapOf<String, String>()
        var writes = 0

        override fun names() = files.keys.toSet()

        override fun read(name: String) = files.getValue(name)

        override fun write(
            name: String,
            text: String,
        ) {
            writes++
            files[name] = text
        }

        fun phone() = PcSyncFormat.decodePhone(files.getValue(PcSyncFormat.PHONE_FILE))!!
    }

    private lateinit var db: MomentaDatabase
    private lateinit var engine: PcSyncEngine
    private val folder = MemoryFolder()

    @Before
    fun setUp() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        db = Room.inMemoryDatabaseBuilder(context, MomentaDatabase::class.java).build()
        engine = PcSyncEngine(db) { NOW }
    }

    @After
    fun tearDown() = db.close()

    @Test
    fun playlistsGoToThePcInOrderWithoutSongsThatAreGone() =
        runBlocking {
            val dao = db.playlistDao()
            val list = dao.insertPlaylist(PlaylistEntity(name = "Mix", createdAt = 1, updatedAt = 1))
            val songs = listOf(track(2, "b"), track(9, "gone"), track(1, "a"), track(2, "b"))
            dao.insertEntries(
                songs.mapIndexed { i, it -> TrackMatcher.entryFor(it).copy(playlistId = list, position = i) },
            )
            engine.sync(folder, listOf(track(1, "a"), track(2, "b")), FolderChoices(), null)
            assertEquals(listOf(PhonePlaylist(list, "Mix", listOf(2, 1, 2))), folder.phone().playlists)
        }

    private fun track(
        id: Long,
        name: String,
        folderPath: String = "Music/",
    ) = Track(
        id,
        name,
        "Artist",
        "Album",
        1,
        1,
        200_000,
        null,
        null,
        null,
        folderPath,
        "$name.mp3",
        1_000 + id,
        null,
        0,
    )

    private fun play(
        id: String,
        name: String,
        startedAt: Long = NOW,
        listenedMs: Long = 60_000,
        size: Long = 1_001,
    ) = PcEvent.Play(id, "Music/", "$name.mp3", size, 200_000, startedAt, listenedMs, true)

    private fun fromPc(vararg events: PcEvent) {
        folder.files[PC_FILE] = events.joinToString("") { PcSyncFormat.encode(it) + "\n" }
    }

    private suspend fun sync(vararg tracks: Track) = engine.sync(folder, tracks.toList(), FolderChoices(), "theme")

    private suspend fun listenedMs() =
        db
            .listeningDao()
            .allPlays()
            .sumOf { it.listenedMs }

    @Test
    fun aListenCountsOnceHoweverOftenTheFileIsRead() =
        runBlocking {
            fromPc(play("1", "a"), play("2", "a"))
            assertEquals(2, sync(track(1, "a")))
            assertEquals(0, sync(track(1, "a")))
            // The same events again under another name, as a sync tool's mix-up would leave them.
            folder.files["momenta-pc-2026-11.jsonl"] = folder.files.getValue(PC_FILE)
            assertEquals(0, sync(track(1, "a")))
            assertEquals(120_000L, listenedMs())
            assertEquals(listOf("1", "2"), folder.phone().applied)
            assertEquals(2, folder.phone().plays.size)
        }

    @Test
    fun listensFromTwoPcsAndASyncToolsCopyAllCountOnce() =
        runBlocking {
            fun put(
                name: String,
                vararg events: PcEvent,
            ) {
                folder.files[name] = events.joinToString("") { PcSyncFormat.encode(it) + "\n" }
            }
            put("momenta-pc-2026-12-one.jsonl", play("1", "a"))
            put("momenta-pc-2026-12-two.jsonl", play("2", "a"))
            put(PC_FILE, play("3", "a"), play("4", "a"))
            put("momenta-pc-2026-12.sync-conflict-20261224-010101-ABC.jsonl", play("3", "a"), play("5", "a"))
            assertEquals(5, sync(track(1, "a")))
            assertEquals(0, sync(track(1, "a")))
            assertEquals(300_000L, listenedMs())
        }

    @Test
    fun aSongThatIsMissingCountsOnceItAppears() =
        runBlocking {
            fromPc(play("1", "a"))
            assertEquals(0, sync(track(2, "b")))
            assertEquals(emptyList<String>(), folder.phone().applied)
            assertEquals(1, sync(track(2, "b"), track(1, "a")))
            assertEquals(60_000L, listenedMs())
        }

    @Test
    fun aListenFromBeforeThePcKnewTheLibraryFindsItsSong() =
        runBlocking {
            val early = play("1", "a").copy(durationMs = 0)
            fromPc(early, early.copy(id = "2", size = 5))
            assertEquals(1, sync(track(1, "a", "Music/Games/")))
            assertEquals(60_000L, listenedMs())
        }

    @Test
    fun aDeletedSongWithAHistoryStillCounts() =
        runBlocking {
            db.listeningDao().songFor(track(1, "a"))
            fromPc(play("1", "a"))
            assertEquals(1, sync(track(2, "b")))
        }

    @Test
    fun aCutOffLineCountsOnTheNextRead() =
        runBlocking {
            fromPc(play("1", "a"), play("2", "a"))
            val whole = folder.files.getValue(PC_FILE)
            folder.files[PC_FILE] = whole.dropLast(12)
            assertEquals(1, sync(track(1, "a")))
            folder.files[PC_FILE] = whole
            assertEquals(1, sync(track(1, "a")))
            assertEquals(120_000L, listenedMs())
        }

    @Test
    fun aListenFromLastMonthCountsForLastMonth() =
        runBlocking {
            fromPc(play("1", "a", startedAt = NOW - 30 * DAY, listenedMs = 3_600_000))
            sync(track(1, "a"))
            val profile =
                AuraStats.profile(
                    db
                        .listeningDao()
                        .observeListens()
                        .first(),
                    NOW,
                    ZoneOffset.UTC,
                )
            assertEquals(0L, profile.thisMonth.listenedMs)
            assertEquals(YearMonth.of(2026, 11), profile.pastMonths.single().month)
            assertEquals(
                1,
                profile.pastMonths
                    .single()
                    .rank.tier,
            )
        }

    @Test
    fun aMomentHeardOnThePcAddsOne() =
        runBlocking {
            val song = db.listeningDao().songFor(track(1, "a"))
            db.momentsDao().insert(MomentEntity(songId = song, startMs = 10, endMs = 20, heardCount = 4, createdAt = 0))
            db.momentsDao().insert(MomentEntity(songId = song, startMs = 30, endMs = 40, createdAt = 0))
            fromPc(PcEvent.MomentHeard("m", "Music/", "a.mp3", 1_001, 200_000, 10, 20, NOW))
            sync(track(1, "a"))
            sync(track(1, "a"))
            assertEquals(listOf(5, 0), folder.phone().moments.map { it.heardCount })
        }

    @Test
    fun theFileIsOnlyWrittenWhenSomethingChanged() =
        runBlocking {
            sync(track(1, "a"))
            sync(track(1, "a"))
            assertEquals(1, folder.writes)
            sync(track(1, "a"), track(2, "b"))
            assertEquals(2, folder.writes)
            // A damaged file is written again.
            folder.files[PcSyncFormat.PHONE_FILE] = "{"
            sync(track(1, "a"), track(2, "b"))
            assertEquals(3, folder.writes)
        }

    @Test
    fun foldersLeftOutOfTheLibraryStayOut() =
        runBlocking {
            val voice = track(9, "note", "WhatsApp Audio/")
            db.listeningDao().songFor(voice)
            db.listeningDao().songFor(track(1, "a"))
            sync(track(1, "a"))
            assertEquals(listOf("a.mp3"), folder.phone().songs.map { it.file })
        }

    @Test
    fun upgradingFromVersion6KeepsTheHistory() {
        val name = "migration-test.db"
        migrations.createDatabase(name, 6).use { old ->
            old.execSQL("INSERT INTO songs VALUES (7, 1, 'Music/', 'a.mp3', 200000, 1001, 'A', 'Artist', 'Album')")
            old.execSQL("INSERT INTO plays VALUES (1, 7, 1000, 60000, 1), (2, 7, 2000, 5000, 0)")
            old.execSQL(
                "INSERT INTO moments " +
                    "(id, song_id, start_ms, end_ms, lead_in_ms, boost_percent, heard_count, created_at) " +
                    "VALUES (3, 7, 10, 20, 8000, 0, 12, 0)",
            )
        }
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        // Room checks the upgraded tables against version 7 as it opens them.
        val upgraded = Room.databaseBuilder(context, MomentaDatabase::class.java, name).build()
        try {
            runBlocking {
                assertEquals(listOf(60_000L, 5_000L), upgraded.listeningDao().allPlays().map { it.listenedMs })
                assertEquals(
                    12,
                    upgraded
                        .momentsDao()
                        .observeAll()
                        .first()
                        .single()
                        .moment.heardCount,
                )
                assertNotNull(upgraded.listeningDao().songByPath("Music/", "a.mp3"))
                assertEquals(
                    1,
                    PcSyncEngine(upgraded).run {
                        fromPc(play("1", "a"))
                        sync(folder, listOf(track(1, "a")), FolderChoices(), null)
                    },
                )
                assertEquals(3, upgraded.listeningDao().playCount())
            }
        } finally {
            upgraded.close()
            context.deleteDatabase(name)
        }
    }

    private companion object {
        /** 24 December 2026, noon UTC. */
        const val NOW = 1_798_113_600_000L
        const val DAY = 24 * 60 * 60_000L
        const val PC_FILE = "momenta-pc-2026-12.jsonl"
    }
}
