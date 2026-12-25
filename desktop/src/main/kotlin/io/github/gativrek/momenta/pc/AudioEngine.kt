package io.github.gativrek.momenta.pc

import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.LinkedBlockingQueue
import kotlin.concurrent.thread
import kotlin.math.abs
import kotlin.math.tanh

/** Louder from [startMs] to [endMs]: a Moment's boost, as a gain (see Moments.boostGain). */
data class Boost(
    val startMs: Long,
    val endMs: Long,
    val gain: Float,
)

/** One song handed to the engine. [token] names this time through it, not the song. */
data class Cue(
    val token: Long,
    val file: File,
    val fromMs: Long = 0,
    val boosts: List<Boost> = emptyList(),
    /** How long the song is, 0 if that isn't known. */
    val lengthMs: Long = 0,
)

/**
 * Plays one song into the next without a gap. Its own thread does all the work; every
 * function here only leaves it a message, and [listener] is called on that thread.
 *
 * Position and listening time come from the samples the sound card has played, so pauses,
 * loading and the PC going to sleep never count as listening.
 */
class AudioEngine(
    private val decoder: Decoder,
    private val output: AudioOutput,
    private val listener: Listener,
) : AutoCloseable {
    interface Listener {
        /** The song from [AudioEngine.setNext] took over: the one before it played to its end. */
        fun onNextStarted(token: Long)

        /** The last song played to its end and nothing follows. */
        fun onEnded(token: Long)

        /** This song can't be played. */
        fun onFailed(token: Long)

        /** No sound device, or it went away. Playback is paused. */
        fun onOutputLost()
    }

    private class Source(
        val cue: Cue,
        val samples: InputStream,
    ) {
        var read = 0L
    }

    /** From [at] on the output's clock, [cue] is heard, starting at its frame [from]. */
    private class Segment(
        val at: Long,
        val cue: Cue,
        val from: Long,
    )

    private val messages = LinkedBlockingQueue<() -> Unit>()
    private val segments = ArrayDeque<Segment>()
    private var writing: Source? = null

    /** What follows, and its samples once the song before is nearly over: each open file is a program running. */
    private var nextCue: Cue? = null
    private var next: Source? = null
    private var written = 0L
    private var lastPlayed = 0L
    private var stillSince = 0L
    private var playing = false
    private var closed = false
    private val chunk = ByteArray(CHUNK_FRAMES * FRAME_BYTES)
    private var boost = 1f
    private var level = 1f

    @Volatile private var volume = 1f

    @Volatile private var heardFrames = 0L

    /** Where the song being heard is, by the samples played. */
    @Volatile private var playedMs = 0L

    /** A load or seek the audio thread hasn't got to yet. */
    private class Asked(
        val ms: Long,
    )

    @Volatile private var asked: Asked? = null

    /** Where the song being heard is. Right at once after a load or seek. */
    val positionMs: Long get() = asked?.ms ?: playedMs

    /** Time actually played since the engine started: the clock listens are measured with. */
    val heardMs: Long get() = heardFrames * 1000 / RATE

    private val worker = thread(name = "audio", isDaemon = true, priority = Thread.MAX_PRIORITY) { run() }

    /** Replaces everything with [cue]. */
    fun load(
        cue: Cue,
        play: Boolean,
    ) = postMove(cue.fromMs) {
        clear()
        playedMs = cue.fromMs
        open(cue)?.let(::begin)
        setPlaying(play && writing != null)
    }

    /** What follows the current song, or nothing. */
    fun setNext(cue: Cue?) =
        post {
            next?.samples?.close()
            next = null
            nextCue = cue
            // The song before has been written out already but is still being heard: carry straight on.
            if (writing == null && segments.isNotEmpty()) takeNext() else openNextInTime()
        }

    fun play() = post { setPlaying(segments.isNotEmpty()) }

    fun pause() = post { setPlaying(false) }

    fun seek(toMs: Long) =
        postMove(toMs) {
            // A held arrow key asks faster than files open: only the last place asked for counts.
            if (asked?.ms != toMs) return@postMove
            val cue = segments.firstOrNull()?.cue ?: return@postMove
            val was = playing
            // Keep the next song unless its beginning has been written already.
            val keep = next
            val keepCue = nextCue
            next = null
            nextCue = null
            val lost = segments.drop(1).lastOrNull()?.cue
            clear()
            playedMs = toMs
            open(cue.copy(fromMs = toMs))?.let(::begin)
            next = keep
            nextCue = keepCue ?: lost?.copy(fromMs = 0)
            setPlaying(was && writing != null)
        }

    /** 0 to 1, as amplitude. */
    fun setVolume(amplitude: Float) {
        volume = amplitude.coerceIn(0f, 1f)
    }

    fun stop() =
        post {
            clear()
            setPlaying(false)
            playedMs = 0
        }

    override fun close() {
        post { closed = true }
        worker.join(2_000)
    }

    private fun postMove(
        toMs: Long,
        message: () -> Unit,
    ) {
        val ask = Asked(toMs)
        asked = ask
        post {
            message()
            if (asked === ask) asked = null
        }
    }

    private fun post(message: () -> Unit) {
        messages.put(message)
    }

    private fun run() {
        while (!closed) {
            try {
                val message = if (playing) messages.poll() else messages.take()
                if (message != null) message() else pump()
            } catch (e: Exception) {
                // The sound card, in practice: files that can't be read are dealt with where they're read.
                System.err.println("Audio output: $e")
                playing = false
                output.close()
                written = 0
                lastPlayed = 0
                val here = segments.firstOrNull()?.cue?.copy(fromMs = playedMs)
                clear()
                here?.let(::open)?.let(::begin)
                here?.let { playedMs = it.fromMs }
                listener.onOutputLost()
            }
        }
        clear()
        output.close()
    }

    private fun setPlaying(on: Boolean) {
        if (on == playing) return
        if (on) output.start() else output.stop()
        track()
        playing = on
        stillSince = System.nanoTime()
    }

    private fun open(cue: Cue): Source? =
        try {
            Source(cue, decoder.open(cue.file, cue.fromMs))
        } catch (e: IOException) {
            System.err.println("Couldn't open ${cue.file.name}: $e")
            listener.onFailed(cue.token)
            null
        }

    private fun begin(source: Source) {
        writing = source
        segments += Segment(written, source.cue, source.cue.fromMs * RATE / 1000)
    }

    private fun takeNext() {
        val source = next ?: nextCue?.let(::open)
        next = null
        nextCue = null
        source?.let(::begin)
    }

    /** Opens the next song a little before it's needed, or right away if there's no telling when that is. */
    private fun openNextInTime() {
        val cue = nextCue ?: return
        val now = writing ?: return
        if (next != null) return
        val at = now.cue.fromMs + now.read * 1000 / RATE
        if (now.cue.lengthMs > 0 && at < now.cue.lengthMs - OPEN_AHEAD_MS) return
        next = open(cue)
        if (next == null) nextCue = null
    }

    private fun clear() {
        track()
        output.stop()
        output.flush()
        writing?.samples?.close()
        writing = null
        next?.samples?.close()
        next = null
        nextCue = null
        segments.clear()
        // What was thrown away was not heard: go on from the device's clock as it is now.
        written = output.framesPlayed
        lastPlayed = written
        boost = 1f
        if (playing) output.start()
    }

    private fun pump() {
        val source = writing
        if (source == null) {
            waitForEnd()
            return
        }
        val length =
            try {
                source.samples.readNBytes(chunk, 0, chunk.size) / FRAME_BYTES * FRAME_BYTES
            } catch (_: IOException) {
                0
            }
        if (length == 0) {
            finishWriting(source)
        } else {
            shape(source, length)
            output.write(chunk, length)
            source.read += length / FRAME_BYTES
            written += length / FRAME_BYTES
            openNextInTime()
        }
        track()
    }

    private fun finishWriting(source: Source) {
        source.samples.close()
        writing = null
        stillSince = System.nanoTime()
        // Nothing came out of it, and not because it was started at its very end: not a playable file.
        if (source.read == 0L && source.cue.fromMs == 0L) {
            segments.removeLast()
            if (segments.isEmpty()) setPlaying(false)
            listener.onFailed(source.cue.token)
            return
        }
        takeNext()
    }

    /** All is written; the last of it is still being heard. */
    private fun waitForEnd() {
        val before = lastPlayed
        track()
        val now = System.nanoTime()
        if (lastPlayed != before) stillSince = now
        // Some devices stop a few samples short of the end: standing still counts as done.
        if (lastPlayed >= written || now - stillSince > STILL_NS) {
            val last = segments.lastOrNull()?.cue
            setPlaying(false)
            segments.clear()
            last?.let { listener.onEnded(it.token) }
        } else {
            Thread.sleep(5)
        }
    }

    /** Reads the device's clock: how much was heard, and which song it is in. */
    private fun track() {
        val now = output.framesPlayed.coerceAtMost(written)
        if (now > lastPlayed) {
            heardFrames += now - lastPlayed
            lastPlayed = now
        }
        while (segments.size > 1 && segments[1].at <= now) {
            segments.removeFirst()
            listener.onNextStarted(segments.first().cue.token)
        }
        segments.firstOrNull()?.let { playedMs = (it.from + (now - it.at).coerceAtLeast(0)) * 1000 / RATE }
    }

    /** Volume and Moment boosts, gliding so nothing clicks. The same curve as the phone's MomentGainProcessor. */
    private fun shape(
        source: Source,
        length: Int,
    ) {
        val start = source.cue.fromMs + source.read * 1000 / RATE
        val goal =
            source.cue.boosts
                .firstOrNull { start >= it.startMs && start < it.endMs }
                ?.gain ?: 1f
        val volume = volume
        if (goal == 1f && boost == 1f && volume == 1f && level == 1f) return
        for (at in 0 until length step FRAME_BYTES) {
            boost = towards(boost, goal, BOOST_STEP)
            level = towards(level, volume, VOLUME_STEP)
            for (i in at until at + FRAME_BYTES step 2) {
                val sample = ((chunk[i + 1].toInt() shl 8) or (chunk[i].toInt() and 0xFF)) / 32_768f
                val shaped = (limit(sample * boost) * level * 32_768f).toInt().coerceIn(-32_768, 32_767)
                chunk[i] = shaped.toByte()
                chunk[i + 1] = (shaped shr 8).toByte()
            }
        }
    }

    private fun limit(x: Float): Float {
        val size = abs(x)
        if (boost == 1f || size <= KNEE) return x
        val eased = KNEE + (1f - KNEE) * tanh((size - KNEE) / (1f - KNEE))
        return if (x < 0) -eased else eased
    }

    private fun towards(
        from: Float,
        to: Float,
        step: Float,
    ) = if (from < to) minOf(to, from + step) else maxOf(to, from - step)

    private companion object {
        const val CHUNK_FRAMES = RATE / 50
        const val OPEN_AHEAD_MS = 15_000L
        const val STILL_NS = 300_000_000L
        const val KNEE = 0.89f

        /** From no boost to the most there is in 0.35 s. */
        const val BOOST_STEP = 1f / (RATE * 0.35f)
        const val VOLUME_STEP = 1f / (RATE * 0.03f)
    }
}
