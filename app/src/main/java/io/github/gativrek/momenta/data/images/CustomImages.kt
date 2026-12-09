package io.github.gativrek.momenta.data.images

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest

/**
 * Pictures the owner picked for artists and playlists. Each is copied into the app's own
 * storage (scaled down, as a JPEG), so it stays when the original is moved or deleted.
 * A new picture gets a new file name, so image caches never show the old one.
 */
class CustomImages(
    private val dir: File,
    private val resolver: ContentResolver,
) {
    private val state = MutableStateFlow(scan())

    /** Key ([artistKey], [playlistKey]) to its picture. */
    val images: StateFlow<Map<String, File>> = state.asStateFlow()

    /** Copies [uri] in as [key]'s picture. False if it couldn't be read as an image. */
    suspend fun set(
        key: String,
        uri: Uri,
    ): Boolean =
        withContext(Dispatchers.IO) {
            val bitmap = decodeScaled(uri) ?: return@withContext false
            dir.mkdirs()
            val file = File(dir, "$key$SEPARATOR${System.currentTimeMillis()}.jpg")
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, QUALITY, it) }
            bitmap.recycle()
            filesFor(key).filter { it != file }.forEach(File::delete)
            state.update { it + (key to file) }
            true
        }

    suspend fun clear(key: String) =
        withContext(Dispatchers.IO) {
            filesFor(key).forEach(File::delete)
            state.update { it - key }
        }

    private fun filesFor(key: String): List<File> =
        dir.listFiles().orEmpty().filter { it.name.substringBefore(SEPARATOR) == key }

    private fun scan(): Map<String, File> =
        dir
            .listFiles()
            .orEmpty()
            .filter { SEPARATOR in it.name }
            .groupBy { it.name.substringBefore(SEPARATOR) }
            .mapValues { (_, files) -> files.maxBy { it.name } }

    /** Decoded at no more than about [MAX_SIDE] pixels on its longer side. */
    private fun decodeScaled(uri: Uri): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) } ?: return null
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX_SIDE) sample *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        return resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
    }

    companion object {
        private const val SEPARATOR = '@'
        private const val MAX_SIDE = 1024
        private const val QUALITY = 90

        /** By name, not MediaStore ID, so the picture survives a rescan. */
        fun artistKey(name: String?): String = "artist-" + sha1(name.orEmpty().trim().lowercase())

        fun playlistKey(id: Long): String = "playlist-$id"

        private fun sha1(text: String): String =
            MessageDigest
                .getInstance("SHA-1")
                .digest(text.toByteArray())
                .joinToString("") { "%02x".format(it) }
                .take(16)
    }
}
