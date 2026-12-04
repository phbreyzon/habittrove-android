package dev.mrf.habittrove

import android.app.Application
import dev.mrf.habittrove.data.local.AppStateStore

class HabitTroveApp : Application() {
    lateinit var store: AppStateStore
        private set

    override fun onCreate() {
        super.onCreate()
        store = AppStateStore(this)
    }
}
