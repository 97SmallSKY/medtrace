package com.example.reminder

import android.Manifest
import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.MedTraceApp
import com.example.R
import com.example.data.local.CheckupEnums
import com.example.data.local.CheckupStatus
import com.example.data.local.DateUtils
import com.example.data.local.MedStatus
import com.example.data.local.isPendingDose
import com.example.data.local.MedTraceDatabase
import com.example.data.local.MedicationEntity
import com.example.data.local.MedicationLogEntity
import com.example.data.local.MedicationScheduleEntity
import com.example.data.local.QuantityFormatter
import com.example.data.local.ScheduleDoseResolver
import com.example.data.logging.DiagnosticLogger
import com.example.data.logging.LogTag
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

data class ReminderHealthStatus(
  val notificationPermissionGranted: Boolean = false,
  val notificationsEnabled: Boolean = false,
  val regularChannelEnabled: Boolean = false,
  val overdueChannelEnabled: Boolean = false,
  val canScheduleExactAlarms: Boolean = false,
  val canUseFullScreenIntent: Boolean = false,
  val ignoringBatteryOptimizations: Boolean = false,
) {
  fun missingNotificationItems(channel: String? = null): List<String> = buildList {
    if (!notificationPermissionGranted) add("允许发送通知")
    else if (!notificationsEnabled) add("通知总开关")
    if (channel != ReminderScheduler.CHANNEL_ID_OVERDUE_ALARM && !regularChannelEnabled) add("用药与复查提醒")
    if (channel != ReminderScheduler.CHANNEL_ID && !overdueChannelEnabled) add("最晚服药防漏响铃闹钟")
  }
  val isNotificationReady get() = missingNotificationItems().isEmpty()
  val missingCoreItems get() = buildList {
    addAll(missingNotificationItems())
    if (!canScheduleExactAlarms) add("精确闹钟")
  }
  val isCoreReminderReady get() = isNotificationReady && canScheduleExactAlarms
  val missingSavePromptItems get() = buildList {
    addAll(missingCoreItems)
    if (!ignoringBatteryOptimizations) add("后台不受限制")
  }
}

data class ReminderSyncResult(
  val totalCount: Int,
  val exactCount: Int,
  val inexactCount: Int,
  val health: ReminderHealthStatus,
) {
  val message: String get() = when {
    !health.canScheduleExactAlarms ->
      "已同步 $totalCount 项提醒（其中 $inexactCount 项未开精确闹钟，系统休眠时可能延迟或漏响）"
    inexactCount > 0 ->
      "已同步 $totalCount 项提醒（其中 $inexactCount 项未能精确安排，系统休眠时可能延迟或漏响）"
    totalCount == 0 -> "当前没有需要安排的提醒"
    else -> "已精确安排 $exactCount 项提醒"
  }
}

data class TestReminderOutcome(val success: Boolean, val message: String)

internal fun Throwable.reminderErrorDetail(): String =
  generateSequence(this) { it.cause }.joinToString(" <- ") { error ->
    "${error.javaClass.name} at ${error.stackTrace.take(5).joinToString()}"
  }

internal fun findMissedOverdueTasks(
  nowMillis: Long,
  todayIso: String,
  medications: List<MedicationEntity>,
  schedules: List<MedicationScheduleEntity>,
  logs: List<MedicationLogEntity>,
): List<MedicationScheduleEntity> {
  val enabledMeds = medications.filter { it.isActive && !it.isDeleted && it.reminderEnabled }.map { it.id }.toSet()
  val active = schedules.filter { it.enabled && !it.isDeleted && it.medicationId in enabledMeds }
  val counts = active.groupingBy { it.medicationId }.eachCount()
  val handled = logs.filter { it.scheduledDate == todayIso && !it.isPendingDose }
    .mapNotNull { it.scheduleId }.toSet()
  return active.filter { schedule ->
    if (schedule.id in handled || !schedule.overdueAlarmEnabled ||
      ScheduleDoseResolver.resolveDoseForDate(schedule, todayIso) == null) return@filter false
    val (time, carryDays) = ScheduleDoseResolver.computeOverdueTimeOfDay(
      schedule.timeOfDay, schedule.overdueMode, schedule.overdueGraceMinutes,
      schedule.overdueCustomTime, counts.getValue(schedule.medicationId),
    )
    carryDays == 0 && nowMillis >= DateUtils.epochForIsoAndTime(todayIso, time)
  }
}

