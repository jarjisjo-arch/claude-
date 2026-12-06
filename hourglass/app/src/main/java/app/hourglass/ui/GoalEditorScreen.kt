package app.hourglass.ui

import android.text.format.DateFormat
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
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

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun GoalEditorScreen(goalId: String?, data: AppData, now: Long, nav: Nav) {
    val context = LocalContext.current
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

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text(if (existing == null) "New goal" else "Edit goal") },
                navigationIcon = {
                    IconButton(onClick = ::leave) { Icon(HgIcons.Back, if (existing == null) "Save and go back" else "Back") }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 40.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    onClick = { pickEmoji = true },
                    shape = CircleShape,
                    color = color.copy(alpha = 0.18f),
                    modifier = Modifier.size(60.dp).semantics { contentDescription = "Pick an icon" },
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        if (draft.emoji.isNotBlank()) Text(draft.emoji, fontSize = 30.sp) else Icon(HgIcons.Add, null, tint = color)
                    }
                }
                Spacer(Modifier.width(14.dp))
                OutlinedTextField(
                    value = draft.name,
                    onValueChange = { change(draft.copy(name = it.take(40))) },
                    label = { Text("Goal") },
                    placeholder = { Text("e.g. Read a book") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                )
            }

            SectionTitle("Time each week")
            DurationFields(totalMinutes = draft.targetMinutes, onChange = { change(draft.copy(targetMinutes = it)) })
            if (draft.targetMinutes < 5) {
                Text("Give it at least 5 minutes a week.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
            Gap(8.dp)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(1, 3, 5, 10, 20).forEach { h ->
                    FilterChip(
                        selected = draft.targetMinutes == h * 60,
                        onClick = { change(draft.copy(targetMinutes = h * 60)) },
                        label = { Text("${h}h") },
                    )
                }
            }

            SectionTitle("Color")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                repeat(GoalPalette.size) { i ->
                    val selected = i == draft.colorIndex
                    Box(
                        Modifier
                            .weight(1f)
                            .aspectRatio(1f)
                            .clickable(role = Role.RadioButton, onClickLabel = "Pick color") { change(draft.copy(colorIndex = i)) }
                            .then(if (selected) Modifier.border(3.dp, MaterialTheme.colorScheme.onSurface, CircleShape) else Modifier)
                            .padding(5.dp)
                            .background(GoalPalette.color(i), CircleShape),
                    )
                }
            }

            SectionTitle("Reminder")
            val reminder = draft.reminder
            SoftCard {
                SwitchRow(
                    title = "Remind me to start",
                    subtitle = if (reminder?.enabled == true) {
                        "${daysText(reminder.days, firstDay)} at ${minuteOfDayText(context, reminder.minuteOfDay)}"
                    } else {
                        "A notification on the days and at the time you choose"
                    },
                    checked = reminder?.enabled == true,
                    onChange = { on ->
                        change(draft.copy(reminder = (reminder ?: Reminder()).copy(enabled = on)))
                        if (on && !perms.notifications) enableNotifications()
                    },
                )
                if (reminder?.enabled == true) {
                    Gap(12.dp)
                    DaysPicker(reminder.days, firstDay) { days -> change(draft.copy(reminder = reminder.copy(days = days))) }
                    Gap(12.dp)
                    OutlinedButton(onClick = { pickTime = true }) {
                        Icon(HgIcons.Bell, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("At ${minuteOfDayText(context, reminder.minuteOfDay)}")
                    }
                    if (reminder.days.isEmpty()) {
                        Gap(6.dp)
                        Text("Pick at least one day.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    }
                }
            }

            SectionTitle("Extras")
            ExpandableCard(
                title = "Focus mode",
                summary = focusSummary(draft.focus),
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
                open = minimumOpen,
                onToggle = { minimumOpen = !minimumOpen },
            ) {
                SwitchRow(
                    title = "Count a smaller amount as a win",
                    subtitle = "Weeks where you reach it keep your streak going",
                    checked = draft.minimumMinutes != null,
                    onChange = { on ->
                        change(draft.copy(minimumMinutes = if (on) roundTo30(draft.targetMinutes * 3 / 4).coerceAtMost(draft.targetMinutes) else null))
                    },
                )
                draft.minimumMinutes?.let { minimum ->
                    Gap(8.dp)
                    DurationFields(totalMinutes = minimum, onChange = { change(draft.copy(minimumMinutes = it.coerceAtMost(draft.targetMinutes))) })
                }
            }

            Gap(28.dp)
            if (existing == null) {
                Button(
                    onClick = ::leave,
                    enabled = draft.isValid,
                    modifier = Modifier.fillMaxWidth().height(56.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = color, contentColor = OnGoalColor),
                ) { Text("Create goal") }
            } else {
                TextButton(
                    onClick = { confirmDelete = true },
                    enabled = lockedUntil == null,
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) {
                    Icon(HgIcons.Delete, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Delete goal")
                }
                if (lockedUntil != null) {
                    Text(
                        "You can delete this goal after its locked session ends at ${timeOfDay(lockedUntil)}.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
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
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete ${existing.name}?") },
            text = {
                Text(
                    if (count == 0) "This can't be undone."
                    else "Its ${plural(count, "logged session")} will be deleted too. This can't be undone.",
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmDelete = false
                        SessionController.deleteGoal(context, existing.id)
                        nav.back()
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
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
    val state = rememberTimePickerState(
        initialHour = minuteOfDay / 60,
        initialMinute = minuteOfDay % 60,
        is24Hour = DateFormat.is24HourFormat(context),
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { TimePicker(state = state) },
        confirmButton = { TextButton(onClick = { onPick(state.hour * 60 + state.minute) }) { Text("OK") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EmojiPickerDialog(selected: String, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Pick an icon") },
        text = {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                emojiChoices.forEach { emoji ->
                    Surface(
                        onClick = { onPick(emoji) },
                        shape = CircleShape,
                        color = if (emoji == selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                        modifier = Modifier.size(48.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) { Text(emoji, fontSize = 26.sp) }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onPick("") }) { Text("No icon") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** A card that opens to show more settings, so the goal screen stays short. */
@Composable
private fun ExpandableCard(
    title: String,
    summary: String,
    open: Boolean,
    onToggle: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        Column {
            Row(
                Modifier.fillMaxWidth().clickable(onClick = onToggle).padding(horizontal = 20.dp, vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleMedium)
                    Text(summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Icon(if (open) HgIcons.ExpandLess else HgIcons.ExpandMore, if (open) "Close" else "Open")
            }
            AnimatedVisibility(open) {
                Column(Modifier.padding(start = 20.dp, end = 20.dp, bottom = 20.dp), content = content)
            }
        }
    }
}

@Composable
private fun FocusModeSettings(
    focus: FocusConfig,
    lockedUntil: Long?,
    perms: PermissionState,
    onChange: (FocusConfig) -> Unit,
    onPickApps: () -> Unit,
    onSetup: () -> Unit,
) {
    if (lockedUntil != null) {
        Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.secondaryContainer) {
            Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(HgIcons.Lock, null, Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
                Text(
                    "This goal's session is locked until ${timeOfDay(lockedUntil)}. Changes here apply from the next session.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
        Gap(12.dp)
    }
    Text("Apps during a session", style = MaterialTheme.typography.titleSmall)
    Gap(8.dp)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(AppMode.OFF to "Off", AppMode.BLOCK to "Block apps", AppMode.ALLOW_ONLY to "Allow only").forEach { (mode, label) ->
            FilterChip(
                selected = focus.appMode == mode,
                onClick = { onChange(focus.copy(appMode = mode)) },
                label = { Text(label, maxLines = 1) },
            )
        }
    }
    Gap(8.dp)
    when (focus.appMode) {
        AppMode.OFF -> Text(
            "All apps work during sessions.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        AppMode.BLOCK -> {
            Text(
                "The apps you pick show a \"you're focusing\" screen instead of opening.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Gap(8.dp)
            OutlinedButton(onClick = onPickApps) {
                Text(if (focus.blockedApps.isEmpty()) "Pick apps to block" else "Blocking ${plural(focus.blockedApps.size, "app")} · change")
            }
        }
        AppMode.ALLOW_ONLY -> {
            Text(
                "Only the apps you pick open. Phone, Settings, keyboard and home screen always work.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Gap(8.dp)
            OutlinedButton(onClick = onPickApps) {
                Text(if (focus.allowedApps.isEmpty()) "Pick allowed apps" else "${plural(focus.allowedApps.size, "app")} allowed · change")
            }
        }
    }
    if (focus.appMode != AppMode.OFF && !perms.appBlocking) {
        TextButton(onClick = onSetup) { Text("App blocking needs a one-time setup ›") }
    }
    Gap(12.dp)
    SwitchRow(
        title = "Quiet mode",
        subtitle = "Silence calls and notifications during a session",
        checked = focus.quiet,
        onChange = { onChange(focus.copy(quiet = it)) },
    )
    if (focus.quiet) {
        PeopleChooser("Calls from", focus.calls) { onChange(focus.copy(calls = it)) }
        PeopleChooser("Texts and messages from", focus.messages) { onChange(focus.copy(messages = it)) }
        SwitchRow(
            title = "Let repeat callers through",
            subtitle = "If someone calls twice within 15 minutes, the second call rings",
            checked = focus.repeatCallers,
            onChange = { onChange(focus.copy(repeatCallers = it)) },
        )
        Text(
            "Favorites are the contacts you've starred. Alarms, music and videos still play. Other " +
                "notifications wait quietly until the session ends.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (!perms.quietMode) {
            TextButton(onClick = onSetup) { Text("Quiet mode needs a one-time setup ›") }
        }
    }
    if (focus.isOn) {
        Gap(12.dp)
        SwitchRow(
            title = "Lock sessions",
            subtitle = "No pausing or stopping until the time you pick is up, so blocked apps stay blocked. " +
                "You can switch it off when you start.",
            checked = focus.lockSessions,
            onChange = { onChange(focus.copy(lockSessions = it)) },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PeopleChooser(label: String, value: People, onChange: (People) -> Unit) {
    Gap(8.dp)
    Text(label, style = MaterialTheme.typography.bodyLarge)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(
            People.EVERYONE to "Everyone",
            People.CONTACTS to "Contacts",
            People.FAVORITES to "Favorites",
            People.NOBODY to "Nobody",
        ).forEach { (p, text) ->
            FilterChip(selected = value == p, onClick = { onChange(p) }, label = { Text(text) })
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AppPickerDialog(
    title: String,
    initial: List<String>,
    onDone: (List<String>) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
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
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) {
            Scaffold(
                topBar = {
                    TopAppBar(
                        title = { Text(title) },
                        navigationIcon = { IconButton(onClick = onDismiss) { Icon(HgIcons.Close, "Cancel") } },
                        actions = {
                            TextButton(onClick = { onDone(selected.toList()) }) { Text("Done (${selected.size})") }
                        },
                    )
                },
            ) { padding ->
                Column(Modifier.padding(padding)) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        leadingIcon = { Icon(HgIcons.Search, null) },
                        placeholder = { Text("Search apps") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                    val list = apps
                    if (list == null) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                    } else {
                        val shown = if (query.isBlank()) list else list.filter { it.label.contains(query.trim(), ignoreCase = true) }
                        LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
                            items(shown, key = { it.pkg }) { app ->
                                val checked = app.pkg in selected
                                Row(
                                    Modifier
                                        .fillMaxWidth()
                                        .clickable(role = Role.Checkbox) {
                                            selected = if (checked) selected - app.pkg else selected + app.pkg
                                        }
                                        .padding(horizontal = 16.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    AppIcon(app.pkg)
                                    Spacer(Modifier.width(14.dp))
                                    Text(
                                        app.label,
                                        style = MaterialTheme.typography.bodyLarge,
                                        modifier = Modifier.weight(1f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Checkbox(checked = checked, onCheckedChange = null)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun AppIcon(pkg: String, size: androidx.compose.ui.unit.Dp = 40.dp) {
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
        Box(Modifier.size(size).background(MaterialTheme.colorScheme.surfaceVariant, CircleShape))
    }
}

private fun roundTo30(minutes: Int): Int = ((minutes + 15) / 30 * 30).coerceAtLeast(30)

private fun nextFreeColor(data: AppData): Int {
    val used = data.goals.map { it.colorIndex.mod(GoalPalette.size) }.toSet()
    return (0 until GoalPalette.size).firstOrNull { it !in used } ?: (data.goals.size % GoalPalette.size)
}
