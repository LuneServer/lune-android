package dev.luneserver.lune.tv.watchnext

import android.annotation.SuppressLint
import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.tvprovider.media.tv.TvContractCompat
import androidx.tvprovider.media.tv.WatchNextProgram
import dev.luneserver.lune.core.network.artwork.ArtworkSizing
import dev.luneserver.lune.core.network.client.LuneClient
import dev.luneserver.lune.core.network.models.ContinueWatchingItemDTO
import dev.luneserver.lune.core.network.models.HomeUpNextItem
import dev.luneserver.lune.core.network.models.NextUpItemDTO
import dev.luneserver.lune.core.ui.format.LuneFormat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import okhttp3.Request
import java.io.File
import kotlin.coroutines.coroutineContext
import java.security.MessageDigest
import java.time.Instant
import java.time.OffsetDateTime

/**
 * Keeps the Android TV home screen's **Watch Next** row in step with Continue Watching / Next Up
 * (the Android counterpart of the tvOS Top Shelf).
 *
 * Rapid syncs coalesce: a new sync cancels the one in flight. Artwork is fetched with the user's
 * token into a private cache and served to the launcher by [WatchNextArtworkProvider]. Programs are
 * keyed by item id (`internal_provider_id`): unchanged items are updated in place, stale ones are
 * removed, and an item the user removed from the row (browsable = 0) isn't put back.
 *
 * `RestrictedApi` is suppressed for the tvprovider 1.0 false positive: `WatchNextProgram.Builder`'s
 * public setters are inherited from generic base builders that are marked `@RestrictTo`.
 */
