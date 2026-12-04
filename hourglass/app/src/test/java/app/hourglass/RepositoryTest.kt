package app.hourglass

import app.hourglass.data.Goal
import app.hourglass.data.Repository
import app.hourglass.data.TargetChange
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class RepositoryTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val backedUp: File get() = File(folder.root, "files/hourglass.json")
    private val localOnly: File get() = File(folder.root, "no_backup/hourglass.json")

    private val failures = mutableListOf<Throwable>()
    private var recoveries = 0

    private fun open() = Repository(
        backedUpFile = backedUp,
        localOnlyFile = localOnly,
        onSaveFailed = { failures += it },
        onSaveRecovered = { recoveries++ },
    )

    private fun goal(name: String) = Goal(id = name, name = name, targets = listOf(TargetChange(0, 60)), createdAt = 0)

    @Test
    fun savesAndLoadsAgain() {
        open().update { it.copy(goals = listOf(goal("Spanish"))) }
        assertEquals("Spanish", open().data.goals.single().name)
        assertFalse("no temporary file left behind", File(backedUp.path + ".tmp").exists())
    }

    @Test
    fun failedSaveIsReportedKeptAndRetried() {
        val repo = open()
        repo.update { it.copy(goals = listOf(goal("Spanish"))) }
        // Make the next save fail: a non-empty folder sits where the temporary file has to go.
        val blocker = File(backedUp.path + ".tmp").apply {
            mkdirs()
            File(this, "x").writeText("x")
        }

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
        val blocker = File(backedUp.path + ".tmp").apply {
            mkdirs()
            File(this, "x").writeText("x")
        }
        repo.update { it.copy(goals = listOf(goal("Spanish"))) }
        assertNotNull(repo.saveProblem.value)
        blocker.deleteRecursively()
        repo.update { it } // nothing new, but the unsaved change is written now
        assertNull(repo.saveProblem.value)
        assertEquals("Spanish", open().data.goals.single().name)
    }

    @Test
    fun unreadableDataIsKeptAndReported() {
        backedUp.parentFile!!.mkdirs()
        backedUp.writeText("{ not json")
        val repo = open()
        assertNotNull(repo.loadProblem.value)
        assertTrue(repo.data.goals.isEmpty())
        val kept = backedUp.parentFile!!.listFiles()!!.filter { it.name.startsWith("hourglass.json.unreadable-") }
        assertEquals("{ not json", kept.single().readText())
    }

    @Test
    fun aHalfFinishedSaveFromAnOlderVersionIsRecovered() {
        // Earlier versions used Android's AtomicFile: if the app stopped mid-save, ".bak" is the good copy.
        open().update { it.copy(goals = listOf(goal("Spanish"))) }
        backedUp.renameTo(File(backedUp.path + ".bak"))
        backedUp.writeText("{ partial")
        assertEquals("Spanish", open().data.goals.single().name)
        assertFalse(File(backedUp.path + ".bak").exists())
    }

    @Test
    fun backupChoiceMovesTheFile() {
        val repo = open()
        repo.update { it.copy(goals = listOf(goal("Spanish"))) }
        assertTrue(repo.backedUp.value)

        assertTrue(repo.setBackedUp(false))
        assertFalse(repo.backedUp.value)
        assertFalse("nothing left in the backed-up folder", backedUp.exists())
        assertTrue(localOnly.exists())
        repo.update { it.copy(goals = it.goals + goal("Guitar")) }

        val reopened = open()
        assertFalse("the choice is remembered", reopened.backedUp.value)
        assertEquals(2, reopened.data.goals.size)

        assertTrue(reopened.setBackedUp(true))
        assertTrue(backedUp.exists())
        assertFalse(localOnly.exists())
        assertEquals(2, open().data.goals.size)
    }

    @Test
    fun anInterruptedMoveKeepsTheNewerCopy() {
        open().update { it.copy(goals = listOf(goal("Older"))) }
        // A second repository pointed at the no-backup file writes a newer copy there.
        Repository(localOnly, File(folder.root, "unused.json")).update { it.copy(goals = listOf(goal("Newer"))) }
        backedUp.setLastModified(1_000_000)
        localOnly.setLastModified(2_000_000)

        val repo = open()
        assertEquals("Newer", repo.data.goals.single().name)
        assertFalse(repo.backedUp.value)
        assertFalse("the older copy is removed", backedUp.exists())
    }
}