internal fun missedReminderKey(todayIso: String, scheduleId: Long, sent: Set<String>): String? =
  "$todayIso:$scheduleId".takeUnless { it in sent }

object ReminderScheduler {
  private val lastSync = MutableStateFlow<ReminderSyncResult?>(null)
  val latestSync = lastSync.asStateFlow()

  const val CHANNEL_ID = "medtrace_reminders"
  const val CHANNEL_ID_OVERDUE_ALARM = "medtrace_overdue_alarm"
  const val CHANNEL_ID_OVERDUE_FALLBACK = "medtrace_overdue_fallback"
  const val ALARM_FALLBACK_NOTIFICATION_ID = 99_002
  const val EXTRA_START_SERVICE_ON_OPEN = "extra_start_service_on_open"

  const val EXTRA_EXPECTED_TRIGGER_AT = "extra_expected_trigger_at"
  const val EXTRA_IS_TEST_ALARM = "extra_is_test_alarm"
  const val TYPE_TEST_OVERDUE_ALARM = "TEST_OVERDUE_ALARM"
  const val TEST_OVERDUE_REQUEST_CODE = 90_001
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

  internal data class AlarmKey(val type: String, val id: Long) {
    // 保留旧请求码用于升级清理。系统匹配广播时忽略 extras，完整编号和类型必须放进 data。
    val requestCode: Int = when (type) {
      TYPE_MEDICATION -> 10_000
      TYPE_CHECKUP -> 30_000
      TYPE_MEDICATION_OVERDUE -> 50_000
      TYPE_MEDICATION_SNOOZE -> 70_000
      TYPE_TEST_OVERDUE_ALARM -> TEST_OVERDUE_REQUEST_CODE
      else -> error("Unknown alarm type: $type")
    } + (id.toInt() and 0x3FFF)

    fun broadcast(context: Context): Intent = Intent(context, AlarmReceiver::class.java)
      .setData(Uri.parse("medtrace://reminder/$type/$id"))
      .putExtra(EXTRA_TYPE, type)
      .putExtra(EXTRA_ID, id)
  }

  internal fun scheduleAlarmKeys(scheduleId: Long) = listOf(
    AlarmKey(TYPE_MEDICATION, scheduleId),
    AlarmKey(TYPE_MEDICATION_OVERDUE, scheduleId),
    AlarmKey(TYPE_MEDICATION_SNOOZE, scheduleId),
  )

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
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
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

