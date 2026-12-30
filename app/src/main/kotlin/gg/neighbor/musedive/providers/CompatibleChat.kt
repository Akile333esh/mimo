package gg.neighbor.musedive.providers

import gg.neighbor.musedive.core.agent.ChatProvider
import java.io.IOException
import java.net.InetAddress
import java.net.Proxy
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Dns
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response

internal enum class ProviderKind(val displayName: String, val url: String?) {
    OLLAMA("Ollama", null),
    OPENAI("OpenAI", "https://api.openai.com/v1/chat/completions"),
    GEMINI("Gemini", "https://generativelanguage.googleapis.com/v1beta/openai/chat/completions"),
}

/** The API key is scoped to a fixed cloud destination. Ollama sessions carry no cloud API key. */
internal class CompatibleChat(
    private val kind: ProviderKind,
    private val model: String,
    endpoint: String,
    private val apiKey: String,
    private val http: OkHttpClient = if (kind == ProviderKind.OLLAMA) localHttp else cloudHttp,
) : ChatProvider {
    private val url: HttpUrl = kind.url?.toHttpUrl() ?: ollamaEndpoint(endpoint)

    init {
        require(model.isNotBlank() && model.length <= 128 && model.none(Char::isWhitespace)) { "Enter a model ID." }
        if (kind == ProviderKind.OLLAMA) {
            require(!model.endsWith("-cloud", true) && !model.endsWith(":cloud", true)) {
                "Choose a model downloaded to your Ollama server."
            }
        } else {
            require(apiKey.isNotBlank() && apiKey.length <= 512 && apiKey.all { it.code in 33..126 }) {
                "Enter your API key for ${kind.displayName}."
            }
        }
    }

    override suspend fun complete(messages: List<JsonObject>, tools: JsonArray): JsonObject {
        val body = buildJsonObject {
            put("model", model)
            put("messages", JsonArray(messages))
            put("stream", false)
            if (tools.isNotEmpty()) put("tools", tools)
        }
        val builder = Request.Builder().url(url)
            .post(body.toString().toRequestBody("application/json".toMediaType()))
        if (kind != ProviderKind.OLLAMA) builder.header("Authorization", "Bearer $apiKey")
        return suspendCancellableCoroutine { continuation ->
            val call = http.newCall(builder.build())
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    continuation.resumeWithException(ProviderFailure("Could not connect to ${kind.displayName}."))
                }

                override fun onResponse(call: Call, response: Response) {
                    val result = runCatching { response.use(::readMessage) }
                    continuation.resumeWith(result)
                }
            })
        }
    }

    private fun readMessage(response: Response): JsonObject {
        if (!response.isSuccessful) throw ProviderFailure(when (response.code) {
            401, 403 -> "${kind.displayName} declined the request. Check the API key and model access."
            404 -> "The selected endpoint or model was not found."
            429 -> "${kind.displayName} reached a rate or quota limit."
            else -> "${kind.displayName} returned HTTP ${response.code}."
        })
        val source = response.body.source()
        if (source.request(MAX_RESPONSE + 1L)) throw ProviderFailure("The model response exceeded Mimo’s size limit.")
        val result = runCatching { Json.parseToJsonElement(source.readUtf8()) as? JsonObject }.getOrNull()
        val choice = (result?.get("choices") as? JsonArray)?.firstOrNull() as? JsonObject
        return choice?.get("message") as? JsonObject ?: throw ProviderFailure("The model returned an invalid chat response.")
    }

    companion object {
        private const val MAX_RESPONSE = 512 * 1024
        private fun client() = OkHttpClient.Builder()
            .followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false)
            .callTimeout(90, TimeUnit.SECONDS).readTimeout(85, TimeUnit.SECONDS).proxy(Proxy.NO_PROXY)

        private val cloudHttp by lazy { client().build() }
        private val localHttp by lazy {
            client().dns { host ->
                // Resolve and validate the addresses OkHttp will actually connect to.
                if (host == "localhost") listOf(InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1)))
                else Dns.SYSTEM.lookup(host).filter(::localAddress).ifEmpty { throw UnknownHostException(host) }
            }.build()
        }

        private fun localAddress(address: InetAddress): Boolean =
            address.isLoopbackAddress || address.isSiteLocalAddress ||
                (address.address.size == 16 && address.address[0].toInt() and 0xfe == 0xfc)

        internal fun ollamaEndpoint(value: String): HttpUrl {
            val url = value.trim().toHttpUrlOrNull() ?: throw IllegalArgumentException("Enter an Ollama server URL.")
            require(url.username.isEmpty() && url.password.isEmpty() && url.query == null && url.fragment == null &&
                url.encodedPath.trimEnd('/') in setOf("", "/v1")) { "Enter the server URL without credentials, query, or a custom path." }
            require(url.isHttps || url.host == "127.0.0.1" || url.host == "localhost") {
                "Use HTTPS for a LAN server, or use 127.0.0.1 with USB ADB reverse."
            }
            return url.newBuilder().encodedPath("/v1/chat/completions").build()
        }
    }
}

internal class ProviderFailure(message: String) : IOException(message)
