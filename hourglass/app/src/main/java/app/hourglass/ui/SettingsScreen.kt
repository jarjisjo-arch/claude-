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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.hourglass.Graph
import app.hourglass.data.AppData
import app.hourglass.focus.PermissionState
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
fun SettingsScreen(data: AppData, nav: Nav) {
    val context = LocalContext.current
    val settings = data.settings
    val backedUp by Graph.repo.backedUp.collectAsStateWithLifecycle()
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

            SectionTitle("Reminders")
            SwitchRow(
                title = "Reminders",
                subtitle = "A nudge when a goal falls behind (from the third day of the week), and last week's " +
                    "results when a new week starts",
                checked = settings.remindersEnabled,
                onChange = { on -> SessionController.updateSettings(context) { it.copy(remindersEnabled = on) } },
            )
            if (settings.remindersEnabled) {
                Text("Remind me at", style = MaterialTheme.typography.bodyLarge)
                Stepper(
                    value = minuteOfDayText(context, settings.reminderMinute),
                    onMinus = {
                        SessionController.updateSettings(context) {
                            it.copy(reminderMinute = (it.reminderMinute - 30).coerceAtLeast(6 * 60))
                        }
                    },
                    onPlus = {
                        SessionController.updateSettings(context) {
                            it.copy(reminderMinute = (it.reminderMinute + 30).coerceAtMost(23 * 60))
                        }
                    },
                    minusEnabled = settings.reminderMinute > 6 * 60,
                    plusEnabled = settings.reminderMinute < 23 * 60,
                )
            }

            SectionTitle("Focus mode")
            PermissionRow("App blocking", perms.appBlocking, "Set up") { nav.focusSetup() }
            PermissionRow("Quiet mode (Do Not Disturb access)", perms.quietMode, "Set up") { nav.focusSetup() }
            PermissionRow("Notifications", perms.notifications, "Turn on", enableNotifications)
            OutlinedButton(
                onClick = {
                    QuietMode.deactivate(context)
                    Toast.makeText(context, "Quiet mode is off", Toast.LENGTH_SHORT).show()
                },
                modifier = Modifier.padding(top = 8.dp),
            ) { Text("Turn quiet mode off now") }
            Text(
                "Only needed if quiet mode ever stays on after a session.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            SectionTitle("Privacy and backup")
            SwitchRow(
                title = "Include in phone backup",
                subtitle = if (backedUp) {
                    "On: your goals and notes are part of your phone's Google backup, so they come back when you " +
                        "set up a new phone."
                } else {
                    "Off: your goals and notes stay only on this phone. If you uninstall Hourglass or lose the " +
                        "phone, they're gone."
                },
                checked = backedUp,
                onChange = { on ->
                    if (!Graph.repo.setBackedUp(on)) {
                        Toast.makeText(
                            context,
                            "Couldn't change this. Your phone may be out of storage.",
                            Toast.LENGTH_LONG,
                        ).show()
                    }
                },
            )
            Gap(8.dp)
            Text(
                "Hourglass has no internet access, so nothing you enter can leave your phone through the app. " +
                    "During a session that blocks apps, Hourglass uses Usage access to check which app you just " +
                    "opened. It can't read what's on your screen.",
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

private fun dayName(day: DayOfWeek): String = day.getDisplayName(TextStyle.FULL, Locale.getDefault())

private fun minuteOfDayText(context: android.content.Context, minute: Int): String {
    val cal = java.util.Calendar.getInstance().apply {
        set(java.util.Calendar.HOUR_OF_DAY, minute / 60)
        set(java.util.Calendar.MINUTE, minute % 60)
    }
    return android.text.format.DateFormat.getTimeFormat(context).format(cal.time)
}
