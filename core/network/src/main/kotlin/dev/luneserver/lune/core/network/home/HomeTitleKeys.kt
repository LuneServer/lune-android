package dev.luneserver.lune.core.network.home

import dev.luneserver.lune.core.network.models.HomeUpNextItem
import dev.luneserver.lune.core.network.models.MediaItemSummaryDTO
import dev.luneserver.lune.core.network.models.MediaListQuery
import dev.luneserver.lune.core.network.models.RecentlyAddedEntryDTO
import dev.luneserver.lune.core.network.models.SeriesSummaryDTO
import java.time.LocalDate

/**
 * Title deduplication ("Nothing Twice") and daily unwatched picks for Home,
 * ported from `lune-apple` (`Packages/LuneKit/Sources/LuneKit/Home/HomeTitleKeys.swift`).
 */
object HomeTitleKeys {
    const val WATCHLIST_VISIBLE_COUNT = 15

    fun seriesKey(libraryId: String, title: String): String =
        "series:$libraryId::${title.lowercase()}"

    fun keys(item: MediaItemSummaryDTO): List<String> = buildList {
        add("item:${item.id}")
        if (item.kind == "episode" && !item.seriesTitle.isNullOrEmpty()) {
            add(seriesKey(item.libraryId, item.seriesTitle!!))
        }
    }

    fun keys(series: SeriesSummaryDTO): List<String> =
        listOf(seriesKey(series.libraryId, series.title))

    fun keys(entry: RecentlyAddedEntryDTO): List<String> = when {
        entry.isSeries && entry.series != null -> keys(entry.series!!)
        entry.item != null -> keys(entry.item!!)
        else -> emptyList()
    }

    fun keys(entry: HomeUpNextItem): List<String> = keys(entry.item)

    /**
     * Filters My List and Recently Added shelves in page order so nothing shown in the stage
     * (hero + Continue Watching / Next Up) or earlier shelves is repeated below. Empty shelves
     * stay empty and should be hidden rather than padded.
     */
    fun dedupeRows(
        seen: HomeSeenTitles,
        watchlist: List<MediaItemSummaryDTO>,
        recent: List<List<RecentlyAddedEntryDTO>>,
        watchlistVisibleCount: Int = WATCHLIST_VISIBLE_COUNT,
    ): HomeDedupedRows {
        val mutableSeen = seen.keys.toMutableSet()
        val visibleWatchlist = watchlist
            .filter { item -> keys(item).none { it in mutableSeen } }
            .take(watchlistVisibleCount.coerceAtLeast(0))
        visibleWatchlist.forEach { mutableSeen.addAll(keys(it)) }

        val dedupedShelves = recent.map { entries ->
            entries.filter { entry -> keys(entry).none { it in mutableSeen } }
        }
        return HomeDedupedRows(watchlist = visibleWatchlist, recent = dedupedShelves)
    }
}

data class HomeSeenTitles(val keys: Set<String> = emptySet()) {
    constructor(
        upNext: List<HomeUpNextItem>,
        featuredKeys: List<String> = emptyList(),
    ) : this(upNext.flatMap { HomeTitleKeys.keys(it) }.toSet() + featuredKeys)

    fun containsAny(candidates: List<String>): Boolean = candidates.any { it in keys }
}

data class HomeDedupedRows(
    val watchlist: List<MediaItemSummaryDTO>,
    val recent: List<List<RecentlyAddedEntryDTO>>,
)

/**
 * Picks for Home's hero when nothing is in progress: highly rated unwatched movies, shuffled
 * deterministically once per calendar day (matching `lune-apple` `HomeUnwatchedPicks`).
 */
object HomeUnwatchedPicks {
    val query = MediaListQuery(
        kind = "movie",
        watched = "unwatched",
        sort = "rating",
        limit = 30,
    )

    fun <T> dailyShuffled(list: List<T>, date: LocalDate = LocalDate.now()): List<T> {
        if (list.size <= 1) return list
        val out = list.toMutableList()
        var seed = date.year * 400 + (date.monthValue - 1) * 32 + date.dayOfMonth
        for (i in out.size - 1 downTo 1) {
            seed = ((seed.toLong() * 1_103_515_245L + 12_345L) and 0x7FFF_FFFFL).toInt()
            val j = seed % (i + 1)
            val tmp = out[i]
            out[i] = out[j]
            out[j] = tmp
        }
        return out
    }
}
