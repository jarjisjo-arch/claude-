package app.hourglass.data

import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID

/**
 * All app data lives in one small JSON file on the phone, and every change goes through [update],
 * which saves straight away.
 *
 * A failed save is never treated as a successful one: the change stays in memory, [saveProblem]
 * says what went wrong, [onSaveFailed] runs once (the app posts a notification), and the next
 * change, [retrySave] or the app going to the background tries again until it works.
 *
 * The file lives in one of two places, and which one exists is the person's backup choice:
 * [backedUpFile] is included in the phone's backup; [localOnlyFile] (the app's no-backup folder)
 * never leaves the phone.
 */
class Repository(
    private val backedUpFile: File,
    private val localOnlyFile: File,
    private val onSaveFailed: (Throwable) -> Unit = {},
    private val onSaveRecovered: () -> Unit = {},
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private var file: File = chooseFile()

    private val _backedUp = MutableStateFlow(file == backedUpFile)
    val backedUp: StateFlow<Boolean> = _backedUp.asStateFlow()

    private val _saveProblem = MutableStateFlow<String?>(null)

    /** Set while the latest changes couldn't be written to storage. */
    val saveProblem: StateFlow<String?> = _saveProblem.asStateFlow()

    private val _loadProblem = MutableStateFlow<String?>(null)

    /** Set when saved data couldn't be read at start-up (the unreadable file is kept). */
    val loadProblem: StateFlow<String?> = _loadProblem.asStateFlow()

    private val _state = MutableStateFlow(load())
    val state: StateFlow<AppData> = _state.asStateFlow()

    val data: AppData get() = _state.value

    @Synchronized
    fun update(transform: (AppData) -> AppData): AppData {
        val old = _state.value
        val new = transform(old)
        if (new != old) _state.value = new
        // An earlier failed save is retried with the next change, even if nothing changed now.
        if (new != old || _saveProblem.value != null) persist(new)
        return new
    }

    /** Tries again to save changes that couldn't be saved. Returns true once everything is saved. */
    @Synchronized
    fun retrySave(): Boolean {
        if (_saveProblem.value != null) persist(_state.value)
        return _saveProblem.value == null
    }

    fun dismissLoadProblem() {
        _loadProblem.value = null
    }

    /**
     * Moves the data into the backed-up location ([enabled]) or the never-backed-up one.
     * The new copy is written completely before the old one is removed. Returns false if it
     * couldn't be moved, in which case nothing changed.
     */
    @Synchronized
    fun setBackedUp(enabled: Boolean): Boolean {
        val target = if (enabled) backedUpFile else localOnlyFile
        if (target == file) return true
        val error = write(target, _state.value)
        if (error != null) {
            Log.e(TAG, "Could not move data", error)
            return false
        }
        val previous = file
        file = target
        _backedUp.value = enabled
        if (_saveProblem.value != null) {
            _saveProblem.value = null // the latest data was just written in full
            onSaveRecovered()
        }
        previous.delete()
        return true
    }

    private fun persist(data: AppData) {
        val error = write(file, data)
        if (error == null) {
            if (_saveProblem.value != null) {
                _saveProblem.value = null
                onSaveRecovered()
            }
            return
        }
        Log.e(TAG, "Could not save data", error)
        val firstFailure = _saveProblem.value == null
        _saveProblem.value = describe(error)
        if (firstFailure) onSaveFailed(error)
    }

    /**
     * Writes to a temporary file, forces it onto storage, then swaps it in with one atomic rename,
     * so the previous file stays whole until the new one is complete. Returns the error, or null.
     */
    private fun write(target: File, data: AppData): Exception? {
        val tmp = File(target.path + TMP)
        return try {
            target.parentFile?.mkdirs()
            val bytes = json.encodeToString(AppData.serializer(), data).encodeToByteArray()
            FileOutputStream(tmp).use { out ->
                out.write(bytes)
                out.fd.sync()
            }
            try {
                Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
            null
        } catch (e: Exception) {
            tmp.delete()
            e
        }
    }

    private fun load(): AppData {
        if (!file.exists()) return AppData()
        return try {
            json.decodeFromString(AppData.serializer(), file.readText())
        } catch (e: Exception) {
            // Keep the unreadable file instead of overwriting it, so the data can be recovered.
            Log.e(TAG, "Could not read saved data", e)
            val kept = File(file.parentFile, "${file.name}.unreadable-${System.currentTimeMillis()}")
            val moved = file.renameTo(kept) || runCatching { file.copyTo(kept); true }.getOrDefault(false)
            _loadProblem.value = if (moved) {
                "Hourglass couldn't read its saved data, so it started fresh. The old file was kept (${kept.name}) " +
                    "so it can be recovered."
            } else {
                "Hourglass couldn't read its saved data, so it started fresh."
            }
            AppData()
        }
    }

    /** Picks the data file, tidying up after any write or move that was cut short. */
    private fun chooseFile(): File {
        for (f in listOf(backedUpFile, localOnlyFile)) {
            // Earlier versions saved with Android's AtomicFile: a leftover ".bak" is the last good copy.
            val legacyBackup = File(f.path + ".bak")
            if (legacyBackup.exists()) {
                f.delete()
                legacyBackup.renameTo(f)
            }
            File(f.path + ".new").delete()
            File(f.path + TMP).delete()
        }
        val inBackup = backedUpFile.exists()
        val local = localOnlyFile.exists()
        return when {
            inBackup && local -> {
                // A move between the two places was interrupted: the newer copy is the latest data.
                val keepLocal = localOnlyFile.lastModified() > backedUpFile.lastModified()
                (if (keepLocal) backedUpFile else localOnlyFile).delete()
                if (keepLocal) localOnlyFile else backedUpFile
            }
            local -> localOnlyFile
            else -> backedUpFile
        }
    }

    private fun describe(error: Exception): String {
        val text = (error.message ?: "").lowercase()
        return if ("enospc" in text || "no space" in text) {
            "Your phone is out of storage space."
        } else {
            "The phone's storage didn't accept the change."
        }
    }

    companion object {
        private const val TAG = "Hourglass"
        private const val TMP = ".tmp"
        fun newId(): String = UUID.randomUUID().toString().replace("-", "").take(16)
    }
}
