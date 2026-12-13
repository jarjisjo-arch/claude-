package app.hourglass.focus

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.SystemBarStyle
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.hourglass.R
import app.hourglass.logic.MINUTE
import app.hourglass.logic.formatClock
import app.hourglass.logic.formatDuration
import app.hourglass.ui.AppLanguage
import app.hourglass.ui.ButtonSize
import app.hourglass.ui.ButtonStyle
import app.hourglass.ui.FixedDigits
import app.hourglass.ui.Gap
import app.hourglass.ui.HgButton
import app.hourglass.ui.HgIcons
import app.hourglass.ui.MainActivity
import app.hourglass.ui.Pill
import app.hourglass.ui.PillTone
import app.hourglass.ui.RingState
import app.hourglass.ui.TimeRing
import app.hourglass.ui.rememberNow
import app.hourglass.ui.sandGrain
import app.hourglass.ui.timeOfDay
import app.hourglass.ui.theme.GoalPalette
import app.hourglass.ui.theme.Hg
import app.hourglass.ui.theme.HourglassTheme

/** Shown instead of an app that's blocked during a focus session. */
class BlockActivity : ComponentActivity() {
    private var blockedPkg by mutableStateOf<String?>(null)

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(newBase)
        AppLanguage.applyTo(this, newBase)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // The app is always dark, so the bars' icons are always light.
        enableEdgeToEdge(SystemBarStyle.dark(android.graphics.Color.TRANSPARENT), SystemBarStyle.dark(android.graphics.Color.TRANSPARENT))
        blockedPkg = intent.getStringExtra(EXTRA_PKG)
        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() = goHome()
            },
        )
        setContent {
            HourglassTheme { LiveBlockScreen(blockedPkg, onHome = ::goHome, onOpenHourglass = ::openHourglass) }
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

/**
 * [BlockScreen] for [pkg], kept up to date with the running session. [BlockActivity] shows it, and
 * so does FocusService's overlay when Android doesn't let the activity open.
 */
@Composable
internal fun LiveBlockScreen(pkg: String?, onHome: () -> Unit, onOpenHourglass: () -> Unit) {
    val context = LocalContext.current
    val now = rememberNow(fast = true)
    val rules = FocusRules.current(context)
    val fallbackName = stringResource(R.string.this_app)
    val appName = remember(pkg, fallbackName) { pkg?.let { AppCatalog.label(context, it) } ?: fallbackName }
    BlockScreen(
        appName = appName,
        goalName = rules?.goalName,
        timeLeftMs = rules?.plannedEndAt?.let { it - now },
        locked = rules?.locked == true,
        stillBlocked = pkg != null && rules?.blocks(pkg) == true,
        onHome = onHome,
        onOpenHourglass = onOpenHourglass,
        goalColorIndex = rules?.colorIndex,
        plannedMs = rules?.plannedMs,
        endsAt = rules?.plannedEndAt,
    )
}

/**
 * The "you're focusing" screen: the session's hourglass with its sand running, how long until
 * the app opens again, a way back to the session, and a way out to the home screen.
 */
@Composable
internal fun BlockScreen(
    appName: String,
    goalName: String?,
    timeLeftMs: Long?,
    locked: Boolean,
    stillBlocked: Boolean,
    onHome: () -> Unit,
    onOpenHourglass: () -> Unit,
    goalColorIndex: Int? = null,
    plannedMs: Long? = null,
    endsAt: Long? = null,
) {
    val c = Hg.colors
    val color = goalColorIndex?.let { GoalPalette.color(it) } ?: c.accent
    val timeLeft = timeLeftMs?.takeIf { stillBlocked && goalName != null && it > 0 }
    val left = if (timeLeft != null && plannedMs != null && plannedMs > 0) (timeLeft.toFloat() / plannedMs).coerceIn(0f, 1f) else 0.6f
    Box(
        Modifier
            .fillMaxSize()
            .background(c.canvas)
            .background(Brush.verticalGradient(0f to color.copy(alpha = 0.08f), 0.6f to Color.Transparent))
            .sandGrain(c.accent, spacing = 18.dp),
    ) {
        Column(
            Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 28.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            when {
                !stillBlocked -> Pill(stringResource(R.string.session_paused_or_over), PillTone.Muted)
                locked -> Pill(stringResource(R.string.locked_session), PillTone.Sand, icon = HgIcons.Lock)
                goalName != null -> Pill(stringResource(R.string.focusing_on_x, goalName), PillTone.Sand, dot = true)
                else -> Pill(stringResource(R.string.focusing), PillTone.Sand, dot = true)
            }
            Gap(28.dp)
            // The session's ring: the arc is the time left, which the big number counts down.
            TimeRing(
                left = left,
                color = color,
                modifier = Modifier.size(228.dp),
                state = when {
                    !stillBlocked -> RingState.PAUSED
                    locked -> RingState.LOCKED
                    else -> RingState.RUNNING
                },
                stroke = 10.dp,
            ) {
                if (timeLeft != null) {
                    Column(Modifier.widthIn(max = 170.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        if (locked) {
                            Icon(HgIcons.Lock, null, Modifier.size(20.dp), tint = c.accent)
                            Gap(6.dp)
                        }
                        FixedDigits(formatClock(timeLeft, roundUp = true), style = Hg.type.hero.copy(fontSize = 38.sp, lineHeight = 44.sp), color = c.text)
                        Gap(2.dp)
                        Text(
                            if (locked) stringResource(R.string.until_x_opens, appName) else stringResource(R.string.left_in_session),
                            style = Hg.type.bodySmall,
                            color = c.textSecondary,
                            textAlign = TextAlign.Center,
                        )
                    }
                } else {
                    Icon(HgIcons.Ban, null, Modifier.size(44.dp), tint = if (stillBlocked) color else c.textTertiary)
                }
            }
            Gap(28.dp)
            Text(
                if (stillBlocked) stringResource(R.string.x_can_wait, appName) else stringResource(R.string.x_is_open_again, appName),
                style = Hg.type.titleMedium,
                color = c.text,
                textAlign = TextAlign.Center,
            )
            Gap(10.dp)
            Text(
                when {
                    !stillBlocked -> stringResource(R.string.block_ended)
                    goalName == null -> stringResource(R.string.block_in_session)
                    locked && timeLeft != null -> stringResource(R.string.block_locked, goalName, appName)
                    timeLeft != null && plannedMs != null && plannedMs - timeLeft >= MINUTE ->
                        stringResource(R.string.block_minutes_into, formatDuration(plannedMs - timeLeft), goalName)
                    timeLeft != null -> stringResource(R.string.block_back_to_it, goalName)
                    else -> stringResource(R.string.block_until_pause, goalName)
                },
                style = Hg.type.bodyLarge,
                textAlign = TextAlign.Center,
                color = c.textSecondary,
                modifier = Modifier.widthIn(max = 360.dp),
            )
            Gap(36.dp)
            HgButton(
                if (stillBlocked && goalName != null) stringResource(R.string.back_to_x, goalName) else stringResource(R.string.open_hourglass),
                onClick = onOpenHourglass,
                modifier = Modifier.fillMaxWidth().widthIn(max = 420.dp),
            )
            Gap(8.dp)
            HgButton(stringResource(R.string.go_home_screen), onClick = onHome, style = ButtonStyle.Ghost, size = ButtonSize.M, icon = HgIcons.Phone)
            if (stillBlocked && timeLeft != null && endsAt != null) {
                Gap(14.dp)
                Text(stringResource(R.string.blocked_until_x, timeOfDay(endsAt)), style = Hg.type.bodySmall, color = c.textTertiary, textAlign = TextAlign.Center)
            }
        }
    }
}
