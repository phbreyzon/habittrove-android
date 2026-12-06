package dev.mrf.habittrove.ui.screens.coins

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.mrf.habittrove.data.model.SpaceKind
import dev.mrf.habittrove.data.model.balance
import dev.mrf.habittrove.ui.HabitTroveUiState
import dev.mrf.habittrove.ui.HabitTroveViewModel
import dev.mrf.habittrove.R
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.sp
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.abs

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CoinsScreen(ui: HabitTroveUiState, vm: HabitTroveViewModel) {
    val state = ui.state
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val balance = state.balance()
    val metricTypes = setOf(
        dev.mrf.habittrove.data.model.TransactionType.MANUAL_ADJUSTMENT,
        dev.mrf.habittrove.data.model.TransactionType.WISH_REDEMPTION,
    )
    val earned = state.transactions.filter { it.amount > 0 && it.type in metricTypes }.sumOf { it.amount }
    val spent = -state.transactions.filter { it.amount < 0 && it.type in metricTypes }.sumOf { it.amount }

    var amountText by rememberSaveable { mutableStateOf("0") }
    var note by rememberSaveable { mutableStateOf("") }
    val amount = amountText.toIntOrNull() ?: 0

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        contentWindowInsets = WindowInsets(0),
        topBar = { LargeTopAppBar(title = { Text("Coins") }, scrollBehavior = scrollBehavior) }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.extraLarge,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
                ) {
                    Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        Text("Current balance", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onPrimaryContainer)
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("🪙", style = MaterialTheme.typography.headlineLarge, color = MaterialTheme.colorScheme.onPrimaryContainer)
                            Text(balance.toString(), style = MaterialTheme.typography.headlineLarge.copy(fontFamily = FontFamily(Font(R.font.matrixtype))), fontWeight = FontWeight.ExtraBold, color = MaterialTheme.colorScheme.onPrimaryContainer)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            Stat("Earned", earned)
                            Stat("Spent", spent)
                        }

                        Text("Manual adjustments", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            FilledTonalIconButton(onClick = { amountText = ((amountText.toIntOrNull() ?: 0) - 1).toString() }) {
                                Icon(Icons.Rounded.Remove, contentDescription = "Decrease")
                            }
                            OutlinedTextField(
                                value = amountText,
                                onValueChange = { v ->
                                    if (v.isEmpty() || v == "-" || v.toIntOrNull() != null) amountText = v
                                },
                                modifier = Modifier.weight(1f),
                                singleLine = true,
                                textStyle = MaterialTheme.typography.titleLarge.copy(textAlign = TextAlign.Center),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                suffix = { Text("🪙") }
                            )
                            FilledTonalIconButton(onClick = { amountText = ((amountText.toIntOrNull() ?: 0) + 1).toString() }) {
                                Icon(Icons.Rounded.Add, contentDescription = "Increase")
                            }
                        }

                        OutlinedTextField(
                            value = note,
                            onValueChange = { note = it },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("Note (optional)") },
                            singleLine = true
                        )

                        Button(
                            onClick = {
                                if (amount != 0) {
                                    vm.addManualCoins(amount, note.trim())
                                    amountText = "0"
                                    note = ""
                                }
                            },
                            enabled = amount != 0,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            val label = when {
                                amount > 0 -> "Add ${amount} coins"
                                amount < 0 -> "Remove ${abs(amount)} coins"
                                else -> "Add / remove coins"
                            }
                            Text(label)
                        }
                    }
                }
            }

            if (ui.isShared) {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer)
                    ) {
                        Text(
                            "Shared actions use this device's wallet. Your partner's earnings and spending stay on their device.",
                            modifier = Modifier.padding(16.dp),
                            style = MaterialTheme.typography.bodyLarge
                        )
                    }
                }
            }

            if (state.customCoins.isNotEmpty()) {
                item { Text("Custom coins", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 8.dp)) }
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.extraLarge,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                    ) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            state.customCoins.forEach { coin ->
                                val bal = state.customCoinBalances[coin.id] ?: 0
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    Text("${coin.icon} ${coin.name}", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                                    Text(bal.toString(), style = MaterialTheme.typography.titleLarge.copy(fontFamily = FontFamily(Font(R.font.matrixtype)), fontSize = 16.sp), fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }

            item { Text("History", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 8.dp)) }
            val txs = state.transactions.sortedByDescending { it.timestamp }
            if (txs.isEmpty()) {
                item { Text("No transactions yet.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            items(txs.take(100), key = { it.id }) { tx ->
                Card(modifier = Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
                    Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(tx.description, style = MaterialTheme.typography.titleMedium)
                            Text(
                                formatTs(tx.timestamp) + if (tx.space == SpaceKind.SHARED) " · Shared" else "",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            (if (tx.amount > 0) "+" else "") + tx.amount.toString(),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = if (tx.amount >= 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}

@Composable
private fun Stat(label: String, value: Int) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onPrimaryContainer)
        Text(value.toString(), style = MaterialTheme.typography.titleLarge.copy(fontFamily = FontFamily(Font(R.font.matrixtype)), fontSize = 16.sp), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimaryContainer)
    }
}

private fun formatTs(ts: String): String = runCatching {
    Instant.parse(ts).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("MMM d, HH:mm"))
}.getOrElse { ts }
