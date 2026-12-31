package com.example

import android.app.Application
import com.example.data.config.SecureConfigStore
import com.example.data.local.MedTraceDatabase
import com.example.data.local.MedTraceRepository
import com.example.data.local.SeedDataManager
import com.example.reminder.ReminderScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class AppContainer(context: android.content.Context) {
  val database: MedTraceDatabase = MedTraceDatabase.getInstance(context)
  val repository: MedTraceRepository = MedTraceRepository(database)
  val configStore: SecureConfigStore = SecureConfigStore(context)
}

class MedTraceApp : Application() {
  lateinit var container: AppContainer
    private set

  private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

  override fun onCreate() {
    super.onCreate()
    container = AppContainer(this)
    ReminderScheduler.createNotificationChannel(applicationContext)
    appScope.launch {
      SeedDataManager.seedIfFirstLaunch(applicationContext, container.database)
      ReminderScheduler.scheduleAllActiveReminders(applicationContext, container.database)
    }
  }
}
