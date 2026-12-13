package dev.luneserver.lune.tv.common

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.filled.Check
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import dev.luneserver.lune.core.ui.components.LuneGlassButton
import dev.luneserver.lune.core.ui.tokens.LuneFont
import dev.luneserver.lune.core.ui.tokens.LuneRadius
import dev.luneserver.lune.core.ui.tokens.LuneThemeTokens

/** Titled rounded card holding form rows (Settings, Notifications, Watch Together). */
@Composable
internal fun SettingsGroup(
    title: String?,
    footer: String? = null,
    content: @Composable () -> Unit,
) {
    val colors = LuneThemeTokens.colors
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (!title.isNullOrBlank()) {
            Text(
                text = title.uppercase(),
                color = colors.inkSecondary,
                style = LuneFont.pill,
                modifier = Modifier.padding(start = 4.dp),
            )
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(LuneRadius.lg))
                .background(colors.surface)
                .border(1.dp, colors.hairline, RoundedCornerShape(LuneRadius.lg))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            content()
        }
        if (!footer.isNullOrBlank()) {
            Text(
                text = footer,
                color = colors.inkMuted,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
    }
}

/** Label + optional subtitle on the left, a value pill button on the right that cycles/toggles. */
@Composable
internal fun SettingRow(
    label: String,
    subtitle: String?,
    valueLabel: String,
    onClick: () -> Unit,
    buttonModifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val colors = LuneThemeTokens.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(text = label, color = colors.ink, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            if (!subtitle.isNullOrBlank()) {
                Text(text = subtitle, color = colors.inkMuted, fontSize = 12.sp)
            }
        }
        LuneGlassButton(text = valueLabel, onClick = onClick, modifier = buttonModifier, enabled = enabled)
    }
}

/**
 * Full-width focusable list row (tvOS `Form` button style): optional leading content, title,
 * subtitle, and trailing text/chevron. Supports long press for context actions.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun FormActionRow(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    caption: String? = null,
    icon: ImageVector? = null,
    iconTint: Color? = null,
    titleColor: Color? = null,
    emphasized: Boolean = false,
    trailingText: String? = null,
    showChevron: Boolean = false,
    enabled: Boolean = true,
    onLongClick: (() -> Unit)? = null,
    leading: (@Composable (focused: Boolean) -> Unit)? = null,
    trailing: (@Composable RowScope.(focused: Boolean) -> Unit)? = null,
) {
    val colors = LuneThemeTokens.colors
    var focused by remember { mutableStateOf(false) }
    val focusedBg = if (colors.isDark) colors.accent else colors.inkStrong
    val focusedFg = if (colors.isDark) colors.onAccent else colors.surface
    val primary = if (focused) focusedFg else (titleColor ?: colors.ink)
    val secondary = if (focused) focusedFg.copy(alpha = 0.72f) else colors.inkSecondary
    val tertiary = if (focused) focusedFg.copy(alpha = 0.6f) else colors.inkMuted

    Surface(
        onClick = onClick,
        onLongClick = onLongClick,
        enabled = enabled,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .onFocusChanged { focused = it.isFocused },
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(LuneRadius.md)),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.015f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = colors.tone.copy(alpha = 0.04f),
            contentColor = colors.ink,
            focusedContainerColor = focusedBg,
            focusedContentColor = focusedFg,
            pressedContainerColor = focusedBg.copy(alpha = 0.85f),
            pressedContentColor = focusedFg,
            disabledContainerColor = colors.tone.copy(alpha = 0.02f),
            disabledContentColor = colors.inkMuted,
        ),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (leading != null) {
                leading(focused)
            } else if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (focused) focusedFg else (iconTint ?: colors.inkSecondary),
                    modifier = Modifier.size(20.dp),
                )
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(
                    text = title,
                    color = if (enabled) primary else colors.inkMuted,
                    fontSize = 14.sp,
                    fontWeight = if (emphasized || focused) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(text = subtitle, color = secondary, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                if (!caption.isNullOrBlank()) {
                    Text(text = caption, color = tertiary, fontSize = 11.sp, maxLines = 1)
                }
            }
            trailing?.invoke(this, focused)
            if (!trailingText.isNullOrBlank()) {
                Text(text = trailingText, color = secondary, fontSize = 13.sp, maxLines = 1)
            }
            if (showChevron) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = secondary,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

/** One button in a [LuneAlert]. */
internal data class AlertAction(
    val label: String,
    val destructive: Boolean = false,
    val primary: Boolean = false,
    val onClick: () -> Unit,
)

