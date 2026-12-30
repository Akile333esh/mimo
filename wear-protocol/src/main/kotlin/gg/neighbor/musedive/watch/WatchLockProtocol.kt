package gg.neighbor.musedive.watch

import java.security.MessageDigest
import java.util.UUID

object WatchLockProtocol {
    const val PHONE = "mimo_lock_phone_v1"
    const val WATCH = "mimo_lock_watch_v1"
    private const val PREFIX = "/mimo/lock/v1/"
    const val STATUS = PREFIX + "status"
    const val PREPARE = PREFIX + "prepare"
    const val LOCK = PREFIX + "commit"
    const val CHALLENGE_BYTES = 36
    const val CHALLENGE_TTL_MS = 12_000L

    enum class Reply {
        LOCKED, UNLOCKED, UNAPPROVED, ADMIN_REQUIRED, CREDENTIAL_REQUIRED, UNCONFIRMED;

        fun bytes() = name.encodeToByteArray()

        companion object {
            fun parse(bytes: ByteArray): Reply? = entries.firstOrNull { bytes.contentEquals(it.bytes()) }
        }
    }
}

/** Only one watch is authorized. A fresh prepare replaces any outstanding lock challenge. */
class LockChallenge(private val elapsedMillis: () -> Long) {
    private data class Pending(val nodeId: String, val token: ByteArray, val expires: Long)

    private var pending: Pending? = null

    @Synchronized
    fun issue(nodeId: String): ByteArray {
        val token = UUID.randomUUID().toString().encodeToByteArray()
        pending = Pending(nodeId, token, elapsedMillis() + WatchLockProtocol.CHALLENGE_TTL_MS)
        return token.copyOf()
    }

    @Synchronized
    fun consume(nodeId: String, token: ByteArray): Boolean {
        val active = pending ?: return false
        if (active.nodeId != nodeId || elapsedMillis() >= active.expires || !MessageDigest.isEqual(active.token, token)) {
            return false
        }
        pending = null
        return true
    }

    @Synchronized
    fun clear() {
        pending = null
    }
}
