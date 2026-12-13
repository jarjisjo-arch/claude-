package app.hourglass

import androidx.compose.runtime.Composable
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import app.hourglass.data.ActiveSession
import app.hourglass.data.AppData
import app.hourglass.data.AppMode
import app.hourglass.data.FocusConfig
import app.hourglass.data.FreeTime
import app.hourglass.data.FreeTimeMode
import app.hourglass.data.Goal
import app.hourglass.data.People
import app.hourglass.data.RepeatEvery
import app.hourglass.data.Segment
import app.hourglass.data.Session
import app.hourglass.data.Settings
import app.hourglass.data.TargetChange
import app.hourglass.data.TaskRepeat
import app.hourglass.focus.BlockScreen
import app.hourglass.focus.PermissionState
import app.hourglass.logic.HOUR
import app.hourglass.logic.MINUTE
import app.hourglass.logic.weekPlan
import app.hourglass.ui.GoalEditorScreen
import app.hourglass.ui.HomeScreen
import app.hourglass.ui.FitDialog
import app.hourglass.ui.Nav
import app.hourglass.ui.PlanScreen
import app.hourglass.ui.ReviewScreen
import app.hourglass.ui.SessionScreen
import app.hourglass.ui.SettingsScreen
import app.hourglass.ui.StartSessionSheet
import app.hourglass.ui.theme.HourglassTheme
import kotlin.random.Random
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Locale
import java.util.TimeZone