/** TV-native themed alert dialog (stacked rows for 3+ choices so buttons never clip horizontally). */
@Composable
internal fun LuneAlert(
    title: String,
    message: String?,
    actions: List<AlertAction>,
    onDismiss: () -> Unit,
) {
    val colors = LuneThemeTokens.colors
    val shape = RoundedCornerShape(LuneRadius.lg)
    val initialFocus = remember { androidx.compose.ui.focus.FocusRequester() }
    val primaryIdx = actions.indexOfFirst { it.primary }.takeIf { it >= 0 } ?: 0

    androidx.compose.ui.window.Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .widthIn(min = 320.dp, max = 440.dp)
                .clip(shape)
                .background(colors.surface)
                .border(1.dp, colors.hairline, shape)
                .padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = title,
                color = colors.inkStrong,
                style = LuneFont.sectionTitle,
            )
            if (!message.isNullOrBlank()) {
                Text(
                    text = message,
                    color = colors.inkSecondary,
                    style = LuneFont.body,
                )
            }
            if (actions.size <= 2) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
                ) {
                    actions.forEachIndexed { idx, action ->
                        val focusMod = if (idx == primaryIdx) Modifier.focusRequester(initialFocus) else Modifier
                        if (action.primary) {
                            dev.luneserver.lune.core.ui.components.LunePrimaryButton(
                                text = action.label,
                                onClick = action.onClick,
                                modifier = focusMod,
                            )
                        } else {
                            LuneGlassButton(
                                text = action.label,
                                onClick = action.onClick,
                                tintOverride = if (action.destructive) colors.danger else null,
                                modifier = focusMod,
                            )
                        }
                    }
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    actions.forEachIndexed { idx, action ->
                        FormActionRow(
                            title = action.label,
                            onClick = action.onClick,
                            emphasized = action.primary,
                            titleColor = if (action.destructive) colors.danger else null,
                            icon = if (action.primary) androidx.compose.material.icons.Icons.Filled.Check else null,
                            iconTint = colors.tone,
                            modifier = if (idx == primaryIdx) Modifier.focusRequester(initialFocus) else Modifier,
                        )
                    }
                }
            }
        }
    }

    androidx.compose.runtime.LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(50)
        runCatching { initialFocus.requestFocus() }
    }
}

/** One choice in a [LunePickerDialog]. */
internal data class PickerOption(val label: String, val selected: Boolean, val onPick: () -> Unit)

/**
 * Scrollable single-choice picker (tvOS `Menu` / `confirmationDialog` with many options).
 * Picking an option dismisses the dialog; the selected option shows a check and takes focus.
 */
@Composable
internal fun LunePickerDialog(
    title: String,
    options: List<PickerOption>,
    onDismiss: () -> Unit,
) {
    val colors = LuneThemeTokens.colors
    val shape = RoundedCornerShape(LuneRadius.lg)
    val initialIndex = options.indexOfFirst { it.selected }.coerceAtLeast(0)
    val listState = androidx.compose.foundation.lazy.rememberLazyListState(initialFirstVisibleItemIndex = (initialIndex - 2).coerceAtLeast(0))
    val selectedFocus = remember { androidx.compose.ui.focus.FocusRequester() }
    androidx.compose.ui.window.Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .widthIn(min = 300.dp, max = 380.dp)
                .clip(shape)
                .background(colors.surface)
                .border(1.dp, colors.hairline, shape)
                .padding(vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = title,
                color = colors.ink,
                style = LuneFont.sectionTitle,
                modifier = Modifier.padding(horizontal = 18.dp),
            )
            androidx.compose.foundation.lazy.LazyColumn(
                state = listState,
                modifier = Modifier.heightIn(max = 380.dp),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                items(options.size) { index ->
                    val option = options[index]
                    FormActionRow(
                        title = option.label,
                        onClick = {
                            onDismiss()
                            option.onPick()
                        },
                        modifier = if (index == initialIndex) Modifier.focusRequester(selectedFocus) else Modifier,
                        icon = if (option.selected) androidx.compose.material.icons.Icons.Filled.Check else null,
                        iconTint = colors.tone,
                        showChevron = false,
                    )
                }
            }
        }
    }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(50)
        runCatching { selectedFocus.requestFocus() }
    }
}
