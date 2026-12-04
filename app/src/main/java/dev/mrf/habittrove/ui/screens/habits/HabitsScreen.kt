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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.Undo
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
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
import dev.mrf.habittrove.data.model.Habit
import dev.mrf.habittrove.data.model.balance
import dev.mrf.habittrove.data.model.completedToday
import dev.mrf.habittrove.data.model.isCompletedToday
import dev.mrf.habittrove.data.model.streak
import dev.mrf.habittrove.ui.HabitTroveViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HabitsScreen(state: AppState, vm: HabitTroveViewModel) {
    var showAdd by remember { mutableStateOf(false) }
    var showTasks by remember { mutableStateOf(false) }
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    val items = state.habits.filter { !it.archived && it.isTask == showTasks }
        .sortedWith(compareByDescending<Habit> { it.pinned }.thenBy { it.name.lowercase() })

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            LargeTopAppBar(
                title = {
                    Column {
                        Text(if (showTasks) "Tasks" else "Habits")
                        Text(
                            "${state.balance()} coins",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                actions = {
                    TextButton(onClick = { showTasks = !showTasks }) {
                        Text(if (showTasks) "Show habits" else "Show tasks")
                    }
                },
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
            item { Spacer(Modifier.height(4.dp)) }
            if (items.isEmpty()) {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                    ) {
                        Column(Modifier.padding(24.dp)) {
                            Text("Nothing here yet", style = MaterialTheme.typography.titleLarge)
                            Spacer(Modifier.height(8.dp))
                            Text(
                                if (showTasks) "Add a task to get started." else "Add a habit and start earning coins.",
                                style = MaterialTheme.typography.bodyLarge
                            )
                        }
                    }
                }
            }
            items(items, key = { it.id }) { habit ->
                HabitCard(
                    habit = habit,
                    onComplete = { vm.completeHabit(habit) },
                    onUndo = { vm.undoHabit(habit) },
                    onArchive = { vm.archiveHabit(habit.id, !habit.archived) }
                )
            }
            item { Spacer(Modifier.height(88.dp)) }
        }
    }

    if (showAdd) {
        AddHabitDialog(
            isTask = showTasks,
            onDismiss = { showAdd = false },
            onSave = { name, desc, reward, target ->
                vm.upsertHabit(
                    Habit(
                        name = name,
                        description = desc,
                        coinReward = reward,
                        targetCompletions = target,
                        isTask = showTasks,
                        frequency = if (showTasks) "daily" else "daily"
                    )
                )
                showAdd = false
            }
        )
    }
}

@Composable
private fun HabitCard(habit: Habit, onComplete: () -> Unit, onUndo: () -> Unit, onArchive: () -> Unit) {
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
                    StatPill("${doneToday}/${habit.targetCompletions} today")
                    if (habit.streak() > 0) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.LocalFireDepartment, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.tertiary)
                            Text("${habit.streak()}d", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.tertiary)
                        }
                    }
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledIconButton(
                    onClick = onComplete,
                    shape = CircleShape,
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = if (completed) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondaryContainer
                    )
                ) {
                    Icon(Icons.Rounded.Check, contentDescription = "Complete")
                }
                if (doneToday > 0) {
                    TextButton(onClick = onUndo) {
                        Icon(Icons.Rounded.Undo, contentDescription = null, modifier = Modifier.size(16.dp))
                        Text("Undo")
                    }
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
private fun AddHabitDialog(isTask: Boolean, onDismiss: () -> Unit, onSave: (String, String, Int, Int) -> Unit) {
    var name by remember { mutableStateOf("") }
    var desc by remember { mutableStateOf("") }
    var reward by remember { mutableStateOf("10") }
    var target by remember { mutableStateOf("1") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isTask) "New task" else "New habit") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Name") }, singleLine = true)
                OutlinedTextField(value = desc, onValueChange = { desc = it }, label = { Text("Description") })
                OutlinedTextField(value = reward, onValueChange = { reward = it.filter(Char::isDigit) }, label = { Text("Coin reward") }, singleLine = true)
                OutlinedTextField(value = target, onValueChange = { target = it.filter(Char::isDigit) }, label = { Text("Target per day") }, singleLine = true)
            }
        },
        confirmButton = {
            Button(onClick = { if (name.isNotBlank()) onSave(name.trim(), desc.trim(), reward.toIntOrNull() ?: 10, (target.toIntOrNull() ?: 1).coerceAtLeast(1)) }, enabled = name.isNotBlank()) {
                Text("Save")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
