package app.hourglass.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import app.hourglass.data.AppData
import app.hourglass.logic.firstDayOf
import app.hourglass.logic.groupTasks
import app.hourglass.logic.toDate
import java.time.ZoneId

private const val TAB_GOALS = 0
private const val TAB_TASKS = 1

/** The two tabs at the bottom: Goals (the weekly timer) and Tasks (the to-do list). */
@Composable
fun MainTabs(data: AppData, now: Long, nav: Nav, openTasksRequests: Int = 0, startRequest: StartRequest? = null) {
    var tab by rememberSaveable { mutableIntStateOf(TAB_GOALS) }
    // Each request is handled once: coming back from another screen doesn't switch tabs again.
    var tasksRequestsSeen by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(openTasksRequests) {
        if (openTasksRequests > tasksRequestsSeen) {
            tasksRequestsSeen = openTasksRequests
            tab = TAB_TASKS
        }
    }
    var startRequestsSeen by rememberSaveable { mutableIntStateOf(0) }
    var startGoalId by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(startRequest) {
        if (startRequest != null && startRequest.number > startRequestsSeen) {
            startRequestsSeen = startRequest.number
            tab = TAB_GOALS
            startGoalId = startRequest.goalId
        }
    }
    // Each tab keeps its scroll position and anything open in it while you look at the other.
    val tabs = rememberSaveableStateHolder()
    val today = toDate(now, ZoneId.systemDefault())
    val firstDay = firstDayOf(data.settings)
    val dueNow = remember(data.tasks, today, firstDay) { groupTasks(data.tasks, today, firstDay).dueNowCount }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
                val colors = NavigationBarItemDefaults.colors(
                    selectedTextColor = MaterialTheme.colorScheme.onSurface,
                    selectedIconColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    indicatorColor = MaterialTheme.colorScheme.secondaryContainer,
                )
                NavigationBarItem(
                    selected = tab == TAB_GOALS,
                    onClick = { tab = TAB_GOALS },
                    colors = colors,
                    icon = { Icon(HgIcons.Hourglass, null) },
                    label = { Text("Goals") },
                )
                NavigationBarItem(
                    selected = tab == TAB_TASKS,
                    onClick = { tab = TAB_TASKS },
                    colors = colors,
                    icon = {
                        BadgedBox(badge = { if (dueNow > 0) Badge { Text("$dueNow") } }) {
                            Icon(HgIcons.Checklist, null)
                        }
                    },
                    label = { Text("Tasks") },
                )
            }
        },
    ) { padding ->
        Box(Modifier.padding(padding).consumeWindowInsets(padding)) {
            tabs.SaveableStateProvider(tab) {
                when (tab) {
                    TAB_TASKS -> TasksScreen(data, now, nav)
                    else -> HomeScreen(data, now, nav, requestedStart = startGoalId, onRequestedStartShown = { startGoalId = null })
                }
            }
        }
    }
}
