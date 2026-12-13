package dev.luneserver.lune.core.ui.components

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember

/**
 * TV-native focus-driven scroll pivot matching Apple TV's ScrollView focus choreography:
 * - Vertically (`parentFraction = 0.24f`): focused shelves glide to a comfortable upper-third anchor
 *   so section headers above them stay fully visible and rows never hug the bottom edge.
 * - Horizontally (`parentFraction = 0.06f`): focused cards glide with clean left breathing room.
 * - When [isHeroFocused] is true, returns `0f` so moving between Hero CTAs (e.g. Resume <-> Details,
 *   Play <-> Watchlist <-> Breadcrumb) never fights `animateScrollToItem(0)` or scrolls the page down.
 */
@OptIn(ExperimentalFoundationApi::class)
class LuneTvBringIntoViewSpec(
    private val parentFraction: Float = 0.24f,
    private val childFraction: Float = 0.0f,
    private val isHeroFocused: () -> Boolean = { false },
) : BringIntoViewSpec {
    @Suppress("DEPRECATION")
    override val scrollAnimationSpec: AnimationSpec<Float> = spring(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = Spring.StiffnessMediumLow,
    )

    override fun calculateScrollDistance(
        offset: Float,
        size: Float,
        containerSize: Float,
    ): Float {
        if (isHeroFocused()) return 0f
        val targetOffset = containerSize * parentFraction - size * childFraction
        return offset - targetOffset
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ProvideTvScrollPivot(
    parentFraction: Float = 0.24f,
    isHeroFocused: () -> Boolean = { false },
    content: @Composable () -> Unit,
) {
    val spec = remember(parentFraction, isHeroFocused) {
        LuneTvBringIntoViewSpec(parentFraction = parentFraction, isHeroFocused = isHeroFocused)
    }
    CompositionLocalProvider(LocalBringIntoViewSpec provides spec, content = content)
}
