package app.hourglass.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.Crossfade
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.hourglass.Graph
import app.hourglass.logic.firstDayOf
import app.hourglass.logic.msInWeek
import app.hourglass.logic.targetFor
import app.hourglass.logic.weekOf
import app.hourglass.session.SessionController
import app.hourglass.ui.theme.HourglassTheme
import java.time.ZoneId

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            HourglassTheme { HourglassRoot() }
        }
    }

    override fun onResume() {
        super.onResume()
        // Keep the notification and alarms in step with the saved state.
        SessionController.resync(this, reapplyFocus = false)
    }

    override fun onStop() {
        super.onStop()
        // If a save failed earlier, try again before Android might stop the app.
        Graph.repo.retrySave()
    }
}

sealed interface Screen {
    data object Home : Screen
    data class EditGoal(val goalId: String?) : Screen
    data class Review(val weekOffset: Int) : Screen
    data object Settings : Screen
    data object FocusSetup : Screen
}

class Nav(private val push: (Screen) -> Unit, val back: () -> Unit) {
    fun editGoal(id: String?) = push(Screen.EditGoal(id))
    fun review(weekOffset: Int = 0) = push(Screen.Review(weekOffset))
    fun settings() = push(Screen.Settings)
    fun focusSetup() = push(Screen.FocusSetup)
}

@Composable
fun HourglassRoot() {
    val context = LocalContext.current
    val data by Graph.repo.state.collectAsStateWithLifecycle()
    var stack by remember { mutableStateOf(listOf<Screen>(Screen.Home)) }
    val nav = remember {
        Nav(push = { stack = stack + it }, back = { if (stack.size > 1) stack = stack.dropLast(1) })
    }
    BackHandler(enabled = stack.size > 1) { nav.back() }

    val now = rememberNow(fast = data.active?.isRunning == true)

    Crossfade(targetState = stack.last(), label = "screens") { screen ->
        when (screen) {
            Screen.Home -> HomeScreen(data, now, nav)
            is Screen.EditGoal -> GoalEditorScreen(screen.goalId, data, now, nav)
            is Screen.Review -> ReviewScreen(data, now, screen.weekOffset, nav)
            Screen.Settings -> SettingsScreen(data, nav)
            Screen.FocusSetup -> FocusSetupScreen(nav)
        }
    }

    // "What did you do?" after a session ends, wherever it was stopped from.
    val pendingId = data.pendingNoteSessionId
    if (pendingId != null) {
        val session = data.session(pendingId)
        if (session == null) {
            LaunchedEffect(pendingId) { SessionController.dismissNotePrompt(context) }
        } else {
            val goal = data.goal(session.goalId)
            val week = weekOf(now, firstDayOf(data.settings), ZoneId.systemDefault())
            NoteDialog(
                session = session,
                goal = goal,
                weekDoneMs = goal?.let { data.msInWeek(it.id, week, now) },
                weekTargetMs = goal?.targetFor(week)?.targetMs,
                justFinished = true,
                onSave = { did, next -> SessionController.saveNote(context, session.id, did, next) },
                onDismiss = { SessionController.dismissNotePrompt(context) },
                onDelete = { SessionController.deleteSession(context, session.id) },
            )
        }
    }
}
