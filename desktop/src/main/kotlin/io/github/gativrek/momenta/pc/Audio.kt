package io.github.gativrek.momenta.pc

import java.io.File
import java.io.InputStream
import java.util.Locale
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioSystem
import javax.sound.sampled.SourceDataLine

/** Everything is decoded to this: 48 kHz, 16-bit, stereo. */
const val RATE = 48_000
const val FRAME_BYTES = 4

/** Turns a music file into raw samples. */
fun interface Decoder {
    fun open(
        file: File,
        fromMs: Long,
    ): InputStream
}

/** Where samples go. [framesPlayed] is what the listener has heard, not what was written. */
interface AudioOutput : AutoCloseable {
    val framesPlayed: Long

    fun start()

    /** Holds the sound where it is. */
    fun stop()

    /** Throws away what was written but not heard yet. */
    fun flush()

    /** Waits while the buffer is full. */
    fun write(
        samples: ByteArray,
        length: Int,
    )
}

/** Runs FFmpeg as its own process and reads the samples from it. */
class FfmpegDecoder(
    private val program: File,
) : Decoder {
    override fun open(
        file: File,
        fromMs: Long,
    ): InputStream {
        val process =
            ProcessBuilder(
                program.path,
                "-v",
                "error",
                "-nostdin",
                "-ss",
                String.format(Locale.ROOT, "%.3f", fromMs / 1000.0),
                // "file:" so that no name can be taken for a web address or an option.
                "-i",
                "file:" + file.path,
                "-map",
                "0:a:0",
                "-vn",
                "-f",
                "s16le",
                "-ac",
                "2",
                "-ar",
                RATE.toString(),
                "-",
            ).redirectError(ProcessBuilder.Redirect.DISCARD).start()
        process.outputStream.close()
        return object : InputStream() {
            private val samples = process.inputStream

            override fun read(): Int = samples.read()

            override fun read(
                b: ByteArray,
                off: Int,
                len: Int,
            ): Int = samples.read(b, off, len)

            override fun close() {
                process.destroyForcibly()
                samples.close()
            }
        }
    }
}

/** The PC's default sound device. Opened on first use. */
class SoundCard : AudioOutput {
    private var line: SourceDataLine? = null

    private fun open(): SourceDataLine =
        line ?: AudioFormat(RATE.toFloat(), 16, 2, true, false).let { format ->
            AudioSystem.getSourceDataLine(format).also {
                it.open(format, RATE * FRAME_BYTES * BUFFER_MS / 1000)
                line = it
            }
        }

    override val framesPlayed: Long get() = line?.longFramePosition ?: 0

    override fun start() = open().start()

    override fun stop() {
        line?.stop()
    }

    override fun flush() {
        line?.flush()
    }

    override fun write(
        samples: ByteArray,
        length: Int,
    ) {
        open().write(samples, 0, length)
    }

    override fun close() {
        line?.close()
        line = null
    }

    private companion object {
        const val BUFFER_MS = 200
    }
}
