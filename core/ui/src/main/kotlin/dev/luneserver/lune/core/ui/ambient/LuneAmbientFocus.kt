package dev.luneserver.lune.core.ui.ambient

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.ImageBitmap

/**
 * Coordinates which artwork currently tints "The Screen-Lit Room" behind the signed-in shell
 * (`lune-apple` `LuneAmbientFocus.swift`).
 *
 * Screens call [setArtwork] (with an owner key so an outgoing screen cannot clear a newly entered
 * screen's wash) or [prepareArtwork] to pre-render the next image while focus settles.
 */
@Stable
class LuneAmbientFocus {
    var committedPath: String? by mutableStateOf(null)
        private set

    var upcomingPath: String? by mutableStateOf(null)
        private set

    /** The latest baked full-screen ambient bitmap, reused by [LuneAmbientWashSlice]. */
    var currentBitmap: ImageBitmap? by mutableStateOf(null)
        internal set

    private var activeOwner: String? = null

    /** Publishes [path] as the active room tint for [owner]. */
    fun setArtwork(owner: String, path: String?) {
        activeOwner = owner
        committedPath = path?.takeIf { it.isNotBlank() }
    }

    /** Hints the next artwork to render into the cache before [setArtwork] commits it. */
    fun prepareArtwork(path: String?) {
        upcomingPath = path?.takeIf { it.isNotBlank() }
    }

    /** Clears the room tint only if [owner] still owns it. */
    fun clear(owner: String) {
        if (activeOwner == owner) {
            activeOwner = null
            committedPath = null
            upcomingPath = null
        }
    }
}

val LocalLuneAmbientFocus = staticCompositionLocalOf<LuneAmbientFocus?> { null }
