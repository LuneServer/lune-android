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
        val ctx = context ?: throw FileNotFoundException("Artwork not found")
        val name = uri.pathSegments.singleOrNull() ?: throw FileNotFoundException("Artwork not found")
        val file = resolveArtworkFile(WatchNextSync.artworkDir(ctx), name)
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

    internal companion object {
        private val SAFE_NAME = Regex("\\A[a-f0-9]{16,64}\\.jpg\\z")

        /**
         * Validates [name] and resolves it strictly inside [artworkDir], blocking path traversal
         * and symlink escapes before any file access.
         */
        @Throws(FileNotFoundException::class)
        fun resolveArtworkFile(artworkDir: File, name: String?): File {
            if (name.isNullOrEmpty() || !SAFE_NAME.matches(name)) {
                throw FileNotFoundException("Invalid artwork name")
            }
            val canonicalDir = artworkDir.canonicalFile
            val basePath = canonicalDir.toPath()
            val resolvedPath = basePath.resolve(name).normalize()
            if (!resolvedPath.startsWith(basePath)) {
                throw FileNotFoundException("Invalid artwork path")
            }
            val canonicalFile = resolvedPath.toFile().canonicalFile
            val canonicalDirPrefix = canonicalDir.path.let {
                if (it.endsWith(File.separator)) it else it + File.separator
            }
            if (!canonicalFile.toPath().startsWith(basePath) ||
                !canonicalFile.canonicalPath.startsWith(canonicalDirPrefix)
            ) {
                throw FileNotFoundException("Invalid artwork path")
            }
            if (!canonicalFile.isFile) {
                throw FileNotFoundException("Artwork not found")
            }
            return canonicalFile
        }
    }
}
