package com.example.reminder

import android.Manifest
import android.app.AlarmManager
import android.app.Notification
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
import com.example.MainActivity
import com.example.MedTraceApp
import com.example.data.local.CheckupEnums
import com.example.data.local.CheckupStatus
import com.example.data.local.DateUtils
import com.example.data.local.MedStatus
import com.example.data.local.MedTraceDatabase
import com.example.data.local.QuantityFormatter
import com.example.data.local.ScheduleDoseResolver
import java.util.Calendar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

object ReminderScheduler {
  const val CHANNEL_ID = "medtrace_reminders"
  const val CHANNEL_ID_OVERDUE_ALARM = "medtrace_overdue_alarm"

  const val EXTRA_TYPE = "extra_type"
  const val EXTRA_TITLE = "extra_title"
  const val EXTRA_BODY = "extra_body"
  const val EXTRA_TIME_OF_DAY = "extra_time_of_day"
  const val EXTRA_ID = "extra_id"
  const val EXTRA_MED_NAME = "extra_med_name"
  const val EXTRA_SPEC = "extra_spec"
  const val EXTRA_DOSE_TEXT = "extra_dose_text"
  const val EXTRA_DOSE_AMOUNT = "extra_dose_amount"
  const val EXTRA_MEAL_NOTE = "extra_meal_note"
  const val EXTRA_SCHEDULED_DATE = "extra_scheduled_date"
  const val EXTRA_OVERDUE_TIME = "extra_overdue_time"
  const val EXTRA_IS_SNOOZE = "extra_is_snooze"

  const val TYPE_MEDICATION = "MEDICATION"
  const val TYPE_MEDICATION_OVERDUE = "MEDICATION_OVERDUE"
  const val TYPE_MEDICATION_SNOOZE = "MEDICATION_SNOOZE"
  const val TYPE_CHECKUP = "CHECKUP"

  private const val MED_REQUEST_CODE_BASE = 10_000
  private const val CHECKUP_REQUEST_CODE_BASE = 30_000
  private const val OVERDUE_REQUEST_CODE_BASE = 50_000
  private const val SNOOZE_REQUEST_CODE_BASE = 70_000

  fun createNotificationChannel(context: Context) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      val manager = context.getSystemService(NotificationManager::class.java) ?: return
      val regularChannel =
        NotificationChannel(
            CHANNEL_ID,
            "用药与复查提醒",
            NotificationManager.IMPORTANCE_HIGH,
          )
          .apply {
            description = "按时推送每日服药计划与复查检查提醒"
            enableVibration(true)
          }
      manager.createNotificationChannel(regularChannel)

      // 独立高优先级全屏响铃通道（由 MedicationAlarmService 自行控制循环闹钟铃声与连续震动）
      val alarmChannel =
        NotificationChannel(
            CHANNEL_ID_OVERDUE_ALARM,
            "最晚服药防漏响铃闹钟",
            NotificationManager.IMPORTANCE_HIGH,
          )
          .apply {
            description = "超过最晚服药时间仍未打卡时触发全屏持续响铃提醒"
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            setBypassDnd(true)
            setSound(null, null)
            enableVibration(false)
          }
      manager.createNotificationChannel(alarmChannel)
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

