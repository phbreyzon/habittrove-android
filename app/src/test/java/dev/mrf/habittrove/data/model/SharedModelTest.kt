package dev.mrf.habittrove.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class SharedModelTest {
    private val zone = ZoneId.of("UTC")

    private fun today(hour: Int = 12): String =
        LocalDate.now(zone).atTime(hour, 0).atZone(zone).toInstant().toString()

    private fun yesterday(hour: Int = 12): String =
        LocalDate.now(zone).minusDays(1).atTime(hour, 0).atZone(zone).toInstant().toString()

    private fun coin(id: String, name: String = id) = CustomCoinDef(id = id, name = name, icon = "⭐")

    @Test
    fun sharedHabitMaterializesOnlyActiveCompletionEvents() {
        val shared = SharedHabit(
            item = Habit(id = "h1", name = "Read", coinReward = 10),
            completionEvents = listOf(
                CompletionEvent(id = "c2", deviceId = "me", timestamp = today(13)),
                CompletionEvent(id = "c1", deviceId = "me", timestamp = today(9)),
                CompletionEvent(id = "c3", deviceId = "me", timestamp = today(15)),
            ),
            undoneCompletionIds = listOf("c3"),
        )

        assertEquals(listOf(today(9), today(13)), shared.materialized().completions)
    }

    @Test
    fun sharedHabitWithoutEventsUsesStoredCompletions() {
        val habit = Habit(id = "h1", name = "Read", completions = listOf(yesterday()))
        val shared = SharedHabit(item = habit)

        assertEquals(habit, shared.materialized())
    }

    @Test
    fun sharedRewardMaterializesRedemptionsAndNeverBlocksApps() {
        val shared = SharedReward(
            item = WishlistItem(
                id = "r1",
                name = "Movie",
                blocksApps = true,
                blockedPackages = listOf("com.example.app"),
            ),
            redemptionEvents = listOf(
                RedemptionEvent(id = "e1", deviceId = "me", timestamp = yesterday()),
                RedemptionEvent(id = "e2", deviceId = "me", timestamp = today()),
            ),
        )

        val materialized = shared.materialized()
        assertEquals(listOf(yesterday(), today()), materialized.redemptions)
        assertFalse(materialized.blocksApps)
        assertTrue(materialized.blockedPackages.isEmpty())
    }

    @Test
    fun sharedRedeemedTodayCountsOnlyTodaysRedemptions() {
        val item = WishlistItem(
            id = "r1",
            name = "Movie",
            redemptions = listOf(yesterday(), today(9), today(20)),
        )

        // Local state reads transactions; shared state reads materialized redemptions.
        assertEquals(0, AppState().redeemedToday(item, zone))
        assertEquals(2, SharedState().toAppState(AppState()).redeemedToday(item, zone))
    }

    @Test
    fun sharedDailyLimitBlocksAffordability() {
        val item = WishlistItem(
            id = "r1",
            name = "Movie",
            coinCost = 10,
            dailyRedeemLimit = 1,
            redemptions = listOf(today()),
        )
        val state = SharedState().toAppState(
            AppState(transactions = listOf(CoinTransaction(amount = 100, type = TransactionType.MANUAL_ADJUSTMENT, description = "seed"))),
        )

        assertFalse(state.canAfford(item))
    }

    @Test
    fun sharedHabitWalletIsGlobalButHistoryIsMaterialized() {
        val local = AppState(
            transactions = listOf(
                CoinTransaction(amount = 40, type = TransactionType.MANUAL_ADJUSTMENT, description = "seed"),
                CoinTransaction(amount = -10, type = TransactionType.WISH_REDEMPTION, description = "local spend", relatedItemId = "local-reward"),
            ),
        )
        val shared = SharedState(
            habits = listOf(
                SharedHabit(item = Habit(id = "h1", name = "Read")),
                SharedHabit(item = Habit(id = "deleted", name = "Gone"), deletedAt = 1L),
            ),
            wishlist = listOf(
                SharedReward(item = WishlistItem(id = "r1", name = "Movie")),
                SharedReward(item = WishlistItem(id = "gone", name = "Gone"), deletedAt = 1L),
            ),
        )

        val state = shared.toAppState(local)

        assertEquals(SpaceKind.SHARED, state.space)
        assertEquals(30, state.balance())
        assertEquals(listOf("h1"), state.habits.map { it.id })
        assertEquals(listOf("r1"), state.wishlist.map { it.id })
    }

    @Test
    fun myCompletedHabitIdsTodayIgnoresPartnerUndoneAndYesterday() {
        val shared = SharedState(
            localDeviceId = "me",
            habits = listOf(
                SharedHabit(
                    item = Habit(id = "mine", name = "Mine"),
                    completionEvents = listOf(CompletionEvent(id = "e1", deviceId = "me", timestamp = today())),
                ),
                SharedHabit(
                    item = Habit(id = "theirs", name = "Theirs"),
                    completionEvents = listOf(CompletionEvent(id = "e2", deviceId = "partner", timestamp = today())),
                ),
                SharedHabit(
                    item = Habit(id = "undone", name = "Undone"),
                    completionEvents = listOf(CompletionEvent(id = "e3", deviceId = "me", timestamp = today())),
                    undoneCompletionIds = listOf("e3"),
                ),
                SharedHabit(
                    item = Habit(id = "old", name = "Old"),
                    completionEvents = listOf(CompletionEvent(id = "e4", deviceId = "me", timestamp = yesterday())),
                ),
            ),
        )

        assertEquals(setOf("mine"), shared.myCompletedHabitIdsToday("me", zone))
    }

    @Test
    fun withCustomCoinsPrunesLocalReferencesAndBalances() {
        val keep = coin("keep")
        val state = AppState(
            habits = listOf(
                Habit(
                    id = "h1",
                    name = "Read",
                    customCoinRewards = listOf(CustomCoinAmount("keep", 2), CustomCoinAmount("drop", 3)),
                ),
            ),
            wishlist = listOf(
                WishlistItem(
                    id = "r1",
                    name = "Movie",
                    customCoinCosts = listOf(CustomCoinAmount("drop", 1)),
                ),
            ),
            customCoinBalances = mapOf("keep" to 5, "drop" to 9),
        )

        val pruned = state.withCustomCoins(listOf(keep))

        assertEquals(listOf(keep), pruned.customCoins)
        assertEquals(mapOf("keep" to 5), pruned.customCoinBalances)
        assertEquals(listOf(CustomCoinAmount("keep", 2)), pruned.habits.single().customCoinRewards)
        assertTrue(pruned.wishlist.single().customCoinCosts.isEmpty())
    }

    @Test
    fun withCustomCoinsPrunesSharedReferences() {
        val keep = coin("keep")
        val shared = SharedState(
            habits = listOf(
                SharedHabit(
                    item = Habit(
                        id = "h1",
                        name = "Read",
                        customCoinRewards = listOf(CustomCoinAmount("keep", 1), CustomCoinAmount("drop", 1)),
                    ),
                ),
            ),
            wishlist = listOf(
                SharedReward(
                    item = WishlistItem(
                        id = "r1",
                        name = "Movie",
                        customCoinCosts = listOf(CustomCoinAmount("drop", 1)),
                    ),
                ),
            ),
        )

        val pruned = shared.withCustomCoins(listOf(keep))

        assertEquals(listOf(CustomCoinAmount("keep", 1)), pruned.habits.single().item.customCoinRewards)
        assertTrue(pruned.wishlist.single().item.customCoinCosts.isEmpty())
    }

    @Test
    fun spaceTogglesOnlyBetweenLocalAndShared() {
        assertEquals(SpaceKind.SHARED, SpaceKind.LOCAL.toggled())
        assertEquals(SpaceKind.LOCAL, SpaceKind.SHARED.toggled())
    }
}
