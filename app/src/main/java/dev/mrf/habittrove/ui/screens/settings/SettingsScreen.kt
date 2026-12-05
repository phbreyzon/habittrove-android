package dev.mrf.habittrove.ui.screens.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import dev.mrf.habittrove.BuildConfig
import dev.mrf.habittrove.data.model.AppState
import dev.mrf.habittrove.data.model.CustomCoinDef
import dev.mrf.habittrove.data.model.MAX_CUSTOM_COINS
import dev.mrf.habittrove.service.AppBlockingAccessibility
import dev.mrf.habittrove.ui.HabitTroveViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(state: AppState, vm: HabitTroveViewModel) {
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val context = LocalContext.current
    var serverUrl by remember(state.settings.serverUrl) { mutableStateOf(state.settings.serverUrl) }
    var showAddCoin by remember { mutableStateOf(false) }
    var accessibilityEnabled by remember { mutableStateOf(AppBlockingAccessibility.isServiceEnabled(context)) }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        accessibilityEnabled = AppBlockingAccessibility.isServiceEnabled(context)
    }

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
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
                        Switch(checked = state.settings.dynamicColor, onCheckedChange = vm::setDynamicColor)
                    }
                    Spacer(Modifier.height(4.dp))
                    Text("Theme", style = MaterialTheme.typography.titleMedium)
                    listOf("system" to "System", "light" to "Light", "dark" to "Dark").forEach { (value, label) ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = state.settings.darkMode == value, onClick = { vm.setDarkMode(value) })
                            Text(label)
                        }
                    }
                }
            }

            Card(shape = MaterialTheme.shapes.extraLarge, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("App blocking", style = MaterialTheme.typography.titleLarge)
                    Text(
                        "Block apps until you earn and redeem the matching reward.",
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
                            checked = state.settings.appBlockingEnabled,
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
                            "The service only reads the foreground app's package name.",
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
                            Text("Create up to $MAX_CUSTOM_COINS custom coins (emoji + name).", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        TextButton(onClick = { showAddCoin = true }, enabled = state.customCoins.size < MAX_CUSTOM_COINS) {
                            Icon(Icons.Rounded.Add, contentDescription = null)
                            Spacer(Modifier.width(4.dp))
                            Text("Add")
                        }
                    }

                    if (state.customCoins.isEmpty()) {
                        Text("No custom coins yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        state.customCoins.forEach { coin ->
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text(coin.icon, style = MaterialTheme.typography.titleLarge)
                                Spacer(Modifier.width(10.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(coin.name, style = MaterialTheme.typography.titleMedium)
                                    Text("Balance: ${state.customCoinBalances[coin.id] ?: 0}", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                IconButton(onClick = { vm.deleteCustomCoin(coin.id) }) {
                                    Icon(Icons.Rounded.Delete, contentDescription = "Delete ${coin.name}")
                                }
                            }
                        }
                    }
                    Text(
                        "Deleting a custom coin removes it from habits and rewards too.",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Card(shape = MaterialTheme.shapes.extraLarge, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Sync (coming next)", style = MaterialTheme.typography.titleLarge)
                    Text(
                        "This prototype is local-first. Server sync will connect to your HabitTrove instance (e.g. phbreyzon/habittrove).",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = serverUrl,
                        onValueChange = { serverUrl = it },
                        label = { Text("Server URL") },
                        placeholder = { Text("https://habits.example.com") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                        TextButton(onClick = { vm.setServerUrl(serverUrl.trim()) }) { Text("Save URL") }
                    }
                }
            }

            Card(shape = MaterialTheme.shapes.extraLarge, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("About", style = MaterialTheme.typography.titleLarge)
                    Text("HabitTrove Android", style = MaterialTheme.typography.titleMedium)
                    Text("Version ${BuildConfig.VERSION_NAME} (local-first prototype)", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
