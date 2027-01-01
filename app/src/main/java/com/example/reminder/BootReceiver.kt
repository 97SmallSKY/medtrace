package com.example.reminder

import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.data.local.MedTraceDatabase
import com.example.data.logging.DiagnosticLogger
import com.example.data.logging.LogTag
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class BootReceiver : BroadcastReceiver() {
  override fun onReceive(context: Context, intent: Intent) {
    val action = intent.action ?: return
    if (
      action != Intent.ACTION_BOOT_COMPLETED &&
        action != Intent.ACTION_MY_PACKAGE_REPLACED &&
        action != AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED
    ) {
      return
    }
    DiagnosticLogger.info(LogTag.NOTIFY, "boot action=$action")
    val pendingResult = goAsync()
    val appContext = context.applicationContext
    CoroutineScope(Dispatchers.IO).launch {
      try {
        val db = MedTraceDatabase.getInstance(appContext)
        val result = ReminderScheduler.scheduleAllActiveRemindersDetailed(appContext, db)
        DiagnosticLogger.info(LogTag.NOTIFY, "boot action=$action result=$result")
      } catch (e: RuntimeException) {
        DiagnosticLogger.error(LogTag.NOTIFY, "boot action=$action result=FAILED", errorDetail = e.reminderErrorDetail())
      } finally {
        pendingResult.finish()
      }
    }
  }
}
