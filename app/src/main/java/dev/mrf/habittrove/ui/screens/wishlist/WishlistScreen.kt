package dev.mrf.habittrove.ui.screens.wishlist

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CardGiftcard
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.mrf.habittrove.data.model.AppState
import dev.mrf.habittrove.data.model.CustomCoinAmount
import dev.mrf.habittrove.data.model.WishlistItem
import dev.mrf.habittrove.data.model.canAfford
import dev.mrf.habittrove.data.model.redeemedToday
import dev.mrf.habittrove.ui.HabitTroveUiState
import dev.mrf.habittrove.ui.HabitTroveViewModel
import dev.mrf.habittrove.ui.components.AppIcon
import dev.mrf.habittrove.ui.components.BalanceSummary
import dev.mrf.habittrove.ui.components.InstalledAppsPickerDialog
import dev.mrf.habittrove.ui.components.SharedSpaceBanner
import dev.mrf.habittrove.ui.components.SpaceFabStack
import dev.mrf.habittrove.ui.components.rememberFabHideBehavior

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WishlistScreen(ui: HabitTroveUiState, vm: HabitTroveViewModel) {
    val state = ui.state
    val isShared = ui.isShared
    val sharedReadOnly = isShared && ui.readOnly
    val canRedeem = !isShared || ui.sharedActionsEnabled
    var showAdd by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<WishlistItem?>(null) }
    var pendingDelete by remember { mutableStateOf<WishlistItem?>(null) }
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val fabHideBehavior = rememberFabHideBehavior()

    Scaffold(
        modifier = Modifier
            .nestedScroll(scrollBehavior.nestedScrollConnection)
            .nestedScroll(fabHideBehavior),
        contentWindowInsets = WindowInsets(0),
        topBar = {
            LargeTopAppBar(
                title = { Text(if (isShared) "Shared Rewards" else "Rewards") },
                actions = { BalanceSummary(state = state, modifier = Modifier.padding(end = 8.dp)) },
                scrollBehavior = scrollBehavior
            )
        },
        floatingActionButton = {
            SpaceFabStack(
                onSwitchSpace = vm::toggleSpace,
                addLabel = "Add reward",
                onAdd = { showAdd = true },
                showAdd = !sharedReadOnly,
                hideBehavior = fabHideBehavior,
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item { Spacer(Modifier.height(4.dp)) }
            item { SharedSpaceBanner(ui = ui) }
            if (state.wishlist.isEmpty()) {
                item {
                    Card(modifier = Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                        Column(Modifier.padding(24.dp)) {
                            Text("No rewards yet", style = MaterialTheme.typography.titleLarge)
                            Spacer(Modifier.height(8.dp))
                            Text(
                                when {
                                    sharedReadOnly -> "This shared space is read-only."
                                    isShared && !ui.isPaired -> "Pair a device in Settings to start sharing rewards."
                                    else -> "Add something to look forward to."
                                },
                                style = MaterialTheme.typography.bodyLarge
                            )
                        }
                    }
                }
            }
            items(state.wishlist.filter { !it.archived }, key = { it.id }) { item ->
                RewardCard(
                    item = item,
                    state = state,
                    canRedeem = canRedeem,
                    readOnly = sharedReadOnly,
                    onRedeem = { vm.redeem(item) },
                    onEdit = { editing = item }
                )
            }
            item { Spacer(Modifier.height(88.dp)) }
        }
    }

    if (showAdd) {
        RewardDialog(
            title = "New reward",
            initial = null,
            state = state,
            allowAppBlocking = !isShared,
            onDismiss = { showAdd = false },
            onSave = { item -> vm.upsertWishlist(item); showAdd = false },
            onDelete = null
        )
    }

    editing?.let { item ->
        RewardDialog(
            title = "Edit reward",
            initial = item,
            state = state,
            allowAppBlocking = !isShared,
            onDismiss = { editing = null },
            onSave = { updated -> vm.upsertWishlist(updated); editing = null },
            onDelete = {
                pendingDelete = item
                editing = null
            }
        )
    }

    pendingDelete?.let { item ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("Delete reward?") },
            text = { Text("Delete \"${item.name}\"? This can't be undone.") },
            confirmButton = {
                Button(
                    onClick = { vm.deleteWishlist(item.id); pendingDelete = null },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { pendingDelete = null }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun RewardCard(
    item: WishlistItem,
    state: AppState,
    canRedeem: Boolean,
    readOnly: Boolean,
    onRedeem: () -> Unit,
    onEdit: () -> Unit,
) {
    val affordable = state.canAfford(item)
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.CardGiftcard, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary)
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(item.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                if (item.description.isNotBlank()) {
                    Text(item.description, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.height(4.dp))
                val customCostText = item.customCoinCosts.mapNotNull { cost ->
                    val def = state.customCoins.find { it.id == cost.coinId } ?: return@mapNotNull null
                    "${def.icon} ${cost.amount}"
                }
                val costParts = buildList {
                    add("🪙 ${item.coinCost}")
                    addAll(customCostText)
                }
                val redeemedToday = state.redeemedToday(item)
                val limitText = "today ${redeemedToday}/${item.dailyRedeemLimit}"
                Text(costParts.joinToString("  ") + " · $limitText", style = MaterialTheme.typography.labelLarge)
            }
            IconButton(onClick = onEdit, enabled = !readOnly) { Icon(Icons.Rounded.Edit, contentDescription = "Edit") }
            Button(
                onClick = onRedeem,
                enabled = affordable && canRedeem && !readOnly,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.tertiary,
                    contentColor = MaterialTheme.colorScheme.onTertiary,
                    disabledContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                    disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant
                )
            ) { Text("Redeem") }
        }
    }
}

