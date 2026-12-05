package dev.mrf.habittrove.ui.screens.habits

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.mrf.habittrove.R
import dev.mrf.habittrove.data.model.AppState
import dev.mrf.habittrove.data.model.CustomCoinAmount
import dev.mrf.habittrove.data.model.Habit
import dev.mrf.habittrove.data.model.balance
import dev.mrf.habittrove.data.model.completedToday
import dev.mrf.habittrove.data.model.isCompletedToday
import dev.mrf.habittrove.data.model.streak
import dev.mrf.habittrove.ui.HabitTroveViewModel

private val PixelFont = FontFamily(Font(R.font.press_start_2p))

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HabitsScreen(state: AppState, vm: HabitTroveViewModel) {
    var showAdd by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Habit?>(null) }
    var pendingDelete by remember { mutableStateOf<Habit?>(null) }
    var showTasks by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()

    val items = state.habits.filter { !it.archived && it.isTask == showTasks }
        .filter { query.isBlank() || it.name.contains(query, ignoreCase = true) || it.description.contains(query, ignoreCase = true) }
        .sortedWith(compareByDescending<Habit> { it.pinned }.thenBy { it.name.lowercase() })

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            TopAppBar(
                title = { Text("HabitTrove") },
                scrollBehavior = scrollBehavior
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { showAdd = true },
                icon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                text = { Text(if (showTasks) "Add task" else "Add habit") }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text(if (showTasks) "Search Tasks" else "Search Habits") },
                    singleLine = true,
                    shape = MaterialTheme.shapes.extraLarge
                )
            }
            item {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.weight(1f)) {
                        SegmentedButton(
                            selected = !showTasks,
                            onClick = { showTasks = false },
                            shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                            icon = {},
                            label = { Text("Habits") }
                        )
                        SegmentedButton(
                            selected = showTasks,
                            onClick = { showTasks = true },
                            shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                            icon = {},
                            label = { Text("Tasks") }
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    BalanceSummary(state = state)
                }
            }
            if (items.isEmpty()) {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                    ) {
                        Column(Modifier.padding(24.dp)) {
                            Text(if (query.isNotBlank()) "No matches" else "Nothing here yet", style = MaterialTheme.typography.titleLarge)
                            Spacer(Modifier.height(8.dp))
                            Text(
                                if (query.isNotBlank()) "Try a different search."
                                else if (showTasks) "Add a task to get started." else "Add a habit and start earning coins.",
                                style = MaterialTheme.typography.bodyLarge
                            )
                        }
                    }
                }
            }
            items(items, key = { it.id }) { habit ->
                HabitCard(
                    habit = habit,
                    state = state,
                    onComplete = { vm.completeHabit(habit) },
                    onUndo = { vm.undoHabit(habit) },
                    onEdit = { editing = habit }
                )
            }
            item { Spacer(Modifier.height(88.dp)) }
        }
    }

    if (showAdd) {
        HabitDialog(
            title = if (showTasks) "New task" else "New habit",
            initial = null,
            isTask = showTasks,
            state = state,
            onDismiss = { showAdd = false },
            onSave = { habit -> vm.upsertHabit(habit); showAdd = false },
            onDelete = null
        )
    }

    editing?.let { habit ->
        HabitDialog(
            title = if (habit.isTask) "Edit task" else "Edit habit",
            initial = habit,
            isTask = habit.isTask,
            state = state,
            onDismiss = { editing = null },
            onSave = { updated -> vm.upsertHabit(updated); editing = null },
            onDelete = {
                pendingDelete = habit
                editing = null
            }
        )
    }

    pendingDelete?.let { habit ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("Delete ${if (habit.isTask) "task" else "habit"}?") },
            text = { Text("Delete \"${habit.name}\"? This can't be undone.") },
            confirmButton = {
                Button(
                    onClick = { vm.deleteHabit(habit.id); pendingDelete = null },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { pendingDelete = null }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun BalanceSummary(state: AppState) {
    val entries = buildList {
        add("🪙" to state.balance())
        state.customCoins.forEach { coin -> add(coin.icon to (state.customCoinBalances[coin.id] ?: 0)) }
    }
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.secondaryContainer
    ) {
        Column(Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            entries.chunked(3).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.forEach { (icon, amount) ->
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(icon, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSecondaryContainer)
                            Text(
                                amount.toString(),
                                style = MaterialTheme.typography.labelLarge.copy(fontFamily = PixelFont, fontSize = 11.sp),
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HabitCard(habit: Habit, state: AppState, onComplete: () -> Unit, onUndo: () -> Unit, onEdit: () -> Unit) {
    val doneToday = habit.completedToday()
    val completed = habit.isCompletedToday()
    val container by animateColorAsState(
        if (completed) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
        label = "habitCard"
    )
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = container)
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(habit.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                if (habit.description.isNotBlank()) {
                    Text(habit.description, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    StatPill("🪙 ${habit.coinReward}")
                    habit.customCoinRewards.forEach { reward ->
                        val def = state.customCoins.find { it.id == reward.coinId } ?: return@forEach
                        StatPill("${def.icon} ${reward.amount}")
                    }
                    StatPill("${doneToday}/${habit.targetCompletions} today")
                    if (habit.streak() > 0) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.LocalFireDepartment, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.tertiary)
                            Text("${habit.streak()}d", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.tertiary)
                        }
                    }
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                FilledIconButton(
                    onClick = onComplete,
                    shape = CircleShape,
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = if (completed) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondaryContainer
                    )
                ) {
                    Icon(Icons.Rounded.Check, contentDescription = "Complete")
                }
                IconButton(onClick = onEdit) { Icon(Icons.Rounded.Edit, contentDescription = "Edit") }
                if (doneToday > 0) {
                    TextButton(onClick = onUndo) { Text("Undo") }
                }
            }
        }
    }
}

@Composable
private fun StatPill(text: String) {
    Surface(
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.7f)
    ) {
        Text(text, modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp), style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun HabitDialog(
    title: String,
    initial: Habit?,
    isTask: Boolean,
    state: AppState,
    onDismiss: () -> Unit,
    onSave: (Habit) -> Unit,
    onDelete: (() -> Unit)? = null
) {
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var desc by remember { mutableStateOf(initial?.description ?: "") }
    var reward by remember { mutableStateOf(initial?.coinReward ?: 10) }
    var target by remember { mutableStateOf(initial?.targetCompletions ?: 1) }
    var customRewards by remember {
        mutableStateOf(
            state.customCoins.associate { def ->
                def.id to (initial?.customCoinRewards?.find { it.coinId == def.id }?.amount ?: 0)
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
                dev.mrf.habittrove.ui.components.AmountStepper(label = "Coin reward", value = reward, onValueChange = { reward = it }, min = 1)
                dev.mrf.habittrove.ui.components.AmountStepper(label = "Target per day", value = target, onValueChange = { target = it }, min = 1)
                if (state.customCoins.isNotEmpty()) {
                    Text("Custom coin rewards (optional)", style = MaterialTheme.typography.titleMedium)
                    state.customCoins.forEach { coin ->
                        dev.mrf.habittrove.ui.components.AmountStepper(
                            label = "${coin.icon} ${coin.name}",
                            value = customRewards[coin.id] ?: 0,
                            onValueChange = { v -> customRewards = customRewards + (coin.id to v) },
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
                        val rewards = customRewards.mapNotNull { (id, amt) ->
                            if (amt > 0) CustomCoinAmount(coinId = id, amount = amt) else null
                        }
                        onSave(
                            (initial ?: Habit(name = name.trim(), isTask = isTask)).copy(
                                name = name.trim(),
                                description = desc.trim(),
                                coinReward = reward.coerceAtLeast(1),
                                targetCompletions = target.coerceAtLeast(1),
                                customCoinRewards = rewards,
                                isTask = isTask
                            )
                        )
                    }
                }, enabled = name.isNotBlank()) { Text("Save") }
            }
        },
        dismissButton = null
    )
}
