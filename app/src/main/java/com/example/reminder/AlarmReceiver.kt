package com.example.reminder

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.local.DateUtils
import com.example.data.local.MedStatus
import com.example.data.local.MedTraceDatabase
import com.example.data.local.ScheduleDoseResolver
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class AlarmReceiver : BroadcastReceiver() {
  override fun onReceive(context: Context, intent: Intent) {
    val type = intent.getStringExtra(ReminderScheduler.EXTRA_TYPE) ?: ReminderScheduler.TYPE_MEDICATION
    val id = intent.getLongExtra(ReminderScheduler.EXTRA_ID, 0L)

    ReminderScheduler.createNotificationChannel(context)

    // 1. 处理最晚时间未服响铃 / 15 分钟推迟续响闹钟：必须校验数据库最新打卡状态，已完成则静默放弃防误响
    if (type == ReminderScheduler.TYPE_MEDICATION_OVERDUE || type == ReminderScheduler.TYPE_MEDICATION_SNOOZE) {
      val pending = goAsync()
      val appCtx = context.applicationContext
      val scheduledDate =
        intent.getStringExtra(ReminderScheduler.EXTRA_SCHEDULED_DATE).orEmpty().ifBlank { DateUtils.todayIso() }
      val isSnooze = type == ReminderScheduler.TYPE_MEDICATION_SNOOZE
      CoroutineScope(Dispatchers.IO).launch {
        try {
          val db = MedTraceDatabase.getInstance(appCtx)
          val schedule = db.scheduleDao().getScheduleById(id)
          val med = schedule?.let { db.medicationDao().getMedicationById(it.medicationId) }
          val validSchedule =
            schedule != null &&
              schedule.enabled &&
              !schedule.isDeleted &&
              schedule.overdueAlarmEnabled &&
              med != null &&
              med.isActive &&
              !med.isDeleted &&
              med.reminderEnabled &&
              ScheduleDoseResolver.resolveDoseForDate(schedule, scheduledDate) != null

          if (validSchedule) {
            val log = db.logDao().findByScheduleAndDate(id, scheduledDate)
            val shouldRing =
              if (isSnooze) {
                log == null || log.status == MedStatus.PENDING || log.status == MedStatus.DELAYED
              } else {
                log == null || log.status == MedStatus.PENDING
              }
            if (shouldRing) {
              val serviceIntent =
                Intent(appCtx, MedicationAlarmService::class.java).apply {
                  action = MedicationAlarmService.ACTION_START_ALARM
                  putExtras(intent)
                  putExtra(ReminderScheduler.EXTRA_IS_SNOOZE, isSnooze)
                  putExtra(ReminderScheduler.EXTRA_SCHEDULED_DATE, scheduledDate)
                }
              ContextCompat.startForegroundService(appCtx, serviceIntent)
            }
          }
          ReminderScheduler.scheduleAllActiveReminders(appCtx, db)
        } catch (_: Exception) {
          // 防崩溃兜底
        } finally {
          pending.finish()
        }
      }
      return
    }

    // 2. 处理常规服药提醒与复查提醒通知
    val title = intent.getStringExtra(ReminderScheduler.EXTRA_TITLE) ?: "用药提醒"
    val body = intent.getStringExtra(ReminderScheduler.EXTRA_BODY) ?: "请打开私人医生查看今日待办"
    val timeOfDay = intent.getStringExtra(ReminderScheduler.EXTRA_TIME_OF_DAY) ?: "08:00"

    if (ReminderScheduler.hasNotificationPermission(context)) {
      val openIntent =
        Intent(context, MainActivity::class.java).apply {
          flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
      val contentPending =
        PendingIntent.getActivity(
          context,
          (id.toInt() and 0x7FFF),
          openIntent,
          PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

      val notification =
        NotificationCompat.Builder(context, ReminderScheduler.CHANNEL_ID)
          .setSmallIcon(R.drawable.ic_notification_medtrace)
          .setContentTitle(title)
          .setContentText(body)
          .setStyle(NotificationCompat.BigTextStyle().bigText(body))
          .setPriority(NotificationCompat.PRIORITY_HIGH)
          .setCategory(NotificationCompat.CATEGORY_REMINDER)
          .setAutoCancel(true)
          .setContentIntent(contentPending)
          .build()

      val nm = context.getSystemService(NotificationManager::class.java)
      nm?.notify((type.hashCode() xor id.toInt()) and 0x7FFFFFFF, notification)
    }

    if (type == ReminderScheduler.TYPE_MEDICATION && id > 0L) {
      val pending = goAsync()
      val appCtx = context.applicationContext
      CoroutineScope(Dispatchers.IO).launch {
        try {
          val db = MedTraceDatabase.getInstance(appCtx)
          ReminderScheduler.scheduleAllActiveReminders(appCtx, db)
        } catch (_: Exception) {
          ReminderScheduler.scheduleNextDayMedicationAlarm(appCtx, id, title, body, timeOfDay)
        } finally {
          pending.finish()
        }
      }
    }
  }
}
