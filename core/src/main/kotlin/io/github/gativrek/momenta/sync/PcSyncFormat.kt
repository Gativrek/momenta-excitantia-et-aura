package io.github.gativrek.momenta.sync

import io.github.gativrek.momenta.data.library.Track
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.time.YearMonth

/*
 * The files the phone and the PC exchange through one synced folder. Each file has one
 * writer, so a sync tool never meets two versions of it:
 *
 *   momenta-phone.json                  written by the phone: the library, the history, what it took from the PC
 *   momenta-pc-2026-12-1a2b3c4d.jsonl   written by the PC of that name, one event per line, only ever appended
 *
 * Until PC app 0.1.4 every PC wrote momenta-pc-2026-12.jsonl, so two of them could clash.
 */

/** A song with a history on the phone: the fingerprint and tags of its row in `songs`. */
@Serializable
data class PhoneSong(
    val id: Long,
    val path: String,
    val file: String,
    val size: Long,
    val durationMs: Long,
    val title: String,
    val artist: String? = null,
    val album: String? = null,
)

/** One listen on the phone, or one it has already taken from the PC. */
@Serializable
data class PhonePlay(
    val song: Long,
    val startedAt: Long,
    val listenedMs: Long,
    val completed: Boolean,
)

@Serializable
data class PhoneMoment(
    val id: Long,
    val song: Long,
    val startMs: Long,
    val endMs: Long,
    val name: String? = null,
    val leadInMs: Long,
    val boostPercent: Int,
    val heardCount: Int,
    val createdAt: Long,
)

/** A playlist, as the IDs of its tracks in order. Songs whose file is gone are left out. */
@Serializable
data class PhonePlaylist(
    val id: Long,
    val name: String,
    val tracks: List<Long>,
)

/** Everything the PC shows, as the phone last had it. */
@Serializable
data class PhoneData(
    val format: String = FORMAT,
    val version: Int = VERSION,
    /** Epoch milliseconds. */
    val writtenAt: Long,
    /** The user's theme, encoded. */
    val theme: String? = null,
    /** The library as it is now, tags included, so the PC reads no tags itself. */
    val tracks: List<Track>,
    val songs: List<PhoneSong>,
    val plays: List<PhonePlay>,
    val moments: List<PhoneMoment>,
    val playlists: List<PhonePlaylist> = emptyList(),
    /** IDs of the PC's events that [plays] and [moments] already include. */
    val applied: List<String>,
) {
    companion object {
        const val FORMAT = "momenta-phone"
        const val VERSION = 1
    }
}

/** Something heard on the PC. [id] is unique, so an event counts once however often it is read. */
@Serializable
sealed interface PcEvent {
    val id: String

    /** The song's file, relative to the phone's storage: "Music/Album/" and "Song.mp3". */
    val path: String
    val file: String
    val size: Long
    val durationMs: Long

    /** A listen, by the same rules as the phone's (PlayTracker). */
    @Serializable
    @SerialName("play")
    data class Play(
        override val id: String,
        override val path: String,
        override val file: String,
        override val size: Long,
        override val durationMs: Long,
        val startedAt: Long,
        val listenedMs: Long,
        val completed: Boolean,
    ) : PcEvent

    /** A Moment heard all the way through. */
    @Serializable
    @SerialName("moment")
    data class MomentHeard(
        override val id: String,
        override val path: String,
        override val file: String,
        override val size: Long,
        override val durationMs: Long,
        val startMs: Long,
        val endMs: Long,
        val at: Long,
    ) : PcEvent
}

object PcSyncFormat {
    const val PHONE_FILE = "momenta-phone.json"
    private val PC_FILE = Regex("""momenta-pc-\d{4}-\d{2}\D.*jsonl""")

    /** Nothing plays for longer than this in one listen; anything more is a broken line. */
    private const val MAX_LISTEN_MS = 24 * 60 * 60_000L

    private val json =
        Json {
            encodeDefaults = true
            explicitNulls = false
            ignoreUnknownKeys = true
            classDiscriminator = "kind"
        }

    /** [pc] is that PC's own name, so that no two write to one file. */
    fun pcFile(
        month: YearMonth,
        pc: String,
    ): String = "momenta-pc-$month-$pc.jsonl"

    /**
     * A sync tool's copies of a file that two PCs wrote to count too: one holds listens the other
     * doesn't, and events in both count once.
     */
    fun isPcFile(name: String): Boolean = PC_FILE.matches(name)

    fun encode(data: PhoneData): String = json.encodeToString(PhoneData.serializer(), data)

    /** Null for a file that is cut off, not ours, or from a newer version. */
    fun decodePhone(text: String): PhoneData? =
        decodeOrNull { json.decodeFromString(PhoneData.serializer(), text) }
            ?.takeIf { it.format == PhoneData.FORMAT && it.version <= PhoneData.VERSION }

    /** One line, without its line break. */
    fun encode(event: PcEvent): String = json.encodeToString(PcEvent.serializer(), event)

    /**
     * The events of a PC file. A line that is cut off or makes no sense is left out: a file
     * that was still being copied is whole the next time it is read.
     */
    fun decodeEvents(text: String): List<PcEvent> =
        text
            .lineSequence()
            .filter { it.isNotBlank() }
            .mapNotNull { line -> decodeOrNull { json.decodeFromString(PcEvent.serializer(), line) } }
            .filter(::isSane)
            .toList()

    private fun isSane(event: PcEvent): Boolean =
        event.id.isNotBlank() &&
            when (event) {
                is PcEvent.Play -> event.startedAt > 0 && event.listenedMs in 1..MAX_LISTEN_MS
                is PcEvent.MomentHeard -> event.startMs in 0 until event.endMs
            }

    private inline fun <T> decodeOrNull(decode: () -> T): T? =
        try {
            decode()
        } catch (_: SerializationException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
}
