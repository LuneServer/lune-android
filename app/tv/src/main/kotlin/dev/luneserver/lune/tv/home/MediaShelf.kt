package dev.luneserver.lune.tv.home

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.luneserver.lune.core.ui.components.LuneGlassButton
import dev.luneserver.lune.core.ui.components.ProvideTvScrollPivot
import dev.luneserver.lune.core.ui.tokens.LuneFont
import dev.luneserver.lune.core.ui.tokens.LuneSpacing
import dev.luneserver.lune.core.ui.tokens.LuneThemeTokens

private const val SEE_ALL_FOCUS_KEY = "__see_all__"

/**
 * Reusable TV horizontal shelf matching `lune-apple` (`MediaShelfView.swift`, PRs #50 and #52):
 * - Headers hold zero focusable controls so vertical D-pad moves never detour onto "See all".
 * - Optional "See all" sits as the trailing item inside the horizontal row, vertically centred to
 *   the artwork height, reached with Right past the last card.
 * - Remembers its last-focused item by key (including "See all") and intercepts directional entry
 *   from above/below via `focusProperties { enter }` so Up/Down ALWAYS lands on the remembered
 *   card (or the first card when unvisited / removed), never mid-row.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun <T> MediaShelf(
    title: String,
    items: List<T>,
    itemKey: (T) -> String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    itemSpacing: Dp = LuneSpacing.cardSpacing,
    seeAllHeight: Dp = 198.dp,
    onSeeAll: (() -> Unit)? = null,
    onShelfFocusChanged: ((Boolean) -> Unit)? = null,
    itemContent: @Composable (item: T, focusModifier: Modifier) -> Unit,
) {
    val colors = LuneThemeTokens.colors
    val listState = rememberLazyListState()
    val requesters = remember { HashMap<String, FocusRequester>() }
    fun requesterFor(key: String): FocusRequester = requesters.getOrPut(key) { FocusRequester() }
    var lastFocusedKey by remember { mutableStateOf<String?>(null) }

    val validKeys = remember(items, onSeeAll) {
        buildSet {
            items.forEach { add(itemKey(it)) }
            if (onSeeAll != null) add(SEE_ALL_FOCUS_KEY)
        }
    }
    val firstKey = remember(items) { items.firstOrNull()?.let(itemKey) }

    // When the remembered card leaves the row (watched, removed) or a refresh adds cards before it,
    // forget it and scroll back to the start, so the next entry lands on the first card.
    LaunchedEffect(validKeys, firstKey) {
        val remembered = lastFocusedKey
        if (remembered != null && remembered in validKeys) return@LaunchedEffect
        lastFocusedKey = null
        if (listState.firstVisibleItemIndex != 0 || listState.firstVisibleItemScrollOffset != 0) {
            listState.scrollToItem(0)
        }
    }

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = LuneSpacing.screenHorizontal),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = title,
                color = colors.ink,
                style = LuneFont.sectionTitle,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    color = colors.inkMuted,
                    style = LuneFont.cardSubtitle,
                    modifier = Modifier.padding(bottom = 2.dp),
                )
            }
        }

        ProvideTvScrollPivot(parentFraction = 0.06f) {
            LazyRow(
                state = listState,
                contentPadding = PaddingValues(horizontal = LuneSpacing.screenHorizontal, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(itemSpacing),
                modifier = Modifier
                    .onFocusChanged { state ->
                        onShelfFocusChanged?.invoke(state.hasFocus)
                    }
                    .focusProperties {
                        @Suppress("DEPRECATION")
                        enter = {
                            val targetKey = when {
                                lastFocusedKey != null && lastFocusedKey in validKeys -> lastFocusedKey
                                firstKey != null -> firstKey
                                onSeeAll != null -> SEE_ALL_FOCUS_KEY
                                else -> null
                            }
                            // A FocusRequester whose card is scrolled out of the LazyRow is detached,
                            // and focusing it throws. Redirect only to a composed card; otherwise let
                            // the default search pick one (the effect below scrolls back to the start).
                            val composed = targetKey != null &&
                                listState.layoutInfo.visibleItemsInfo.any { it.key == targetKey }
                            if (composed) requesterFor(targetKey!!) else FocusRequester.Default
                        }
                    }
                    .focusGroup(),
            ) {
                itemsIndexed(items, key = { _, it -> itemKey(it) }) { _, item ->
                    val k = itemKey(item)
                    val focusMod = Modifier
                        .focusRequester(requesterFor(k))
                        .onFocusChanged { state ->
                            if (state.isFocused) lastFocusedKey = k
                        }
                    itemContent(item, focusMod)
                }

                if (onSeeAll != null) {
                    item(key = SEE_ALL_FOCUS_KEY) {
                        Box(
                            modifier = Modifier.height(seeAllHeight),
                            contentAlignment = Alignment.Center,
                        ) {
                            LuneGlassButton(
                                text = "See all",
                                icon = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                onClick = onSeeAll,
                                modifier = Modifier
                                    .focusRequester(requesterFor(SEE_ALL_FOCUS_KEY))
                                    .onFocusChanged { state ->
                                        if (state.isFocused) lastFocusedKey = SEE_ALL_FOCUS_KEY
                                    },
                            )
                        }
                    }
                }
            }
        }
    }
}
