package app.hourglass

import app.hourglass.data.AesGcmCodec
import app.hourglass.data.KeyUnavailableException
import app.hourglass.data.KeystoreDataKey
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.security.ProviderException
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

/**
 * How the data key is made, locked, stored and unlocked. The Android Keystore only exists on a real
 * phone, so a software key stands in for the lock here; everything around it is the real code.
 */
class KeystoreDataKeyTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val keyFile: File get() = File(folder.root, "hourglass.key")
    private val lock = newAesKey()

    private fun newAesKey(): SecretKey = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()

    private fun setAside() = folder.root.listFiles()!!.filter { it.name.startsWith("hourglass.key.unusable-") }

    @Test
    fun makesAKeyOnceAndUnlocksTheSameKeyAfterARestart() {
        val first = KeystoreDataKey(keyFile) { lock }.get()
        assertEquals(32, first.encoded.size)
        val afterRestart = KeystoreDataKey(keyFile) { lock }.get()
        assertArrayEquals(first.encoded, afterRestart.encoded)
    }

    @Test
    fun theStoredKeyIsLockedNotReadable() {
        val key = KeystoreDataKey(keyFile) { lock }.get()
        val stored = keyFile.readBytes().toList()
        assertTrue(stored.windowed(key.encoded.size).none { it == key.encoded.toList() })
    }

    @Test
    fun dataSavedBeforeARestartOpensAfterIt() {
        val stored = AesGcmCodec(KeystoreDataKey(keyFile) { lock }::get).encode("Spanish".toByteArray())
        val reopened = AesGcmCodec(KeystoreDataKey(keyFile) { lock }::get)
        assertEquals("Spanish", String(reopened.decode(stored)))
    }

    @Test
    fun whenTheLockNoLongerFitsANewKeyIsMadeAndTheOldOneKept() {
        val first = KeystoreDataKey(keyFile) { lock }.get()
        val stored = keyFile.readBytes()
        // The phone's key storage was reset: the old lock is gone and a new one is made.
        val second = KeystoreDataKey(keyFile) { newAesKey() }.get()
        assertFalse(first.encoded.contentEquals(second.encoded))
        assertArrayEquals(stored, setAside().single().readBytes())
    }

    @Test
    fun aDamagedKeyFileIsSetAside() {
        keyFile.writeBytes(byteArrayOf(12, 1, 2, 3))
        assertEquals(32, KeystoreDataKey(keyFile) { lock }.get().encoded.size)
        assertEquals(1, setAside().size)
    }

    @Test
    fun ifTheKeystoreDoesntAnswerNothingIsChanged() {
        KeystoreDataKey(keyFile) { lock }.get()
        val stored = keyFile.readBytes()
        val down = KeystoreDataKey(keyFile) { throw ProviderException("Keystore not answering") }
        assertThrows(KeyUnavailableException::class.java) { down.get() }
        assertArrayEquals("the stored key is untouched", stored, keyFile.readBytes())
        assertTrue("nothing set aside", setAside().isEmpty())
    }

    @Test
    fun aBriefKeystoreHiccupIsRetried() {
        val first = KeystoreDataKey(keyFile) { lock }.get()
        var calls = 0
        val flaky = KeystoreDataKey(keyFile) { if (calls++ == 0) throw ProviderException("busy") else lock }
        assertArrayEquals(first.encoded, flaky.get().encoded)
    }
}
