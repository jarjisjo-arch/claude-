package app.hourglass.data

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.File
import java.io.FileOutputStream
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/** The phone's secure key storage didn't answer, so the data key couldn't be unlocked right now. */
class KeyUnavailableException(cause: Throwable) : Exception("Couldn't unlock the data key", cause)

/**
 * The key that encrypts Hourglass's data. It is a random 256-bit key, stored only after being
 * locked ("wrapped") by a second key that lives in the Android Keystore: that one can't be copied
 * out of the phone, so neither can the data key. Unlocking happens once, when the data is first
 * read or written; after that, encrypting each save is fast.
 */
class KeystoreDataKey(
    private val wrappedKeyFile: File,
    /** The key that locks the data key: on a phone, one kept in the Android Keystore. Tests pass their own. */
    private val lockKey: () -> SecretKey = { androidKeystoreKey() },
) {
    @Volatile private var dataKey: SecretKey? = null

    /** The data key. Throws [KeyUnavailableException] if the Keystore can't be used right now. */
    fun get(): SecretKey = dataKey ?: synchronized(this) {
        dataKey ?: unlock().also { dataKey = it }
    }

    /** A Keystore that's busy (for example right after the phone starts) usually answers on a retry. */
    private fun unlock(): SecretKey {
        var failure: Exception? = null
        for (attempt in 1..ATTEMPTS) {
            try {
                return loadOrCreate()
            } catch (e: Exception) {
                failure = e
                if (attempt < ATTEMPTS) Thread.sleep(RETRY_PAUSE_MS)
            }
        }
        throw KeyUnavailableException(failure!!)
    }

    private fun loadOrCreate(): SecretKey {
        val lock = lockKey()
        if (wrappedKeyFile.exists()) {
            val stored = wrappedKeyFile.readBytes()
            val ivLength = stored.firstOrNull()?.toInt() ?: 0
            if (ivLength in 12..16 && stored.size == 1 + ivLength + WRAPPED_BYTES) {
                try {
                    val cipher = Cipher.getInstance(TRANSFORMATION)
                    cipher.init(Cipher.DECRYPT_MODE, lock, GCMParameterSpec(TAG_BITS, stored, 1, ivLength))
                    return SecretKeySpec(cipher.doFinal(stored, 1 + ivLength, WRAPPED_BYTES), "AES")
                } catch (_: AEADBadTagException) {
                    // The lock no longer fits: handled below.
                }
            }
            // The lock no longer fits (the phone's key storage was reset) or the file is damaged, so
            // this key can never be opened again. Set it aside and start a new one. Any other error
            // (the Keystore not answering) is thrown, retried, and leaves everything as it was.
            wrappedKeyFile.renameTo(File(wrappedKeyFile.path + ".unusable-" + System.currentTimeMillis()))
        }
        val raw = ByteArray(KEY_BYTES).also(SecureRandom()::nextBytes)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, lock) // the Keystore picks the IV
        val wrapped = cipher.doFinal(raw)
        val iv = cipher.iv
        writeAtomically(byteArrayOf(iv.size.toByte()) + iv + wrapped)
        return SecretKeySpec(raw, "AES")
    }

    private fun writeAtomically(bytes: ByteArray) {
        wrappedKeyFile.parentFile?.mkdirs()
        val tmp = File(wrappedKeyFile.path + ".tmp")
        FileOutputStream(tmp).use {
            it.write(bytes)
            it.fd.sync()
        }
        try {
            Files.move(tmp.toPath(), wrappedKeyFile.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(tmp.toPath(), wrappedKeyFile.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
    }

    private companion object {
        /** Gets, or creates the first time, the lock key. It can be used on this phone but never copied out. */
        fun androidKeystoreKey(): SecretKey {
            val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            (keyStore.getKey(ALIAS, null) as? SecretKey)?.let { return it }
            val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
            generator.init(
                KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build(),
            )
            return generator.generateKey()
        }

        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val ALIAS = "hourglass.data-key-lock"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val TAG_BITS = 128
        const val KEY_BYTES = 32
        const val WRAPPED_BYTES = KEY_BYTES + TAG_BITS / 8
        const val ATTEMPTS = 3
        const val RETRY_PAUSE_MS = 200L
    }
}
