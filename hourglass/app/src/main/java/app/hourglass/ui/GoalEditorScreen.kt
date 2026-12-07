package app.hourglass.ui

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
import app.hourglass.logic.plural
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
        TopBar(onBack = ::leave, backDescription = if (existing == null) "Save and go back" else "Back")
        Column(
            Modifier
                .weight(1f)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 40.dp),
        ) {
            ScreenTitle(if (existing == null) "New goal" else "Edit goal")
            Gap(12.dp)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .clip(RoundedCornerShape(22.dp))
                        .clickable(role = Role.Button) { pickEmoji = true }
                        .semantics { contentDescription = "Pick an icon" },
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
                    label = "Goal",
                    placeholder = "e.g. Read a book",
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
            }

            SectionHeader("Time each week")
            DurationFields(totalMinutes = draft.targetMinutes, onChange = { change(draft.copy(targetMinutes = it)) })
            if (draft.targetMinutes < 5) {
                Gap(6.dp)
                Text("Give it at least 5 minutes a week.", style = Hg.type.bodySmall, color = c.danger)
            }
            Gap(12.dp)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(1, 3, 5, 10, 20).forEach { h ->
                    HgChip("${h}h", selected = draft.targetMinutes == h * 60, onClick = { change(draft.copy(targetMinutes = h * 60)) })
                }
            }

            SectionHeader("Color")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                repeat(GoalPalette.size) { i ->
                    val selected = i == draft.colorIndex
                    Box(
                        Modifier
                            .weight(1f)
                            .aspectRatio(1f)
                            .clip(CircleShape)
                            .clickable(role = Role.RadioButton, onClickLabel = "Pick color") { change(draft.copy(colorIndex = i)) }
                            .semantics {
                                contentDescription = GoalPalette.name(i)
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

            SectionHeader("Reminder")
            val reminder = draft.reminder
            CardGroup {
                SwitchRow(
                    title = "Remind me to start",
                    subtitle = if (reminder?.enabled == true) {
                        "${daysText(reminder.days, firstDay)} at ${minuteOfDayText(context, reminder.minuteOfDay)}"
                    } else {
                        "A notification on the days and at the time you choose"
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
                            "At ${minuteOfDayText(context, reminder.minuteOfDay)}",
                            selected = false,
                            icon = HgIcons.Clock,
                            onClick = { pickTime = true },
                        )
                        if (reminder.days.isEmpty()) {
                            Gap(8.dp)
                            Text("Pick at least one day.", style = Hg.type.bodySmall, color = c.danger)
                        }
                    }
                }
            }

            SectionHeader("Extras")
            ExpandableCard(
                title = "Focus mode",
                summary = focusSummary(draft.focus),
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
                title = "Minimum",
                summary = draft.minimumMinutes?.let { "${formatDuration(it * MINUTE)} still counts as a good week" } ?: "Off",
                icon = HgIcons.Target,
                open = minimumOpen,
                onToggle = { minimumOpen = !minimumOpen },
            ) {
                SwitchRow(
                    title = "Count a smaller amount as a win",
                    subtitle = "Weeks where you reach it keep your streak going",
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
                    "Create goal",
                    onClick = ::leave,
                    enabled = draft.isValid,
                    style = ButtonStyle.Goal,
                    goalColor = color,
                    icon = HgIcons.Check,
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                HgButton(
                    "Delete goal",
                    onClick = { confirmDelete = true },
                    enabled = lockedUntil == null,
                    style = ButtonStyle.Danger,
                    icon = HgIcons.Delete,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (lockedUntil != null) {
                    Gap(10.dp)
                    Text(
                        "You can delete this goal after its locked session ends at ${timeOfDay(lockedUntil)}.",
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
            title = if (blockMode) "Apps to block" else "Apps allowed during sessions",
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
            title = "Delete ${existing.name}?",
            icon = HgIcons.Delete,
            danger = true,
            confirmLabel = "Delete",
            onConfirm = {
                confirmDelete = false
                SessionController.deleteGoal(context, existing.id)
                nav.back()
            },
            text = {
                Text(
                    if (count == 0) "This can't be undone."
                    else "Its ${plural(count, "logged session")} will be deleted too. This can't be undone.",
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

private fun focusSummary(focus: FocusConfig): String {
    val parts = buildList {
        when (focus.appMode) {
            AppMode.OFF -> Unit
            AppMode.BLOCK -> add(if (focus.blockedApps.isEmpty()) "No apps picked yet" else "Blocks ${plural(focus.blockedApps.size, "app")}")
            AppMode.ALLOW_ONLY -> add("Only ${plural(focus.allowedApps.size, "app")} allowed")
        }
        if (focus.quiet) add("Quiet mode")
        if (focus.isOn && focus.lockSessions) add("Locked sessions")
    }
    return if (parts.isEmpty()) "Off · block distracting apps and silence calls" else parts.joinToString(" · ")
}

private fun daysText(days: List<Int>, firstDay: DayOfWeek): String {
    if (days.size == 7) return "Every day"
    if (days.isEmpty()) return "No days"
    val locale = Locale.getDefault()
    return (0L until 7L).map { firstDay.plus(it) }.filter { it.value in days }
        .joinToString(", ") { it.getDisplayName(TextStyle.SHORT, locale) }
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
fun TimePickerDialog(minuteOfDay: Int, onPick: (Int) -> Unit, onDismiss: () -> Unit, title: String = "Remind me at") {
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
        confirmLabel = "OK",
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
        title = "Pick an icon",
        confirmLabel = "No icon",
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
            Icon(HgIcons.ExpandMore, if (open) "Close" else "Open", Modifier.rotate(turn), tint = c.textTertiary)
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
                    "This goal's session is locked until ${timeOfDay(lockedUntil)}. Changes here apply from the next session.",
                    style = Hg.type.bodyMedium,
                    color = c.text,
                )
            }
        }
        Gap(16.dp)
    }
    Text("Apps during a session", style = Hg.type.labelLarge, color = c.text)
    Gap(10.dp)
    Segmented(
        options = listOf(AppMode.OFF to "Off", AppMode.BLOCK to "Block apps", AppMode.ALLOW_ONLY to "Allow only"),
        selected = focus.appMode,
        onSelect = { onChange(focus.copy(appMode = it)) },
    )
    Gap(10.dp)
    when (focus.appMode) {
        AppMode.OFF -> Text("All apps work during sessions.", style = Hg.type.bodySmall, color = c.textSecondary)
        AppMode.BLOCK -> {
            Text(
                "The apps you pick show a \"you're focusing\" screen instead of opening.",
                style = Hg.type.bodySmall,
                color = c.textSecondary,
            )
            Gap(12.dp)
            HgButton(
                if (focus.blockedApps.isEmpty()) "Pick apps to block" else "Blocking ${plural(focus.blockedApps.size, "app")} · change",
                onClick = onPickApps,
                style = ButtonStyle.Secondary,
                size = ButtonSize.M,
                icon = HgIcons.Apps,
            )
        }
        AppMode.ALLOW_ONLY -> {
            Text(
                "Only the apps you pick open. Phone, Settings, keyboard and home screen always work.",
                style = Hg.type.bodySmall,
                color = c.textSecondary,
            )
            Gap(12.dp)
            HgButton(
                if (focus.allowedApps.isEmpty()) "Pick allowed apps" else "${plural(focus.allowedApps.size, "app")} allowed · change",
                onClick = onPickApps,
                style = ButtonStyle.Secondary,
                size = ButtonSize.M,
                icon = HgIcons.Apps,
            )
        }
    }
    if (focus.appMode != AppMode.OFF && !perms.appBlocking) {
        Gap(4.dp)
        LinkButton("App blocking needs a one-time setup ›", onSetup)
    }
    Gap(12.dp)
    SwitchRow(
        title = "Quiet mode",
        subtitle = "Silence calls and notifications during a session",
        checked = focus.quiet,
        icon = HgIcons.Quiet,
        padding = PaddingValues(vertical = 8.dp),
        onChange = { onChange(focus.copy(quiet = it)) },
    )
    if (focus.quiet) {
        PeopleChooser("Calls from", focus.calls) { onChange(focus.copy(calls = it)) }
        PeopleChooser("Texts and messages from", focus.messages) { onChange(focus.copy(messages = it)) }
        Gap(6.dp)
        SwitchRow(
            title = "Let repeat callers through",
            subtitle = "If someone calls twice within 15 minutes, the second call rings",
            checked = focus.repeatCallers,
            padding = PaddingValues(vertical = 8.dp),
            onChange = { onChange(focus.copy(repeatCallers = it)) },
        )
        Text(
            "Favorites are the contacts you've starred. Alarms, music and videos still play. Other " +
                "notifications wait quietly until the session ends.",
            style = Hg.type.bodySmall,
            color = c.textSecondary,
        )
        if (!perms.quietMode) {
            Gap(4.dp)
            LinkButton("Quiet mode needs a one-time setup ›", onSetup)
        }
    }
    if (focus.isOn) {
        Gap(10.dp)
        SwitchRow(
            title = "Lock sessions",
            subtitle = "No pausing or stopping until the time you pick is up, so blocked apps stay blocked. " +
                "You can switch it off when you start.",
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
            People.EVERYONE to "Everyone",
            People.CONTACTS to "Contacts",
            People.FAVORITES to "Favorites",
            People.NOBODY to "Nobody",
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
                HgIconButton(HgIcons.Close, "Cancel", onDismiss)
                Spacer(Modifier.width(14.dp))
                Text(title, style = Hg.type.titleSmall, color = c.text, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                HgButton("Done (${selected.size})", onClick = { onDone(selected.toList()) }, size = ButtonSize.M)
            }
            HgTextField(
                value = query,
                onValueChange = { query = it },
                label = "Search apps",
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
