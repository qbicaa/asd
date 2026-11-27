package com.polaraicoach

import android.app.Application
import androidx.work.Configuration
import com.polaraicoach.data.sync.SyncWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class PolarCoachApp : Application(), Configuration.Provider {
    lateinit var container: AppContainer
        private set

    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().setMinimumLoggingLevel(android.util.Log.INFO).build()

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        appScope.launch {
            container.refreshConnected()
            if (container.connected.value) {
                val s = container.settings.state.value
                SyncWorker.schedulePeriodic(this@PolarCoachApp, s.syncIntervalHours, s.wifiOnlySync)
            }
        }
    }
}
