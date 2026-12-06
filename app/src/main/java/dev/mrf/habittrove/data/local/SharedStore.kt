package dev.mrf.habittrove.data.local

import android.content.Context
import dev.mrf.habittrove.data.model.SharedState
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
import java.util.UUID

/**
 * Persistence for the shared space. Kept separate from [AppStateStore] so the
 * local space can never be overwritten by a shared snapshot (and vice versa).
 */
class SharedStore(private val context: Context) {
    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true; encodeDefaults = true }
    private val mutex = Mutex()
    private val loadMutex = Mutex()
    @Volatile private var loaded = false
    private val file: File get() = File(context.filesDir, "habittrove-shared.json")

    private val _state = MutableStateFlow(SharedState())
    val state: StateFlow<SharedState> = _state.asStateFlow()

    suspend fun load() = ensureLoaded()

    suspend fun ensureLoaded() {
        if (loaded) return
        loadMutex.withLock {
            if (loaded) return
            val loadedState = withContext(Dispatchers.IO) {
                if (!file.exists()) {
                    SharedState().also { saveLocked(it) }
                } else {
                    val decoded = runCatching { json.decodeFromString<SharedState>(file.readText()) }
                        .getOrNull()
                    val normalized = (decoded ?: SharedState()).let { state ->
                        state
                            .let { if (it.localDeviceId.isBlank()) it.copy(localDeviceId = UUID.randomUUID().toString()) else it }
                            .let { loaded ->
                                loaded.copy(
                                    habits = loaded.habits.map { habit ->
                                        if (habit.itemUpdatedAt == 0L) {
                                            habit.copy(
                                                itemUpdatedAt = habit.updatedAt,
                                                itemUpdatedBy = habit.itemUpdatedBy.ifBlank { habit.updatedBy },
                                            )
                                        } else {
                                            habit
                                        }
                                    },
                                    wishlist = loaded.wishlist.map { reward ->
                                        if (reward.itemUpdatedAt == 0L) {
                                            reward.copy(
                                                itemUpdatedAt = reward.updatedAt,
                                                itemUpdatedBy = reward.itemUpdatedBy.ifBlank { reward.updatedBy },
                                            )
                                        } else {
                                            reward
                                        }
                                    },
                                )
                            }
                    }
                    if (decoded == null || normalized != decoded) saveLocked(normalized)
                    normalized
                }
            }
            _state.value = loadedState
            loaded = true
        }
    }

    suspend fun update(transform: (SharedState) -> SharedState) {
        ensureLoaded()
        val newState = mutex.withLock {
            val current = _state.value
            val next = transform(current)
            if (next == current) return@withLock current
            withContext(Dispatchers.IO) { saveLocked(next) }
            next
        }
        _state.value = newState
    }

    private fun saveLocked(state: SharedState) {
        file.writeText(json.encodeToString(state))
    }
}
