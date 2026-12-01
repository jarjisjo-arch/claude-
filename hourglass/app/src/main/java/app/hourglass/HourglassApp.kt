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
    }
}

/** App-wide singletons. Initialised in [HourglassApp.onCreate] before any screen, receiver or service runs. */
object Graph {
    lateinit var repo: Repository
        private set

    fun init(app: Application) {
        if (!::repo.isInitialized) repo = Repository(File(app.filesDir, "hourglass.json"))
    }
}
