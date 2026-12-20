package dev.luneserver.lune.core.network

import dev.luneserver.lune.core.network.artwork.ArtworkSizing
import dev.luneserver.lune.core.network.auth.InMemoryTokenStore
import dev.luneserver.lune.core.network.client.LuneClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ArtworkSizingTests {

    @Test
    fun bucketForPixelWidthRoundsUpToNextBucketAndCaps() {
        assertEquals(160, ArtworkSizing.bucketForPixelWidth(0f))
        assertEquals(160, ArtworkSizing.bucketForPixelWidth(-50f))
        assertEquals(160, ArtworkSizing.bucketForPixelWidth(Float.NaN))
        assertEquals(160, ArtworkSizing.bucketForPixelWidth(1f))
        assertEquals(160, ArtworkSizing.bucketForPixelWidth(160f))
        assertEquals(360, ArtworkSizing.bucketForPixelWidth(160.1f))
        assertEquals(360, ArtworkSizing.bucketForPixelWidth(360f))
        assertEquals(720, ArtworkSizing.bucketForPixelWidth(361f))
        assertEquals(720, ArtworkSizing.bucketForPixelWidth(720f))
        assertEquals(1280, ArtworkSizing.bucketForPixelWidth(721f))
        assertEquals(1280, ArtworkSizing.bucketForPixelWidth(1280f))
        assertEquals(1920, ArtworkSizing.bucketForPixelWidth(1281f))
        assertEquals(1920, ArtworkSizing.bucketForPixelWidth(1920f))
        assertEquals(2560, ArtworkSizing.bucketForPixelWidth(1921f))
        assertEquals(2560, ArtworkSizing.bucketForPixelWidth(2560f))
        assertEquals(2560, ArtworkSizing.bucketForPixelWidth(3840f))
        assertEquals(2560, ArtworkSizing.bucketForPixelWidth(7680f))
    }

    @Test
    fun bucketForDisplayWidthCovers1080pAnd4kTvSurfaces() {
        // 1080p Android TV: 960dp x 540dp at 2.0x density
        assertEquals(360, ArtworkSizing.bucketForDisplayWidth(132f, 2f)) // poster card (264px)
        assertEquals(720, ArtworkSizing.bucketForDisplayWidth(220f, 2f)) // continue watching card (440px)
        assertEquals(720, ArtworkSizing.bucketForDisplayWidth(232f, 2f)) // episode card (464px)
        assertEquals(1280, ArtworkSizing.bucketForDisplayWidth(380f, 2f)) // player up-next card (760px)
        assertEquals(1920, ArtworkSizing.bucketForDisplayWidth(960f, 2f)) // full-screen hero (1920px)

        // 4K Android TV: 960dp x 540dp at 4.0x density
        assertEquals(720, ArtworkSizing.bucketForDisplayWidth(132f, 4f)) // poster card (528px)
        assertEquals(1280, ArtworkSizing.bucketForDisplayWidth(220f, 4f)) // continue watching card (880px)
        assertEquals(1280, ArtworkSizing.bucketForDisplayWidth(232f, 4f)) // episode card (928px)
        assertEquals(1920, ArtworkSizing.bucketForDisplayWidth(380f, 4f)) // player up-next card (1520px)
        assertEquals(2560, ArtworkSizing.bucketForDisplayWidth(960f, 4f)) // full-screen 4K hero (3840px -> cap 2560)

        // Custom cap & invalid inputs
        assertEquals(1280, ArtworkSizing.bucketForDisplayWidth(960f, 4f, maxBucket = 1280))
        assertEquals(160, ArtworkSizing.bucketForDisplayWidth(0f, 4f))
        assertEquals(160, ArtworkSizing.bucketForDisplayWidth(132f, 0f))
    }

    @Test
    fun supportsWidthParamOnlyForResizableLuneEndpoints() {
        // Supported: items, series, collections poster/backdrop
        assertTrue(ArtworkSizing.supportsWidthParam("/api/v1/items/abc/artwork/poster"))
        assertTrue(ArtworkSizing.supportsWidthParam("/api/v1/items/abc/artwork/backdrop?v=123"))
        assertTrue(ArtworkSizing.supportsWidthParam("/api/v1/series/artwork/ovr1/poster?v=a1"))
        assertTrue(ArtworkSizing.supportsWidthParam("/api/v1/series/artwork/ovr1/backdrop"))
        assertTrue(ArtworkSizing.supportsWidthParam("/api/v1/collections/col1/artwork/poster?v=z9"))
        assertTrue(ArtworkSizing.supportsWidthParam("/api/v1/collections/col1/artwork/backdrop"))
        assertTrue(ArtworkSizing.supportsWidthParam("https://lune.example.com/api/v1/items/abc/artwork/poster?v=1"))

        // Unsupported: chapters, people/cast, trickplay, avatars, external URLs
        assertFalse(ArtworkSizing.supportsWidthParam("/api/v1/items/abc/artwork/chapters/0"))
        assertFalse(ArtworkSizing.supportsWidthParam("/api/v1/items/abc/artwork/chapters/0?v=123"))
        assertFalse(ArtworkSizing.supportsWidthParam("/api/v1/artwork/people/actor.jpg"))
        assertFalse(ArtworkSizing.supportsWidthParam("/api/v1/items/abc/trickplay/0.jpg?v=1"))
        assertFalse(ArtworkSizing.supportsWidthParam("/api/v1/users/u1/avatar"))
        assertFalse(ArtworkSizing.supportsWidthParam("https://image.tmdb.org/t/p/w500/poster.jpg"))
        assertFalse(ArtworkSizing.supportsWidthParam("content://dev.luneserver.lune.tv.watchnext/abc.jpg"))
        assertFalse(ArtworkSizing.supportsWidthParam(""))
    }

    @Test
    fun withWidthHandlesQueryStringsFragmentsAndExistingW() {
        assertEquals(
            "/api/v1/items/abc/artwork/poster?w=360",
            ArtworkSizing.withWidth("/api/v1/items/abc/artwork/poster", 360),
        )
        assertEquals(
            "/api/v1/items/abc/artwork/poster?v=15bpeuq&w=720",
            ArtworkSizing.withWidth("/api/v1/items/abc/artwork/poster?v=15bpeuq", 720),
        )
        assertEquals(
            "/api/v1/items/abc/artwork/backdrop?v=3x0n22&foo=bar&w=2560",
            ArtworkSizing.withWidth("/api/v1/items/abc/artwork/backdrop?v=3x0n22&foo=bar", 3840),
        )
        assertEquals(
            "/api/v1/items/abc/artwork/poster?v=abc&w=1280",
            ArtworkSizing.withWidth("/api/v1/items/abc/artwork/poster?v=abc&w=160", 1280),
        )
        assertEquals(
            "/api/v1/items/abc/artwork/poster?v=abc&w=1280",
            ArtworkSizing.withWidth("/api/v1/items/abc/artwork/poster?w=160&v=abc", 1280),
        )
        assertEquals(
            "/api/v1/items/abc/artwork/poster?show=1&w=360",
            ArtworkSizing.withWidth("/api/v1/items/abc/artwork/poster?show=1", 360),
        )
        assertEquals(
            "/api/v1/items/abc/artwork/poster?w=360",
            ArtworkSizing.withWidth("/api/v1/items/abc/artwork/poster?", 360),
        )
        assertEquals(
            "/api/v1/items/abc/artwork/poster?v=1&w=720#top",
            ArtworkSizing.withWidth("/api/v1/items/abc/artwork/poster?v=1#top", 720),
        )

        // Unsupported endpoints stay completely untouched
        val chapterUrl = "/api/v1/items/abc/artwork/chapters/2?v=99"
        assertEquals(chapterUrl, ArtworkSizing.withWidth(chapterUrl, 720))
        val personUrl = "/api/v1/artwork/people/profile.jpg"
        assertEquals(personUrl, ArtworkSizing.withWidth(personUrl, 360))
        val tmdbUrl = "https://image.tmdb.org/t/p/w500/abc.jpg"
        assertEquals(tmdbUrl, ArtworkSizing.withWidth(tmdbUrl, 720))
    }

    @Test
    fun clientResolveArtworkUrlRestrictsWidthToSameOrigin() {
        val client = LuneClient(initialBaseUrl = "https://media.example.com", tokenStore = InMemoryTokenStore())

        assertEquals(
            "https://media.example.com/api/v1/items/123/artwork/poster?v=1&w=720",
            client.resolveArtworkUrl("/api/v1/items/123/artwork/poster?v=1", 720),
        )
        assertEquals(
            "https://media.example.com/api/v1/series/artwork/s1/backdrop?w=2560",
            client.resolveArtworkUrl("https://media.example.com/api/v1/series/artwork/s1/backdrop", 2560),
        )
        assertEquals(
            "https://media.example.com/api/v1/items/123/artwork/chapters/0?v=1",
            client.resolveArtworkUrl("/api/v1/items/123/artwork/chapters/0?v=1", 720),
        )
        assertEquals(
            "https://media.example.com/api/v1/artwork/people/p1.jpg",
            client.resolveArtworkUrl("/api/v1/artwork/people/p1.jpg", 360),
        )
        // Different origin is never modified even if path resembles Lune's
        val external = "https://other.example.com/api/v1/items/123/artwork/poster?v=1"
        assertEquals(external, client.resolveArtworkUrl(external, 720))
        assertNull(client.resolveArtworkUrl(null, 720))
        assertNull(client.resolveArtworkUrl("   ", 720))
    }
}
