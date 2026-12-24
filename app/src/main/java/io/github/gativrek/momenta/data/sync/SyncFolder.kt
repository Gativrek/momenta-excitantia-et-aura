package io.github.gativrek.momenta.data.sync

import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import java.io.IOException

/** The folder shared with the PC, as far as the sync needs one. */
interface SyncFolder {
    fun names(): Set<String>

    fun read(name: String): String

    /** Creates the file or replaces what's in it. */
    fun write(
        name: String,
        text: String,
    )
}

/** A folder the user picked in Android's folder picker. */
class PickedFolder(
    private val resolver: ContentResolver,
    private val tree: Uri,
) : SyncFolder {
    private val treeId = DocumentsContract.getTreeDocumentId(tree)

    override fun names(): Set<String> = files().keys

    override fun read(name: String): String {
        val file = files()[name] ?: throw IOException("$name is gone")
        val stream = resolver.openInputStream(file) ?: throw IOException("Couldn't open $name")
        return stream.use { it.readBytes().decodeToString() }
    }

    override fun write(
        name: String,
        text: String,
    ) {
        val file =
            files()[name]
                // A generic type, so Android keeps the name exactly as given.
                ?: DocumentsContract.createDocument(
                    resolver,
                    DocumentsContract.buildDocumentUriUsingTree(tree, treeId),
                    "application/octet-stream",
                    name,
                )
                ?: throw IOException("Couldn't create $name")
        val stream = resolver.openOutputStream(file, "wt") ?: throw IOException("Couldn't write $name")
        stream.use { it.write(text.encodeToByteArray()) }
    }

    private fun files(): Map<String, Uri> {
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, treeId)
        val columns = arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME)
        val cursor =
            resolver.query(children, columns, null, null, null) ?: throw IOException("Couldn't open the folder")
        return cursor.use {
            buildMap {
                while (it.moveToNext()) {
                    put(it.getString(1), DocumentsContract.buildDocumentUriUsingTree(tree, it.getString(0)))
                }
            }
        }
    }
}
