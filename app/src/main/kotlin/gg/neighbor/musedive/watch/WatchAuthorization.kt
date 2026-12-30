package gg.neighbor.musedive.watch

import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.os.SystemClock
import com.google.android.gms.wearable.Node

internal class WatchAuthorization(context: Context) {
    val admin = ComponentName(context, WatchLockAdmin::class.java)
    val policies: DevicePolicyManager = context.getSystemService(DevicePolicyManager::class.java)
    private val prefs = context.getSharedPreferences("mimo_watch", Context.MODE_PRIVATE)
    val nodeId: String? get() = prefs.getString("node", null)
    val watchName: String? get() = prefs.getString("name", null)

    fun approve(node: Node) = synchronized(monitor) {
        challenge.clear()
        prefs.edit().putString("node", node.id).putString("name", node.displayName).apply()
    }

    fun revoke() = synchronized(monitor) {
        challenge.clear()
        prefs.edit().clear().apply()
    }

    companion object {
        val monitor = Any()
        val challenge = LockChallenge(SystemClock::elapsedRealtime)
    }
}
