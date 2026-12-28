package io.github.gativrek.momenta.pc

import io.github.gativrek.momenta.data.library.Track
import io.github.gativrek.momenta.data.moments.MomentEntity
import io.github.gativrek.momenta.data.moments.Moments
import io.github.gativrek.momenta.playback.MomentTracker
import io.github.gativrek.momenta.playback.PlayOrder
import io.github.gativrek.momenta.playback.PlayTracker
import io.github.gativrek.momenta.playback.SearchQueue
import io.github.gativrek.momenta.sync.PcEvent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.util.UUID
import java.util.concurrent.locks.LockSupport
import kotlin.concurrent.thread

enum class Repeat { Off, All, One }

/** A place in the queue. The same song can be queued twice, so it has its own [id]. */
data class QueueItem(
    val id: Long,
    val track: Track,
)

data class PlayerState(
    /** In the order it plays. */
    val queue: List<QueueItem> = emptyList(),
    val position: Int = -1,
    val playing: Boolean = false,
    val shuffle: Boolean = false,
    val repeat: Repeat = Repeat.Off,
    /** 0 to 1, as set on the slider. */
    val volume: Float = 1f,
    /** A Moment is hitting right now. */
    val inMoment: Boolean = false,
    val problem: Problem? = null,
) {
    val current: Track? get() = queue.getOrNull(position)?.track
}

sealed interface Problem {
    data class CantPlay(
        val title: String,
    ) : Problem

    data object NoSound : Problem
}

/**
 * The queue, on top of [AudioEngine]. Counts listens and Moments by the phone's own rules
 * and hands them to [onHeard]. Safe to call from any thread.
 */
