package com.wyvernsystems.relay

import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.wyvernsystems.relay.ui.theme.WyvernRelayTheme
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            WyvernRelayTheme {
                Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
                    var status by remember { mutableStateOf(KeepStatus.CHECKING) }
                    val client = remember { KeepClient() }
                    // Debug builds reach the local backend, which Android 17+ treats as the
                    // local network. Ask once; if refused, the status simply stays offline.
                    val permissionLauncher = rememberLauncherForActivityResult(
                        ActivityResultContracts.RequestPermission()
                    ) { }
                    LaunchedEffect(Unit) {
                        if (BuildConfig.DEBUG &&
                            Build.VERSION.SDK_INT >= 37 &&
                            checkSelfPermission(LOCAL_NETWORK_PERMISSION) != PackageManager.PERMISSION_GRANTED
                        ) {
                            permissionLauncher.launch(LOCAL_NETWORK_PERMISSION)
                        }
                    }
                    LaunchedEffect(Unit) {
                        while (true) {
                            status = client.checkHealth()
                            delay(5_000)
                        }
                    }
                    StatusScreen(
                        status = status,
                        appVersion = BuildConfig.VERSION_NAME,
                        modifier = Modifier.padding(innerPadding),
                    )
                }
            }
        }
    }
}

private const val LOCAL_NETWORK_PERMISSION = "android.permission.ACCESS_LOCAL_NETWORK"

fun statusLabel(status: KeepStatus): String = when (status) {
    KeepStatus.CHECKING -> "Keep: checking..."
    KeepStatus.ONLINE -> "Keep: online"
    KeepStatus.OFFLINE -> "Keep: offline"
    KeepStatus.NOT_CONFIGURED -> "Keep: not configured"
}

@Composable
fun StatusScreen(status: KeepStatus, appVersion: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text("WYVERN // RELAY", style = MaterialTheme.typography.headlineSmall)
        Text(statusLabel(status), style = MaterialTheme.typography.bodyLarge)
        Text("App $appVersion", style = MaterialTheme.typography.bodySmall)
    }
}

@Preview(showBackground = true)
@Composable
fun StatusScreenPreview() {
    WyvernRelayTheme {
        StatusScreen(status = KeepStatus.ONLINE, appVersion = "0.1.0")
    }
}
