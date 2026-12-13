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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.hourglass.R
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
    val lockedUntil = lockedSession?.plannedEndAt()?.let { timeOfDay(it) } ?: stringResource(R.string.its_time_is_up)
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
            ScreenTitle(stringResource(R.string.settings))

            SectionHeader(stringResource(R.string.language))
            CardGroup {
                Column(Modifier.padding(16.dp)) {
                    val activity = context.findActivity()
                    var language by remember { mutableStateOf(AppLanguage.current(context)) }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        (listOf("" to stringResource(R.string.phone_language)) + AppLanguage.choices).forEach { (tag, name) ->
                            HgChip(
                                name,
                                selected = language == tag,
                                onClick = {
                                    language = tag
                                    activity?.let { AppLanguage.set(it, tag) }
                                },
                            )
                        }
                    }
                }
            }

            SectionHeader(stringResource(R.string.week_section))
            CardGroup {
                Column(Modifier.padding(16.dp)) {
                    Text(stringResource(R.string.week_starts_on), style = Hg.type.labelLarge, color = c.text)
                    Gap(12.dp)
                    val phoneDefault = WeekFields.of(Locale.getDefault()).firstDayOfWeek
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        HgChip(
                            stringResource(R.string.phone_default_x, dayName(phoneDefault)),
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
                        stringResource(R.string.goals_reset_at, dayName(firstDayOf(settings))),
                        style = Hg.type.bodySmall,
                        color = c.textSecondary,
                    )
                }
                RowDivider()
                ListRow(
                    title = stringResource(R.string.your_hours),
                    subtitle = settings.freeTime?.let { stringResource(R.string.x_free_a_week, formatDuration(it.weekTotalMinutes * MINUTE)) }
                        ?: stringResource(R.string.set_free_time_and_plan),
                    icon = HgIcons.Clock,
                    onClick = { nav.plan() },
                    trailing = { Icon(HgIcons.ChevronRight, null, Modifier.size(18.dp), tint = c.textTertiary) },
                )
            }

            SectionHeader(stringResource(R.string.weekly_nudges))
            CardGroup {
                SwitchRow(
                    title = stringResource(R.string.nudge_when_behind),
                    subtitle = stringResource(R.string.nudge_when_behind_text),
                    icon = HgIcons.Bell,
                    checked = settings.remindersEnabled,
                    onChange = { on -> SessionController.updateSettings(context) { it.copy(remindersEnabled = on) } },
                )
                if (settings.remindersEnabled) {
                    RowDivider()
                    ListRow(
                        title = stringResource(R.string.nudge_time),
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
                    title = stringResource(R.string.nudge_me_at),
                    onPick = { minute ->
                        SessionController.updateSettings(context) { it.copy(reminderMinute = minute) }
                        pickNudgeTime = false
                    },
                    onDismiss = { pickNudgeTime = false },
                )
            }

            val goalsBlockingApps = data.goals.count { it.focus.appMode != AppMode.OFF }
            SectionHeader(stringResource(R.string.focus_mode))
            CardGroup {
                // Only when a goal blocks apps: no nudge to give access that nothing uses.
                if (goalsBlockingApps > 0) {
                    PermissionRow(HgIcons.Apps, stringResource(R.string.app_blocking), null, perms.appBlockingReady, stringResource(R.string.set_up)) { nav.focusSetup() }
                    RowDivider()
                }
                PermissionRow(HgIcons.Quiet, stringResource(R.string.quiet_mode), stringResource(R.string.dnd_access), perms.quietMode, stringResource(R.string.set_up)) { nav.focusSetup() }
                RowDivider()
                PermissionRow(HgIcons.Bell, stringResource(R.string.notifications), null, perms.notifications, stringResource(R.string.turn_on), enableNotifications)
                RowDivider()
                Column(Modifier.padding(16.dp)) {
                    Text(
                        if (lockedFocus?.quiet == true) {
                            stringResource(R.string.locked_keeps_quiet, lockedUntil)
                        } else {
                            stringResource(R.string.quiet_off_hint)
                        },
                        style = Hg.type.bodySmall,
                        color = c.textSecondary,
                    )
                    Gap(12.dp)
                    HgButton(
                        stringResource(R.string.turn_quiet_off_now),
                        onClick = {
                            QuietMode.deactivate(context)
                            Toast.makeText(context, context.getString(R.string.quiet_mode_is_off), Toast.LENGTH_SHORT).show()
                        },
                        enabled = lockedFocus?.quiet != true,
                        style = ButtonStyle.Secondary,
                        size = ButtonSize.M,
                        icon = HgIcons.Quiet,
                    )
                }
            }

            if (goalsBlockingApps > 0 || perms.usageAccess || perms.overlay) {
                SectionHeader(stringResource(R.string.app_blocking))
                CardGroup {
                    Column(Modifier.padding(16.dp)) {
                        Text(
                            stringResource(R.string.app_blocking_privacy),
                            style = Hg.type.bodyMedium,
                            color = c.textSecondary,
                        )
                        if (lockedFocus?.blocksApps == true) {
                            Gap(14.dp)
                            HgButton(stringResource(R.string.turn_off_app_blocking), onClick = {}, enabled = false, style = ButtonStyle.Danger, size = ButtonSize.M, icon = HgIcons.Ban)
                            Gap(10.dp)
                            Row(verticalAlignment = Alignment.Top) {
                                Icon(HgIcons.Lock, null, Modifier.padding(top = 1.dp).size(16.dp), tint = c.accent)
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    stringResource(R.string.locked_blocks_apps, lockedUntil),
                                    style = Hg.type.bodySmall,
                                    color = c.textSecondary,
                                )
                            }
                        } else if (goalsBlockingApps > 0) {
                            Gap(14.dp)
                            HgButton(
                                stringResource(R.string.turn_off_app_blocking),
                                onClick = { confirmTurnOff = true },
                                style = ButtonStyle.Danger,
                                size = ButtonSize.M,
                                icon = HgIcons.Ban,
                            )
                        } else {
                            Gap(10.dp)
                            Text(
                                stringResource(R.string.app_blocking_off_take_back),
                                style = Hg.type.bodyMedium,
                                color = c.text,
                            )
                        }
                    }
                    if (lockedFocus?.blocksApps != true && goalsBlockingApps == 0) {
                        RowDivider()
                        AccessRow(stringResource(R.string.usage_access), perms.usageAccess) { Permissions.openUsageAccess(context) }
                        RowDivider()
                        AccessRow(stringResource(R.string.display_over_apps), perms.overlay) { Permissions.openOverlaySettings(context) }
                    }
                }
            }
            if (confirmTurnOff) {
                val nextSteps = perms.usageAccess || perms.overlay
                HgDialog(
                    onDismiss = { confirmTurnOff = false },
                    title = stringResource(R.string.turn_off_app_blocking_q),
                    icon = HgIcons.Ban,
                    danger = true,
                    confirmLabel = stringResource(R.string.turn_off),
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
                            stringResource(if (nextSteps) R.string.turn_off_blocking_text_steps else R.string.turn_off_blocking_text),
                            style = Hg.type.bodyMedium,
                        )
                    },
                )
            }

            SectionHeader(stringResource(R.string.privacy))
            CardGroup {
                PrivacyRow(
                    HgIcons.Lock,
                    stringResource(R.string.privacy_stored),
                )
                RowDivider()
                PrivacyRow(
                    HgIcons.Shield,
                    stringResource(R.string.privacy_no_internet),
                )
            }

            Gap(36.dp)
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                TimeRing(left = 0.75f, color = c.accent, modifier = Modifier.size(26.dp), stroke = 2.5.dp)
                Gap(8.dp)
                Text("Hourglass ${version ?: ""}".trim(), style = Hg.type.labelMedium, color = c.textSecondary)
                Gap(4.dp)
                Text(
                    stringResource(R.string.font_credit),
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
                Pill(stringResource(R.string.on), PillTone.Good, icon = HgIcons.Check)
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
        subtitle = if (granted) stringResource(R.string.still_has_this) else null,
        trailing = {
            if (granted) {
                HgButton(stringResource(R.string.switch_off), onOpen, style = ButtonStyle.Secondary, size = ButtonSize.S)
            } else {
                Pill(stringResource(R.string.off), PillTone.Good, icon = HgIcons.Check)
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
