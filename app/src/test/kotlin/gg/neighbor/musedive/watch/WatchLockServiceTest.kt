package gg.neighbor.musedive.watch

import gg.neighbor.musedive.watch.WatchLockProtocol.Reply
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class WatchLockServiceTest {
    @Test
    fun unapprovedNodeCannotReadStatusOrPrepareToLock() {
        val service = Robolectric.buildService(WatchLockService::class.java).create().get()
        for (path in listOf(WatchLockProtocol.STATUS, WatchLockProtocol.PREPARE)) {
            assertArrayEquals(Reply.UNAPPROVED.bytes(), service.onRequest("unapproved", path, byteArrayOf())!!.result)
        }
    }

    @Test
    fun rejectsUnknownCommandsAndMalformedLockRequests() {
        val service = Robolectric.buildService(WatchLockService::class.java).create().get()
        assertNull(service.onRequest("unapproved", "/mimo/lock/v1/unlock", byteArrayOf()))
        assertArrayEquals(Reply.UNCONFIRMED.bytes(),
            service.onRequest("unapproved", WatchLockProtocol.LOCK, byteArrayOf(1))!!.result)
    }
}
