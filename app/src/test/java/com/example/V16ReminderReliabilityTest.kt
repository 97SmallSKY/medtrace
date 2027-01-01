package com.example

import android.Manifest
import android.app.AlarmManager
import android.app.Application
import android.app.ForegroundServiceStartNotAllowedException
import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.Looper
import android.provider.Settings
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.config.AppConfig
import com.example.data.local.DateUtils
import com.example.data.local.MedStatus
import com.example.data.local.MedTraceDatabase
import com.example.data.local.MedTraceRepository
import com.example.data.local.MedicationEntity
import com.example.data.local.MedicationLogEntity
import com.example.data.local.MedicationScheduleEntity
import com.example.data.local.OverdueMode
import com.example.data.local.replacedScheduleIds
import com.example.data.logging.DiagnosticLogger
import com.example.reminder.AlarmReceiver
import com.example.reminder.MedicationAlarmActivity
import com.example.reminder.MedicationAlarmService
import com.example.reminder.ReminderHealthStatus
import com.example.reminder.ReminderScheduler
import com.example.reminder.ReminderSyncResult
import com.example.reminder.findMissedOverdueTasks
import com.example.reminder.missedReminderKey
import com.example.reminder.reminderErrorDetail
import com.example.ui.TodayItem
import com.example.ui.TodayUiState
import com.example.ui.screens.SavedPlanReminderDialog
import com.example.ui.screens.TodayScreen
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlarmManager
import org.robolectric.shadows.ShadowMediaPlayer
import org.robolectric.util.ReflectionHelpers

class V16ReminderReliabilityTest {
  private val today = "2027-01-01"
  private val medicine = MedicationEntity(
    id = 3, name = "示例药品", shortName = "示例", specification = "256 mg", remainingCount = 10.0,
  )
  private val plan = MedicationScheduleEntity(
    id = 7, medicationId = medicine.id, timeOfDay = "13:00", overdueGraceMinutes = 90,
  )
  private val log = MedicationLogEntity(
    scheduleId = plan.id, medicationId = medicine.id, medicationNameSnapshot = medicine.name,
    shortNameSnapshot = medicine.shortName, specSnapshot = medicine.specification, doseNoteSnapshot = "饭后",
    scheduledDate = today, scheduledTimeOfDay = plan.timeOfDay,
    scheduledAt = DateUtils.epochForIsoAndTime(today, plan.timeOfDay),
  )
  private val ready = ReminderHealthStatus(
    notificationPermissionGranted = true, notificationsEnabled = true, regularChannelEnabled = true,
    overdueChannelEnabled = true, canScheduleExactAlarms = true,
  )

  @Test fun syncReportsActualRegistrationEvenWhenPermissionCheckPassed() {
    assertEquals("已精确安排 3 项提醒", ReminderSyncResult(3, 3, 0, ready).message)
    val partial = ReminderSyncResult(3, 2, 1, ready).message
    assertTrue(partial.contains("1 项未能精确安排"))
    val denied = ReminderSyncResult(3, 0, 3, ready.copy(canScheduleExactAlarms = false)).message
    assertTrue(denied.contains("未开精确闹钟"))
    for (message in listOf(partial, denied)) {
      assertTrue(message.contains("延迟或漏响"))
      assertFalse(message.contains("已精确安排"))
    }
  }

  @Test fun coreHealthNeedsBothChannelsButNotOptionalFullScreenOrBatteryExemption() {
    assertTrue(ready.isCoreReminderReady)
    assertFalse(ready.copy(notificationPermissionGranted = false).isNotificationReady)
    assertFalse(ready.copy(notificationsEnabled = false).isNotificationReady)
    val disabled = ready.copy(regularChannelEnabled = false, overdueChannelEnabled = false, canScheduleExactAlarms = false)
    assertEquals(listOf("用药与复查提醒", "最晚服药防漏响铃闹钟", "精确闹钟"), disabled.missingCoreItems)
    assertFalse(disabled.isCoreReminderReady)
  }

  private fun missed(
    time: String,
    schedules: List<MedicationScheduleEntity> = listOf(plan),
    logs: List<MedicationLogEntity> = emptyList(),
    med: MedicationEntity = medicine,
  ) = findMissedOverdueTasks(DateUtils.epochForIsoAndTime(today, time), today, listOf(med), schedules, logs)

  @Test fun onlyUnrecordedAndPendingDosesQualifyOnceOverdue() {
    assertTrue(missed("14:29").isEmpty())
    assertEquals(listOf(plan), missed("14:30"))
    assertEquals(listOf(plan), missed("14:31", logs = listOf(log)))
    assertEquals(listOf(plan), missed("15:00", logs = listOf(log.copy(status = MedStatus.DELAYED))))
    assertTrue(missed("15:00", logs = listOf(log.copy(status = MedStatus.DELAYED, actualTakenAt = 1L))).isEmpty())
    for (status in listOf(MedStatus.TAKEN, MedStatus.SKIPPED, MedStatus.DELETED, MedStatus.MISSED)) {
      assertTrue(missed("15:00", logs = listOf(log.copy(status = status))).isEmpty())
    }
    val yesterday = log.copy(scheduledDate = "2026-12-31", status = MedStatus.TAKEN)
    assertEquals(listOf(plan), missed("15:00", logs = listOf(yesterday)))
  }

