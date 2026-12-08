package app.hourglass.ui

import android.content.res.Resources
import android.text.format.DateFormat
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerDefaults
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.graphics.drawable.toBitmap
import app.hourglass.R
import app.hourglass.data.AppData
import app.hourglass.data.AppMode
import app.hourglass.data.FocusConfig
import app.hourglass.data.Goal
import app.hourglass.data.GoalDraft
import app.hourglass.data.People
import app.hourglass.data.Reminder
import app.hourglass.focus.AppCatalog
import app.hourglass.focus.AppInfo
import app.hourglass.focus.PermissionState
import app.hourglass.logic.MINUTE
import app.hourglass.logic.firstDayOf
import app.hourglass.logic.formatDuration
import app.hourglass.logic.targetFor
import app.hourglass.logic.weekOf
import app.hourglass.session.SessionController
import app.hourglass.ui.theme.GoalPalette
import app.hourglass.ui.theme.Hg
import app.hourglass.ui.theme.OnGoalColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.time.DayOfWeek
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Calendar
import java.util.Locale

private val draftJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
}

/** Keeps the goal screen's draft through screen changes and through Android restarting the app. */
private val DraftSaver: Saver<MutableState<GoalDraft>, String> = Saver(
    save = { draftJson.encodeToString(GoalDraft.serializer(), it.value) },
    restore = { mutableStateOf(draftJson.decodeFromString(GoalDraft.serializer(), it)) },
)

