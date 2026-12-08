package app.hourglass.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.res.Resources
import android.text.format.DateFormat
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import app.hourglass.R
import app.hourglass.ui.theme.Hg
import kotlinx.coroutines.delay
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.DecimalStyle
import java.time.format.TextStyle
import java.util.Date
import java.util.Locale

/** The current time, ticking every second while [fast] (a session is running), otherwise every 30 seconds. */
@Composable
fun rememberNow(fast: Boolean): Long {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(fast, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                now = System.currentTimeMillis()
                val period = if (fast) 1000L else 30_000L
                delay(period - now % period)
            }
        }
    }
    return now
}

/** Changes every time the screen comes back to the front (to re-check permissions after Settings). */
@Composable
fun rememberResumeTick(): Int {
    var tick by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { tick++ }
    return tick
}

/** The screen a Compose context belongs to, if any. */
tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/** The app's resources in the current language, for text built outside of a composable. */
@Composable
@ReadOnlyComposable
fun resources(): Resources {
    LocalConfiguration.current // read so the text is rebuilt when the language changes
    return LocalContext.current.resources
}

@Composable
fun GoalDot(color: Color, size: Dp = 10.dp) {
    Box(Modifier.size(size).background(color, CircleShape))
}

@Composable
fun Gap(height: Dp) = Spacer(Modifier.height(height))

/** Room left at the bottom of a tab's list for the floating dock. Zero outside the tabs. */
val LocalBottomInset = staticCompositionLocalOf { 0.dp }

// ---- Date and time text ----------------------------------------------------------------------

// Built on each call so a language change shows up straight away. Digits follow the language too.
private fun dateFormat(pattern: String): DateTimeFormatter {
    val locale = Locale.getDefault()
    return DateTimeFormatter.ofPattern(pattern, locale).withDecimalStyle(DecimalStyle.of(locale))
}

fun formatDayMonth(date: LocalDate): String = date.format(dateFormat("d MMM"))
fun formatWeekdayDate(date: LocalDate): String = date.format(dateFormat("EEE d MMM"))
fun formatRange(start: LocalDate, end: LocalDate): String = "${formatDayMonth(start)} – ${formatDayMonth(end)}"

@Composable
fun timeOfDay(ms: Long): String {
    val context = LocalContext.current
    return DateFormat.getTimeFormat(context).format(Date(ms))
}

// ---- Notification permission -----------------------------------------------------------------

/**
 * Returns an action that turns notifications on: Android's own permission question where it can
 * still be asked, otherwise the app's notification settings.
 */
@Composable
fun rememberNotificationEnabler(): () -> Unit {
    val context = LocalContext.current
    val permission = android.Manifest.permission.POST_NOTIFICATIONS
    val launcher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            app.hourglass.session.SessionController.resync(context, reapplyFocus = false)
        } else {
            val activity = context.findActivity()
            // No rationale after a refusal means Android won't ask again: send them to Settings.
            if (activity != null && !androidx.core.app.ActivityCompat.shouldShowRequestPermissionRationale(activity, permission)) {
                app.hourglass.focus.Permissions.openNotificationSettings(context)
            }
        }
    }
    return {
        val canAsk = android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU &&
            androidx.core.content.ContextCompat.checkSelfPermission(context, permission) !=
            android.content.pm.PackageManager.PERMISSION_GRANTED
        if (canAsk) launcher.launch(permission) else app.hourglass.focus.Permissions.openNotificationSettings(context)
    }
}

// ---- Numbers typed exactly -------------------------------------------------------------------

/** A whole number typed exactly, for hours and minutes. Empty while typing counts as 0. */
@Composable
fun NumberField(
    value: Int,
    onValueChange: (Int) -> Unit,
    label: String,
    max: Int,
    modifier: Modifier = Modifier,
    big: Boolean = false,
) {
    val c = Hg.colors
    var text by remember { mutableStateOf(value.toString()) }
    // Follow changes made elsewhere (a quick-pick chip) without fighting the person typing.
    LaunchedEffect(value) { if ((text.toIntOrNull() ?: 0) != value) text = value.toString() }
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(if (big) 24.dp else 20.dp)
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        BasicTextField(
            value = text,
            onValueChange = { typed ->
                val digits = typed.filter(Char::isDigit).take(3)
                val number = (digits.toIntOrNull() ?: 0).coerceAtMost(max)
                text = if (digits.isEmpty()) "" else number.toString()
                onValueChange(number)
            },
            textStyle = (if (big) Hg.type.displayLarge else Hg.type.titleMedium).copy(color = c.text, textAlign = TextAlign.Center),
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            cursorBrush = SolidColor(c.accent),
            interactionSource = interaction,
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(c.raised)
                .border(if (focused) 1.5.dp else 1.dp, if (focused) c.accent else c.hairline, shape)
                .padding(vertical = if (big) 12.dp else 12.dp)
                .semantics { contentDescription = label },
        )
        Text(label, style = Hg.type.bodySmall, color = c.textSecondary, modifier = Modifier.padding(top = 6.dp))
    }
}