  @Test fun inactiveOrDisabledPlansAndMedicinesNeverGenerateCatchUpNotifications() {
    val inactive = listOf(plan.copy(enabled = false), plan.copy(isDeleted = true),
      plan.copy(overdueAlarmEnabled = false), plan.copy(startDate = "2027-01-02"))
    assertTrue(missed("15:00", inactive).isEmpty())
    for (med in listOf(medicine.copy(isActive = false), medicine.copy(isDeleted = true), medicine.copy(reminderEnabled = false))) {
      assertTrue(missed("15:00", med = med).isEmpty())
    }
  }

  @Test fun customDeadlineAppliesOnlyToSingleDoseAndNextDayIsExcluded() {
    val custom = plan.copy(overdueMode = OverdueMode.CUSTOM_TIME, overdueCustomTime = "16:00")
    val evening = plan.copy(id = 8, timeOfDay = "23:30")
    assertTrue(missed("15:30", listOf(custom)).isEmpty())
    assertEquals(listOf(custom), missed("16:01", listOf(custom)))
    assertEquals(listOf(custom), missed("15:30", listOf(custom, evening)))
    assertTrue(missed("23:59", listOf(evening)).isEmpty())
  }

  @Test fun catchUpDeduplicatesByDateAndSchedule() {
    val key = requireNotNull(missedReminderKey(today, 7, emptySet()))
    assertEquals("2027-01-01:7", key)
    val sent = setOf(key)
    assertNull(missedReminderKey(today, 7, sent))
    assertEquals("2027-01-01:8", missedReminderKey(today, 8, sent))
    assertEquals("2027-01-02:7", missedReminderKey("2027-01-02", 7, sent))
  }

  @Test fun editingCancelsThreeCodesForEachDistinctOldScheduleOnly() {
    val oldIds = replacedScheduleIds(listOf(plan, plan, plan.copy(id = 8, enabled = false)))
    assertEquals(setOf(7L, 8L), oldIds)
    val codes = oldIds.flatMap(ReminderScheduler::scheduleAlarmKeys).map { it.requestCode }
    assertEquals(listOf(10007, 50007, 70007, 10008, 50008, 70008), codes)
    assertFalse(codes.contains(ReminderScheduler.TEST_OVERDUE_REQUEST_CODE))
  }

