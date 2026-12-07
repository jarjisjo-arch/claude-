package app.hourglass.ui

import android.content.pm.PackageManager
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.hourglass.data.AppData
import app.hourglass.data.AppMode
import app.hourglass.focus.PermissionState
import app.hourglass.focus.Permissions
import app.hourglass.focus.QuietMode
import app.hourglass.logic.firstDayOf
import app.hourglass.logic.MINUTE
import app.hourglass.logic.formatDuration
import app.hourglass.session.SessionController
import app.hourglass.ui.theme.Hg
import java.time.DayOfWeek
import java.time.format.TextStyle
import java.time.temporal.WeekFields
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(data: AppData, now: Long, nav: Nav) {
    val context = LocalContext.current
    val c = Hg.colors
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

    Column(Modifier.fillMaxSize().background(c.canvas)) {
        TopBar(onBack = nav.back)
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 40.dp),
        ) {
            ScreenTitle("Settings")

            SectionHeader("Week")
            CardGroup {
                Column(Modifier.padding(16.dp)) {
                    Text("My week starts on", style = Hg.type.labelLarge, color = c.text)
                    Gap(12.dp)
                    val phoneDefault = WeekFields.of(Locale.getDefault()).firstDayOfWeek
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        HgChip(
                            "Phone default (${dayName(phoneDefault)})",
                            selected = settings.weekStart == 0,
                            onClick = { SessionController.updateSettings(context) { it.copy(weekStart = 0) } },
                        )
                        listOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY, DayOfWeek.MONDAY).forEach { day ->
                            HgChip(
                                dayName(day),
                                selected = settings.weekStart == day.value,
                                onClick = { SessionController.updateSettings(context) { it.copy(weekStart = day.value) } },
                            )
                        }
                    }
                    Gap(12.dp)
                    Text(
                        "Weekly goals reset at midnight at the start of ${dayName(firstDayOf(settings))}.",
                        style = Hg.type.bodySmall,
                        color = c.textSecondary,
                    )
                }
                RowDivider()
                ListRow(
                    title = "Your hours",
                    subtitle = settings.freeTime?.let { "${formatDuration(it.weekTotalMinutes * MINUTE)} free a week" } ?: "Set your free time and plan each day",
                    icon = HgIcons.Hourglass,
                    onClick = { nav.plan() },
                    trailing = { Icon(HgIcons.ChevronRight, null, Modifier.size(18.dp), tint = c.textTertiary) },
                )
            }

            SectionHeader("Weekly nudges")
            CardGroup {
                SwitchRow(
                    title = "Nudge me when I fall behind",
                    subtitle = "From the third day of the week, plus last week's results when a new week starts. " +
                        "Reminders to start a goal are set on each goal.",
                    icon = HgIcons.Bell,
                    checked = settings.remindersEnabled,
                    onChange = { on -> SessionController.updateSettings(context) { it.copy(remindersEnabled = on) } },
                )
                if (settings.remindersEnabled) {
                    RowDivider()
                    ListRow(
                        title = "Nudge time",
                        icon = HgIcons.Clock,
                        onClick = { pickNudgeTime = true },
                        trailing = {
                            Text(minuteOfDayText(context, settings.reminderMinute), style = Hg.type.labelLarge, color = c.accent)
                            Icon(HgIcons.ChevronRight, null, Modifier.padding(start = 4.dp).size(18.dp), tint = c.textTertiary)
                        },
                    )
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
            SectionHeader("Focus mode")
            CardGroup {
                // Only when a goal blocks apps: no nudge to give access that nothing uses.
                if (goalsBlockingApps > 0) {
                    PermissionRow(HgIcons.Apps, "App blocking", null, perms.appBlocking, "Set up") { nav.focusSetup() }
                    RowDivider()
                }
                PermissionRow(HgIcons.Quiet, "Quiet mode", "Do Not Disturb access", perms.quietMode, "Set up") { nav.focusSetup() }
                RowDivider()
                PermissionRow(HgIcons.Bell, "Notifications", null, perms.notifications, "Turn on", enableNotifications)
                RowDivider()
                Column(Modifier.padding(16.dp)) {
                    Text(
                        if (lockedFocus?.quiet == true) "Your locked session keeps quiet mode on until $lockedUntil."
                        else "Only needed if quiet mode ever stays on after a session.",
                        style = Hg.type.bodySmall,
                        color = c.textSecondary,
                    )
                    Gap(12.dp)
                    HgButton(
                        "Turn quiet mode off now",
                        onClick = {
                            QuietMode.deactivate(context)
                            Toast.makeText(context, "Quiet mode is off", Toast.LENGTH_SHORT).show()
                        },
                        enabled = lockedFocus?.quiet != true,
                        style = ButtonStyle.Secondary,
                        size = ButtonSize.M,
                        icon = HgIcons.Quiet,
                    )
                }
            }

            if (goalsBlockingApps > 0 || perms.usageAccess || perms.overlay) {
                SectionHeader("App blocking")
                CardGroup {
                    Column(Modifier.padding(16.dp)) {
                        Text(
                            "Only while a session that blocks apps is running, Hourglass checks which app is open, " +
                                "looking back 15 minutes at most. It doesn't keep that list or see what's on your screen.",
                            style = Hg.type.bodyMedium,
                            color = c.textSecondary,
                        )
                        if (lockedFocus?.blocksApps == true) {
                            Gap(14.dp)
                            HgButton("Turn off app blocking", onClick = {}, enabled = false, style = ButtonStyle.Danger, size = ButtonSize.M, icon = HgIcons.Ban)
                            Gap(10.dp)
                            Row(verticalAlignment = Alignment.Top) {
                                Icon(HgIcons.Lock, null, Modifier.padding(top = 1.dp).size(16.dp), tint = c.accent)
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    "Your locked session blocks apps until $lockedUntil. You can turn app blocking off after that.",
                                    style = Hg.type.bodySmall,
                                    color = c.textSecondary,
                                )
                            }
                        } else if (goalsBlockingApps > 0) {
                            Gap(14.dp)
                            HgButton(
                                "Turn off app blocking",
                                onClick = { confirmTurnOff = true },
                                style = ButtonStyle.Danger,
                                size = ButtonSize.M,
                                icon = HgIcons.Ban,
                            )
                        } else {
                            Gap(10.dp)
                            Text(
                                "App blocking is off in all your goals. To also take back Hourglass's access, switch " +
                                    "Hourglass off on these two pages:",
                                style = Hg.type.bodyMedium,
                                color = c.text,
                            )
                        }
                    }
                    if (lockedFocus?.blocksApps != true && goalsBlockingApps == 0) {
                        RowDivider()
                        AccessRow("Usage access", perms.usageAccess) { Permissions.openUsageAccess(context) }
                        RowDivider()
                        AccessRow("Display over other apps", perms.overlay) { Permissions.openOverlaySettings(context) }
                    }
                }
            }
            if (confirmTurnOff) {
                val nextSteps = if (perms.usageAccess || perms.overlay) {
                    " Next, switch Hourglass off on two phone pages to take back its access: Usage access, then " +
                        "Display over other apps."
                } else {
                    ""
                }
                HgDialog(
                    onDismiss = { confirmTurnOff = false },
                    title = "Turn off app blocking?",
                    icon = HgIcons.Ban,
                    danger = true,
                    confirmLabel = "Turn off",
                    onConfirm = {
                        confirmTurnOff = false
                        SessionController.turnOffAppBlocking(context)
                        when {
                            perms.usageAccess -> Permissions.openUsageAccess(context)
                            perms.overlay -> Permissions.openOverlaySettings(context)
                        }
                    },
                    text = {
                        Text(
                            "No goal will block apps any more, starting now.$nextSteps You can set it up again " +
                                "any time in a goal's focus settings.",
                            style = Hg.type.bodyMedium,
                        )
                    },
                )
            }

            SectionHeader("Privacy")
            CardGroup {
                PrivacyRow(
                    HgIcons.Lock,
                    "Your goals, notes and tasks are stored only on this phone, encrypted with a key that never " +
                        "leaves it. They aren't in your phone's backup, so if you uninstall Hourglass or lose the " +
                        "phone, they're gone.",
                )
                RowDivider()
                PrivacyRow(
                    HgIcons.Shield,
                    "Hourglass has no internet access, so nothing you enter can leave your phone through the app.",
                )
            }

            Gap(36.dp)
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(HgIcons.Hourglass, null, Modifier.size(22.dp), tint = c.accent)
                Gap(8.dp)
                Text("Hourglass ${version ?: ""}".trim(), style = Hg.type.labelMedium, color = c.textSecondary)
                Gap(4.dp)
                Text(
                    "Set in Fraunces and Manrope, under the SIL Open Font License.",
                    style = Hg.type.bodySmall,
                    color = c.textTertiary,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun PermissionRow(
    icon: ImageVector,
    title: String,
    subtitle: String?,
    granted: Boolean,
    actionLabel: String,
    onAction: () -> Unit,
) {
    ListRow(
        title = title,
        subtitle = subtitle,
        icon = icon,
        trailing = {
            if (granted) {
                Pill("On", PillTone.Good, icon = HgIcons.Check)
            } else {
                HgButton(actionLabel, onAction, size = ButtonSize.S)
            }
        },
    )
}

/** A permission Hourglass no longer needs: shows whether it's still on, with a way to switch it off. */
@Composable
private fun AccessRow(title: String, granted: Boolean, onOpen: () -> Unit) {
    ListRow(
        title = title,
        subtitle = if (granted) "Hourglass still has this" else null,
        trailing = {
            if (granted) {
                HgButton("Switch off", onOpen, style = ButtonStyle.Secondary, size = ButtonSize.S)
            } else {
                Pill("Off", PillTone.Good, icon = HgIcons.Check)
            }
        },
    )
}

@Composable
private fun PrivacyRow(icon: ImageVector, text: String) {
    val c = Hg.colors
    Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.Top) {
        IconTile(icon, tint = c.good, background = c.good.copy(alpha = if (c.isDark) 0.12f else 0.12f))
        Spacer(Modifier.width(14.dp))
        Text(text, style = Hg.type.bodyMedium, color = c.text)
    }
}

private fun dayName(day: DayOfWeek): String = day.getDisplayName(TextStyle.FULL, Locale.getDefault())
