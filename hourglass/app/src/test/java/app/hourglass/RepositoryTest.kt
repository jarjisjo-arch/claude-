package app.hourglass

import app.hourglass.data.AesGcmCodec
import app.hourglass.data.AppData
import app.hourglass.data.DataCodec
import app.hourglass.data.Goal
import app.hourglass.data.KeyUnavailableException
import app.hourglass.data.Repository
import app.hourglass.data.TargetChange
import kotlinx.serialization.json.Json
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import javax.crypto.SecretKey
import javax.crypto.spec.SecretKeySpec

class RepositoryTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val file: File get() = File(folder.root, "no_backup/hourglass.data")

    // Where versions before encryption kept the data, as plain JSON.
    private val oldBackedUp: File get() = File(folder.root, "files/hourglass.json")
    private val oldLocalOnly: File get() = File(folder.root, "no_backup/hourglass.json")

    private val key = SecretKeySpec(ByteArray(32) { 7 }, "AES")
    private val otherKey = SecretKeySpec(ByteArray(32) { 9 }, "AES")

    private val failures = mutableListOf<Throwable>()
    private var recoveries = 0

    private fun open(key: () -> SecretKey = { this.key }) = open(AesGcmCodec(key))

    private fun open(codec: DataCodec) = Repository(
        file = file,
        codec = codec,
        legacyFiles = listOf(oldBackedUp, oldLocalOnly),
        onSaveFailed = { failures += it },
        onSaveRecovered = { recoveries++ },
    )

    /** The Keystore not answering, as on a phone where it's briefly unavailable. */
    private val keystoreDown: () -> SecretKey = { throw KeyUnavailableException(IllegalStateException("busy")) }

    private fun goal(name: String) = Goal(id = name, name = name, targets = listOf(TargetChange(0, 60)), createdAt = 0)

    private fun writeOldVersionFile(target: File, vararg goals: String) {
        target.parentFile!!.mkdirs()
        val data = AppData(goals = goals.map(::goal))
        target.writeText(Json { encodeDefaults = true }.encodeToString(AppData.serializer(), data))
    }

    /** Make the next save fail: a non-empty folder sits where the temporary file has to go. */
    private fun blockSaving(): File = File(file.path + ".tmp").apply {
        mkdirs()
        File(this, "x").writeText("x")
    }

    @Test
    fun savesAndLoadsAgain() {
        open().update { it.copy(goals = listOf(goal("Spanish"))) }
        assertEquals("Spanish", open().data.goals.single().name)
        assertFalse("no temporary file left behind", File(file.path + ".tmp").exists())
    }

    @Test
    fun theFileIsEncrypted() {
        open().update { it.copy(goals = listOf(goal("Spanish"))) }
        val stored = file.readBytes()
        assertEquals("HGE1", String(stored, 0, 4))
        assertFalse("the goal's name isn't readable in the file", "Spanish" in String(stored, Charsets.ISO_8859_1))
        assertEquals("Spanish", open().data.goals.single().name)
    }

    @Test
    fun theFileCantBeReadWithAnotherKeyAndIsKeptAsItWas() {
        open().update { it.copy(goals = listOf(goal("Spanish"))) }
        val stored = file.readBytes()

        val other = open { otherKey }
        assertNotNull("reported, not silently emptied", other.loadProblem.value)
        assertTrue(other.data.goals.isEmpty())
        val kept = file.parentFile!!.listFiles()!!.single { it.name.startsWith("hourglass.data.unreadable-") }
        assertArrayEquals("the file is kept unchanged", stored, kept.readBytes())
    }

    @Test
    fun aKeystoreHiccupNeverReplacesTheData() {
        open().update { it.copy(goals = listOf(goal("Spanish"))) }
        val stored = file.readBytes()

        var keystoreAnswers = false
        val locked = open { if (keystoreAnswers) key else keystoreDown() }
        assertNotNull(locked.loadProblem.value)
        // The Keystore answers again while the app is still open: saving now would replace the real
        // data with the empty list shown, so it must still be refused.
        keystoreAnswers = true
        locked.update { it.copy(goals = listOf(goal("Typed while locked"))) }
        assertNotNull("saving is refused and says so", locked.saveProblem.value)
        assertFalse(locked.retrySave())
        assertArrayEquals("the file is untouched", stored, file.readBytes())
        assertTrue("nothing was set aside", file.parentFile!!.listFiles()!!.none { "unreadable" in it.name })

        assertEquals("the next start reads it normally", "Spanish", open().data.goals.single().name)
    }

    @Test
    fun plainDataFromAnOlderVersionIsEncryptedAndTheOldCopyDeleted() {
        writeOldVersionFile(oldBackedUp, "Spanish", "Guitar")
        val repo = open()
        assertEquals(listOf("Spanish", "Guitar"), repo.data.goals.map { it.name })
        assertNull(repo.loadProblem.value)
        assertFalse("the plain copy in the backed-up folder is gone", oldBackedUp.exists())
        assertEquals("HGE1", String(file.readBytes(), 0, 4))
        assertEquals(2, open().data.goals.size)
    }

    @Test
    fun theNewerOfTwoOldCopiesIsUsed() {
        // An older version moving the file between its two folders was interrupted.
        writeOldVersionFile(oldBackedUp, "Older")
        writeOldVersionFile(oldLocalOnly, "Newer")
        oldBackedUp.setLastModified(1_000_000)
        oldLocalOnly.setLastModified(2_000_000)

        assertEquals("Newer", open().data.goals.single().name)
        assertFalse(oldBackedUp.exists())
        assertFalse(oldLocalOnly.exists())
    }

    @Test
    fun oldCopiesStayUntilTheEncryptedCopyIsSaved() {
        writeOldVersionFile(oldBackedUp, "Spanish")
        val repo = open(keystoreDown)
        assertEquals("the old data still opens", "Spanish", repo.data.goals.single().name)
        assertNotNull(repo.saveProblem.value)
        assertTrue("not deleted while there's no encrypted copy", oldBackedUp.exists())

        assertEquals("Spanish", open().data.goals.single().name)
        assertFalse(oldBackedUp.exists())
    }

    @Test
    fun aHalfFinishedSaveFromAnOlderVersionIsRecovered() {
        // Earlier versions used Android's AtomicFile: if the app stopped mid-save, ".bak" is the good copy.
        writeOldVersionFile(File(oldBackedUp.path + ".bak"), "Spanish")
        oldBackedUp.writeText("{ partial")
        assertEquals("Spanish", open().data.goals.single().name)
        assertFalse(File(oldBackedUp.path + ".bak").exists())
    }

    @Test
    fun failedSaveIsReportedKeptAndRetried() {
        val repo = open()
        repo.update { it.copy(goals = listOf(goal("Spanish"))) }
        val blocker = blockSaving()

        repo.update { it.copy(goals = it.goals + goal("Guitar")) }
        assertNotNull("the failure is reported", repo.saveProblem.value)
        assertEquals(1, failures.size)
        assertEquals("the change is kept in memory", 2, repo.data.goals.size)
        assertEquals("the saved file is untouched", 1, open().data.goals.size)

        repo.update { it.copy(goals = it.goals + goal("Coding")) }
        assertEquals("one failure streak is reported once", 1, failures.size)

        blocker.deleteRecursively()
        assertTrue(repo.retrySave())
        assertNull(repo.saveProblem.value)
        assertEquals(1, recoveries)
        assertEquals("everything is saved after the retry", 3, open().data.goals.size)
    }

    @Test
    fun theNextChangeAlsoRetriesAFailedSave() {
        val repo = open()
        val blocker = blockSaving()
        repo.update { it.copy(goals = listOf(goal("Spanish"))) }
        assertNotNull(repo.saveProblem.value)
        blocker.deleteRecursively()
        repo.update { it } // nothing new, but the unsaved change is written now
        assertNull(repo.saveProblem.value)
        assertEquals("Spanish", open().data.goals.single().name)
    }

    @Test
    fun damagedDataIsKeptAndReported() {
        file.parentFile!!.mkdirs()
        file.writeText("HGE1 damaged")
        val repo = open()
        assertNotNull(repo.loadProblem.value)
        assertTrue(repo.data.goals.isEmpty())
        val kept = file.parentFile!!.listFiles()!!.single { it.name.startsWith("hourglass.data.unreadable-") }
        assertEquals("HGE1 damaged", kept.readText())
    }
}
