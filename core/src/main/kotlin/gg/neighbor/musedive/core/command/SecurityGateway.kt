package gg.neighbor.musedive.core.command

import gg.neighbor.musedive.core.link.GadgetTools
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** An exact, one-time review. The caller cannot supply an approval or change its parameters. */
data class ActionReview(
    val action: String,
    val targetPackage: String,
    val details: String,
    val provider: String = "Muse",
)

fun interface ActionApproval {
    suspend fun request(review: ActionReview): Boolean

    companion object {
        val Deny = ActionApproval { false }
    }
}

/** The device-side policy for inbound commands, independent of the provider transport. */
internal class SecurityGateway(
    private val phone: PhoneActions,
    private val clock: Clock,
    private val owner: () -> OwnerPolicy,
    private val approval: ActionApproval,
) {
    fun validate(command: String, params: JsonObject): String? {
        val tool = GadgetTools.commands[command]?.jsonObject ?: return "unknown command: ${command.take(80)}"
        val required = tool.getValue("required").jsonObject
        val fields = required + tool.getValue("optional").jsonObject
        if (!params.keys.containsAll(required.keys)) return "missing required command parameters"
        if (params.any { (name, value) ->
            val type = fields[name]?.jsonObject?.get("type")?.jsonPrimitive?.content
            val primitive = value as? JsonPrimitive
            primitive == null || !valid(primitive, type)
        }) return "invalid command parameters"
        val p = Params(params)
        val x = p.number("x")
        val y = p.number("y")
        return when (command) {
            "phone.tap" -> if (p.label() == null && (x == null || y == null)) "phone.tap requires x and y, or label" else null
            "phone.type" -> if (p.label() == null && ((x == null) != (y == null))) "phone.type needs both x and y, or a label" else null
            "phone.swipe" -> if (p.string("direction") == null &&
                listOf("from_x", "from_y", "to_x", "to_y").any { p.number(it) == null }) {
                "phone.swipe requires direction or coordinates"
            } else null
            "phone.key" -> if (p.string("key")?.let(KeyMap::resolve) == KeyAction.Global(GlobalAction.TAKE_SCREENSHOT)) {
                "system screenshot shortcut disabled"
            } else null
            else -> null
        }
    }

    private fun valid(value: JsonPrimitive, type: String?): Boolean = when (type) {
        "string" -> value.isString && value.content.length <= 4096
        "number" -> !value.isString && value.doubleOrNull?.isFinite() == true
        "integer" -> !value.isString && (value.intOrNull != null || value.doubleOrNull?.let {
            it >= Int.MIN_VALUE && it <= Int.MAX_VALUE && it == it.toInt().toDouble()
        } == true)
        "boolean" -> !value.isString && value.booleanOrNull != null
        else -> false
    }

    fun blocked(command: String): String? {
        if (!phone.readiness().accessibility) return PhoneDispatcher.NOT_READY
        if (phone.isDeviceLocked()) return "device locked"
        val policy = owner()
        if (policy.paused) return "paused by the owner"
        val exits = command == "phone.home" || command == "phone.back" || command == "phone.open"
        if (!exits && policy.blocksScreen(phone.activePackage(), phone.visiblePackages())) return ActionCommands.BLOCKED
        return null
    }

    fun requiresApproval(command: String, params: Params): Boolean = when (command) {
        "phone.tap", "phone.type", "phone.swipe" -> true
        "phone.key" -> when (val action = params.string("key")?.let(KeyMap::resolve)) {
            null -> false
            is KeyAction.Global -> action.action !in setOf(GlobalAction.HOME, GlobalAction.BACK)
            else -> true
        }
        else -> false
    }

    suspend fun authorize(action: String, details: String, bind: (ScreenSnapshot) -> Unit): String? {
        blocked(action)?.let { return it }
        val before = target() ?: return "approval target unavailable"
        if (before.sensitive || before.items.any { it.password }) return "credential screen blocked"
        val approved = withTimeoutOrNull(25_000) {
            approval.request(ActionReview(action, before.packageName!!, details))
        } ?: return "approval expired"
        if (!approved) return "approval denied"

        // The review activity closes before this runs. Wait for Android to restore the original window.
        val until = clock.nowMs() + 2_000
        do {
            if (owner().paused || phone.isDeviceLocked()) return "approval context changed"
            if (target() == before) {
                bind(before)
                return null
            }
            clock.sleep(100)
        } while (clock.nowMs() < until)
        return "approval context changed"
    }

    private suspend fun target(): ScreenSnapshot? {
        if (!phone.readiness().accessibility || phone.isDeviceLocked() || owner().paused) return null
        val active = phone.activePackage() ?: return null
        val policy = owner()
        if (policy.blocksScreen(active, phone.visiblePackages())) return null
        val snap = phone.snapshot()?.takeIf { it.packageName == active } ?: return null
        if ((snap.visiblePackages - active - policy.protectedActivePackages).isNotEmpty()) return null
        if (owner().blocksScreen(active, snap.visiblePackages) || phone.activePackage() != active) return null
        return snap.copy(items = snap.items.map { it.copy(ref = null) })
    }
}