@SuppressLint("RestrictedApi")
class WatchNextSync(context: Context, private val client: LuneClient) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var inFlight: Job? = null

    fun sync(
        continueItems: List<ContinueWatchingItemDTO>,
        nextUpItems: List<NextUpItemDTO>,
        combineNextUp: Boolean,
    ) {
        val entries = buildEntries(continueItems, nextUpItems, combineNextUp)
        val previous = inFlight
        inFlight = scope.launch {
            previous?.cancel()
            runCatching { apply(entries) }
                .onFailure { if (it !is kotlinx.coroutines.CancellationException) Log.w(TAG, "Watch Next sync failed", it) }
        }
    }

    /** Removes every Lune program (sign-out, server switch, profile switch). */
    fun clear() {
        val previous = inFlight
        inFlight = scope.launch {
            previous?.cancel()
            runCatching {
                for (existing in queryPrograms()) deleteProgram(existing.id)
                artworkDir(appContext).listFiles()?.forEach { it.delete() }
            }.onFailure { Log.w(TAG, "Watch Next clear failed", it) }
        }
    }

    private suspend fun apply(entries: List<HomeUpNextItem>) {
        // Artwork first, so programs never point at a file that isn't there yet.
        val artwork: Map<String, Uri?> = kotlinx.coroutines.coroutineScope {
            entries.map { entry ->
                async { entry.item.id to cacheArtwork(entry) }
            }.awaitAll().toMap()
        }
        coroutineContext.ensureActive()

        val existing = queryPrograms().associateBy { it.internalProviderId }
        val wanted = entries.map { it.item.id }.toSet()

        for ((providerId, program) in existing) {
            if (providerId == null || providerId !in wanted) deleteProgram(program.id)
        }
        for ((index, entry) in entries.withIndex()) {
            coroutineContext.ensureActive()
            val current = existing[entry.item.id]
            // The user removed it from the row: leave it out until it changes kind (resume ↔ next up).
            if (current != null && !current.isBrowsable && current.watchNextType == watchNextType(entry)) continue
            val program = buildProgram(entry, artwork[entry.item.id], rank = index)
            if (current != null) {
                appContext.contentResolver.update(
                    TvContractCompat.buildWatchNextProgramUri(current.id),
                    program.toContentValues(),
                    null,
                    null,
                )
            } else {
                appContext.contentResolver.insert(
                    TvContractCompat.WatchNextPrograms.CONTENT_URI,
                    program.toContentValues(),
                )
            }
        }

        // Drop artwork no program references any more.
        val keep = artwork.values.mapNotNull { it?.lastPathSegment }.toSet()
        artworkDir(appContext).listFiles()?.forEach { if (it.name !in keep) it.delete() }
    }

    private fun buildProgram(entry: HomeUpNextItem, artworkUri: Uri?, rank: Int): WatchNextProgram {
        val item = entry.item
        val isEpisode = item.kind == "episode"
        val builder = WatchNextProgram.Builder()
            .setType(
                if (isEpisode) TvContractCompat.WatchNextPrograms.TYPE_TV_EPISODE
                else TvContractCompat.WatchNextPrograms.TYPE_MOVIE
            )
            .setWatchNextType(watchNextType(entry))
            .setInternalProviderId(item.id)
            .setIntentUri(deepLink("play", item.id))
            .setLastEngagementTimeUtcMillis(engagementMs(entry, rank))
            .setPosterArtAspectRatio(TvContractCompat.PreviewPrograms.ASPECT_RATIO_16_9)

        if (isEpisode && !item.seriesTitle.isNullOrBlank()) {
            builder.setTitle(item.seriesTitle)
            builder.setEpisodeTitle(item.title)
            item.seasonNumber?.let { builder.setSeasonNumber(it) }
            item.episodeNumber?.let { builder.setEpisodeNumber(it) }
        } else {
            builder.setTitle(item.title)
            item.year?.takeIf { it > 0 }?.let { builder.setReleaseDate(it.toString()) }
        }
        val contextLine = contextLine(entry)
        val overview = item.overview?.trim()?.takeIf { it.isNotEmpty() }
        val description = listOfNotNull(contextLine.takeIf { it.isNotEmpty() }, overview).joinToString(" — ")
        if (description.isNotEmpty()) builder.setDescription(description)
        artworkUri?.let { builder.setPosterArtUri(it) }

        val durationMs = item.durationMs.takeIf { it > 0 } ?: entry.progress?.durationMs ?: 0L
        if (durationMs > 0) builder.setDurationMillis(durationMs.coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
        if (!entry.isNextUp) {
            val position = entry.progress?.positionMs ?: 0L
            if (position > 0) builder.setLastPlaybackPositionMillis(position.coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
        }
        return builder.build()
    }

    /** Downloads (once) the sized 16:9 artwork for [entry] and returns its provider URI. */
    private fun cacheArtwork(entry: HomeUpNextItem): Uri? {
        val path = entry.item.backdropUrl?.takeIf { it.isNotBlank() } ?: entry.item.posterUrl?.takeIf { it.isNotBlank() }
            ?: return null
        val bucket = ArtworkSizing.bucketForDisplayWidth(
            widthDp = ArtworkSizing.WATCH_NEXT_WIDTH_DP,
            density = appContext.resources.displayMetrics.density,
        )
        val name = artworkCacheFilename(path, bucket)
        val dir = artworkDir(appContext).apply { mkdirs() }
        val file = File(dir, name)
        if (!file.isFile || file.length() == 0L) {
            val url = client.resolveArtworkUrl(path, bucket) ?: return null
            val builder = Request.Builder().url(url)
            if (client.isSameOrigin(url)) {
                val token = runCatching { kotlinx.coroutines.runBlocking { client.validAccessToken() } }.getOrNull()
                if (token != null) builder.header("Authorization", "Bearer $token")
            }
            val bytes = runCatching {
                client.httpClient.newCall(builder.build()).execute().use { response ->
                    if (response.isSuccessful) response.body?.bytes() else null
                }
            }.getOrNull() ?: return null
            val tmp = File(dir, "$name.part")
            tmp.writeBytes(bytes)
            if (!tmp.renameTo(file)) {
                tmp.delete()
                return null
            }
        }
        return Uri.Builder()
            .scheme("content")
            .authority("${appContext.packageName}.watchnext")
            .appendPath(name)
            .build()
    }

    private fun queryPrograms(): List<WatchNextProgram> {
        val cursor = appContext.contentResolver.query(
            TvContractCompat.WatchNextPrograms.CONTENT_URI,
            WatchNextProgram.PROJECTION,
            null,
            null,
            null,
        ) ?: return emptyList()
        return cursor.use {
            buildList { while (it.moveToNext()) add(WatchNextProgram.fromCursor(it)) }
        }
    }

    private fun deleteProgram(id: Long) {
        appContext.contentResolver.delete(
            ContentUris.withAppendedId(TvContractCompat.WatchNextPrograms.CONTENT_URI, id),
            null,
            null,
        )
    }

    companion object {
        private const val TAG = "WatchNextSync"

        /** Matches the tvOS Top Shelf's per-section cap. */
        const val MAX_ITEMS = 12

        fun artworkDir(context: Context): File = File(context.cacheDir, "watchnext")

        /** Cache filename incorporating the width bucket so resizing invalidates stale files. */
        fun artworkCacheFilename(path: String, widthBucket: Int): String =
            sha256(ArtworkSizing.withWidth(path, widthBucket)).take(32) + ".jpg"

        fun deepLink(action: String, itemId: String): Uri =
            Uri.Builder().scheme("lune").authority(action).appendQueryParameter("id", itemId).build()

        /**
         * Sentence-case reason-first context line matching `lune-apple` Top Shelf (`85e8469`):
         * leads with why the item is here (`Continue watching` / `Next up`), plus 4K and HDR
         * badges only (never resolution <4K or audio clutter).
         */
        fun contextLine(entry: HomeUpNextItem): String {
            val item = entry.item
            val reason = if (entry.isNextUp) "Next up" else "Continue watching"
            val parts = buildList {
                add(reason)
                if (item.kind == "episode") {
                    LuneFormat.episodeCode(item.seasonNumber, item.episodeNumber, item.absoluteEpisodeNumber)?.let { add(it) }
                }
                val time = if (entry.isNextUp) {
                    LuneFormat.formatDuration(item.durationMs)
                } else {
                    LuneFormat.formatRemaining(entry.progress, item.durationMs)
                }
                if (time.isNotEmpty()) add(time)
                if (LuneFormat.formatResolution(item.videoWidth, item.videoHeight) == "4K") add("4K")
                LuneFormat.formatHdr(item.videoHdr)?.let { add(it) }
            }
            return parts.joinToString(" · ")
        }

        /** Same order as Home: combined by recency, or Continue Watching then Next Up. */
        fun buildEntries(
            continueItems: List<ContinueWatchingItemDTO>,
            nextUpItems: List<NextUpItemDTO>,
            combineNextUp: Boolean,
        ): List<HomeUpNextItem> {
            if (combineNextUp) {
                return LuneClient.combineContinueWatching(continueItems, nextUpItems).take(MAX_ITEMS)
            }
            val resume = LuneClient.combineContinueWatching(continueItems, emptyList()).take(MAX_ITEMS)
            val resumeIds = resume.map { it.item.id }.toSet()
            val next = LuneClient.combineContinueWatching(emptyList(), nextUpItems)
                .filter { it.item.id !in resumeIds }
                .take(MAX_ITEMS)
            return resume + next
        }

        private fun watchNextType(entry: HomeUpNextItem): Int =
            if (entry.isNextUp) TvContractCompat.WatchNextPrograms.WATCH_NEXT_TYPE_NEXT
            else TvContractCompat.WatchNextPrograms.WATCH_NEXT_TYPE_CONTINUE

        /** The launcher orders by engagement time: use the real one, nudged so our order holds on ties. */
        private fun engagementMs(entry: HomeUpNextItem, rank: Int): Long {
            val parsed = parseMs(entry.activityAt).takeIf { it > 0 } ?: System.currentTimeMillis()
            return parsed - rank
        }

        private fun parseMs(iso: String): Long =
            runCatching { Instant.parse(iso).toEpochMilli() }.getOrElse {
                runCatching { OffsetDateTime.parse(iso).toInstant().toEpochMilli() }.getOrDefault(0L)
            }

        private fun sha256(value: String): String =
            MessageDigest.getInstance("SHA-256").digest(value.toByteArray())
                .joinToString("") { "%02x".format(it) }
    }
}
