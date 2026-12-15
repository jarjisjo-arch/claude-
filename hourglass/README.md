# Hourglass

An Android app for weekly learning goals. Decide how many hours a week you want to give
something, press **Start** when you begin, and Hourglass counts down what's left for the week.

**Download:** [Hourglass.apk](https://github.com/jarjisjo-arch/claude-/releases/download/hourglass-latest/Hourglass.apk)
(always the newest build; installing it over an older version keeps your data).

## The look

Hourglass's design is called **Dune Night**, made in Google Stitch:

- **A ring of time.** The timer and the "you're focusing" screen show a glowing ring around the
  big countdown: the arc is the time that's left (of the goal's week on the timer, of the session
  on the "you're focusing" screen). A locked session's ring turns sand-gold, with a lock. The
  running session's card on the Week screen has a small ring with the goal's emoji, and each goal
  card has a bar that fills as the week's hours get done.
- **A quiet desert night.** Deep midnight surfaces with glowing sand-gold; the app stays dark
  whatever the phone's setting. Each goal has its own color, used on its cards, bars, check circles
  and timer.
- **Type.** Sora for titles and every big number (its digits all take the same width, so clocks
  don't jiggle), Manrope for everything else. Arabic letters use IBM Plex Sans Arabic: each Latin
  font falls back to it, so Latin and Arabic text both get a face made for them, in either
  language. All three are under the SIL Open Font License 1.1; the license texts ship in
  `app/src/main/assets/licenses/`.
- **Three tabs** in a floating dock: **Week** (your goals), **Tasks** and **Review**. Settings
  are behind the sliders button on the Week screen.
- **The icon** is the same ring, three quarters left, with a one-color version for themed icons;
  the status bar shows it too while a session runs.

## Languages

English and Arabic. Hourglass follows the phone's language, or the one picked in **Settings →
Language** (Phone's language / English / العربية). On Android 13 and newer the choice is also in
the phone's settings, under the app's language. In Arabic the whole app reads right to left
(the week bars, the hours-per-day chart and the 16-week heatmap run from the right), numbers use
Arabic digits, and plurals use all six Arabic forms. Clocks such as `١:٢٣:٤٥` still read left to
right. Notifications, the block screen and quiet mode's Do Not Disturb rule follow the same
language.

All text lives in `res/values/strings.xml` and `res/values-ar/strings.xml`; a missing
translation fails the lint check.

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
- **Weekly review** (its own tab): focus time, goals reached or missed, hours per day, a
  16-week heatmap, your best time of day, all-time totals, and every session with its notes.
- **Streaks** and **weekly nudges**: a nudge when a goal falls behind, and last week's results
  when a new week starts.

### Your hours (week planner)

Enter how much free time you have for your goals, either per day (Monday 2h, Saturday 4h…) or as
one weekly total, with − / + in half-hour steps or typed exactly. **Your hours** (from the
"Today's plan" card on the Week tab, or Settings → Your hours) then shows:

- **How your week is shared**: what your goals' weekly times add up to against your free time, as
  a bar in each goal's color, with "3h still free" or "4h more than your free time". Change any
  goal's weekly time right there, or **Fit goals to 26h**: either keep their balance or share
  evenly, in quarter hours, previewed before you apply it. New times apply from this week on.
- **Day by day**: past days show what you did; today and later days show a plan. What's left of
  each goal is spread over the remaining days by how much free time each has (5-minute steps).
  Today's plan stays put while you work, and whatever today doesn't cover moves to later days.
  Days that ask for more than their free time show in orange.

The **Today's plan** card on the Week tab lists each goal's share of today ("25m of 2h 20m"),
including a running session.

### Tasks tab

A to-do list next to the goals (the dock at the bottom: Week / Tasks / Review). Each task can have a date (Today,
Tomorrow, **This week** = any day of the current week, any date, or none), a reminder time on a
dated task (notification with **Done** and **Later**), and a goal; a task linked to a goal has a ▶
button that starts that goal's timer. Tasks are grouped into Overdue, Today, This week, Later,
Someday and Done, and the tab's badge counts what's due today. An any-day task joins Today on the
week's last day. Weeks start on the day chosen in Settings.

**Repeat**: every day, picked days of the week, every week (on the task's weekday, or any day for a
This week task) or every month (on the same day; the 31st falls back to a shorter month's last
day). Ticking off a repeating task puts a done copy in Done and moves the task to its next date;
if it was late, the missed days are skipped. Its reminder moves with it. Unticking the done copy
brings that day back as a one-off. The 30 most recent done copies of each task are kept.

Closing the add/edit sheet keeps what you typed.

### Focus mode (per goal, optional)

- **Apps**: block chosen apps, or allow only chosen apps, while a session runs. Phone,
  Settings, the keyboard and the home screen always work. Pausing or stopping the session
  unblocks everything immediately, unless the session is locked (below). Needs two one-time
  switches: *Usage access* and *Display over other apps* (on Android 15+, first App info → ⋮ →
  *Allow restricted settings*). A third step asks, in Android's own dialog, for Hourglass to keep
  running in the background, so the phone's battery saving (Samsung's especially) doesn't stop
  blocking mid-session. Settings → *Turn off app blocking* turns it off in every goal at once and
  opens both phone pages so Hourglass's access can be switched off again.
- **Blocking stays on**: it checks again the moment the screen turns on or the phone is unlocked.
  If the phone stops Hourglass in the background anyway (or it's swiped away from the recent
  apps), an alarm once a minute starts blocking again; the alarm never wakes the phone. Turning
  the phone's clock back doesn't pause blocking.
- **When the phone pauses it anyway**: Samsung phones pause apps soon after the screen goes off,
  even while they show a notification, and a paused Hourglass can't block. A session that blocks
  apps asks once, on the timer screen, for Hourglass to keep running in the background (if it may
  not yet). If a blocked app still opens while Hourglass is paused, Hourglass notices as soon as it
  runs again (it reads that app switch late) and says so on the Week tab and the timer screen,
  with the fix: allow background running, or, when that's already allowed, turn off Power saving
  and add Hourglass to *Never auto sleeping apps*. A notification says it too, at most every half
  hour. If Android won't let blocking start again from the background, a notification asks to
  open Hourglass, which starts it.
- **Quiet mode**: Hourglass's own Do Not Disturb rule. Choose who can call and message you
  (everyone / contacts / favorites / nobody) and whether repeat callers ring. Alarms and media
  keep working; other notifications wait silently in the notification shade. Your own Do Not
  Disturb settings are never changed.
- **Locked sessions**: on the start screen of a goal with focus mode, *Lock until the time is up*
  (needs a time limit; *Lock sessions* in the goal makes it the default). After a confirmation, the
  session can't be paused or stopped until its time is up: the timer, the home screen and the
  notification show "Locked until …" instead of Pause and Stop, and the session ends by itself
  at that time. Until then the goal can't be deleted, no other session can start, Settings can't
  turn off app blocking or quiet mode, and changes to the goal's focus settings apply from the
  next session. Setting the phone's clock forward or back doesn't move the end: the session
  compares the clock with the time since the phone started and corrects any jump of 2 seconds or
  more. Restarting the phone brings the blocking back as soon as it has started, and the time it
  was off still counts. A reminder's *Start* opens the start screen instead of locking straight
  away. What Hourglass can't prevent: Android's own ways out, such as force-stopping or
  uninstalling the app, or switching off its *Usage access* or *Display over other apps*.

## Privacy

- No `INTERNET` permission: nothing can leave the phone through the app.
- **Stored only on this phone, encrypted.** The data is one file in Android's no-backup folder,
  encrypted with AES-256-GCM. Its key is random and is itself locked by a key in the Android
  Keystore, which can't be copied off the phone, so a copy of the file is unreadable anywhere
  else. (Android's own storage encryption still applies underneath.) Plain copies left by older
  versions are converted once and deleted.
- **No backup.** `android:allowBackup="false"`, and `res/xml/data_extraction_rules.xml` leaves
  every folder out of cloud backup and phone-to-phone transfer. The consequence: uninstalling
  the app, clearing its storage or losing the phone deletes the data, and it can't be moved to a
  new phone. A Google backup made by an older version may still hold the data from then; it is
  never restored into this version.
- **Saving.** Each save goes to a temporary file that is flushed to storage and then swapped in
  with one atomic rename, so a failed or interrupted save never damages the saved data. A failed
  save is shown in the app (and as a notification if it happened in the background), kept in
  memory and retried until it works. Unreadable data is kept aside and reported instead of being
  overwritten. If the Keystore doesn't answer at start-up, the file is left exactly as it is and
  nothing is saved until the app is opened again.
- **App blocking reads as little as possible.** No accessibility service (Google Play Protect's
  enhanced fraud protection blocks installing apps from a link when they declare one). Instead a
  foreground service runs only while a session that blocks apps is running. It reads the app
  switches since its previous check, never more than the last 15 minutes (Usage access), keeps
  only the name of the app in front in memory, and never saves it. It shows the block screen with
  *Display over other apps*; if Android doesn't let that screen open, the same screen covers the
  app as an overlay instead. It can't read screen content.
- **What other apps can reach.** Only the launcher screen and the receiver for the phone's
  restart and clock-change messages are open to other apps. The launcher screen only chooses what
  to show; a reminder's *Start* goes through a screen other apps can't open, so no other app can
  start a session. `EntryPointTest` checks this list on every build.

## Building

Requires JDK 17+ and the Android SDK (platform 36).

```sh
./gradlew testDebugUnitTest assembleRelease bundleRelease
# Also render the main screens to app/build/screenshots (no phone needed):
./gradlew testDebugUnitTest -Pscreenshots=true
```

The tests include ones that run the app's Android parts without a phone (Robolectric): what other
apps can reach, when app blocking starts and stops and how far back it reads, what brings it
back (the once-a-minute check, the screen turning on, swiping the app away, the clock turned
back), noticing a blocked app that opened while the phone had Hourglass paused (and not one
covered in time, opened before the session, or opened just before the screen went off), the
overlay that covers a blocked app, the alarms and notification buttons, and taps through the real screens. The encryption tests cover how the data
key is made, locked, stored, unlocked and replaced, with a software key standing in for the
Android Keystore (which only exists on a real phone). The task tests cover the sections, every
repeat pattern's next date (missed days, ticking off early, short months, a changed first day of
the week), and ticking off repeating tasks from the list and from the reminder's buttons. The
week planner tests cover how free time is shared out (each day's share, past days, today's plan
staying put, too little free time, one weekly total, a week that starts on Sunday), fitting goals
to the free time, and setting it all up by tapping through the screens. `WordsTest` checks the
app's words in both languages (repeat rules, durations, Arabic plurals and digits), and the
screenshot tests also draw the main screens in Arabic (`a01`–`a14`).

GitHub Actions (`.github/workflows/hourglass-apk.yml`) builds every push, signs the APK with the
repository's `KEYSTORE_*` secrets and publishes it to the `hourglass-latest` release, next to
`Hourglass.aab`, the bundle for Google Play. On Play the same key is the *upload key*: Google signs
the app people install from Play with its own key (Play App Signing), so the Play app and the APK
from the link are signed differently and can't update each other. The actions
it uses are pinned to exact commit SHAs, and the Gradle distribution and wrapper JAR are checked
against Gradle's published SHA-256 checksums. The copy of Android that the Robolectric tests run
on (about 200 MB) comes through Gradle like the other dependencies, so a dropped download is
retried and the build server keeps it in its Gradle cache.
