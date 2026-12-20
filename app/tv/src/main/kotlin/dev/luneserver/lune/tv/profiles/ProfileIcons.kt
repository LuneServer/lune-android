package dev.luneserver.lune.tv.profiles

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import dev.luneserver.lune.core.ui.components.LuneArtworkImage
import dev.luneserver.lune.tv.R

/**
 * Curated celestial profile avatars matching the server's `ValidAvatarIcons`, bundled as
 * `drawable-nodpi/profile_<key>.jpg` (same artwork as lune-apple's ProfileIcons asset set).
 */
enum class ProfileIcon(val key: String, val label: String, @DrawableRes val drawable: Int) {
    LUNAR_HORIZON("lunar_horizon", "Lunar Horizon", R.drawable.profile_lunar_horizon),
    CRESCENT("crescent", "Crescent", R.drawable.profile_crescent),
    ECLIPSE("eclipse", "Eclipse", R.drawable.profile_eclipse),
    SATURN("saturn", "Saturn", R.drawable.profile_saturn),
    AURORA("aurora", "Aurora", R.drawable.profile_aurora),
    COMET("comet", "Comet", R.drawable.profile_comet),
    ASTRONAUT("astronaut", "Astronaut", R.drawable.profile_astronaut),
    CONSTELLATION("constellation", "Constellation", R.drawable.profile_constellation),
    COSMIC_CAT("cosmic_cat", "Cosmic Cat", R.drawable.profile_cosmic_cat),
    STARLIGHT_FOX("starlight_fox", "Starlight Fox", R.drawable.profile_starlight_fox),
    ;

    companion object {
        val Default = LUNAR_HORIZON

        /** Resolves any server `avatar_icon` key (case-insensitive), defaulting to Lunar Horizon. */
        fun resolve(raw: String?): ProfileIcon {
            val key = raw?.trim()?.lowercase().orEmpty()
            return entries.firstOrNull { it.key == key } ?: Default
        }
    }
}

/** Circular profile avatar: an uploaded picture when the server has one, else the bundled icon. */
@Composable
fun ProfileAvatar(
    avatarUrl: String?,
    avatarIcon: String?,
    size: Dp,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier.size(size).clip(CircleShape)) {
        Image(
            painter = painterResource(ProfileIcon.resolve(avatarIcon).drawable),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        if (!avatarUrl.isNullOrBlank()) {
            LuneArtworkImage(
                pathOrUrl = avatarUrl,
                contentDescription = null,
                targetWidth = size,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
                alignment = androidx.compose.ui.Alignment.Center,
                showWatermarkFallback = false,
            )
        }
    }
}