  @Test fun diagnosticsKeepExceptionTypesWithoutMedicalPayloadOrNestedMessages() {
    val cause = IllegalStateException("饭后 12.75 片")
    val detail = SecurityException("${medicine.name} ${medicine.specification}", cause).reminderErrorDetail()
    assertTrue(detail.contains("SecurityException"))
    assertTrue(detail.contains("IllegalStateException"))
    for (sensitive in listOf(medicine.name, "256", "mg", "饭后", "12.75", "片")) {
      assertFalse(detail.contains(sensitive))
    }
  }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class V16ReminderAndroidTest {
  private val app = ApplicationProvider.getApplicationContext<Application>()
  private val notifications = shadowOf(app.getSystemService(NotificationManager::class.java)!!)
  private val alarms = shadowOf(app.getSystemService(AlarmManager::class.java)!!)
  private val plan = MedicationScheduleEntity(id = 7, medicationId = 3, timeOfDay = "13:00")

  @Test fun batteryRequestTargetsThisPackageAndFallsBackOnlyWhenUnavailable() {
    ReminderScheduler.openBatteryOptimizationSettings(app)
    val request = shadowOf(app).nextStartedActivity
    assertEquals(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, request.action)
    assertEquals("package:${app.packageName}", request.dataString)
    assertNull(shadowOf(app).nextStartedActivity)

    val attempts = mutableListOf<String?>()
    val unavailable = object : ContextWrapper(app) {
      override fun startActivity(intent: Intent) {
        attempts.add(intent.action)
        when (intent.action) {
          Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS -> throw ActivityNotFoundException()
          Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS -> throw SecurityException()
        }
      }
    }
    ReminderScheduler.openBatteryOptimizationSettings(unavailable)
    assertEquals(listOf(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
      Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS, Settings.ACTION_APPLICATION_DETAILS_SETTINGS), attempts)
  }

  @Test fun batteryRestrictionPromptsAfterSaveButLeavesNotificationsAvailable() {
    shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
    notifications.setNotificationsEnabled(true)
    ReminderScheduler.createNotificationChannel(app)
    ShadowAlarmManager.setCanScheduleExactAlarms(true)
    val health = ReminderScheduler.getReminderHealth(app)
    assertFalse(health.ignoringBatteryOptimizations)
    assertEquals(listOf("后台不受限制"), health.missingSavePromptItems)
    assertTrue(health.copy(ignoringBatteryOptimizations = true).missingSavePromptItems.isEmpty())
    assertTrue(health.missingNotificationItems().isEmpty())
    assertTrue(ReminderScheduler.sendTestNotificationNow(app).success)
    assertEquals(ReminderScheduler.CHANNEL_ID, notifications.allNotifications.single().channelId)
  }

  @Test fun disabledAndDeletedSchedulesSkipAllThreeMedicationBroadcasts() = runBlocking {
    shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
    notifications.setNotificationsEnabled(true)
    ReminderScheduler.createNotificationChannel(app)
    val db = MedTraceDatabase.getInstance(app)
    val receiver = AlarmReceiver()
    val action = "com.example.TEST_MEDICATION_BROADCAST"
    app.registerReceiver(receiver, IntentFilter(action), Context.RECEIVER_NOT_EXPORTED)
    val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
    try {
      DiagnosticLogger.init(app)
      db.medicationDao().insert(MedicationEntity(id = 3, name = "示例", shortName = "示例", specification = "", remainingCount = 5.0))
      val types = listOf(ReminderScheduler.TYPE_MEDICATION, ReminderScheduler.TYPE_MEDICATION_OVERDUE,
        ReminderScheduler.TYPE_MEDICATION_SNOOZE)
      for (inactive in listOf(plan.copy(enabled = false), plan.copy(id = 8, isDeleted = true))) {
        db.scheduleDao().insert(inactive)
        for (type in types) {
          app.sendBroadcast(Intent(action).setPackage(app.packageName)
            .putExtra(ReminderScheduler.EXTRA_TYPE, type).putExtra(ReminderScheduler.EXTRA_ID, inactive.id))
          shadowOf(Looper.getMainLooper()).idle()
          shadowOf(shadowOf(receiver).originalPendingResult).future.get(5, TimeUnit.SECONDS)
          assertTrue(DiagnosticLogger.getPendingEntries().any {
            it.message.startsWith("type=$type id=${inactive.id} validSchedule=false") && it.message.endsWith("result=SKIPPED")
          })
          assertTrue(notifications.allNotifications.isEmpty())
          assertNull(shadowOf(app).nextStartedService)
        }
      }
    } finally {
      Thread.setDefaultUncaughtExceptionHandler(previousHandler)
      app.unregisterReceiver(receiver)
      db.close()
      ReflectionHelpers.setStaticField(MedTraceDatabase::class.java, "instance", null)
    }
  }

  class BlockedAlarmApplication : Application() {
    override fun startForegroundService(service: Intent): ComponentName {
      throw SecurityException("示例药品 256 mg")
    }
  }

  @Test
  @Config(application = BlockedAlarmApplication::class)
  fun blockedRealAlarmFallsBackAndRearmsWhileCompletedSnoozeStaysSilent() = runBlocking {
    shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
    notifications.setNotificationsEnabled(true)
    ReminderScheduler.createNotificationChannel(app)
    val db = MedTraceDatabase.getInstance(app)
    val receiver = AlarmReceiver()
    val action = "com.example.TEST_REAL_ALARM"
    app.registerReceiver(receiver, IntentFilter(action), Context.RECEIVER_NOT_EXPORTED)
    val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
    try {
      DiagnosticLogger.init(app)
      db.medicationDao().insert(MedicationEntity(id = 3, name = "示例药品", shortName = "示例", specification = "256 mg", remainingCount = 5.0))
      db.scheduleDao().insert(plan)
      val today = DateUtils.todayIso()
      val scheduledAt = DateUtils.epochForIsoAndTime(today, plan.timeOfDay)
      fun deliver(type: String) {
        app.sendBroadcast(Intent(action).setPackage(app.packageName)
          .putExtra(ReminderScheduler.EXTRA_TYPE, type)
          .putExtra(ReminderScheduler.EXTRA_ID, plan.id)
          .putExtra(ReminderScheduler.EXTRA_MED_NAME, "示例药品")
          .putExtra(ReminderScheduler.EXTRA_SPEC, "256 mg")
          .putExtra(ReminderScheduler.EXTRA_DOSE_TEXT, "1.5 片")
          .putExtra(ReminderScheduler.EXTRA_DOSE_AMOUNT, 1.5)
          .putExtra(ReminderScheduler.EXTRA_MEAL_NOTE, "饭后")
          .putExtra(ReminderScheduler.EXTRA_TIME_OF_DAY, plan.timeOfDay)
          .putExtra(ReminderScheduler.EXTRA_SCHEDULED_DATE, today)
          .putExtra(ReminderScheduler.EXTRA_OVERDUE_TIME, "14:30")
          .putExtra(ReminderScheduler.EXTRA_EXPECTED_TRIGGER_AT, scheduledAt))
        shadowOf(Looper.getMainLooper()).idle()
        shadowOf(shadowOf(receiver).originalPendingResult).future.get(5, TimeUnit.SECONDS)
      }
      deliver(ReminderScheduler.TYPE_MEDICATION_OVERDUE)
      val fallback = notifications.allNotifications.single()
      assertEquals(ReminderScheduler.CHANNEL_ID_OVERDUE_FALLBACK, fallback.channelId)
      assertEquals("已到最晚服药时间：示例药品", fallback.extras.getString(Notification.EXTRA_TITLE))
      val open = shadowOf(fallback.fullScreenIntent).savedIntent
      assertEquals(ComponentName(app, MedicationAlarmActivity::class.java), open.component)
      assertTrue(open.getBooleanExtra(ReminderScheduler.EXTRA_START_SERVICE_ON_OPEN, false))
      assertEquals(plan.id, open.getLongExtra(ReminderScheduler.EXTRA_ID, 0L))
      assertEquals("示例药品", open.getStringExtra(ReminderScheduler.EXTRA_MED_NAME))
      assertEquals("256 mg", open.getStringExtra(ReminderScheduler.EXTRA_SPEC))
      assertEquals("1.5 片", open.getStringExtra(ReminderScheduler.EXTRA_DOSE_TEXT))
      assertEquals(1.5, open.getDoubleExtra(ReminderScheduler.EXTRA_DOSE_AMOUNT, 0.0), 0.0)
      assertEquals("饭后", open.getStringExtra(ReminderScheduler.EXTRA_MEAL_NOTE))
      assertEquals(plan.timeOfDay, open.getStringExtra(ReminderScheduler.EXTRA_TIME_OF_DAY))
      assertEquals(today, open.getStringExtra(ReminderScheduler.EXTRA_SCHEDULED_DATE))
      assertEquals("14:30", open.getStringExtra(ReminderScheduler.EXTRA_OVERDUE_TIME))
      assertFalse(open.getBooleanExtra(ReminderScheduler.EXTRA_IS_SNOOZE, true))
      assertFalse(open.getBooleanExtra(ReminderScheduler.EXTRA_IS_TEST_ALARM, true))
      assertEquals(2, alarms.scheduledAlarms.size)
      assertTrue(alarms.scheduledAlarms.all { it.triggerAtMs > System.currentTimeMillis() })
      val entries = DiagnosticLogger.getPendingEntries()
      assertTrue(entries.any { it.message.startsWith("startService type=MEDICATION_OVERDUE id=7 result=FAILED") &&
        it.error.orEmpty().contains("SecurityException") })
      assertTrue(entries.any { it.message.startsWith("notify type=ALARM_FALLBACK id=7 isTest=false fullScreenAllowed=") &&
        it.message.endsWith("channel=${ReminderScheduler.CHANNEL_ID_OVERDUE_FALLBACK} result=POSTED") })
      assertFalse(entries.any { "${it.message} ${it.error}".contains("示例药品") || "${it.message} ${it.error}".contains("256 mg") })

      app.getSystemService(NotificationManager::class.java)!!.cancelAll()
      MedTraceRepository(db).markAlarmDoseSnoozed(plan.id, today, 1.5)
      deliver(ReminderScheduler.TYPE_MEDICATION_SNOOZE)
      assertEquals(1, notifications.allNotifications.size)
      app.getSystemService(NotificationManager::class.java)!!.cancelAll()
      val snoozed = db.logDao().findByScheduleAndDate(plan.id, today)!!
      db.logDao().updateLogDetail(snoozed.id, MedStatus.DELAYED, null, "旧版推迟")
      deliver(ReminderScheduler.TYPE_MEDICATION_SNOOZE)
      assertEquals(1, notifications.allNotifications.size)
      app.getSystemService(NotificationManager::class.java)!!.cancelAll()
      db.logDao().insert(MedicationLogEntity(
        id = snoozed.id, scheduleId = plan.id, medicationId = 3, medicationNameSnapshot = "示例药品", shortNameSnapshot = "示例",
        specSnapshot = "256 mg", doseNoteSnapshot = "", scheduledDate = today, scheduledTimeOfDay = plan.timeOfDay,
        scheduledAt = scheduledAt, status = MedStatus.DELAYED, actualTakenAt = System.currentTimeMillis(),
      ))
      deliver(ReminderScheduler.TYPE_MEDICATION_SNOOZE)
      assertTrue(notifications.allNotifications.isEmpty())
    } finally {
      Thread.setDefaultUncaughtExceptionHandler(previousHandler)
      app.unregisterReceiver(receiver)
      db.close()
      ReflectionHelpers.setStaticField(MedTraceDatabase::class.java, "instance", null)
    }
  }

  @Test fun bothMedicationAlarmsCarryDeadlinesAndDowngradeTogether() = runBlocking {
    val db = Room.inMemoryDatabaseBuilder(app, MedTraceDatabase::class.java).build()
    try {
      db.medicationDao().insert(MedicationEntity(id = 3, name = "示例", shortName = "示例", specification = "", remainingCount = 5.0))
      db.scheduleDao().insert(plan)
      ShadowAlarmManager.setCanScheduleExactAlarms(true)
      val exact = ReminderScheduler.scheduleAllActiveRemindersDetailed(app, db)
      assertEquals(2, exact.exactCount)
      assertEquals(0, exact.inexactCount)
      assertEquals(2, alarms.scheduledAlarms.count { it.alarmClockInfo != null })
      for (alarm in alarms.scheduledAlarms) {
        val intent = shadowOf(alarm.operation).savedIntent
        assertEquals(alarm.triggerAtMs, intent.getLongExtra(ReminderScheduler.EXTRA_EXPECTED_TRIGGER_AT, 0))
      }
      ShadowAlarmManager.setCanScheduleExactAlarms(false)
      val degraded = ReminderScheduler.scheduleAllActiveRemindersDetailed(app, db)
      assertEquals(2, degraded.inexactCount)
      assertEquals(0, degraded.exactCount)
      assertTrue(alarms.scheduledAlarms.all { it.alarmClockInfo == null && it.isAllowWhileIdle })
      ReminderScheduler.scheduleSnoozeAlarm(app, plan.id, "示例", "", "", 1.0, "", plan.timeOfDay, DateUtils.todayIso())
      assertEquals(3, alarms.scheduledAlarms.size)
      ReminderScheduler.cancelScheduleAlarms(app, plan.id)
      assertTrue(alarms.scheduledAlarms.isEmpty())
    } finally {
      db.close()
    }
  }

  @Test fun cancellingPlanSevenPreservesAllThreeAlarmsForPlan16391() = runBlocking {
    val db = Room.inMemoryDatabaseBuilder(app, MedTraceDatabase::class.java).build()
    try {
      db.medicationDao().insert(MedicationEntity(id = 3, name = "示例", shortName = "示例", specification = "", remainingCount = 5.0))
      for (id in listOf(7L, 16391L)) {
        db.scheduleDao().insert(plan.copy(id = id))
        ReminderScheduler.scheduleSnoozeAlarm(app, id, "示例", "", "", 1.0, "", plan.timeOfDay, DateUtils.todayIso())
      }
      ReminderScheduler.scheduleAllActiveRemindersDetailed(app, db)
      val registered = alarms.scheduledAlarms.map { shadowOf(it.operation).savedIntent }
      assertEquals(6, registered.map { it.data }.distinct().size)
      for (intent in registered) {
        assertEquals(intent.getLongExtra(ReminderScheduler.EXTRA_ID, 0L).toString(), intent.data?.lastPathSegment)
        assertEquals(intent.getStringExtra(ReminderScheduler.EXTRA_TYPE), intent.data?.pathSegments?.first())
      }
      ReminderScheduler.cancelScheduleAlarms(app, 7)
      val remaining = alarms.scheduledAlarms.map { shadowOf(it.operation).savedIntent }
      assertEquals(3, remaining.size)
      assertTrue(remaining.all { it.getLongExtra(ReminderScheduler.EXTRA_ID, 0L) == 16391L })
      assertEquals(setOf(ReminderScheduler.TYPE_MEDICATION, ReminderScheduler.TYPE_MEDICATION_OVERDUE,
        ReminderScheduler.TYPE_MEDICATION_SNOOZE), remaining.map { it.getStringExtra(ReminderScheduler.EXTRA_TYPE) }.toSet())
      ReminderScheduler.cancelOverdueAndSnoozeAlarm(app, 16391)
      assertEquals(ReminderScheduler.TYPE_MEDICATION,
        shadowOf(alarms.scheduledAlarms.single().operation).savedIntent.getStringExtra(ReminderScheduler.EXTRA_TYPE))
    } finally {
      db.close()
    }
  }

  @Test fun upgradeReplacesLegacyAlarmsAndProtectsSharedLegacySnooze() = runBlocking {
    val db = MedTraceDatabase.getInstance(app)
    try {
      db.medicationDao().insert(MedicationEntity(id = 3, name = "示例", shortName = "示例", specification = "", remainingCount = 5.0))
      db.scheduleDao().insert(plan.copy(id = 16391))
      for (code in listOf(10007, 50007, 70007)) {
        val legacy = PendingIntent.getBroadcast(app, code,
          Intent(app, AlarmReceiver::class.java).putExtra(ReminderScheduler.EXTRA_ID, 16391L),
          PendingIntent.FLAG_IMMUTABLE)
        app.getSystemService(AlarmManager::class.java)!!.set(AlarmManager.RTC_WAKEUP, System.currentTimeMillis() + 900000, legacy)
      }
      ReminderScheduler.scheduleAllActiveRemindersDetailed(app, db)
      ReminderScheduler.cancelScheduleAlarms(app, 7)
      val remaining = alarms.scheduledAlarms.map { shadowOf(it.operation) }
      assertEquals(3, remaining.size)
      assertEquals(70007, remaining.single { it.savedIntent.data == null }.requestCode)
      ReminderScheduler.cancelScheduleAlarms(app, 16391)
      assertTrue(alarms.scheduledAlarms.isEmpty())
    } finally {
      db.close()
      ReflectionHelpers.setStaticField(MedTraceDatabase::class.java, "instance", null)
    }
  }

  @Test fun realAlarmKeepsPlayingWhenTestArrivesOrAnEarlierTestIsClosed() {
    ReminderScheduler.createNotificationChannel(app)
    val players = mutableListOf<MediaPlayer>()
    ShadowMediaPlayer.setMediaInfoProvider { ShadowMediaPlayer.MediaInfo() }
    ShadowMediaPlayer.setCreateListener { player, _ -> players.add(player) }
    val controller = Robolectric.buildService(MedicationAlarmService::class.java).create()
    val service = controller.get()
    val test = Intent(MedicationAlarmService.ACTION_START_ALARM).putExtra(ReminderScheduler.EXTRA_IS_TEST_ALARM, true)
    val real = Intent(MedicationAlarmService.ACTION_START_ALARM).putExtra(ReminderScheduler.EXTRA_ID, 7L)
    try {
      service.onStartCommand(test, 0, 1)
      assertTrue(players.single().isPlaying)
      MedicationAlarmService.stopAlarm(app, 0L, isTestAlarm = true)
      val delayedTestClose = shadowOf(app).nextStartedService
      service.onStartCommand(real, 0, 2)
      val realPlayer = players.last()
      val notification = shadowOf(service).lastForegroundNotification
      assertEquals(7L, shadowOf(notification.fullScreenIntent).savedIntent.getLongExtra(ReminderScheduler.EXTRA_ID, 0L))
      service.onStartCommand(test, 0, 3)
      service.onStartCommand(delayedTestClose, 0, 4)
      assertEquals(2, players.size)
      assertTrue(realPlayer.isPlaying)
      assertSame(notification, shadowOf(service).lastForegroundNotification)
      assertFalse(shadowOf(service).isStoppedBySelf)
      MedicationAlarmService.stopAlarm(app, 7L)
      service.onStartCommand(shadowOf(app).nextStartedService, 0, 5)
      assertTrue(shadowOf(service).isStoppedBySelf)
    } finally {
      controller.destroy()
    }
  }

  @Test fun failedForegroundPromotionKeepsFullScreenNotificationAfterServiceStops() {
    ReminderScheduler.createNotificationChannel(app)
    shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
    notifications.setNotificationsEnabled(true)
    val service = Robolectric.buildService(MedicationAlarmService::class.java).create()
    try {
      shadowOf(service.get()).setThrowInStartForeground(ForegroundServiceStartNotAllowedException("blocked"))
      service.get().onStartCommand(Intent(MedicationAlarmService.ACTION_START_ALARM)
        .putExtra(ReminderScheduler.EXTRA_ID, plan.id)
        .putExtra(ReminderScheduler.EXTRA_SCHEDULED_DATE, "2027-01-01"), 0, 1)
      assertTrue(shadowOf(service.get()).isStoppedBySelf)
    } finally {
      service.destroy()
    }
    val fallback = notifications.getNotification(ReminderScheduler.ALARM_FALLBACK_NOTIFICATION_ID)
    val open = shadowOf(fallback.fullScreenIntent).savedIntent
    assertTrue(open.getBooleanExtra(ReminderScheduler.EXTRA_START_SERVICE_ON_OPEN, false))
    assertEquals(plan.id, open.getLongExtra(ReminderScheduler.EXTRA_ID, 0L))
    assertEquals("2027-01-01", open.getStringExtra(ReminderScheduler.EXTRA_SCHEDULED_DATE))
  }

  @Test fun fallbackRelaysOncePerIntentAndStaysUntilServiceTakesOver() {
    ReminderScheduler.createNotificationChannel(app)
    shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
    notifications.setNotificationsEnabled(true)
    val source = Intent().putExtra(ReminderScheduler.EXTRA_ID, plan.id)
      .putExtra(ReminderScheduler.EXTRA_IS_SNOOZE, true)
      .putExtra(ReminderScheduler.EXTRA_MED_NAME, "示例药品")
      .putExtra(ReminderScheduler.EXTRA_DOSE_AMOUNT, 1.5)
      .putExtra(ReminderScheduler.EXTRA_SCHEDULED_DATE, "2027-01-01")
    ReminderScheduler.postAlarmFallback(app, source)
    val fallback = notifications.allNotifications.single()
    assertEquals("推迟续响 · 请尽快服药：示例药品", fallback.extras.getString(Notification.EXTRA_TITLE))
    val open = Intent(shadowOf(fallback.fullScreenIntent).savedIntent)
    shadowOf(app.getSystemService(KeyguardManager::class.java)!!).setKeyguardLocked(true)
    val activity = Robolectric.buildActivity(MedicationAlarmActivity::class.java, open).create()
    assertFalse(activity.get().intent.hasExtra(ReminderScheduler.EXTRA_START_SERVICE_ON_OPEN))
    assertNull(shadowOf(app).nextStartedService)
    activity.start().resume().visible()
    ShadowMediaPlayer.setMediaInfoProvider { ShadowMediaPlayer.MediaInfo() }
    val service = Robolectric.buildService(MedicationAlarmService::class.java).create()
    try {
      val request = shadowOf(app).nextStartedService
      assertEquals(ComponentName(app, MedicationAlarmService::class.java), request.component)
      assertEquals(MedicationAlarmService.ACTION_START_ALARM, request.action)
      assertEquals(plan.id, request.getLongExtra(ReminderScheduler.EXTRA_ID, 0L))
      assertEquals(1.5, request.getDoubleExtra(ReminderScheduler.EXTRA_DOSE_AMOUNT, 0.0), 0.0)
      assertEquals("2027-01-01", request.getStringExtra(ReminderScheduler.EXTRA_SCHEDULED_DATE))
      assertTrue(request.getBooleanExtra(ReminderScheduler.EXTRA_IS_SNOOZE, false))
      assertFalse(request.hasExtra(ReminderScheduler.EXTRA_START_SERVICE_ON_OPEN))
      activity.pause().resume()
      activity.newIntent(activity.get().intent)
      assertNull(shadowOf(app).nextStartedService)
      assertEquals(fallback, notifications.getNotification(ReminderScheduler.ALARM_FALLBACK_NOTIFICATION_ID))
      service.get().onStartCommand(request, 0, 1)
      assertNull(notifications.getNotification(ReminderScheduler.ALARM_FALLBACK_NOTIFICATION_ID))
      val foreground = shadowOf(service.get()).lastForegroundNotification
      assertEquals(ReminderScheduler.CHANNEL_ID_OVERDUE_ALARM, foreground.channelId)
      activity.newIntent(shadowOf(foreground.fullScreenIntent).savedIntent)
      assertNull(shadowOf(app).nextStartedService)

      val next = Intent(open).putExtra(ReminderScheduler.EXTRA_START_SERVICE_ON_OPEN, true)
        .putExtra(ReminderScheduler.EXTRA_ID, 8L)
      activity.newIntent(next)
      assertEquals(8L, shadowOf(app).nextStartedService.getLongExtra(ReminderScheduler.EXTRA_ID, 0L))
      activity.newIntent(next)
      assertNull(shadowOf(app).nextStartedService)
    } finally {
      service.destroy()
      activity.pause().stop().destroy()
    }
  }

  @Test fun failedAudioPostsRegularNotificationAndClosingTheTestStopsTheService() {
    ReminderScheduler.createNotificationChannel(app)
    shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
    notifications.setNotificationsEnabled(true)
    val attempts = mutableListOf<MediaPlayer>()
    ShadowMediaPlayer.setCreateListener { player, _ -> attempts.add(player) }
    ShadowMediaPlayer.setMediaInfoProvider { null }
    val controller = Robolectric.buildService(MedicationAlarmService::class.java).create()
    val service = controller.get()
    try {
      service.onStartCommand(Intent(MedicationAlarmService.ACTION_START_ALARM)
        .putExtra(ReminderScheduler.EXTRA_IS_TEST_ALARM, true), 0, 1)
      assertEquals(3, attempts.size)
      val fallback = notifications.allNotifications.single { it.channelId == ReminderScheduler.CHANNEL_ID }
      assertTrue(fallback.flags and Notification.FLAG_ONGOING_EVENT != 0)
      assertNull(fallback.fullScreenIntent)
      MedicationAlarmService.stopAlarm(app, 0L, isTestAlarm = true)
      service.onStartCommand(shadowOf(app).nextStartedService, 0, 2)
      assertTrue(shadowOf(service).isStoppedBySelf)
      assertTrue(shadowOf(service).isForegroundStopped)
    } finally {
      controller.destroy()
    }
  }

  @Test fun blockedNotificationsDoNotConsumeDailyRetry() {
    ReminderScheduler.createNotificationChannel(app)
    shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
    notifications.setNotificationsEnabled(false)
    val today = "2027-01-01"
    ReminderScheduler.notifyMissedOnce(app, today, listOf(plan))
    assertTrue(notifications.allNotifications.isEmpty())
    notifications.setNotificationsEnabled(true)
    ReminderScheduler.notifyMissedOnce(app, today, listOf(plan))
    val posted = notifications.allNotifications.single()
    assertEquals(ReminderScheduler.CHANNEL_ID, posted.channelId)
    assertEquals(Notification.VISIBILITY_PUBLIC, posted.visibility)
    assertTrue(posted.flags and Notification.FLAG_ONGOING_EVENT != 0)
    assertNull(posted.fullScreenIntent)
    app.getSystemService(NotificationManager::class.java)!!.cancelAll()
    ReminderScheduler.notifyMissedOnce(app, today, listOf(plan))
    assertTrue(notifications.allNotifications.isEmpty())
    ReminderScheduler.notifyMissedOnce(app, "2027-01-02", listOf(plan))
    assertEquals(1, notifications.allNotifications.size)
  }

  @Test fun selfTestsCheckTheirOwnChannelAndReportTheMissingSetting() {
    ReminderScheduler.createNotificationChannel(app)
    shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
    notifications.setNotificationsEnabled(true)
    val manager = app.getSystemService(NotificationManager::class.java)!!
    manager.deleteNotificationChannel(ReminderScheduler.CHANNEL_ID_OVERDUE_ALARM)
    assertTrue(ReminderScheduler.sendTestNotificationNow(app).success)
    val blockedAlarm = ReminderScheduler.scheduleTestOverdueAlarm(app)
    assertFalse(blockedAlarm.success)
    assertTrue(blockedAlarm.message.contains("最晚服药防漏响铃闹钟"))
    assertTrue(alarms.scheduledAlarms.isEmpty())
    manager.deleteNotificationChannel(ReminderScheduler.CHANNEL_ID)
    val blockedNotification = ReminderScheduler.sendTestNotificationNow(app)
    assertFalse(blockedNotification.success)
    assertTrue(blockedNotification.message.contains("用药与复查提醒"))
  }

  @Test fun separateTestAlarmUsesAudibleFullScreenFallbackWhenServiceIsBlocked() {
    ReminderScheduler.createNotificationChannel(app)
    shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
    notifications.setNotificationsEnabled(true)
    ShadowAlarmManager.setCanScheduleExactAlarms(true)
    assertTrue(ReminderScheduler.scheduleTestOverdueAlarm(app).success)
    val alarm = alarms.scheduledAlarms.single()
    val pending = shadowOf(alarm.operation)
    assertEquals(90_001, pending.requestCode)
    assertTrue(alarm.alarmClockInfo != null)
    val blocked = object : ContextWrapper(app) {
      override fun getApplicationContext(): Context = this
      override fun startForegroundService(service: Intent): ComponentName {
        assertTrue(service.getBooleanExtra(ReminderScheduler.EXTRA_IS_TEST_ALARM, false))
        throw ForegroundServiceStartNotAllowedException("service blocked")
      }
    }
    AlarmReceiver().onReceive(blocked, pending.savedIntent)
    val manager = app.getSystemService(NotificationManager::class.java)!!
    val fallback = notifications.allNotifications.single()
    assertEquals(ReminderScheduler.CHANNEL_ID_OVERDUE_FALLBACK, fallback.channelId)
    val channel = manager.getNotificationChannel(fallback.channelId)
    assertEquals(NotificationManager.IMPORTANCE_HIGH, channel.importance)
    assertEquals(Notification.VISIBILITY_PUBLIC, channel.lockscreenVisibility)
    assertTrue(channel.shouldVibrate())
    assertTrue(channel.canBypassDnd())
    assertEquals(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM), channel.sound)
    assertEquals(AudioAttributes.USAGE_ALARM, channel.audioAttributes.usage)
    assertEquals(AudioAttributes.CONTENT_TYPE_SONIFICATION, channel.audioAttributes.contentType)
    assertEquals(Notification.CATEGORY_ALARM, fallback.category)
    assertEquals(Notification.VISIBILITY_PUBLIC, fallback.visibility)
    assertTrue(fallback.flags and Notification.FLAG_ONGOING_EVENT != 0)
    assertEquals(0, fallback.flags and Notification.FLAG_AUTO_CANCEL)
    assertEquals("测试超时响铃", fallback.extras.getString(Notification.EXTRA_TITLE))
    assertEquals(fallback.contentIntent, fallback.fullScreenIntent)
    val open = shadowOf(fallback.fullScreenIntent).savedIntent
    assertEquals(ComponentName(app, MedicationAlarmActivity::class.java), open.component)
    val flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
    assertEquals(flags, open.flags and flags)
    assertTrue(open.getBooleanExtra(ReminderScheduler.EXTRA_START_SERVICE_ON_OPEN, false))
    assertTrue(open.getBooleanExtra(ReminderScheduler.EXTRA_IS_TEST_ALARM, false))
    assertEquals(alarm.triggerAtMs, open.getLongExtra(ReminderScheduler.EXTRA_EXPECTED_TRIGGER_AT, 0L))
    manager.deleteNotificationChannel(ReminderScheduler.CHANNEL_ID_OVERDUE_FALLBACK)
    AlarmReceiver().onReceive(blocked, pending.savedIntent)
    assertEquals(ReminderScheduler.CHANNEL_ID, notifications.allNotifications.single().channelId)
    manager.cancelAll()
    manager.deleteNotificationChannel(ReminderScheduler.CHANNEL_ID)
    AlarmReceiver().onReceive(blocked, pending.savedIntent)
    assertTrue(notifications.allNotifications.isEmpty())
  }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class V16ReminderUiTest {
  @get:Rule val compose = createComposeRule()

  @Test fun savedPlanDialogOffersBothSettingsAndCanBeDismissed() {
    val visible = mutableStateOf(true)
    compose.setContent {
      if (visible.value) SavedPlanReminderDialog(ReminderHealthStatus()) { visible.value = false }
    }
    compose.onNodeWithText("计划已保存，提醒还需要设置").assertExists()
    compose.onNodeWithText("打开通知设置").assertExists()
    compose.onNodeWithText("开启精确闹钟").assertExists()
    compose.onNodeWithText("开启后台不受限制").assertExists()
    compose.onNodeWithText("稍后处理").performClick()
    compose.onNodeWithText("计划已保存，提醒还需要设置").assertDoesNotExist()
  }

  @Test fun batteryOnlyPromptExplainsLockScreenAndOpensTheSystemRequest() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    val health = ReminderHealthStatus(
      notificationPermissionGranted = true, notificationsEnabled = true, regularChannelEnabled = true,
      overdueChannelEnabled = true, canScheduleExactAlarms = true, ignoringBatteryOptimizations = false,
    )
    compose.setContent { SavedPlanReminderDialog(health) {} }
    compose.onNodeWithText("打开通知设置").assertDoesNotExist()
    compose.onNodeWithText("开启精确闹钟").assertDoesNotExist()
    compose.onNodeWithText("锁屏后提醒可能延迟", substring = true).assertExists()
    compose.onNodeWithText("开启后台不受限制").performClick()
    assertEquals(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, shadowOf(app).nextStartedActivity.action)
  }

