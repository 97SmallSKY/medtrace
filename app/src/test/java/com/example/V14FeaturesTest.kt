package com.example

import android.app.AlarmManager
import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.config.AppConfig
import com.example.data.config.SecureConfigStore
import com.example.data.local.*
import com.example.data.remote.HospitalSearchClient
import com.example.reminder.ReminderScheduler
import com.example.ui.TodayItem
import com.example.ui.TodayTimeGroup
import com.example.ui.TodayUiState
import com.example.ui.cancelRemovedTaskAlarm
import com.example.ui.components.MarkdownBlock
import com.example.ui.components.SwipeToRevealDeleteRow
import com.example.ui.components.parseMarkdown
import com.example.ui.screens.AddCheckupDialog
import com.example.ui.screens.TodayScreen
import com.example.util.openMapNavigation
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class V14FeaturesTest {
  private val context = ApplicationProvider.getApplicationContext<Context>()

  @Test fun parseRegistrationMessages() {
    val sms = "【北京114预约挂号】您已成功预约了首都医科大学附属北京积水潭医院（新龙泽院区）|足踝外科门诊新龙泽|普通号|足踝外科普通号号源，医事服务费：50元，建议候诊时间：2027-01-04 08:00~08:30..."
    val appointment = requireNotNull(RegistrationSmsParser.parse(sms))
    assertEquals("首都医科大学附属北京积水潭医院（新龙泽院区）", appointment.hospital)
    assertTrue(appointment.department.contains("足踝外科"))
    assertEquals("2027-01-04", appointment.date)
    assertEquals("08:00", appointment.time)
    assertEquals(AppointmentType.CONSULTATION, appointment.appointmentType)
    assertTrue(appointment.note.contains("普通号"))
    assertTrue(appointment.note.contains("08:00~08:30"))

    val follow = requireNotNull(RegistrationSmsParser.parse(
      "【北京协和医院】复诊预约成功，科室：心内科，取号截止 13:00，就诊时间：2027年1月5日下午2:30"))
    assertEquals("北京协和医院", follow.hospital)
    assertEquals("心内科", follow.department)
    assertEquals("2027-01-05", follow.date)
    assertEquals("14:30", follow.time)
    assertEquals(AppointmentType.FOLLOW_UP, follow.appointmentType)
    assertTrue(follow.note.contains("13:00"))
    val physical = requireNotNull(RegistrationSmsParser.parse(
      "【健康服务】您已预约北京大学第三医院（海淀院区）体检中心，预约时间：2027年2月3日 9:05。"))
    assertEquals("北京大学第三医院（海淀院区）", physical.hospital)
    assertEquals("09:05", physical.time)
    assertEquals(AppointmentType.PHYSICAL_EXAM, physical.appointmentType)
    val dates = requireNotNull(RegistrationSmsParser.parse(
      "【北京医院】请于2027-01-02 17:00前取号，就诊时间：2027-01-03 09:20，科室：骨科。"))
    assertEquals("2027-01-03", dates.date)
    assertEquals("09:20", dates.time)
    assertNull(RegistrationSmsParser.parse("验证码 123456"))
  }

  @Test fun migrateRealVersionSixAndReadBackNewFields() = runBlocking {
    val name = "migration-six.db"
    context.deleteDatabase(name)
    context.openOrCreateDatabase(name, Context.MODE_PRIVATE, null).use { sqlite ->
      // 固定使用 v6 Room 生成的表和索引，避免用新版实体反推旧库。
      val schema = """
        CREATE TABLE IF NOT EXISTS `medications` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `shortName` TEXT NOT NULL, `specification` TEXT NOT NULL, `formType` TEXT NOT NULL, `remainingCount` REAL NOT NULL, `packSize` INTEGER NOT NULL, `lowStockThreshold` REAL NOT NULL, `dailyDosage` REAL NOT NULL, `unit` TEXT NOT NULL, `dosageNote` TEXT NOT NULL, `reminderEnabled` INTEGER NOT NULL, `isActive` INTEGER NOT NULL, `isDeleted` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL)
        CREATE TABLE IF NOT EXISTS `medication_schedules` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `medicationId` INTEGER NOT NULL, `timeOfDay` TEXT NOT NULL, `doseAmount` REAL NOT NULL, `mealNote` TEXT NOT NULL, `daysMask` INTEGER NOT NULL, `enabled` INTEGER NOT NULL, `isDeleted` INTEGER NOT NULL, `startDate` TEXT NOT NULL, `scheduleMode` TEXT NOT NULL, `cycleUnit` TEXT NOT NULL, `specialDaysCount` INTEGER NOT NULL, `specialDoseAmount` REAL NOT NULL, `regularDoseAmount` REAL NOT NULL, `distributionMode` TEXT NOT NULL, `manualSpecialOffsets` TEXT NOT NULL, `courseType` TEXT NOT NULL, `endDate` TEXT NOT NULL, `overdueAlarmEnabled` INTEGER NOT NULL, `overdueMode` TEXT NOT NULL, `overdueGraceMinutes` INTEGER NOT NULL, `overdueCustomTime` TEXT NOT NULL, FOREIGN KEY(`medicationId`) REFERENCES `medications`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT )
        CREATE INDEX IF NOT EXISTS `index_medication_schedules_medicationId` ON `medication_schedules` (`medicationId`)
        CREATE TABLE IF NOT EXISTS `medication_logs` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `scheduleId` INTEGER, `medicationId` INTEGER, `medicationNameSnapshot` TEXT NOT NULL, `shortNameSnapshot` TEXT NOT NULL, `specSnapshot` TEXT NOT NULL, `doseNoteSnapshot` TEXT NOT NULL, `doseAmount` REAL NOT NULL, `scheduledDate` TEXT NOT NULL, `scheduledTimeOfDay` TEXT NOT NULL, `scheduledAt` INTEGER NOT NULL, `status` TEXT NOT NULL, `actualTakenAt` INTEGER, `note` TEXT NOT NULL, FOREIGN KEY(`scheduleId`) REFERENCES `medication_schedules`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL , FOREIGN KEY(`medicationId`) REFERENCES `medications`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL )
        CREATE INDEX IF NOT EXISTS `index_medication_logs_scheduleId` ON `medication_logs` (`scheduleId`)
        CREATE INDEX IF NOT EXISTS `index_medication_logs_medicationId` ON `medication_logs` (`medicationId`)
        CREATE INDEX IF NOT EXISTS `index_medication_logs_scheduledDate` ON `medication_logs` (`scheduledDate`)
        CREATE TABLE IF NOT EXISTS `medical_visits` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `visitTime` INTEGER NOT NULL, `hospital` TEXT NOT NULL, `department` TEXT NOT NULL, `diagnosis` TEXT NOT NULL, `doctorAdvice` TEXT NOT NULL, `aiRawSummary` TEXT NOT NULL, `linkedCheckupId` INTEGER, `isAiExtracted` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL)
        CREATE TABLE IF NOT EXISTS `medical_images` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `visitId` INTEGER NOT NULL, `localPath` TEXT NOT NULL, `remoteUrl` TEXT, `mimeType` TEXT NOT NULL, `width` INTEGER NOT NULL, `height` INTEGER NOT NULL, `fileSizeBytes` INTEGER NOT NULL, `uploadStatus` TEXT NOT NULL, `sortOrder` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, FOREIGN KEY(`visitId`) REFERENCES `medical_visits`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )
        CREATE INDEX IF NOT EXISTS `index_medical_images_visitId` ON `medical_images` (`visitId`)
        CREATE TABLE IF NOT EXISTS `doctor_orders` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `visitId` INTEGER, `title` TEXT NOT NULL, `detail` TEXT NOT NULL, `hospital` TEXT NOT NULL, `department` TEXT NOT NULL, `recordedAt` INTEGER NOT NULL, `audioLocalPath` TEXT, `audioDurationSec` INTEGER NOT NULL, `transcriptText` TEXT NOT NULL, `linkedMedicationIds` TEXT NOT NULL, `createdAt` INTEGER NOT NULL)
        CREATE INDEX IF NOT EXISTS `index_doctor_orders_recordedAt` ON `doctor_orders` (`recordedAt`)
        CREATE INDEX IF NOT EXISTS `index_doctor_orders_visitId` ON `doctor_orders` (`visitId`)
        CREATE TABLE IF NOT EXISTS `checkup_records` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `visitId` INTEGER, `title` TEXT NOT NULL, `hospital` TEXT NOT NULL, `location` TEXT NOT NULL, `scheduledDate` TEXT NOT NULL, `scheduledTime` TEXT NOT NULL, `scheduledAt` INTEGER NOT NULL, `status` TEXT NOT NULL, `resultSummary` TEXT NOT NULL, `reminderEnabled` INTEGER NOT NULL, `reminderLeadMinutes` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL)
        CREATE INDEX IF NOT EXISTS `index_checkup_records_scheduledAt` ON `checkup_records` (`scheduledAt`)
        CREATE INDEX IF NOT EXISTS `index_checkup_records_visitId` ON `checkup_records` (`visitId`)
        CREATE TABLE IF NOT EXISTS `vital_records` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `type` TEXT NOT NULL, `measuredAt` INTEGER NOT NULL, `primaryValue` REAL NOT NULL, `secondaryValue` REAL, `heartRate` INTEGER, `note` TEXT NOT NULL)
        CREATE INDEX IF NOT EXISTS `index_vital_records_measuredAt` ON `vital_records` (`measuredAt`)
        CREATE INDEX IF NOT EXISTS `index_vital_records_type` ON `vital_records` (`type`)
        CREATE TABLE IF NOT EXISTS `ai_consultations` (`sessionId` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `title` TEXT NOT NULL, `rangeStartAt` INTEGER NOT NULL, `rangeEndAt` INTEGER NOT NULL, `selectedEventCount` INTEGER NOT NULL, `modelName` TEXT NOT NULL, `updatedAt` INTEGER NOT NULL)
        CREATE TABLE IF NOT EXISTS `ai_messages` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `sessionId` INTEGER NOT NULL, `role` TEXT NOT NULL, `contentMarkdown` TEXT NOT NULL, `injectedContextSnapshot` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, FOREIGN KEY(`sessionId`) REFERENCES `ai_consultations`(`sessionId`) ON UPDATE NO ACTION ON DELETE CASCADE )
        CREATE INDEX IF NOT EXISTS `index_ai_messages_sessionId` ON `ai_messages` (`sessionId`)
        CREATE TABLE IF NOT EXISTS `ai_advice` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `questionSummary` TEXT NOT NULL, `adviceBody` TEXT NOT NULL, `sourceLabel` TEXT NOT NULL, `createdAt` INTEGER NOT NULL)
        CREATE INDEX IF NOT EXISTS `index_ai_advice_createdAt` ON `ai_advice` (`createdAt`)
        CREATE TABLE IF NOT EXISTS `hospital_history` (`name` TEXT NOT NULL, `usageCount` INTEGER NOT NULL, `lastUsedAt` INTEGER NOT NULL, PRIMARY KEY(`name`))
        CREATE TABLE IF NOT EXISTS `drug_catalog` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `genericName` TEXT NOT NULL, `specification` TEXT NOT NULL, `formType` TEXT NOT NULL, `packSize` INTEGER NOT NULL, `unit` TEXT NOT NULL, `defaultDailyDosage` REAL NOT NULL, `defaultMealNote` TEXT NOT NULL, `isUserCustom` INTEGER NOT NULL, `searchKeywords` TEXT NOT NULL, `specsSpecPackList` TEXT NOT NULL, `category` TEXT NOT NULL)
        CREATE INDEX IF NOT EXISTS `index_drug_catalog_genericName` ON `drug_catalog` (`genericName`)
        CREATE TABLE IF NOT EXISTS room_master_table (id INTEGER PRIMARY KEY,identity_hash TEXT)
      """.trimIndent()
      schema.lines().forEach { sqlite.execSQL(it) }
      sqlite.execSQL("INSERT INTO medications VALUES (3,'旧药','药','5 mg','TABLET',18,20,2,1,'片','饭后',1,1,0,123)")
      sqlite.execSQL("INSERT INTO checkup_records VALUES (7,NULL,'血常规','老医院','一楼','2026-11-01','08:30',456,'DONE','正常',1,15,234)")
      sqlite.execSQL("INSERT INTO hospital_history VALUES ('老医院',4,321)")
      sqlite.version = 6
    }
    val db = Room.databaseBuilder(context, MedTraceDatabase::class.java, name)
      .addMigrations(MedTraceDatabase.MIGRATION_6_7, MedTraceDatabase.MIGRATION_7_8).build()
    try {
      val drug = db.medicationDao().observeAllMedicationsIncludingDeleted().first().single()
      assertEquals(3L, drug.id)
      assertEquals("旧药", drug.name)
      assertEquals(18.0, drug.remainingCount, 0.0)
      val check = db.checkupDao().observeAllCheckups().first().single()
      assertEquals(CheckupRecordEntity(7, null, "血常规", "老医院", "一楼", "2026-11-01", "08:30",
        456, "DONE", "正常", true, 15, 234), check)
      assertEquals("CHECKUP", check.appointmentType)
      assertEquals("", check.hospitalAddress)
      assertNull(check.hospitalLat)
      assertNull(check.hospitalLon)
      assertEquals(HospitalHistoryEntity("老医院", 4, 321), db.hospitalHistoryDao().observeRecentHospitals().first().single())
      val next = check.copy(id = 8, appointmentType = AppointmentType.PHYSICAL_EXAM,
        hospitalAddress = "新街 1 号", hospitalLat = 39.9, hospitalLon = 116.3)
      db.checkupDao().insert(next)
      assertEquals(setOf(check, next), db.checkupDao().observeAllCheckups().first().toSet())
    } finally {
      db.close()
      context.deleteDatabase(name)
    }
  }

  @Test fun markdownStructureAndInlineFormatting() {
    val blocks = parseMarkdown("### 结论\n**重点**和`数字`及*说明*\n- 第一项\n2. 第二项\n> 引用\n---\n| 项目 | 结果 |\n| --- | :---: |\n| 血压 | 正常 |")
    val heading = blocks[0] as MarkdownBlock.Heading
    assertEquals(3, heading.level)
    assertEquals("结论", heading.text.text)
    val body = (blocks[1] as MarkdownBlock.Paragraph).text
    assertEquals("重点和数字及说明", body.text)
    assertEquals(listOf("重点", "数字", "说明"), body.spanStyles.map { body.text.substring(it.start, it.end) })
    assertEquals("•", (blocks[2] as MarkdownBlock.ListItem).marker)
    assertEquals("2.", (blocks[3] as MarkdownBlock.ListItem).marker)
    assertEquals("引用", (blocks[4] as MarkdownBlock.Quote).text.text)
    assertEquals(MarkdownBlock.Divider, blocks[5])
    assertEquals(listOf(listOf("项目", "结果"), listOf("血压", "正常")),
      (blocks[6] as MarkdownBlock.Table).rows.map { row -> row.map { it.text } })
  }

  @Test fun upgradeOnlyOriginalPrompt() = runBlocking {
    val store = SecureConfigStore(context)
    val old = """
      你是一位严谨、温和的家庭医生助手「私人医生 MedTrace AI」。请基于以下按时间从早到晚排列的个人健康档案，结合我的问题给出条理清晰、通俗且可执行的健康分析与随访建议（若出现胸痛、呼吸困难、意识改变等红旗警示症状请明确提醒立即线下就医，并注明建议仅供参考）：

      {{个人健康档案}}
    """.trimIndent()
    store.updateAiPromptTemplate(old)
    val upgraded = store.getCurrentConfig().aiPromptTemplate
    assertEquals(AppConfig.DEFAULT_AI_PROMPT_TEMPLATE, upgraded)
    assertEquals(listOf("### 核心结论", "### 原因说明", "### 建议行动", "### 紧急警示"),
      upgraded.lines().filter { it.startsWith("###") })
    val custom = "  $old\n请用粤语回答  "
    store.updateAiPromptTemplate(custom)
    assertEquals(custom, store.getCurrentConfig().aiPromptTemplate)
    store.resetAiPromptTemplate()
  }

  @Test fun oldAndNewCloudArchivesKeepLocations() = runBlocking {
    val db = Room.inMemoryDatabaseBuilder(context, MedTraceDatabase::class.java).build()
    val copy = Room.inMemoryDatabaseBuilder(context, MedTraceDatabase::class.java).build()
    try {
      val old = JSONObject("""{"checkups":[{"id":1,"title":"抽血","hospital":"老医院","location":"门诊","scheduledDate":"2026-01-01","scheduledTime":"08:00","scheduledAt":1}],"hospitals":[{"name":"老医院","usageCount":1,"lastUsedAt":1}]}""")
      CloudArchiveSyncManager.mergeArchiveJsonNonDestructive(context, db, old)
      val check = db.checkupDao().observeAllCheckups().first().single()
      assertEquals("CHECKUP", check.appointmentType)
      assertEquals("", check.hospitalAddress)
      val repo = MedTraceRepository(db)
      repo.addCheckup("复诊", "老医院", "内科", "2026-01-02", "09:30",
        appointmentType = AppointmentType.FOLLOW_UP, hospitalAddress = "长街", hospitalLat = 39.9, hospitalLon = 116.3)
      db.checkupDao().update(check.copy(appointmentType = AppointmentType.FOLLOW_UP, hospitalAddress = "长街",
        hospitalLat = 39.9, hospitalLon = 116.3))
      CloudArchiveSyncManager.mergeArchiveJsonNonDestructive(context, copy, old)
      val archive = CloudArchiveSyncManager.exportArchiveJson(db)
      CloudArchiveSyncManager.mergeArchiveJsonNonDestructive(context, copy, archive)
      CloudArchiveSyncManager.mergeArchiveJsonNonDestructive(context, copy, old)
      val rows = copy.checkupDao().observeAllCheckups().first()
      assertEquals(2, rows.size)
      val enriched = rows.single { it.title == "抽血" }
      assertEquals("FOLLOW_UP", enriched.appointmentType)
      assertEquals("长街", enriched.hospitalAddress)
      assertEquals(39.9, enriched.hospitalLat)
      val visit = rows.single { it.title == "复诊" }
      assertEquals("FOLLOW_UP", visit.appointmentType)
      assertEquals("长街", visit.hospitalAddress)
      assertEquals(39.9, visit.hospitalLat)
      assertEquals(116.3, visit.hospitalLon)
      val hospital = requireNotNull(copy.hospitalHistoryDao().findByName("老医院"))
      assertEquals("长街", hospital.address)
      assertEquals(39.9, hospital.latitude)
      assertEquals(116.3, hospital.longitude)
    } finally {
      db.close()
      copy.close()
    }
  }

  @Test fun mapRequestsUseOnlyMatchingServerCredentials() = runBlocking {
    val requests = mutableListOf<String>()
    val client = HospitalSearchClient(OkHttpClient.Builder().addInterceptor { chain ->
      val request = chain.request()
      requests.add(request.url.host)
      val body = if (request.url.host != "nominatim.openstreetmap.org") {
        assertEquals("/medtrace/places/search", request.url.encodedPath)
        assertEquals("Bearer " + request.url.host.substringBefore('.'), request.header("Authorization"))
        assertEquals("北京", request.url.queryParameter("city"))
        assertEquals("39.9", request.url.queryParameter("lat"))
        assertEquals("116.3", request.url.queryParameter("lon"))
        assertEquals("积水潭", request.url.queryParameter("q"))
        """{"results":[{"name":"积水潭医院","address":"北京","lat":39.9,"lon":116.3}]}"""
      } else {
        assertEquals("nominatim.openstreetmap.org", request.url.host)
        assertNull(request.header("Authorization"))
        assertNull(request.url.queryParameter("lat"))
        assertEquals("MedTrace-Android/1.4", request.header("User-Agent"))
        """[{"display_name":"积水潭医院, 北京","lat":"39.9","lon":"116.3"}]"""
      }
      Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK")
        .body(body.toResponseBody()).build()
    }.build())
    val logs = AppConfig(logUploadUrl = "https://logs.example.org/medtrace/logs", logBearerToken = "logs")
    val images = logs.copy(imageBaseUrl = "https://images.example.org/upload", imageBearerToken = "images")
    val sync = images.copy(syncBaseUrl = "https://sync.example.org/medtrace/sync", syncBearerToken = "sync")
    for (settings in listOf(sync, images, logs, AppConfig())) {
      val result = client.search(settings, "积水潭", "北京", 39.9, 116.3).single()
      assertEquals("积水潭医院", result.name)
      assertEquals(39.9, result.lat)
      assertEquals(116.3, result.lon)
    }
    assertEquals(listOf("sync.example.org", "images.example.org", "logs.example.org", "nominatim.openstreetmap.org"), requests)
  }

  @Test fun navigationUsesCoordinatesOrEncodedHospitalName() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    openMapNavigation(app, "市医院", "新街 1 号", 39.9, 116.3)
    val located = shadowOf(app).nextStartedActivity
    assertEquals("geo:39.9,116.3?q=" + android.net.Uri.encode("市医院 新街 1 号"), located.dataString)
    openMapNavigation(app, "老医院", "", null, null)
    val named = shadowOf(app).nextStartedActivity
    assertEquals("geo:0,0?q=" + android.net.Uri.encode("老医院"), named.dataString)
  }

  @Test fun removedAppointmentCannotLeaveAnAlarmBehind() = runBlocking {
    val db = Room.inMemoryDatabaseBuilder(context, MedTraceDatabase::class.java).build()
    try {
      val plan = CheckupRecordEntity(title = "体检", hospital = "市医院", location = "体检中心",
        scheduledDate = DateUtils.offsetDaysIso(1), scheduledTime = "08:00", scheduledAt = System.currentTimeMillis() + 86400000L)
      val id = db.checkupDao().insert(plan)
      val alarms = shadowOf(context.getSystemService(AlarmManager::class.java)!!)
      val before = alarms.scheduledAlarms.size
      ReminderScheduler.scheduleAllActiveReminders(context, db)
      assertEquals(before + 1, alarms.scheduledAlarms.size)
      MedTraceRepository(db).deleteCheckup(id)
      cancelRemovedTaskAlarm(context, id, isCheckup = true)
      assertEquals(before, alarms.scheduledAlarms.size)
    } finally {
      db.close()
    }
  }

  @Test fun removingOneTimeDoseAndStoppingPlanKeepTakenHistory() = runBlocking {
    val db = Room.inMemoryDatabaseBuilder(context, MedTraceDatabase::class.java).build()
    try {
      val repo = MedTraceRepository(db)
      val id = db.medicationDao().insert(MedicationEntity(name = "药", shortName = "药", specification = "1 mg", remainingCount = 5.0))
      val schedule = db.scheduleDao().insert(MedicationScheduleEntity(medicationId = id, timeOfDay = "09:00"))
      val log = MedicationLogEntity(scheduleId = schedule, medicationId = id, medicationNameSnapshot = "药",
        shortNameSnapshot = "药", specSnapshot = "1 mg", doseNoteSnapshot = "", scheduledDate = "2026-01-01",
        scheduledTimeOfDay = "09:00", scheduledAt = 100, status = MedStatus.TAKEN)
      val regular = db.logDao().insert(log)
      val extra = db.logDao().insert(log.copy(scheduleId = null))
      repo.deleteMedicationLog(extra)
      assertNull(db.logDao().getLogById(extra))
      assertFalse(requireNotNull(db.medicationDao().getMedicationById(id)).isDeleted)
      repo.softDeleteMedication(id)
      assertTrue(db.scheduleDao().observeActiveSchedules().first().isEmpty())
      assertEquals(log.copy(id = regular), db.logDao().observeAllLogs().first().single())
    } finally {
      db.close()
    }
  }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class V14InteractionTest {
  @get:Rule val compose = createComposeRule()

  @Test fun swipeRevealsDeleteOnlyAndContentTapClosesIt() {
    var taps = 0
    var deletes = 0
    compose.setContent {
      SwipeToRevealDeleteRow(onDeleteClick = { deletes++ }) {
        Text("服药任务", Modifier.fillMaxWidth().height(80.dp).clickable { taps++ })
      }
    }
    val task = compose.onNodeWithText("服药任务")
    task.performTouchInput { swipeLeft() }
    compose.onNodeWithText("删除").assertIsDisplayed()
    task.performTouchInput { click() }
    compose.onNodeWithText("删除").assertDoesNotExist()
    task.performTouchInput { swipeLeft() }
    compose.onNodeWithText("删除").performTouchInput { click() }
    compose.runOnIdle {
      assertEquals(0, taps)
      assertEquals(1, deletes)
    }
  }

  @Test fun verticalSwipeScrollsTheList() {
    lateinit var state: LazyListState
    compose.setContent {
      state = rememberLazyListState()
      LazyColumn(Modifier.height(220.dp), state = state) {
        items(12) { index ->
          SwipeToRevealDeleteRow(onDeleteClick = { fail() }) {
            Text("记录 $index", Modifier.fillMaxWidth().height(100.dp))
          }
        }
      }
    }
    compose.onNodeWithText("记录 1").performTouchInput { swipeUp() }
    compose.onNodeWithText("删除").assertDoesNotExist()
    compose.runOnIdle { assertTrue(state.firstVisibleItemIndex > 0 || state.firstVisibleItemScrollOffset > 0) }
  }

  @Test fun pasteAppointmentUsesLocalSmsAndWaitsForCreation() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val sms = "【北京协和医院】预约复诊，科室：骨科，就诊时间：2027年1月5日 10:30，普通号"
    context.getSystemService(ClipboardManager::class.java)!!.setPrimaryClip(ClipData.newPlainText("预约", sms))
    var plan: CheckupRecordEntity? = null
    compose.setContent {
      AddCheckupDialog(emptyList(), "2027-01-01", AppConfig(), {}, { plan = it })
    }
    compose.onNodeWithText("粘贴并填入").performClick()
    compose.onNodeWithText("北京协和医院").assertExists()
    compose.runOnIdle { assertNull(plan) }
    compose.onNodeWithText("创建").performClick()
    compose.runOnIdle {
      assertEquals("2027-01-05", plan?.scheduledDate)
      assertEquals("10:30", plan?.scheduledTime)
      assertEquals("骨科", plan?.location)
      assertEquals("普通号", plan?.resultSummary)
      assertEquals(AppointmentType.FOLLOW_UP, plan?.appointmentType)
    }
  }

  @Test fun todayDetailsRequireEditAndDeletionRequiresConfirmation() {
    val date = "2027-01-01"
    val med = MedicationEntity(id = 3, name = "示例药", shortName = "药", specification = "5 mg", remainingCount = 6.0)
    val log = MedicationLogEntity(1, 10, med.id, med.name, med.shortName, med.specification, "饭后",
      scheduledDate = date, scheduledTimeOfDay = "08:00", scheduledAt = 1, status = MedStatus.TAKEN)
    val check = CheckupRecordEntity(2, title = "心内科复诊", hospital = "市医院", location = "一楼",
      scheduledDate = date, scheduledTime = "08:00", scheduledAt = 1, appointmentType = AppointmentType.FOLLOW_UP,
      hospitalAddress = "长街 1 号")
    val group = TodayTimeGroup("08:00", listOf(TodayItem.MedItem(log, 6.0, 2.0, "片"), TodayItem.CheckupItem(check)))
    val selected = androidx.compose.runtime.mutableStateOf(date)
    var deletedDose = 0L
    var deleted = 0L
    var editedPlan = false
    compose.setContent {
      TodayScreen(
        uiState = TodayUiState(todayIso = date, selectedDateIso = selected.value, groups = listOf(group),
          medications = listOf(med), allCheckups = listOf(check)),
        config = AppConfig(), onEditMedication = { editedPlan = true },
        onDeleteSingleDayMedicationDose = { item, restore ->
          deletedDose = item.log.id
          assertFalse(restore)
        },
        onUpdateCheckup = { fail() }, onDeleteCheckup = { deleted = it },
        onSelectDate = {}, onGoToToday = {}, onOpenInventory = {}, onOpenQuickRecord = {},
        onToggleMed = { _, _ -> fail() }, onSaveMedStatus = { _, _, _, _, _ -> fail() },
        onToggleCheckup = { fail() },
      )
    }
    compose.onNodeWithTag("today_confirm_all_08:00").assertDoesNotExist()
    val medicine = compose.onNodeWithText(med.name)
    medicine.performScrollTo().performClick()
    compose.onNodeWithTag("save_log_status_button").assertDoesNotExist()
    compose.onNodeWithText("编辑记录").performClick()
    compose.onNodeWithTag("save_log_status_button").assertExists()
    compose.onNodeWithText("取消").performClick()
    medicine.performTouchInput { swipeLeft() }
    compose.onNodeWithText("删除").performClick()
    compose.runOnIdle { assertEquals(0L, deletedDose) }
    compose.onNodeWithText("删除本次服药记录？").assertExists()
    compose.onNodeWithText("确认停用").assertDoesNotExist()
    compose.onNodeWithText("同时退回本次已扣库存（+1 片）").assertIsOn().performClick().assertIsOff()
    compose.onNodeWithText("确认删除").performClick()
    compose.runOnIdle { assertEquals(1L, deletedDose) }

    val visit = compose.onNodeWithText(check.title)
    visit.performScrollTo().performClick()
    compose.onNodeWithText("地图导航").assertExists()
    compose.onNodeWithText("保存").assertDoesNotExist()
    compose.onNodeWithText("编辑").performClick()
    compose.onNodeWithText("保存").assertExists()
    compose.onNodeWithText("取消").performClick()
    compose.onNodeWithText("关闭").performClick()
    visit.performTouchInput { swipeLeft() }
    compose.onNodeWithText("删除").performClick()
    compose.runOnIdle { assertEquals(0L, deleted) }
    compose.onNodeWithText("确认删除").performClick()
    compose.runOnIdle {
      assertEquals(2L, deleted)
      selected.value = "2027-01-02"
    }
    compose.onNodeWithTag("today_check_checkup_2").performScrollTo().performClick()
    medicine.performScrollTo().performClick()
    compose.onNodeWithText("编辑记录").assertDoesNotExist()
    compose.onNodeWithText("编辑服药计划").performClick()
    compose.runOnIdle {
      assertTrue(editedPlan)
      selected.value = "2026-12-31"
    }
    medicine.performScrollTo().performClick()
    compose.onNodeWithText("编辑记录").assertExists()
    compose.onNodeWithTag("save_log_status_button").assertDoesNotExist()
  }
}
