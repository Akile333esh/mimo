package gg.neighbor.musedive.security

import android.app.KeyguardManager
import android.content.Context
import android.os.PowerManager

internal fun Context.isAutomationLocked(): Boolean {
    val keyguard = getSystemService(KeyguardManager::class.java)
    return keyguard.isDeviceLocked || keyguard.isKeyguardLocked ||
        !getSystemService(PowerManager::class.java).isInteractive
}
