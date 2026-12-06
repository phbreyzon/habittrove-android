package dev.mrf.habittrove.data.sync

import dev.mrf.habittrove.data.model.CompletionEvent
import dev.mrf.habittrove.data.model.DeviceRole
import dev.mrf.habittrove.data.model.Habit
import dev.mrf.habittrove.data.model.PairingInfo
import dev.mrf.habittrove.data.model.RedemptionEvent
import dev.mrf.habittrove.data.model.SharedHabit
import dev.mrf.habittrove.data.model.SharedReward
import dev.mrf.habittrove.data.model.SharedState
import dev.mrf.habittrove.data.model.WishlistItem
import dev.mrf.habittrove.data.model.materialized
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class SharedSyncTest {
    private fun state(spaceId: String = "SPACE123") = SharedState(
        pairing = PairingInfo(role = DeviceRole.MAIN, spaceId = spaceId),
    )

    @Test
    fun newerMetadataSurvivesOlderCompletionEvent() {
        val local = SharedHabit(
            item = Habit(id = "h1", name = "Renamed"),
            updatedAt = 200L,
            updatedBy = "a",
            itemUpdatedAt = 200L,
            itemUpdatedBy = "a",
        )
        val remote = SharedHabit(
            item = Habit(id = "h1", name = "Old name"),
            completionEvents = listOf(CompletionEvent(id = "e1", deviceId = "b", timestamp = "2026-01-01T10:00:00Z")),
            updatedAt = 300L,
            updatedBy = "b",
            itemUpdatedAt = 100L,
            itemUpdatedBy = "b",
        )

        val merged = state().copy(habits = listOf(local))
            .merge(SharedSnapshot(deviceId = "b", spaceId = "SPACE123", habits = listOf(remote)))
            .habits.single()

        assertEquals("Renamed", merged.item.name)
        assertEquals(200L, merged.itemUpdatedAt)
        assertEquals(listOf("e1"), merged.completionEvents.map { it.id })
    }

    @Test
    fun completionEventsAndUndoAreUnioned() {
        val local = SharedHabit(
            item = Habit(id = "h1", name = "Read"),
            completionEvents = listOf(CompletionEvent(id = "e1", deviceId = "a", timestamp = "2026-01-01T09:00:00Z")),
            undoneCompletionIds = listOf("e1"),
        )
        val remote = SharedHabit(
            item = Habit(id = "h1", name = "Read"),
            completionEvents = listOf(CompletionEvent(id = "e2", deviceId = "b", timestamp = "2026-01-01T10:00:00Z")),
        )

        val merged = state().copy(habits = listOf(local))
            .merge(SharedSnapshot(deviceId = "b", spaceId = "SPACE123", habits = listOf(remote)))
            .habits.single()

        assertEquals(setOf("e1", "e2"), merged.completionEvents.map { it.id }.toSet())
        assertEquals(listOf("e1"), merged.undoneCompletionIds)
        assertEquals(listOf("2026-01-01T10:00:00Z"), merged.materialized().completions)
    }

    @Test
    fun deletionWinsOverRemoteMetadataEdit() {
        val local = SharedHabit(
            item = Habit(id = "h1", name = "Read"),
            deletedAt = 100L,
            updatedAt = 100L,
            itemUpdatedAt = 100L,
        )
        val remote = SharedHabit(
            item = Habit(id = "h1", name = "Renamed after delete"),
            updatedAt = 200L,
            itemUpdatedAt = 200L,
            itemUpdatedBy = "b",
        )

        val merged = state().copy(habits = listOf(local))
            .merge(SharedSnapshot(deviceId = "b", spaceId = "SPACE123", habits = listOf(remote)))
            .habits.single()

        assertEquals(100L, merged.deletedAt)
    }

    @Test
    fun rewardRedemptionsAreUnionedAndNeverBlockApps() {
        val local = SharedReward(
            item = WishlistItem(id = "r1", name = "Movie", blocksApps = true),
            redemptionEvents = listOf(RedemptionEvent(id = "e1", deviceId = "a", timestamp = "2026-01-01T09:00:00Z")),
        )
        val remote = SharedReward(
            item = WishlistItem(id = "r1", name = "Movie"),
            redemptionEvents = listOf(RedemptionEvent(id = "e2", deviceId = "b", timestamp = "2026-01-01T10:00:00Z")),
        )

        val merged = state().copy(wishlist = listOf(local))
            .merge(SharedSnapshot(deviceId = "b", spaceId = "SPACE123", wishlist = listOf(remote)))
            .wishlist.single()

        assertEquals(setOf("e1", "e2"), merged.redemptionEvents.map { it.id }.toSet())
        assertEquals(
            listOf("2026-01-01T09:00:00Z", "2026-01-01T10:00:00Z"),
            merged.materialized().redemptions,
        )
        assertFalse(merged.materialized().blocksApps)
        assertTrue(merged.materialized().blockedPackages.isEmpty())
    }

    @Test
    fun snapshotFromAnotherSpaceIsIgnored() {
        val local = state("SPACE123").copy(habits = listOf(SharedHabit(item = Habit(id = "h1", name = "Mine"))))
        val merged = local.merge(
            SharedSnapshot(
                deviceId = "b",
                spaceId = "OTHER",
                habits = listOf(SharedHabit(item = Habit(id = "h2", name = "Theirs"))),
            ),
        )

        assertEquals(local, merged)
        assertNull(merged.habits.find { it.item.id == "h2" })
    }

    @Test
    fun snapshotRoundTripsThroughJson() {
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        val snapshot = SharedSnapshot(
            deviceId = "a",
            deviceName = "Phone",
            spaceId = "SPACE123",
            habits = listOf(SharedHabit(item = Habit(id = "h1", name = "Read"))),
        )

        val decoded = json.decodeFromString<SharedSnapshot>(json.encodeToString(snapshot))

        assertEquals(snapshot.deviceId, decoded.deviceId)
        assertEquals(snapshot.habits.single().item.name, decoded.habits.single().item.name)
    }

    @Test
    fun pairingCodesAreTopicSafeAndNormalized() {
        val code = generatePairingCode(Random(42))
        assertTrue(code.matches(Regex("[A-HJ-NP-Z2-9]{8}")))
        assertEquals("ABCD23", normalizePairingCode(" ab-cd 23 "))
        assertEquals("BADCODE", normalizePairingCode("bad/code"))
        assertNull(normalizePairingCode("abc"))
    }
}
