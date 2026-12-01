package app.hourglass.data

import android.util.AtomicFile
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.UUID

/**
 * All app data lives in one small JSON file on the phone. Every change goes through
 * [update], which saves immediately so nothing is lost if Android stops the app.
 */
class Repository(private val file: File) {
    private val atomicFile = AtomicFile(file)
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }
    private val _state = MutableStateFlow(load())
    val state: StateFlow<AppData> = _state.asStateFlow()

    val data: AppData get() = _state.value

    @Synchronized
    fun update(transform: (AppData) -> AppData): AppData {
        val old = _state.value
        val new = transform(old)
        if (new != old) {
            _state.value = new
            save(new)
        }
        return new
    }

    private fun load(): AppData {
        if (!file.exists()) return AppData()
        return try {
            json.decodeFromString(AppData.serializer(), atomicFile.readFully().decodeToString())
        } catch (e: Exception) {
            // Keep the unreadable file instead of overwriting it, so the data can be recovered.
            Log.e(TAG, "Could not read saved data", e)
            file.renameTo(File(file.parentFile, "${file.name}.unreadable-${System.currentTimeMillis()}"))
            AppData()
        }
    }

    private fun save(data: AppData) {
        var out: FileOutputStream? = null
        try {
            out = atomicFile.startWrite()
            out.write(json.encodeToString(AppData.serializer(), data).encodeToByteArray())
            atomicFile.finishWrite(out)
        } catch (e: IOException) {
            out?.let { atomicFile.failWrite(it) }
            Log.e(TAG, "Could not save data", e)
        }
    }

    companion object {
        private const val TAG = "Hourglass"
        fun newId(): String = UUID.randomUUID().toString().replace("-", "").take(16)
    }
}
