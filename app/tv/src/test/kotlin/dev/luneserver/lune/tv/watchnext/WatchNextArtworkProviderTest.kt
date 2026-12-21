package dev.luneserver.lune.tv.watchnext

import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.FileNotFoundException
import java.nio.file.Files

class WatchNextArtworkProviderTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun resolvesValidWatchNextArtworkFilename() {
        val artworkDir = tempFolder.newFolder("watchnext")
        val name = WatchNextSync.artworkCacheFilename("/api/v1/items/abc/artwork/backdrop?v=1", 720)
        val expected = File(artworkDir, name).apply { writeBytes(byteArrayOf(0xFF.toByte(), 0xD8.toByte())) }

        val resolved = WatchNextArtworkProvider.resolveArtworkFile(artworkDir, name)

        assertEquals(expected.canonicalFile, resolved)
    }

    @Test
    fun resolvesBoundaryHexLengths() {
        val artworkDir = tempFolder.newFolder("watchnext")
        val shortName = "0123456789abcdef.jpg"
        val longName = "0123456789abcdef".repeat(4) + ".jpg"
        val shortFile = File(artworkDir, shortName).apply { writeText("img") }
        val longFile = File(artworkDir, longName).apply { writeText("img") }

        assertEquals(shortFile.canonicalFile, WatchNextArtworkProvider.resolveArtworkFile(artworkDir, shortName))
        assertEquals(longFile.canonicalFile, WatchNextArtworkProvider.resolveArtworkFile(artworkDir, longName))
    }

    @Test
    fun rejectsMissingFileAndDirectory() {
        val artworkDir = tempFolder.newFolder("watchnext")
        val missingName = "0123456789abcdef0123456789abcdef.jpg"
        assertThrowsFileNotFound {
            WatchNextArtworkProvider.resolveArtworkFile(artworkDir, missingName)
        }

        val dirName = "fedcba9876543210fedcba9876543210.jpg"
        File(artworkDir, dirName).mkdir()
        assertThrowsFileNotFound {
            WatchNextArtworkProvider.resolveArtworkFile(artworkDir, dirName)
        }
    }

    @Test
    fun rejectsInvalidAndTraversalNames() {
        val artworkDir = tempFolder.newFolder("watchnext")
        val secretFile = File(tempFolder.root, "0123456789abcdef.jpg").apply { writeText("secret") }
        val nestedDir = File(artworkDir, "sub").apply { mkdir() }
        File(nestedDir, "0123456789abcdef.jpg").writeText("nested")

        val invalidNames = listOf(
            null,
            "",
            " ",
            ".",
            "..",
            "../${secretFile.name}",
            "..\\${secretFile.name}",
            "sub/0123456789abcdef.jpg",
            "sub\\0123456789abcdef.jpg",
            "/etc/passwd",
            "0123456789abcdef.jpg\u0000.png",
            "0123456789abcdef.jpg\n",
            "0123456789abcdef.png",
            "0123456789ABCDEF.jpg",
            "0123456789abcde.jpg", // 15 hex chars (too short)
            "0123456789abcdef".repeat(4) + "a.jpg", // 65 hex chars (too long)
            "0123456789abcdef.jpg.part",
            "..%2f0123456789abcdef.jpg",
        )

        for (candidate in invalidNames) {
            assertThrowsFileNotFound("Expected rejection for $candidate") {
                WatchNextArtworkProvider.resolveArtworkFile(artworkDir, candidate)
            }
        }
    }

    @Test
    fun rejectsSymlinkEscapingArtworkDir() {
        val artworkDir = tempFolder.newFolder("watchnext")
        // Sibling dir with matching prefix ("watchnext-outside") also verifies separator boundary checks.
        val outsideDir = tempFolder.newFolder("watchnext-outside")
        val outsideFile = File(outsideDir, "secret.txt").apply { writeText("secret") }
        val symlinkName = "0123456789abcdef0123456789abcdef.jpg"
        val symlinkPath = artworkDir.toPath().resolve(symlinkName)
        Files.createSymbolicLink(symlinkPath, outsideFile.toPath())

        assertThrowsFileNotFound {
            WatchNextArtworkProvider.resolveArtworkFile(artworkDir, symlinkName)
        }
    }

    private fun assertThrowsFileNotFound(message: String? = null, block: () -> Unit) {
        try {
            block()
            fail(message ?: "Expected FileNotFoundException")
        } catch (_: FileNotFoundException) {
            // Expected
        }
    }
}
