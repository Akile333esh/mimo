package gg.neighbor.musedive.core.command

/** Recheck live policy at delivery, including between operations in a composite command. */
internal class GuardedPhone(
    private val device: PhoneActions,
    private val owner: () -> OwnerPolicy,
) : PhoneActions by device {
    private var approvedWindow: Pair<String, Int?>? = null

    fun restrictTo(snapshot: ScreenSnapshot) {
        approvedWindow = checkNotNull(snapshot.packageName) to snapshot.windowId
    }

    fun clearApproval() {
        approvedWindow = null
    }

    private fun allowed(leaving: Boolean = false): Boolean {
        val policy = owner()
        val active = device.activePackage()
        return device.readiness().accessibility && !device.isDeviceLocked() && !policy.paused &&
            (leaving || (active != null && approvedWindow == (active to device.activeWindowId()) &&
                !policy.blocksScreen(active, device.visiblePackages())))
    }

    override suspend fun tap(x: Double, y: Double, kind: TapKind, target: ScreenItem?) =
        if (allowed() && target?.password != true && (target?.app == null || target.app == device.activePackage())) {
            device.tap(x, y, kind, target)
        } else null

    override suspend fun swipe(fromX: Double, fromY: Double, toX: Double, toY: Double, durationMs: Long) =
        allowed() && device.swipe(fromX, fromY, toX, toY, durationMs)

    override suspend fun global(action: GlobalAction) =
        action != GlobalAction.TAKE_SCREENSHOT &&
            allowed(leaving = action == GlobalAction.HOME || action == GlobalAction.BACK) && device.global(action)

    override suspend fun scroll(forward: Boolean) = allowed() && device.scroll(forward)

    override suspend fun launch(app: LauncherApp) =
        allowed(leaving = true) && !owner().blocksScreen(app.packageName, emptySet()) && device.launch(app)

    override suspend fun setText(field: TextField, value: String, caret: Int) =
        allowed() && !field.password && device.setText(field, value, caret)

    override suspend fun paste(field: TextField, text: String, replaceAll: Boolean) =
        allowed() && !field.password && device.paste(field, text, replaceAll)

    override suspend fun imeCommit(field: TextField, text: String, replaceAll: Boolean) =
        allowed() && !field.password && device.imeCommit(field, text, replaceAll)

    override suspend fun enter(field: TextField) = if (allowed() && !field.password) device.enter(field) else null

    override suspend fun key(action: KeyAction, field: TextField?) =
        if (action !is KeyAction.Global && allowed() && field?.password != true) device.key(action, field) else null
}
