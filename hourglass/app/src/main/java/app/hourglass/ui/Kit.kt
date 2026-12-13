package app.hourglass.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import app.hourglass.R
import app.hourglass.ui.theme.Hg
import app.hourglass.ui.theme.OnGoalColor

// The parts every screen is built from, in the "Dune Night" style designed in Google Stitch.

enum class ButtonStyle { Primary, Secondary, Outline, Dashed, Ghost, Goal, Danger }

enum class ButtonSize(val height: Dp, val padding: Dp, val icon: Dp) {
    L(56.dp, 24.dp, 22.dp),
    M(44.dp, 18.dp, 18.dp),
    S(34.dp, 14.dp, 16.dp),
}

/** Shrinks a little while pressed, like something soft being pushed. */
@Composable
private fun Modifier.pressable(interaction: MutableInteractionSource, enabled: Boolean): Modifier {
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed && enabled) 0.96f else 1f, label = "press")
    return graphicsLayer {
        scaleX = scale
        scaleY = scale
        alpha = if (enabled) 1f else 0.38f
    }
}

@Composable
fun HgButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: ButtonStyle = ButtonStyle.Primary,
    size: ButtonSize = ButtonSize.L,
    icon: ImageVector? = null,
    goalColor: Color? = null,
    enabled: Boolean = true,
) {
    val c = Hg.colors
    val background = when (style) {
        ButtonStyle.Primary -> c.primary
        ButtonStyle.Secondary -> c.raised
        ButtonStyle.Goal -> goalColor ?: c.primary
        ButtonStyle.Danger -> c.danger.copy(alpha = if (c.isDark) 0.14f else 0.10f)
        else -> Color.Transparent
    }
    val content = when (style) {
        ButtonStyle.Primary -> c.onPrimary
        ButtonStyle.Goal -> OnGoalColor
        ButtonStyle.Danger -> c.danger
        else -> c.text
    }
    val interaction = remember { MutableInteractionSource() }
    Row(
        modifier
            .pressable(interaction, enabled)
            .heightIn(min = size.height)
            .clip(CircleShape)
            .background(background)
            .then(if (style == ButtonStyle.Outline) Modifier.border(1.dp, c.hairlineStrong, CircleShape) else Modifier)
            .then(if (style == ButtonStyle.Dashed) Modifier.dashedOutline(c.textTertiary) else Modifier)
            .clickable(interaction, ripple(color = content), enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = size.padding, vertical = 6.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, null, Modifier.size(size.icon), tint = content)
            Spacer(Modifier.width(if (size == ButtonSize.S) 6.dp else 8.dp))
        }
        Text(
            text,
            style = if (size == ButtonSize.L) Hg.type.labelLarge else Hg.type.labelMedium,
            color = content,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

enum class IconButtonStyle { Raised, Primary, Goal, Plain }

@Composable
fun HgIconButton(
    icon: ImageVector,
    contentDescription: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: IconButtonStyle = IconButtonStyle.Raised,
    size: Dp = 44.dp,
    iconSize: Dp = if (size >= 64.dp) 30.dp else if (size >= 44.dp) 20.dp else 18.dp,
    goalColor: Color? = null,
    tint: Color? = null,
    enabled: Boolean = true,
) {
    val c = Hg.colors
    val background = when (style) {
        IconButtonStyle.Raised -> c.raised
        IconButtonStyle.Primary -> c.primary
        IconButtonStyle.Goal -> goalColor ?: c.primary
        IconButtonStyle.Plain -> Color.Transparent
    }
    val content = tint ?: when (style) {
        IconButtonStyle.Primary -> c.onPrimary
        IconButtonStyle.Goal -> OnGoalColor
        else -> c.text
    }
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier
            .pressable(interaction, enabled)
            .size(size)
            .clip(CircleShape)
            .background(background)
            .clickable(interaction, ripple(color = content), enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { if (contentDescription != null) this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null, Modifier.size(iconSize), tint = content)
    }
}

/** A choice among a few: tap to pick. */
@Composable
fun HgChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    dot: Color? = null,
) {
    val c = Hg.colors
    val background by animateColorAsState(if (selected) c.primary else c.raised, label = "chip")
    val content by animateColorAsState(if (selected) c.onPrimary else c.text, label = "chip text")
    val interaction = remember { MutableInteractionSource() }
    Row(
        modifier
            .pressable(interaction, true)
            .heightIn(min = 38.dp)
            .clip(CircleShape)
            .background(background)
            .selectable(selected, interaction, ripple(color = content), role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (dot != null) {
            Box(Modifier.size(8.dp).background(dot, CircleShape))
            Spacer(Modifier.width(8.dp))
        }
        if (icon != null) {
            Icon(icon, null, Modifier.size(16.dp), tint = content)
            Spacer(Modifier.width(6.dp))
        }
        Text(text, style = Hg.type.labelMedium, color = content, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** The switch itself; the row around it does the switching, so the whole row can be tapped. */
@Composable
fun HgSwitch(checked: Boolean, modifier: Modifier = Modifier) {
    val c = Hg.colors
    val track by animateColorAsState(if (checked) c.primary else c.track, label = "track")
    val thumb by animateColorAsState(if (checked) c.onPrimary else c.textSecondary, label = "thumb")
    val x by animateDpAsState(if (checked) 22.dp else 4.dp, label = "thumb x")
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Box(
        modifier
            .size(50.dp, 30.dp)
            .clip(CircleShape)
            .background(track)
            .then(if (!checked && !c.isDark) Modifier.border(1.dp, c.hairline, CircleShape) else Modifier),
    ) {
        Box(
            Modifier
                // Read while placing, so the sliding knob doesn't rebuild the switch each frame.
                .offset { IntOffset((if (rtl) -x else x).roundToPx(), 4.dp.roundToPx()) }
                .align(if (rtl) Alignment.TopEnd else Alignment.TopStart)
                .size(22.dp)
                .background(thumb, CircleShape),
        )
    }
}

enum class PillTone { Good, Warn, Sand, Muted, Danger }

/** A dashed pill outline, for "add" buttons. */
fun Modifier.dashedOutline(color: Color): Modifier = drawBehind {
    val stroke = 1.2.dp.toPx()
    val inset = stroke / 2
    drawRoundRect(
        color,
        topLeft = Offset(inset, inset),
        size = Size(size.width - stroke, size.height - stroke),
        cornerRadius = CornerRadius(size.height / 2, size.height / 2),
        style = Stroke(width = stroke, pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 5.dp.toPx()))),
    )
}

/** Tiny scattered grains of sand-gold, behind the hero cards. */
fun Modifier.sandGrain(color: Color, spacing: Dp = 14.dp): Modifier = drawBehind {
    val step = spacing.toPx()
    val r = 0.9.dp.toPx()
    val dot = color.copy(alpha = 0.14f)
    var y = step / 2
    var row = 0
    while (y < size.height) {
        var x = if (row % 2 == 0) step / 2 else step
        while (x < size.width) {
            drawCircle(dot, r, Offset(x, y))
            x += step
        }
        y += step
        row++
    }
}

/** A small rounded label: "On track", "Locked", "✓ Ready". */
@Composable
fun Pill(text: String, tone: PillTone, modifier: Modifier = Modifier, icon: ImageVector? = null, dot: Boolean = false, color: Color? = null) {
    val c = Hg.colors
    val content = color ?: when (tone) {
        PillTone.Good -> c.good
        PillTone.Warn -> c.warn
        PillTone.Sand -> c.accent
        PillTone.Muted -> c.textSecondary
        PillTone.Danger -> c.danger
    }
    val background = if (tone == PillTone.Muted && color == null) c.raised else content.copy(alpha = if (c.isDark) 0.15f else 0.12f)
    Row(
        modifier.heightIn(min = 26.dp).clip(CircleShape).background(background).padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (dot) {
            Box(Modifier.size(6.dp).background(content, CircleShape))
            Spacer(Modifier.width(6.dp))
        }
        if (icon != null) {
            Icon(icon, null, Modifier.size(13.dp), tint = content)
            Spacer(Modifier.width(5.dp))
        }
        Text(text, style = Hg.type.labelMedium.copy(fontSize = 12.sp), color = content, maxLines = 1)
    }
}

/** A text field on a raised background, with its label inside. */
@Composable
fun HgTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    singleLine: Boolean = false,
    supportingText: String? = null,
    leadingIcon: ImageVector? = null,
    textStyle: TextStyle = Hg.type.bodyLarge,
    keyboardOptions: KeyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
) {
    val c = Hg.colors
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val border by animateColorAsState(if (focused) c.accent else c.hairline, label = "field border")
    val shape = RoundedCornerShape(18.dp)
    Column(modifier) {
        TextField(
            value = value,
            onValueChange = onValueChange,
            label = { Text(label) },
            placeholder = placeholder?.let { { Text(it) } },
            leadingIcon = leadingIcon?.let { { Icon(it, null, Modifier.size(20.dp)) } },
            singleLine = singleLine,
            textStyle = textStyle,
            keyboardOptions = keyboardOptions,
            interactionSource = interaction,
            shape = shape,
            colors = TextFieldDefaults.colors(
                focusedContainerColor = c.raised,
                unfocusedContainerColor = c.raised,
                disabledContainerColor = c.raised,
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
                disabledIndicatorColor = Color.Transparent,
                cursorColor = c.accent,
                focusedLabelColor = c.accent,
                unfocusedLabelColor = c.textSecondary,
                focusedTextColor = c.text,
                unfocusedTextColor = c.text,
                focusedPlaceholderColor = c.textTertiary,
                unfocusedPlaceholderColor = c.textTertiary,
                focusedLeadingIconColor = c.textSecondary,
                unfocusedLeadingIconColor = c.textSecondary,
            ),
            modifier = Modifier.fillMaxWidth().border(if (focused) 1.5.dp else 1.dp, border, shape),
        )
        if (supportingText != null) {
            Text(
                supportingText,
                style = Hg.type.bodySmall,
                color = c.textSecondary,
                modifier = Modifier.padding(start = 16.dp, top = 6.dp),
            )
        }
    }
}

/** A small capitalized heading above a group: "TIME EACH WEEK". */
@Composable
fun SectionHeader(text: String, modifier: Modifier = Modifier, color: Color = Hg.colors.textSecondary, action: (@Composable () -> Unit)? = null) {
    Row(modifier.fillMaxWidth().padding(top = 24.dp, bottom = 10.dp, start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            text.uppercase(),
            style = Hg.type.overline,
            color = color,
            modifier = Modifier.weight(1f).semantics { heading() },
        )
        action?.invoke()
    }
}

/** A card: surface color, a hairline edge, soft corners. */
@Composable
fun HgCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    color: Color = Hg.colors.surface,
    shape: Shape = RoundedCornerShape(24.dp),
    padding: PaddingValues = PaddingValues(18.dp),
    border: Color? = Hg.colors.hairline,
    grain: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val grainColor = Hg.colors.accent
    Column(
        modifier
            .then(if (onClick != null) Modifier.pressable(interaction, true) else Modifier)
            .fillMaxWidth()
            .clip(shape)
            .background(color)
            .then(if (grain) Modifier.sandGrain(grainColor) else Modifier)
            .then(if (border != null) Modifier.border(1.dp, border, shape) else Modifier)
            .then(if (onClick != null) Modifier.clickable(interaction, ripple(), onClick = onClick) else Modifier)
            .padding(padding),
        content = content,
    )
}

/** Rows grouped in one card, with thin lines between them. */
@Composable
fun CardGroup(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    HgCard(modifier, padding = PaddingValues(0.dp), shape = RoundedCornerShape(24.dp), content = content)
}

@Composable
fun RowDivider(inset: Dp = 16.dp) {
    HorizontalDivider(Modifier.padding(start = inset), thickness = 1.dp, color = Hg.colors.hairline)
}

/** An icon on a small rounded tile, at the start of a row. */
@Composable
fun IconTile(icon: ImageVector, modifier: Modifier = Modifier, tint: Color = Hg.colors.text, background: Color = Hg.colors.raised, size: Dp = 36.dp) {
    Box(modifier.size(size).clip(RoundedCornerShape(12.dp)).background(background), contentAlignment = Alignment.Center) {
        Icon(icon, null, Modifier.size(size / 2), tint = tint)
    }
}

/** A row in a card: icon, title and subtitle, and something at the end. */
@Composable
fun ListRow(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    icon: ImageVector? = null,
    iconTint: Color? = null,
    titleColor: Color = Hg.colors.text,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable RowScope.() -> Unit)? = null,
) {
    Row(
        modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            IconTile(icon, tint = iconTint ?: Hg.colors.text)
            Spacer(Modifier.width(14.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = Hg.type.labelLarge, color = titleColor)
            if (subtitle != null) {
                Gap(2.dp)
                Text(subtitle, style = Hg.type.bodySmall, color = Hg.colors.textSecondary)
            }
        }
        if (trailing != null) {
            Spacer(Modifier.width(12.dp))
            trailing()
        }
    }
}

