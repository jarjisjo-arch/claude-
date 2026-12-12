package app.hourglass

import app.hourglass.data.AesGcmCodec
import app.hourglass.data.DataCodec
import app.hourglass.focus.BlockingGaps
import app.hourglass.focus.FocusService
import app.hourglass.ui.MainActivity
import javax.crypto.spec.SecretKeySpec

/**
 * The real app, except that the data key is fixed: Robolectric has no Android Keystore. Each test
 * starts like a new process: what app blocking keeps in memory starts empty, on the real clock.
 */
class TestHourglassApp : HourglassApp() {
    override fun onCreate() {
        BlockingGaps.reset()
        FocusService.clock = System::currentTimeMillis
        MainActivity.inFront = false // a test that opened the app may have left it open
        super.onCreate()
    }

    override fun dataCodec(): DataCodec = AesGcmCodec { TEST_KEY }

    companion object {
        val TEST_KEY = SecretKeySpec(ByteArray(32) { it.toByte() }, "AES")
    }
}
