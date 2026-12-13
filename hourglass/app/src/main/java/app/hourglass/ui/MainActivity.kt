package app.hourglass.ui

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.SystemBarStyle
import androidx.annotation.VisibleForTesting
import androidx.compose.animation.Crossfade
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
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
import app.hourglass.logic.firstDayOf
import app.hourglass.logic.msInWeek
import app.hourglass.logic.targetFor
import app.hourglass.logic.weekOf
import app.hourglass.session.SessionController
import app.hourglass.ui.theme.HourglassTheme
import java.time.ZoneId

class MainActivity : ComponentActivity() {
    /** Goes up by one each time a reminder's Start (via [ReminderStartActivity]) asks for the timer. */
    private var openSessionRequests by mutableIntStateOf(0)

    /** Goes up by one each time a task notification is tapped. */
    private var openTasksRequests by mutableIntStateOf(0)

    /** Set when a reminder's Start asks for a goal's start screen (for a session that starts locked). */
    private var startRequest by mutableStateOf<StartRequest?>(null)

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(newBase)
        AppLanguage.applyTo(this, newBase)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // The app is always dark, so the bars' icons are always light.
        enableEdgeToEdge(SystemBarStyle.dark(android.graphics.Color.TRANSPARENT), SystemBarStyle.dark(android.graphics.Color.TRANSPARENT))
        if (savedInstanceState == null) handleIntent(intent)
        setContent {
            HourglassTheme { HourglassRoot(openSessionRequests, openTasksRequests, startRequest) }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    /**
     * This screen can be opened by any app (it's the launcher screen), so intents only choose what
     * to show; nothing here starts or changes anything. Starting a session from a reminder goes
     * through [ReminderStartActivity], which other apps can't open.
     */
    private fun handleIntent(intent: Intent?) {
        when (intent?.action) {
            ACTION_OPEN_TASKS -> openTasksRequests++
            ACTION_OPEN_SESSION -> if (Graph.repo.data.active != null) openSessionRequests++
            // Only shows the goal's start screen; starting is still up to the person holding the phone.
            ACTION_OPEN_START -> {
                val data = Graph.repo.data
                val goal = data.goal(intent.getStringExtra(EXTRA_GOAL))
                if (goal != null && data.active == null) startRequest = StartRequest(goal.id, (startRequest?.number ?: 0) + 1)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        inFront = true
        // Keep the notification and alarms in step with the saved state.
        SessionController.resync(this, reapplyFocus = false)
    }

    override fun onPause() {
        super.onPause()
        inFront = false
    }

    override fun onStop() {
        super.onStop()
        // If a save failed earlier, try again before Android might stop the app.
        Graph.repo.retrySave()
    }

    companion object {
        const val ACTION_OPEN_SESSION = "app.hourglass.action.OPEN_SESSION"
        const val ACTION_OPEN_TASKS = "app.hourglass.action.OPEN_TASKS"
        const val ACTION_OPEN_START = "app.hourglass.action.OPEN_START"
        const val EXTRA_GOAL = "goal"

        /** Hourglass's own screens are in front: what they show needn't be a notification too. */
        @Volatile
        var inFront = false
            @VisibleForTesting internal set
    }
}

/** "Show the start screen of this goal"; [number] goes up with each request, so each is handled once. */
data class StartRequest(val goalId: String, val number: Int)

/** Screens are plain strings so the back stack can be saved and restored by Android. */
object Routes {
    const val HOME = "home"
    const val SETTINGS = "settings"
    const val FOCUS_SETUP = "focus-setup"
    const val SESSION = "session"
    const val PLAN = "plan"
    fun edit(goalId: String?) = "edit/" + (goalId ?: "new")
    fun review(weekOffset: Int) = "review/$weekOffset"
}

class Nav(private val push: (String) -> Unit, val back: () -> Unit) {
    fun editGoal(id: String?) = push(Routes.edit(id))
    fun review(weekOffset: Int = 0) = push(Routes.review(weekOffset))
    fun settings() = push(Routes.SETTINGS)
    fun focusSetup() = push(Routes.FOCUS_SETUP)
    fun session() = push(Routes.SESSION)
    fun plan() = push(Routes.PLAN)
}

private val stackSaver = listSaver<SnapshotStateList<String>, String>(
    save = { it.toList() },
    restore = { it.toMutableStateList() },
)

@Composable
fun HourglassRoot(openSessionRequests: Int = 0, openTasksRequests: Int = 0, startRequest: StartRequest? = null) {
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
    LaunchedEffect(startRequest) {
        // A goal's start screen was asked for: go back to the tabs (MainTabs then opens it on Goals).
        if (startRequest != null) while (stack.size > 1) nav.back()
    }

    val now = rememberNow(fast = data.active?.isRunning == true)

    Crossfade(targetState = stack.last(), label = "screens") { route ->
        screens.SaveableStateProvider(route) {
            when {
                route == Routes.HOME -> MainTabs(data, now, nav, openTasksRequests, startRequest)
                route == Routes.SESSION -> SessionScreen(data, now, nav)
                route == Routes.SETTINGS -> SettingsScreen(data, now, nav)
                route == Routes.FOCUS_SETUP -> FocusSetupScreen(nav)
                route == Routes.PLAN -> PlanScreen(data, now, nav)
                route.startsWith("edit/") -> GoalEditorScreen(route.removePrefix("edit/").takeIf { it != "new" }, data, now, nav)
                route.startsWith("review/") -> ReviewScreen(data, now, route.removePrefix("review/").toIntOrNull() ?: 0, nav)
                else -> MainTabs(data, now, nav, openTasksRequests, startRequest)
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
