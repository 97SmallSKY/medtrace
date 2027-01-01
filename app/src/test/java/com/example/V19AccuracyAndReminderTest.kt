package com.example

import android.Manifest
import android.app.AlarmManager
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.os.Looper
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.*
import com.example.reminder.ReminderScheduler
import com.example.ui.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class V19AccuracyAndReminderTest {
  private val context = ApplicationProvider.getApplicationContext<Context>()
  private val today = DateUtils.todayIso()

  @After fun releaseAppDatabase() {
    if (context is MedTraceApp) {
      context.container.database.close()
      ReflectionHelpers.setStaticField(MedTraceDatabase::class.java, "instance", null)
    }
  }

  @Test fun completionCountsOnlySettledDoses() {
    val pending = MedicationLogEntity(0, null, null, "药", "药", "", "", 1.0, today, "08:00", 1L,
      MedStatus.DELAYED, null)
    val empty = ReportStatsHelper.compute(listOf(pending), ReportRange.LAST_30)
    assertFalse(empty.hasRecords)
    assertEquals("--", empty.formattedRate)
    assertEquals("时间范围：${empty.rangeLabel}｜暂无有效服药记录", ReportStatsHelper.formatSummaryLine(empty))
    val summary = ReportStatsHelper.compute(listOf(pending, pending.copy(actualTakenAt = 2L),
      pending.copy(status = MedStatus.TAKEN, actualTakenAt = 1L),
      pending.copy(status = MedStatus.SKIPPED), pending.copy(status = MedStatus.MISSED)), ReportRange.LAST_30)
    assertEquals(4, summary.totalPlanned)
    assertEquals("50.0%", summary.formattedRate)
  }

  @Test fun confirmOnlyPendingAtClickTime() = runBlocking {
    val db = Room.inMemoryDatabaseBuilder(context, MedTraceDatabase::class.java).build()
    try {
      val repo = MedTraceRepository(db)
      val id = repo.addMedicationWithPlan("药", "", 8.0, 10, 2.0, "片",
        plan = MedicationSchedulePlan(timesOfDay = listOf("01:00", "02:00", "03:00", "04:00"), fixedDoseAmount = 1.0))
      val original = repo.allLogs.first()
      listOf(MedStatus.SKIPPED, MedStatus.MISSED, MedStatus.DELETED).forEachIndexed { index, status ->
        db.logDao().updateLogDetail(original[index].id, status, null, "保留")
      }
      val before = repo.allLogs.first()
      val click = System.currentTimeMillis()
      repo.confirmAllForDate(before.map { it to false }, emptyList())
      val after = repo.allLogs.first()
      assertTrue(after.containsAll(before.filter { it.status != MedStatus.PENDING }))
      assertTrue(after.single { it.status == MedStatus.TAKEN }.actualTakenAt!! in click..System.currentTimeMillis())
      assertEquals(7.0, db.medicationDao().getMedicationById(id)!!.remainingCount, 0.0)
    } finally { db.close() }
  }

  @Test fun snoozedDosesStayPending() = runBlocking {
    val db = Room.inMemoryDatabaseBuilder(context, MedTraceDatabase::class.java).build()
    try {
      val repo = MedTraceRepository(db)
      val id = db.medicationDao().insert(MedicationEntity(name = "药", shortName = "药", specification = "", remainingCount = 2.0))
      val plan = db.scheduleDao().insert(MedicationScheduleEntity(medicationId = id, timeOfDay = "08:00"))
      val nextRing = System.currentTimeMillis() + 900_000L
      repo.markAlarmDoseSnoozed(plan, today, 1.0, nextRing)
      val log = repo.allLogs.first().single()
      ReminderScheduler.scheduleSnoozeAlarm(context, plan, "药", "", "1 片", 1.0, "", "08:00", today, triggerAt = nextRing)
      val snooze = shadowOf(context.getSystemService(AlarmManager::class.java)!!).scheduledAlarms.single()
      assertEquals(nextRing, snooze.triggerAtMs)
      assertEquals(MedStatus.PENDING, log.status)
      assertNull(log.actualTakenAt)
      assertTrue(log.note.contains(DateUtils.formatTime(nextRing)))
      for (dose in listOf(log, log.copy(status = MedStatus.DELAYED))) {
        assertFalse(TodayTimeGroup("08:00", listOf(TodayItem.MedItem(dose, 2.0, 1.0, "片"))).allDone)
      }
    } finally { db.close() }
  }

  @Test fun migrateVersionSevenPreservesMedicationAndSchedule() {
    val config = androidx.sqlite.db.SupportSQLiteOpenHelper.Configuration.builder(context)
      .callback(object : androidx.sqlite.db.SupportSQLiteOpenHelper.Callback(7) {
        override fun onCreate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
          db.execSQL("CREATE TABLE medications(id INTEGER PRIMARY KEY, name TEXT, reminderEnabled INTEGER)")
          db.execSQL("INSERT INTO medications VALUES(3, '旧药', 1)")
          db.execSQL("CREATE TABLE medication_schedules(id INTEGER PRIMARY KEY, medicationId INTEGER)")
          db.execSQL("INSERT INTO medication_schedules VALUES(5, 3)")
        }
        override fun onUpgrade(db: androidx.sqlite.db.SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
      }).build()
    androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory().create(config).use { helper ->
      val db = helper.writableDatabase
      MedTraceDatabase.MIGRATION_7_8.migrate(db)
      db.query("SELECT name, reminderEnabled, restockReminderEnabled, groupId, groupName FROM medications m JOIN medication_schedules s ON m.id = s.medicationId WHERE s.id = 5").use {
        assertTrue(it.moveToFirst())
        assertEquals(listOf("旧药", "1", "0", "", ""), (0..4).map(it::getString))
      }
    }
  }

  @Test fun oldArchiveDefaultsAndNewGroupsSurviveMerge() = runBlocking {
    val db = Room.inMemoryDatabaseBuilder(context, MedTraceDatabase::class.java).build()
    try {
      val archive = JSONObject("""
        {"medications":[{"id":7,"name":"药","shortName":"药","specification":"1mg","remainingCount":5,"updatedAt":1}],
         "schedules":[{"id":9,"medicationId":7,"timeOfDay":"08:00"}]}
      """)
      CloudArchiveSyncManager.mergeArchiveJsonNonDestructive(context, db, archive)
      val repo = MedTraceRepository(db)
      assertFalse(repo.activeMedications.first().single().restockReminderEnabled)
      val original = repo.activeSchedules.first().single()
      assertEquals("", original.groupId)
      assertEquals("", original.groupName)
      archive.getJSONArray("medications").getJSONObject(0).put("updatedAt", 2).put("restockReminderEnabled", true)
      archive.getJSONArray("schedules").getJSONObject(0).put("groupId", "morning").put("groupName", "早")
      CloudArchiveSyncManager.mergeArchiveJsonNonDestructive(context, db, archive)
      assertTrue(repo.activeMedications.first().single().restockReminderEnabled)
      assertEquals("早", repo.activeSchedules.first().single { it.groupId == "morning" }.groupName)
      assertEquals(true, CloudArchiveSyncManager.exportArchiveJson(db).getJSONArray("medications").getJSONObject(0).get("restockReminderEnabled"))
    } finally { db.close() }
  }

  @Test fun lowStockIsIndependentAndPostsAfterEachDeduction() = runBlocking {
    val app = context as Application
    shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
    val notifications = app.getSystemService(NotificationManager::class.java)!!
    shadowOf(notifications).setNotificationsEnabled(true)
    val db = Room.inMemoryDatabaseBuilder(context, MedTraceDatabase::class.java).build()
    try {
      val repo = MedTraceRepository(db) { ReminderScheduler.postLowStockNotification(app, it) }
      val id = repo.addMedicationWithPlan("药", "", 3.0, 10, 2.0, "片",
        plan = MedicationSchedulePlan(timesOfDay = listOf("08:00"), fixedDoseAmount = 1.0))
      repo.setRestockReminder(id, true)
      ReminderScheduler.scheduleAllActiveReminders(app, db)
      val alarms = shadowOf(app.getSystemService(AlarmManager::class.java)!!)
      repo.setRestockReminder(id, false)
      assertTrue(repo.activeMedications.first().single().reminderEnabled)
      assertEquals(2, alarms.scheduledAlarms.size)
      repo.setRestockReminder(id, true)
      val log = repo.allLogs.first().single()
      val scheduleId = requireNotNull(log.scheduleId)
      repo.markAlarmDoseTaken(scheduleId, today, 1.0)
      assertEquals("低库存提醒：药", notifications.activeNotifications.single().notification.extras.getString(Notification.EXTRA_TITLE))
      notifications.cancelAll()
      repo.confirmAllForDate(listOf(log.copy(scheduledDate = DateUtils.offsetDaysIso(-1)) to true))
      assertTrue(notifications.activeNotifications.single().notification.extras.getString(Notification.EXTRA_TEXT)!!.contains("当前余量 1 片"))
      notifications.cancelAll()
      repo.recordOneTimeMedicationLog("药", "", "片", MedFormType.TABLET, 0.5, "08:15", "", id, true)
      assertTrue(notifications.activeNotifications.single().notification.extras.getString(Notification.EXTRA_TEXT)!!.contains("当前余量 0.5 片"))
      notifications.cancelAll()
      repo.setRestockReminder(id, false)
      repo.markAlarmDoseTaken(scheduleId, DateUtils.offsetDaysIso(-2), 1.0)
      assertTrue(notifications.activeNotifications.isEmpty())
    } finally { db.close() }
  }

  @Test @Config(application = MedTraceApp::class)
  fun homeCheckInUsesClickTimeAndUndoRestoresExactStock() = runBlocking {
    val app = context as MedTraceApp
    val repo = app.container.repository
    val vm = MainViewModel(app)
    val time = DateUtils.formatTime(System.currentTimeMillis())
    val id = repo.addMedicationWithPlan("测试药", "", 0.5, 10, 2.0, "片",
      plan = MedicationSchedulePlan(timesOfDay = listOf(if (time == "08:00") "09:00" else "08:00"), fixedDoseAmount = 1.0))
    val logs = app.container.database.logDao()
    val pending = repo.allLogs.first().single { it.medicationId == id }
    logs.updateLogDetail(pending.id, MedStatus.DELAYED, null, "稍后再响")
    val old = repo.allLogs.first().single { it.medicationId == id }
    for (virtual in listOf(false, true)) {
      if (virtual) logs.deleteByMedicationId(id)
      val item = if (virtual) pending.copy(id = 0) else old
      vm.toggleMedicationItem(TodayItem.MedItem(item, 0.5, 2.0, "片", virtual))
      withTimeout(5000) {
        while (vm.checkInUndo.value == null) { shadowOf(Looper.getMainLooper()).idle(); delay(10) }
      }
      val taken = repo.allLogs.first().single { it.medicationId == id }
      assertEquals(time, DateUtils.formatTime(taken.actualTakenAt!!))
      assertEquals(0.0, repo.activeMedications.first().single { it.id == id }.remainingCount, 0.0)
      vm.undoCheckIn(vm.checkInUndo.value!!)
      withTimeout(5000) {
        while (repo.activeMedications.first().single { it.id == id }.remainingCount != 0.5) {
          shadowOf(Looper.getMainLooper()).idle()
          delay(10)
        }
      }
      assertEquals(if (virtual) emptyList() else listOf(old), repo.allLogs.first().filter { it.medicationId == id })
    }
  }
}
