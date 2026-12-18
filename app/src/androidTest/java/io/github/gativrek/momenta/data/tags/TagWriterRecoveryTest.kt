package io.github.gativrek.momenta.data.tags

import android.content.ContentUris
import android.content.ContentValues
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * [TagWriter.recover] against a real MediaStore file, with the work files planted by hand as
 * a crash would leave them. The file is the app's own (inserted by it), so it can be written
 * without asking, which needs Android 10 or later.
 */
@RunWith(AndroidJUnit4::class)
class TagWriterRecoveryTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val resolver = context.contentResolver
    private val workDir = File(context.noBackupFilesDir, "tag-edits")
    private val original = ByteArray(48_000) { (it * 7 + 3).toByte() }
    private lateinit var uri: Uri
    private var id = 0L

    @Before
    fun setUp() {
        assumeTrue("App-owned MediaStore writes need Android 10+", Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
        workDir.deleteRecursively()
        val values =
            ContentValues().apply {
                put(MediaStore.Audio.Media.DISPLAY_NAME, "momenta-recovery-test-${System.nanoTime()}.mp3")
                put(MediaStore.Audio.Media.MIME_TYPE, "audio/mpeg")
                put(MediaStore.Audio.Media.RELATIVE_PATH, "Music/MomentaTest")
                put(MediaStore.Audio.Media.IS_PENDING, 1)
            }
        uri =
            requireNotNull(
                resolver.insert(MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), values),
            )
        id = ContentUris.parseId(uri)
        write(original)
        resolver.update(uri, ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) }, null, null)
    }

    @After
    fun tearDown() {
        if (::uri.isInitialized) resolver.delete(uri, null, null)
        workDir.deleteRecursively()
    }

    @Test
    fun crashWhileOverwritingIsRepairedFromTheBackup() {
        // As if the power went mid-overwrite: the original is half new, half gone; backup and journal are there.
        workDir.mkdirs()
        File(workDir, "$id.orig").writeBytes(original)
        File(workDir, "$id.journal").writeText(uri.toString())
        write(ByteArray(10_000) { 0x55 })

        runBlocking { TagWriter(context).recover() }

        assertArrayEquals(original, read())
        assertEquals(emptyList<String>(), workDir.list().orEmpty().toList())
    }

    @Test
    fun anEditedCopyWithNoJournalIsDroppedAndTheOriginalLeftAlone() {
        // As if the crash came before the original was touched: only the copy being edited exists.
        workDir.mkdirs()
        File(workDir, "$id.new").writeBytes(ByteArray(20_000) { 0x11 })

        runBlocking { TagWriter(context).recover() }

        assertArrayEquals(original, read())
        assertEquals(emptyList<String>(), workDir.list().orEmpty().toList())
    }

    private fun write(bytes: ByteArray) {
        requireNotNull(resolver.openOutputStream(uri, "wt")).use { it.write(bytes) }
    }

    private fun read(): ByteArray = requireNotNull(resolver.openInputStream(uri)).use { it.readBytes() }
}