/** A switch with its title and subtitle; the whole row turns it on and off (and is read out as one). */
@Composable
fun SwitchRow(
    title: String,
    subtitle: String?,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    padding: PaddingValues = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
) {
    Row(
        modifier
            .fillMaxWidth()
            .toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onChange)
            .padding(padding)
            .graphicsLayer { alpha = if (enabled) 1f else 0.45f },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            IconTile(icon)
            Spacer(Modifier.width(14.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = Hg.type.labelLarge, color = Hg.colors.text)
            if (subtitle != null) {
                Gap(2.dp)
                Text(subtitle, style = Hg.type.bodySmall, color = Hg.colors.textSecondary)
            }
        }
        Spacer(Modifier.width(12.dp))
        HgSwitch(checked)
    }
}

/** Three or so options in one rounded track; the chosen one is filled. */
@Composable
fun <T> Segmented(options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit, modifier: Modifier = Modifier) {
    val c = Hg.colors
    Row(
        modifier.fillMaxWidth().height(46.dp).clip(CircleShape).background(c.raised).padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        options.forEach { (value, label) ->
            val on = value == selected
            val background by animateColorAsState(if (on) c.primary else Color.Transparent, label = "segment")
            val content by animateColorAsState(if (on) c.onPrimary else c.textSecondary, label = "segment text")
            Box(
                Modifier
                    .weight(1f)
                    .height(38.dp)
                    .clip(CircleShape)
                    .background(background)
                    .selectable(on, role = Role.RadioButton, onClick = { onSelect(value) }),
                contentAlignment = Alignment.Center,
            ) {
                Text(label, style = Hg.type.labelMedium, color = content, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/**
 * The top of a screen that was opened from another: a round back button (and optional actions)
 * that stays put, above the screen's content.
 */
@Composable
fun TopBar(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    backDescription: String = stringResource(R.string.back),
    backIcon: ImageVector = HgIcons.Back,
    actions: @Composable RowScope.() -> Unit = {},
) {
    Row(
        modifier.fillMaxWidth().background(Hg.colors.canvas).statusBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        HgIconButton(backIcon, backDescription, onBack)
        Spacer(Modifier.weight(1f))
        actions()
    }
}

/** A screen's big serif title, with an optional line under it. */
@Composable
fun ScreenTitle(title: String, modifier: Modifier = Modifier, subtitle: String? = null) {
    Column(modifier.fillMaxWidth().padding(top = 4.dp, bottom = 8.dp)) {
        Text(title, style = Hg.type.titleLarge, color = Hg.colors.text, modifier = Modifier.semantics { heading() })
        if (subtitle != null) {
            Gap(6.dp)
            Text(subtitle, style = Hg.type.bodyMedium, color = Hg.colors.textSecondary)
        }
    }
}

/** A sheet that slides up from the bottom, in the app's colors. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HgSheet(onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val c = Hg.colors
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = c.surface,
        contentColor = c.text,
        scrimColor = c.scrim,
        shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
        dragHandle = { Box(Modifier.padding(top = 12.dp, bottom = 8.dp).size(40.dp, 4.dp).background(c.hairlineStrong, CircleShape)) },
        content = content,
    )
}

/**
 * A rounded bar of sand: [progress] filled in [color], and an optional tick where you should be
 * by today.
 */
@Composable
fun SandBar(
    progress: Float,
    color: Color,
    modifier: Modifier = Modifier,
    height: Dp = 8.dp,
    tick: Float? = null,
    track: Color = Hg.colors.track,
) {
    val tickColor = Hg.colors.text.copy(alpha = 0.75f)
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Canvas(modifier.fillMaxWidth().height(height)) {
        val radius = CornerRadius(size.height / 2, size.height / 2)
        drawRoundRect(track, cornerRadius = radius)
        val p = progress.coerceIn(0f, 1f)
        if (p > 0f) {
            val w = maxOf(size.height, size.width * p)
            drawRoundRect(color, topLeft = Offset(if (rtl) size.width - w else 0f, 0f), size = Size(w, size.height), cornerRadius = radius)
        }
        tick?.takeIf { it in 0f..1f }?.let { t ->
            val x = (if (rtl) 1 - t else t) * size.width
            val w = 2.dp.toPx()
            drawRoundRect(
                tickColor,
                topLeft = Offset(x - w / 2, -4.dp.toPx()),
                size = Size(w, size.height + 8.dp.toPx()),
                cornerRadius = CornerRadius(w / 2, w / 2),
            )
        }
    }
}

/** The goal's emoji (or first letter) on a soft tile of its color. */
@Composable
fun GoalTile(emoji: String, name: String, color: Color, modifier: Modifier = Modifier, size: Dp = 48.dp) {
    val c = Hg.colors
    Box(
        modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.33f))
            .background(color.copy(alpha = 0.16f)),
        contentAlignment = Alignment.Center,
    ) {
        if (emoji.isNotBlank()) {
            Text(emoji, fontSize = (size.value * 0.48f).sp, lineHeight = (size.value * 0.6f).sp)
        } else {
            Text(
                name.trim().take(1).uppercase(),
                style = Hg.type.titleMedium.copy(fontSize = (size.value * 0.46f).sp, lineHeight = (size.value * 0.6f).sp),
                color = if (c.isDark) color else c.text,
            )
        }
    }
}

/**
 * A number whose digits each take the same width, so a ticking clock doesn't jiggle
 * (the serif has no fixed-width digits of its own).
 */
@Composable
fun FixedDigits(text: String, style: TextStyle, color: Color, modifier: Modifier = Modifier) {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    // The language's own digits: 0-9, or ٠-٩ in Arabic.
    val zero = text.firstOrNull { it.isDigit() }?.let { it - Character.getNumericValue(it) } ?: '0'
    val digit = remember(style, density, zero) {
        with(density) { (0..9).maxOf { measurer.measure((zero + it).toString(), style).size.width }.toDp() }
    }
    // A clock reads left to right in every language.
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Row(modifier.clearAndSetSemantics { contentDescription = text }, verticalAlignment = Alignment.CenterVertically) {
            text.forEach { ch ->
                if (ch.isDigit()) {
                    Box(Modifier.width(digit), contentAlignment = Alignment.Center) { Text(ch.toString(), style = style, color = color, maxLines = 1) }
                } else {
                    Text(ch.toString(), style = style, color = color, maxLines = 1)
                }
            }
        }
    }
}

/** A tinted box with an icon, a message and an optional button. */
@Composable
fun Banner(
    text: String,
    actionLabel: String?,
    onAction: () -> Unit,
    modifier: Modifier = Modifier,
    warning: Boolean = true,
) {
    val c = Hg.colors
    val tone = if (warning) c.danger else c.accent
    HgCard(modifier, color = tone.copy(alpha = if (c.isDark) 0.12f else 0.10f), border = tone.copy(alpha = 0.25f), shape = RoundedCornerShape(22.dp), padding = PaddingValues(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(HgIcons.Warning, null, tint = tone, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(12.dp))
            Text(text, style = Hg.type.bodyMedium, color = c.text, modifier = Modifier.weight(1f))
            if (actionLabel != null) HgButton(actionLabel, onAction, style = ButtonStyle.Ghost, size = ButtonSize.S)
        }
    }
}

/** A dialog in the app's style: serif title, rounded buttons. */
@Composable
fun HgDialog(
    onDismiss: () -> Unit,
    title: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    dismissLabel: String? = stringResource(R.string.cancel),
    onDismissButton: () -> Unit = onDismiss,
    icon: ImageVector? = null,
    danger: Boolean = false,
    confirmEnabled: Boolean = true,
    confirmStyle: ButtonStyle? = null,
    properties: DialogProperties = DialogProperties(),
    text: (@Composable () -> Unit)? = null,
) {
    val c = Hg.colors
    AlertDialog(
        onDismissRequest = onDismiss,
        properties = properties,
        containerColor = c.surface,
        iconContentColor = if (danger) c.danger else c.accent,
        titleContentColor = c.text,
        textContentColor = c.textSecondary,
        shape = RoundedCornerShape(30.dp),
        icon = icon?.let { { Icon(it, null, Modifier.size(28.dp)) } },
        title = { Text(title, style = Hg.type.titleMedium.copy(fontSize = 24.sp, lineHeight = 30.sp)) },
        text = text,
        confirmButton = {
            HgButton(
                confirmLabel,
                onConfirm,
                style = confirmStyle ?: if (danger) ButtonStyle.Danger else ButtonStyle.Primary,
                size = ButtonSize.M,
                enabled = confirmEnabled,
            )
        },
        dismissButton = dismissLabel?.let { { HgButton(it, onDismissButton, style = ButtonStyle.Ghost, size = ButtonSize.M) } },
    )
}

/** A link-like button for small steps: "Focus mode needs a one-time setup ›". */
@Composable
fun LinkButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, color: Color = Hg.colors.accent) {
    Text(
        text,
        style = Hg.type.labelMedium,
        color = color,
        modifier = modifier
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 10.dp),
    )
}