/** Renders the main screens to PNG files in app/build/screenshots. Run with -Pscreenshots=true. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w393dp-h852dp-xxhdpi")
class ScreenshotTest {
    @get:Rule
    val compose = createComposeRule()

    private val zone = ZoneId.of("UTC")
    private val now = LocalDateTime.parse("2026-12-03T18:30:00").atZone(zone).toInstant().toEpochMilli()
    private val nav = Nav(push = {}, back = {})

    @Before
    fun setUp() {
        assumeTrue(Screenshots.enabled)
        TimeZone.setDefault(TimeZone.getTimeZone(zone))
        Locale.setDefault(Locale.UK)
    }

    private fun at(dateTime: String) = LocalDateTime.parse(dateTime).atZone(zone).toInstant().toEpochMilli()

    private fun sample(withActive: Boolean = true, locked: Boolean = false): AppData {
        val spanish = Goal(
            id = "spanish",
            name = "Spanish",
            colorIndex = 0,
            targets = listOf(TargetChange(LocalDate.parse("2026-10-01").toEpochDay(), 20 * 60, 15 * 60)),
            createdAt = at("2026-10-01T09:00"),
            emoji = "🗣️",
            reminder = app.hourglass.data.Reminder(days = listOf(1, 3, 5), minuteOfDay = 19 * 60),
            focus = FocusConfig(
                appMode = AppMode.BLOCK,
                blockedApps = listOf("com.instagram.android", "com.google.android.youtube", "com.zhiliaoapp.musically"),
                quiet = true,
                calls = People.FAVORITES,
                messages = People.FAVORITES,
            ),
        )
        val guitar = Goal(
            id = "guitar",
            name = "Guitar",
            emoji = "🎸",
            colorIndex = 2,
            targets = listOf(TargetChange(LocalDate.parse("2026-10-01").toEpochDay(), 5 * 60)),
            createdAt = at("2026-10-01T09:00"),
        )
        val coding = Goal(
            id = "coding",
            name = "Read a book",
            emoji = "📖",
            colorIndex = 1,
            targets = listOf(TargetChange(LocalDate.parse("2026-12-03").toEpochDay(), 5 * 60)),
            createdAt = at("2026-12-03T09:00"),
        )
        val random = Random(7)
        val sessions = ArrayList<Session>()
        var date = LocalDate.parse("2026-10-01")
        val today = LocalDate.parse("2026-12-03")
        var n = 0
        while (date.isBefore(today)) {
            fun add(goal: Goal, startHour: Int, minutes: Int) {
                val start = date.atTime(startHour, random.nextInt(0, 50)).atZone(zone).toInstant().toEpochMilli()
                sessions += Session("s${n++}", goal.id, listOf(Segment(start, start + minutes * MINUTE)))
            }
            if (random.nextInt(10) < 8) add(spanish, 18 + random.nextInt(3), 90 + random.nextInt(100))
            if (random.nextInt(10) < 5) add(guitar, 7, 30 + random.nextInt(40))
            date = date.plusDays(1)
        }
        val last = sessions.indexOfLast { it.goalId == "guitar" }
        sessions[last] = sessions[last].copy(did = "Learned the intro riff", next = "Practice the F to C chord change")
        val lastSpanish = sessions.indexOfLast { it.goalId == "spanish" }
        sessions[lastSpanish] = sessions[lastSpanish].copy(did = "Lesson 12: past tense", next = "Review irregular verbs")
        return AppData(
            goals = listOf(spanish, guitar, coding),
            sessions = sessions,
            active = if (withActive) {
                ActiveSession(
                    id = "now",
                    goalId = "spanish",
                    startedAt = now - 25 * MINUTE,
                    runningSince = now - 25 * MINUTE,
                    plannedMs = HOUR,
                    lock = if (locked) app.hourglass.data.SessionLock(spanish.focus) else null,
                )
            } else {
                null
            },
            settings = Settings(weekStart = 1),
            tasks = sampleTasks(),
        )
    }

    private fun sampleTasks(): List<app.hourglass.data.TaskItem> {
        val today = LocalDate.parse("2026-12-03").toEpochDay() // a Thursday; the week runs Monday to Sunday
        fun t(
            id: String,
            title: String,
            due: Long? = null,
            minute: Int? = null,
            goal: String? = null,
            done: Long? = null,
            wholeWeek: Boolean = false,
            repeat: TaskRepeat? = null,
        ) = app.hourglass.data.TaskItem(
            id = id, title = title, dueEpochDay = due, dueMinute = minute, goalId = goal,
            createdAt = at("2026-12-01T09:00"), doneAt = done, wholeWeek = wholeWeek, repeat = repeat,
        )
        return listOf(
            t("t1", "Return the library book", due = today - 1),
            t("t2", "Read chapter 4", due = today, minute = 20 * 60, goal = "coding", repeat = TaskRepeat(RepeatEvery.WEEK, days = listOf(1, 4))),
            t("t3", "Practice the F to C chord change", due = today, goal = "guitar", repeat = TaskRepeat(RepeatEvery.DAY)),
            t("t4", "Review irregular verbs", due = today + 1, minute = 18 * 60 + 30, goal = "spanish"),
            t("t8", "Clean the bathroom", due = today + 3, wholeWeek = true, repeat = TaskRepeat(RepeatEvery.WEEK)),
            t("t5", "Buy a notebook for Spanish", due = today + 4),
            t("t9", "Pay the rent", due = LocalDate.parse("2027-01-01").toEpochDay(), repeat = TaskRepeat(RepeatEvery.MONTH, monthDay = 1)),
            t("t6", "Find a book club"),
            t("t7", "Watch the grammar video", due = today, goal = "spanish", done = at("2026-12-03T08:00")),
        )
    }

    private fun save(name: String, node: SemanticsNodeInteraction) = Screenshots.save(compose, name, node)

    private fun shoot(name: String, content: @Composable () -> Unit) {
        compose.mainClock.autoAdvance = false
        compose.setContent { HourglassTheme { content() } }
        save(name, compose.onRoot())
    }

    /** For dialogs and sheets, which open in their own window. */
    private fun shootTopWindow(name: String, content: @Composable () -> Unit) {
        compose.mainClock.autoAdvance = false
        compose.setContent { HourglassTheme { content() } }
        compose.mainClock.advanceTimeBy(2_000)
        save(name, compose.onAllNodes(isRoot()).let { it[it.fetchSemanticsNodes().size - 1] })
    }

    /** Weekdays 3h, Saturday 6h, Sunday 5h: 26h, less than the sample goals' 30h. */
    private fun withFreeTime(d: AppData, days: List<Int> = listOf(180, 180, 180, 180, 180, 360, 300)) =
        d.copy(settings = d.settings.copy(freeTime = FreeTime(FreeTimeMode.EACH_DAY, days)))

    // ---- Arabic: right to left, Arabic digits, and Arabic goal and task names ------------------

    private val arabicLocale = Locale.forLanguageTag("ar")

    /** The sample with Arabic names, as someone using the app in Arabic would have it. */
    private fun arabic(d: AppData): AppData {
        val names = mapOf("spanish" to "الإسبانية", "guitar" to "الغيتار", "coding" to "قراءة كتاب")
        val titles = mapOf(
            "t1" to "إعادة كتاب المكتبة",
            "t2" to "قراءة الفصل الرابع",
            "t3" to "التدرّب على تغيير الأوتار",
            "t4" to "مراجعة الأفعال الشاذة",
            "t8" to "تنظيف الحمّام",
            "t5" to "شراء دفتر للإسبانية",
            "t9" to "دفع الإيجار",
            "t6" to "البحث عن نادٍ للقراءة",
            "t7" to "مشاهدة درس القواعد",
        )
        return d.copy(
            goals = d.goals.map { it.copy(name = names[it.id] ?: it.name) },
            tasks = d.tasks.map { it.copy(title = titles[it.id] ?: it.title) },
            sessions = d.sessions.map { s ->
                when {
                    s.did.isEmpty() -> s
                    s.goalId == "guitar" -> s.copy(did = "تعلّمت المقدّمة", next = "التدرّب على تغيير الأوتار")
                    else -> s.copy(did = "الدرس ١٢: الزمن الماضي", next = "مراجعة الأفعال الشاذة")
                }
            },
        )
    }

    private fun shootArabic(name: String, topWindow: Boolean = false, content: @Composable () -> Unit) {
        Locale.setDefault(arabicLocale)
        if (topWindow) shootTopWindow(name, content) else shoot(name, content)
    }

    @Test
    @Config(qualifiers = "ar-ldrtl-w393dp-h852dp-xxhdpi")
    fun arabicHome() = shootArabic("a01-home-ar") { HomeScreen(arabic(withFreeTime(sample(withActive = false))), now, nav) }

    @Test
    @Config(qualifiers = "ar-ldrtl-w393dp-h852dp-night-xxhdpi")
    fun arabicHomeRunning() = shootArabic("a02-home-running-ar-dark") { app.hourglass.ui.MainTabs(arabic(sample()), now, nav) }

    @Test
    @Config(qualifiers = "ar-ldrtl-w393dp-h852dp-night-xxhdpi")
    fun arabicSession() = shootArabic("a03-session-ar-dark") { SessionScreen(arabic(sample()), now, nav) }

    @Test
    @Config(qualifiers = "ar-ldrtl-w393dp-h852dp-night-xxhdpi")
    fun arabicStartSheet() = shootArabic("a04-start-sheet-ar-dark", topWindow = true) {
        val data = arabic(sample(withActive = false))
        StartSessionSheet(
            goal = data.goals[0],
            data = data,
            now = now,
            perms = PermissionState(usageAccess = true, overlay = true, quietMode = true, notifications = true),
            onDismiss = {},
            onSetup = {},
            onStart = { _, _ -> },
        )
    }

    @Test
    @Config(qualifiers = "ar-ldrtl-w393dp-h1600dp-xxhdpi")
    fun arabicEditor() = shootArabic("a05-editor-ar") { GoalEditorScreen("spanish", arabic(sample()), now, nav) }

    @Test
    @Config(qualifiers = "ar-ldrtl-w393dp-h1700dp-night-xxhdpi")
    fun arabicReview() = shootArabic("a06-review-ar-dark") { ReviewScreen(arabic(sample()), now, 0, nav) }

    @Test
    @Config(qualifiers = "ar-ldrtl-w393dp-h1100dp-xxhdpi")
    fun arabicTasks() = shootArabic("a07-tasks-ar") {
        app.hourglass.ui.MainTabs(arabic(sample(withActive = false)), now, nav, openTasksRequests = 1)
    }

    @Test
    @Config(qualifiers = "ar-ldrtl-w393dp-h852dp-night-xxhdpi")
    fun arabicTaskSheet() = shootArabic("a08-task-sheet-ar-dark", topWindow = true) {
        val data = arabic(sample(withActive = false))
        app.hourglass.ui.TaskSheet(existing = data.tasks[1], data = data, today = LocalDate.parse("2026-12-03"), onDismiss = {})
    }

    @Test
    @Config(qualifiers = "ar-ldrtl-w393dp-h1420dp-night-xxhdpi")
    fun arabicPlan() = shootArabic("a09-plan-ar-dark") { PlanScreen(arabic(withFreeTime(sample(withActive = false))), now, nav) }

    @Test
    @Config(qualifiers = "ar-ldrtl-w393dp-h1900dp-xxhdpi")
    fun arabicSettings() = shootArabic("a10-settings-ar") { SettingsScreen(arabic(sample(withActive = false)), now, nav) }

    @Test
    @Config(qualifiers = "ar-ldrtl-w393dp-h852dp-night-xxhdpi")
    fun arabicBlockScreen() = shootArabic("a11-block-ar-dark") {
        BlockScreen(
            appName = "Instagram",
            goalName = "الإسبانية",
            timeLeftMs = 34 * MINUTE + 12_000,
            locked = false,
            stillBlocked = true,
            onHome = {},
            onOpenHourglass = {},
            goalColorIndex = 0,
            plannedMs = HOUR,
            endsAt = now + 34 * MINUTE + 12_000,
        )
    }

    @Test
    @Config(qualifiers = "w393dp-h1420dp-night-xxhdpi")
    fun planOverDark() = shoot("32-plan-dark") { PlanScreen(withFreeTime(sample(withActive = false)), now, nav) }

    @Test
    @Config(qualifiers = "w393dp-h1420dp-xxhdpi")
    fun planLight() = shoot("33-plan-light") {
        PlanScreen(withFreeTime(sample(), listOf(240, 240, 240, 240, 240, 420, 420)), now, nav)
    }

    @Test
    fun freeTimeSheet() = shootTopWindow("34-free-time-sheet") { PlanScreen(sample(withActive = false), now, nav) }

    /** Both switches on; the last step, running in the background, still to do. */
    @Test
    @Config(qualifiers = "w393dp-h1100dp-xxhdpi")
    fun focusSetupBackgroundStep() {
        TestData.grantAppBlocking(background = false)
        shoot("39-focus-setup") { app.hourglass.ui.FocusSetupScreen(nav) }
    }

    @Test
    @Config(qualifiers = "ar-ldrtl-w393dp-h1100dp-night-xxhdpi")
    fun arabicFocusSetup() {
        TestData.grantAppBlocking(background = false)
        shootArabic("a12-focus-setup-ar-dark") { app.hourglass.ui.FocusSetupScreen(nav) }
    }

    // ---- When the phone pauses Hourglass ------------------------------------------------------

    private fun installInstagram() = org.robolectric.Shadows.shadowOf(TestData.app.packageManager).installPackage(
        android.content.pm.PackageInfo().apply {
            packageName = "com.instagram.android"
            applicationInfo = android.content.pm.ApplicationInfo().apply {
                packageName = "com.instagram.android"
                nonLocalizedLabel = "Instagram"
            }
        },
    )

    @Test
    fun blockingPausedHome() {
        installInstagram()
        TestData.grantAppBlocking(background = false)
        app.hourglass.focus.BlockingGaps.appOpened(TestData.app, "com.instagram.android", now - 30_000)
        shoot("40-blocking-paused-home") { HomeScreen(sample(), now, nav) }
    }

    @Test
    @Config(qualifiers = "+night")
    fun keepBlockingOnDialog() {
        TestData.grantAppBlocking(background = false)
        shootTopWindow("41-keep-blocking-on-dark") { SessionScreen(sample(), now, nav) }
    }

    @Test
    fun blockingPausedAlreadyAllowed() {
        installInstagram()
        TestData.grantAppBlocking()
        app.hourglass.focus.BlockingGaps.appOpened(TestData.app, "com.instagram.android", now - 30_000)
        shootTopWindow("42-blocking-paused-allowed") { SessionScreen(sample(), now, nav) }
    }

    @Test
    @Config(qualifiers = "ar-ldrtl-w393dp-h852dp-xxhdpi")
    fun arabicBlockingPausedHome() {
        installInstagram()
        TestData.grantAppBlocking(background = false)
        app.hourglass.focus.BlockingGaps.appOpened(TestData.app, "com.instagram.android", now - 30_000)
        shootArabic("a13-blocking-paused-home-ar") { HomeScreen(arabic(sample()), now, nav) }
    }

    @Test
    @Config(qualifiers = "ar-ldrtl-w393dp-h852dp-night-xxhdpi")
    fun arabicKeepBlockingOnDialog() {
        TestData.grantAppBlocking(background = false)
        shootArabic("a14-keep-blocking-on-ar-dark", topWindow = true) { SessionScreen(arabic(sample()), now, nav) }
    }

    @Test
    @Config(qualifiers = "+night")
    fun fitDialog() = shootTopWindow("35-fit-dialog-dark") {
        val plan = withFreeTime(sample(withActive = false)).weekPlan(now, DayOfWeek.MONDAY, zone)!!
        FitDialog(plan, onDismiss = {}, onApply = {})
    }

    @Test
    fun homeTodayPlan() = shoot("36-home-today-plan") { HomeScreen(withFreeTime(sample(withActive = false)), now, nav) }

    @Test
    @Config(qualifiers = "+night")
    fun homeTodayPlanRunningDark() = shoot("37-home-today-plan-running-dark") { HomeScreen(withFreeTime(sample()), now, nav) }

    @Test
    fun home() = shoot("01-home") { HomeScreen(sample(withActive = false), now, nav) }

    @Test
    @Config(qualifiers = "+night")
    fun homeDark() = shoot("02-home-dark") { HomeScreen(sample(withActive = false), now, nav) }

    @Test
    @Config(qualifiers = "+night")
    fun homeRunningDark() = shoot("03-home-running-dark") { HomeScreen(sample(), now, nav) }

    @Test
    @Config(qualifiers = "+night")
    fun sessionDark() = shoot("04-session-dark") { SessionScreen(sample(), now, nav) }

    @Test
    fun session() = shoot("05-session-light") { SessionScreen(sample(), now, nav) }

    @Test
    @Config(qualifiers = "+night")
    fun startSheet() = shootTopWindow("06-start-sheet-dark") {
        val data = sample(withActive = false)
        StartSessionSheet(
            goal = data.goals[2],
            data = data,
            now = now,
            perms = PermissionState(usageAccess = true, overlay = true, quietMode = true, notifications = true),
            onDismiss = {},
            onSetup = {},
            onStart = { _, _ -> },
        )
    }

    @Test
    @Config(qualifiers = "+night")
    fun editorExisting() = shoot("07-editor-dark") { GoalEditorScreen("spanish", sample(), now, nav) }

    @Test
    fun editorNew() = shoot("08-editor-new") { GoalEditorScreen(null, sample(), now, nav) }

    @Test
    @Config(qualifiers = "+night")
    fun homeEmpty() = shoot("09-home-empty-dark") { HomeScreen(AppData(settings = Settings(weekStart = 1)), now, nav) }

    @Test
    @Config(qualifiers = "+night")
    fun review() = shoot("10-review-dark") { ReviewScreen(sample(), now, 0, nav) }

    @Test
    @Config(qualifiers = "+night")
    fun settings() = shoot("11-settings-dark") { SettingsScreen(sample(), now, nav) }

    @Test
    @Config(qualifiers = "+night")
    fun blockScreen() = shoot("12-block-dark") {
        BlockScreen(
            appName = "Instagram",
            goalName = "Spanish",
            timeLeftMs = 34 * MINUTE + 12_000,
            locked = false,
            stillBlocked = true,
            onHome = {},
            onOpenHourglass = {},
            goalColorIndex = 0,
            plannedMs = HOUR,
            endsAt = now + 34 * MINUTE + 12_000,
        )
    }

    @Test
    @Config(qualifiers = "+night")
    fun tasksTabDark() = shoot("14-tasks-dark") { app.hourglass.ui.MainTabs(sample(withActive = false), now, nav, openTasksRequests = 1) }

    @Test
    fun tasksTab() = shoot("15-tasks-light") { app.hourglass.ui.MainTabs(sample(withActive = false), now, nav, openTasksRequests = 1) }

    @Test
    fun goalsTabWithBottomBar() = shoot("16-goals-tab") { app.hourglass.ui.MainTabs(sample(withActive = false), now, nav) }

    @Test
    @Config(qualifiers = "+night")
    fun editTaskSheet() = shootTopWindow("17-edit-task-dark") {
        val data = sample(withActive = false)
        app.hourglass.ui.TaskSheet(
            existing = data.tasks[1],
            data = data,
            today = LocalDate.parse("2026-12-03"),
            onDismiss = {},
        )
    }

    @Test
    @Config(qualifiers = "+night")
    fun startSheetWithLock() = shootTopWindow("22-start-sheet-lock-dark") {
        val data = sample(withActive = false)
        val spanish = data.goals[0].let { it.copy(focus = it.focus.copy(lockSessions = true)) }
        StartSessionSheet(
            goal = spanish,
            data = data.copy(settings = data.settings.copy(lastPlannedMinutes = 5)),
            now = now,
            perms = PermissionState(usageAccess = true, overlay = true, quietMode = true, notifications = true),
            onDismiss = {},
            onSetup = {},
            onStart = { _, _ -> },
        )
    }

    @Test
    fun lockedSession() = shoot("23-session-locked") { SessionScreen(sample(locked = true), now, nav) }

    @Test
    @Config(qualifiers = "+night")
    fun lockedSessionDark() = shoot("24-session-locked-dark") { SessionScreen(sample(locked = true), now, nav) }

    @Test
    @Config(qualifiers = "+night")
    fun homeLockedDark() = shoot("25-home-locked-dark") { HomeScreen(sample(locked = true), now, nav) }

    @Test
    fun blockScreenLocked() = shoot("26-block-locked") {
        BlockScreen(
            appName = "Facebook",
            goalName = "Read a book",
            timeLeftMs = 3 * MINUTE + 12_000,
            locked = true,
            stillBlocked = true,
            onHome = {},
            onOpenHourglass = {},
            goalColorIndex = 1,
            plannedMs = 15 * MINUTE,
        )
    }

    @Test
    @Config(qualifiers = "+night")
    fun settingsLocked() = shoot("27-settings-locked-dark") { SettingsScreen(sample(locked = true), now, nav) }
}
