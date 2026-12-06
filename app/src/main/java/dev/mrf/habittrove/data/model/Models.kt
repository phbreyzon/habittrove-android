package dev.mrf.habittrove.data.model

import androidx.compose.runtime.Immutable
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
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
enum class SpaceKind {
    LOCAL,
    SHARED,
}

@Serializable
enum class DeviceRole {
    NONE,
    MAIN,
    AGENT,
}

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
    // Materialized from shared redemption events. Local rewards keep this empty.
    val redemptions: List<String> = emptyList(),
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
    val space: SpaceKind = SpaceKind.LOCAL,
)

@Serializable
@Immutable
data class CompletionEvent(
    val id: String = UUID.randomUUID().toString(),
    val deviceId: String,
    val timestamp: String = Instant.now().toString(),
    // Snapshot of the reward at completion time, so undo reverses the exact amount.
    val coinReward: Int = 0,
    val customCoinRewards: List<CustomCoinAmount> = emptyList(),
)

@Serializable
@Immutable
data class RedemptionEvent(
    val id: String = UUID.randomUUID().toString(),
    val deviceId: String,
    val timestamp: String = Instant.now().toString(),
    val coinCost: Int = 0,
    val customCoinCosts: List<CustomCoinAmount> = emptyList(),
)

@Serializable
@Immutable
data class SharedHabit(
    val item: Habit,
    val completionEvents: List<CompletionEvent> = emptyList(),
    val undoneCompletionIds: List<String> = emptyList(),
    val updatedAt: Long = 0L,
    val updatedBy: String = "",
    // Metadata edits use a separate clock from completion events so a completion
    // on one device cannot overwrite a rename made on the other.
    val itemUpdatedAt: Long = 0L,
    val itemUpdatedBy: String = "",
    val deletedAt: Long? = null,
)

@Serializable
@Immutable
data class SharedReward(
    val item: WishlistItem,
    val redemptionEvents: List<RedemptionEvent> = emptyList(),
    val updatedAt: Long = 0L,
    val updatedBy: String = "",
    val itemUpdatedAt: Long = 0L,
    val itemUpdatedBy: String = "",
    val deletedAt: Long? = null,
)

@Serializable
@Immutable
data class PairingInfo(
    val role: DeviceRole = DeviceRole.NONE,
    val spaceId: String = "",
    val peerDeviceId: String = "",
    val peerName: String = "",
    val pairedAt: String = "",
    // Set when a pairing is deliberately ended: items stay visible but frozen.
    val readOnly: Boolean = false,
)

@Serializable
@Immutable
data class SharedState(
    // Stable device identity. Created once when the shared store file is first written.
    val localDeviceId: String = UUID.randomUUID().toString(),
    val pairing: PairingInfo = PairingInfo(),
    val habits: List<SharedHabit> = emptyList(),
    val wishlist: List<SharedReward> = emptyList(),
)

@Serializable
@Immutable
data class AppSettings(
    val dynamicColor: Boolean = true,
    val darkMode: String = "system", // system | light | dark
    val appBlockingEnabled: Boolean = false,
    val activeSpace: SpaceKind = SpaceKind.LOCAL,
    // Mosquitto over WebSocket, normally exposed through Pangolin.
    val mqttUrl: String = "",
    val mqttUsername: String = "",
    val mqttPassword: String = "",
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
    // Not persisted. Shared synthetic states set this to SHARED so helpers such as
    // redeemedToday() read the shared materialized history instead of local txns.
    @Transient val space: SpaceKind = SpaceKind.LOCAL,
)

const val MAX_CUSTOM_COINS = 5

fun AppState.balance(): Int = transactions.sumOf { it.amount }

fun AppState.customBalance(coinId: String): Int = customCoinBalances[coinId] ?: 0

