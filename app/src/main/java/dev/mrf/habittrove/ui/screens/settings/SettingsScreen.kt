package dev.mrf.habittrove.ui.screens.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import dev.mrf.habittrove.BuildConfig
import dev.mrf.habittrove.data.model.CustomCoinDef
import dev.mrf.habittrove.data.model.DeviceRole
import dev.mrf.habittrove.data.model.MAX_CUSTOM_COINS
import dev.mrf.habittrove.data.sync.normalizePairingCode
import dev.mrf.habittrove.service.AppBlockingAccessibility
import dev.mrf.habittrove.ui.HabitTroveUiState
import dev.mrf.habittrove.ui.HabitTroveViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(ui: HabitTroveUiState, vm: HabitTroveViewModel) {
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val context = LocalContext.current
    val settings = ui.local.settings
    val pairing = ui.shared.pairing
    val agentLocked = pairing.role == DeviceRole.AGENT
    var mqttUrl by remember(settings.mqttUrl) { mutableStateOf(settings.mqttUrl) }
    var mqttUsername by remember(settings.mqttUsername) { mutableStateOf(settings.mqttUsername) }
    var mqttPassword by remember(settings.mqttPassword) { mutableStateOf(settings.mqttPassword) }
    var showAddCoin by remember { mutableStateOf(false) }
    var showJoinSpace by remember { mutableStateOf(false) }
    var joinCode by remember { mutableStateOf("") }
    var showClearSharedConfirm by remember { mutableStateOf(false) }
    var showUnpairConfirm by remember { mutableStateOf(false) }
    var accessibilityEnabled by remember { mutableStateOf(AppBlockingAccessibility.isServiceEnabled(context)) }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        accessibilityEnabled = AppBlockingAccessibility.isServiceEnabled(context)
    }

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        contentWindowInsets = WindowInsets(0),
        topBar = { LargeTopAppBar(title = { Text("Settings") }, scrollBehavior = scrollBehavior) }
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Card(shape = MaterialTheme.shapes.extraLarge, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Appearance", style = MaterialTheme.typography.titleLarge)
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Dynamic color", style = MaterialTheme.typography.titleMedium)
                            Text("Use Material You colors when available", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = settings.dynamicColor, onCheckedChange = vm::setDynamicColor)
                    }
                    Spacer(Modifier.height(4.dp))
                    Text("Theme", style = MaterialTheme.typography.titleMedium)
                    listOf("system" to "System", "light" to "Light", "dark" to "Dark").forEach { (value, label) ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = settings.darkMode == value, onClick = { vm.setDarkMode(value) })
                            Text(label)
                        }
                    }
                }
            }

            Card(shape = MaterialTheme.shapes.extraLarge, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("App blocking", style = MaterialTheme.typography.titleLarge)
                    Text(
                        "Local-only. Block apps until you earn and redeem the matching local reward.",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Accessibility service", style = MaterialTheme.typography.titleMedium)
                            Text(
                                if (accessibilityEnabled) "Enabled" else "Not enabled",
                                style = MaterialTheme.typography.bodyLarge,
                                color = if (accessibilityEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                            )
                        }
                        if (accessibilityEnabled) {
                            TextButton(onClick = { AppBlockingAccessibility.openAccessibilitySettings(context) }) {
                                Text("Manage")
                            }
                        } else {
                            Button(onClick = { AppBlockingAccessibility.openAccessibilitySettings(context) }) {
                                Text("Enable")
                            }
                        }
                    }

                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Block apps", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "Turn app blocking on or off.",
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = settings.appBlockingEnabled,
                            onCheckedChange = { enabled ->
                                vm.setAppBlockingEnabled(enabled)
                                if (enabled && !accessibilityEnabled) {
                                    AppBlockingAccessibility.openAccessibilitySettings(context)
                                }
                            }
                        )
                    }

                    Text(
                        "Android requires accessibility access so HabitTrove can notice when a blocked app opens and show the blocker. " +
                            "The service only reads the foreground app's package name. Shared rewards cannot block apps.",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Card(shape = MaterialTheme.shapes.extraLarge, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Shared space", style = MaterialTheme.typography.titleLarge)
                    Text(
                        "Pair one partner device. Habits, tasks, and rewards sync through your MQTT broker; each phone keeps its own coin wallet.",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                when (pairing.role) {
                                    DeviceRole.MAIN -> "Main device"
                                    DeviceRole.AGENT -> "Agent device"
                                    DeviceRole.NONE -> "Not paired"
                                },
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                when {
                                    pairing.role == DeviceRole.NONE && pairing.readOnly ->
                                        "Read-only snapshot from the last pairing."
                                    pairing.role == DeviceRole.NONE ->
                                        "The shared space is local until you pair."
                                    pairing.peerName.isNotBlank() ->
                                        "Partner: ${pairing.peerName} · ${if (ui.connected) "connected" else "offline"}"
                                    else -> if (ui.connected) "Partner connected" else "Waiting for partner"
                                },
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (pairing.role != DeviceRole.NONE) {
                            TextButton(onClick = { showUnpairConfirm = true }) { Text("Unpair") }
                        }
                    }

                    when (pairing.role) {
                        DeviceRole.NONE -> {
                            Button(
                                onClick = { vm.createSharedSpace() },
                                modifier = Modifier.fillMaxWidth(),
                            ) { Text("Create shared space") }
                            OutlinedButton(
                                onClick = {
                                    joinCode = ""
                                    showJoinSpace = true
                                },
                                modifier = Modifier.fillMaxWidth(),
                            ) { Text("Join shared space") }
                        }
                        DeviceRole.MAIN -> {
                            Text("Pairing code", style = MaterialTheme.typography.titleMedium)
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    pairing.spaceId,
                                    style = MaterialTheme.typography.headlineSmall,
                                    modifier = Modifier.weight(1f),
                                )
                                IconButton(
                                    onClick = {
                                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                        clipboard.setPrimaryClip(
                                            ClipData.newPlainText("HabitTrove shared space", pairing.spaceId),
                                        )
                                    },
                                ) {
                                    Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy pairing code")
                                }
                            }
                            Text(
                                "Your partner enters this code on their device. Both phones need the same MQTT server and credentials. Completing and redeeming stay disabled until the partner is online.",
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        DeviceRole.AGENT -> {
                            Text(
                                "The main device owns the shared space and custom coin definitions. Your local space is untouched.",
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    if (pairing.readOnly) {
                        Text(
                            "Unpairing kept a read-only snapshot. Clear it below to start a fresh shared space.",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    if (agentLocked) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(Icons.Rounded.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary)
                            Text(
                                "Custom coins are managed by your main device. Unpair to edit them.",
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.tertiary
                            )
                        }
                    }

                    if (pairing.role == DeviceRole.NONE &&
                        (ui.shared.habits.isNotEmpty() || ui.shared.wishlist.isNotEmpty())
                    ) {
                        Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                            TextButton(onClick = { showClearSharedConfirm = true }) {
                                Text("Clear shared space", color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }

            Card(shape = MaterialTheme.shapes.extraLarge, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Sync connection", style = MaterialTheme.typography.titleLarge)
                    Text(
                        "HabitTrove syncs the shared space through Mosquitto over WebSocket. Enter the broker URL and this phone's MQTT credentials.",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    OutlinedTextField(
                        value = mqttUrl,
                        onValueChange = { mqttUrl = it },
                        label = { Text("MQTT WebSocket URL") },
                        placeholder = { Text("wss://mqtt.example.com/mqtt") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = mqttUsername,
                        onValueChange = { mqttUsername = it },
                        label = { Text("MQTT username") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = mqttPassword,
                        onValueChange = { mqttPassword = it },
                        label = { Text("MQTT password") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            when {
                                !ui.isPaired -> "Not paired"
                                settings.mqttUrl.isBlank() -> "MQTT server not configured"
                                ui.connected -> "Connected to partner"
                                else -> "Waiting for partner"
                            },
                            style = MaterialTheme.typography.bodyLarge,
                            color = when {
                                ui.connected -> MaterialTheme.colorScheme.primary
                                settings.mqttUrl.isBlank() -> MaterialTheme.colorScheme.error
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(
                            onClick = { vm.setMqttSettings(mqttUrl, mqttUsername, mqttPassword) },
                        ) { Text("Save") }
                    }

                    if (ui.syncError != null) {
                        Text(
                            ui.syncError,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }

                    Text(
                        "Pangolin can expose Mosquitto at wss://<host>/mqtt. Bypass Pangolin SSO only for that path and let Mosquitto authenticate every device with its username and password.",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Card(shape = MaterialTheme.shapes.extraLarge, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Custom coins", style = MaterialTheme.typography.titleLarge)
                            Text(
                                if (agentLocked) {
                                    "Locked while paired as the agent device."
                                } else {
                                    "Create up to $MAX_CUSTOM_COINS custom coins (emoji + name)."
                                },
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        TextButton(
                            onClick = { showAddCoin = true },
                            enabled = !agentLocked && ui.local.customCoins.size < MAX_CUSTOM_COINS
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null)
                            Spacer(Modifier.width(4.dp))
                            Text("Add")
                        }
                    }

                    if (ui.local.customCoins.isEmpty()) {
                        Text("No custom coins yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        ui.local.customCoins.forEach { coin ->
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text(coin.icon, style = MaterialTheme.typography.titleLarge)
                                Spacer(Modifier.width(10.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(coin.name, style = MaterialTheme.typography.titleMedium)
                                    Text("Balance: ${ui.local.customCoinBalances[coin.id] ?: 0}", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                IconButton(onClick = { vm.deleteCustomCoin(coin.id) }, enabled = !agentLocked) {
                                    Icon(Icons.Rounded.Delete, contentDescription = "Delete ${coin.name}")
                                }
                            }
                        }
                    }
                    Text(
                        if (agentLocked) {
                            "Unpair to add, edit, or delete custom coins."
                        } else {
                            "Deleting a custom coin removes it from habits and rewards too."
                        },
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Card(shape = MaterialTheme.shapes.extraLarge, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("About", style = MaterialTheme.typography.titleLarge)
                    Text("HabitTrove Android", style = MaterialTheme.typography.titleMedium)
                    Text("Version ${BuildConfig.VERSION_NAME} (local-first + shared space over MQTT)", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("Built with Kotlin + Jetpack Compose + Material 3.", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }

    if (showAddCoin) {
        AddCustomCoinDialog(
            onDismiss = { showAddCoin = false },
            onSave = { name, icon ->
                vm.upsertCustomCoin(CustomCoinDef(name = name, icon = icon))
                showAddCoin = false
            }
        )
    }

    if (showJoinSpace) {
        AlertDialog(
            onDismissRequest = { showJoinSpace = false },
            title = { Text("Join shared space") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Enter the code shown on the main device. Your shared space will be replaced by the main device's snapshot; your local space is untouched.")
                    OutlinedTextField(
                        value = joinCode,
                        onValueChange = { value ->
                            joinCode = value.uppercase().filter { it.isLetterOrDigit() }.take(32)
                        },
                        label = { Text("Pairing code") },
                        singleLine = true,
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        vm.joinSharedSpace(joinCode)
                        showJoinSpace = false
                    },
                    enabled = normalizePairingCode(joinCode) != null,
                ) { Text("Join") }
            },
            dismissButton = { TextButton(onClick = { showJoinSpace = false }) { Text("Cancel") } }
        )
    }

    if (showClearSharedConfirm) {
        AlertDialog(
            onDismissRequest = { showClearSharedConfirm = false },
            title = { Text("Clear shared space?") },
            text = { Text("This deletes the shared habits and rewards stored on this device. Local space is untouched.") },
            confirmButton = {
                Button(
                    onClick = {
                        vm.clearSharedSpace()
                        showClearSharedConfirm = false
                    }
                ) { Text("Clear") }
            },
            dismissButton = { TextButton(onClick = { showClearSharedConfirm = false }) { Text("Cancel") } }
        )
    }

    if (showUnpairConfirm) {
        AlertDialog(
            onDismissRequest = { showUnpairConfirm = false },
            title = { Text("Unpair device?") },
            text = {
                Text(
                    if (pairing.role == DeviceRole.AGENT) {
                        "The shared space becomes read-only and your custom coins unlock. Your local space is untouched."
                    } else {
                        "You stop sharing with this partner. Your shared items stay editable and can be paired with a new partner."
                    }
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        vm.unpair()
                        showUnpairConfirm = false
                    }
                ) { Text("Unpair") }
            },
            dismissButton = { TextButton(onClick = { showUnpairConfirm = false }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun AddCustomCoinDialog(onDismiss: () -> Unit, onSave: (String, String) -> Unit) {
    var name by remember { mutableStateOf("") }
    var icon by remember { mutableStateOf("⭐") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New custom coin") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(value = icon, onValueChange = { icon = it }, label = { Text("Icon (emoji)") }, singleLine = true)
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Name") }, singleLine = true)
            }
        },
        confirmButton = {
            Button(onClick = { if (name.isNotBlank() && icon.isNotBlank()) onSave(name.trim(), icon.trim()) }, enabled = name.isNotBlank() && icon.isNotBlank()) {
                Text("Save")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
