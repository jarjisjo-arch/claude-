package app.hourglass

import app.hourglass.data.AesGcmCodec
import app.hourglass.data.DataCodec
import javax.crypto.spec.SecretKeySpec

/** The real app, except that the data key is fixed: Robolectric has no Android Keystore. */
class TestHourglassApp : HourglassApp() {
    override fun dataCodec(): DataCodec = AesGcmCodec { TEST_KEY }

    companion object {
        val TEST_KEY = SecretKeySpec(ByteArray(32) { it.toByte() }, "AES")
    }
}
