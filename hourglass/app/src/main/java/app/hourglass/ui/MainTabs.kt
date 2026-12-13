package app.hourglass.ui

import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.hourglass.R
import app.hourglass.data.AppData
import app.hourglass.logic.firstDayOf
import app.hourglass.logic.formatNumber
import app.hourglass.logic.groupTasks
import app.hourglass.logic.toDate
import app.hourglass.ui.theme.Hg
import java.time.ZoneId

private const val TAB_WEEK = 0
private const val TAB_TASKS = 1
private const val TAB_REVIEW = 2

/** The three tabs in the floating dock: Week (the weekly timer), Tasks (the to-do list) and Review. */
@Composable
fun MainTabs(data: AppData, now: Long, nav: Nav, openTasksRequests: Int = 0, startRequest: StartRequest? = null) {
    var tab by rememberSaveable { mutableIntStateOf(TAB_WEEK) }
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
            tab = TAB_WEEK
            startGoalId = startRequest.goalId
        }
    }
    // Each tab keeps its scroll position and anything open in it while you look at another.
    val tabs = rememberSaveableStateHolder()
    val today = toDate(now, ZoneId.systemDefault())
    val firstDay = firstDayOf(data.settings)
    val dueNow = remember(data.tasks, today, firstDay) { groupTasks(data.tasks, today, firstDay).dueNowCount }
    val canvas = Hg.colors.canvas

    Box(Modifier.fillMaxSize().background(canvas)) {
        CompositionLocalProvider(LocalBottomInset provides 96.dp) {
            Crossfade(targetState = tab, animationSpec = tween(220), label = "tabs") { shown ->
                tabs.SaveableStateProvider(shown) {
                    when (shown) {
                        TAB_TASKS -> TasksScreen(data, now, nav)
                        TAB_REVIEW -> ReviewScreen(data, now, 0, nav, asTab = true)
                        else -> HomeScreen(
                            data,
                            now,
                            nav,
                            requestedStart = startGoalId,
                            onRequestedStartShown = { startGoalId = null },
                            onOpenReview = { tab = TAB_REVIEW },
                        )
                    }
                }
            }
        }
        // The list fades out under the dock.
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Transparent, canvas.copy(alpha = 0.94f), canvas)))
                .navigationBarsPadding()
                .height(96.dp),
        )
        NavDock(
            selected = tab,
            onSelect = { tab = it },
            tasksBadge = dueNow,
            modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 14.dp),
        )
    }
}

/** Floating at the bottom: the three tabs, the open one in a sand-gold pill. */
@Composable
private fun NavDock(selected: Int, onSelect: (Int) -> Unit, tasksBadge: Int, modifier: Modifier = Modifier) {
    val c = Hg.colors
    Row(
        modifier
            .padding(horizontal = 20.dp)
            .fillMaxWidth()
            .shadow(24.dp, CircleShape, ambientColor = Color.Black, spotColor = Color.Black.copy(alpha = 0.7f))
            .clip(CircleShape)
            .background(c.surface)
            .border(1.dp, c.hairline, CircleShape)
            .padding(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DockItem(stringResource(R.string.tab_week), HgIcons.Hourglass, selected == TAB_WEEK, Modifier.weight(1f)) { onSelect(TAB_WEEK) }
        DockItem(stringResource(R.string.tasks), HgIcons.Checklist, selected == TAB_TASKS, Modifier.weight(1f), badge = tasksBadge) { onSelect(TAB_TASKS) }
        DockItem(stringResource(R.string.tab_review), HgIcons.Chart, selected == TAB_REVIEW, Modifier.weight(1f)) { onSelect(TAB_REVIEW) }
    }
}

@Composable
private fun DockItem(label: String, icon: ImageVector, selected: Boolean, modifier: Modifier, badge: Int = 0, onClick: () -> Unit) {
    val c = Hg.colors
    val background by animateColorAsState(if (selected) c.primary else Color.Transparent, label = "dock")
    val content by animateColorAsState(if (selected) c.onPrimary else c.textSecondary, label = "dock text")
    Box(
        modifier
            .height(60.dp)
            .clip(CircleShape)
            .selectable(selected, role = Role.Tab, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .clip(CircleShape)
                .background(background)
                .padding(horizontal = 20.dp, vertical = 7.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box {
                Icon(icon, null, Modifier.size(22.dp), tint = content)
                if (badge > 0) {
                    val badgeText = pluralStringResource(R.plurals.n_due_today, badge, badge)
                    Box(
                        Modifier
                            .align(Alignment.TopEnd)
                            .offset(x = 10.dp, y = (-7).dp)
                            .clearAndSetSemantics { contentDescription = badgeText }
                            .heightIn(min = 17.dp)
                            .widthIn(min = 17.dp)
                            // On the filled pill, the badge flips to the pill's text color so it stays readable.
                            .background(if (selected) c.onPrimary else c.primary, CircleShape)
                            .border(2.dp, if (selected) c.primary else c.surface, CircleShape)
                            .padding(horizontal = 4.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            formatNumber(badge.toLong()),
                            color = if (selected) c.primary else c.onPrimary,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold,
                            style = Hg.type.bodySmall,
                        )
                    }
                }
            }
            Gap(2.dp)
            Text(label, style = Hg.type.labelMedium.copy(fontSize = 12.sp, lineHeight = 15.sp), color = content, maxLines = 1)
        }
    }
}
