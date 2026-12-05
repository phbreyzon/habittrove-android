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
    // When enabled, the selected apps stay blocked until this reward is redeemed.
    val blocksApps: Boolean = false,
    val blockedPackages: List<String> = emptyList(),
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
    val appBlockingEnabled: Boolean = false,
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
    // package name -> epoch millis until which app access has been unlocked
    val appAccessGrants: Map<String, Long> = emptyMap(),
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

/** Rewards that are currently blocking [packageName], cheapest first. */
fun AppState.blockingRewardsFor(packageName: String): List<WishlistItem> =
    wishlist
        .filter { !it.archived && it.blocksApps && packageName in it.blockedPackages }
        .sortedWith(compareBy<WishlistItem> { it.coinCost }.thenBy { it.name.lowercase() })

fun AppState.blockingRewardFor(packageName: String): WishlistItem? =
    blockingRewardsFor(packageName).firstOrNull()

/** True when at least one saved reward blocks this app and no access grant is active. */
fun AppState.isAppBlocked(packageName: String, now: Long = System.currentTimeMillis()): Boolean {
    val blocks = wishlist.any { !it.archived && it.blocksApps && packageName in it.blockedPackages }
    if (!blocks) return false
    return (appAccessGrants[packageName] ?: 0L) <= now
}

fun AppState.hasAppAccess(packageName: String, now: Long = System.currentTimeMillis()): Boolean =
    (appAccessGrants[packageName] ?: 0L) > now

/** Access earned from an app-access reward lasts until the next local midnight. */
fun appAccessEndOfDayMillis(zone: ZoneId = ZoneId.systemDefault()): Long =
    LocalDate.now(zone).plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()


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
