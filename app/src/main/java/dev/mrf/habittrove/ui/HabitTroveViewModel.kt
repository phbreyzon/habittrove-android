package dev.mrf.habittrove.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import dev.mrf.habittrove.HabitTroveApp
import dev.mrf.habittrove.data.local.AppStateStore
import dev.mrf.habittrove.data.local.SharedStore
import dev.mrf.habittrove.data.model.AppState
import dev.mrf.habittrove.data.model.CoinTransaction
import dev.mrf.habittrove.data.model.CompletionEvent
import dev.mrf.habittrove.data.model.CustomCoinAmount
import dev.mrf.habittrove.data.model.CustomCoinDef
import dev.mrf.habittrove.data.model.DeviceRole
import dev.mrf.habittrove.data.model.Habit
import dev.mrf.habittrove.data.model.MAX_CUSTOM_COINS
import dev.mrf.habittrove.data.model.PairingInfo
import dev.mrf.habittrove.data.model.RedemptionEvent
import dev.mrf.habittrove.data.model.SharedHabit
import dev.mrf.habittrove.data.model.SharedReward
import dev.mrf.habittrove.data.model.SharedState
import dev.mrf.habittrove.data.model.SpaceKind
import dev.mrf.habittrove.data.model.TransactionType
import dev.mrf.habittrove.data.model.WishlistItem
import dev.mrf.habittrove.data.model.appAccessEndOfDayMillis
import dev.mrf.habittrove.data.model.canAfford
import dev.mrf.habittrove.data.model.completedToday
import dev.mrf.habittrove.data.model.materialized
import dev.mrf.habittrove.data.model.myCompletedHabitIdsToday
import dev.mrf.habittrove.data.model.toAppState
import dev.mrf.habittrove.data.model.toggled
import dev.mrf.habittrove.data.model.withCustomCoins
import dev.mrf.habittrove.data.sync.SharedSyncManager
import dev.mrf.habittrove.data.sync.generatePairingCode
import dev.mrf.habittrove.data.sync.normalizePairingCode
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

data class HabitTroveUiState(
    val activeSpace: SpaceKind = SpaceKind.LOCAL,
    val local: AppState = AppState(),
    val shared: SharedState = SharedState(),
    // The state the existing screens render: either local or a synthetic shared state.
    val state: AppState = AppState(),
    val connected: Boolean = false,
    val syncError: String? = null,
    val mySharedCompletionsToday: Set<String> = emptySet(),
) {
    val isShared: Boolean get() = activeSpace == SpaceKind.SHARED
    val isPaired: Boolean get() = shared.pairing.role != DeviceRole.NONE
    val readOnly: Boolean get() = shared.pairing.readOnly
    val sharedActionsEnabled: Boolean get() = connected && !readOnly
}

