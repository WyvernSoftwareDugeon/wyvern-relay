package com.wyvernsystems.relay

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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

/** Trims a typed name and checks it the same way the backend does. Null means invalid. */
fun cleanDisplayName(raw: String): String? =
    raw.trim().takeIf { it.isNotEmpty() && it.codePointCount(0, it.length) <= MAX_DISPLAY_NAME }

@Composable
fun Header(status: KeepStatus, appVersion: String, signedInAs: String? = null, onSignOut: (() -> Unit)? = null) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("WYVERN // RELAY", style = MaterialTheme.typography.headlineSmall)
        Text(statusLabel(status), style = MaterialTheme.typography.bodyLarge)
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
    busyId: String?,
    error: String?,
    onToggle: (Frequency) -> Unit,
    onRefresh: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Frequencies", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            TextButton(onClick = onRefresh) { Text("Refresh") }
        }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        when {
            frequencies == null -> CircularProgressIndicator()
            frequencies.isEmpty() -> Text("No frequencies yet.")
            else -> LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(frequencies, key = { it.id }) { f ->
                    FrequencyRow(f, busy = busyId == f.id, onToggle = { onToggle(f) })
                }
            }
        }
    }
}

@Composable
fun FrequencyRow(f: Frequency, busy: Boolean, onToggle: () -> Unit) {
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
            Spacer(Modifier.width(8.dp))
            if (f.joined) {
                OutlinedButton(onClick = onToggle, enabled = !busy) { Text("Leave") }
            } else {
                Button(onClick = onToggle, enabled = !busy) { Text("Join") }
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
fun FrequencyListPreview() {
    WyvernRelayTheme {
        Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Header(KeepStatus.ONLINE, "0.2.0", signedInAs = "Daren", onSignOut = {})
            FrequencyListScreen(
                frequencies = listOf(
                    Frequency("alpha", "Alpha", 2, true),
                    Frequency("bravo", "Bravo", 0, false),
                ),
                busyId = null,
                error = null,
                onToggle = {},
                onRefresh = {},
            )
        }
    }
}
