package app.hourglass.ui

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.Crossfade
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.hourglass.Graph
import app.hourglass.logic.MINUTE
import app.hourglass.logic.firstDayOf
import app.hourglass.logic.msInWeek
import app.hourglass.logic.targetFor
import app.hourglass.logic.weekOf
import app.hourglass.session.Notifier
import app.hourglass.session.SessionController
import app.hourglass.ui.theme.HourglassTheme
import java.time.ZoneId

class MainActivity : ComponentActivity() {
    /** Goes up by one each time something outside the app (a reminder's Start) asks for the timer. */
    private var openSessionRequests by mutableIntStateOf(0)

    /** Goes up by one each time a task notification is tapped. */
    private var openTasksRequests by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) handleIntent(intent)
        setContent {
            HourglassTheme { HourglassRoot(openSessionRequests, openTasksRequests) }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    /** "Start" on a reminder: start that goal (with the last session length) and show the timer. */
    private fun handleIntent(intent: Intent?) {
        if (intent?.action == ACTION_OPEN_TASKS) {
            openTasksRequests++
            return
        }
        if (intent?.action != ACTION_START_GOAL) return
        val goalId = intent.getStringExtra(EXTRA_GOAL) ?: return
        Notifier.cancelGoalReminder(this, goalId)
        val data = Graph.repo.data
        if (data.active == null && data.goal(goalId) != null) {
            SessionController.start(this, goalId, data.settings.lastPlannedMinutes?.let { it * MINUTE })
        }
        if (Graph.repo.data.active != null) openSessionRequests++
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

    companion object {
        const val ACTION_START_GOAL = "app.hourglass.action.START_GOAL"
        const val ACTION_OPEN_TASKS = "app.hourglass.action.OPEN_TASKS"
        const val EXTRA_GOAL = "goal"
    }
}

/** Screens are plain strings so the back stack can be saved and restored by Android. */
object Routes {
    const val HOME = "home"
    const val SETTINGS = "settings"
    const val FOCUS_SETUP = "focus-setup"
    const val SESSION = "session"
    fun edit(goalId: String?) = "edit/" + (goalId ?: "new")
    fun review(weekOffset: Int) = "review/$weekOffset"
}

class Nav(private val push: (String) -> Unit, val back: () -> Unit) {
    fun editGoal(id: String?) = push(Routes.edit(id))
    fun review(weekOffset: Int = 0) = push(Routes.review(weekOffset))
    fun settings() = push(Routes.SETTINGS)
    fun focusSetup() = push(Routes.FOCUS_SETUP)
    fun session() = push(Routes.SESSION)
}

private val stackSaver = listSaver<SnapshotStateList<String>, String>(
    save = { it.toList() },
    restore = { it.toMutableStateList() },
)

@Composable
fun HourglassRoot(openSessionRequests: Int = 0, openTasksRequests: Int = 0) {
    val context = LocalContext.current
    val data by Graph.repo.state.collectAsStateWithLifecycle()
    val stack = rememberSaveable(saver = stackSaver) { mutableStateListOf(Routes.HOME) }
    // Each screen in the back stack keeps what was typed into it until it's closed.
    val screens = rememberSaveableStateHolder()
    val nav = remember {
        Nav(
            push = { route -> if (stack.last() != route) stack.add(route) },
            back = {
                if (stack.size > 1) screens.removeState(stack.removeAt(stack.lastIndex))
            },
        )
    }
    BackHandler(enabled = stack.size > 1) { nav.back() }
    LaunchedEffect(openSessionRequests) { if (openSessionRequests > 0) nav.session() }
    LaunchedEffect(openTasksRequests) {
        // A task notification was tapped: go back to the tabs (MainTabs then shows Tasks).
        if (openTasksRequests > 0) while (stack.size > 1) nav.back()
    }

    val now = rememberNow(fast = data.active?.isRunning == true)

    Crossfade(targetState = stack.last(), label = "screens") { route ->
        screens.SaveableStateProvider(route) {
            when {
                route == Routes.HOME -> MainTabs(data, now, nav, openTasksRequests)
                route == Routes.SESSION -> SessionScreen(data, now, nav)
                route == Routes.SETTINGS -> SettingsScreen(data, nav)
                route == Routes.FOCUS_SETUP -> FocusSetupScreen(nav)
                route.startsWith("edit/") -> GoalEditorScreen(route.removePrefix("edit/").takeIf { it != "new" }, data, now, nav)
                route.startsWith("review/") -> ReviewScreen(data, now, route.removePrefix("review/").toIntOrNull() ?: 0, nav)
                else -> MainTabs(data, now, nav, openTasksRequests)
            }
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
