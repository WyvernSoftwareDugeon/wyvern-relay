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
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.wyvernsystems.relay.ui.theme.WyvernRelayTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val LOCAL_NETWORK_PERMISSION = "android.permission.ACCESS_LOCAL_NETWORK"

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            WyvernRelayTheme {
                Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
                    RequestLocalNetworkInDebug()
                    RelayApp(Modifier.padding(innerPadding).padding(24.dp))
                }
            }
        }
    }

    /**
     * Debug builds reach the local backend, which Android 17+ treats as the local
     * network. Ask once; if refused, the status simply stays offline.
     */
    @Composable
    private fun RequestLocalNetworkInDebug() {
        val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
        LaunchedEffect(Unit) {
            if (BuildConfig.DEBUG &&
                Build.VERSION.SDK_INT >= 37 &&
                checkSelfPermission(LOCAL_NETWORK_PERMISSION) != PackageManager.PERMISSION_GRANTED
            ) {
                launcher.launch(LOCAL_NETWORK_PERMISSION)
            }
        }
    }
}

/** Turns any failure into a short message for the screen. */
private fun friendly(e: Throwable): String = when (e) {
    is KeepApiException -> e.message ?: "Request failed"
    else -> "Can't reach the Keep. Is the backend running?"
}

@Composable
fun RelayApp(modifier: Modifier = Modifier) {
    val client = remember { KeepClient() }
    val scope = rememberCoroutineScope()

    var status by remember { mutableStateOf(KeepStatus.CHECKING) }
    // The token is kept in memory only (and across rotation), never written to disk.
    var token by rememberSaveable { mutableStateOf<String?>(null) }
    var displayName by rememberSaveable { mutableStateOf<String?>(null) }
    var frequencies by remember { mutableStateOf<List<Frequency>?>(null) }
    var busy by remember { mutableStateOf(false) }
    var busyId by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    fun signOut(message: String? = null) {
        token = null
        displayName = null
        frequencies = null
        error = message
    }

    /** Runs a signed-in call; a 401 (e.g. the server restarted) sends the user back to sign-in. */
    fun authed(block: suspend (String) -> Unit) {
        val t = token ?: return
        scope.launch {
            try {
                block(t)
                error = null
            } catch (e: Exception) {
                if (e is KeepApiException && e.isUnauthorized) {
                    signOut("Session expired (the server may have restarted). Please sign in again.")
                } else {
                    error = friendly(e)
                }
            }
        }
    }

    fun refresh() = authed { frequencies = client.frequencies(it) }

    LaunchedEffect(Unit) {
        while (true) {
            status = client.checkHealth()
            delay(5_000)
        }
    }
    LaunchedEffect(token) { if (token != null) refresh() }

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(24.dp)) {
        Header(
            status = status,
            appVersion = BuildConfig.VERSION_NAME,
            signedInAs = displayName,
            onSignOut = if (token != null) ({ signOut() }) else null,
        )
        if (token == null) {
            SignInScreen(busy = busy, error = error) { name ->
                busy = true
                scope.launch {
                    try {
                        val session = client.signIn(name)
                        displayName = session.user.displayName
                        token = session.token
                        error = null
                    } catch (e: Exception) {
                        error = friendly(e)
                    } finally {
                        busy = false
                    }
                }
            }
        } else {
            FrequencyListScreen(
                frequencies = frequencies,
                busyId = busyId,
                error = error,
                onRefresh = { refresh() },
                onToggle = { f ->
                    busyId = f.id
                    authed { t ->
                        try {
                            val updated = if (f.joined) client.leave(t, f.id) else client.join(t, f.id)
                            frequencies = frequencies?.map { if (it.id == updated.id) updated else it }
                        } finally {
                            busyId = null
                        }
                    }
                },
            )
        }
    }
}
