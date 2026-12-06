package dev.mrf.habittrove.data.sync

import dev.mrf.habittrove.data.model.AppState
import dev.mrf.habittrove.data.model.CustomCoinDef
import dev.mrf.habittrove.data.model.SharedHabit
import dev.mrf.habittrove.data.model.SharedReward
import dev.mrf.habittrove.data.model.SharedState
import kotlinx.serialization.Serializable
import kotlin.random.Random

/**
 * A full snapshot of one device's view of a shared space. MQTT retains the
 * latest snapshot per device, so a partner that reconnects immediately receives
 * the current state instead of having to replay every edit.
 */
@Serializable
data class SharedSnapshot(
    val protocolVersion: Int = 1,
    val deviceId: String,
    val deviceName: String = "",
    val spaceId: String,
    val sentAt: Long = System.currentTimeMillis(),
    val customCoins: List<CustomCoinDef> = emptyList(),
    val habits: List<SharedHabit> = emptyList(),
    val wishlist: List<SharedReward> = emptyList(),
)

@Serializable
data class PresenceMessage(
    val online: Boolean,
    val deviceId: String,
    val deviceName: String = "",
    val sentAt: Long = System.currentTimeMillis(),
)

private const val PAIRING_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
private const val PAIRING_CODE_LENGTH = 8

fun generatePairingCode(random: Random = Random.Default): String =
    buildString(PAIRING_CODE_LENGTH) {
        repeat(PAIRING_CODE_LENGTH) {
            append(PAIRING_ALPHABET[random.nextInt(PAIRING_ALPHABET.length)])
        }
    }

/**
 * Codes are copied between devices by hand, so accept spaces and dashes.
 * Return null when the result cannot safely be used as an MQTT topic segment.
 */
fun normalizePairingCode(raw: String): String? {
    val code = raw.trim().uppercase().filter { it.isLetterOrDigit() }
    return code.takeIf { it.length in 6..32 }
}

fun SharedState.toSnapshot(
    local: AppState,
    deviceName: String,
    sentAt: Long = System.currentTimeMillis(),
): SharedSnapshot = SharedSnapshot(
    deviceId = localDeviceId,
    deviceName = deviceName,
    spaceId = pairing.spaceId,
    sentAt = sentAt,
    customCoins = local.customCoins,
    habits = habits,
    wishlist = wishlist,
)

/**
 * Merge a partner snapshot into this device's shared state.
 *
 * Metadata uses a last-writer-wins clock that is separate from completion and
 * redemption events. Events are unioned by id, deletions are permanent, and the
 * merge is deterministic so both devices converge on the same result.
 */
fun SharedState.merge(snapshot: SharedSnapshot): SharedState {
    if (snapshot.spaceId != pairing.spaceId) return this
    return copy(
        habits = mergeHabits(habits, snapshot.habits),
        wishlist = mergeRewards(wishlist, snapshot.wishlist),
    )
}

private fun mergeHabits(
    local: List<SharedHabit>,
    remote: List<SharedHabit>,
): List<SharedHabit> {
    val byId = LinkedHashMap<String, SharedHabit>()
    (local + remote).forEach { candidate ->
        val existing = byId[candidate.item.id]
        byId[candidate.item.id] = if (existing == null) candidate else mergeHabit(existing, candidate)
    }
    return byId.values.toList()
}

private fun mergeHabit(a: SharedHabit, b: SharedHabit): SharedHabit {
    val base = newerHabit(a, b)
    val events = (a.completionEvents + b.completionEvents)
        .distinctBy { it.id }
        .sortedBy { it.timestamp }
    val undone = (a.undoneCompletionIds + b.undoneCompletionIds).distinct()
    val completions = (a.item.completions + b.item.completions + events.map { it.timestamp })
        .distinct()
        .sorted()
    return SharedHabit(
        item = base.item.copy(completions = completions),
        completionEvents = events,
        undoneCompletionIds = undone,
        updatedAt = maxOf(a.updatedAt, b.updatedAt),
        updatedBy = base.updatedBy,
        itemUpdatedAt = maxOf(a.itemUpdatedAt, b.itemUpdatedAt),
        itemUpdatedBy = base.itemUpdatedBy.ifBlank { base.updatedBy },
        deletedAt = maxNullable(a.deletedAt, b.deletedAt),
    )
}

private fun newerHabit(a: SharedHabit, b: SharedHabit): SharedHabit {
    val aTime = if (a.itemUpdatedAt > 0) a.itemUpdatedAt else a.updatedAt
    val bTime = if (b.itemUpdatedAt > 0) b.itemUpdatedAt else b.updatedAt
    if (aTime != bTime) return if (aTime > bTime) a else b
    val aBy = a.itemUpdatedBy.ifBlank { a.updatedBy }
    val bBy = b.itemUpdatedBy.ifBlank { b.updatedBy }
    if (aBy != bBy) return if (aBy > bBy) a else b
    return if (a.updatedAt >= b.updatedAt) a else b
}

private fun mergeRewards(
    local: List<SharedReward>,
    remote: List<SharedReward>,
): List<SharedReward> {
    val byId = LinkedHashMap<String, SharedReward>()
    (local + remote).forEach { candidate ->
        val existing = byId[candidate.item.id]
        byId[candidate.item.id] = if (existing == null) candidate else mergeReward(existing, candidate)
    }
    return byId.values.toList()
}

private fun mergeReward(a: SharedReward, b: SharedReward): SharedReward {
    val base = newerReward(a, b)
    val events = (a.redemptionEvents + b.redemptionEvents)
        .distinctBy { it.id }
        .sortedBy { it.timestamp }
    val redemptions = (a.item.redemptions + b.item.redemptions + events.map { it.timestamp })
        .distinct()
        .sorted()
    return SharedReward(
        item = base.item.copy(
            redemptions = redemptions,
            redeemedCount = maxOf(a.item.redeemedCount, b.item.redeemedCount, events.size),
            // Shared rewards can never block apps; app blocking is local-only.
            blocksApps = false,
            blockedPackages = emptyList(),
        ),
        redemptionEvents = events,
        updatedAt = maxOf(a.updatedAt, b.updatedAt),
        updatedBy = base.updatedBy,
        itemUpdatedAt = maxOf(a.itemUpdatedAt, b.itemUpdatedAt),
        itemUpdatedBy = base.itemUpdatedBy.ifBlank { base.updatedBy },
        deletedAt = maxNullable(a.deletedAt, b.deletedAt),
    )
}

private fun newerReward(a: SharedReward, b: SharedReward): SharedReward {
    val aTime = if (a.itemUpdatedAt > 0) a.itemUpdatedAt else a.updatedAt
    val bTime = if (b.itemUpdatedAt > 0) b.itemUpdatedAt else b.updatedAt
    if (aTime != bTime) return if (aTime > bTime) a else b
    val aBy = a.itemUpdatedBy.ifBlank { a.updatedBy }
    val bBy = b.itemUpdatedBy.ifBlank { b.updatedBy }
    if (aBy != bBy) return if (aBy > bBy) a else b
    return if (a.updatedAt >= b.updatedAt) a else b
}

private fun maxNullable(a: Long?, b: Long?): Long? = when {
    a == null -> b
    b == null -> a
    else -> maxOf(a, b)
}
