package gg.neighbor.musedive.watch

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LockChallengeTest {
    private var elapsed = 100L
    private val challenge = LockChallenge { elapsed }

    @Test
    fun acceptsOneRequestFromTheIssuingNode() {
        val token = challenge.issue("approved-watch")
        assertEquals(WatchLockProtocol.CHALLENGE_BYTES, token.size)
        assertFalse(challenge.consume("other-watch", token))
        assertFalse(challenge.consume("approved-watch", ByteArray(token.size)))
        assertTrue(challenge.consume("approved-watch", token))
        assertFalse(challenge.consume("approved-watch", token))
    }

    @Test
    fun rejectsExpiredAndReplacedChallenges() {
        val expired = challenge.issue("watch")
        elapsed += WatchLockProtocol.CHALLENGE_TTL_MS
        assertFalse(challenge.consume("watch", expired))
        val replaced = challenge.issue("watch")
        val current = challenge.issue("watch")
        assertFalse(challenge.consume("watch", replaced))
        assertTrue(challenge.consume("watch", current))
    }

    @Test
    fun revocationInvalidatesPendingChallenge() {
        val token = challenge.issue("watch")
        challenge.clear()
        assertFalse(challenge.consume("watch", token))
    }

    @Test
    fun validatesReplyExactly() {
        val locked = WatchLockProtocol.Reply.LOCKED
        assertEquals(locked, WatchLockProtocol.Reply.parse(locked.bytes()))
        assertNull(WatchLockProtocol.Reply.parse("LOCKED: true".encodeToByteArray()))
    }
}
