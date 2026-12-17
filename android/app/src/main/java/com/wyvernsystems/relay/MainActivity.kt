package com.wyvernsystems.relay

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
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
    // The session is kept in memory only (and across rotation), never written to disk.
    var token by rememberSaveable { mutableStateOf<String?>(null) }
    var userId by rememberSaveable { mutableStateOf<String?>(null) }
    var displayName by rememberSaveable { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    fun signOut(message: String? = null) {
        token = null
        userId = null
        displayName = null
        error = message
    }

    LaunchedEffect(Unit) {
        while (true) {
            status = client.checkHealth()
            delay(5_000)
        }
    }

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(24.dp)) {
        val t = token
        if (t == null) {
            Header(status = status, appVersion = BuildConfig.VERSION_NAME)
            SignInScreen(busy = busy, error = error) { name ->
                busy = true
                scope.launch {
                    try {
                        val session = client.signIn(name)
                        userId = session.user.id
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
            SignedIn(
                token = t,
                me = KeepUser(userId.orEmpty(), displayName.orEmpty()),
                status = status,
                client = client,
                onSignOut = { signOut(it) },
            )
        }
    }
}

/** Everything after sign-in: the live connection, frequency list, and channel screen. */
@Composable
private fun SignedIn(
    token: String,
    me: KeepUser,
    status: KeepStatus,
    client: KeepClient,
    onSignOut: (String?) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val player = remember { VoicePlayer() }
    val tones = remember { RadioTones() }
    val live = remember(token) { LiveClient(token) { frame -> player.enqueue(frame) } }
    val recorder = remember(live) { VoiceRecorder { frame, n -> live.sendAudio(frame, n) } }

    DisposableEffect(live) {
        player.start()
        live.connect()
        onDispose {
            recorder.stop()
            live.close()
            player.stop()
            tones.release()
        }
    }

    val state by live.state.collectAsState()
    var openId by rememberSaveable { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    var listError by remember { mutableStateOf<String?>(null) }
    // True while the user's finger is on the button (the floor may not be granted yet).
    var pttHeld by remember { mutableStateOf(false) }

    val micPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted) notice = "Microphone permission is needed to talk. You can still listen."
    }
    fun hasMic() = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
        PackageManager.PERMISSION_GRANTED

    LaunchedEffect(live) {
        live.events.collect { e ->
            when (e) {
                LiveEvent.FloorGranted -> if (pttHeld) {
                    notice = null
                    tones.talkPermit()
                    recorder.start()
                } else {
                    live.releaseFloor() // Let go before the floor arrived.
                }
                is LiveEvent.FloorDenied -> {
                    tones.busy()
                    notice = "Busy: ${e.talker?.displayName?.ifBlank { null } ?: "someone"} is talking."
                }
                is LiveEvent.FloorRevoked -> {
                    recorder.stop()
                    tones.endOfTransmission()
                    notice = "Transmission ended: ${e.reason}."
                }
                is LiveEvent.Error -> notice = e.message
                LiveEvent.Unauthorized ->
                    onSignOut("Session expired (the server may have restarted). Please sign in again.")
            }
        }
    }

    // A "Busy" notice is stale once the channel clears.
    LaunchedEffect(state.talker) {
        if (state.talker == null && notice?.startsWith("Busy") == true) notice = null
    }

    fun closeChannel() {
        recorder.stop()
        if (state.transmitting) live.releaseFloor()
        live.tune(null)
        openId = null
        notice = null
    }
    BackHandler(enabled = openId != null) { closeChannel() }

    Header(
        status = status,
        appVersion = BuildConfig.VERSION_NAME,
        signedInAs = me.displayName,
        link = state.link,
        onSignOut = { onSignOut(null) },
    )

    val open = openId
    if (open == null) {
        FrequencyListScreen(
            frequencies = state.frequencies,
            error = listError,
            onTuneIn = { f ->
                if (!hasMic()) micPermission.launch(Manifest.permission.RECORD_AUDIO)
                live.tune(f.id)
                openId = f.id
            },
            onLeave = { f ->
                scope.launch {
                    try {
                        client.leave(token, f.id) // The list updates over the live connection.
                        listError = null
                    } catch (e: Exception) {
                        if (e is KeepApiException && e.isUnauthorized) onSignOut("Session expired. Please sign in again.")
                        else listError = friendly(e)
                    }
                }
            },
        )
    } else {
        // Re-tune after a rotation or reconnect, so the server knows where we are.
        LaunchedEffect(open, state.link) {
            if (state.link == LinkStatus.CONNECTED && state.tuned != open) live.tune(open)
        }
        ChannelScreen(
            name = state.frequencies?.firstOrNull { it.id == open }?.name ?: open,
            state = state,
            me = me,
            notice = notice,
            onBack = { closeChannel() },
            onPress = {
                if (!hasMic()) {
                    micPermission.launch(Manifest.permission.RECORD_AUDIO)
                } else {
                    pttHeld = true
                    live.requestFloor()
                }
            },
            onRelease = {
                if (pttHeld) {
                    pttHeld = false
                    val wasTalking = recorder.isRunning || state.transmitting
                    recorder.stop()
                    live.releaseFloor()
                    if (wasTalking) tones.endOfTransmission()
                }
            },
        )
    }
}
