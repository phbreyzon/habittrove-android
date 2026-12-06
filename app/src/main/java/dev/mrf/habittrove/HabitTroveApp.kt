package dev.mrf.habittrove

import android.app.Application
import dev.mrf.habittrove.data.local.AppStateStore
import dev.mrf.habittrove.data.local.SharedStore
import dev.mrf.habittrove.data.sync.SharedSyncManager

class HabitTroveApp : Application() {
    lateinit var store: AppStateStore
        private set
    lateinit var sharedStore: SharedStore
        private set
    lateinit var sync: SharedSyncManager
        private set

    override fun onCreate() {
        super.onCreate()
        store = AppStateStore(this)
        sharedStore = SharedStore(this)
        sync = SharedSyncManager(store, sharedStore)
    }
}
