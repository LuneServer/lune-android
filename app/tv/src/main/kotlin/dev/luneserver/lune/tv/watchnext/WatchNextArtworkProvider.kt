package dev.luneserver.lune.tv.watchnext

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.File
import java.io.FileNotFoundException

/**
 * Read-only provider for the Watch Next artwork that [WatchNextSync] pre-fetches into the cache.
 *
 * Lune artwork needs a Bearer token, which the launcher can't send, so (like the tvOS Top Shelf's
 * App Group cache) the app downloads each image once and the launcher reads it from here. Only flat
 * `<hash>.jpg` names inside the Watch Next cache directory are served.
 */
class WatchNextArtworkProvider : ContentProvider() {
    override fun onCreate(): Boolean = true

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if (mode != "r") throw SecurityException("Watch Next artwork is read-only")
        val name = uri.lastPathSegment ?: throw FileNotFoundException(uri.toString())
        if (!SAFE_NAME.matches(name)) throw FileNotFoundException(uri.toString())
        val ctx = context ?: throw FileNotFoundException(uri.toString())
        val file = File(WatchNextSync.artworkDir(ctx), name)
        if (!file.isFile) throw FileNotFoundException(uri.toString())
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun getType(uri: Uri): String = "image/jpeg"

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor? = null

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0

    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0

    private companion object {
        val SAFE_NAME = Regex("^[a-f0-9]{16,64}\\.jpg$")
    }
}
