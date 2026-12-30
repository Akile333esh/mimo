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
import gg.neighbor.musedive.watch.WatchLockProtocol
import gg.neighbor.musedive.watch.WatchLockProtocol.Reply
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull

class WatchActivity : ComponentActivity() {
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
                status = withTimeoutOrNull(12_000) { contactPhone(lock) } ?: R.string.connection_lost
            } catch (_: ApiException) {
                status = R.string.connection_lost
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
        val reachable = Wearable.getCapabilityClient(this)
            .getCapability(WatchLockProtocol.PHONE, CapabilityClient.FILTER_REACHABLE).await()
        val phone = reachable.nodes.singleOrNull { it.isNearby } ?: return R.string.phone_unavailable
        val messages = Wearable.getMessageClient(this)
        val firstPath = if (lock) WatchLockProtocol.PREPARE else WatchLockProtocol.STATUS
        val first = messages.sendRequest(phone.id, firstPath, byteArrayOf()).await()
        val response = if (lock && first.size == WatchLockProtocol.CHALLENGE_BYTES) {
            messages.sendRequest(phone.id, WatchLockProtocol.LOCK, first).await()
        } else first
        return when (Reply.parse(response)) {
            Reply.LOCKED -> R.string.phone_locked
            Reply.UNLOCKED -> R.string.phone_unlocked
            Reply.UNAPPROVED -> R.string.watch_approval
            Reply.ADMIN_REQUIRED -> R.string.phone_setup
            Reply.CREDENTIAL_REQUIRED -> R.string.phone_credential
            Reply.UNCONFIRMED, null -> R.string.lock_unconfirmed
        }
    }
}
