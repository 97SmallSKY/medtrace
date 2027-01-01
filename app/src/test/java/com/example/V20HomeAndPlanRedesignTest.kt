package com.example

import android.app.Application
import android.os.Looper
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.config.AppConfig
import com.example.data.local.*
import com.example.ui.*
import com.example.ui.screens.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class V20HomeAndPlanRedesignTest {
  @get:Rule val compose = createComposeRule()

  @After fun releaseAppDatabase() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    if (app is MedTraceApp) {
      app.container.database.close()
      ReflectionHelpers.setStaticField(MedTraceDatabase::class.java, "instance", null)
    }
  }

  @Test fun visitDialogOffersPhotoAndManualEntry() {
    var opened = false
    compose.setContent {
      AddManualVisitDialog(emptyList(), { opened = true }, {}, { _, _, _, _ -> fail() })
    }
    compose.onNodeWithText("诊断结果（必填）").assertExists()
    compose.onNodeWithTag("visit_dialog_open_ocr").performClick()
    compose.runOnIdle { assertTrue(opened) }
  }

  @Test fun quickRecordShowsOnlyFiveActions() {
    compose.setContent { QuickRecordBottomSheet({}) {} }
    listOf("记录刚刚发生", "记一次服药", "拍照或手动记就诊", "记医嘱与录音",
      "安排未来计划", "设置服药计划", "安排复诊 / 检查").forEach {
      compose.onNodeWithText(it).assertExists()
    }
    compose.onAllNodes(hasContentDescription("进入"), useUnmergedTree = true).assertCountEquals(5)
    compose.onNodeWithText("血压", substring = true).assertDoesNotExist()
    compose.onNodeWithText("血糖", substring = true).assertDoesNotExist()
  }

  @Test fun saveTwoDrugsWithoutOpeningStock() {
    var entries = emptyList<Pair<MedicationEntity, MedicationSchedulePlan>>()
    var name = ""
    compose.setContent {
      MedicationWizardScreen(emptyList(), emptyList(), null, emptyList(), false, {},
        { meds, group -> entries = meds; name = group }, { _, _, _, _, _, _, _, _, _ -> fail() })
    }
    compose.onNodeWithText("每盒数量").assertDoesNotExist()
    compose.onNodeWithText("药品名称", substring = true).performTextInput("甲药")
    compose.onNodeWithTag("wizard_add_group_med").performScrollTo().performClick()
    compose.onAllNodesWithText("药品名称", substring = true)[1].performTextInput("乙药")
    compose.onAllNodesWithText("单次剂量")[1].performTextReplacement("0.5")
    compose.onNodeWithTag("wizard_group_name_input").assertTextContains("早间同服")
    compose.onNodeWithText("保存服药计划").performClick()
    compose.waitForIdle()
    val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), MedTraceDatabase::class.java).build()
    try {
      runBlocking {
        val repo = MedTraceRepository(db)
        val ids = repo.addMedicationsWithPlan(entries, name)
        assertEquals(2, ids.size)
        assertEquals(listOf(0.5, 1.0), repo.allLogs.first().map { it.doseAmount }.sorted())
        assertTrue(repo.activeMedications.first().all { it.remainingCount == 14.0 && !it.restockReminderEnabled })
        val schedules = repo.activeSchedules.first()
        assertEquals(2, schedules.size)
        val group = schedules.map { it.groupId }.distinct().single()
        assertTrue(group.isNotBlank())
        assertTrue(schedules.all { it.groupName == "早间同服" })
        repo.updateMedicationWithPlan(repo.activeMedications.first().first(), MedicationSchedulePlan(timesOfDay = listOf("09:00")))
        assertTrue(repo.activeSchedules.first().all { it.groupId == group && it.groupName == "早间同服" })
      }
    } finally { db.close() }
  }

  @Test fun homeDeduplicatesOverdueAndCollapsesCalendarAndCompletedTime() {
    val date = DateUtils.todayIso()
    fun dose(id: Long, time: String, group: String = "", status: String = MedStatus.PENDING) =
      TodayItem.MedItem(MedicationLogEntity(id, id, id, "药品$id", "药", "", "", 1.0, date, time, 1L, status, null),
        14.0, 7.0, "片", groupId = group)
    val late = dose(1, "07:00")
    val done = dose(2, "08:00", status = MedStatus.TAKEN)
    val items = listOf(dose(3, "09:00", "早"), dose(4, "09:00"), dose(5, "09:00", "早"),
      dose(6, "09:00", "早", MedStatus.SKIPPED), dose(7, "09:00", "单"), dose(8, "09:00"))
    val state = TodayUiState(groups = listOf(TodayTimeGroup("07:00", listOf(late)), TodayTimeGroup("08:00", listOf(done)),
      TodayTimeGroup("09:00", items)), missedOverdueItems = listOf(late),
      weekStrip = listOf(DayStripItem(date, "日", 1, true, true, false, false, true)))
    var selected = emptyList<TodayItem.MedItem>()
    compose.setContent {
      TodayScreen(state, AppConfig(), {}, { _, _ -> }, {}, {}, {}, {}, {}, {}, { _, _ -> },
        { _, _, _, _, _ -> }, {}, onConfirmMedicationGroup = { selected = it })
    }
    compose.onNodeWithTag("calendar_expand_handle").assertDoesNotExist()
    compose.onNodeWithTag("today_date_picker_button").performClick()
    compose.onNodeWithTag("strip_day_$date").assertExists()
    compose.onNodeWithTag("today_date_picker_button").performClick()
    compose.onNodeWithText("超时未确认").assertExists()
    compose.onAllNodesWithText("药品1", substring = true).assertCountEquals(1)
    compose.onNodeWithText("07:00").assertDoesNotExist()
    compose.onNodeWithText("药品2").assertDoesNotExist()
    compose.onNodeWithTag("today_collapsed_group_08:00").performClick()
    compose.onNodeWithText("药品2").assertExists()
    compose.onNodeWithText("已完成 1 项").performClick()
    compose.onNodeWithText("确认").assertExists()
    compose.onNodeWithTag("today_confirm_group_早_09:00").performScrollTo().performClick()
    compose.runOnIdle { assertEquals(listOf(3L, 5L), selected.map { it.log.id }) }
  }

  @Test @Config(application = MedTraceApp::class)
  fun groupConfirmationAndUndoLeaveOtherTasksUntouched() = runBlocking {
    val app = ApplicationProvider.getApplicationContext<MedTraceApp>()
    val repo = app.container.repository
    val db = app.container.database
    val vm = MainViewModel(app)
    val date = DateUtils.todayIso()
    val plan = MedicationSchedulePlan(timesOfDay = listOf("08:00"), overdueAlarmEnabled = false)
    val ids = repo.addMedicationsWithPlan(listOf("甲", "乙", "丙").map {
      MedicationEntity(name = it, shortName = it, specification = "", remainingCount = 14.0) to plan
    }, "早餐")
    val solo = repo.addMedicationWithPlan("丁", "", 14.0, 14, 7.0, "片", plan = plan)
    val check = db.checkupDao().insert(CheckupRecordEntity(title = "复查", hospital = "", location = "",
      scheduledDate = date, scheduledTime = "08:00", scheduledAt = DateUtils.epochForIsoAndTime(date, "08:00")))
    db.logDao().updateLogDetail(repo.allLogs.first().single { it.medicationId == ids.last() }.id, MedStatus.SKIPPED, null, "跳过")
    val before = repo.allLogs.first().filter { it.medicationId in ids + solo }
    val group = repo.activeSchedules.first().first { it.medicationId in ids }.groupId
    compose.setContent {
      TodayScreen(vm.uiState.collectAsState().value, AppConfig(), {}, { _, _ -> }, {}, {}, {}, {}, {}, {},
        { _, _ -> }, { _, _, _, _, _ -> }, {}, onConfirmMedicationGroup = vm::confirmMedicationGroup)
    }
    withTimeout(5000) {
      while (vm.uiState.value.groups.none { it.timeOfDay == "08:00" && it.items.size >= 5 }) {
        shadowOf(Looper.getMainLooper()).idle()
        delay(10)
      }
    }
    compose.onNodeWithText("早餐").assertExists()
    val start = System.currentTimeMillis()
    compose.onNodeWithTag("today_confirm_group_${group}_08:00").performScrollTo().performClick()
    withTimeout(5000) {
      while (vm.checkInUndo.value == null) { shadowOf(Looper.getMainLooper()).idle(); delay(10) }
    }
    val after = repo.allLogs.first()
    for (id in ids.take(2)) {
      val log = after.single { it.medicationId == id }
      assertEquals(MedStatus.TAKEN, log.status)
      assertTrue(log.actualTakenAt!! in start..System.currentTimeMillis())
      assertEquals(13.0, db.medicationDao().getMedicationById(id)!!.remainingCount, 0.0)
    }
    assertTrue(after.containsAll(before.filter { it.medicationId !in ids.take(2) }))
    assertEquals(CheckupStatus.UPCOMING, repo.allCheckups.first().single { it.id == check }.status)
    vm.undoCheckIn(vm.checkInUndo.value!!)
    withTimeout(5000) {
      while (!repo.allLogs.first().containsAll(before)) { shadowOf(Looper.getMainLooper()).idle(); delay(10) }
    }
    for (id in ids + solo) assertEquals(14.0, db.medicationDao().getMedicationById(id)!!.remainingCount, 0.0)
  }
}
