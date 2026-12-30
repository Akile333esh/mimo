package gg.neighbor.musedive.security

import android.app.AlertDialog
import android.os.Build
import android.os.Bundle
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import androidx.activity.ComponentActivity
import gg.neighbor.musedive.R
import gg.neighbor.musedive.museDive
import kotlinx.coroutines.DisposableHandle

class ApprovalActivity : ComponentActivity() {
    private var pending: ActionApprovals.Pending? = null
    private var closeWhenExpired: DisposableHandle? = null
    private var dialog: AlertDialog? = null
    private var approved = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val request = museDive.approvals.pending(intent.data?.schemeSpecificPart)
        if (request == null || isAutomationLocked()) {
            finish()
            return
        }
        pending = request
        val review = request.review
        val message = getString(R.string.security_approval_details, review.provider, review.action,
            review.targetPackage, visible(review.details))
        dialog = AlertDialog.Builder(this)
            .setTitle(R.string.security_review_title)
            .setMessage(message)
            .setPositiveButton(R.string.security_approve) { _, _ -> approved = true }
            .setNegativeButton(R.string.security_deny, null)
            .create().also { prompt ->
                prompt.setOnDismissListener { finish() }
                prompt.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                if (Build.VERSION.SDK_INT >= 31) prompt.window?.setHideOverlayWindows(true)
                prompt.show()
                val allow = prompt.getButton(AlertDialog.BUTTON_POSITIVE)
                allow.filterTouchesWhenObscured = true
                allow.setOnTouchListener { _, event ->
                    event.flags and MotionEvent.FLAG_WINDOW_IS_PARTIALLY_OBSCURED != 0
                }
                if (Build.VERSION.SDK_INT >= 34) {
                    prompt.window?.decorView?.setAccessibilityDataSensitive(View.ACCESSIBILITY_DATA_SENSITIVE_YES)
                    allow.setAccessibilityDataSensitive(View.ACCESSIBILITY_DATA_SENSITIVE_YES)
                }
            }
        closeWhenExpired = request.answer.invokeOnCompletion { runOnUiThread { if (!isFinishing) finish() } }
    }

    override fun onDestroy() {
        closeWhenExpired?.dispose()
        dialog?.setOnDismissListener(null)
        dialog?.dismiss()
        if (isFinishing) pending?.answer?.complete(approved && !isAutomationLocked())
        super.onDestroy()
    }

    private fun visible(text: String): String = buildString {
        for (char in text) {
            if (Character.getType(char) == Character.FORMAT.toInt()) append("\\u%04x".format(char.code))
            else append(char)
        }
    }
}
