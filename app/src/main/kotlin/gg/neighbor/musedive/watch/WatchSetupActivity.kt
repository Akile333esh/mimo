package gg.neighbor.musedive.watch

import android.app.admin.DevicePolicyManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.google.android.gms.wearable.CapabilityClient
import com.google.android.gms.wearable.Node
import com.google.android.gms.wearable.Wearable
import gg.neighbor.musedive.R

class WatchSetupActivity : ComponentActivity() {
    private val authorization by lazy { WatchAuthorization(this) }
    private var adminActive by mutableStateOf(false)
    private var approvedWatch by mutableStateOf<String?>(null)
    private var nearbyWatches by mutableStateOf(emptyList<Node>())
    private var scanning by mutableStateOf(false)
    private var scanResult by mutableStateOf<Int?>(null)

    private val requestAdmin = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        refreshAuthorization()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MaterialTheme {
                LazyColumn(
                    Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    item {
                        Text(stringResource(R.string.watch_setup_title), style = MaterialTheme.typography.headlineMedium)
                        Text(stringResource(R.string.watch_setup_intro))
                        Button(onClick = ::toggleAdmin) {
                            Text(stringResource(if (adminActive) R.string.watch_admin_disable else R.string.watch_admin_enable))
                        }
                    }
                    approvedWatch?.let { name ->
                        item {
                            Text(stringResource(R.string.watch_approved, name))
                            Button(onClick = {
                                authorization.revoke()
                                refreshAuthorization()
                            }) { Text(stringResource(R.string.watch_revoke)) }
                        }
                    }
                    item {
                        Button(onClick = ::scan, enabled = !scanning) {
                            Text(stringResource(R.string.watch_scan))
                        }
                        scanResult?.let { Text(stringResource(it)) }
                    }
                    items(nearbyWatches, key = { it.id }) { watch ->
                        Button(onClick = {
                            authorization.approve(watch)
                            nearbyWatches = emptyList()
                            refreshAuthorization()
                        }, enabled = adminActive && watch.id != authorization.nodeId) {
                            Text(stringResource(R.string.watch_authorize, watch.displayName))
                        }
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refreshAuthorization()
    }

    private fun refreshAuthorization() {
        adminActive = authorization.policies.isAdminActive(authorization.admin)
        approvedWatch = authorization.watchName
    }

    private fun toggleAdmin() {
        if (adminActive) {
            authorization.revoke()
            authorization.policies.removeActiveAdmin(authorization.admin)
            refreshAuthorization()
        } else {
            requestAdmin.launch(Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN)
                .putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, authorization.admin)
                .putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION, getString(R.string.watch_admin_explanation)))
        }
    }

    private fun scan() {
        scanning = true
        scanResult = null
        nearbyWatches = emptyList()
        Wearable.getCapabilityClient(this)
            .getCapability(WatchLockProtocol.WATCH, CapabilityClient.FILTER_REACHABLE)
            .addOnCompleteListener { task ->
                if (isDestroyed) return@addOnCompleteListener
                scanning = false
                if (!task.isSuccessful) {
                    scanResult = R.string.watch_scan_error
                } else {
                    nearbyWatches = task.result.nodes.filter { it.isNearby }.sortedBy { it.displayName }
                    if (nearbyWatches.isEmpty()) scanResult = R.string.watch_none
                }
            }
    }

    companion object {
        fun open(context: Context) {
            context.startActivity(Intent(context, WatchSetupActivity::class.java))
        }
    }
}
