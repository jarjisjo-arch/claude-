package app.hourglass.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.graphics.drawable.toBitmap
import app.hourglass.data.AppData
import app.hourglass.data.AppMode
import app.hourglass.data.FocusConfig
import app.hourglass.data.People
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.ZoneId

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun GoalEditorScreen(goalId: String?, data: AppData, now: Long, nav: Nav) {
    val context = LocalContext.current
    val existing = remember(goalId) { data.goal(goalId) }
    val currentTarget = remember(goalId) {
        existing?.targetFor(weekOf(now, firstDayOf(data.settings), ZoneId.systemDefault()))
    }
    var name by remember(goalId) { mutableStateOf(existing?.name ?: "") }
    var targetMin by remember(goalId) { mutableIntStateOf(currentTarget?.targetMinutes ?: 5 * 60) }
    var hasMinimum by remember(goalId) { mutableStateOf(currentTarget?.minimumMinutes != null) }
    var minimumMin by remember(goalId) {
        mutableIntStateOf(currentTarget?.minimumMinutes ?: roundTo30((currentTarget?.targetMinutes ?: 5 * 60) * 3 / 4))
    }
    var colorIndex by remember(goalId) {
        mutableIntStateOf(existing?.colorIndex ?: nextFreeColor(data))
    }
    var focus by remember(goalId) { mutableStateOf(existing?.focus ?: FocusConfig()) }
    var pickApps by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val resumeTick = rememberResumeTick()
    val perms = remember(resumeTick) { PermissionState.read(context) }

    fun save() {
        val minimum = if (hasMinimum) minimumMin.coerceAtMost(targetMin) else null
        if (existing == null) {
            SessionController.createGoal(name, colorIndex, targetMin, minimum, focus)
        } else {
            SessionController.updateGoal(context, existing.id, name, colorIndex, targetMin, minimum, focus)
        }
        nav.back()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (existing == null) "New goal" else "Edit goal") },
                navigationIcon = { IconButton(onClick = nav.back) { Icon(HgIcons.Close, "Close without saving") } },
                actions = {
                    TextButton(onClick = ::save, enabled = name.isNotBlank()) { Text("Save") }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 32.dp),
        ) {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it.take(40) },
                label = { Text("What do you want to work on?") },
                placeholder = { Text("e.g. Spanish, Guitar, Coding") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            )

            SectionTitle("Hours per week")
            Stepper(
                value = formatDuration(targetMin * MINUTE),
                onMinus = {
                    targetMin = (targetMin - 30).coerceAtLeast(30)
                    if (minimumMin > targetMin) minimumMin = targetMin
                },
                onPlus = { targetMin = (targetMin + 30).coerceAtMost(100 * 60) },
                minusEnabled = targetMin > 30,
                plusEnabled = targetMin < 100 * 60,
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(2, 5, 10, 20).forEach { h ->
                    FilterChip(
                        selected = targetMin == h * 60,
                        onClick = {
                            targetMin = h * 60
                            if (minimumMin > targetMin) minimumMin = roundTo30(targetMin * 3 / 4)
                        },
                        label = { Text("${h}h") },
                    )
                }
            }
            if (existing != null && currentTarget != null && currentTarget.targetMinutes != targetMin) {
                Text(
                    "Changes apply from this week. Past weeks keep the goal they had.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Gap(8.dp)
            SwitchRow(
                title = "Set a minimum too",
                subtitle = "A week where you reach the minimum still counts toward your streak",
                checked = hasMinimum,
                onChange = { hasMinimum = it },
            )
            if (hasMinimum) {
                Stepper(
                    value = formatDuration(minimumMin * MINUTE),
                    onMinus = { minimumMin = (minimumMin - 30).coerceAtLeast(30) },
                    onPlus = { minimumMin = (minimumMin + 30).coerceAtMost(targetMin) },
                    minusEnabled = minimumMin > 30,
                    plusEnabled = minimumMin < targetMin,
                )
            }

            SectionTitle("Color")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                repeat(GoalPalette.size) { i ->
                    val selected = i == colorIndex
                    Box(
                        Modifier
                            .size(36.dp)
                            .clickable(role = Role.RadioButton, onClickLabel = "Pick color") { colorIndex = i }
                            .then(
                                if (selected) {
                                    Modifier.border(3.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                                } else {
                                    Modifier
                                },
                            )
                            .padding(5.dp)
                            .background(GoalPalette.color(i), CircleShape),
                    )
                }
            }

            SectionTitle("Focus mode during sessions")
            Text("Apps", style = MaterialTheme.typography.titleSmall)
            Gap(8.dp)
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                val modes = listOf(AppMode.OFF to "Off", AppMode.BLOCK to "Block", AppMode.ALLOW_ONLY to "Allow only")
                modes.forEachIndexed { i, (mode, label) ->
                    SegmentedButton(
                        selected = focus.appMode == mode,
                        onClick = { focus = focus.copy(appMode = mode) },
                        shape = SegmentedButtonDefaults.itemShape(i, modes.size),
                        icon = {}, // no checkmark: keeps the labels from being cut off on small phones
                    ) { Text(label, maxLines = 1) }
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
                        "The apps you choose show a \"you're focusing\" screen instead of opening while a session runs.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Gap(8.dp)
                    OutlinedButton(onClick = { pickApps = true }) {
                        Text(
                            if (focus.blockedApps.isEmpty()) "Choose apps to block"
                            else "Blocking ${plural(focus.blockedApps.size, "app")} · change",
                        )
                    }
                }
                AppMode.ALLOW_ONLY -> {
                    Text(
                        "Only the apps you choose open while a session runs. Phone, Settings, your keyboard and " +
                            "home screen always work.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Gap(8.dp)
                    OutlinedButton(onClick = { pickApps = true }) {
                        Text(
                            if (focus.allowedApps.isEmpty()) "Choose allowed apps"
                            else "${plural(focus.allowedApps.size, "app")} allowed · change",
                        )
                    }
                }
            }
            if (focus.appMode != AppMode.OFF && !perms.appBlocking) {
                Gap(8.dp)
                Banner("App blocking needs a one-time setup.", "Set up", { nav.focusSetup() })
            }

            Gap(16.dp)
            SwitchRow(
                title = "Quiet mode",
                subtitle = "Do Not Disturb while a session runs",
                checked = focus.quiet,
                onChange = { focus = focus.copy(quiet = it) },
            )
            if (focus.quiet) {
                PeopleChooser("Calls from", focus.calls) { focus = focus.copy(calls = it) }
                PeopleChooser("Texts and messages from", focus.messages) { focus = focus.copy(messages = it) }
                SwitchRow(
                    title = "Let repeat callers through",
                    subtitle = "If someone calls twice within 15 minutes, the second call rings",
                    checked = focus.repeatCallers,
                    onChange = { focus = focus.copy(repeatCallers = it) },
                )
                Text(
                    "Favorites are the contacts you've starred in your Contacts app. Alarms, music and videos still " +
                        "play. Other notifications wait silently in your notification shade until the session ends.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (!perms.quietMode) {
                    Gap(8.dp)
                    Banner("Quiet mode needs Do Not Disturb access.", "Set up", { nav.focusSetup() })
                }
            }

            if (existing != null) {
                Gap(32.dp)
                OutlinedButton(
                    onClick = { confirmDelete = true },
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) {
                    Icon(HgIcons.Delete, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Delete goal")
                }
            }
        }
    }

    if (pickApps) {
        val blockMode = focus.appMode == AppMode.BLOCK
        AppPickerDialog(
            title = if (blockMode) "Apps to block" else "Apps allowed during sessions",
            initial = if (blockMode) focus.blockedApps else focus.allowedApps,
            onDone = { picked ->
                focus = if (blockMode) focus.copy(blockedApps = picked) else focus.copy(allowedApps = picked)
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
