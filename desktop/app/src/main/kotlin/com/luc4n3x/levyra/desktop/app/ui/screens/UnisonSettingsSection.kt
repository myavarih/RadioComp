package com.luc4n3x.levyra.desktop.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.luc4n3x.levyra.desktop.app.ui.components.copyTextToClipboard
import com.luc4n3x.levyra.desktop.app.ui.components.tracksTextInputFocus
import com.luc4n3x.levyra.desktop.core.unison.DesktopRemoteUnisonClient
import com.luc4n3x.levyra.desktop.core.unison.UnisonRole

@Composable
internal fun UnisonSettingsSection(client: DesktopRemoteUnisonClient) {
    val state by client.state.collectAsState()
    var joinInput by remember { mutableStateOf("") }
    var copied by remember { mutableStateOf(false) }

    SettingsSection(title = "Remote Unison (Cloudflare)") {
        Text(
            "Listen together with Android and Desktop friends over the internet using Cloudflare Worker Durable Objects.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        if (state.role == UnisonRole.NONE) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(onClick = {
                    copied = false
                    client.createRoom()
                }) {
                    Text("Host Room")
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = joinInput,
                    onValueChange = { joinInput = it },
                    label = { Text("Room code (ROOM-SECRET)") },
                    singleLine = true,
                    modifier = Modifier.weight(1f).tracksTextInputFocus()
                )
                OutlinedButton(
                    enabled = joinInput.isNotBlank(),
                    onClick = { client.joinRoom(joinInput) }
                ) {
                    Text("Join")
                }
            }
        } else {
            Text(
                text = "Room Code: ${state.roomCode} · Listeners: ${state.participantCount}",
                style = MaterialTheme.typography.titleSmall
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(onClick = {
                    copyTextToClipboard(state.roomCode)
                    copied = true
                }) {
                    Text(if (copied) "Copied!" else "Copy Code")
                }
                OutlinedButton(onClick = {
                    copied = false
                    client.disconnect()
                }) {
                    Text("Leave Room")
                }
            }
        }

        if (state.statusMessage.isNotBlank()) {
            Text(
                text = state.statusMessage,
                style = MaterialTheme.typography.bodySmall,
                color = if (state.connected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