class Player(
    decoder: Decoder,
    output: AudioOutput,
    private val fileOf: (Track) -> File?,
    private val momentsOf: (Track) -> List<MomentEntity>,
    /** How much each song should lean to the front of a shuffle (see ShuffleWeights). */
    private val weightOf: (Track) -> Double = { 1.0 },
    private val now: () -> Long = System::currentTimeMillis,
    private val onHeard: (PcEvent) -> Unit,
) : AutoCloseable {
    private val lock = Any()
    private val _state = MutableStateFlow(PlayerState())
    val state: StateFlow<PlayerState> = _state.asStateFlow()

    /** As they were added; the state's queue has them in playing order. */
    private var items = listOf<QueueItem>()
    private var order = listOf<Int>()
    private var lastId = 0L

    private val cues = mutableMapOf<Long, QueueItem>()
    private var currentCue = -1L
    private var lastCue = 0L
    private var failures = 0
    private val failed = mutableSetOf<Long>()

    /** The current song couldn't be played, so the engine holds nothing: playing means loading it again. */
    private var gaveUp = false

    /** The song the open listen belongs to. */
    private var heard: Track? = null

    private val engine =
        AudioEngine(
            decoder,
            output,
            object : AudioEngine.Listener {
                override fun onNextStarted(token: Long) = synchronized(lock) { nextStarted(token) }

                override fun onEnded(token: Long) = synchronized(lock) { ended(token) }

                override fun onFailed(token: Long) = synchronized(lock) { failed(token) }

                override fun onOutputLost() = synchronized(lock) { outputLost() }
            },
        )
    private val plays =
        PlayTracker(engine::heardMs, now) { listen ->
            val track = heard ?: return@PlayTracker
            onHeard(
                PcEvent.Play(
                    id = newId(),
                    path = track.folderPath,
                    file = track.displayName,
                    size = track.sizeBytes,
                    durationMs = track.durationMs,
                    startedAt = listen.startedAt,
                    listenedMs = listen.listenedMs,
                    completed = listen.completed,
                ),
            )
        }
    private val moments = MomentTracker()

    @Volatile private var closed = false

    /** Follows the song through its Moments; asleep while nothing plays. */
    private val ticks =
        thread(name = "moments", isDaemon = true) {
            while (!closed) {
                tick()
                if (state.value.playing) Thread.sleep(TICK_MS) else LockSupport.park()
            }
        }

    val positionMs: Long get() = engine.positionMs

    /** Plays [tracks] from [index] on. With [shuffle] the rest follows shuffled. */
    fun play(
        tracks: List<Track>,
        index: Int = 0,
        fromMs: Long = 0,
        shuffle: Boolean = state.value.shuffle,
        /** [tracks] are in the order to play already, whatever [shuffle] says. */
        ordered: Boolean = false,
    ) = synchronized(lock) {
        if (tracks.isEmpty()) return@synchronized
        items = tracks.map(::item)
        val draw = shuffle && !ordered
        order = if (draw) shuffled(index) else items.indices.toList()
        failures = 0
        failed.clear()
        update { it.copy(position = if (draw) 0 else index, shuffle = shuffle) }
        load(play = true, fromMs)
    }

    /** Plays [seed] with the whole [library] after it, in the phone's order for a song found by searching. */
    fun playFromSearch(
        seed: Track,
        library: List<Track>,
    ) = play(SearchQueue.build(seed, library, weightOf), ordered = true)

    fun togglePlaying() = synchronized(lock) { setPlaying(!state.value.playing) }

    fun setPlaying(on: Boolean) =
        synchronized(lock) {
            val current = state.value.current
            if (current == null || on == state.value.playing) return@synchronized
            if (on && gaveUp) {
                // The file may be back by now. If not, this says so again.
                failures = 0
                failed.clear()
                load(play = true)
                return@synchronized
            }
            if (on) engine.play() else engine.pause()
            heard = current
            plays.onPlayingChanged(on, current.id)
            update { it.copy(playing = on, problem = null) }
        }

    fun next() =
        synchronized(lock) {
            failures = 0
            val state = state.value
            when {
                state.position < 0 -> Unit
                state.position < state.queue.lastIndex -> goTo(state.position + 1)
                state.repeat != Repeat.Off -> goTo(0)
            }
        }

    /** Back to the start of the song, or to the one before if it has only just begun. */
    fun previous() =
        synchronized(lock) {
            failures = 0
            val position = state.value.position
            if (positionMs > RESTART_MS || position <= 0) seek(0) else goTo(position - 1)
        }

    /** Plays what is at [position] in the queue. */
    fun jumpTo(position: Int) =
        synchronized(lock) {
            failures = 0
            if (position in state.value.queue.indices) {
                update { it.copy(position = position) }
                load(play = true)
            }
        }

    fun seek(toMs: Long) =
        synchronized(lock) {
            val length = state.value.current?.durationMs ?: return@synchronized
            engine.seek(if (length > 0) toMs.coerceIn(0, length) else toMs.coerceAtLeast(0))
        }

    fun setShuffle(on: Boolean) =
        synchronized(lock) {
            val state = state.value
            if (on == state.shuffle) return@synchronized
            val current = order.getOrNull(state.position)
            order = if (on && current != null) shuffled(current) else items.indices.toList()
            update { it.copy(shuffle = on, position = current?.let(order::indexOf) ?: -1) }
            cueNext()
        }

    fun setRepeat(repeat: Repeat) =
        synchronized(lock) {
            update { it.copy(repeat = repeat) }
            cueNext()
        }

    fun playNext(track: Track) = insert(track) { state.value.position }

    fun addToQueue(track: Track) = insert(track) { order.lastIndex }

    fun remove(position: Int) =
        synchronized(lock) {
            val state = state.value
            // The song playing stays: skipping it is what Next is for.
            if (position !in order.indices || position == state.position) return@synchronized
            val gone = order[position]
            items = items.filterIndexed { index, _ -> index != gone }
            order = order.filter { it != gone }.map { if (it > gone) it - 1 else it }
            update { it.copy(position = if (position < state.position) state.position - 1 else state.position) }
            cueNext()
        }

    fun setVolume(volume: Float) =
        synchronized(lock) {
            val set = volume.coerceIn(0f, 1f)
            // Squared, so the slider feels even: hearing is far from linear.
            engine.setVolume(set * set)
            update { it.copy(volume = set) }
        }

    fun clearProblem() = synchronized(lock) { update { it.copy(problem = null) } }

    /** Ends the open listen, so it is counted, and lets go of the sound card. */
    override fun close() {
        synchronized(lock) {
            engine.pause()
            plays.flush()
            update { it.copy(playing = false) }
        }
        closed = true
        LockSupport.unpark(ticks)
        engine.close()
    }

    private fun insert(
        track: Track,
        after: () -> Int,
    ) = synchronized(lock) {
        if (items.isEmpty()) {
            play(listOf(track))
            return@synchronized
        }
        val at = if (state.value.shuffle) items.size else (after() + 1).coerceAtMost(items.size)
        order = PlayOrder.insert(order, at, 1, after())
        items = items.toMutableList().apply { add(at, item(track)) }
        update { it }
        cueNext()
    }

    private fun item(track: Track) = QueueItem(++lastId, track)

    private fun shuffled(first: Int): List<Int> {
        val weights = DoubleArray(items.size) { weightOf(items[it].track) }
        return PlayOrder.shuffledStartingWith(first, items.size, weights = weights)
    }

    private fun update(change: (PlayerState) -> PlayerState) {
        val before = _state.value
        _state.value = change(before).copy(queue = order.map(items::get))
        if (_state.value.playing && !before.playing) LockSupport.unpark(ticks)
    }

    private fun goTo(position: Int) {
        update { it.copy(position = position) }
        load(play = state.value.playing)
    }

    private fun load(
        play: Boolean,
        fromMs: Long = 0,
    ) {
        cues.clear()
        gaveUp = false
        val item = state.value.queue.getOrNull(state.value.position) ?: return
        plays.onTrackChanged(item.track.id, completed = false, isPlaying = play)
        heard = item.track
        update { it.copy(playing = play, problem = null) }
        val cue = cue(item, fromMs)
        if (cue == null) {
            failed(lastCue)
            return
        }
        currentCue = cue.token
        engine.load(cue, play)
        cueNext()
    }

    /** Null if the song's file is gone; [lastCue] names it either way. */
    private fun cue(
        item: QueueItem,
        fromMs: Long = 0,
    ): Cue? {
        cues[++lastCue] = item
        val file = fileOf(item.track)
        if (file == null) {
            currentCue = if (state.value.queue.getOrNull(state.value.position) == item) lastCue else currentCue
            return null
        }
        val boosts =
            momentsOf(item.track)
                .filter { it.boostPercent > 0 }
                .map { Boost(it.startMs, it.endMs, Moments.boostGain(it.boostPercent)) }
        return Cue(lastCue, file, fromMs, boosts, item.track.durationMs)
    }

    private fun cueNext() {
        val state = state.value
        if (state.position < 0) return
        val following =
            if (state.repeat == Repeat.One) {
                listOf(state.position)
            } else {
                val rest = state.position + 1..state.queue.lastIndex
                if (state.repeat == Repeat.All) rest + (0..state.position) else rest.toList()
            }
        val next =
            following
                .asSequence()
                .map(state.queue::get)
                .filter { it.id !in failed }
                .firstNotNullOfOrNull { cue(it) }
        engine.setNext(next)
    }

    private fun nextStarted(token: Long) {
        val item = cues[token] ?: return
        val position = state.value.queue.indexOfFirst { it.id == item.id }
        if (position < 0) {
            // Taken off the queue at the very moment it began.
            next()
            return
        }
        failures = 0
        currentCue = token
        plays.onTrackChanged(item.track.id, completed = true, isPlaying = state.value.playing)
        heard = item.track
        update { it.copy(position = position) }
        cueNext()
    }

    private fun ended(token: Long) {
        if (token != currentCue) return
        plays.onEnded()
        update { it.copy(position = 0, playing = false) }
        load(play = false)
    }

    private fun failed(token: Long) {
        val item = cues[token] ?: return
        failed += item.id
        if (token != currentCue) {
            cueNext()
            return
        }
        val state = state.value
        val next = (state.position + 1..state.queue.lastIndex).firstOrNull { state.queue[it].id !in failed }
        if (next != null && state.playing && ++failures < MAX_FAILURES) {
            update { it.copy(position = next) }
            load(play = true)
        } else {
            engine.stop()
            gaveUp = true
            plays.onPlayingChanged(false, null)
            update { it.copy(playing = false) }
        }
        update { it.copy(problem = Problem.CantPlay(item.track.title)) }
    }

    private fun outputLost() {
        plays.onPlayingChanged(false, null)
        update { it.copy(playing = false, problem = Problem.NoSound) }
        cueNext()
    }

    private fun tick() =
        synchronized(lock) {
            val state = state.value
            val item = state.queue.getOrNull(state.position)
            if (item == null || !state.playing) {
                if (state.inMoment) update { it.copy(inMoment = false) }
                return@synchronized
            }
            val result = moments.update(item.id, positionMs, momentsOf(item.track))
            if ((result.active != null) != state.inMoment) update { it.copy(inMoment = result.active != null) }
            result.heard?.let { moment ->
                val track = item.track
                onHeard(
                    PcEvent.MomentHeard(
                        id = newId(),
                        path = track.folderPath,
                        file = track.displayName,
                        size = track.sizeBytes,
                        durationMs = track.durationMs,
                        startMs = moment.startMs,
                        endMs = moment.endMs,
                        at = now(),
                    ),
                )
            }
        }

    private fun newId() = UUID.randomUUID().toString()

    private companion object {
        const val TICK_MS = 100L
        const val RESTART_MS = 3_000L

        /** After this many songs in a row that won't play, something else is wrong. */
        const val MAX_FAILURES = 5
    }
}
