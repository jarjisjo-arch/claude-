package app.hourglass.focus

import android.app.AutomaticZenRule
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.os.Build
import android.service.notification.Condition
import android.service.notification.ZenPolicy
import android.util.Log
import app.hourglass.R
import app.hourglass.data.FocusConfig
import app.hourglass.data.People
import app.hourglass.ui.MainActivity

/**
 * Quiet mode uses Hourglass's own Do Not Disturb rule ("Hourglass focus"). Turning it on and
 * off never touches the person's own Do Not Disturb settings or schedules.
 */
object QuietMode {
    private const val TAG = "HourglassQuiet"

    private fun nm(ctx: Context) = ctx.getSystemService(NotificationManager::class.java)

    fun hasAccess(ctx: Context): Boolean = nm(ctx).isNotificationPolicyAccessGranted

    private fun conditionId(ctx: Context): Uri =
        Uri.Builder().scheme(Condition.SCHEME).authority(ctx.packageName).appendPath("focus").build()

    /** Turns quiet mode on with the goal's settings. Returns false if it couldn't. */
    fun activate(ctx: Context, focus: FocusConfig, goalName: String): Boolean {
        if (!hasAccess(ctx)) return false
        return try {
            val id = ensureRule(ctx, policyFor(focus))
            nm(ctx).setAutomaticZenRuleState(
                id,
                Condition(conditionId(ctx), ctx.getString(R.string.focusing_on_x, goalName), Condition.STATE_TRUE),
            )
            true
        } catch (e: Exception) {
            Log.w(TAG, "Could not turn on quiet mode", e)
            false
        }
    }

    fun deactivate(ctx: Context) {
        if (!hasAccess(ctx)) return
        try {
            val manager = nm(ctx)
            val cid = conditionId(ctx)
            manager.automaticZenRules.filterValues { it.conditionId == cid }.keys.forEach { id ->
                manager.setAutomaticZenRuleState(id, Condition(cid, "", Condition.STATE_FALSE))
            }
        } catch (e: Exception) {
            Log.w(TAG, "Could not turn off quiet mode", e)
        }
    }

    private fun ensureRule(ctx: Context, policy: ZenPolicy): String {
        val manager = nm(ctx)
        val cid = conditionId(ctx)
        val existing = manager.automaticZenRules.entries.firstOrNull { it.value.conditionId == cid }
        if (existing != null) {
            val rule = existing.value
            rule.name = ctx.getString(R.string.quiet_rule_name) // in the app's current language
            rule.zenPolicy = policy
            rule.interruptionFilter = NotificationManager.INTERRUPTION_FILTER_PRIORITY
            rule.isEnabled = true
            manager.updateAutomaticZenRule(existing.key, rule)
            return existing.key
        }
        val rule = AutomaticZenRule(
            ctx.getString(R.string.quiet_rule_name),
            null,
            ComponentName(ctx, MainActivity::class.java),
            cid,
            policy,
            NotificationManager.INTERRUPTION_FILTER_PRIORITY,
            true,
        )
        return manager.addAutomaticZenRule(rule)
    }

    private fun people(p: People): Int = when (p) {
        People.EVERYONE -> ZenPolicy.PEOPLE_TYPE_ANYONE
        People.CONTACTS -> ZenPolicy.PEOPLE_TYPE_CONTACTS
        People.FAVORITES -> ZenPolicy.PEOPLE_TYPE_STARRED
        People.NOBODY -> ZenPolicy.PEOPLE_TYPE_NONE
    }

    private fun policyFor(f: FocusConfig): ZenPolicy {
        val builder = ZenPolicy.Builder()
            .allowCalls(people(f.calls))
            .allowMessages(people(f.messages))
            .allowRepeatCallers(f.repeatCallers)
            // Alarms and media (lesson videos, music) keep working.
            .allowAlarms(true)
            .allowMedia(true)
            .allowSystem(false)
            .allowReminders(false)
            .allowEvents(false)
            // Silenced notifications stay in the notification shade for after the session,
            // without popping up, showing icons or waking the screen.
            .showInNotificationList(true)
            .showPeeking(false)
            .showStatusBarIcons(false)
            .showBadges(false)
            .showInAmbientDisplay(false)
            .showFullScreenIntent(false)
            .showLights(false)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            builder.allowConversations(
                when (f.messages) {
                    People.EVERYONE -> ZenPolicy.CONVERSATION_SENDERS_ANYONE
                    People.NOBODY -> ZenPolicy.CONVERSATION_SENDERS_NONE
                    else -> ZenPolicy.CONVERSATION_SENDERS_IMPORTANT
                },
            )
        }
        return builder.build()
    }
}
