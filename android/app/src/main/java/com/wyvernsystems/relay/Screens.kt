package com.wyvernsystems.relay

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.wyvernsystems.relay.ui.theme.WyvernRelayTheme

/** Max display name length; matches the backend's auth.MaxDisplayNameLen. */
const val MAX_DISPLAY_NAME = 32

fun statusLabel(status: KeepStatus): String = when (status) {
    KeepStatus.CHECKING -> "Keep: checking..."
    KeepStatus.ONLINE -> "Keep: online"
    KeepStatus.OFFLINE -> "Keep: offline"
    KeepStatus.NOT_CONFIGURED -> "Keep: not configured"
}

fun linkLabel(link: LinkStatus): String = when (link) {
    LinkStatus.CONNECTING -> "Live: connecting..."
    LinkStatus.CONNECTED -> "Live: connected"
    LinkStatus.DISCONNECTED -> "Live: disconnected"
}

/** What the channel banner says, from this device's point of view. */
fun talkerLabel(talker: KeepUser?, me: KeepUser?, transmitting: Boolean): String = when {
    transmitting -> "You are talking"
    talker == null -> "Channel clear"
    talker.id == me?.id -> "You are talking"
    else -> "${talker.displayName.ifBlank { "Someone" }} is talking"
}

/** Trims a typed name and checks it the same way the backend does. Null means invalid. */
fun cleanDisplayName(raw: String): String? =
    raw.trim().takeIf { it.isNotEmpty() && it.codePointCount(0, it.length) <= MAX_DISPLAY_NAME }

@Composable
fun Header(
    status: KeepStatus,
    appVersion: String,
    signedInAs: String? = null,
    link: LinkStatus? = null,
    onSignOut: (() -> Unit)? = null,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("WYVERN // RELAY", style = MaterialTheme.typography.headlineSmall)
        Text(
            listOfNotNull(statusLabel(status), link?.let(::linkLabel)).joinToString("  ·  "),
            style = MaterialTheme.typography.bodyLarge,
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                listOfNotNull(signedInAs?.let { "Signed in as $it" }, "App $appVersion").joinToString("  ·  "),
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.weight(1f),
            )
            if (onSignOut != null) TextButton(onClick = onSignOut) { Text("Sign out") }
        }
    }
}

@Composable
fun SignInScreen(busy: Boolean, error: String?, onSignIn: (String) -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    val cleaned = cleanDisplayName(name)
    val submit = { if (cleaned != null && !busy) onSignIn(cleaned) }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Sign in", style = MaterialTheme.typography.titleLarge)
        Text(
            "Development sign-in: pick a display name. No password yet, and it resets when the server restarts.",
            style = MaterialTheme.typography.bodyMedium,
        )
        OutlinedTextField(
            value = name,
            onValueChange = { name = it.take(MAX_DISPLAY_NAME + 8) },
            label = { Text("Display name") },
            singleLine = true,
            isError = name.isNotEmpty() && cleaned == null,
            supportingText = { Text("1 to $MAX_DISPLAY_NAME characters") },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
            keyboardActions = KeyboardActions(onGo = { submit() }),
            modifier = Modifier.fillMaxWidth(),
        )
        Button(onClick = submit, enabled = cleaned != null && !busy) {
            Text(if (busy) "Signing in..." else "Sign in")
        }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    }
}

@Composable
fun FrequencyListScreen(
    frequencies: List<Frequency>?,
    error: String?,
    onTuneIn: (Frequency) -> Unit,
    onLeave: (Frequency) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Frequencies", style = MaterialTheme.typography.titleLarge)
        Text("Member counts update live.", style = MaterialTheme.typography.bodySmall)
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        when {
            frequencies == null -> CircularProgressIndicator()
            frequencies.isEmpty() -> Text("No frequencies yet.")
            else -> LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(frequencies, key = { it.id }) { f ->
                    FrequencyRow(f, onTuneIn = { onTuneIn(f) }, onLeave = { onLeave(f) })
                }
            }
        }
    }
}

