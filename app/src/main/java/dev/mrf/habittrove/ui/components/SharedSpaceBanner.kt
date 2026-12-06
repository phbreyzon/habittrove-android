package dev.mrf.habittrove.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.mrf.habittrove.ui.HabitTroveUiState

/**
 * Explains why shared actions are unavailable. Hidden while paired and connected.
 */
@Composable
fun SharedSpaceBanner(ui: HabitTroveUiState, modifier: Modifier = Modifier) {
    if (!ui.isShared) return
    val message = when {
        ui.readOnly ->
            "This shared space is read-only because you unpaired. You can clear it in Settings and pair again."
        !ui.isPaired ->
            "Not paired yet. Open Settings to pair with your partner device."
        !ui.connected ->
            "Partner offline or MQTT not connected. Completing and redeeming are disabled until the devices reconnect. Check Settings → Sync connection."
        else -> return
    }
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Shared space", style = MaterialTheme.typography.titleMedium)
            Text(message, style = MaterialTheme.typography.bodyLarge)
        }
    }
}
