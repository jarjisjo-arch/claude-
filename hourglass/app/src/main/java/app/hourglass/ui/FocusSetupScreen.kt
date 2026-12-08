package app.hourglass.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.hourglass.R
import app.hourglass.focus.PermissionState
import app.hourglass.focus.Permissions
import app.hourglass.logic.formatNumber
import app.hourglass.ui.theme.Hg
import app.hourglass.ui.theme.OnGoalColor

@Composable
fun FocusSetupScreen(nav: Nav) {
    val context = LocalContext.current
    val c = Hg.colors
    val resumeTick = rememberResumeTick()
    val perms = remember(resumeTick) { PermissionState.read(context) }
    val enableNotifications = rememberNotificationEnabler()
    val parts = listOf(perms.appBlockingReady, perms.quietMode, perms.notifications)

    Column(Modifier.fillMaxSize().background(c.canvas)) {
        TopBar(onBack = nav.back)
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 40.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            ScreenTitle(
                stringResource(R.string.focus_setup_title),
                subtitle = stringResource(R.string.focus_setup_subtitle),
            )
            // Three segments, filled as each part is ready.
            val readyText = stringResource(R.string.x_of_3_ready, parts.count { it })
            Row(
                Modifier.fillMaxWidth().semantics(mergeDescendants = true) {
                    contentDescription = readyText
                },
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                parts.forEach { ready ->
                    Box(Modifier.weight(1f).height(6.dp).background(if (ready) c.good else c.track, CircleShape))
                }
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.x_3_ready, parts.count { it }), style = Hg.type.labelMedium, color = c.textSecondary)
            }
            Gap(2.dp)

            SetupCard(number = 1, title = stringResource(R.string.app_blocking), done = perms.appBlockingReady) {
                Text(
                    stringResource(R.string.app_blocking_setup_text),
                    style = Hg.type.bodyMedium,
                    color = c.textSecondary,
                )
                if (!perms.appBlocking) {
                    PermissionStep(
                        title = stringResource(R.string.usage_access),
                        text = stringResource(R.string.usage_access_step),
                        done = perms.usageAccess,
                        button = stringResource(R.string.open_usage_access),
                        onClick = { Permissions.openUsageAccess(context) },
                    )
                    PermissionStep(
                        title = stringResource(R.string.display_over_apps),
                        text = stringResource(R.string.overlay_step),
                        done = perms.overlay,
                        button = stringResource(R.string.open_this_setting),
                        onClick = { Permissions.openOverlaySettings(context) },
                    )
                }
                if (!perms.background) {
                    PermissionStep(
                        title = stringResource(R.string.run_in_background),
                        text = stringResource(R.string.background_step),
                        done = false,
                        button = stringResource(R.string.allow_background),
                        onClick = { Permissions.allowBackground(context) },
                    )
                }
                if (!perms.appBlocking) {
                    Row(verticalAlignment = Alignment.Top) {
                        Icon(HgIcons.Info, null, Modifier.padding(top = 1.dp).size(16.dp), tint = c.accent)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            stringResource(R.string.restricted_hint),
                            style = Hg.type.bodySmall,
                            color = c.textSecondary,
                        )
                    }
                    HgButton(
                        stringResource(R.string.open_app_info),
                        onClick = { Permissions.openAppInfo(context) },
                        style = ButtonStyle.Outline,
                        size = ButtonSize.M,
                        icon = HgIcons.ArrowUpRight,
                    )
                }
            }

            SetupCard(number = 2, title = stringResource(R.string.quiet_mode), done = perms.quietMode) {
                Text(
                    stringResource(R.string.quiet_setup_text),
                    style = Hg.type.bodyMedium,
                    color = c.textSecondary,
                )
                if (!perms.quietMode) {
                    Text(
                        stringResource(R.string.quiet_setup_step),
                        style = Hg.type.bodyMedium,
                        color = c.text,
                    )
                    HgButton(
                        stringResource(R.string.allow_dnd_access),
                        onClick = { Permissions.openQuietModeAccess(context) },
                        size = ButtonSize.M,
                        icon = HgIcons.Quiet,
                    )
                }
            }

            SetupCard(number = 3, title = stringResource(R.string.notifications), done = perms.notifications) {
                Text(
                    stringResource(R.string.notifications_setup_text),
                    style = Hg.type.bodyMedium,
                    color = c.textSecondary,
                )
                if (!perms.notifications) {
                    HgButton(stringResource(R.string.allow_notifications), onClick = enableNotifications, size = ButtonSize.M, icon = HgIcons.Bell)
                }
            }
        }
    }
}

/** One switch inside a part, on a raised panel, with its own status. */
@Composable
private fun PermissionStep(title: String, text: String, done: Boolean, button: String, onClick: () -> Unit) {
    val c = Hg.colors
    Column(
        Modifier.fillMaxWidth().background(c.raised, RoundedCornerShape(18.dp)).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = Hg.type.labelLarge, color = c.text, modifier = Modifier.weight(1f))
            if (done) Pill(stringResource(R.string.on), PillTone.Good, icon = HgIcons.Check) else Pill(stringResource(R.string.off), PillTone.Muted)
        }
        if (!done) {
            Text(text, style = Hg.type.bodyMedium, color = c.textSecondary)
            HgButton(button, onClick = onClick, size = ButtonSize.M, icon = HgIcons.ArrowUpRight)
        }
    }
}

@Composable
private fun SetupCard(number: Int, title: String, done: Boolean, content: @Composable ColumnScope.() -> Unit) {
    val c = Hg.colors
    HgCard(border = if (done) c.good.copy(alpha = 0.35f) else c.hairline) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(34.dp).background(if (done) c.good else c.raised, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                if (done) {
                    Icon(HgIcons.Check, null, Modifier.size(18.dp), tint = OnGoalColor)
                } else {
                    Text(formatNumber(number.toLong()), style = Hg.type.labelLarge, color = c.text)
                }
            }
            Spacer(Modifier.width(12.dp))
            Text(title, style = Hg.type.titleSmall, color = c.text, modifier = Modifier.weight(1f).semantics { heading() })
            if (done) Pill(stringResource(R.string.ready), PillTone.Good) else Pill(stringResource(R.string.not_set_up), PillTone.Warn)
        }
        Gap(12.dp)
        Column(verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
    }
}
