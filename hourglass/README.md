# Hourglass

An Android app for weekly learning goals. Decide how many hours a week you want to give
something, press **Start** when you begin, and Hourglass counts down what's left for the week.

**Download:** [Hourglass.apk](https://github.com/jarjisjo-arch/claude-/releases/download/hourglass-latest/Hourglass.apk)
(always the newest build; installing it over an older version keeps your data).

## What it does

- **Weekly goals** with an icon, a color and an exact weekly time (hours + minutes), plus an
  optional minimum. Changing a target only affects the current week onward. Goals save as you
  edit them, so leaving a screen never loses what you typed.
- **Sessions**: press Start, pick an exact number of minutes (or no limit), and a full-screen
  timer counts down the time you still have this week; the notification shows the same
  countdown while you're in other apps. Pause, resume, stop.
- **Reminders** per goal: pick the days and the time, and get a "Time for …" notification with
  **Start** (opens the timer) and **Later** (asks again in 30 minutes). Skipped when that goal
  is already running or this week's time is done.
- **Pace**: "On track · 45m a day" or "Behind · 1h 20m a day to catch up". Goals created
  mid-week are measured from the day they were created.
- **Notes**: after each session, "What did you do? What's next?". The next step shows on the
  goal's card and when you start it again.
- **Add time by hand** for work done without the timer (exact hours and minutes).
- **Weekly review**: goals reached or missed, hours per day, a 16-week heatmap, your best
  time of day, all-time totals, and every session with its notes.
- **Streaks** and **weekly nudges**: a nudge when a goal falls behind, and last week's results
  when a new week starts.

### Tasks tab

A to-do list next to the goals (bottom bar: Goals / Tasks). Each task can have a date (Today,
Tomorrow, any date or none), a reminder time (notification with **Done** and **Later**), and a
goal; a task linked to a goal has a ▶ button that starts that goal's timer. Tasks are grouped
into Overdue, Today, Upcoming, Someday and Done, and the tab's badge counts what's due today.
Closing the add/edit sheet keeps what you typed.

### Focus mode (per goal, optional)

- **Apps**: block chosen apps, or allow only chosen apps, while a session runs. Phone,
  Settings, the keyboard and the home screen always work. Pausing or stopping the session
  unblocks everything immediately; there is no strict mode. Needs two one-time switches:
  *Usage access* and *Display over other apps* (on Android 15+, first App info → ⋮ →
  *Allow restricted settings*).
- **Quiet mode**: Hourglass's own Do Not Disturb rule. Choose who can call and message you
  (everyone / contacts / favorites / nobody) and whether repeat callers ring. Alarms and media
  keep working; other notifications wait silently in the notification shade. Your own Do Not
  Disturb settings are never changed.

## Privacy

- No `INTERNET` permission: nothing can leave the phone through the app.
- No accessibility service. Google Play Protect's enhanced fraud protection blocks installing
  apps from a link when they declare one, so app blocking instead uses a foreground service that,
  only while a blocking session runs, reads the last few seconds of app-switch events (Usage
  access) and shows the block screen (Display over other apps). It can't read screen content.
- Data is one JSON file in the app's private storage. Saves go to a temporary file that is flushed
  to storage and then swapped in with one atomic rename, so a failed or interrupted save never
  damages the saved data. A failed save is shown in the app (and as a notification if it happened
  in the background), kept in memory and retried until it works; unreadable data is kept aside
  and reported instead of being overwritten.
- Backup: Settings → *Include in phone backup* (on by default). Backup rules
  (`res/xml/data_extraction_rules.xml`, `backup_rules.xml`) include only the data file. Turning
  it off moves the file to the app's no-backup folder, which Android never copies anywhere.
- Not encrypted by the app on purpose: Android already encrypts app storage, and an app-held key
  can't be restored on a new phone, so it would make backups unreadable.

## Building

Requires JDK 17+ and the Android SDK (platform 36).

```sh
./gradlew testDebugUnitTest assembleRelease
# Render the main screens to app/build/screenshots (uses Robolectric, no phone needed):
./gradlew testDebugUnitTest -Pscreenshots=true --tests 'app.hourglass.ScreenshotTest'
```

GitHub Actions (`.github/workflows/hourglass-apk.yml`) builds every push, signs the APK with the
repository's `KEYSTORE_*` secrets and publishes it to the `hourglass-latest` release. The actions
it uses are pinned to exact commit SHAs, and the Gradle distribution and wrapper JAR are checked
against Gradle's published SHA-256 checksums.