class HabitTroveViewModel(
    private val store: AppStateStore,
    private val sharedStore: SharedStore,
    private val sync: SharedSyncManager,
) : ViewModel() {
    private val connected = sync.connected

    val uiState: StateFlow<HabitTroveUiState> = combine(
        store.state,
        sharedStore.state,
        connected,
        sync.error,
    ) { local, shared, isConnected, syncError ->
        val active = local.settings.activeSpace
        HabitTroveUiState(
            activeSpace = active,
            local = local,
            shared = shared,
            state = if (active == SpaceKind.SHARED) shared.toAppState(local) else local,
            connected = isConnected,
            syncError = syncError,
            mySharedCompletionsToday = shared.myCompletedHabitIdsToday(shared.localDeviceId),
        )
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        HabitTroveUiState(),
    )

    init {
        viewModelScope.launch { store.load() }
        viewModelScope.launch { sharedStore.load() }
    }

    /**
     * Creates a fresh shared space on this device. The main keeps its shared
     * items; an agent that joins later has its shared space replaced by this
     * snapshot. The generated code is the pairing secret shared with the partner.
     */
    fun createSharedSpace() {
        viewModelScope.launch {
            if (sharedStore.state.value.pairing.role != DeviceRole.NONE) return@launch
            val code = generatePairingCode()
            sharedStore.update { s ->
                s.copy(
                    pairing = PairingInfo(
                        role = DeviceRole.MAIN,
                        spaceId = code,
                        pairedAt = Instant.now().toString(),
                        readOnly = false,
                    ),
                )
            }
        }
    }

    /**
     * Joins an existing shared space as the agent. The local space is untouched;
     * the agent's shared habits and rewards are cleared so the main's retained
     * snapshot becomes the new shared space.
     */
    fun joinSharedSpace(rawCode: String) {
        val code = normalizePairingCode(rawCode) ?: return
        viewModelScope.launch {
            if (sharedStore.state.value.pairing.role != DeviceRole.NONE) return@launch
            sharedStore.update { s ->
                s.copy(
                    habits = emptyList(),
                    wishlist = emptyList(),
                    pairing = PairingInfo(
                        role = DeviceRole.AGENT,
                        spaceId = code,
                        pairedAt = Instant.now().toString(),
                        readOnly = false,
                    ),
                )
            }
        }
    }

    fun toggleSpace() = setActiveSpace(store.state.value.settings.activeSpace.toggled())

    fun setActiveSpace(space: SpaceKind) {
        viewModelScope.launch {
            store.update { s -> s.copy(settings = s.settings.copy(activeSpace = space)) }
        }
    }

    fun completeHabit(habit: Habit) {
        viewModelScope.launch {
            if (currentSpace() == SpaceKind.SHARED) completeSharedHabit(habit) else completeLocalHabit(habit)
        }
    }

    fun undoHabit(habit: Habit) {
        viewModelScope.launch {
            if (currentSpace() == SpaceKind.SHARED) undoSharedHabit(habit) else undoLocalHabit(habit)
        }
    }

    fun upsertHabit(habit: Habit) {
        viewModelScope.launch {
            if (currentSpace() == SpaceKind.SHARED) upsertSharedHabit(habit) else upsertLocalHabit(habit)
        }
    }

    fun deleteHabit(id: String) {
        viewModelScope.launch {
            if (currentSpace() == SpaceKind.SHARED) {
                if (sharedStore.state.value.pairing.readOnly) return@launch
                sharedStore.update { s ->
                    s.copy(
                        habits = s.habits.map {
                            if (it.item.id == id) {
                                val now = System.currentTimeMillis()
                                it.copy(
                                    deletedAt = now,
                                    updatedAt = now,
                                    updatedBy = s.localDeviceId,
                                    itemUpdatedAt = now,
                                    itemUpdatedBy = s.localDeviceId,
                                )
                            } else {
                                it
                            }
                        },
                    )
                }
            } else {
                store.update { s -> s.copy(habits = s.habits.filterNot { it.id == id }) }
            }
        }
    }

    fun archiveHabit(id: String, archived: Boolean) {
        viewModelScope.launch {
            if (currentSpace() == SpaceKind.SHARED) {
                if (sharedStore.state.value.pairing.readOnly) return@launch
                sharedStore.update { s ->
                    s.copy(
                        habits = s.habits.map {
                            if (it.item.id == id) {
                                val now = System.currentTimeMillis()
                                it.copy(
                                    item = it.item.copy(archived = archived),
                                    updatedAt = now,
                                    updatedBy = s.localDeviceId,
                                    itemUpdatedAt = now,
                                    itemUpdatedBy = s.localDeviceId,
                                )
                            } else {
                                it
                            }
                        },
                    )
                }
            } else {
                store.update { s ->
                    s.copy(habits = s.habits.map { if (it.id == id) it.copy(archived = archived) else it })
                }
            }
        }
    }

    fun pinHabit(id: String, pinned: Boolean) {
        viewModelScope.launch {
            if (currentSpace() == SpaceKind.SHARED) {
                if (sharedStore.state.value.pairing.readOnly) return@launch
                sharedStore.update { s ->
                    s.copy(
                        habits = s.habits.map {
                            if (it.item.id == id) {
                                val now = System.currentTimeMillis()
                                it.copy(
                                    item = it.item.copy(pinned = pinned),
                                    updatedAt = now,
                                    updatedBy = s.localDeviceId,
                                    itemUpdatedAt = now,
                                    itemUpdatedBy = s.localDeviceId,
                                )
                            } else {
                                it
                            }
                        },
                    )
                }
            } else {
                store.update { s ->
                    s.copy(habits = s.habits.map { if (it.id == id) it.copy(pinned = pinned) else it })
                }
            }
        }
    }

    fun upsertWishlist(item: WishlistItem) {
        viewModelScope.launch {
            if (currentSpace() == SpaceKind.SHARED) upsertSharedWishlist(item) else upsertLocalWishlist(item)
        }
    }

    fun deleteWishlist(id: String) {
        viewModelScope.launch {
            if (currentSpace() == SpaceKind.SHARED) {
                if (sharedStore.state.value.pairing.readOnly) return@launch
                sharedStore.update { s ->
                    s.copy(
                        wishlist = s.wishlist.map {
                            if (it.item.id == id) {
                                val now = System.currentTimeMillis()
                                it.copy(
                                    deletedAt = now,
                                    updatedAt = now,
                                    updatedBy = s.localDeviceId,
                                    itemUpdatedAt = now,
                                    itemUpdatedBy = s.localDeviceId,
                                )
                            } else {
                                it
                            }
                        },
                    )
                }
            } else {
                store.update { s -> s.copy(wishlist = s.wishlist.filterNot { it.id == id }) }
            }
        }
    }

    fun redeem(item: WishlistItem) {
        viewModelScope.launch {
            if (currentSpace() == SpaceKind.SHARED) redeemShared(item) else redeemLocal(item)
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
                    space = SpaceKind.LOCAL,
                )
                s.copy(transactions = s.transactions + tx)
            }
        }
    }

    fun upsertCustomCoin(coin: CustomCoinDef) {
        viewModelScope.launch {
            if (sharedStore.state.value.pairing.role == DeviceRole.AGENT) return@launch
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
            if (sharedStore.state.value.pairing.role == DeviceRole.AGENT) return@launch
            store.update { s -> s.withCustomCoins(s.customCoins.filterNot { it.id == coinId }) }
            val remaining = store.state.value.customCoins
            // A frozen agent snapshot must not be mutated just because local coins changed.
            if (!sharedStore.state.value.pairing.readOnly) {
                sharedStore.update { s -> s.withCustomCoins(remaining) }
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

    fun setDarkMode(mode: String) {
        viewModelScope.launch { store.update { s -> s.copy(settings = s.settings.copy(darkMode = mode)) } }
    }

    fun setDynamicColor(enabled: Boolean) {
        viewModelScope.launch { store.update { s -> s.copy(settings = s.settings.copy(dynamicColor = enabled)) } }
    }

    fun setAppBlockingEnabled(enabled: Boolean) {
        viewModelScope.launch { store.update { s -> s.copy(settings = s.settings.copy(appBlockingEnabled = enabled)) } }
    }

    fun setMqttSettings(url: String, username: String, password: String) {
        viewModelScope.launch {
            store.update { s ->
                s.copy(
                    settings = s.settings.copy(
                        mqttUrl = url.trim(),
                        mqttUsername = username.trim(),
                        mqttPassword = password,
                    ),
                )
            }
        }
    }

    /**
     * Ends the current pairing. The agent keeps a read-only snapshot (as agreed);
     * the main keeps ownership of its shared items. Custom coin editing unlocks
     * as soon as the role is no longer AGENT.
     */
    fun unpair() {
        viewModelScope.launch {
            sharedStore.update { s ->
                val role = s.pairing.role
                if (role == DeviceRole.NONE) return@update s
                s.copy(
                    pairing = s.pairing.copy(
                        role = DeviceRole.NONE,
                        readOnly = role == DeviceRole.AGENT,
                        peerDeviceId = "",
                        peerName = "",
                        pairedAt = "",
                        spaceId = "",
                    ),
                )
            }
        }
    }

    fun clearSharedSpace() {
        viewModelScope.launch {
            if (sharedStore.state.value.pairing.role != DeviceRole.NONE) return@launch
            sharedStore.update { s ->
                s.copy(
                    habits = emptyList(),
                    wishlist = emptyList(),
                    pairing = s.pairing.copy(readOnly = false),
                )
            }
        }
    }

    // ---------------------------------------------------------------------
    // Local space
    // ---------------------------------------------------------------------

    private fun currentSpace(): SpaceKind = store.state.value.settings.activeSpace

    private suspend fun completeLocalHabit(habit: Habit) {
        store.update { s ->
            val current = s.habits.find { it.id == habit.id } ?: return@update s
            if (current.completedToday() >= current.targetCompletions) return@update s
            val now = Instant.now().toString()
            val habits = s.habits.map { h ->
                if (h.id == current.id) h.copy(completions = h.completions + now) else h
            }
            val tx = CoinTransaction(
                amount = current.coinReward,
                type = if (current.isTask) TransactionType.TASK_COMPLETION else TransactionType.HABIT_COMPLETION,
                description = "Completed: ${current.name}",
                timestamp = now,
                relatedItemId = current.id,
                space = SpaceKind.LOCAL,
            )
            s.copy(
                habits = habits,
                transactions = s.transactions + tx,
                customCoinBalances = addCustomRewards(s, current.customCoinRewards),
            )
        }
    }

    private suspend fun undoLocalHabit(habit: Habit) {
        store.update { s ->
            val current = s.habits.find { it.id == habit.id } ?: return@update s
            val zone = ZoneId.systemDefault()
            val today = LocalDate.now(zone)
            val idx = current.completions.indexOfLast { ts ->
                runCatching { Instant.parse(ts).atZone(zone).toLocalDate() == today }.getOrDefault(false)
            }
            if (idx == -1) return@update s
            val newCompletions = current.completions.toMutableList().also { it.removeAt(idx) }
            val habits = s.habits.map { h ->
                if (h.id == current.id) h.copy(completions = newCompletions) else h
            }
            val tx = CoinTransaction(
                amount = -current.coinReward,
                type = if (current.isTask) TransactionType.TASK_UNDO else TransactionType.HABIT_UNDO,
                description = "Undo: ${current.name}",
                timestamp = Instant.now().toString(),
                relatedItemId = current.id,
                space = SpaceKind.LOCAL,
            )
            s.copy(
                habits = habits,
                transactions = s.transactions + tx,
                customCoinBalances = subtractCustomRewards(s, current.customCoinRewards),
            )
        }
    }

    private suspend fun upsertLocalHabit(habit: Habit) {
        store.update { s ->
            val exists = s.habits.any { it.id == habit.id }
            val habits = if (exists) s.habits.map { if (it.id == habit.id) habit else it } else s.habits + habit
            s.copy(habits = habits)
        }
    }

    private suspend fun upsertLocalWishlist(item: WishlistItem) {
        store.update { s ->
            val exists = s.wishlist.any { it.id == item.id }
            val list = if (exists) s.wishlist.map { if (it.id == item.id) item else it } else s.wishlist + item
            s.copy(wishlist = list)
        }
    }

    private suspend fun redeemLocal(item: WishlistItem) {
        store.update { s ->
            val current = s.wishlist.find { it.id == item.id } ?: return@update s
            if (!s.canAfford(current)) return@update s
            val tx = CoinTransaction(
                amount = -current.coinCost,
                type = TransactionType.WISH_REDEMPTION,
                description = "Redeemed: ${current.name}",
                timestamp = Instant.now().toString(),
                relatedItemId = current.id,
                space = SpaceKind.LOCAL,
            )
            val grants = s.appAccessGrants.toMutableMap()
            if (current.blocksApps && current.blockedPackages.isNotEmpty()) {
                val until = appAccessEndOfDayMillis()
                current.blockedPackages.forEach { pkg -> grants[pkg] = until }
            }
            val list = s.wishlist.map {
                if (it.id == current.id) it.copy(redeemedCount = it.redeemedCount + 1) else it
            }
            s.copy(
                wishlist = list,
                transactions = s.transactions + tx,
                customCoinBalances = subtractCustomCosts(s, current.customCoinCosts),
                appAccessGrants = grants,
            )
        }
    }

    // ---------------------------------------------------------------------
    // Shared space
    // ---------------------------------------------------------------------

    private suspend fun completeSharedHabit(habit: Habit) {
        if (!connected.value || sharedStore.state.value.pairing.readOnly) return
        val shared = sharedStore.state.value
        val wrapper = shared.habits.find { it.item.id == habit.id && it.deletedAt == null } ?: return
        val materialized = wrapper.materialized()
        if (materialized.completedToday() >= materialized.targetCompletions) return

        val now = Instant.now().toString()
        val event = CompletionEvent(
            deviceId = shared.localDeviceId,
            timestamp = now,
            coinReward = wrapper.item.coinReward,
            customCoinRewards = wrapper.item.customCoinRewards,
        )
        sharedStore.update { s ->
            s.copy(
                habits = s.habits.map { sharedHabit ->
                    if (sharedHabit.item.id == habit.id) {
                        sharedHabit.copy(
                            item = sharedHabit.item.copy(completions = sharedHabit.item.completions + now),
                            completionEvents = sharedHabit.completionEvents + event,
                            updatedAt = System.currentTimeMillis(),
                            updatedBy = s.localDeviceId,
                        )
                    } else {
                        sharedHabit
                    }
                },
            )
        }
        store.update { s ->
            val tx = CoinTransaction(
                amount = event.coinReward,
                type = if (wrapper.item.isTask) TransactionType.TASK_COMPLETION else TransactionType.HABIT_COMPLETION,
                description = "Completed: ${wrapper.item.name}",
                timestamp = now,
                relatedItemId = wrapper.item.id,
                space = SpaceKind.SHARED,
            )
            s.copy(
                transactions = s.transactions + tx,
                customCoinBalances = addCustomRewards(s, event.customCoinRewards),
            )
        }
    }

    private suspend fun undoSharedHabit(habit: Habit) {
        if (!connected.value || sharedStore.state.value.pairing.readOnly) return
        val shared = sharedStore.state.value
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        val wrapper = shared.habits.find { it.item.id == habit.id && it.deletedAt == null } ?: return
        val undone = wrapper.undoneCompletionIds.toSet()
        val event = wrapper.completionEvents.lastOrNull { candidate ->
            candidate.deviceId == shared.localDeviceId && candidate.id !in undone &&
                runCatching {
                    Instant.parse(candidate.timestamp).atZone(zone).toLocalDate() == today
                }.getOrDefault(false)
        } ?: return

        sharedStore.update { s ->
            s.copy(
                habits = s.habits.map { sharedHabit ->
                    if (sharedHabit.item.id == habit.id) {
                        sharedHabit.copy(
                            undoneCompletionIds = sharedHabit.undoneCompletionIds + event.id,
                            updatedAt = System.currentTimeMillis(),
                            updatedBy = s.localDeviceId,
                        )
                    } else {
                        sharedHabit
                    }
                },
            )
        }
        store.update { s ->
            val tx = CoinTransaction(
                amount = -event.coinReward,
                type = if (wrapper.item.isTask) TransactionType.TASK_UNDO else TransactionType.HABIT_UNDO,
                description = "Undo: ${wrapper.item.name}",
                timestamp = Instant.now().toString(),
                relatedItemId = wrapper.item.id,
                space = SpaceKind.SHARED,
            )
            s.copy(
                transactions = s.transactions + tx,
                customCoinBalances = subtractCustomRewards(s, event.customCoinRewards),
            )
        }
    }

    private suspend fun upsertSharedHabit(habit: Habit) {
        if (sharedStore.state.value.pairing.readOnly) return
        sharedStore.update { s ->
            val existing = s.habits.find { it.item.id == habit.id }
            val item = (existing?.item ?: habit).copy(
                name = habit.name,
                description = habit.description,
                frequency = habit.frequency,
                coinReward = habit.coinReward,
                customCoinRewards = habit.customCoinRewards,
                targetCompletions = habit.targetCompletions,
                isTask = habit.isTask,
                archived = habit.archived,
                pinned = habit.pinned,
            )
            val now = System.currentTimeMillis()
            val wrapper = (existing ?: SharedHabit(item = item)).copy(
                item = item,
                updatedAt = now,
                updatedBy = s.localDeviceId,
                itemUpdatedAt = now,
                itemUpdatedBy = s.localDeviceId,
                deletedAt = null,
            )
            s.copy(
                habits = if (existing == null) {
                    s.habits + wrapper
                } else {
                    s.habits.map { if (it.item.id == habit.id) wrapper else it }
                },
            )
        }
    }

    private suspend fun upsertSharedWishlist(item: WishlistItem) {
        if (sharedStore.state.value.pairing.readOnly) return
        sharedStore.update { s ->
            val existing = s.wishlist.find { it.item.id == item.id }
            val clean = (existing?.item ?: item).copy(
                name = item.name,
                description = item.description,
                coinCost = item.coinCost,
                customCoinCosts = item.customCoinCosts,
                targetCompletions = item.targetCompletions,
                dailyRedeemLimit = item.dailyRedeemLimit,
                archived = item.archived,
                blocksApps = false,
                blockedPackages = emptyList(),
                redemptions = existing?.item?.redemptions ?: emptyList(),
            )
            val now = System.currentTimeMillis()
            val wrapper = (existing ?: SharedReward(item = clean)).copy(
                item = clean,
                updatedAt = now,
                updatedBy = s.localDeviceId,
                itemUpdatedAt = now,
                itemUpdatedBy = s.localDeviceId,
                deletedAt = null,
            )
            s.copy(
                wishlist = if (existing == null) {
                    s.wishlist + wrapper
                } else {
                    s.wishlist.map { if (it.item.id == item.id) wrapper else it }
                },
            )
        }
    }

    private suspend fun redeemShared(item: WishlistItem) {
        if (!connected.value || sharedStore.state.value.pairing.readOnly) return
        val local = store.state.value
        val shared = sharedStore.state.value
        val sharedState = shared.toAppState(local)
        val current = sharedState.wishlist.find { it.id == item.id } ?: return
        if (!sharedState.canAfford(current)) return

        val now = Instant.now().toString()
        val event = RedemptionEvent(
            deviceId = shared.localDeviceId,
            timestamp = now,
            coinCost = current.coinCost,
            customCoinCosts = current.customCoinCosts,
        )
        sharedStore.update { s ->
            s.copy(
                wishlist = s.wishlist.map { sharedReward ->
                    if (sharedReward.item.id == item.id) {
                        sharedReward.copy(
                            item = sharedReward.item.copy(redeemedCount = sharedReward.item.redeemedCount + 1),
                            redemptionEvents = sharedReward.redemptionEvents + event,
                            updatedAt = System.currentTimeMillis(),
                            updatedBy = s.localDeviceId,
                        )
                    } else {
                        sharedReward
                    }
                },
            )
        }
        // Shared rewards never grant app access: app blocking is local-only.
        store.update { s ->
            val tx = CoinTransaction(
                amount = -event.coinCost,
                type = TransactionType.WISH_REDEMPTION,
                description = "Redeemed: ${current.name}",
                timestamp = now,
                relatedItemId = current.id,
                space = SpaceKind.SHARED,
            )
            s.copy(
                transactions = s.transactions + tx,
                customCoinBalances = subtractCustomCosts(s, event.customCoinCosts),
            )
        }
    }

    // ---------------------------------------------------------------------
    // Wallet helpers shared by both spaces
    // ---------------------------------------------------------------------

    private fun addCustomRewards(state: AppState, rewards: List<CustomCoinAmount>): Map<String, Int> {
        val balances = state.customCoinBalances.toMutableMap()
        rewards.forEach { reward ->
            if (state.customCoins.any { it.id == reward.coinId } && reward.amount > 0) {
                balances[reward.coinId] = (balances[reward.coinId] ?: 0) + reward.amount
            }
        }
        return balances
    }

    private fun subtractCustomRewards(state: AppState, rewards: List<CustomCoinAmount>): Map<String, Int> {
        val balances = state.customCoinBalances.toMutableMap()
        rewards.forEach { reward ->
            if (state.customCoins.any { it.id == reward.coinId } && reward.amount > 0) {
                balances[reward.coinId] = ((balances[reward.coinId] ?: 0) - reward.amount).coerceAtLeast(0)
            }
        }
        return balances
    }

    private fun subtractCustomCosts(state: AppState, costs: List<CustomCoinAmount>): Map<String, Int> {
        val balances = state.customCoinBalances.toMutableMap()
        costs.forEach { cost ->
            balances[cost.coinId] = ((balances[cost.coinId] ?: 0) - cost.amount).coerceAtLeast(0)
        }
        return balances
    }

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = (this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as HabitTroveApp)
                HabitTroveViewModel(app.store, app.sharedStore, app.sync)
            }
        }
    }
}