fun AppState.redeemedToday(item: WishlistItem, zone: ZoneId = ZoneId.systemDefault()): Int {
    val today = LocalDate.now(zone)
    if (space == SpaceKind.SHARED) {
        return item.redemptions.count { ts ->
            runCatching { Instant.parse(ts).atZone(zone).toLocalDate() == today }.getOrDefault(false)
        }
    }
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

fun Habit.customRewardAmount(coinId: String): Int =
    customCoinRewards.find { it.coinId == coinId }?.amount ?: 0

fun WishlistItem.customCostAmount(coinId: String): Int =
    customCoinCosts.find { it.coinId == coinId }?.amount ?: 0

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

/** Materialize a shared habit for the existing read-only UI helpers. */
fun SharedHabit.materialized(): Habit {
    if (completionEvents.isEmpty()) return item
    val undone = undoneCompletionIds.toSet()
    val timestamps = completionEvents
        .filterNot { it.id in undone }
        .map { it.timestamp }
        .sorted()
    return item.copy(completions = timestamps)
}

/** Shared rewards never block apps, even if an old snapshot carried those fields. */
fun SharedReward.materialized(): WishlistItem = item.copy(
    redemptions = redemptionEvents.map { it.timestamp },
    blocksApps = false,
    blockedPackages = emptyList(),
)

/**
 * Build the synthetic [AppState] shown by the existing local-space screens.
 * The wallet (transactions, custom coin balances) is shared across spaces and
 * therefore comes from the local state; only habits/rewards come from the
 * shared snapshot.
 */
fun SharedState.toAppState(local: AppState): AppState = local.copy(
    habits = habits.filter { it.deletedAt == null }.map { it.materialized() },
    wishlist = wishlist.filter { it.deletedAt == null }.map { it.materialized() },
    appAccessGrants = emptyMap(),
    space = SpaceKind.SHARED,
)

fun SharedState.myCompletedHabitIdsToday(
    deviceId: String,
    zone: ZoneId = ZoneId.systemDefault(),
): Set<String> {
    val today = LocalDate.now(zone)
    return habits.filter { it.deletedAt == null }.mapNotNull { sharedHabit ->
        val undone = sharedHabit.undoneCompletionIds.toSet()
        val completedByMe = sharedHabit.completionEvents.any { event ->
            event.deviceId == deviceId && event.id !in undone &&
                runCatching { Instant.parse(event.timestamp).atZone(zone).toLocalDate() == today }
                    .getOrDefault(false)
        }
        if (completedByMe) sharedHabit.item.id else null
    }.toSet()
}

/**
 * Replace custom coin definitions and remove every dangling reference/balance.
 * Used when an agent imports the main device's currency (Phase 2 pairing), and
 * when a coin is deleted.
 */
fun AppState.withCustomCoins(coins: List<CustomCoinDef>): AppState {
    val ids = coins.map { it.id }.toSet()
    return copy(
        customCoins = coins,
        customCoinBalances = customCoinBalances.filterKeys { it in ids },
        habits = habits.map { habit ->
            habit.copy(customCoinRewards = habit.customCoinRewards.filter { it.coinId in ids })
        },
        wishlist = wishlist.map { reward ->
            reward.copy(customCoinCosts = reward.customCoinCosts.filter { it.coinId in ids })
        },
    )
}

fun SharedState.withCustomCoins(coins: List<CustomCoinDef>): SharedState {
    val ids = coins.map { it.id }.toSet()
    return copy(
        habits = habits.map { sharedHabit ->
            sharedHabit.copy(
                item = sharedHabit.item.copy(
                    customCoinRewards = sharedHabit.item.customCoinRewards.filter { it.coinId in ids },
                ),
            )
        },
        wishlist = wishlist.map { sharedReward ->
            sharedReward.copy(
                item = sharedReward.item.copy(
                    customCoinCosts = sharedReward.item.customCoinCosts.filter { it.coinId in ids },
                ),
            )
        },
    )
}

fun SpaceKind.toggled(): SpaceKind = if (this == SpaceKind.LOCAL) SpaceKind.SHARED else SpaceKind.LOCAL
