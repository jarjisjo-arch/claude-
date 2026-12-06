package app.hourglass.session

import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import app.hourglass.data.ClockCheck

/** Reads the phone's clocks, so a running session can tell when its clock is changed (see ActiveSession.checkedAgainst). */
object SessionClock {
    fun read(ctx: Context): ClockCheck = ClockCheck(
        boot = bootCount(ctx),
        uptimeMs = SystemClock.elapsedRealtime(),
        wallMs = System.currentTimeMillis(),
    )

    private fun bootCount(ctx: Context): Int = try {
        Settings.Global.getInt(ctx.contentResolver, Settings.Global.BOOT_COUNT)
    } catch (_: Exception) {
        -1
    }
}
