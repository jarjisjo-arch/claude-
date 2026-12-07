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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.hourglass.focus.PermissionState
import app.hourglass.focus.Permissions
import app.hourglass.ui.theme.Hg
import app.hourglass.ui.theme.OnGoalColor

@Composable
fun FocusSetupScreen(nav: Nav) {
    val context = LocalContext.current
    val c = Hg.colors
    val resumeTick = rememberResumeTick()
    val perms = remember(resumeTick) { PermissionState.read(context) }
    val enableNotifications = rememberNotificationEnabler()
    val parts = listOf(perms.appBlocking, perms.quietMode, perms.notifications)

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
                "Focus mode setup",
                subtitle = "Each part is a one-time switch in Android's settings. Come back here after each step: " +
                    "the status updates by itself.",
            )
            // Three segments, filled as each part is ready.
            Row(
                Modifier.fillMaxWidth().semantics(mergeDescendants = true) {
                    contentDescription = "${parts.count { it }} of 3 parts ready"
                },
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                parts.forEach { ready ->
                    Box(Modifier.weight(1f).height(6.dp).background(if (ready) c.good else c.track, CircleShape))
                }
                Spacer(Modifier.width(6.dp))
                Text("${parts.count { it }}/3 ready", style = Hg.type.labelMedium, color = c.textSecondary)
            }
            Gap(2.dp)

            SetupCard(number = 1, title = "App blocking", done = perms.appBlocking) {
                Text(
                    "Two switches let Hourglass notice when you open a blocked app and show the \"you're focusing\" " +
                        "screen over it. Only during a session that blocks apps, it checks which app is open, looking " +
                        "back 15 minutes at most. It never sees what's on your screen, doesn't keep that list, and has " +
                        "no internet access. Settings → Turn off app blocking switches it all off again.",
                    style = Hg.type.bodyMedium,
                    color = c.textSecondary,
                )
                if (!perms.appBlocking) {
                    PermissionStep(
                        title = "Usage access",
                        text = "Find Hourglass in the list and turn on \"Permit usage access\".",
                        done = perms.usageAccess,
                        button = "Open usage access",
                        onClick = { Permissions.openUsageAccess(context) },
                    )
                    PermissionStep(
                        title = "Display over other apps",
                        text = "Turn on \"Allow display over other apps\" for Hourglass.",
                        done = perms.overlay,
                        button = "Open this setting",
                        onClick = { Permissions.openOverlaySettings(context) },
                    )
                    Row(verticalAlignment = Alignment.Top) {
                        Icon(HgIcons.Info, null, Modifier.padding(top = 1.dp).size(16.dp), tint = c.accent)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "If Android says a setting is restricted (it does this for apps installed from a link): tap " +
                                "Open app info, tap ⋮ in the top corner, choose Allow restricted settings, then try the " +
                                "switch again.",
                            style = Hg.type.bodySmall,
                            color = c.textSecondary,
                        )
                    }
                    HgButton(
                        "Open app info",
                        onClick = { Permissions.openAppInfo(context) },
                        style = ButtonStyle.Outline,
                        size = ButtonSize.M,
                        icon = HgIcons.ArrowUpRight,
                    )
                }
            }

            SetupCard(number = 2, title = "Quiet mode", done = perms.quietMode) {
                Text(
                    "Lets Hourglass switch on its own Do Not Disturb mode during sessions, and off again when you stop. " +
                        "Your own Do Not Disturb settings stay as they are.",
                    style = Hg.type.bodyMedium,
                    color = c.textSecondary,
                )
                if (!perms.quietMode) {
                    Text(
                        "Tap Allow Do Not Disturb access, find Hourglass in the list and turn it on.",
                        style = Hg.type.bodyMedium,
                        color = c.text,
                    )
                    HgButton(
                        "Allow Do Not Disturb access",
                        onClick = { Permissions.openQuietModeAccess(context) },
                        size = ButtonSize.M,
                        icon = HgIcons.Quiet,
                    )
                }
            }

            SetupCard(number = 3, title = "Notifications", done = perms.notifications) {
                Text(
                    "Shows the countdown while you're in other apps, tells you when a session's time is up, and sends " +
                        "reminders.",
                    style = Hg.type.bodyMedium,
                    color = c.textSecondary,
                )
                if (!perms.notifications) {
                    HgButton("Allow notifications", onClick = enableNotifications, size = ButtonSize.M, icon = HgIcons.Bell)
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
            if (done) Pill("On", PillTone.Good, icon = HgIcons.Check) else Pill("Off", PillTone.Muted)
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
                    Text(number.toString(), style = Hg.type.labelLarge, color = c.text)
                }
            }
            Spacer(Modifier.width(12.dp))
            Text(title, style = Hg.type.titleSmall, color = c.text, modifier = Modifier.weight(1f).semantics { heading() })
            if (done) Pill("Ready", PillTone.Good) else Pill("Not set up", PillTone.Warn)
        }
        Gap(12.dp)
        Column(verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
    }
}
