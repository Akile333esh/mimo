package gg.neighbor.musedive.core.agent

import gg.neighbor.musedive.core.link.LinkResult
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

class ProviderTurnTest {
    @Test fun chatOnlyDoesNotAdvertiseToolsOrDispatch() = runTest {
        val turn = ProviderTurn { messages, tools ->
            assertTrue(tools.isEmpty())
            assertEquals("Hello", messages.last()["content"]!!.jsonPrimitive.content)
            text("Hello back")
        }
        assertEquals("Hello back", turn.run("Hello"))
    }

    @Test fun phoneToolResultReturnsToTheSameProvider() = runTest {
        var calls = 0
        val turn = ProviderTurn { messages, tools ->
            assertFalse(tools.toString().contains("camera_capture"))
            assertFalse(tools.toString().contains("phone_run"))
            if (calls++ == 0) tool("phone_screen")
            else {
                assertEquals("call_1", messages.last()["tool_call_id"]!!.jsonPrimitive.content)
                assertTrue(messages.last()["content"]!!.jsonPrimitive.content.contains("Calendar"))
                text("Calendar is open.")
            }
        }
        val reply = turn.run("What app is open?") { command, params ->
            assertEquals("phone.screen", command)
            assertTrue(params.isEmpty())
            LinkResult.ok(buildJsonObject { put("texts", "Calendar") })
        }
        assertEquals("Calendar is open.", reply)
    }

    @Test fun imageParametersAndUnadvertisedCommandsNeverReachTheDevice() = runTest {
        val image = ProviderTurn { _, _ -> tool("phone_screen", """{"upload":true}""") }
        val camera = ProviderTurn { _, _ -> tool("camera_capture") }
        assertTrue(image.run("Get the screen") { _, _ -> error("unexpected dispatch") }.contains("stopped"))
        assertTrue(camera.run("Get the screen") { _, _ -> error("unexpected dispatch") }.contains("invalid"))
    }

    @Test fun gatewayDenialStopsWithoutRetry() = runTest {
        var calls = 0
        val turn = ProviderTurn { _, _ -> calls++; tool("phone_tap", """{"label":"Send"}""") }
        val result = turn.run("Tap Send") { _, _ -> LinkResult.error("approval denied") }
        assertEquals(1, calls)
        assertTrue(result.contains("stopped"))
    }

    @Test fun repeatedToolCallIdDoesNotExecuteAgain() = runTest {
        var deliveries = 0
        val turn = ProviderTurn { _, _ -> tool("phone_home") }
        val result = turn.run("Go home") { _, _ -> deliveries++; LinkResult.ok(JsonObject(emptyMap())) }
        assertEquals(1, deliveries)
        assertTrue(result.contains("invalid"))
    }

    private fun text(value: String) = buildJsonObject { put("content", value) }

    private fun tool(name: String, args: String = "{}") = buildJsonObject {
        put("tool_calls", JsonArray(listOf(buildJsonObject {
            put("id", "call_1")
            put("type", "function")
            put("function", buildJsonObject {
                put("name", name)
                put("arguments", args)
            })
        })))
    }
}
