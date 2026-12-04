package dev.mrf.habittrove.data.local

import android.content.Context
import dev.mrf.habittrove.data.model.AppState
import dev.mrf.habittrove.data.model.CoinTransaction
import dev.mrf.habittrove.data.model.Habit
import dev.mrf.habittrove.data.model.TransactionType
import dev.mrf.habittrove.data.model.WishlistItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.time.Instant

class AppStateStore(private val context: Context) {
    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true; encodeDefaults = true }
    private val mutex = Mutex()
    private val file: File get() = File(context.filesDir, "habittrove-state.json")

    private val _state = MutableStateFlow(AppState())
    val state: StateFlow<AppState> = _state.asStateFlow()

    suspend fun load() {
        val loaded = withContext(Dispatchers.IO) {
            if (!file.exists()) {
                seed().also { saveLocked(it) }
            } else {
                runCatching { json.decodeFromString<AppState>(file.readText()) }
                    .getOrElse { seed().also { s -> saveLocked(s) } }
            }
        }
        _state.value = loaded
    }

    suspend fun update(transform: (AppState) -> AppState) {
        val newState = mutex.withLock {
            val next = transform(_state.value)
            withContext(Dispatchers.IO) { saveLocked(next) }
            next
        }
        _state.value = newState
    }

    private fun saveLocked(state: AppState) {
        file.writeText(json.encodeToString(state))
    }

    private fun seed(): AppState {
        val habits = listOf(
            Habit(name = "Drink water", description = "8 glasses a day", coinReward = 5, targetCompletions = 8, frequency = "daily", pinned = true),
            Habit(name = "Read 20 minutes", description = "A little every day", coinReward = 15, frequency = "daily"),
            Habit(name = "Exercise", description = "Move your body", coinReward = 20, frequency = "daily"),
            Habit(name = "Weekly review", description = "Plan the week ahead", coinReward = 30, frequency = "weekly"),
        )
        val wishlist = listOf(
            WishlistItem(name = "Coffee treat", description = "Your favorite coffee", coinCost = 50),
            WishlistItem(name = "Movie night", description = "Guilt-free movie evening", coinCost = 120),
            WishlistItem(name = "New book", description = "Pick something fun", coinCost = 200),
        )
        val welcome = CoinTransaction(
            amount = 20,
            type = TransactionType.MANUAL_ADJUSTMENT,
            description = "Welcome bonus",
            timestamp = Instant.now().toString(),
        )
        return AppState(habits = habits, wishlist = wishlist, transactions = listOf(welcome))
    }
}
