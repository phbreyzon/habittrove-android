package dev.mrf.habittrove.data.local

import android.content.Context
import dev.mrf.habittrove.data.model.AppState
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

class AppStateStore(private val context: Context) {
    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true; encodeDefaults = true }
    private val mutex = Mutex()
    private val loadMutex = Mutex()
    @Volatile private var loaded = false
    private val file: File get() = File(context.filesDir, "habittrove-state.json")

    private val _state = MutableStateFlow(AppState())
    val state: StateFlow<AppState> = _state.asStateFlow()

    suspend fun load() = ensureLoaded()

    suspend fun ensureLoaded() {
        if (loaded) return
        loadMutex.withLock {
            if (loaded) return
            val loadedState = withContext(Dispatchers.IO) {
                if (!file.exists()) {
                    AppState().also { saveLocked(it) }
                } else {
                    runCatching { json.decodeFromString<AppState>(file.readText()) }
                        .getOrElse { AppState().also { s -> saveLocked(s) } }
                }
            }
            _state.value = loadedState
            loaded = true
        }
    }

    suspend fun update(transform: (AppState) -> AppState) {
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

    private fun saveLocked(state: AppState) {
        file.writeText(json.encodeToString(state))
    }


}
