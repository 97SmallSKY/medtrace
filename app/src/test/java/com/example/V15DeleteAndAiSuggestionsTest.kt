package com.example

import android.app.AlarmManager
import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.*
import com.example.reminder.ReminderScheduler
import com.example.ui.ReportRange
import com.example.ui.ReportStatsHelper
import com.example.ui.TodayUiState
import com.example.ui.unrecordedDosesForDate
import com.example.util.AiSuggestedQuestionsHelper
import com.example.util.AssembledContext
import com.example.util.TimelineContextBuilder
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class V15DeleteAndAiSuggestionsTest {
  private val context = ApplicationProvider.getApplicationContext<Context>()
  private val db = Room.inMemoryDatabaseBuilder(context, MedTraceDatabase::class.java).build()
  private val repo = MedTraceRepository(db)
  private val today = DateUtils.todayIso()
  private val med = MedicationEntity(name = "测试药片", shortName = "测试药", specification = "5 mg", remainingCount = 10.0)

  @After fun closeDatabase() = db.close()

  private suspend fun deleteDose(log: MedicationLogEntity, restore: Boolean) {
    repo.deleteSingleDayMedicationDose(
      log.id, log.scheduleId, log.medicationId, log.medicationNameSnapshot, log.shortNameSnapshot,
      log.specSnapshot, log.doseNoteSnapshot, log.doseAmount, log.scheduledDate, log.scheduledTimeOfDay, restore,
    )
  }

  @Test fun deletingVirtualDoseCoversOnlyOneDayAndHidesItFromReportsAndAlarms() = runBlocking {
    val id = db.medicationDao().insert(med)
    val tomorrow = DateUtils.offsetDaysIso(1)
    val scheduleId = db.scheduleDao().insert(MedicationScheduleEntity(
      medicationId = id, timeOfDay = "08:00", startDate = tomorrow,
      courseType = CourseType.SHORT_TERM, endDate = tomorrow,
    ))
    val virtual = MedicationLogEntity(
      scheduleId = scheduleId, medicationId = id, medicationNameSnapshot = med.name,
      shortNameSnapshot = med.shortName, specSnapshot = med.specification, doseNoteSnapshot = "口服",
      scheduledDate = tomorrow, scheduledTimeOfDay = "08:00", scheduledAt = DateUtils.epochForIsoAndTime(tomorrow, "08:00"),
    )
    val alarms = shadowOf(context.getSystemService(AlarmManager::class.java)!!)
    val before = alarms.scheduledAlarms.size
    assertEquals(2, ReminderScheduler.scheduleAllActiveReminders(context, db))
    assertEquals(before + 2, alarms.scheduledAlarms.size)
    deleteDose(virtual, false)
    deleteDose(virtual, false)
    val deleted = repo.allLogs.first().single()
    assertEquals(virtual.copy(id = deleted.id, status = MedStatus.DELETED), deleted)
    assertEquals(deleted, db.logDao().findByScheduleAndDate(scheduleId, tomorrow))
    assertNull(db.logDao().findByScheduleAndDate(scheduleId, today))
    assertEquals(0, ReminderScheduler.scheduleAllActiveReminders(context, db))
    assertEquals(before, alarms.scheduledAlarms.size)
    val logs = listOf(deleted.copy(scheduledDate = today))
    assertTrue(ReportStatsHelper.compute(logs, ReportRange.LAST_7).medRows.isEmpty())
    val archive = TimelineContextBuilder.buildForRange(TodayUiState(allLogs = logs), 7, "近 7 天")
    assertEquals(0, archive.eventCount)
    assertFalse(archive.markdown.contains(med.name))
  }

  @Test fun deletingOneWeeklyDoseLeavesTheFollowingWeekVisibleAndScheduled() = runBlocking {
    val id = db.medicationDao().insert(med)
    val plan = MedicationSchedulePlan(
      startDate = today, scheduleMode = ScheduleMode.CYCLE_VARIABLE, cycleUnit = CycleUnit.WEEK,
      distributionMode = DistributionMode.MANUAL, manualSpecialOffsets = setOf(4), specialDaysCount = 1,
    )
    val scheduleId = db.scheduleDao().insert(plan.toEntities(id).single())
    val schedules = repo.activeSchedules.first()
    val first = DateUtils.offsetDaysIso(4)
    val next = DateUtils.offsetDaysIso(11)
    repo.deleteSingleDayMedicationDose(null, scheduleId, id, med.name, med.shortName, med.specification,
      "口服", 1.0, first, "08:00", false)
    val records = repo.observeLogsByDate(first).first()
    assertFalse(unrecordedDosesForDate(first, records, schedules).any())
    assertEquals(scheduleId, unrecordedDosesForDate(next, emptyList(), schedules).single().first.id)
    val deleted = setOf(scheduleId to first)
    val now = DateUtils.epochForIsoAndTime(today, "07:00")
    assertEquals(DateUtils.epochForIsoAndTime(next, "08:00"),
      ScheduleDoseResolver.findNextTriggerMillis(schedules.single(), now, deleted)?.first)
    assertEquals(next, ScheduleDoseResolver.findNextOverdueTriggerMillis(schedules.single(), now, 1, deleted)?.scheduledDateIso)
  }

  @Test fun deletingConsumedDosesRestoresOnlySelectedStockAndPhysicallyRemovesTemporaryLogs() = runBlocking {
    val id = repo.addMedicationWithPlan(med.name, med.specification, 10.0, 20, 2.0, "片",
      plan = MedicationSchedulePlan(timesOfDay = listOf("08:00", "12:00", "18:00"), fixedDoseAmount = 1.5))
    val doses = db.logDao().observeLogsByDate(today).first()
    suspend fun stock() = requireNotNull(db.medicationDao().getMedicationById(id)).remainingCount
    repo.confirmAllForDate(doses.take(2).map { it to false }, emptyList())
    assertEquals(7.0, stock(), 0.0)
    deleteDose(doses[0].copy(doseAmount = 9.0), true)
    deleteDose(doses[0], true)
    deleteDose(doses[1], false)
    db.logDao().updateLogDetail(doses[2].id, MedStatus.DELAYED, null, "稍后提醒")
    deleteDose(doses[2], true)
    assertEquals(8.5, stock(), 0.0)
    assertEquals(3, repo.allLogs.first().size)
    assertTrue(repo.allLogs.first().all { it.status == MedStatus.DELETED && it.actualTakenAt == null && it.note.isEmpty() })
    val delayed = doses.first().copy(id = 0L, scheduledDate = DateUtils.offsetDaysIso(-1),
      status = MedStatus.DELAYED, actualTakenAt = 123L)
    val delayedId = db.logDao().insert(delayed)
    repo.adjustMedicationStock(id, -1.5)
    deleteDose(delayed.copy(id = delayedId), true)
    assertEquals(8.5, stock(), 0.0)
    for (restore in listOf(true, false)) {
      repo.recordOneTimeMedicationLog(med.name, med.specification, "片", MedFormType.TABLET, 0.5, "14:00", "", id, true)
      val extra = repo.allLogs.first().single { it.scheduleId == null }
      deleteDose(extra, restore)
      assertNull(db.logDao().getLogById(extra.id))
      assertEquals(if (restore) 8.5 else 8.0, stock(), 0.0)
    }
  }

  @Test fun stopAndReactivateOnlyCurrentPlanPreservingTakenAndDeletedDoses() = runBlocking {
    val id = repo.addMedicationWithPlan(med.name, med.specification, 10.0, 20, 2.0, "片", plan = MedicationSchedulePlan())
    val old = repo.activeSchedules.first().single()
    repo.updateMedicationWithPlan(med.copy(id = id), MedicationSchedulePlan(timesOfDay = listOf("09:00", "12:00", "19:00")))
    val current = repo.activeSchedules.first()
    val doses = repo.observeLogsByDate(today).first()
    val history = doses.first().copy(id = 0, scheduledDate = DateUtils.offsetDaysIso(-1), status = MedStatus.TAKEN)
    val historyId = db.logDao().insert(history)
    db.logDao().updateLogDetail(doses[0].id, MedStatus.TAKEN, 123L, "已服")
    deleteDose(doses[1], false)
    repo.stopMedicationPlan(id)
    assertTrue(repo.activeSchedules.first().isEmpty())
    assertEquals(id, repo.stoppedMedications.first().single().id)
    assertTrue(db.scheduleDao().getSchedulesByMedication(id).all { !it.enabled })
    assertNull(db.logDao().getLogById(doses.last().id))
    assertEquals(history.copy(id = historyId), db.logDao().getLogById(historyId))
    repo.reactivateMedicationPlan(id)
    assertTrue(repo.stoppedMedications.first().isEmpty())
    assertTrue(repo.activeMedications.first().single().reminderEnabled)
    assertEquals(current, repo.activeSchedules.first())
    assertTrue(requireNotNull(db.scheduleDao().getScheduleById(old.id)).isDeleted)
    assertEquals(listOf(MedStatus.TAKEN, MedStatus.DELETED, MedStatus.PENDING),
      repo.observeLogsByDate(today).first().map { it.status })
  }

  @Test fun reactivateLegacyPlanWhenAllSchedulesWereMarkedDeleted() = runBlocking {
    val id = db.medicationDao().insert(med.copy(isActive = false, isDeleted = true, reminderEnabled = false))
    val scheduleId = db.scheduleDao().insert(MedicationScheduleEntity(
      medicationId = id, timeOfDay = "09:00", isDeleted = true, enabled = false, startDate = DateUtils.offsetDaysIso(1),
    ))
    repo.reactivateMedicationPlan(id)
    assertEquals(scheduleId, repo.activeSchedules.first().single().id)
    assertTrue(repo.observeLogsByDate(today).first().isEmpty())
  }

  @Test fun hardDeleteRemovesSchedulesAndOptionallyRetainsHistorySnapshots() = runBlocking {
    for (deleteHistory in listOf(true, false)) {
      val id = repo.addMedicationWithPlan(med.name, med.specification, 10.0, 20, 2.0, "片", plan = MedicationSchedulePlan())
      val log = repo.allLogs.first().single()
      db.logDao().updateLogDetail(log.id, MedStatus.DELAYED, 123L, "已补服")
      repo.hardDeleteMedication(id, deleteHistory)
      assertNull(db.medicationDao().getMedicationById(id))
      assertNull(db.scheduleDao().getScheduleById(requireNotNull(log.scheduleId)))
      if (deleteHistory) assertTrue(repo.allLogs.first().isEmpty())
      else assertEquals(log.copy(scheduleId = null, medicationId = null, status = MedStatus.DELAYED,
        actualTakenAt = 123L, note = "已补服"), repo.allLogs.first().single())
    }
  }

  @Test fun firstLaunchOnlySeedsDrugCatalog() = runBlocking {
    SeedDataManager.seedIfFirstLaunch(context, db)
    assertTrue(db.drugCatalogDao().count() >= 170)
    assertTrue(repo.allMedicationsIncludingDeleted.first().isEmpty())
    assertTrue(repo.allVisits.first().isEmpty())
    assertTrue(repo.allLogs.first().isEmpty())
    assertTrue(repo.allCheckups.first().isEmpty())
    assertTrue(repo.observeVitals(VitalType.BLOOD_PRESSURE).first().isEmpty())
    assertTrue(repo.observeVitals(VitalType.BLOOD_GLUCOSE).first().isEmpty())
  }

  @Test fun suggestionMessagesLimitArchiveAndRequireGroundedJsonQuestions() {
    val archive = AssembledContext("档案", "全部", 1, "用药记录".repeat(3100))
    val messages = AiSuggestedQuestionsHelper.buildSuggestionMessages(archive)
    assertEquals(listOf("system", "user"), messages.map { it.role })
    val instruction = messages.first().content
    assertTrue(instruction.contains("JSON"))
    assertTrue(instruction.contains("30"))
    assertTrue(instruction.contains("严禁臆造"))
    assertEquals(archive.markdown.take(12000), messages.last().content)
  }

  @Test fun parseJsonFencesAndNumberedQuestionLists() {
    val questions = listOf("如何安排用药？", "何时复诊？", "检查前要注意什么？")
    val json = """["如何安排用药？","何时复诊？","检查前要注意什么？"]"""
    for (raw in listOf(json, "```json\n$json\n```", "建议如下：$json 供参考")) {
      assertEquals(questions, AiSuggestedQuestionsHelper.parseSuggestedQuestions(raw))
    }
    assertEquals(listOf("请帮我梳理复诊注意事项", "何时复诊？"),
      AiSuggestedQuestionsHelper.parseSuggestedQuestions("""["请帮我梳理复诊注意事项","何时复诊？","何时复诊？",""]"""))
    val text = """
      以下是建议提问：
      1. “如何安排用药？”
      2、何时复诊？
      - "何时复诊？"
      * 检查前要注意什么？
      • 如何记录服药时间？
      5. 应该如何准备复诊？
    """.trimIndent()
    assertEquals(questions + "如何记录服药时间？", AiSuggestedQuestionsHelper.parseSuggestedQuestions(text))
    assertTrue(AiSuggestedQuestionsHelper.parseSuggestedQuestions("建议提问：\n- ?\n暂无可用记录").isEmpty())
  }
}
