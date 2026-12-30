package gg.neighbor.musedive.security

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import gg.neighbor.musedive.R
import gg.neighbor.musedive.core.command.ActionApproval
import gg.neighbor.musedive.core.command.ActionReview
import java.util.UUID
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CompletableDeferred

/** Only the local review UI can complete a live request. Approval state stays in memory. */
class ActionApprovals(private val context: Context) : ActionApproval {
    class Pending(val id: UUID, val review: ActionReview) {
        val answer = CompletableDeferred<Boolean>()
    }

    private val current = AtomicReference<Pending?>()

    fun pending(id: String?): Pending? = current.get()?.takeIf { it.id.toString() == id }

    override suspend fun request(review: ActionReview): Boolean {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL,
            context.getString(R.string.security_approval_channel), NotificationManager.IMPORTANCE_HIGH))
        if (!manager.areNotificationsEnabled() || manager.getNotificationChannel(CHANNEL)?.importance == NotificationManager.IMPORTANCE_NONE) {
            return false
        }
        val pending = Pending(UUID.randomUUID(), review)
        if (!current.compareAndSet(null, pending)) return false
        val intent = Intent(context, ApprovalActivity::class.java).setData(Uri.parse("mimo-review:" + pending.id))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_MULTIPLE_TASK)
        val open = PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_ONE_SHOT)
        val notification = Notification.Builder(context, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_dialog_alert)
            .setContentTitle(context.getString(R.string.security_review_title))
            .setContentText(context.getString(R.string.security_review_notice))
            .setVisibility(Notification.VISIBILITY_SECRET)
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        try {
            manager.notify(NOTIFICATION, notification)
            return pending.answer.await()
        } finally {
            open.cancel()
            manager.cancel(NOTIFICATION)
            current.compareAndSet(pending, null)
            pending.answer.cancel()
        }
    }

    private companion object {
        const val CHANNEL = "mimo_action_approval"
        const val NOTIFICATION = 4107
    }
}