@Composable
private fun RewardDialog(
    title: String,
    initial: WishlistItem?,
    state: AppState,
    allowAppBlocking: Boolean,
    onDismiss: () -> Unit,
    onSave: (WishlistItem) -> Unit,
    onDelete: (() -> Unit)? = null
) {
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var desc by remember { mutableStateOf(initial?.description ?: "") }
    var cost by remember { mutableStateOf(initial?.coinCost ?: 50) }
    var dailyLimit by remember { mutableStateOf(initial?.dailyRedeemLimit ?: 1) }
    var blocksApps by remember { mutableStateOf(allowAppBlocking && (initial?.blocksApps ?: false)) }
    var selectedPackages by remember {
        mutableStateOf(if (allowAppBlocking) initial?.blockedPackages?.toSet() ?: emptySet() else emptySet())
    }
    var showAppPicker by remember { mutableStateOf(false) }
    var customCosts by remember {
        mutableStateOf(
            state.customCoins.associate { def ->
                def.id to (initial?.customCoinCosts?.find { it.coinId == def.id }?.amount ?: 0)
            }
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Name") }, singleLine = true)
                OutlinedTextField(value = desc, onValueChange = { desc = it }, label = { Text("Description") })
                dev.mrf.habittrove.ui.components.AmountStepper(label = "Coin cost", value = cost, onValueChange = { cost = it }, min = 1)
                dev.mrf.habittrove.ui.components.AmountStepper(label = "Daily redeem limit", value = dailyLimit, onValueChange = { dailyLimit = it }, min = 1)

                if (allowAppBlocking) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { blocksApps = !blocksApps }
                            .padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = blocksApps,
                            onCheckedChange = { blocksApps = it }
                        )
                        Column(Modifier.padding(start = 4.dp)) {
                            Text("Block access to App", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "Apps stay blocked until this reward is redeemed.",
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    if (blocksApps) {
                        Box(modifier = Modifier.fillMaxWidth()) {
                            OutlinedTextField(
                                value = "",
                                onValueChange = {},
                                readOnly = true,
                                singleLine = true,
                                placeholder = {
                                    if (selectedPackages.isEmpty()) {
                                        Text("select App(s)")
                                    }
                                },
                                modifier = Modifier.fillMaxWidth()
                            )
                            if (selectedPackages.isNotEmpty()) {
                                Row(
                                    modifier = Modifier
                                        .matchParentSize()
                                        .padding(horizontal = 16.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    selectedPackages.take(6).forEach { pkg ->
                                        AppIcon(packageName = pkg, sizeDp = 28)
                                    }
                                    if (selectedPackages.size > 6) {
                                        Text(
                                            "+${selectedPackages.size - 6}",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .matchParentSize()
                                    .clickable { showAppPicker = true }
                            )
                        }
                        Text(
                            "Redeeming this reward unlocks the selected apps until midnight.",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    Text(
                        "App blocking is only available for local rewards. Shared rewards never block apps.",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (state.customCoins.isNotEmpty()) {
                    Text("Custom coin requirements (optional)", style = MaterialTheme.typography.titleMedium)
                    state.customCoins.forEach { coin ->
                        dev.mrf.habittrove.ui.components.AmountStepper(
                            label = "${coin.icon} ${coin.name}",
                            value = customCosts[coin.id] ?: 0,
                            onValueChange = { v -> customCosts = customCosts + (coin.id to v) },
                            min = 0
                        )
                    }
                }
            }
        },
        confirmButton = {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (onDelete != null) {
                    TextButton(
                        onClick = onDelete,
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                    ) { Text("Delete") }
                }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onDismiss) { Text("Cancel") }
                Spacer(Modifier.width(8.dp))
                Button(onClick = {
                    if (name.isNotBlank()) {
                        val costs = customCosts.mapNotNull { (id, amt) ->
                            if (amt > 0) CustomCoinAmount(coinId = id, amount = amt) else null
                        }
                        val blockApps = allowAppBlocking && blocksApps && selectedPackages.isNotEmpty()
                        onSave(
                            (initial ?: WishlistItem(name = name.trim())).copy(
                                name = name.trim(),
                                description = desc.trim(),
                                coinCost = cost.coerceAtLeast(1),
                                dailyRedeemLimit = dailyLimit.coerceAtLeast(1),
                                customCoinCosts = costs,
                                blocksApps = blockApps,
                                blockedPackages = if (blockApps) selectedPackages.toList() else emptyList()
                            )
                        )
                    }
                }, enabled = name.isNotBlank() && (!blocksApps || selectedPackages.isNotEmpty())) { Text("Save") }
            }
        },
        dismissButton = null
    )

    if (allowAppBlocking && showAppPicker) {
        InstalledAppsPickerDialog(
            initiallySelected = selectedPackages,
            onDismiss = { showAppPicker = false },
            onSave = { selection ->
                selectedPackages = selection
                showAppPicker = false
            }
        )
    }
}
