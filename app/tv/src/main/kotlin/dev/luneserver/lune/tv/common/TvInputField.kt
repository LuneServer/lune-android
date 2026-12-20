package dev.luneserver.lune.tv.common

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.luneserver.lune.core.ui.tokens.LuneRadius
import dev.luneserver.lune.core.ui.tokens.LuneThemeTokens

/**
 * Labelled single-line text input for Android TV (opens the system IME on select).
 * Supports [imeAction], [keyboardActions], and [inputModifier] for explicit D-pad focus routing
 * and keyboard Next/Done progression (`lune-apple` #52 parity).
 */
@Composable
internal fun TvInputField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String = "",
    isPassword: Boolean = false,
    keyboardType: KeyboardType = KeyboardType.Text,
    imeAction: ImeAction = ImeAction.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    modifier: Modifier = Modifier,
    inputModifier: Modifier = Modifier,
) {
    val colors = LuneThemeTokens.colors
    var isFocused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(LuneRadius.md)
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                color = if (isFocused) colors.ink else colors.inkMuted,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(modifier = Modifier.weight(1f))
            if (isFocused) {
                Text(
                    text = if (value.trim().isEmpty()) "Press Select to enter" else "Press Select to edit",
                    color = colors.inkSecondary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(if (isFocused) colors.tone.copy(alpha = 0.08f) else colors.elevated)
                .border(
                    width = if (isFocused) 2.dp else 1.dp,
                    color = if (isFocused) colors.tone else colors.hairline,
                    shape = shape,
                )
                .padding(horizontal = 14.dp, vertical = 12.dp),
        ) {
            if (value.isEmpty() && placeholder.isNotEmpty()) {
                Text(
                    text = placeholder,
                    color = colors.inkMuted.copy(alpha = 0.65f),
                    fontSize = 14.sp,
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = TextStyle(color = colors.ink, fontSize = 14.sp),
                cursorBrush = SolidColor(colors.tone),
                visualTransformation = if (isPassword) PasswordVisualTransformation() else VisualTransformation.None,
                keyboardOptions = KeyboardOptions(
                    keyboardType = keyboardType,
                    imeAction = imeAction,
                    autoCorrectEnabled = false,
                ),
                keyboardActions = keyboardActions,
                modifier = inputModifier
                    .fillMaxWidth()
                    .tvTextFieldDpadEscape()
                    .onFocusChanged { isFocused = it.isFocused },
            )
        }
    }
}

/**
 * Single-line [BasicTextField] consumes D-pad Up/Down internally to move the text caret to the
 * start/end of the line, trapping Android TV focus inside the field. Intercepting Up/Down in
 * preview routes them cleanly through Compose's focus traversal (honoring `focusProperties`).
 */
internal fun Modifier.tvTextFieldDpadEscape(): Modifier = composed {
    val focusManager = LocalFocusManager.current
    onPreviewKeyEvent { event ->
        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
        when (event.key) {
            Key.DirectionDown -> focusManager.moveFocus(FocusDirection.Down)
            Key.DirectionUp -> focusManager.moveFocus(FocusDirection.Up)
            else -> false
        }
    }
}