/** Hours + minutes, typed exactly. [totalMinutes] in, total minutes out. */
@Composable
fun DurationFields(totalMinutes: Int, onChange: (Int) -> Unit, maxHours: Int = 168) {
    val hours = totalMinutes / 60
    val minutes = totalMinutes % 60
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        NumberField(hours, { onChange(it * 60 + minutes) }, stringResource(R.string.hours_label), maxHours, Modifier.weight(1f))
        NumberField(minutes, { onChange(hours * 60 + it) }, stringResource(R.string.minutes_label), 59, Modifier.weight(1f))
    }
}

/** Seven round day buttons, in the order the week starts. */
@Composable
fun DaysPicker(days: List<Int>, firstDay: DayOfWeek, onChange: (List<Int>) -> Unit) {
    val c = Hg.colors
    val locale = Locale.getDefault()
    val onText = stringResource(R.string.day_on)
    val offText = stringResource(R.string.day_off)
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
        (0L until 7L).map { firstDay.plus(it) }.forEach { day ->
            val on = day.value in days
            val background by animateColorAsState(if (on) c.primary else c.raised, label = "day")
            Box(
                Modifier
                    .weight(1f)
                    .aspectRatio(1f)
                    .clip(CircleShape)
                    .background(background)
                    .clickable { onChange(if (on) days - day.value else (days + day.value).sorted()) }
                    .semantics { contentDescription = day.getDisplayName(TextStyle.FULL, locale) + if (on) onText else offText },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    day.getDisplayName(TextStyle.NARROW, locale),
                    style = Hg.type.labelMedium,
                    color = if (on) c.onPrimary else c.textSecondary,
                )
            }
        }
    }
}

// ---- Picking a date --------------------------------------------------------------------------

/** Android's calendar in the app's colors. Only the days [selectable] allows can be picked. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HgDatePickerDialog(
    initial: LocalDate,
    onPick: (LocalDate) -> Unit,
    onDismiss: () -> Unit,
    selectable: (LocalDate) -> Boolean = { true },
    selectableYear: (Int) -> Boolean = { true },
) {
    val c = Hg.colors
    val dayMs = 86_400_000L
    val state = rememberDatePickerState(
        initialSelectedDateMillis = initial.toEpochDay() * dayMs,
        selectableDates = object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long) = selectable(LocalDate.ofEpochDay(Math.floorDiv(utcTimeMillis, dayMs)))
            override fun isSelectableYear(year: Int) = selectableYear(year)
        },
    )
    val colors = DatePickerDefaults.colors(
        containerColor = c.surface,
        titleContentColor = c.textSecondary,
        headlineContentColor = c.text,
        weekdayContentColor = c.textSecondary,
        subheadContentColor = c.textSecondary,
        navigationContentColor = c.text,
        yearContentColor = c.text,
        currentYearContentColor = c.accent,
        selectedYearContentColor = c.onPrimary,
        selectedYearContainerColor = c.primary,
        dayContentColor = c.text,
        disabledDayContentColor = c.textTertiary.copy(alpha = 0.6f),
        selectedDayContentColor = c.onPrimary,
        selectedDayContainerColor = c.primary,
        todayContentColor = c.accent,
        todayDateBorderColor = c.accent,
        dividerColor = c.hairline,
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(30.dp),
        colors = colors,
        confirmButton = {
            HgButton(
                stringResource(R.string.ok),
                onClick = {
                    val picked = state.selectedDateMillis
                    if (picked != null) onPick(Instant.ofEpochMilli(picked).atZone(ZoneOffset.UTC).toLocalDate()) else onDismiss()
                },
                size = ButtonSize.M,
                modifier = Modifier.padding(end = 12.dp, bottom = 8.dp),
            )
        },
        dismissButton = { HgButton(stringResource(R.string.cancel), onDismiss, style = ButtonStyle.Ghost, size = ButtonSize.M) },
    ) { DatePicker(state = state, colors = colors) }
}
