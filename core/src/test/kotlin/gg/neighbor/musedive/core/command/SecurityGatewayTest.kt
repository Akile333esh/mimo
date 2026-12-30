package gg.neighbor.musedive.core.command

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

class SecurityGatewayTest {
    private val clock = FakeClock()
    private val phone = FakePhone(clock).apply { show("Send" to (200.0 to 300.0)) }
    private var policy = OwnerPolicy()
    private var uploads = 0
    private val tap = buildJsonObject { put("label", "Send") }
    private val image = buildJsonObject { put("include_image", true); put("upload", true) }
    private val empty = JsonObject(emptyMap())
    private fun dispatcher(approval: ActionApproval = ActionApproval.Deny) =
        PhoneDispatcher(phone, clock, owner = { policy }, upload = { uploads++; "stored" }, approval = approval)

    private fun JsonObject.error() = this["error"]?.jsonPrimitive?.content
    private fun JsonObject.payload() = getValue("payload").jsonObject

    @Test fun approvalIsRequiredForEveryInvocation() = runTest {
        val reviews = mutableListOf<ActionReview>()
        val d = dispatcher { review ->
            reviews += review
            reviews.size == 1
        }
        assertNull(d.handle("phone.tap", tap).error())
        assertEquals("approval denied", d.handle("phone.tap", tap).error())
        assertEquals(2, reviews.size)
        assertEquals("com.example.app", reviews.first().targetPackage)
        assertEquals(tap.toString(), reviews.first().details)
        assertEquals(1, phone.taps.size)
        assertFalse(d.trace.entries.value.toString().contains("Send"))
    }

    @Test fun providerCannotForgeApprovalOrSmuggleFlags() = runTest {
        val d = dispatcher { error("malformed calls must not request local review") }
        val supplied = JsonObject(tap + ("approved" to JsonPrimitive(true)))
        assertEquals("invalid command parameters", d.handle("phone.tap", supplied).error())
        val stringFlag = buildJsonObject { put("include_image", "true") }
        assertEquals("invalid command parameters", d.handle("phone.screen", stringFlag).error())
        assertTrue(phone.taps.isEmpty())
        assertTrue(phone.shotsAsked.isEmpty())
    }

    @Test fun denialAndExpiryFailClosed() = runTest {
        assertEquals("approval denied", dispatcher().handle("phone.tap", tap).error())
        val waiting = dispatcher { awaitCancellation() }
        assertEquals("approval expired", waiting.handle("phone.tap", tap).error())
        assertTrue(phone.taps.isEmpty())
    }

    @Test fun changedScreenAndLockedDeviceInvalidateApproval() = runTest {
        val changed = dispatcher {
            phone.show("Delete" to (200.0 to 300.0))
            true
        }
        assertEquals("approval context changed", changed.handle("phone.tap", tap).error())
        val locked = dispatcher {
            phone.locked = true
            true
        }
        assertEquals("approval context changed", locked.handle("phone.tap", tap).error())
        assertEquals("device locked", locked.handle("phone.screen", empty).error())
        assertTrue(phone.taps.isEmpty())
    }

    @Test fun disconnectCancelsPendingReviewAndQueuedActions() = runTest {
        val entered = CompletableDeferred<Unit>()
        val d = dispatcher {
            entered.complete(Unit)
            awaitCancellation()
        }
        val pending = async { d.handle("phone.tap", tap) }
        entered.await()
        val queued = async { d.handle("phone.back", empty) }
        testScheduler.runCurrent()
        d.museGone()
        assertEquals("stopped by the owner", pending.await().error())
        assertTrue(queued.await().error()!!.contains("queue timeout"))
        assertTrue(phone.taps.isEmpty() && phone.globals.isEmpty())
    }

    @Test fun planCannotBypassApprovalBeforeAnySensitiveStep() = runTest {
        var requested = 0
        val d = dispatcher { ++requested == 1 }
        val plan = buildJsonObject { put("plan", "ADVPILOT 1\nTAP Send\nTAP Send\nEND") }
        val result = d.handle("phone.run", plan)
        assertEquals("approval", result.payload().getValue("reason").jsonPrimitive.content)
        assertEquals(2, requested)
        assertEquals(1, phone.taps.size)
    }

    @Test fun blockedScreensAndSystemScreenshotShortcutCannotBeApproved() = runTest {
        val d = dispatcher { error("policy precedes approval") }
        val key = buildJsonObject { put("key", "screenshot") }
        assertEquals("system screenshot shortcut disabled", d.handle("phone.key", key).error())
        policy = OwnerPolicy(blockedPackages = setOf("com.bank"), screenshotSharing = true)
        phone.visible = setOf("com.example.app", "com.bank")
        assertEquals(ActionCommands.BLOCKED, d.handle("phone.tap", tap).error())
        assertEquals(ActionCommands.BLOCKED, d.handle("phone.screen", image).error())
        assertEquals(ActionCommands.BLOCKED, d.handle("camera.capture", empty).error())
        assertTrue(phone.globals.isEmpty() && phone.shotsAsked.isEmpty())
    }

    @Test fun captureAndUploadRequireIndependentExplicitRequestsAndOwnerOptIn() = runTest {
        val d = dispatcher()
        assertEquals("sharing_disabled", d.handle("phone.screen", image).payload()["image_unavailable"]!!.jsonPrimitive.content)
        assertEquals("camera.capture unavailable: sharing_disabled", d.handle("camera.capture", empty).error())
        policy = OwnerPolicy(screenshotSharing = true)
        assertNull(d.handle("phone.screen", empty).payload()["data_base64"])
        assertTrue(phone.shotsAsked.isEmpty())
        val inline = d.handle("phone.screen", buildJsonObject { put("include_image", true) }).payload()
        assertTrue("data_base64" in inline)
        assertEquals(0, uploads)
        val uploaded = d.handle("phone.screen", buildJsonObject { put("upload", true) }).payload()
        assertEquals("stored", uploaded["vm_image_path"]!!.jsonPrimitive.content)
        assertNull(uploaded["data_base64"])
        assertEquals(1, uploads)
    }

    @Test fun credentialScreenIsRedactedAndNeverCaptured() = runTest {
        policy = OwnerPolicy(screenshotSharing = true)
        phone.items[0] = phone.items[0].copy(text = "private-pin", password = true)
        val d = dispatcher { error("credential screen must not accept approval") }
        val result = d.handle("phone.screen", image)
        assertFalse(result.toString().contains("private-pin"))
        assertTrue(result.toString().contains(ScreenItems.PASSWORD_TEXT))
        assertEquals("protected_screen", result.payload()["image_unavailable"]!!.jsonPrimitive.content)
        assertEquals("credential screen blocked", d.handle("phone.tap", tap).error())
        assertTrue(phone.shotsAsked.isEmpty())
    }

    @Test fun revocationDuringCaptureDiscardsBytesBeforeEgress() = runTest {
        policy = OwnerPolicy(screenshotSharing = true)
        phone.shooter = { _, _ ->
            policy = OwnerPolicy()
            phone.shot
        }
        val payload = dispatcher().handle("phone.screen", image).payload()
        assertNull(payload["data_base64"])
        assertNull(payload["vm_image_path"])
        assertEquals(0, uploads)
    }
}