@Composable
fun FrequencyRow(f: Frequency, onTuneIn: () -> Unit, onLeave: () -> Unit) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(f.name, style = MaterialTheme.typography.titleMedium)
                Text(
                    (if (f.members == 1) "1 member" else "${f.members} members") +
                        if (f.joined) "  ·  joined" else "",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            if (f.joined) TextButton(onClick = onLeave) { Text("Leave") }
            Spacer(Modifier.width(4.dp))
            Button(onClick = onTuneIn) { Text("Tune in") }
        }
    }
}

/** The walkie-talkie screen for one frequency. */
@Composable
fun ChannelScreen(
    name: String,
    state: LiveState,
    me: KeepUser?,
    notice: String?,
    onBack: () -> Unit,
    onPress: () -> Unit,
    onRelease: () -> Unit,
) {
    val someoneElse = state.talker != null && state.talker.id != me?.id
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        TextButton(onClick = onBack) { Text("‹ Frequencies") }
        Text(name, style = MaterialTheme.typography.headlineMedium)

        val bannerColor = when {
            state.transmitting -> MaterialTheme.colorScheme.errorContainer
            someoneElse -> MaterialTheme.colorScheme.tertiaryContainer
            else -> MaterialTheme.colorScheme.surfaceVariant
        }
        Box(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(bannerColor)
                .padding(16.dp),
        ) {
            Text(
                talkerLabel(state.talker, me, state.transmitting),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
        }

        Text(
            "Tuned in (${state.listeners.size}): " +
                state.listeners.joinToString(", ") { if (it.id == me?.id) "${it.displayName} (you)" else it.displayName },
            style = MaterialTheme.typography.bodyMedium,
        )
        notice?.let { Text(it, color = MaterialTheme.colorScheme.error) }

        Box(Modifier.fillMaxWidth().padding(top = 24.dp), contentAlignment = Alignment.Center) {
            PushToTalkButton(
                transmitting = state.transmitting,
                busy = someoneElse,
                enabled = state.link == LinkStatus.CONNECTED,
                onPress = onPress,
                onRelease = onRelease,
            )
        }
        Text(
            "Hold to talk. Let go to listen. 60 seconds max per transmission.",
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** A big round button that reports press and release, like a radio's PTT key. */
@Composable
fun PushToTalkButton(
    transmitting: Boolean,
    busy: Boolean,
    enabled: Boolean,
    onPress: () -> Unit,
    onRelease: () -> Unit,
) {
    val press by rememberUpdatedState(onPress)
    val release by rememberUpdatedState(onRelease)
    val color = when {
        !enabled -> MaterialTheme.colorScheme.surfaceVariant
        transmitting -> Color(0xFFD32F2F)
        busy -> MaterialTheme.colorScheme.tertiary
        else -> MaterialTheme.colorScheme.primary
    }
    val label = when {
        !enabled -> "OFFLINE"
        transmitting -> "TALKING"
        busy -> "BUSY"
        else -> "HOLD\nTO TALK"
    }
    Box(
        modifier = Modifier
            .size(200.dp)
            .clip(CircleShape)
            .background(color)
            .semantics { contentDescription = "Push to talk" }
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                detectTapGestures(onPress = {
                    press()
                    try {
                        awaitRelease()
                    } finally {
                        release()
                    }
                })
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            color = Color.White,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
    }
}

@Preview(showBackground = true)
@Composable
fun ChannelPreview() {
    WyvernRelayTheme {
        Column(Modifier.padding(24.dp)) {
            ChannelScreen(
                name = "Alpha",
                state = LiveState(
                    link = LinkStatus.CONNECTED,
                    tuned = "alpha",
                    listeners = listOf(KeepUser("u1", "Daren"), KeepUser("u2", "Wingmate")),
                    talker = KeepUser("u2", "Wingmate"),
                ),
                me = KeepUser("u1", "Daren"),
                notice = null,
                onBack = {},
                onPress = {},
                onRelease = {},
            )
        }
    }
}
