package com.example

import android.app.Application
import com.example.data.config.SecureConfigStore
import com.example.data.local.MedTraceDatabase
import com.example.data.local.MedTraceRepository
import com.example.data.local.SeedDataManager
import com.example.data.logging.DiagnosticLogger
import com.example.data.logging.LogTag
import com.example.reminder.ReminderScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class AppContainer(context: android.content.Context) {
  val database: MedTraceDatabase = MedTraceDatabase.getInstance(context)
  val repository: MedTraceRepository = MedTraceRepository(database) { medication ->
    ReminderScheduler.postLowStockNotification(context.applicationContext, medication)
  }
  val configStore: SecureConfigStore = SecureConfigStore(context)
}

class MedTraceApp : Application() {
  lateinit var container: AppContainer
    private set

  private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

  override fun onCreate() {
    super.onCreate()
    DiagnosticLogger.init(applicationContext)
    container = AppContainer(this)
    ReminderScheduler.createNotificationChannel(applicationContext)
    appScope.launch {
      try {
        SeedDataManager.seedIfFirstLaunch(applicationContext, container.database)
      } catch (e: Exception) {
        DiagnosticLogger.error(LogTag.DB, "初始化药品检索词库失败", throwable = e)
      }
      try {
        val scheduled = ReminderScheduler.scheduleAllActiveReminders(applicationContext, container.database)
        DiagnosticLogger.info(LogTag.NOTIFY, "启动时已同步本地定时提醒：$scheduled 项")
      } catch (e: Exception) {
        DiagnosticLogger.error(LogTag.NOTIFY, "启动时同步本地定时提醒失败", throwable = e)
      }
    }
  }
}
