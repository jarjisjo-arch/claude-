package app.hourglass

import android.app.Application
import app.hourglass.data.Repository
import app.hourglass.session.Alarms
import app.hourglass.session.Notifier
import java.io.File

class HourglassApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Graph.init(this)
        Notifier.createChannels(this)
        Alarms.scheduleDaily(this, Graph.repo.data.settings)
        Alarms.scheduleReminders(this, Graph.repo.data)
        Alarms.scheduleTaskReminders(this, Graph.repo.data)
    }
}

/** App-wide singletons. Initialised in [HourglassApp.onCreate] before any screen, receiver or service runs. */
object Graph {
    lateinit var repo: Repository
        private set

    fun init(app: Application) {
        if (::repo.isInitialized) return
        repo = Repository(
            // Included in the phone's backup (see res/xml/data_extraction_rules.xml).
            backedUpFile = File(app.filesDir, "hourglass.json"),
            // Android never backs up this folder: used when backup is switched off in Settings.
            localOnlyFile = File(app.noBackupFilesDir, "hourglass.json"),
            onSaveFailed = { Notifier.showSaveProblem(app) },
            onSaveRecovered = { Notifier.cancel(app, Notifier.ID_SAVE_PROBLEM) },
        )
    }
}
