package gg.neighbor.musedive.wear

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.OutlinedButton
import androidx.wear.compose.material3.Text
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.wearable.CapabilityClient
import com.google.android.gms.wearable.Wearable
import com.google.android.gms.wearable.WearableStatusCodes
import gg.neighbor.musedive.watch.WatchLockProtocol
import gg.neighbor.musedive.watch.WatchLockProtocol.Reply
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull

class WatchActivity : ComponentActivity() {
    private val route by lazy { getSharedPreferences("phone_status_route", MODE_PRIVATE) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MaterialTheme { Controls() } }
    }

    @Composable
    private fun Controls() {
        var status by remember { mutableIntStateOf(R.string.connecting) }
        var busy by remember { mutableStateOf(true) }
        val scope = rememberCoroutineScope()

        suspend fun refresh(lock: Boolean) {
            busy = true
            status = R.string.connecting
            try {
                val timeout = if (lock) 22_000L else 30_000L
                status = withTimeoutOrNull(timeout) { contactPhone(lock) }
                    ?: if (lock) R.string.connection_lost else R.string.status_timed_out
            } catch (e: ApiException) {
                status = when {
                    lock -> R.string.connection_lost
                    e.statusCode == WearableStatusCodes.TARGET_NODE_NOT_CONNECTED -> R.string.phone_relay_unavailable
                    e.statusCode == WearableStatusCodes.FEATURE_DISABLED -> R.string.relay_disabled
                    e.statusCode == WearableStatusCodes.TIMEOUT -> R.string.status_timed_out
                    else -> R.string.status_request_failed
                }
            } finally {
                busy = false
            }
        }

        LaunchedEffect(Unit) { refresh(false) }
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background), contentAlignment = Alignment.Center) {
            Column(
                Modifier.fillMaxWidth(0.76f).verticalScroll(rememberScrollState()).padding(vertical = 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(stringResource(status), Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    color = MaterialTheme.colorScheme.onBackground, textAlign = TextAlign.Center)
                Button(onClick = { scope.launch { refresh(true) } }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.lock_phone))
                }
                OutlinedButton(onClick = { scope.launch { refresh(false) } }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.check_status))
                }
            }
        }
    }

    private suspend fun contactPhone(lock: Boolean): Int {
        if (!lock) return readPhoneStatus()
        val phone = discoverPhone(CapabilityClient.FILTER_REACHABLE) ?: return R.string.phone_unavailable
        val messages = Wearable.getMessageClient(this)
        val first = messages.sendRequest(phone, WatchLockProtocol.PREPARE, byteArrayOf()).await()
        val response = if (first.size == WatchLockProtocol.CHALLENGE_BYTES) {
            messages.sendRequest(phone, WatchLockProtocol.LOCK, first).await()
        } else first
        return displayReply(Reply.parse(response), lock = true)
    }

    private suspend fun readPhoneStatus(): Int {
        val remembered = route.getString(VERIFIED_PHONE, null)
        if (remembered != null) {
            try {
                return requestStatus(remembered)
            } catch (e: ApiException) {
                if (e.statusCode != WearableStatusCodes.INVALID_TARGET_NODE) throw e
                route.edit().remove(VERIFIED_PHONE).apply()
            }
        }
        val capabilities = Wearable.getCapabilityClient(this)
        val reachable = capabilities.getCapability(WatchLockProtocol.PHONE, CapabilityClient.FILTER_REACHABLE).await().nodes
        // LTE handover can leave reachability discovery behind. Probe the only known handset directly.
        val candidates = if (reachable.isEmpty()) {
            capabilities.getCapability(WatchLockProtocol.PHONE, CapabilityClient.FILTER_ALL).await().nodes
        } else reachable
        val phone = candidates.singleOrNull() ?: return R.string.phone_unavailable
        return requestStatus(phone.id)
    }

    private suspend fun requestStatus(phone: String): Int {
        val response = Wearable.getMessageClient(this).sendRequest(phone, WatchLockProtocol.STATUS, byteArrayOf()).await()
        val reply = Reply.parse(response)
        if (reply == Reply.LOCKED || reply == Reply.UNLOCKED) route.edit().putString(VERIFIED_PHONE, phone).apply()
        if (reply == Reply.UNAPPROVED) route.edit().remove(VERIFIED_PHONE).apply()
        return displayReply(reply, lock = false)
    }

    private suspend fun discoverPhone(filter: Int): String? =
        Wearable.getCapabilityClient(this).getCapability(WatchLockProtocol.PHONE, filter).await().nodes.singleOrNull()?.id

    private fun displayReply(reply: Reply?, lock: Boolean): Int =
        when (reply) {
            Reply.LOCKED -> R.string.phone_locked
            Reply.UNLOCKED -> R.string.phone_unlocked
            Reply.UNAPPROVED -> R.string.watch_approval
            Reply.ADMIN_REQUIRED -> R.string.phone_setup
            Reply.CREDENTIAL_REQUIRED -> R.string.phone_credential
            Reply.UNCONFIRMED, null -> if (lock) R.string.lock_unconfirmed else R.string.status_request_failed
        }

    private companion object {
        const val VERIFIED_PHONE = "verified_phone"
    }
}
