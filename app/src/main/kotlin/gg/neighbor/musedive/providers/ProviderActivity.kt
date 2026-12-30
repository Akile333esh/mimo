package gg.neighbor.musedive.providers

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import gg.neighbor.musedive.a11y.AccessibilityPhone
import gg.neighbor.musedive.a11y.AndroidClock
import gg.neighbor.musedive.core.agent.ProviderTurn
import gg.neighbor.musedive.core.command.ActionApproval
import gg.neighbor.musedive.core.command.PhoneDispatcher
import gg.neighbor.musedive.museDive
import gg.neighbor.musedive.security.ownerDevicePolicy
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

class ProviderActivity : ComponentActivity() {
    private var activeJob: Job? = null
    private var running by mutableStateOf(false)
    private var answer by mutableStateOf("")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        setContent { MaterialTheme { ProviderScreen() } }
    }

    @Composable
    private fun ProviderScreen() {
        var provider by remember { mutableStateOf(ProviderKind.OLLAMA) }
        var model by remember(provider) { mutableStateOf("") }
        var endpoint by remember { mutableStateOf("http://127.0.0.1:11434") }
        var key by remember(provider) { mutableStateOf("") }
        var prompt by remember { mutableStateOf("") }
        var phoneTools by remember(provider) { mutableStateOf(false) }
        Column(
            Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("AI providers", style = MaterialTheme.typography.headlineMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ProviderKind.entries.forEach { option ->
                    FilterChip(provider == option, { provider = option; answer = "" },
                        { Text(option.displayName) }, enabled = !running)
                }
            }
            if (provider == ProviderKind.OLLAMA) {
                OutlinedTextField(endpoint, { endpoint = it.take(512) }, Modifier.fillMaxWidth(),
                    label = { Text("Ollama server URL") }, singleLine = true, enabled = !running)
            } else {
                OutlinedTextField(key, { key = it.take(512) }, Modifier.fillMaxWidth(),
                    label = { Text("${provider.displayName} API key") }, singleLine = true, enabled = !running,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
                Text("Your key stays in this screen and is sent only to ${provider.displayName}.")
            }
            OutlinedTextField(model, { model = it.take(128) }, Modifier.fillMaxWidth(),
                label = { Text("Model ID") }, singleLine = true, enabled = !running)
            OutlinedTextField(prompt, { prompt = it.take(8_000) }, Modifier.fillMaxWidth(),
                label = { Text("What would you like to do?") }, minLines = 3, enabled = !running)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Allow phone tools for this request", Modifier.weight(1f))
                Switch(phoneTools, { phoneTools = it }, enabled = !running)
            }
            if (phoneTools) Text("Shares visible screen text with ${provider.displayName}. Sensitive actions still need your approval. Mimo moves to the background to reach the previous app.")
            if (running) Button(onClick = { activeJob?.cancel(); answer = "Stopped." }) { Text("Stop") }
            else Button(onClick = { send(provider, model.trim(), endpoint, key.trim(), prompt, phoneTools) },
                enabled = prompt.isNotBlank() && model.isNotBlank()) { Text("Send") }
            if (answer.isNotBlank()) Text(answer)
        }
    }

    private fun send(kind: ProviderKind, model: String, endpoint: String, key: String, prompt: String, tools: Boolean) {
        val provider = try {
            CompatibleChat(kind, model, endpoint, key)
        } catch (e: IllegalArgumentException) {
            answer = e.message ?: "Check the provider settings."
            return
        }
        val phone = AccessibilityPhone(this)
        if (tools && (!phone.readiness().accessibility || ownerDevicePolicy().paused ||
                !getSystemService(NotificationManager::class.java).areNotificationsEnabled())) {
            answer = "Enable Mimo accessibility and notifications in Setup, and resume phone control if paused."
            return
        }
        val status = museDive.status
        if (tools && !status.alternateDeviceTurn.compareAndSet(false, true)) {
            answer = "Another AI request is using phone tools."
            return
        }
        running = true
        answer = "Contacting ${kind.displayName}…"
        activeJob = lifecycleScope.launch(start = CoroutineStart.UNDISPATCHED) {
            var completed = false
            try {
                val dispatch = if (tools) PhoneDispatcher(
                    phone, AndroidClock, owner = ::ownerDevicePolicy,
                    trace = status.trace,
                    approval = ActionApproval { museDive.approvals.request(it.copy(provider = kind.displayName)) },
                ) else null
                if (tools) {
                    notifyTurn("Phone request running")
                    if (!moveTaskToBack(true)) {
                        answer = "Mimo could not return to the previous app."
                        return@launch
                    }
                }
                answer = withTimeoutOrNull(180_000) {
                    ProviderTurn(provider).run(prompt, dispatch?.let { it::handle })
                } ?: "The request timed out."
                completed = true
            } catch (e: CancellationException) {
                throw e
            } catch (e: ProviderFailure) {
                answer = e.message ?: "The model request failed."
                completed = true
            } catch (_: Exception) {
                answer = "The model request failed."
                completed = true
            } finally {
                if (tools) {
                    status.alternateDeviceTurn.value = false
                    if (completed && !hasWindowFocus()) notifyTurn("Phone request finished")
                    else getSystemService(NotificationManager::class.java).cancel(RUN_NOTICE)
                }
                running = false
            }
        }
    }

    private fun notifyTurn(title: String) {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL, "AI requests", NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(this, RUN_NOTICE, Intent(this, ProviderActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE)
        manager.notify(RUN_NOTICE, Notification.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title)
            .setContentText("Return to Mimo to see the request.")
            .setVisibility(Notification.VISIBILITY_SECRET)
            .setAutoCancel(true)
            .setContentIntent(open).build())
    }

    companion object {
        private const val CHANNEL = "mimo_provider_runs"
        private const val RUN_NOTICE = 4108
        fun open(context: Context) = context.startActivity(Intent(context, ProviderActivity::class.java))
    }
}
