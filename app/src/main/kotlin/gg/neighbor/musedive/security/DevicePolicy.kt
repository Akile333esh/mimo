package gg.neighbor.musedive.security

import android.content.Context
import gg.neighbor.musedive.core.command.OwnerPolicy
import gg.neighbor.musedive.museDive

/** The same device boundaries apply to every AI provider. */
internal fun Context.ownerDevicePolicy(): OwnerPolicy {
    val app = museDive
    val policy = app.prefs.policy.value
    return policy.copy(
        paused = policy.paused || !app.prefs.agreed.value,
        blockedPackages = policy.blockedPackages + setOf(packageName, "jp.ne.paypay.android.app", "com.android.settings",
            "com.android.permissioncontroller", "com.google.android.permissioncontroller",
            "com.android.packageinstaller", "com.google.android.packageinstaller",
            "com.samsung.android.packageinstaller"),
        protectedActivePackages = setOf("com.android.systemui"),
    )
}
