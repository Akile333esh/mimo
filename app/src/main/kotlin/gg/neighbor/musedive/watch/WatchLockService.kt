package gg.neighbor.musedive.watch

import android.app.KeyguardManager
import android.os.SystemClock
import com.google.android.gms.tasks.Task
import com.google.android.gms.tasks.Tasks
import com.google.android.gms.wearable.CapabilityClient
import com.google.android.gms.wearable.Wearable
import com.google.android.gms.wearable.WearableListenerService
import gg.neighbor.musedive.watch.WatchAuthorization.Companion.challenge
import gg.neighbor.musedive.watch.WatchAuthorization.Companion.monitor
import gg.neighbor.musedive.watch.WatchLockProtocol.Reply
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asExecutor

/** Google Play services authenticates Data Layer peers by app ID and signing certificate. */
class WatchLockService : WearableListenerService() {
    override fun onRequest(nodeId: String, path: String, request: ByteArray): Task<ByteArray>? {
        val expectedSize = when (path) {
            WatchLockProtocol.PREPARE, WatchLockProtocol.STATUS -> 0
            WatchLockProtocol.LOCK -> WatchLockProtocol.CHALLENGE_BYTES
            else -> return null
        }
        if (request.size != expectedSize) return Tasks.forResult(Reply.UNCONFIRMED.bytes())
        val authorization = WatchAuthorization(this)
        if (authorization.nodeId != nodeId) return Tasks.forResult(Reply.UNAPPROVED.bytes())

        return Wearable.getCapabilityClient(this)
            .getCapability(WatchLockProtocol.WATCH, CapabilityClient.FILTER_REACHABLE)
            .continueWith(Dispatchers.IO.asExecutor()) { task ->
                val nearby = task.isSuccessful && task.result.nodes.any { it.id == nodeId && it.isNearby }
                if (!nearby) Reply.UNCONFIRMED.bytes()
                else handleNearby(authorization, nodeId, path, request)
            }
    }

    private fun handleNearby(
        authorization: WatchAuthorization,
        nodeId: String,
        path: String,
        request: ByteArray,
    ): ByteArray {
        val keyguard = getSystemService(KeyguardManager::class.java)
        synchronized(monitor) {
            if (authorization.nodeId != nodeId) return Reply.UNAPPROVED.bytes()
            if (!authorization.policies.isAdminActive(authorization.admin)) return Reply.ADMIN_REQUIRED.bytes()
            if (!keyguard.isDeviceSecure) return Reply.CREDENTIAL_REQUIRED.bytes()
            if (path == WatchLockProtocol.STATUS) {
                return (if (keyguard.isDeviceLocked) Reply.LOCKED else Reply.UNLOCKED).bytes()
            }
            if (path == WatchLockProtocol.PREPARE) return challenge.issue(nodeId)
            if (!challenge.consume(nodeId, request)) return Reply.UNCONFIRMED.bytes()
            try {
                if (!keyguard.isDeviceLocked) authorization.policies.lockNow()
            } catch (_: SecurityException) {
                return Reply.ADMIN_REQUIRED.bytes()
            }
        }
        // lockNow() can return before the keyguard reflects the transition.
        repeat(20) {
            if (keyguard.isDeviceLocked) return Reply.LOCKED.bytes()
            SystemClock.sleep(50)
        }
        return Reply.UNCONFIRMED.bytes()
    }
}
