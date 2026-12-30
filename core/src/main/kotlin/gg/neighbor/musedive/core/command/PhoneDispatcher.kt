// Copyright 2026 notef
// SPDX-License-Identifier: Apache-2.0

package gg.neighbor.musedive.core.command

import gg.neighbor.musedive.core.command.ActionResults.Companion.fail
import gg.neighbor.musedive.core.link.GadgetTools
import gg.neighbor.musedive.core.plan.PlanExecutor
import gg.neighbor.musedive.core.plan.PlanText
import gg.neighbor.musedive.core.plan.PilotPlan
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonPrimitive

/** Told when Muse starts and ends a command, for the working and finished cues. */
interface CommandListener {
    fun started(command: String) {}
    fun finished(command: String, ok: Boolean) {}

    object None : CommandListener
}

/**
 * Carries out Muse's `phone.*`, `camera.capture` and `device.health` calls on [phone], one at a time in arrival
 * order, and answers with the iPhone's result shapes. `device.guide` is answered by the session itself.
 */
class PhoneDispatcher(
    phone: PhoneActions,
    private val clock: Clock,
    private val owner: () -> OwnerPolicy = { OwnerPolicy() },
    museConnected: () -> Boolean = { true },
    upload: suspend (ByteArray) -> String? = { null },
    private val listener: CommandListener = CommandListener.None,
    val trace: CommandTrace = CommandTrace(),
    approval: ActionApproval = ActionApproval.Deny,
) {
    private val gate = CommandGate()
    private val device = GuardedPhone(phone, owner)
    private val security = SecurityGateway(phone, clock, owner, approval)
    private val results = ActionResults(device, clock, owner)
    private val actions = ActionCommands(device, clock, results, owner)
    private val typing = TypeCommand(device, clock, results, actions)
    private val screens = ScreenCommands(device, results, owner, museConnected, upload)
    private val lifecycle = Any()
    private var running: Deferred<JsonObject>? = null
    private var generation = 0L

    suspend fun handle(command: String, params: JsonObject): JsonObject {
        security.validate(command, params)?.let { return fail(it) }
        if (command == "device.health") return screens.health()
        val arrived = clock.nowMs()
        val timeout = GadgetTools.timeoutSeconds(command)
        val (ticket, acceptedGeneration) = synchronized(lifecycle) {
            gate.reserve(CommandLimits.queueLimitMs(timeout, command)) to generation
        }
        listener.started(command)
        if (!gate.enter(ticket)) {
            return done(command, arrived, fail("another phone action is still running (queue timeout)"))
        }
        val result = try {
            stoppable(acceptedGeneration) {
                val p = Params(params)
                val remaining = (timeout?.times(1000)?.toLong() ?: 30_000) - (clock.nowMs() - arrived)
                withTimeoutOrNull(remaining) {
                    val refusal = security.blocked(command) ?: if (security.requiresApproval(command, p)) {
                        security.authorize(command, params.toString(), device::restrictTo)
                    } else null
                    if (refusal != null) fail(refusal) else perform(command, p, arrived)
                } ?: fail("command expired")
            }
        } finally {
            device.clearApproval()
            gate.leave()
        }
        return done(command, arrived, result)
    }

    /** The owner pressed Stop: the running command ends and the waiting ones are dropped. */
    fun stopAll(): Unit = synchronized(lifecycle) {
        generation++
        gate.expireAll()
        running?.cancel()
    }

    /** Muse went away: what waits in line would run for no one. */
    fun museGone() = stopAll()

    private fun done(command: String, arrived: Long, result: JsonObject): JsonObject {
        val ok = result["ok"]?.jsonPrimitive?.boolean == true
        val error = (result["error"] as? JsonPrimitive)?.content
        trace.note(CommandTrace.Entry(command, ok, CommandTrace.code(if (ok) null else error), clock.nowMs() - arrived, arrived))
        listener.finished(command, ok)
        return result
    }

    private suspend fun stoppable(acceptedGeneration: Long, work: suspend () -> JsonObject): JsonObject = coroutineScope {
        val job = synchronized(lifecycle) {
            if (acceptedGeneration != generation) null
            else async(start = CoroutineStart.LAZY) { work() }.also { running = it }
        } ?: return@coroutineScope fail("stopped by the owner")
        try {
            job.await()
        } catch (e: CancellationException) {
            if (!currentCoroutineContext().isActive || synchronized(lifecycle) { acceptedGeneration == generation }) throw e
            fail("stopped by the owner")
        } finally {
            synchronized(lifecycle) { running = null }
        }
    }

    private suspend fun perform(command: String, p: Params, arrived: Long): JsonObject = when (command) {
        "phone.screen" -> screens.screen(p)
        "camera.capture" -> screens.capture(p)
        "phone.tap" -> actions.tap(p)
        "phone.type" -> typing.run(p)
        "phone.key" -> actions.key(p)
        "phone.swipe" -> actions.swipe(p)
        "phone.back" -> actions.back()
        "phone.home" -> actions.home()
        "phone.open" -> actions.open(p)
        "phone.run" -> runPlan(p, arrived)
        else -> fail("unknown command: $command")
    }

    private suspend fun runPlan(p: Params, arrived: Long): JsonObject {
        val text = p.string("plan") ?: return fail("phone.run requires plan")
        val plan = try {
            PlanText.parse(text)
        } catch (e: PlanText.ParseError) {
            return fail("invalid plan: ${e.message}")
        }
        val limit = CommandLimits.planLimitMs(GadgetTools.timeoutSeconds("phone.run") ?: 120.0, clock.nowMs() - arrived)
        val start = clock.nowMs()
        val executor = PlanExecutor(device, clock, owner, approveStep = { step ->
            security.authorize("phone.run step", PlanText.render(PilotPlan(listOf(step))), device::restrictTo) == null
        })
        val report = try {
            executor.run(plan, start + limit)
        } catch (e: CancellationException) {
            executor.cancel()
            throw e
        }
        val fields = mapOf(
            "outcome" to JsonPrimitive(report.outcome.wire),
            "reason" to JsonPrimitive(report.reason.wire),
            "failed_step" to (report.failedStep?.let { JsonPrimitive(it) } ?: JsonNull),
        )
        return results.finish(start, null, fields, verified = report.outcome.wire == "verified",
            error = report.failureText(plan.steps.size))
    }

    companion object {
        const val NOT_READY = "Android not ready: turn on MuseDive in Settings > Accessibility"
    }
}