private val emojiChoices = listOf(
    "📖", "✍️", "🎸", "🎹", "🎨", "💻", "🗣️", "🌍", "🧠", "🧮", "🔬", "📐",
    "🏃", "🧘", "🏋️", "⚽", "🎧", "📷", "🍳", "🌱", "🧩", "💼", "🎮", "⭐",
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GoalEditorScreen(goalId: String?, data: AppData, now: Long, nav: Nav) {
    val context = LocalContext.current
    val c = Hg.colors
    val existing = data.goal(goalId)
    var draft by rememberSaveable(goalId, saver = DraftSaver) { mutableStateOf(initialDraft(existing, data, now)) }
    var pickApps by rememberSaveable { mutableStateOf(false) }
    var pickEmoji by rememberSaveable { mutableStateOf(false) }
    var pickTime by rememberSaveable { mutableStateOf(false) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    var focusOpen by rememberSaveable { mutableStateOf(draft.focus.isOn) }
    var minimumOpen by rememberSaveable { mutableStateOf(draft.minimumMinutes != null) }
    val resumeTick = rememberResumeTick()
    val perms = remember(resumeTick) { PermissionState.read(context) }
    val enableNotifications = rememberNotificationEnabler()
    val color = GoalPalette.color(draft.colorIndex)
    val firstDay = firstDayOf(data.settings)
    // This goal's session, while it's locked: it keeps its settings, and the goal can't be deleted.
    val lockedUntil = data.active?.takeIf { existing != null && it.goalId == existing.id && it.isLocked(now) }?.plannedEndAt()

    // Existing goals save as you edit, so leaving never loses anything.
    fun change(new: GoalDraft) {
        draft = new
        if (existing != null) SessionController.updateGoal(context, existing.id, new)
    }

    // A new goal is created when you leave with a name filled in.
    fun leave() {
        if (existing == null && draft.isValid) SessionController.createGoal(context, draft)
        nav.back()
    }
    BackHandler { leave() }

    Column(Modifier.fillMaxSize().background(c.canvas)) {
        TopBar(onBack = ::leave, backDescription = if (existing == null) stringResource(R.string.save_and_go_back) else stringResource(R.string.back))
        Column(
            Modifier
                .weight(1f)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 40.dp),
        ) {
            ScreenTitle(if (existing == null) stringResource(R.string.new_goal) else stringResource(R.string.edit_goal))
            Gap(12.dp)
            Row(verticalAlignment = Alignment.CenterVertically) {
                val pickIconLabel = stringResource(R.string.pick_an_icon)
                Box(
                    Modifier
                        .clip(RoundedCornerShape(22.dp))
                        .clickable(role = Role.Button) { pickEmoji = true }
                        .semantics { contentDescription = pickIconLabel },
                ) {
                    if (draft.emoji.isBlank() && draft.name.isBlank()) {
                        Box(
                            Modifier.size(64.dp).background(color.copy(alpha = if (c.isDark) 0.18f else 0.24f), RoundedCornerShape(22.dp)),
                            contentAlignment = Alignment.Center,
                        ) { Icon(HgIcons.Add, null, tint = GoalPalette.ink(draft.colorIndex, c)) }
                    } else {
                        GoalTile(draft.emoji, draft.name, color, size = 64.dp)
                    }
                }
                Spacer(Modifier.width(14.dp))
                HgTextField(
                    value = draft.name,
                    onValueChange = { change(draft.copy(name = it.take(40))) },
                    label = stringResource(R.string.goal_label),
                    placeholder = stringResource(R.string.goal_placeholder),
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
            }

            SectionHeader(stringResource(R.string.time_each_week))
            DurationFields(totalMinutes = draft.targetMinutes, onChange = { change(draft.copy(targetMinutes = it)) })
            if (draft.targetMinutes < 5) {
                Gap(6.dp)
                Text(stringResource(R.string.at_least_minutes_week, 5), style = Hg.type.bodySmall, color = c.danger)
            }
            Gap(12.dp)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(1, 3, 5, 10, 20).forEach { h ->
                    HgChip(formatDuration(h * 60 * MINUTE), selected = draft.targetMinutes == h * 60, onClick = { change(draft.copy(targetMinutes = h * 60)) })
                }
            }

            SectionHeader(stringResource(R.string.color))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                repeat(GoalPalette.size) { i ->
                    val selected = i == draft.colorIndex
                    val colorName = stringResource(GoalPalette.nameRes(i))
                    Box(
                        Modifier
                            .weight(1f)
                            .aspectRatio(1f)
                            .clip(CircleShape)
                            .clickable(role = Role.RadioButton, onClickLabel = stringResource(R.string.pick_color)) { change(draft.copy(colorIndex = i)) }
                            .semantics {
                                contentDescription = colorName
                                this.selected = selected
                            }
                            .then(if (selected) Modifier.border(2.dp, c.text, CircleShape) else Modifier)
                            .padding(if (selected) 5.dp else 3.dp)
                            .background(GoalPalette.color(i), CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (selected) Icon(HgIcons.Check, null, Modifier.size(16.dp), tint = OnGoalColor)
                    }
                }
            }

            SectionHeader(stringResource(R.string.reminder))
            val reminder = draft.reminder
            CardGroup {
                SwitchRow(
                    title = stringResource(R.string.remind_me_to_start),
                    subtitle = if (reminder?.enabled == true) {
                        stringResource(R.string.days_at_time, daysText(resources(), reminder.days, firstDay), minuteOfDayText(context, reminder.minuteOfDay))
                    } else {
                        stringResource(R.string.reminder_off_subtitle)
                    },
                    icon = HgIcons.Bell,
                    checked = reminder?.enabled == true,
                    onChange = { on ->
                        change(draft.copy(reminder = (reminder ?: Reminder()).copy(enabled = on)))
                        if (on && !perms.notifications) enableNotifications()
                    },
                )
                if (reminder?.enabled == true) {
                    RowDivider()
                    Column(Modifier.padding(16.dp)) {
                        DaysPicker(reminder.days, firstDay) { days -> change(draft.copy(reminder = reminder.copy(days = days))) }
                        Gap(14.dp)
                        HgChip(
                            stringResource(R.string.at_time, minuteOfDayText(context, reminder.minuteOfDay)),
                            selected = false,
                            icon = HgIcons.Clock,
                            onClick = { pickTime = true },
                        )
                        if (reminder.days.isEmpty()) {
                            Gap(8.dp)
                            Text(stringResource(R.string.pick_one_day), style = Hg.type.bodySmall, color = c.danger)
                        }
                    }
                }
            }

            SectionHeader(stringResource(R.string.extras))
            ExpandableCard(
                title = stringResource(R.string.focus_mode),
                summary = focusSummary(resources(), draft.focus),
                icon = HgIcons.Shield,
                open = focusOpen,
                onToggle = { focusOpen = !focusOpen },
            ) {
                FocusModeSettings(
                    focus = draft.focus,
                    lockedUntil = lockedUntil,
                    perms = perms,
                    onChange = { change(draft.copy(focus = it)) },
                    onPickApps = { pickApps = true },
                    onSetup = { nav.focusSetup() },
                )
            }
            Gap(12.dp)
            ExpandableCard(
                title = stringResource(R.string.minimum),
                summary = draft.minimumMinutes?.let { stringResource(R.string.minimum_summary, formatDuration(it * MINUTE)) } ?: stringResource(R.string.off),
                icon = HgIcons.Target,
                open = minimumOpen,
                onToggle = { minimumOpen = !minimumOpen },
            ) {
                SwitchRow(
                    title = stringResource(R.string.minimum_switch),
                    subtitle = stringResource(R.string.minimum_switch_sub),
                    checked = draft.minimumMinutes != null,
                    padding = PaddingValues(vertical = 8.dp),
                    onChange = { on ->
                        change(draft.copy(minimumMinutes = if (on) roundTo30(draft.targetMinutes * 3 / 4).coerceAtMost(draft.targetMinutes) else null))
                    },
                )
                draft.minimumMinutes?.let { minimum ->
                    Gap(10.dp)
                    DurationFields(totalMinutes = minimum, onChange = { change(draft.copy(minimumMinutes = it.coerceAtMost(draft.targetMinutes))) })
                }
            }

            Gap(32.dp)
            if (existing == null) {
                HgButton(
                    stringResource(R.string.create_goal),
                    onClick = ::leave,
                    enabled = draft.isValid,
                    style = ButtonStyle.Goal,
                    goalColor = color,
                    icon = HgIcons.Check,
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                HgButton(
                    stringResource(R.string.delete_goal),
                    onClick = { confirmDelete = true },
                    enabled = lockedUntil == null,
                    style = ButtonStyle.Danger,
                    icon = HgIcons.Delete,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (lockedUntil != null) {
                    Gap(10.dp)
                    Text(
                        stringResource(R.string.delete_after_locked, timeOfDay(lockedUntil)),
                        style = Hg.type.bodySmall,
                        color = c.textSecondary,
                        modifier = Modifier.padding(horizontal = 8.dp),
                    )
                }
            }
        }
    }

    if (pickEmoji) {
        EmojiPickerDialog(
            selected = draft.emoji,
            onPick = {
                change(draft.copy(emoji = it))
                pickEmoji = false
            },
            onDismiss = { pickEmoji = false },
        )
    }
    if (pickTime) {
        TimePickerDialog(
            minuteOfDay = draft.reminder?.minuteOfDay ?: (19 * 60),
            onPick = { minute ->
                draft.reminder?.let { change(draft.copy(reminder = it.copy(minuteOfDay = minute))) }
                pickTime = false
            },
            onDismiss = { pickTime = false },
        )
    }
    if (pickApps) {
        val blockMode = draft.focus.appMode == AppMode.BLOCK
        AppPickerDialog(
            title = if (blockMode) stringResource(R.string.apps_to_block) else stringResource(R.string.apps_allowed_sessions),
            initial = if (blockMode) draft.focus.blockedApps else draft.focus.allowedApps,
            onDone = { picked ->
                val focus = if (blockMode) draft.focus.copy(blockedApps = picked) else draft.focus.copy(allowedApps = picked)
                change(draft.copy(focus = focus))
                pickApps = false
            },
            onDismiss = { pickApps = false },
        )
    }
    if (confirmDelete && existing != null) {
        val count = data.sessions.count { it.goalId == existing.id }
        HgDialog(
            onDismiss = { confirmDelete = false },
            title = stringResource(R.string.delete_name_q, existing.name),
            icon = HgIcons.Delete,
            danger = true,
            confirmLabel = stringResource(R.string.delete),
            onConfirm = {
                confirmDelete = false
                SessionController.deleteGoal(context, existing.id)
                nav.back()
            },
            text = {
                Text(
                    if (count == 0) stringResource(R.string.cant_be_undone)
                    else pluralStringResource(R.plurals.delete_goal_sessions, count, count),
                    style = Hg.type.bodyMedium,
                )
            },
        )
    }
}

private fun initialDraft(existing: Goal?, data: AppData, now: Long): GoalDraft {
    if (existing == null) return GoalDraft(colorIndex = nextFreeColor(data))
    val target = existing.targetFor(weekOf(now, firstDayOf(data.settings), ZoneId.systemDefault()))
    return GoalDraft(
        name = existing.name,
        emoji = existing.emoji,
        colorIndex = existing.colorIndex,
        targetMinutes = target.targetMinutes,
        minimumMinutes = target.minimumMinutes,
        focus = existing.focus,
        reminder = existing.reminder,
    )
}

private fun focusSummary(res: Resources, focus: FocusConfig): String {
    val parts = buildList {
        when (focus.appMode) {
            AppMode.OFF -> Unit
            AppMode.BLOCK -> add(
                if (focus.blockedApps.isEmpty()) {
                    res.getString(R.string.no_apps_picked)
                } else {
                    res.getQuantityString(R.plurals.blocks_apps, focus.blockedApps.size, focus.blockedApps.size)
                },
            )
            AppMode.ALLOW_ONLY -> add(res.getQuantityString(R.plurals.only_apps_allowed, focus.allowedApps.size, focus.allowedApps.size))
        }
        if (focus.quiet) add(res.getString(R.string.quiet_mode))
        if (focus.isOn && focus.lockSessions) add(res.getString(R.string.locked_sessions))
    }
    return if (parts.isEmpty()) res.getString(R.string.focus_off_summary) else parts.joinToString(" · ")
}

private fun daysText(res: Resources, days: List<Int>, firstDay: DayOfWeek): String {
    if (days.size == 7) return res.getString(R.string.every_day)
    if (days.isEmpty()) return res.getString(R.string.no_days)
    val locale = Locale.getDefault()
    return (0L until 7L).map { firstDay.plus(it) }.filter { it.value in days }
        .joinToString(res.getString(R.string.list_separator)) { it.getDisplayName(TextStyle.SHORT, locale) }
}

fun minuteOfDayText(context: android.content.Context, minute: Int): String {
    val cal = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, minute / 60)
        set(Calendar.MINUTE, minute % 60)
    }
    return DateFormat.getTimeFormat(context).format(cal.time)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimePickerDialog(minuteOfDay: Int, onPick: (Int) -> Unit, onDismiss: () -> Unit, title: String = stringResource(R.string.remind_me_at)) {
    val context = LocalContext.current
    val c = Hg.colors
    val state = rememberTimePickerState(
        initialHour = minuteOfDay / 60,
        initialMinute = minuteOfDay % 60,
        is24Hour = DateFormat.is24HourFormat(context),
    )
    HgDialog(
        onDismiss = onDismiss,
        title = title,
        icon = HgIcons.Clock,
        confirmLabel = stringResource(R.string.ok),
        onConfirm = { onPick(state.hour * 60 + state.minute) },
        text = {
            TimePicker(
                state = state,
                colors = TimePickerDefaults.colors(
                    clockDialColor = c.raised,
                    selectorColor = c.accent,
                    containerColor = c.surface,
                    periodSelectorBorderColor = c.hairlineStrong,
                    periodSelectorSelectedContainerColor = c.accent.copy(alpha = 0.22f),
                    periodSelectorUnselectedContainerColor = c.surface,
                    periodSelectorSelectedContentColor = c.text,
                    periodSelectorUnselectedContentColor = c.textSecondary,
                    timeSelectorSelectedContainerColor = c.accent.copy(alpha = 0.22f),
                    timeSelectorUnselectedContainerColor = c.raised,
                    timeSelectorSelectedContentColor = c.text,
                    timeSelectorUnselectedContentColor = c.text,
                ),
            )
        },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EmojiPickerDialog(selected: String, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    val c = Hg.colors
    HgDialog(
        onDismiss = onDismiss,
        title = stringResource(R.string.pick_an_icon),
        confirmLabel = stringResource(R.string.no_icon),
        confirmStyle = ButtonStyle.Secondary,
        onConfirm = { onPick("") },
        text = {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                emojiChoices.forEach { emoji ->
                    Box(
                        Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(if (emoji == selected) c.accent.copy(alpha = 0.25f) else c.raised)
                            .clickable(role = Role.Button) { onPick(emoji) },
                        contentAlignment = Alignment.Center,
                    ) { Text(emoji, fontSize = 24.sp) }
                }
            }
        },
    )
}

/** A card that opens to show more settings, so the goal screen stays short. */
@Composable
private fun ExpandableCard(
    title: String,
    summary: String,
    icon: ImageVector,
    open: Boolean,
    onToggle: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val c = Hg.colors
    val turn by animateFloatAsState(if (open) 180f else 0f, label = "chevron")
    CardGroup {
        Row(
            Modifier.fillMaxWidth().clickable(onClick = onToggle).padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconTile(icon, tint = if (open) c.accent else c.text)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = Hg.type.labelLarge, color = c.text)
                Gap(2.dp)
                Text(summary, style = Hg.type.bodySmall, color = c.textSecondary)
            }
            Icon(HgIcons.ExpandMore, if (open) stringResource(R.string.close) else stringResource(R.string.open), Modifier.rotate(turn), tint = c.textTertiary)
        }
        AnimatedVisibility(open) {
            Column {
                RowDivider(inset = 0.dp)
                Column(Modifier.padding(16.dp), content = content)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FocusModeSettings(
    focus: FocusConfig,
    lockedUntil: Long?,
    perms: PermissionState,
    onChange: (FocusConfig) -> Unit,
    onPickApps: () -> Unit,
    onSetup: () -> Unit,
) {
    val c = Hg.colors
    if (lockedUntil != null) {
        HgCard(
            color = c.accent.copy(alpha = if (c.isDark) 0.12f else 0.10f),
            border = c.accent.copy(alpha = 0.35f),
            shape = RoundedCornerShape(18.dp),
            padding = PaddingValues(14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(HgIcons.Lock, null, Modifier.size(20.dp), tint = c.accent)
                Spacer(Modifier.width(12.dp))
                Text(
                    stringResource(R.string.goal_locked_until_changes, timeOfDay(lockedUntil)),
                    style = Hg.type.bodyMedium,
                    color = c.text,
                )
            }
        }
        Gap(16.dp)
    }
    Text(stringResource(R.string.apps_during_session), style = Hg.type.labelLarge, color = c.text)
    Gap(10.dp)
    Segmented(
        options = listOf(
            AppMode.OFF to stringResource(R.string.app_mode_off),
            AppMode.BLOCK to stringResource(R.string.block_apps),
            AppMode.ALLOW_ONLY to stringResource(R.string.allow_only),
        ),
        selected = focus.appMode,
        onSelect = { onChange(focus.copy(appMode = it)) },
    )
    Gap(10.dp)
    when (focus.appMode) {
        AppMode.OFF -> Text(stringResource(R.string.all_apps_work), style = Hg.type.bodySmall, color = c.textSecondary)
        AppMode.BLOCK -> {
            Text(
                stringResource(R.string.block_mode_explain),
                style = Hg.type.bodySmall,
                color = c.textSecondary,
            )
            Gap(12.dp)
            HgButton(
                if (focus.blockedApps.isEmpty()) stringResource(R.string.pick_apps_to_block) else pluralStringResource(R.plurals.blocking_apps_change, focus.blockedApps.size, focus.blockedApps.size),
                onClick = onPickApps,
                style = ButtonStyle.Secondary,
                size = ButtonSize.M,
                icon = HgIcons.Apps,
            )
        }
        AppMode.ALLOW_ONLY -> {
            Text(
                stringResource(R.string.allow_mode_explain),
                style = Hg.type.bodySmall,
                color = c.textSecondary,
            )
            Gap(12.dp)
            HgButton(
                if (focus.allowedApps.isEmpty()) stringResource(R.string.pick_allowed_apps) else pluralStringResource(R.plurals.apps_allowed_change, focus.allowedApps.size, focus.allowedApps.size),
                onClick = onPickApps,
                style = ButtonStyle.Secondary,
                size = ButtonSize.M,
                icon = HgIcons.Apps,
            )
        }
    }
    if (focus.appMode != AppMode.OFF && !perms.appBlocking) {
        Gap(4.dp)
        LinkButton(stringResource(R.string.app_blocking_needs_setup), onSetup)
    }
    Gap(12.dp)
    SwitchRow(
        title = stringResource(R.string.quiet_mode),
        subtitle = stringResource(R.string.quiet_mode_sub),
        checked = focus.quiet,
        icon = HgIcons.Quiet,
        padding = PaddingValues(vertical = 8.dp),
        onChange = { onChange(focus.copy(quiet = it)) },
    )
    if (focus.quiet) {
        PeopleChooser(stringResource(R.string.calls_from), focus.calls) { onChange(focus.copy(calls = it)) }
        PeopleChooser(stringResource(R.string.texts_from), focus.messages) { onChange(focus.copy(messages = it)) }
        Gap(6.dp)
        SwitchRow(
            title = stringResource(R.string.repeat_callers),
            subtitle = stringResource(R.string.repeat_callers_sub, 15),
            checked = focus.repeatCallers,
            padding = PaddingValues(vertical = 8.dp),
            onChange = { onChange(focus.copy(repeatCallers = it)) },
        )
        Text(
            stringResource(R.string.quiet_mode_explain),
            style = Hg.type.bodySmall,
            color = c.textSecondary,
        )
        if (!perms.quietMode) {
            Gap(4.dp)
            LinkButton(stringResource(R.string.quiet_needs_setup), onSetup)
        }
    }
    if (focus.isOn) {
        Gap(10.dp)
        SwitchRow(
            title = stringResource(R.string.lock_sessions),
            subtitle = stringResource(R.string.lock_sessions_sub),
            checked = focus.lockSessions,
            icon = HgIcons.Lock,
            padding = PaddingValues(vertical = 8.dp),
            onChange = { onChange(focus.copy(lockSessions = it)) },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PeopleChooser(label: String, value: People, onChange: (People) -> Unit) {
    Gap(12.dp)
    Text(label, style = Hg.type.labelMedium, color = Hg.colors.text)
    Gap(8.dp)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(
            People.EVERYONE to stringResource(R.string.people_everyone_title),
            People.CONTACTS to stringResource(R.string.people_contacts_title),
            People.FAVORITES to stringResource(R.string.people_favorites_title),
            People.NOBODY to stringResource(R.string.people_nobody_title),
        ).forEach { (p, text) ->
            HgChip(text, selected = value == p, onClick = { onChange(p) })
        }
    }
}

@Composable
private fun AppPickerDialog(
    title: String,
    initial: List<String>,
    onDone: (List<String>) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val c = Hg.colors
    var apps by remember { mutableStateOf<List<AppInfo>?>(null) }
    var selected by remember { mutableStateOf(initial.toSet()) }
    var query by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        val initialSet = initial.toSet()
        apps = withContext(Dispatchers.IO) {
            // Already-chosen apps first, so they're easy to review.
            AppCatalog.launchableApps(context).sortedBy { if (it.pkg in initialSet) 0 else 1 }
        }
    }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Column(Modifier.fillMaxSize().background(c.canvas).statusBarsPadding().imePadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                HgIconButton(HgIcons.Close, stringResource(R.string.cancel), onDismiss)
                Spacer(Modifier.width(14.dp))
                Text(title, style = Hg.type.titleSmall, color = c.text, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                HgButton(stringResource(R.string.done_count, selected.size), onClick = { onDone(selected.toList()) }, size = ButtonSize.M)
            }
            HgTextField(
                value = query,
                onValueChange = { query = it },
                label = stringResource(R.string.search_apps),
                leadingIcon = HgIcons.Search,
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None),
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            val list = apps
            if (list == null) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = c.accent) }
            } else {
                val shown = if (query.isBlank()) list else list.filter { it.label.contains(query.trim(), ignoreCase = true) }
                LazyColumn(
                    contentPadding = PaddingValues(
                        start = 8.dp,
                        end = 8.dp,
                        bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 24.dp,
                    ),
                ) {
                    items(shown, key = { it.pkg }) { app ->
                        val checked = app.pkg in selected
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(18.dp))
                                .clickable(role = Role.Checkbox) {
                                    selected = if (checked) selected - app.pkg else selected + app.pkg
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            AppIcon(app.pkg)
                            Spacer(Modifier.width(14.dp))
                            Text(
                                app.label,
                                style = Hg.type.bodyLarge,
                                color = c.text,
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            RoundCheck(checked)
                        }
                    }
                }
            }
        }
    }
}

/** A round check mark: an empty ring, or filled with a tick. */
@Composable
fun RoundCheck(checked: Boolean, fill: androidx.compose.ui.graphics.Color = Hg.colors.good, size: Dp = 24.dp) {
    val c = Hg.colors
    Box(
        Modifier
            .size(size)
            .then(if (checked) Modifier.background(fill, CircleShape) else Modifier.border(2.dp, c.hairlineStrong, CircleShape)),
        contentAlignment = Alignment.Center,
    ) {
        if (checked) Icon(HgIcons.Check, null, Modifier.size(size * 0.6f), tint = OnGoalColor)
    }
}

@Composable
fun AppIcon(pkg: String, size: Dp = 40.dp) {
    val context = LocalContext.current
    val bitmap by produceState<ImageBitmap?>(null, pkg) {
        value = withContext(Dispatchers.IO) {
            try {
                AppCatalog.icon(context, pkg)?.toBitmap(96, 96)?.asImageBitmap()
            } catch (_: Exception) {
                null
            }
        }
    }
    val image = bitmap
    if (image != null) {
        Image(image, contentDescription = null, modifier = Modifier.size(size))
    } else {
        Box(Modifier.size(size).background(Hg.colors.raised, RoundedCornerShape(12.dp)))
    }
}

private fun roundTo30(minutes: Int): Int = ((minutes + 15) / 30 * 30).coerceAtLeast(30)

private fun nextFreeColor(data: AppData): Int {
    val used = data.goals.map { it.colorIndex.mod(GoalPalette.size) }.toSet()
    return (0 until GoalPalette.size).firstOrNull { it !in used } ?: (data.goals.size % GoalPalette.size)
}
