package dev.mrf.habittrove.data.model

import androidx.compose.runtime.Immutable
import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

@Serializable
@Immutable
data class CustomCoinDef(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val icon: String, // emoji
)

@Serializable
@Immutable
data class CustomCoinAmount(
    val coinId: String,
    val amount: Int = 1,
)

@Serializable
@Immutable
data class Habit(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val description: String = "",
    val frequency: String = "daily", // daily | weekly | monthly | or ISO date for tasks
    val coinReward: Int = 10,
    val customCoinRewards: List<CustomCoinAmount> = emptyList(),
    val targetCompletions: Int = 1,
    val completions: List<String> = emptyList(), // ISO instants
    val isTask: Boolean = false,
    val archived: Boolean = false,
    val pinned: Boolean = false,
)

@Serializable
@Immutable
data class WishlistItem(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val description: String = "",
    val coinCost: Int = 50,
    val customCoinCosts: List<CustomCoinAmount> = emptyList(),
    val targetCompletions: Int = 1,
    val redeemedCount: Int = 0,
    val dailyRedeemLimit: Int = 1,
    val archived: Boolean = false,
)

@Serializable
enum class TransactionType {
    HABIT_COMPLETION,
    HABIT_UNDO,
    WISH_REDEMPTION,
    MANUAL_ADJUSTMENT,
    TASK_COMPLETION,
    TASK_UNDO
}

@Serializable
@Immutable
data class CoinTransaction(
    val id: String = UUID.randomUUID().toString(),
    val amount: Int,
    val type: TransactionType,
    val description: String,
    val timestamp: String = Instant.now().toString(),
    val relatedItemId: String? = null,
)

@Serializable
@Immutable
data class AppSettings(
    val dynamicColor: Boolean = true,
    val darkMode: String = "system", // system | light | dark
    val serverUrl: String = "", // for future sync
)

@Serializable
@Immutable
data class AppState(
    val habits: List<Habit> = emptyList(),
    val wishlist: List<WishlistItem> = emptyList(),
    val transactions: List<CoinTransaction> = emptyList(),
    val settings: AppSettings = AppSettings(),
    val customCoins: List<CustomCoinDef> = emptyList(),
    val customCoinBalances: Map<String, Int> = emptyMap(),
)

const val MAX_CUSTOM_COINS = 5

fun AppState.balance(): Int = transactions.sumOf { it.amount }

fun AppState.customBalance(coinId: String): Int = customCoinBalances[coinId] ?: 0

fun AppState.redeemedToday(item: WishlistItem, zone: ZoneId = ZoneId.systemDefault()): Int {
    val today = LocalDate.now(zone)
    return transactions.count { tx ->
        tx.type == TransactionType.WISH_REDEMPTION && tx.relatedItemId == item.id &&
            runCatching { Instant.parse(tx.timestamp).atZone(zone).toLocalDate() == today }.getOrDefault(false)
    }
}

fun AppState.canAfford(item: WishlistItem): Boolean {
    if (redeemedToday(item) >= item.dailyRedeemLimit) return false
    if (balance() < item.coinCost) return false
    return item.customCoinCosts.all { cost -> customBalance(cost.coinId) >= cost.amount }
}

fun Habit.customRewardAmount(coinId: String): Int = customCoinRewards.find { it.coinId == coinId }?.amount ?: 0

fun WishlistItem.customCostAmount(coinId: String): Int = customCoinCosts.find { it.coinId == coinId }?.amount ?: 0

fun Habit.completedToday(zone: ZoneId = ZoneId.systemDefault()): Int {
    val today = LocalDate.now(zone)
    return completions.count { ts ->
        runCatching { Instant.parse(ts).atZone(zone).toLocalDate() == today }.getOrDefault(false)
    }
}

fun Habit.isCompletedToday(zone: ZoneId = ZoneId.systemDefault()): Boolean =
    completedToday(zone) >= targetCompletions

fun Habit.streak(zone: ZoneId = ZoneId.systemDefault()): Int {
    if (completions.isEmpty()) return 0
    val days = completions.mapNotNull {
        runCatching { Instant.parse(it).atZone(zone).toLocalDate() }.getOrNull()
    }.toSet()
    var count = 0
    var cursor = LocalDate.now(zone)
    // allow today to be incomplete but keep streak from yesterday
    if (!days.contains(cursor)) cursor = cursor.minusDays(1)
    while (days.contains(cursor)) {
        count++
        cursor = cursor.minusDays(1)
    }
    return count
}
