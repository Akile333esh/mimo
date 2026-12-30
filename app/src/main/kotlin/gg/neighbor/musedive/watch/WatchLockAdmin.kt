package gg.neighbor.musedive.watch

import android.app.admin.DeviceAdminReceiver
import android.content.Context
import android.content.Intent

class WatchLockAdmin : DeviceAdminReceiver() {
    override fun onDisabled(context: Context, intent: Intent) {
        WatchAuthorization(context).revoke()
    }
}
