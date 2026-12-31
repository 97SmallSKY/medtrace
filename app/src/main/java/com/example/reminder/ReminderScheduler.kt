package com.example.reminder

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.example.data.local.CheckupStatus
import com.example.data.local.MedTraceDatabase
import com.example.data.local.QuantityFormatter
import java.util.Calendar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

object ReminderScheduler {
  const val CHANNEL_ID = "medtrace_reminders"
  const val EXTRA_TYPE = "extra_type"
  const val EXTRA_TITLE = "extra_title"
  const val EXTRA_BODY = "extra_body"
  const val EXTRA_TIME_OF_DAY = "extra_time_of_day"
  const val EXTRA_ID = "extra_id"

  const val TYPE_MEDICATION = "MEDICATION"
  const val TYPE_CHECKUP = "CHECKUP"

  private const val MED_REQUEST_CODE_BASE = 10_000
  private const val CHECKUP_REQUEST_CODE_BASE = 30_000

  fun createNotificationChannel(context: Context) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      val manager = context.getSystemService(NotificationManager::class.java) ?: return
      val channel =
        NotificationChannel(
            CHANNEL_ID,
            "用药与复查提醒",
            NotificationManager.IMPORTANCE_HIGH,
          )
          .apply {
            description = "按时推送每日服药计划与复查检查提醒"
            enableVibration(true)
          }
      manager.createNotificationChannel(channel)
    }
  }

  fun hasNotificationPermission(context: Context): Boolean {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
        PackageManager.PERMISSION_GRANTED
    } else {
      val nm = context.getSystemService(NotificationManager::class.java)
      nm?.areNotificationsEnabled() ?: true
    }
  }

  fun canScheduleExactAlarms(context: Context): Boolean {
    val am = context.getSystemService(AlarmManager::class.java) ?: return false
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
      am.canScheduleExactAlarms()
    } else {
      true
    }
  }

  fun openNotificationSettings(context: Context) {
    val intent =
      Intent().apply {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
          action = Settings.ACTION_APP_NOTIFICATION_SETTINGS
          putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        } else {
          action = Settings.ACTION_APPLICATION_DETAILS_SETTINGS
          data = Uri.parse("package:${context.packageName}")
        }
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      }
    context.startActivity(intent)
  }

  fun openExactAlarmSettings(context: Context) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
      val intent =
        Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
          data = Uri.parse("package:${context.packageName}")
          addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
      context.startActivity(intent)
    } else {
      openNotificationSettings(context)
    }
  }

  /**
   * 仅在存在启用的服药计划或待完成复查时注册精确闹钟（零后台轮询、零前台服务）。
   */
  suspend fun scheduleAllActiveReminders(context: Context, db: MedTraceDatabase): Int =
    withContext(Dispatchers.IO) {
      createNotificationChannel(context)
      val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return@withContext 0
      val meds = db.medicationDao().observeActiveMedications().first().associateBy { it.id }
      val schedules = db.scheduleDao().observeActiveSchedules().first()
      val checkups = db.checkupDao().observeAllCheckups().first()
      val now = System.currentTimeMillis()
      var scheduledCount = 0

      schedules.forEach { schedule ->
        val med = meds[schedule.medicationId]
        val reqCode = MED_REQUEST_CODE_BASE + (schedule.id.toInt() and 0x3FFF)
        if (schedule.enabled && !schedule.isDeleted && med != null && med.reminderEnabled && med.isActive) {
          val triggerAt = nextTriggerForTimeOfDay(schedule.timeOfDay, now)
          val body =
            "${med.specification} · ${QuantityFormatter.formatWithUnit(schedule.doseAmount, med.unit)} · ${schedule.mealNote}"
          scheduleSingleAlarm(
            context = context,
            alarmManager = alarmManager,
            requestCode = reqCode,
            triggerAtMillis = triggerAt,
            type = TYPE_MEDICATION,
            id = schedule.id,
            title = "服药提醒：${med.name}",
            body = body,
            timeOfDay = schedule.timeOfDay,
          )
          scheduledCount++
        } else {
          cancelAlarm(context, alarmManager, reqCode)
        }
      }

      checkups.forEach { checkup ->
        val reqCode = CHECKUP_REQUEST_CODE_BASE + (checkup.id.toInt() and 0x3FFF)
        val triggerAt = checkup.scheduledAt - checkup.reminderLeadMinutes.toLong() * 60_000L
        if (checkup.reminderEnabled && checkup.status == CheckupStatus.UPCOMING && triggerAt > now) {
          val leadHint =
            if (checkup.reminderLeadMinutes > 0)
              "（${com.example.data.local.CheckupEnums.leadLabel(checkup.reminderLeadMinutes)}提醒）"
            else ""
          scheduleSingleAlarm(
            context = context,
            alarmManager = alarmManager,
            requestCode = reqCode,
            triggerAtMillis = triggerAt,
            type = TYPE_CHECKUP,
            id = checkup.id,
            title = "复查提醒：${checkup.title}$leadHint",
            body = "${checkup.hospital} · ${checkup.location}（${checkup.scheduledTime}）",
            timeOfDay = checkup.scheduledTime,
          )
          scheduledCount++
        } else {
          cancelAlarm(context, alarmManager, reqCode)
        }
      }

      scheduledCount
    }

  fun scheduleNextDayMedicationAlarm(
    context: Context,
    scheduleId: Long,
    title: String,
    body: String,
    timeOfDay: String,
  ) {
    val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
    val triggerAt = nextTriggerForTimeOfDay(timeOfDay, System.currentTimeMillis() + 60_000L)
    val reqCode = MED_REQUEST_CODE_BASE + (scheduleId.toInt() and 0x3FFF)
    scheduleSingleAlarm(
      context = context,
      alarmManager = alarmManager,
      requestCode = reqCode,
      triggerAtMillis = triggerAt,
      type = TYPE_MEDICATION,
      id = scheduleId,
      title = title,
      body = body,
      timeOfDay = timeOfDay,
    )
  }

  private fun scheduleSingleAlarm(
    context: Context,
    alarmManager: AlarmManager,
    requestCode: Int,
    triggerAtMillis: Long,
    type: String,
    id: Long,
    title: String,
    body: String,
    timeOfDay: String,
  ) {
    val intent =
      Intent(context, AlarmReceiver::class.java).apply {
        putExtra(EXTRA_TYPE, type)
        putExtra(EXTRA_ID, id)
        putExtra(EXTRA_TITLE, title)
        putExtra(EXTRA_BODY, body)
        putExtra(EXTRA_TIME_OF_DAY, timeOfDay)
      }
    val pendingIntent =
      PendingIntent.getBroadcast(
        context,
        requestCode,
        intent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
      )

    try {
      if (canScheduleExactAlarms(context)) {
        alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pendingIntent)
      } else {
        alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pendingIntent)
      }
    } catch (_: SecurityException) {
      alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pendingIntent)
    }
  }

  private fun cancelAlarm(context: Context, alarmManager: AlarmManager, requestCode: Int) {
    val intent = Intent(context, AlarmReceiver::class.java)
    val existing =
      PendingIntent.getBroadcast(
        context,
        requestCode,
        intent,
        PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
      )
    if (existing != null) {
      alarmManager.cancel(existing)
      existing.cancel()
    }
  }

  private fun nextTriggerForTimeOfDay(timeOfDay: String, nowMillis: Long): Long {
    val parts = timeOfDay.split(":")
    val hour = parts.getOrNull(0)?.toIntOrNull()?.coerceIn(0, 23) ?: 8
    val minute = parts.getOrNull(1)?.toIntOrNull()?.coerceIn(0, 59) ?: 0
    val cal =
      Calendar.getInstance().apply {
        timeInMillis = nowMillis
        set(Calendar.HOUR_OF_DAY, hour)
        set(Calendar.MINUTE, minute)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
      }
    if (cal.timeInMillis <= nowMillis) {
      cal.add(Calendar.DAY_OF_YEAR, 1)
    }
    return cal.timeInMillis
  }
}