  @Test fun closingTestBeforeServiceTakesOverClearsFallbackImmediately() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    val notifications = shadowOf(app.getSystemService(NotificationManager::class.java)!!)
    shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
    notifications.setNotificationsEnabled(true)
    ReminderScheduler.createNotificationChannel(app)
    ReminderScheduler.postAlarmFallback(app, Intent().putExtra(ReminderScheduler.EXTRA_IS_TEST_ALARM, true))
    val open = shadowOf(notifications.allNotifications.single().fullScreenIntent).savedIntent
    shadowOf(app.getSystemService(KeyguardManager::class.java)!!).setKeyguardLocked(true)
    val activity = Robolectric.buildActivity(MedicationAlarmActivity::class.java, Intent(open)).setup()
    try {
      assertTrue(shadowOf(app).nextStartedService.getBooleanExtra(ReminderScheduler.EXTRA_IS_TEST_ALARM, false))
      compose.onNodeWithText("关闭测试响铃").performClick()
      assertNull(notifications.getNotification(ReminderScheduler.ALARM_FALLBACK_NOTIFICATION_ID))
      assertEquals(MedicationAlarmService.ACTION_STOP_ALARM, shadowOf(app).nextStartedService.action)
    } finally {
      activity.pause().stop().destroy()
    }
  }

  @Test fun bannerOnlyAppearsForTodayAndOpensTheDose() {
    val date = "2027-01-01"
    val log = MedicationLogEntity(
      scheduleId = 7, medicationId = 3, medicationNameSnapshot = "示例药品", shortNameSnapshot = "示例",
      specSnapshot = "", doseNoteSnapshot = "", scheduledDate = date, scheduledTimeOfDay = "13:00",
      scheduledAt = DateUtils.epochForIsoAndTime(date, "13:00"),
    )
    val dose = TodayItem.MedItem(log, 12.0, 3.0, "片")
    val state = mutableStateOf(TodayUiState(todayIso = date, selectedDateIso = date, missedOverdueItems = listOf(dose)))
    compose.setContent {
      TodayScreen(
        uiState = state.value, config = AppConfig(), onEditMedication = {}, onDeleteSingleDayMedicationDose = { _, _ -> },
        onUpdateCheckup = {}, onDeleteCheckup = {}, onSelectDate = {}, onGoToToday = {}, onOpenInventory = {},
        onOpenQuickRecord = {}, onToggleMed = { _, _ -> }, onSaveMedStatus = { _, _, _, _, _ -> },
        onToggleCheckup = {},
      )
    }
    compose.onNodeWithText("超时未确认").assertExists()
    compose.onNodeWithText("原定 13:00 · 示例药品", substring = true).assertExists()
    compose.runOnIdle { state.value = state.value.copy(selectedDateIso = "2026-12-31") }
    compose.onNodeWithText("超时未确认").assertDoesNotExist()
    compose.runOnIdle { state.value = state.value.copy(selectedDateIso = date, missedOverdueItems = emptyList()) }
    compose.onNodeWithText("超时未确认").assertDoesNotExist()
    compose.runOnIdle { state.value = state.value.copy(missedOverdueItems = listOf(dose)) }
    compose.onNodeWithText("原定 13:00 · 示例药品", substring = true).performClick()
    compose.onNodeWithText("编辑记录").assertExists()
  }
}