  fun canUseFullScreenIntent(context: Context): Boolean {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
      val nm = context.getSystemService(NotificationManager::class.java)
      nm?.canUseFullScreenIntent() ?: false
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

  fun openFullScreenIntentSettings(context: Context) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
      try {
        val intent =
          Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT).apply {
            data = Uri.parse("package:${context.packageName}")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
          }
        context.startActivity(intent)
        return
      } catch (_: Exception) {
        // 某些 ROM 无此设置页时降级到通知设置页
      }
    }
    openNotificationSettings(context)
  }

  suspend fun syncAll(app: MedTraceApp) = scheduleAllActiveReminders(app, app.container.database)

  /**
   * 同步全部常规用药提醒、最晚时间未服防漏响铃闹钟及待完成复查提醒。
   */
  suspend fun scheduleAllActiveReminders(context: Context, db: MedTraceDatabase): Int =
    withContext(Dispatchers.IO) {
      createNotificationChannel(context)
      val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return@withContext 0
      val meds = db.medicationDao().observeActiveMedications().first().associateBy { it.id }
      val schedules = db.scheduleDao().observeActiveSchedules().first()
      val checkups = db.checkupDao().observeAllCheckups().first()
      val now = System.currentTimeMillis()
      val todayIso = DateUtils.formatIsoDate(now)
      val handled = db.logDao().getHandledDosesFrom(todayIso)
      val completedKeys = handled.map { it.scheduleId!! to it.scheduledDate }.toSet()
      val deletedKeys = handled.filter { it.status == MedStatus.DELETED }
        .map { it.scheduleId!! to it.scheduledDate }.toSet()
      val dailyCountByMed = schedules.groupingBy { it.medicationId }.eachCount()

      var scheduledCount = 0

      schedules.forEach { schedule ->
        val med = meds[schedule.medicationId]
        val reqCode = MED_REQUEST_CODE_BASE + (schedule.id.toInt() and 0x3FFF)
        val overdueReqCode = OVERDUE_REQUEST_CODE_BASE + (schedule.id.toInt() and 0x3FFF)

        if (med != null && med.reminderEnabled && med.isActive) {
          if ((schedule.id to todayIso) in deletedKeys) {
            cancelAlarm(context, alarmManager, SNOOZE_REQUEST_CODE_BASE + (schedule.id.toInt() and 0x3FFF))
          }
          // 1. 常规到点通知提醒
          val nextTrigger = ScheduleDoseResolver.findNextTriggerMillis(schedule, now, deletedKeys)
          if (nextTrigger != null) {
            val (triggerAt, resolvedDose) = nextTrigger
            val body =
              "${med.specification} · ${QuantityFormatter.formatWithUnit(resolvedDose, med.unit)} · ${schedule.mealNote}"
            scheduleSingleAlarm(
              context = context,
              alarmManager = alarmManager,
              requestCode = reqCode,
              triggerAtMillis = triggerAt,
              useAlarmClock = false,
              intentBuilder = {
                putExtra(EXTRA_TYPE, TYPE_MEDICATION)
                putExtra(EXTRA_ID, schedule.id)
                putExtra(EXTRA_TITLE, "服药提醒：${med.name}")
                putExtra(EXTRA_BODY, body)
                putExtra(EXTRA_TIME_OF_DAY, schedule.timeOfDay)
              },
            )
            scheduledCount++
          } else {
            cancelAlarm(context, alarmManager, reqCode)
          }

          // 2. 最晚时间未服响铃防漏闹钟
          val dailyCount = dailyCountByMed[schedule.medicationId] ?: 1
          val nextOverdue =
            ScheduleDoseResolver.findNextOverdueTriggerMillis(
              schedule = schedule,
              nowMillis = now,
              dailyTimeCount = dailyCount,
              completedDateKeys = completedKeys,
            )
          if (nextOverdue != null) {
            val doseText = QuantityFormatter.formatWithUnit(nextOverdue.doseAmount, med.unit)
            scheduleSingleAlarm(
              context = context,
              alarmManager = alarmManager,
              requestCode = overdueReqCode,
              triggerAtMillis = nextOverdue.triggerMillis,
              useAlarmClock = true,
              intentBuilder = {
                putExtra(EXTRA_TYPE, TYPE_MEDICATION_OVERDUE)
                putExtra(EXTRA_ID, schedule.id)
                putExtra(EXTRA_MED_NAME, med.name)
                putExtra(EXTRA_SPEC, med.specification)
                putExtra(EXTRA_DOSE_TEXT, doseText)
                putExtra(EXTRA_DOSE_AMOUNT, nextOverdue.doseAmount)
                putExtra(EXTRA_MEAL_NOTE, schedule.mealNote)
                putExtra(EXTRA_TIME_OF_DAY, schedule.timeOfDay)
                putExtra(EXTRA_SCHEDULED_DATE, nextOverdue.scheduledDateIso)
                putExtra(EXTRA_OVERDUE_TIME, nextOverdue.overdueTimeLabel)
                putExtra(EXTRA_IS_SNOOZE, false)
              },
            )
            scheduledCount++
          } else {
            cancelAlarm(context, alarmManager, overdueReqCode)
          }
        } else {
          cancelAlarm(context, alarmManager, reqCode)
          cancelAlarm(context, alarmManager, overdueReqCode)
          cancelAlarm(context, alarmManager, SNOOZE_REQUEST_CODE_BASE + (schedule.id.toInt() and 0x3FFF))
        }
      }

      checkups.forEach { checkup ->
        val reqCode = CHECKUP_REQUEST_CODE_BASE + (checkup.id.toInt() and 0x3FFF)
        val triggerAt = checkup.scheduledAt - checkup.reminderLeadMinutes.toLong() * 60_000L
        if (checkup.reminderEnabled && checkup.status == CheckupStatus.UPCOMING && triggerAt > now) {
          val leadHint =
            if (checkup.reminderLeadMinutes > 0)
              "（${CheckupEnums.leadLabel(checkup.reminderLeadMinutes)}提醒）"
            else ""
          scheduleSingleAlarm(
            context = context,
            alarmManager = alarmManager,
            requestCode = reqCode,
            triggerAtMillis = triggerAt,
            useAlarmClock = false,
            intentBuilder = {
              putExtra(EXTRA_TYPE, TYPE_CHECKUP)
              putExtra(EXTRA_ID, checkup.id)
              putExtra(EXTRA_TITLE, "复查提醒：${checkup.title}$leadHint")
              putExtra(EXTRA_BODY, "${checkup.hospital} · ${checkup.location}（${checkup.scheduledTime}）")
              putExtra(EXTRA_TIME_OF_DAY, checkup.scheduledTime)
            },
          )
          scheduledCount++
        } else {
          cancelAlarm(context, alarmManager, reqCode)
        }
      }

      scheduledCount
    }

  fun cancelOverdueAndSnoozeAlarm(context: Context, scheduleId: Long) {
    val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
    val overdueReq = OVERDUE_REQUEST_CODE_BASE + (scheduleId.toInt() and 0x3FFF)
    val snoozeReq = SNOOZE_REQUEST_CODE_BASE + (scheduleId.toInt() and 0x3FFF)
    cancelAlarm(context, alarmManager, overdueReq)
    cancelAlarm(context, alarmManager, snoozeReq)
  }

  fun scheduleSnoozeAlarm(
    context: Context,
    scheduleId: Long,
    medName: String,
    spec: String,
    doseText: String,
    doseAmount: Double,
    mealNote: String,
    timeOfDay: String,
    scheduledDate: String,
    delayMinutes: Int = 15,
  ) {
    val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
    val triggerAt = System.currentTimeMillis() + delayMinutes.coerceAtLeast(1) * 60_000L
    val snoozeReq = SNOOZE_REQUEST_CODE_BASE + (scheduleId.toInt() and 0x3FFF)
    scheduleSingleAlarm(
      context = context,
      alarmManager = alarmManager,
      requestCode = snoozeReq,
      triggerAtMillis = triggerAt,
      useAlarmClock = true,
      intentBuilder = {
        putExtra(EXTRA_TYPE, TYPE_MEDICATION_SNOOZE)
        putExtra(EXTRA_ID, scheduleId)
        putExtra(EXTRA_MED_NAME, medName)
        putExtra(EXTRA_SPEC, spec)
        putExtra(EXTRA_DOSE_TEXT, doseText)
        putExtra(EXTRA_DOSE_AMOUNT, doseAmount)
        putExtra(EXTRA_MEAL_NOTE, mealNote)
        putExtra(EXTRA_TIME_OF_DAY, timeOfDay)
        putExtra(EXTRA_SCHEDULED_DATE, scheduledDate)
        putExtra(EXTRA_OVERDUE_TIME, DateUtils.formatTime(triggerAt))
        putExtra(EXTRA_IS_SNOOZE, true)
      },
    )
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
      useAlarmClock = false,
      intentBuilder = {
        putExtra(EXTRA_TYPE, TYPE_MEDICATION)
        putExtra(EXTRA_ID, scheduleId)
        putExtra(EXTRA_TITLE, title)
        putExtra(EXTRA_BODY, body)
        putExtra(EXTRA_TIME_OF_DAY, timeOfDay)
      },
    )
  }

  private fun scheduleSingleAlarm(
    context: Context,
    alarmManager: AlarmManager,
    requestCode: Int,
    triggerAtMillis: Long,
    useAlarmClock: Boolean,
    intentBuilder: Intent.() -> Unit,
  ) {
    val intent = Intent(context, AlarmReceiver::class.java).apply(intentBuilder)
    val pendingIntent =
      PendingIntent.getBroadcast(
        context,
        requestCode,
        intent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
      )

    try {
      if (useAlarmClock && canScheduleExactAlarms(context)) {
        val showIntent =
          PendingIntent.getActivity(
            context,
            requestCode,
            Intent(context, MainActivity::class.java).apply {
              flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
          )
        alarmManager.setAlarmClock(
          AlarmManager.AlarmClockInfo(triggerAtMillis, showIntent),
          pendingIntent,
        )
      } else if (canScheduleExactAlarms(context)) {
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
