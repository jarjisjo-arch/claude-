package app.hourglass.focus

import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.hourglass.logic.formatClock
import app.hourglass.ui.HgIcons
import app.hourglass.ui.MainActivity
import app.hourglass.ui.rememberNow
import app.hourglass.ui.theme.HourglassTheme

/** Shown instead of an app that's blocked during a focus session. */
class BlockActivity : ComponentActivity() {
    private var blockedPkg by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        blockedPkg = intent.getStringExtra(EXTRA_PKG)
        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() = goHome()
            },
        )
        setContent {
            HourglassTheme {
                val now = rememberNow(fast = true)
                val rules = FocusRules.current(this)
                val pkg = blockedPkg
                val appName = pkg?.let { AppCatalog.label(this, it) } ?: "This app"
                BlockScreen(
                    appName = appName,
                    goalName = rules?.goalName,
                    timeLeftMs = rules?.plannedEndAt?.let { it - now },
                    locked = rules?.locked == true,
                    stillBlocked = pkg != null && rules?.blocks(pkg) == true,
                    onHome = ::goHome,
                    onOpenHourglass = ::openHourglass,
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        blockedPkg = intent.getStringExtra(EXTRA_PKG)
    }

    override fun onResume() {
        super.onResume()
        lastResumedAt = SystemClock.elapsedRealtime()
    }

    private fun goHome() {
        try {
            startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) {
        }
        finish()
    }

    private fun openHourglass() {
        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))
        finish()
    }

    companion object {
        const val EXTRA_PKG = "blocked_package"

        @Volatile
        var lastResumedAt = 0L
    }
}

@androidx.compose.runtime.Composable
internal fun BlockScreen(
    appName: String,
    goalName: String?,
    timeLeftMs: Long?,
    locked: Boolean,
    stillBlocked: Boolean,
    onHome: () -> Unit,
    onOpenHourglass: () -> Unit,
) {
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        Column(
            Modifier.fillMaxSize().systemBarsPadding().padding(32.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                Modifier.size(96.dp).background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(HgIcons.Lock, null, Modifier.size(44.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
            }
            Text(
                if (stillBlocked) "$appName is blocked" else "$appName is open again",
                style = MaterialTheme.typography.headlineSmall,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 24.dp),
            )
            Text(
                when {
                    !stillBlocked -> "Your focus session ended or is paused."
                    goalName == null -> "You're in a focus session."
                    locked && timeLeftMs != null && timeLeftMs > 0 ->
                        "You're focusing on $goalName, and this session is locked. $appName opens again in " +
                            "${formatClock(timeLeftMs, roundUp = true)}."
                    timeLeftMs != null && timeLeftMs > 0 ->
                        "You're focusing on $goalName. ${formatClock(timeLeftMs, roundUp = true)} left in this session."
                    else -> "You're focusing on $goalName. It opens again when you pause or stop the session."
                },
                style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 12.dp),
            )
            Button(onClick = onHome, modifier = Modifier.fillMaxWidth().padding(top = 32.dp)) { Text("Go to home screen") }
            TextButton(onClick = onOpenHourglass, modifier = Modifier.padding(top = 8.dp)) { Text("Open Hourglass") }
        }
    }
}
