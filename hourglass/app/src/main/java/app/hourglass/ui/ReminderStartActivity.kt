package app.hourglass.ui

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import app.hourglass.Graph
import app.hourglass.logic.MINUTE
import app.hourglass.session.Notifier
import app.hourglass.session.SessionController

/**
 * "Start" on a goal reminder: starts that goal with the last session length, opens the timer and
 * closes itself without showing anything. Other apps can't open it (exported="false" in the
 * manifest), so only Hourglass's own notification can start a session from outside the app.
 */
class ReminderStartActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val goalId = intent?.getStringExtra(EXTRA_GOAL)
        if (savedInstanceState == null && goalId != null) {
            Notifier.cancelGoalReminder(this, goalId)
            val data = Graph.repo.data
            if (data.active == null && data.goal(goalId) != null) {
                SessionController.start(this, goalId, data.settings.lastPlannedMinutes?.let { it * MINUTE })
            }
        }
        val open = Intent(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        if (Graph.repo.data.active != null) open.action = MainActivity.ACTION_OPEN_SESSION
        startActivity(open)
        finish()
    }

    companion object {
        const val EXTRA_GOAL = "goal"
    }
}
