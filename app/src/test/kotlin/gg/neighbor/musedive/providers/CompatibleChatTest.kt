package gg.neighbor.musedive.providers

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class CompatibleChatTest {
    @Test fun localUsesTheConfiguredLoopbackWithoutABearerKey() = runTest {
        val client = mock {
            assertEquals("http://127.0.0.1:11434/v1/chat/completions", it.url.toString())
            assertNull(it.header("Authorization"))
        }
        val message = CompatibleChat(ProviderKind.OLLAMA, "local-model", "http://127.0.0.1:11434/v1/", "ignored", client)
            .complete(listOf(buildJsonObject { put("role", "user"); put("content", "Hello") }), JsonArray(emptyList()))
        assertEquals("Test reply", message["content"]!!.jsonPrimitive.content)
    }

    @Test fun cloudKeysGoOnlyToTheirFixedProviderEndpoint() = runTest {
        val hosts = mapOf(ProviderKind.OPENAI to "api.openai.com", ProviderKind.GEMINI to "generativelanguage.googleapis.com")
        for ((kind, host) in hosts) {
            val client = mock {
                assertEquals(host, it.url.host)
                assertEquals("https", it.url.scheme)
                assertEquals("Bearer fixture-key", it.header("Authorization"))
            }
            CompatibleChat(kind, "test-model", "http://unrelated.invalid", "fixture-key", client)
                .complete(emptyList(), JsonArray(emptyList()))
        }
    }

    @Test fun rejectsInsecureNonLoopbackOllamaAndEmbeddedCredentials() {
        for (url in listOf("http://192.168.1.20:11434", "http://user:password@127.0.0.1", "https://server.invalid/path")) {
            assertThrows(IllegalArgumentException::class.java) { CompatibleChat.ollamaEndpoint(url) }
        }
        assertThrows(IllegalArgumentException::class.java) {
            CompatibleChat(ProviderKind.OLLAMA, "qwen:cloud", "http://127.0.0.1:11434", "")
        }
    }

    private fun mock(inspect: (Request) -> Unit) = OkHttpClient.Builder().addInterceptor { chain ->
        val request = chain.request()
        inspect(request)
        Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK")
            .body("""{"choices":[{"message":{"role":"assistant","content":"Test reply"}}]}"""
                .toResponseBody("application/json".toMediaType())).build()
    }.build()
}
