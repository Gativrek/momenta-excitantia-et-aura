package io.github.gativrek.momenta.pc

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.jetbrains.skia.Image
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/** The covers inside the music files, taken out once by FFmpeg and kept in [cache]. */
class Covers(
    private val ffmpeg: File,
    private val cache: File,
) {
    private val dispatcher = Dispatchers.IO.limitedParallelism(3)
    private val locks = Array(16) { Mutex() }
    private val loaded =
        object : LinkedHashMap<String, ImageBitmap>(64, 0.75f, true) {
            override fun removeEldestEntry(eldest: Map.Entry<String, ImageBitmap>) = size > MAX_LOADED
        }

    /** What [load] would give, if it's at hand. */
    fun ready(
        file: File,
        large: Boolean,
    ): ImageBitmap? = synchronized(loaded) { loaded["${file.path}|$large"] }

    /** Null for a file without a cover. */
    suspend fun load(
        file: File,
        large: Boolean,
    ): ImageBitmap? =
        ready(file, large) ?: withContext(dispatcher) {
            try {
                val name = name(file)
                val picture = File(cache, name + if (large) "-l.jpg" else "-s.jpg")
                val none = File(cache, "$name.none")
                locks[name.hashCode().mod(locks.size)].withLock {
                    if (!picture.isFile && !none.isFile) extract(file, name, none)
                }
                if (!picture.isFile) return@withContext null
                Image.makeFromEncoded(picture.readBytes()).toComposeImageBitmap().also {
                    synchronized(loaded) { loaded["${file.path}|$large"] = it }
                }
            } catch (_: IOException) {
                null
            } catch (_: IllegalArgumentException) {
                null // Not a picture after all.
            }
        }

    private fun extract(
        file: File,
        name: String,
        none: File,
    ) {
        if (!file.isFile) return
        cache.mkdirs()
        val made =
            listOf("s" to SMALL_PX, "l" to LARGE_PX).map { (kind, px) ->
                Triple(kind, px, File(cache, "$name-$kind.part.jpg"))
            }
        val command = mutableListOf(ffmpeg.path, "-v", "error", "-nostdin", "-y", "-i", "file:" + file.path)
        made.forEach { (_, px, part) ->
            command += listOf("-map", "0:v:0", "-frames:v", "1", "-update", "1", "-q:v", "3")
            command += listOf("-vf", "scale=$px:$px:force_original_aspect_ratio=increase", "file:" + part.path)
        }
        val process =
            ProcessBuilder(command)
                .redirectErrorStream(true)
                .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                .start()
        if (!process.waitFor(20, TimeUnit.SECONDS)) {
            process.destroyForcibly()
            return
        }
        if (process.exitValue() == 0) {
            made.forEach { (kind, _, part) -> part.renameTo(File(cache, "$name-$kind.jpg")) }
        } else {
            made.forEach { (_, _, part) -> part.delete() }
            none.createNewFile()
        }
    }

    /** Changes with the file, so a new cover is picked up. */
    private fun name(file: File): String =
        MessageDigest
            .getInstance("SHA-1")
            .digest("${file.path}|${file.length()}|${file.lastModified()}".toByteArray())
            .joinToString("") { "%02x".format(it) }

    private companion object {
        const val SMALL_PX = 128
        const val LARGE_PX = 640
        const val MAX_LOADED = 400
    }
}
