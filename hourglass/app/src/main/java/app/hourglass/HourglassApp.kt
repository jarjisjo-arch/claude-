package app.hourglass

import android.app.Application
import android.content.res.Configuration
import app.hourglass.data.AesGcmCodec
import app.hourglass.data.DataCodec
import app.hourglass.data.KeystoreDataKey
import app.hourglass.data.Repository
import app.hourglass.session.Alarms
import app.hourglass.session.Notifier
import app.hourglass.ui.AppLanguage
import java.io.File

open class HourglassApp : Application() {
    override fun onCreate() {
        super.onCreate()
        AppLanguage.applyToApp(this)
        // Channels first: opening the data can already need to tell you about a problem.
        Notifier.createChannels(this)
        Graph.init(this)
        Alarms.scheduleDaily(this, Graph.repo.data.settings)
        Alarms.scheduleReminders(this, Graph.repo.data)
        Alarms.scheduleTaskReminders(this, Graph.repo.data)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        AppLanguage.applyToApp(this)
        // Notification channel names follow the app's language.
        Notifier.createChannels(this)
    }

    /**
     * How the data file is encrypted: with a key locked by the phone's Android Keystore, so the
     * file can't be read anywhere else. Tests swap this out because the Keystore only exists on a phone.
     */
    open fun dataCodec(): DataCodec {
        val key = KeystoreDataKey(File(noBackupFilesDir, "hourglass.key"))
        return AesGcmCodec { key.get() }
    }
}

/** App-wide singletons. Initialised in [HourglassApp.onCreate] before any screen, receiver or service runs. */
object Graph {
    lateinit var repo: Repository
        private set

    // A phone runs one app instance per process; tests start a new one (with fresh data) per test.
    private var owner: HourglassApp? = null

    fun init(app: HourglassApp) {
        if (owner === app) return
        owner = app
        repo = Repository(
            // Android's no-backup folder (and backup is off for the whole app, see AndroidManifest.xml).
            file = File(app.noBackupFilesDir, "hourglass.data"),
            codec = app.dataCodec(),
            // Where versions before encryption kept the data (plain JSON); moved over once, then deleted.
            legacyFiles = listOf(File(app.filesDir, "hourglass.json"), File(app.noBackupFilesDir, "hourglass.json")),
            onSaveFailed = { Notifier.showSaveProblem(app) },
            onSaveRecovered = { Notifier.cancel(app, Notifier.ID_SAVE_PROBLEM) },
        )
    }
}
