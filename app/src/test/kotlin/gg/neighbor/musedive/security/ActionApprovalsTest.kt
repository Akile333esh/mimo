package gg.neighbor.musedive.security

import android.app.Notification
import android.app.NotificationManager
import android.app.Application
import gg.neighbor.musedive.core.command.ActionReview
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class ActionApprovalsTest {
    private val context = RuntimeEnvironment.getApplication()
    private val manager = context.getSystemService(NotificationManager::class.java)
    private val approvals = ActionApprovals(context)
    private val review = ActionReview("phone.type", "com.example.app", "private message")

    @Test fun notificationCarriesOnlyAnOpaqueLocalRequestAndResolvesOnce() = runTest {
        val job = async { approvals.request(review) }
        testScheduler.runCurrent()
        val notification = manager.activeNotifications.single().notification
        val intent = shadowOf(notification.contentIntent).savedIntent
        val id = intent.data?.schemeSpecificPart
        assertEquals(ApprovalActivity::class.java.name, intent.component?.className)
        assertEquals(Notification.VISIBILITY_SECRET, notification.visibility)
        assertFalse(notification.extras.toString().contains(review.details))
        assertNull(approvals.pending("different-id"))
        assertFalse(approvals.request(review))
        val pending = checkNotNull(approvals.pending(id))
        assertTrue(pending.answer.complete(true))
        assertTrue(job.await())
        assertNull(approvals.pending(id))
        assertFalse(pending.answer.complete(true))
        assertTrue(manager.activeNotifications.isEmpty())
    }

    @Test fun cancellationRemovesTheNotificationAndInvalidatesApproval() = runTest {
        val job = async { approvals.request(review) }
        testScheduler.runCurrent()
        val open = manager.activeNotifications.single().notification.contentIntent
        val id = shadowOf(open).savedIntent.data?.schemeSpecificPart
        job.cancelAndJoin()
        assertNull(approvals.pending(id))
        assertTrue(manager.activeNotifications.isEmpty())
    }
}
