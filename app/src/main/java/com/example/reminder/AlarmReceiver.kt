package com.example.reminder

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import com.example.data.local.DateUtils
import com.example.data.local.MedStatus
import com.example.data.local.MedTraceDatabase
import com.example.data.local.ScheduleDoseResolver
import com.example.data.logging.DiagnosticLogger
import com.example.data.logging.LogTag
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class AlarmReceiver : BroadcastReceiver() {
  override fun onReceive(context: Context, intent: Intent) {
    val now = System.currentTimeMillis()
    val type = intent.getStringExtra(ReminderScheduler.EXTRA_TYPE) ?: ReminderScheduler.TYPE_MEDICATION
    val id = intent.getLongExtra(ReminderScheduler.EXTRA_ID, 0L)
    val expected = intent.getLongExtra(ReminderScheduler.EXTRA_EXPECTED_TRIGGER_AT, 0L)
    val delayMs = if (expected > 0) now - expected else null
    DiagnosticLogger.info(LogTag.NOTIFY, "receive type=$type id=$id expectedTriggerAt=$expected delayMs=$delayMs")

    val appCtx = context.applicationContext
    val isTest = type == ReminderScheduler.TYPE_TEST_OVERDUE_ALARM
    val isSnooze = type == ReminderScheduler.TYPE_MEDICATION_SNOOZE
    val scheduledDate = intent.getStringExtra(ReminderScheduler.EXTRA_SCHEDULED_DATE)
      .orEmpty().ifBlank { DateUtils.formatIsoDate(now) }

    fun startAlarm() {
      val serviceIntent = Intent(appCtx, MedicationAlarmService::class.java).apply {
        action = MedicationAlarmService.ACTION_START_ALARM
        putExtras(intent)
        putExtra(ReminderScheduler.EXTRA_IS_TEST_ALARM, isTest)
        putExtra(ReminderScheduler.EXTRA_IS_SNOOZE, isSnooze)
        putExtra(ReminderScheduler.EXTRA_SCHEDULED_DATE, scheduledDate)
      }
      try {
        checkNotNull(ContextCompat.startForegroundService(appCtx, serviceIntent))
        DiagnosticLogger.info(LogTag.NOTIFY, "startService type=$type id=$id result=REQUESTED")
      } catch (e: RuntimeException) {
        DiagnosticLogger.error(LogTag.NOTIFY, "startService type=$type id=$id result=FAILED", errorDetail = e.reminderErrorDetail())
        ReminderScheduler.postAlarmFallback(appCtx, serviceIntent)
      }
    }

    if (isTest) {
      startAlarm()
      return
    }

    val pending = goAsync()
    CoroutineScope(Dispatchers.IO).launch {
      try {
        val db = MedTraceDatabase.getInstance(appCtx)
        val alarm = type == ReminderScheduler.TYPE_MEDICATION_OVERDUE || isSnooze
        if (alarm || (type == ReminderScheduler.TYPE_MEDICATION && id > 0)) {
          val schedule = db.scheduleDao().getScheduleById(id)
          val med = schedule?.let { db.medicationDao().getMedicationById(it.medicationId) }
          val validSchedule = schedule != null && schedule.enabled && !schedule.isDeleted &&
            med != null && med.isActive && !med.isDeleted &&
            med.reminderEnabled && (!alarm || schedule.overdueAlarmEnabled) &&
            ScheduleDoseResolver.resolveDoseForDate(schedule, scheduledDate) != null
          val log = db.logDao().findByScheduleAndDate(id, scheduledDate)
          val status = log?.status
          val pendingDose = status == null || status == MedStatus.PENDING ||
            (isSnooze && status == MedStatus.DELAYED && log.actualTakenAt == null)
          val deliver = validSchedule && pendingDose && (alarm || scheduledDate == DateUtils.formatIsoDate(now))
          val detail = "type=$type id=$id validSchedule=$validSchedule status=$status shouldRing=${alarm && deliver}"
          DiagnosticLogger.info(LogTag.NOTIFY, "$detail result=${if (deliver) "READY" else "SKIPPED"}")
          if (alarm && deliver) startAlarm()
          if (!deliver || alarm) return@launch
        }
        ReminderScheduler.postNotification(
          appCtx, type, id,
          intent.getStringExtra(ReminderScheduler.EXTRA_TITLE) ?: "用药提醒",
          intent.getStringExtra(ReminderScheduler.EXTRA_BODY) ?: "请打开私人医生查看今日待办",
        )
      } catch (e: RuntimeException) {
        DiagnosticLogger.error(LogTag.NOTIFY, "deliver type=$type id=$id result=FAILED", errorDetail = e.reminderErrorDetail())
      } finally {
        try {
          ReminderScheduler.scheduleAllActiveRemindersDetailed(appCtx, MedTraceDatabase.getInstance(appCtx))
        } catch (e: RuntimeException) {
          DiagnosticLogger.error(LogTag.NOTIFY, "reschedule type=$type id=$id result=FAILED", errorDetail = e.reminderErrorDetail())
        } finally {
          pending.finish()
        }
      }
    }
  }
}
