package app.hourglass.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.hourglass.focus.PermissionState
import app.hourglass.focus.Permissions
import app.hourglass.session.SessionController
import app.hourglass.ui.theme.StatusColors

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun FocusSetupScreen(nav: Nav) {
    val context = LocalContext.current
    val resumeTick = rememberResumeTick()
    val perms = remember(resumeTick) { PermissionState.read(context) }
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) SessionController.resync(context, reapplyFocus = false)
        else Permissions.openNotificationSettings(context)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Focus mode setup") },
                navigationIcon = { IconButton(onClick = nav.back) { Icon(HgIcons.Back, "Back") } },
            )
        },
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                "Each part is a one-time switch in Android's settings. Come back here after each step. The status " +
                    "updates by itself.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            SetupCard(title = "1. App blocking", done = perms.appBlocking) {
                Text(
                    "Android counts app blocking as an accessibility feature. Hourglass only uses it to see which app " +
                        "is open. It can't read what's on your screen, and the app has no internet access.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                if (!perms.appBlocking) {
                    Step(
                        "1",
                        "Tap Open accessibility settings. Find Hourglass (it may be under \"Downloaded apps\" or " +
                            "\"Installed apps\") and turn it on.",
                    )
                    Step(
                        "2",
                        "If Android says it's a \"restricted setting\", come back and tap Open app info. Tap ⋮ in the top " +
                            "corner, choose Allow restricted settings, then do step 1 again.",
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { Permissions.openAccessibilitySettings(context) }) { Text("Open accessibility settings") }
                        OutlinedButton(onClick = { Permissions.openAppInfo(context) }) { Text("Open app info") }
                    }
                }
            }

            SetupCard(title = "2. Quiet mode", done = perms.quietMode) {
                Text(
                    "Lets Hourglass switch on its own Do Not Disturb mode during sessions, and off again when you stop. " +
                        "Your own Do Not Disturb settings stay as they are.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                if (!perms.quietMode) {
                    Step("1", "Tap Allow Do Not Disturb access, find Hourglass in the list and turn it on.")
                    Button(onClick = { Permissions.openQuietModeAccess(context) }) { Text("Allow Do Not Disturb access") }
                }
            }

            SetupCard(title = "3. Notifications", done = perms.notifications) {
                Text(
                    "Shows the countdown while you're in other apps, tells you when a session's time is up, and sends " +
                        "reminders.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                if (!perms.notifications) {
                    Button(onClick = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            Permissions.openNotificationSettings(context)
                        }
                    }) { Text("Allow notifications") }
                }
            }
        }
    }
}

@Composable
private fun SetupCard(title: String, done: Boolean, content: @Composable () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                if (done) StatusChip("✓ Ready", StatusColors.good) else StatusChip("Not set up", StatusColors.warn)
            }
            content()
        }
    }
}

@Composable
private fun Step(number: String, text: String) {
    Row {
        Text("$number.", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(end = 8.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}
