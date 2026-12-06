package app.hourglass.ui

import android.content.pm.PackageManager
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.hourglass.data.AppData
import app.hourglass.data.AppMode
import app.hourglass.focus.PermissionState
import app.hourglass.focus.Permissions
import app.hourglass.focus.QuietMode
import app.hourglass.logic.firstDayOf
import app.hourglass.session.SessionController
import app.hourglass.ui.theme.StatusColors
import java.time.DayOfWeek
import java.time.format.TextStyle
import java.time.temporal.WeekFields
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(data: AppData, now: Long, nav: Nav) {
    val context = LocalContext.current
    val settings = data.settings
    // While a locked session runs, nothing here can undo the focus settings it started with.
    val lockedSession = data.active?.takeIf { it.isLocked(now) }
    val lockedFocus = lockedSession?.lock?.focus
    val lockedUntil = lockedSession?.plannedEndAt()?.let { timeOfDay(it) } ?: "its time is up"
    var pickNudgeTime by rememberSaveable { mutableStateOf(false) }
    var confirmTurnOff by rememberSaveable { mutableStateOf(false) }
    val resumeTick = rememberResumeTick()
    val perms = remember(resumeTick) { PermissionState.read(context) }
    val enableNotifications = rememberNotificationEnabler()
    val version = remember {
        try {
            val pm = context.packageManager
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(0)).versionName
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(context.packageName, 0).versionName
            }
        } catch (_: Exception) {
            null
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Settings") },
                navigationIcon = { IconButton(onClick = nav.back) { Icon(HgIcons.Back, "Back") } },
            )
        },
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 32.dp),
        ) {
            SectionTitle("Week")
            Text("My week starts on", style = MaterialTheme.typography.bodyLarge)
            val phoneDefault = WeekFields.of(Locale.getDefault()).firstDayOfWeek
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = settings.weekStart == 0,
                    onClick = { SessionController.updateSettings(context) { it.copy(weekStart = 0) } },
                    label = { Text("Phone default (${dayName(phoneDefault)})") },
                )
                listOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY, DayOfWeek.MONDAY).forEach { day ->
                    FilterChip(
                        selected = settings.weekStart == day.value,
                        onClick = { SessionController.updateSettings(context) { it.copy(weekStart = day.value) } },
                        label = { Text(dayName(day)) },
                    )
                }
            }
            Text(
                "Weekly goals reset at midnight at the start of ${dayName(firstDayOf(settings))}.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            SectionTitle("Weekly nudges")
            SwitchRow(
                title = "Nudge me when I fall behind",
                subtitle = "From the third day of the week, plus last week's results when a new week starts. " +
                    "Reminders to start a goal are set on each goal.",
                checked = settings.remindersEnabled,
                onChange = { on -> SessionController.updateSettings(context) { it.copy(remindersEnabled = on) } },
            )
            if (settings.remindersEnabled) {
                OutlinedButton(onClick = { pickNudgeTime = true }) {
                    Icon(HgIcons.Bell, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("At ${minuteOfDayText(context, settings.reminderMinute)}")
                }
            }
            if (pickNudgeTime) {
                TimePickerDialog(
                    minuteOfDay = settings.reminderMinute,
                    title = "Nudge me at",
                    onPick = { minute ->
                        SessionController.updateSettings(context) { it.copy(reminderMinute = minute) }
                        pickNudgeTime = false
                    },
                    onDismiss = { pickNudgeTime = false },
                )
            }

            val goalsBlockingApps = data.goals.count { it.focus.appMode != AppMode.OFF }
            SectionTitle("Focus mode")
            // Only when a goal blocks apps: no nudge to give access that nothing uses.
            if (goalsBlockingApps > 0) {
                PermissionRow("App blocking", perms.appBlocking, "Set up") { nav.focusSetup() }
            }
            PermissionRow("Quiet mode (Do Not Disturb access)", perms.quietMode, "Set up") { nav.focusSetup() }
            PermissionRow("Notifications", perms.notifications, "Turn on", enableNotifications)
            OutlinedButton(
                onClick = {
                    QuietMode.deactivate(context)
                    Toast.makeText(context, "Quiet mode is off", Toast.LENGTH_SHORT).show()
                },
                enabled = lockedFocus?.quiet != true,
                modifier = Modifier.padding(top = 8.dp),
            ) { Text("Turn quiet mode off now") }
            Text(
                if (lockedFocus?.quiet == true) "Your locked session keeps quiet mode on until $lockedUntil."
                else "Only needed if quiet mode ever stays on after a session.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            if (goalsBlockingApps > 0 || perms.usageAccess || perms.overlay) {
                SectionTitle("App blocking")
                Text(
                    "Only while a session that blocks apps is running, Hourglass checks which app is open, " +
                        "looking back 15 minutes at most. It doesn't keep that list or see what's on your screen.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Gap(8.dp)
                if (lockedFocus?.blocksApps == true) {
                    OutlinedButton(onClick = {}, enabled = false) { Text("Turn off app blocking") }
                    Text(
                        "Your locked session blocks apps until $lockedUntil. You can turn app blocking off after that.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else if (goalsBlockingApps > 0) {
                    OutlinedButton(onClick = { confirmTurnOff = true }) { Text("Turn off app blocking") }
                } else {
                    Text(
                        "App blocking is off in all your goals. To also take back Hourglass's access, switch " +
                            "Hourglass off on these two pages:",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Gap(4.dp)
                    AccessRow("Usage access", perms.usageAccess) { Permissions.openUsageAccess(context) }
                    AccessRow("Display over other apps", perms.overlay) { Permissions.openOverlaySettings(context) }
                }
            }
            if (confirmTurnOff) {
                val nextSteps = if (perms.usageAccess || perms.overlay) {
                    " Next, switch Hourglass off on two phone pages to take back its access: Usage access, then " +
                        "Display over other apps."
                } else {
                    ""
                }
                AlertDialog(
                    onDismissRequest = { confirmTurnOff = false },
                    title = { Text("Turn off app blocking?") },
                    text = {
                        Text(
                            "No goal will block apps any more, starting now.$nextSteps You can set it up again " +
                                "any time in a goal's focus settings.",
                        )
                    },
                    confirmButton = {
                        TextButton(
                            onClick = {
                                confirmTurnOff = false
                                SessionController.turnOffAppBlocking(context)
                                when {
                                    perms.usageAccess -> Permissions.openUsageAccess(context)
                                    perms.overlay -> Permissions.openOverlaySettings(context)
                                }
                            },
                        ) { Text("Turn off") }
                    },
                    dismissButton = { TextButton(onClick = { confirmTurnOff = false }) { Text("Cancel") } },
                )
            }

            SectionTitle("Privacy")
            Text(
                "Your goals, notes and tasks are stored only on this phone, encrypted with a key that never " +
                    "leaves it. They aren't in your phone's backup, so if you uninstall Hourglass or lose the " +
                    "phone, they're gone.",
                style = MaterialTheme.typography.bodyMedium,
            )
            Gap(8.dp)
            Text(
                "Hourglass has no internet access, so nothing you enter can leave your phone through the app.",
                style = MaterialTheme.typography.bodyMedium,
            )
            HorizontalDivider(Modifier.padding(vertical = 20.dp))
            Text(
                "Hourglass ${version ?: ""}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun PermissionRow(title: String, granted: Boolean, actionLabel: String, onAction: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
        }
        if (granted) {
            StatusChip("✓ On", StatusColors.good)
        } else {
            TextButton(onClick = onAction) { Text(actionLabel) }
        }
    }
}

/** A permission Hourglass no longer needs: shows whether it's still on, with a way to switch it off. */
@Composable
private fun AccessRow(title: String, granted: Boolean, onOpen: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        if (granted) {
            TextButton(onClick = onOpen) { Text("Switch off") }
        } else {
            StatusChip("✓ Off", StatusColors.good)
        }
    }
}

private fun dayName(day: DayOfWeek): String = day.getDisplayName(TextStyle.FULL, Locale.getDefault())

