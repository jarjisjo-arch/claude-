package app.hourglass

import android.app.AppOpsManager
import android.app.Application
import android.content.Intent
import android.os.PowerManager
import android.os.Process
import android.provider.Settings
import app.hourglass.data.ActiveSession
import app.hourglass.data.AppMode
import app.hourglass.data.FocusConfig
import app.hourglass.data.Goal
import app.hourglass.data.Segment
import app.hourglass.data.SessionLock
import app.hourglass.data.TargetChange
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowSettings
import java.time.LocalDate

/** Shared set-up for tests that run the app's Android parts (Robolectric). */
object TestData {
    const val INSTAGRAM = "com.instagram.android"

    val app: Application get() = RuntimeEnvironment.getApplication()

    fun goal(id: String = "spanish", appMode: AppMode = AppMode.OFF) = Goal(
        id = id,
        name = id.replaceFirstChar { it.uppercase() },
        colorIndex = 0,
        targets = listOf(TargetChange(LocalDate.now().minusDays(30).toEpochDay(), 10 * 60)),
        createdAt = System.currentTimeMillis() - 30 * 86_400_000L,
        focus = FocusConfig(appMode = appMode, blockedApps = listOf(INSTAGRAM), allowedApps = listOf(INSTAGRAM)),
    )

    /**
     * A goal that blocks Instagram, with a session for it that started [minutesAgo] minutes ago;
     * a [locked] one (with [plannedMinutes]) can't be paused or stopped until its time is up.
     */
    fun blockingSession(running: Boolean = true, minutesAgo: Long = 5, plannedMinutes: Long? = null, locked: Boolean = false) {
        val now = System.currentTimeMillis()
        val start = now - minutesAgo * 60_000
        val goal = goal(appMode = AppMode.BLOCK)
        Graph.repo.update {
            it.copy(
                goals = listOf(goal),
                active = ActiveSession(
                    id = "session",
                    goalId = "spanish",
                    startedAt = start,
                    runningSince = if (running) start else null,
                    segments = if (running) emptyList() else listOf(Segment(start, now)),
                    plannedMs = plannedMinutes?.let { m -> m * 60_000 },
                    lock = if (locked) SessionLock(goal.focus) else null,
                ),
            )
        }
    }

    /** How many times the phone has started (Android counts them; Robolectric starts without a count). */
    fun setBootCount(count: Int) {
        Settings.Global.putInt(app.contentResolver, Settings.Global.BOOT_COUNT, count)
    }

    /** The two switches app blocking needs: Usage access and Display over other apps. */
    fun grantAppBlocking(usageAccess: Boolean = true, overlay: Boolean = true, background: Boolean = true) {
        val mode = if (usageAccess) AppOpsManager.MODE_ALLOWED else AppOpsManager.MODE_IGNORED
        shadowOf(app.getSystemService(AppOpsManager::class.java))
            .setMode(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), app.packageName, mode)
        ShadowSettings.setCanDrawOverlays(overlay)
        shadowOf(app.getSystemService(PowerManager::class.java)).setIgnoringBatteryOptimizations(app.packageName, background)
    }

    /** Every screen opened since the last call (Robolectric records them instead of opening them). */
    fun startedActivities(): List<Intent> = generateSequence { shadowOf(app).nextStartedActivity }.toList()

    fun startedServices(): List<Intent> = generateSequence { shadowOf(app).nextStartedService }.toList()

    fun stoppedServices(): List<Intent> = generateSequence { shadowOf(app).nextStoppedService }.toList()
}
