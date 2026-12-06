package app.hourglass.data

import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Turns the saved data into the bytes written to storage, and back. */
interface DataCodec {
    fun encode(plain: ByteArray): ByteArray

    /** Also accepts the plain JSON that versions before encryption wrote, so it can be migrated. */
    fun decode(stored: ByteArray): ByteArray

    /** True when [stored] is in this codec's (encrypted) format rather than old plain JSON. */
    fun isEncoded(stored: ByteArray): Boolean
}

/**
 * AES-256-GCM: encrypts and detects any change to the file. The format is
 * "HGE1" + IV length (1 byte) + IV + ciphertext with its 16-byte tag.
 */
class AesGcmCodec(private val key: () -> SecretKey) : DataCodec {
    private val random = SecureRandom()

    override fun encode(plain: ByteArray): ByteArray {
        val iv = ByteArray(IV_BYTES).also(random::nextBytes)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key(), GCMParameterSpec(TAG_BITS, iv))
        return MAGIC + byteArrayOf(iv.size.toByte()) + iv + cipher.doFinal(plain)
    }

    override fun decode(stored: ByteArray): ByteArray {
        if (!isEncoded(stored)) return stored // plain JSON from an older version
        val ivLength = stored[MAGIC.size].toInt()
        val ivStart = MAGIC.size + 1
        require(ivLength in 12..16 && stored.size > ivStart + ivLength) { "Damaged data file" }
        val iv = stored.copyOfRange(ivStart, ivStart + ivLength)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(TAG_BITS, iv))
        return cipher.doFinal(stored, ivStart + ivLength, stored.size - ivStart - ivLength)
    }

    override fun isEncoded(stored: ByteArray): Boolean =
        stored.size > MAGIC.size && stored.copyOfRange(0, MAGIC.size).contentEquals(MAGIC)

    private companion object {
        val MAGIC = "HGE1".toByteArray()
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_BYTES = 12
        const val TAG_BITS = 128
    }
}
