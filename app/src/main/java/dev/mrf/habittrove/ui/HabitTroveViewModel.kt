package dev.mrf.habittrove.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import dev.mrf.habittrove.HabitTroveApp
import dev.mrf.habittrove.data.local.AppStateStore
import dev.mrf.habittrove.data.model.AppState
import dev.mrf.habittrove.data.model.CoinTransaction
import dev.mrf.habittrove.data.model.CustomCoinDef
import dev.mrf.habittrove.data.model.Habit
import dev.mrf.habittrove.data.model.MAX_CUSTOM_COINS
import dev.mrf.habittrove.data.model.TransactionType
import dev.mrf.habittrove.data.model.WishlistItem
import dev.mrf.habittrove.data.model.appAccessEndOfDayMillis
import dev.mrf.habittrove.data.model.canAfford
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class HabitTroveViewModel(private val store: AppStateStore) : ViewModel() {
    val state: StateFlow<AppState> = store.state.stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(5000), AppState()
    )

    init {
        viewModelScope.launch { store.load() }
    }

    fun completeHabit(habit: Habit) {
        viewModelScope.launch {
            store.update { s ->
                val now = Instant.now().toString()
                val habits = s.habits.map { h ->
                    if (h.id == habit.id) h.copy(completions = h.completions + now) else h
                }
                val tx = CoinTransaction(
                    amount = habit.coinReward,
                    type = if (habit.isTask) TransactionType.TASK_COMPLETION else TransactionType.HABIT_COMPLETION,
                    description = "Completed: ${habit.name}",
                    timestamp = now,
                    relatedItemId = habit.id,
                )
                val balances = s.customCoinBalances.toMutableMap()
                habit.customCoinRewards.forEach { r ->
                    if (s.customCoins.any { it.id == r.coinId } && r.amount > 0) {
                        balances[r.coinId] = (balances[r.coinId] ?: 0) + r.amount
                    }
                }
                s.copy(habits = habits, transactions = s.transactions + tx, customCoinBalances = balances)
            }
        }
    }

    fun undoHabit(habit: Habit) {
        viewModelScope.launch {
            store.update { s ->
                val zone = ZoneId.systemDefault()
                val today = LocalDate.now(zone)
                val idx = habit.completions.indexOfLast { ts ->
                    runCatching { Instant.parse(ts).atZone(zone).toLocalDate() == today }.getOrDefault(false)
                }
                if (idx == -1) return@update s
                val newCompletions = habit.completions.toMutableList().also { it.removeAt(idx) }
                val habits = s.habits.map { h -> if (h.id == habit.id) h.copy(completions = newCompletions) else h }
                val tx = CoinTransaction(
                    amount = -habit.coinReward,
                    type = if (habit.isTask) TransactionType.TASK_UNDO else TransactionType.HABIT_UNDO,
                    description = "Undo: ${habit.name}",
                    timestamp = Instant.now().toString(),
                    relatedItemId = habit.id,
                )
                val balances = s.customCoinBalances.toMutableMap()
                habit.customCoinRewards.forEach { r ->
                    if (s.customCoins.any { it.id == r.coinId } && r.amount > 0) {
                        balances[r.coinId] = ((balances[r.coinId] ?: 0) - r.amount).coerceAtLeast(0)
                    }
                }
                s.copy(habits = habits, transactions = s.transactions + tx, customCoinBalances = balances)
            }
        }
    }

    fun upsertHabit(habit: Habit) {
        viewModelScope.launch {
            store.update { s ->
                val exists = s.habits.any { it.id == habit.id }
                val habits = if (exists) s.habits.map { if (it.id == habit.id) habit else it } else s.habits + habit
                s.copy(habits = habits)
            }
        }
    }

    fun deleteHabit(id: String) {
        viewModelScope.launch { store.update { s -> s.copy(habits = s.habits.filterNot { it.id == id }) } }
    }

    fun archiveHabit(id: String, archived: Boolean) {
        viewModelScope.launch {
            store.update { s -> s.copy(habits = s.habits.map { if (it.id == id) it.copy(archived = archived) else it }) }
        }
    }

    fun pinHabit(id: String, pinned: Boolean) {
        viewModelScope.launch {
            store.update { s -> s.copy(habits = s.habits.map { if (it.id == id) it.copy(pinned = pinned) else it }) }
        }
    }

    fun upsertWishlist(item: WishlistItem) {
        viewModelScope.launch {
            store.update { s ->
                val exists = s.wishlist.any { it.id == item.id }
                val list = if (exists) s.wishlist.map { if (it.id == item.id) item else it } else s.wishlist + item
                s.copy(wishlist = list)
            }
        }
    }

    fun deleteWishlist(id: String) {
        viewModelScope.launch { store.update { s -> s.copy(wishlist = s.wishlist.filterNot { it.id == id }) } }
    }

    fun redeem(item: WishlistItem) {
        viewModelScope.launch {
            store.update { s ->
                if (!s.canAfford(item)) return@update s
                val tx = CoinTransaction(
                    amount = -item.coinCost,
                    type = TransactionType.WISH_REDEMPTION,
                    description = "Redeemed: ${item.name}",
                    timestamp = Instant.now().toString(),
                    relatedItemId = item.id,
                )
                val balances = s.customCoinBalances.toMutableMap()
                item.customCoinCosts.forEach { c ->
                    balances[c.coinId] = ((balances[c.coinId] ?: 0) - c.amount).coerceAtLeast(0)
                }
                val grants = s.appAccessGrants.toMutableMap()
                if (item.blocksApps && item.blockedPackages.isNotEmpty()) {
                    val until = appAccessEndOfDayMillis()
                    item.blockedPackages.forEach { pkg -> grants[pkg] = until }
                }
                val list = s.wishlist.map { if (it.id == item.id) it.copy(redeemedCount = it.redeemedCount + 1) else it }
                s.copy(
                    wishlist = list,
                    transactions = s.transactions + tx,
                    customCoinBalances = balances,
                    appAccessGrants = grants,
                )
            }
        }
    }

    fun addManualCoins(amount: Int, note: String) {
        if (amount == 0) return
        viewModelScope.launch {
            store.update { s ->
                val tx = CoinTransaction(
                    amount = amount,
                    type = TransactionType.MANUAL_ADJUSTMENT,
                    description = note.ifBlank { if (amount > 0) "Manual add" else "Manual remove" },
                    timestamp = Instant.now().toString(),
                )
                s.copy(transactions = s.transactions + tx)
            }
        }
    }

    fun upsertCustomCoin(coin: CustomCoinDef) {
        viewModelScope.launch {
            store.update { s ->
                val exists = s.customCoins.any { it.id == coin.id }
                val coins = when {
                    exists -> s.customCoins.map { if (it.id == coin.id) coin else it }
                    s.customCoins.size >= MAX_CUSTOM_COINS -> s.customCoins
                    else -> s.customCoins + coin
                }
                s.copy(customCoins = coins)
            }
        }
    }

    fun deleteCustomCoin(coinId: String) {
        viewModelScope.launch {
            store.update { s ->
                val customCoins = s.customCoins.filterNot { it.id == coinId }
                val balances = s.customCoinBalances.toMutableMap().also { it.remove(coinId) }
                val habits = s.habits.map { h ->
                    h.copy(customCoinRewards = h.customCoinRewards.filterNot { it.coinId == coinId })
                }
                val wishlist = s.wishlist.map { w ->
                    w.copy(customCoinCosts = w.customCoinCosts.filterNot { it.coinId == coinId })
                }
                s.copy(customCoins = customCoins, customCoinBalances = balances, habits = habits, wishlist = wishlist)
            }
        }
    }

    fun adjustCustomCoinBalance(coinId: String, delta: Int) {
        if (delta == 0) return
        viewModelScope.launch {
            store.update { s ->
                if (s.customCoins.none { it.id == coinId }) return@update s
                val balances = s.customCoinBalances.toMutableMap()
                balances[coinId] = ((balances[coinId] ?: 0) + delta).coerceAtLeast(0)
                s.copy(customCoinBalances = balances)
            }
        }
    }

    fun setServerUrl(url: String) {
        viewModelScope.launch { store.update { s -> s.copy(settings = s.settings.copy(serverUrl = url)) } }
    }

    fun setDarkMode(mode: String) {
        viewModelScope.launch { store.update { s -> s.copy(settings = s.settings.copy(darkMode = mode)) } }
    }

    fun setDynamicColor(enabled: Boolean) {
        viewModelScope.launch { store.update { s -> s.copy(settings = s.settings.copy(dynamicColor = enabled)) } }
    }

    fun setAppBlockingEnabled(enabled: Boolean) {
        viewModelScope.launch { store.update { s -> s.copy(settings = s.settings.copy(appBlockingEnabled = enabled)) } }
    }

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = (this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as HabitTroveApp)
                HabitTroveViewModel(app.store)
            }
        }
    }
}
