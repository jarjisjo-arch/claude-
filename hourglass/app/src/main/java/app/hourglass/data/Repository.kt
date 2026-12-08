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
 * All app data lives in one small file on the phone, encrypted by [codec] (the app keeps it in
 * Android's no-backup folder). Every change goes through [update], which saves straight away.
 *
 * A failed save is never treated as a successful one: the change stays in memory, [saveProblem]
 * says what went wrong, [onSaveFailed] runs once (the app posts a notification), and the next
 * change, [retrySave] or the app going to the background tries again until it works.
 *
 * Data written by older versions ([legacyFiles], plain JSON, possibly in the backed-up folder) is
 * read once, saved encrypted to [file], and the old copies are deleted.
 *
 * If the key can't be unlocked at start-up (the phone's key storage not answering), the file is
 * left exactly as it is and nothing is saved until the app is opened again, so the data can't be
 * replaced by an empty list.
 */
class Repository(
    private val file: File,
    private val codec: DataCodec,
    private val legacyFiles: List<File> = emptyList(),
    private val onSaveFailed: (Throwable) -> Unit = {},
    private val onSaveRecovered: () -> Unit = {},
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val _saveProblem = MutableStateFlow<SaveProblem?>(null)

    /** Set while the latest changes couldn't be written to storage. */
    val saveProblem: StateFlow<SaveProblem?> = _saveProblem.asStateFlow()

    private val _loadProblem = MutableStateFlow<LoadProblem?>(null)

    /** Set when saved data couldn't be read at start-up (the unreadable file is kept). */
    val loadProblem: StateFlow<LoadProblem?> = _loadProblem.asStateFlow()

    /** Older copies to remove once the data is safely saved in the new, encrypted form. */
    private var leftovers: List<File> = emptyList()
    private var needsEncryptedSave = false

    /** Set when the saved data couldn't be unlocked at start-up: saving would replace it, so don't. */
    private var lockedOut: KeyUnavailableException? = null

    private val _state = MutableStateFlow(load())
    val state: StateFlow<AppData> = _state.asStateFlow()

    val data: AppData get() = _state.value

    init {
        if (needsEncryptedSave) persist(_state.value)
        if (_saveProblem.value == null) leftovers.forEach { it.delete() }
    }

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

    private fun persist(data: AppData) {
        val error = write(data)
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
     * Encrypts, writes to a temporary file, forces it onto storage, then swaps it in with one
     * atomic rename, so the previous file stays whole until the new one is complete.
     * Returns the error, or null.
     */
    private fun write(data: AppData): Exception? {
        lockedOut?.let { return it }
        val tmp = File(file.path + TMP)
        return try {
            file.parentFile?.mkdirs()
            val bytes = codec.encode(json.encodeToString(AppData.serializer(), data).encodeToByteArray())
            FileOutputStream(tmp).use { out ->
                out.write(bytes)
                out.fd.sync()
            }
            try {
                Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
            null
        } catch (e: Exception) {
            tmp.delete()
            e
        }
    }

    private fun load(): AppData {
        (listOf(file) + legacyFiles).forEach(::tidy)
        val oldCopies = legacyFiles.filter { it.exists() }
        // Prefer the current file; otherwise the newest copy an older version left behind.
        val source = file.takeIf { it.exists() } ?: oldCopies.maxByOrNull { it.lastModified() } ?: return AppData()
        return try {
            val stored = source.readBytes()
            val data = json.decodeFromString(AppData.serializer(), codec.decode(stored).decodeToString())
            needsEncryptedSave = source != file || !codec.isEncoded(stored)
            leftovers = oldCopies
            data
        } catch (e: KeyUnavailableException) {
            // The data is fine; only the key couldn't be unlocked right now. Leave the file alone.
            Log.e(TAG, "Could not unlock saved data", e)
            lockedOut = e
            _loadProblem.value = LoadProblem.Locked
            AppData()
        } catch (e: Exception) {
            // Keep the unreadable file instead of overwriting it, so the data can be recovered.
            Log.e(TAG, "Could not read saved data", e)
            val kept = File(source.parentFile, "${source.name}.unreadable-${System.currentTimeMillis()}")
            val moved = source.renameTo(kept) || runCatching { source.copyTo(kept); true }.getOrDefault(false)
            _loadProblem.value = LoadProblem.Unreadable(keptAs = kept.name.takeIf { moved })
            AppData()
        }
    }

    /** Recovers from a save that was cut short, by this version or an older one. */
    private fun tidy(f: File) {
        // Older versions saved with Android's AtomicFile: a leftover ".bak" is the last good copy.
        val legacyBackup = File(f.path + ".bak")
        if (legacyBackup.exists()) {
            f.delete()
            legacyBackup.renameTo(f)
        }
        File(f.path + ".new").delete()
        File(f.path + TMP).delete()
    }

    private fun describe(error: Exception): SaveProblem {
        val text = (error.message ?: "").lowercase()
        return when {
            error is KeyUnavailableException -> SaveProblem.KEY_STORAGE
            "enospc" in text || "no space" in text -> SaveProblem.NO_SPACE
            else -> SaveProblem.STORAGE
        }
    }

    companion object {
        private const val TAG = "Hourglass"
        private const val TMP = ".tmp"
        fun newId(): String = UUID.randomUUID().toString().replace("-", "").take(16)
    }
}

/** Why the latest changes couldn't be saved. The screens put it into words. */
enum class SaveProblem {
    /** The phone's secure key storage didn't respond. */
    KEY_STORAGE,

    /** The phone is out of storage space. */
    NO_SPACE,

    /** The phone's storage didn't accept the change. */
    STORAGE,
}

/** Why the saved data couldn't be opened at start-up. */
sealed interface LoadProblem {
    /** The key couldn't be unlocked just now; the data is untouched and nothing is saved. */
    data object Locked : LoadProblem

    /** The data couldn't be read, so the app started fresh; the old file was kept as [keptAs] if it could be. */
    data class Unreadable(val keptAs: String?) : LoadProblem
}