      val fallbackChannel = NotificationChannel(
        CHANNEL_ID_OVERDUE_FALLBACK, "超时响铃兜底闹钟", NotificationManager.IMPORTANCE_HIGH,
      ).apply {
        lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        setBypassDnd(true)
        enableVibration(true)
        setSound(
          RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION),
          AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build(),
        )
      }
      manager.createNotificationChannel(fallbackChannel)
    }
  }

  private fun notificationGranted(context: Context) =
    Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
      ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
        PackageManager.PERMISSION_GRANTED

  fun hasNotificationPermission(context: Context): Boolean =
    notificationGranted(context) && context.getSystemService(NotificationManager::class.java)!!.areNotificationsEnabled()

  private fun NotificationManager.channelEnabled(id: String) =
    Build.VERSION.SDK_INT < Build.VERSION_CODES.O ||
      (getNotificationChannel(id)?.importance ?: NotificationManager.IMPORTANCE_NONE) != NotificationManager.IMPORTANCE_NONE

  fun getReminderHealth(context: Context): ReminderHealthStatus {
    val manager = context.getSystemService(NotificationManager::class.java)!!
    return ReminderHealthStatus(
      notificationPermissionGranted = notificationGranted(context),
      notificationsEnabled = manager.areNotificationsEnabled(),
      regularChannelEnabled = manager.channelEnabled(CHANNEL_ID),
      overdueChannelEnabled = manager.channelEnabled(CHANNEL_ID_OVERDUE_ALARM),
      canScheduleExactAlarms = canScheduleExactAlarms(context),
      canUseFullScreenIntent = canUseFullScreenIntent(context),
      ignoringBatteryOptimizations = context.getSystemService(PowerManager::class.java)!!
        .isIgnoringBatteryOptimizations(context.packageName),
    )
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

  fun openAppDetailsSettings(context: Context) {
    context.startActivity(
      Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    )
  }

  private fun openSettings(context: Context, intent: Intent, fallback: () -> Unit = { openAppDetailsSettings(context) }) {
    try {
      context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (e: ActivityNotFoundException) {
      DiagnosticLogger.warn(LogTag.NOTIFY, "settings action=${intent.action}", errorDetail = e.reminderErrorDetail())
      fallback()
    } catch (e: SecurityException) {
      DiagnosticLogger.warn(LogTag.NOTIFY, "settings action=${intent.action}", errorDetail = e.reminderErrorDetail())
      fallback()
    }
  }

  fun openBatteryOptimizationSettings(context: Context) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
      val request = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}"))
      openSettings(context, request) {
        openSettings(context, Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
      }
    } else openAppDetailsSettings(context)
  }

  fun openNotificationSettings(context: Context) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      openSettings(context, Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
    } else openAppDetailsSettings(context)
  }

  fun openExactAlarmSettings(context: Context) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
      openSettings(context, Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${context.packageName}")))
    } else openNotificationSettings(context)
  }

  fun openFullScreenIntentSettings(context: Context) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
      openSettings(context, Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:${context.packageName}")))
    } else openNotificationSettings(context)
  }

  suspend fun syncAll(app: MedTraceApp) = scheduleAllActiveReminders(app, app.container.database)

  /**
   * 同步全部常规用药提醒、最晚时间未服防漏响铃闹钟及待完成复查提醒。
   */
  suspend fun scheduleAllActiveReminders(context: Context, db: MedTraceDatabase): Int =
    scheduleAllActiveRemindersDetailed(context, db).totalCount

  suspend fun scheduleAllActiveRemindersDetailed(context: Context, db: MedTraceDatabase): ReminderSyncResult =
    withContext(Dispatchers.IO) {
      createNotificationChannel(context)
      val health = getReminderHealth(context)
      val alarmManager = context.getSystemService(AlarmManager::class.java)!!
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

      var exactCount = 0
      var inexactCount = 0
      suspend fun register(key: AlarmKey, triggerAtMillis: Long, intentBuilder: Intent.() -> Unit) {
        cancelLegacyAlarm(context, alarmManager, key)
        if (scheduleSingleAlarm(context, alarmManager, key, triggerAtMillis, health, intentBuilder)) {
          exactCount++
        } else {
          inexactCount++
        }
      }

      schedules.forEach { schedule ->
        val med = meds[schedule.medicationId]
        val (regular, overdue, snooze) = scheduleAlarmKeys(schedule.id)

        if (med != null && med.reminderEnabled && med.isActive) {
          if ((schedule.id to todayIso) in deletedKeys) {
            cancelAlarm(context, alarmManager, snooze)
          }
          // 1. 常规到点通知提醒
          val nextTrigger = ScheduleDoseResolver.findNextTriggerMillis(schedule, now, completedKeys)
          if (nextTrigger != null) {
            val (triggerAt, resolvedDose) = nextTrigger
            val body =
              "${med.specification} · ${QuantityFormatter.formatWithUnit(resolvedDose, med.unit)} · ${schedule.mealNote}"
            register(
              key = regular,
              triggerAtMillis = triggerAt,
              intentBuilder = {
                putExtra(EXTRA_SCHEDULED_DATE, DateUtils.formatIsoDate(triggerAt))
                putExtra(EXTRA_TITLE, "服药提醒：${med.name}")
                putExtra(EXTRA_BODY, body)
                putExtra(EXTRA_TIME_OF_DAY, schedule.timeOfDay)
              },
            )
          } else {
            cancelAlarm(context, alarmManager, regular)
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
            register(
              key = overdue,
              triggerAtMillis = nextOverdue.triggerMillis,
              intentBuilder = {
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
          } else {
            cancelAlarm(context, alarmManager, overdue)
          }
        } else {
          cancelAlarm(context, alarmManager, regular)
          cancelAlarm(context, alarmManager, overdue)
          cancelAlarm(context, alarmManager, snooze)
        }
      }

      checkups.forEach { checkup ->
        val key = AlarmKey(TYPE_CHECKUP, checkup.id)
        val triggerAt = checkup.scheduledAt - checkup.reminderLeadMinutes.toLong() * 60_000L
        if (checkup.reminderEnabled && checkup.status == CheckupStatus.UPCOMING && triggerAt > now) {
          val leadHint =
            if (checkup.reminderLeadMinutes > 0)
              "（${CheckupEnums.leadLabel(checkup.reminderLeadMinutes)}提醒）"
            else ""
          register(
            key = key,
            triggerAtMillis = triggerAt,
            intentBuilder = {
              putExtra(EXTRA_TITLE, "复查提醒：${checkup.title}$leadHint")
              putExtra(EXTRA_BODY, "${checkup.hospital} · ${checkup.location}（${checkup.scheduledTime}）")
              putExtra(EXTRA_TIME_OF_DAY, checkup.scheduledTime)
            },
          )
        } else {
          cancelAlarm(context, alarmManager, key)
        }
      }

      ReminderSyncResult(exactCount + inexactCount, exactCount, inexactCount, health).also {
        lastSync.value = it
        DiagnosticLogger.info(LogTag.NOTIFY, "sync $it")
      }
    }

  suspend fun cancelScheduleAlarms(context: Context, scheduleId: Long) {
    val manager = context.getSystemService(AlarmManager::class.java)!!
    val alarms = scheduleAlarmKeys(scheduleId)
    alarms.forEach { cancelAlarm(context, manager, it) }
    DiagnosticLogger.info(LogTag.NOTIFY, "cancel scheduleId=$scheduleId requestCodes=${alarms.map { it.requestCode }}")
  }

  suspend fun cancelOverdueAndSnoozeAlarm(context: Context, scheduleId: Long) {
    val manager = context.getSystemService(AlarmManager::class.java)!!
    val (_, overdue, snooze) = scheduleAlarmKeys(scheduleId)
    cancelAlarm(context, manager, overdue)
    cancelAlarm(context, manager, snooze)
  }

  suspend fun cancelCheckupAlarm(context: Context, checkupId: Long) {
    cancelAlarm(context, context.getSystemService(AlarmManager::class.java)!!, AlarmKey(TYPE_CHECKUP, checkupId))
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
    triggerAt: Long = System.currentTimeMillis() + delayMinutes.coerceAtLeast(1) * 60_000L,
  ) {
    val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
    scheduleSingleAlarm(
      context = context,
      alarmManager = alarmManager,
      key = AlarmKey(TYPE_MEDICATION_SNOOZE, scheduleId),
      triggerAtMillis = triggerAt,
      intentBuilder = {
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

  private fun scheduleSingleAlarm(
    context: Context,
    alarmManager: AlarmManager,
    key: AlarmKey,
    triggerAtMillis: Long,
    health: ReminderHealthStatus = getReminderHealth(context),
    intentBuilder: Intent.() -> Unit,
  ): Boolean {
    val (type, id) = key
    val requestCode = key.requestCode
    val intent = key.broadcast(context).apply(intentBuilder)
      .putExtra(EXTRA_EXPECTED_TRIGGER_AT, triggerAtMillis)
    val idField = if (type == TYPE_CHECKUP) "checkupId" else "scheduleId"
    val detail = "$idField=$id type=$type triggerAt=$triggerAtMillis requestCode=$requestCode health=$health"
    val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    val pending = PendingIntent.getBroadcast(context, requestCode, intent, flags)
    if (health.canScheduleExactAlarms) {
      val method = if (type == TYPE_CHECKUP) "setExactAndAllowWhileIdle" else "setAlarmClock"
      try {
        if (type == TYPE_CHECKUP) {
          alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pending)
        } else {
          val showIntent = PendingIntent.getActivity(
            context, requestCode, Intent(context, MainActivity::class.java)
              .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP), flags,
          )
          alarmManager.setAlarmClock(AlarmManager.AlarmClockInfo(triggerAtMillis, showIntent), pending)
        }
        DiagnosticLogger.info(LogTag.NOTIFY, "$detail method=$method result=EXACT")
        return true
      } catch (e: SecurityException) {
        DiagnosticLogger.warn(LogTag.NOTIFY, "$detail method=$method result=DENIED", errorDetail = e.reminderErrorDetail())
      }
    }
    alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pending)
    DiagnosticLogger.warn(LogTag.NOTIFY, "$detail method=setAndAllowWhileIdle result=INEXACT")
    return false
  }

  private suspend fun cancelAlarm(context: Context, manager: AlarmManager, key: AlarmKey) {
    val existing = PendingIntent.getBroadcast(
      context, key.requestCode, key.broadcast(context), PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
    )
    if (existing != null) {
      manager.cancel(existing)
      existing.cancel()
    }
    cancelLegacyAlarm(context, manager, key)
  }

  private suspend fun cancelLegacyAlarm(context: Context, manager: AlarmManager, key: AlarmKey) {
    val requestCode = key.requestCode
    val legacy = PendingIntent.getBroadcast(
      context, requestCode, Intent(context, AlarmReceiver::class.java),
      PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
    ) ?: return
    // 旧版没有 data，无法读取原始计划编号。续响不会随全量同步重建，存在同码计划时交给接收器核验。
    if (key.type == TYPE_MEDICATION_SNOOZE) {
      val active = MedTraceDatabase.getInstance(context).scheduleDao().observeActiveSchedules().first()
      if (active.any { it.id != key.id && AlarmKey(TYPE_MEDICATION_SNOOZE, it.id).requestCode == requestCode }) {
        DiagnosticLogger.info(LogTag.NOTIFY, "legacy requestCode=$requestCode result=KEPT_SHARED_SNOOZE")
        return
      }
    }
    manager.cancel(legacy)
    legacy.cancel()
  }

  fun postLowStockNotification(context: Context, medication: MedicationEntity) {
    val remaining = QuantityFormatter.formatWithUnit(medication.remainingCount, medication.unit)
    val threshold = QuantityFormatter.formatWithUnit(medication.lowStockThreshold, medication.unit)
    postNotification(
      context, "LOW_STOCK", 80_000L + (medication.id and 0x3FFFL),
      "低库存提醒：${medication.name}", "当前余量 $remaining（预警阈值 $threshold），请及时补货",
    )
  }

  @SuppressLint("MissingPermission")
  internal fun postNotification(
    context: Context,
    type: String,
    id: Long,
    title: String,
    body: String,
  ): TestReminderOutcome {
    val missing = getReminderHealth(context).missingNotificationItems(CHANNEL_ID)
    if (missing.isNotEmpty()) {
      val reason = "请先开启「${missing.joinToString("」、「")}」"
      DiagnosticLogger.warn(LogTag.NOTIFY, "notify type=$type id=$id result=BLOCKED $reason")
      return TestReminderOutcome(false, reason)
    }
    val open = PendingIntent.getActivity(
      context, 0, Intent(context, MainActivity::class.java)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
      PendingIntent.FLAG_IMMUTABLE,
    )
    val notification = NotificationCompat.Builder(context, CHANNEL_ID)
      .setSmallIcon(R.drawable.ic_notification_medtrace)
      .setContentTitle(title)
      .setContentText(body)
      .setStyle(NotificationCompat.BigTextStyle().bigText(body))
      .setPriority(NotificationCompat.PRIORITY_HIGH)
      .setCategory(NotificationCompat.CATEGORY_REMINDER)
      .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
      .setDefaults(NotificationCompat.DEFAULT_ALL)
      .setOngoing(true)
      .setAutoCancel(true)
      .setContentIntent(open)
      .build()
    return try {
      context.getSystemService(NotificationManager::class.java)!!.notify(type, id.toInt(), notification)
      DiagnosticLogger.info(LogTag.NOTIFY, "notify type=$type id=$id result=POSTED")
      TestReminderOutcome(true, "通知已发出，请查看通知栏")
    } catch (e: RuntimeException) {
      DiagnosticLogger.error(LogTag.NOTIFY, "notify type=$type id=$id result=FAILED", errorDetail = e.reminderErrorDetail())
      TestReminderOutcome(false, "通知发送失败，请检查系统通知设置")
    }
  }

  internal fun buildAlarmNotification(
    context: Context,
    channelId: String,
    notificationId: Int,
    fullScreenIntent: Intent,
  ): Notification {
    val fullScreenPending = PendingIntent.getActivity(
      context, notificationId, fullScreenIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
    val medName = fullScreenIntent.getStringExtra(EXTRA_MED_NAME).orEmpty()
    val doseText = fullScreenIntent.getStringExtra(EXTRA_DOSE_TEXT).orEmpty()
    val timeOfDay = fullScreenIntent.getStringExtra(EXTRA_TIME_OF_DAY).orEmpty()
    val isSnooze = fullScreenIntent.getBooleanExtra(EXTRA_IS_SNOOZE, false)
    val isTestAlarm = fullScreenIntent.getBooleanExtra(EXTRA_IS_TEST_ALARM, false)
    val title = when {
      isTestAlarm -> "测试超时响铃"
      isSnooze -> "推迟续响 · 请尽快服药：$medName"
      else -> "已到最晚服药时间：$medName"
    }
    val content = if (isTestAlarm) "点此关闭测试响铃" else "原定 $timeOfDay · $doseText（点此处理以关闭响铃）"
    return NotificationCompat.Builder(context, channelId)
      .setSmallIcon(R.drawable.ic_notification_medtrace)
      .setContentTitle(title)
      .setContentText(content)
      .setPriority(NotificationCompat.PRIORITY_MAX)
      .setCategory(NotificationCompat.CATEGORY_ALARM)
      .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
      .setOngoing(true)
      .apply {
        if (notificationId == ALARM_FALLBACK_NOTIFICATION_ID) {
          // 接力失败后更新原通知，避免重复弹出全屏页。
          setOnlyAlertOnce(true)
          if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM))
            setDefaults(NotificationCompat.DEFAULT_VIBRATE)
          }
        }
      }
      .setAutoCancel(false)
      .setContentIntent(fullScreenPending)
      .setFullScreenIntent(fullScreenPending, true)
      .build()
  }

  @SuppressLint("MissingPermission")
  internal fun postAlarmFallback(context: Context, sourceIntent: Intent) {
    val manager = context.getSystemService(NotificationManager::class.java)!!
    val fallbackEnabled = manager.channelEnabled(CHANNEL_ID_OVERDUE_FALLBACK)
    val channel = if (fallbackEnabled) CHANNEL_ID_OVERDUE_FALLBACK else CHANNEL_ID
    val id = sourceIntent.getLongExtra(EXTRA_ID, 0L)
    val isTest = sourceIntent.getBooleanExtra(EXTRA_IS_TEST_ALARM, false)
    val detail = "notify type=ALARM_FALLBACK id=$id isTest=$isTest fullScreenAllowed=${canUseFullScreenIntent(context)} channel=$channel"
    if (!hasNotificationPermission(context) || (!fallbackEnabled && !manager.channelEnabled(CHANNEL_ID))) {
      DiagnosticLogger.warn(LogTag.NOTIFY, "$detail result=BLOCKED")
      return
    }

    val fullScreenIntent = Intent(context, MedicationAlarmActivity::class.java)
      .putExtras(sourceIntent)
      .putExtra(EXTRA_START_SERVICE_ON_OPEN, true)
      .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
    val notification = buildAlarmNotification(context, channel, ALARM_FALLBACK_NOTIFICATION_ID, fullScreenIntent)
    try {
      manager.notify(ALARM_FALLBACK_NOTIFICATION_ID, notification)
      DiagnosticLogger.info(LogTag.NOTIFY, "$detail result=POSTED")
    } catch (e: RuntimeException) {
      DiagnosticLogger.warn(LogTag.NOTIFY, "$detail result=BLOCKED", errorDetail = e.reminderErrorDetail())
    }
  }

  fun cancelAlarmFallbackNotification(context: Context) {
    context.getSystemService(NotificationManager::class.java)!!.cancel(ALARM_FALLBACK_NOTIFICATION_ID)
  }

  fun sendTestNotificationNow(context: Context): TestReminderOutcome =
    postNotification(context, "TEST_NOTIFICATION", 0L, "测试通知", "看到这条通知，说明常规提醒可以显示。")

  fun scheduleTestOverdueAlarm(context: Context, delaySeconds: Int = 15): TestReminderOutcome {
    val health = getReminderHealth(context)
    val missing = health.missingNotificationItems(CHANNEL_ID_OVERDUE_ALARM)
    if (missing.isNotEmpty()) {
      val reason = "请先开启「${missing.joinToString("」、「")}」"
      DiagnosticLogger.warn(LogTag.NOTIFY, "type=$TYPE_TEST_OVERDUE_ALARM result=BLOCKED $reason")
      return TestReminderOutcome(false, reason)
    }
    val exact = scheduleSingleAlarm(
      context, context.getSystemService(AlarmManager::class.java)!!, AlarmKey(TYPE_TEST_OVERDUE_ALARM, 0L),
      System.currentTimeMillis() + delaySeconds * 1000L, health,
    ) {
      putExtra(EXTRA_IS_TEST_ALARM, true)
    }
    val timing = if (exact) "已安排 $delaySeconds 秒后测试响铃" else "已按大致时间安排 $delaySeconds 秒后测试，响铃可能延迟"
    val hint = if (health.canUseFullScreenIntent) "请锁屏等待" else "全屏响铃未开启，请点通知关闭响铃"
    return TestReminderOutcome(true, "$timing，$hint")
  }

  fun notifyMissedOnce(context: Context, todayIso: String, tasks: List<MedicationScheduleEntity>) {
    val prefs = context.getSharedPreferences("missed_reminders", Context.MODE_PRIVATE)
    val sent = prefs.getStringSet("sent", emptySet()).orEmpty().filterTo(mutableSetOf()) { it.startsWith("$todayIso:") }
    for (task in tasks) {
      val key = missedReminderKey(todayIso, task.id, sent) ?: continue
      val outcome = postNotification(
        context, "MISSED", task.id, "已超时未服",
        "原定 ${task.timeOfDay} 的服药计划还没打卡，请查看今日任务。",
      )
      if (outcome.success) {
        sent.add(key)
        prefs.edit().putStringSet("sent", sent).apply()
      }
    }
  }
}
