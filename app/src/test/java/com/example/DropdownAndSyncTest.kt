package com.example

import android.app.Application
import android.content.Context
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.datastore.preferences.core.edit
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.*
import com.example.data.logging.DiagnosticLogger
import com.example.data.remote.ConnectionTestResult
import com.example.data.remote.SelfHostedDataSyncClient
import com.example.ui.screens.MedicationWizardScreen
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class DropdownAndSyncTest {
  private val context = ApplicationProvider.getApplicationContext<Context>()

  @Test fun fractionAndDecimalDoses() {
    for ((input, expected) in mapOf(
      "1/4" to 0.25, "1/2" to 0.5, "3/4" to 0.75, "0.25" to 0.25,
      "1.5" to 1.5, "1 1/2" to 1.5, "1/4 片 (0.25)" to 0.25,
    )) {
      assertEquals(input, expected, QuantityFormatter.parsePositive(input))
      assertEquals(input, expected, QuantityFormatter.parseNonNegative(input))
    }
    assertEquals("0.25", QuantityFormatter.format(0.25))
    assertEquals(0.0, QuantityFormatter.parseNonNegative("0"))
    assertNull(QuantityFormatter.parsePositive("0"))
    assertNull(QuantityFormatter.parsePositive("1/0"))
    assertNull(QuantityFormatter.parsePositive("1/2/3"))
  }

  private val realMedication = MedicationEntity(
    name = "用户药品", shortName = "用户", specification = "5 mg", remainingCount = 21.0, updatedAt = 200,
  )

  @Test fun missingInitializationFlagDoesNotMixInSamples() = runBlocking {
    val db = Room.inMemoryDatabaseBuilder(context, MedTraceDatabase::class.java).build()
    try {
      val id = db.medicationDao().insert(realMedication)
      context.appMetaDataStore.edit { it.clear() }
      SeedDataManager.seedIfFirstLaunch(context, db)
      assertEquals(listOf(realMedication.copy(id = id)), db.medicationDao().observeAllMedicationsIncludingDeleted().first())
      assertTrue(db.visitDao().observeAllVisits().first().isEmpty())
      assertTrue(db.drugCatalogDao().count() >= 170)
    } finally { db.close() }
  }

  @Test fun archiveMergeRemapsIdsAndKeepsNewerLocalValues() = runBlocking {
    val local = Room.inMemoryDatabaseBuilder(context, MedTraceDatabase::class.java).build()
    val cloud = Room.inMemoryDatabaseBuilder(context, MedTraceDatabase::class.java).build()
    try {
      val localId = local.medicationDao().insert(realMedication)
      val first = MedicalVisitEntity(visitTime = 100, hospital = "医院", department = "科室", diagnosis = "初诊", doctorAdvice = "")
      local.visitDao().insert(first)
      val other = cloud.medicationDao().insert(realMedication.copy(name = "新增药品"))
      cloud.medicationDao().insert(realMedication.copy(name = " 用户药品 ", remainingCount = 3.0, updatedAt = 100))
      val schedule = cloud.scheduleDao().insert(MedicationScheduleEntity(medicationId = other, timeOfDay = "08:00"))
      cloud.logDao().insert(MedicationLogEntity(
        scheduleId = schedule, medicationId = other, medicationNameSnapshot = "新增药品",
        shortNameSnapshot = "新增", specSnapshot = "5 mg", doseNoteSnapshot = "饭后",
        scheduledDate = "2026-01-01", scheduledTimeOfDay = "08:00", scheduledAt = 100, status = MedStatus.TAKEN,
      ))
      val visit = cloud.visitDao().insert(first.copy(visitTime = 200, diagnosis = "复诊"))
      cloud.visitDao().insertImage(MedicalImageEntity(visitId = visit, localPath = "", remoteUrl = "https://example.org/photo"))
      cloud.orderDao().insert(DoctorOrderEntity(visitId = visit, title = "医嘱", detail = "", linkedMedicationIds = other.toString()))
      cloud.drugCatalogDao().insert(DrugCatalogEntity(genericName = "内置药", specification = "5 mg"))
      val checkup = cloud.checkupDao().insert(CheckupRecordEntity(visitId = visit, title = "复查",
        hospital = "医院", location = "门诊楼", scheduledDate = "2026-02-02", scheduledTime = "09:00", scheduledAt = 300))
      cloud.visitDao().update(first.copy(id = visit, visitTime = 200, diagnosis = "复诊", linkedCheckupId = checkup))
      cloud.vitalDao().insert(VitalRecordEntity(type = VitalType.BLOOD_GLUCOSE, measuredAt = 99, primaryValue = 5.5f))
      val session = AiConsultationEntity(title = "问诊", rangeStartAt = 1, rangeEndAt = 2, selectedEventCount = 1, modelName = "test")
      local.aiDao().insertSession(session.copy(title = "已有问诊"))
      val sessionId = cloud.aiDao().insertSession(session)
      cloud.aiDao().insertMessage(AiMessageEntity(sessionId = sessionId, role = "USER", contentMarkdown = "咨询"))
      cloud.aiAdviceDao().insert(AiAdviceEntity(questionSummary = "主题", adviceBody = "内容"))
      local.hospitalHistoryDao().upsert(HospitalHistoryEntity("医院", 5, 10))
      cloud.hospitalHistoryDao().upsert(HospitalHistoryEntity("医院", 3, 20))
      cloud.drugCatalogDao().insert(DrugCatalogEntity(genericName = "自定义", specification = "10 mg", isUserCustom = true))
      val archive = CloudArchiveSyncManager.exportArchiveJson(cloud)
      assertEquals(13, archive.length())
      assertEquals(1, archive.getJSONArray("customDrugs").length())
      assertEquals("自定义", archive.getJSONArray("customDrugs").getJSONObject(0).getString("genericName"))
      repeat(2) { CloudArchiveSyncManager.mergeArchiveJsonNonDestructive(context, local, archive) }
      val meds = local.medicationDao().observeAllMedicationsIncludingDeleted().first()
      assertEquals(2, meds.size)
      assertEquals(realMedication.copy(id = localId), meds.single { it.id == localId })
      val newId = meds.single { it.name == "新增药品" }.id
      val log = local.logDao().observeAllLogs().first().single()
      assertEquals(newId, log.medicationId)
      assertEquals(newId, local.scheduleDao().getScheduleById(log.scheduleId!!)!!.medicationId)
      val visits = local.visitDao().observeAllVisits().first()
      assertEquals(setOf("初诊", "复诊"), visits.map { it.diagnosis }.toSet())
      assertEquals(2, visits.size)
      val newVisit = visits.single { it.visitTime == 200L }
      assertEquals(newVisit.id, local.visitDao().observeAllImages().first().single().visitId)
      assertEquals(newId.toString(), local.orderDao().observeAllOrders().first().single().linkedMedicationIds)
      val restoredCheckup = local.checkupDao().observeAllCheckups().first().single()
      assertEquals(restoredCheckup.id, newVisit.linkedCheckupId)
      assertEquals(newVisit.id, restoredCheckup.visitId)
      assertEquals(5.5f, local.vitalDao().observeVitalsByType(VitalType.BLOOD_GLUCOSE).first().single().primaryValue)
      val restoredSession = local.aiDao().observeSessions().first().single { it.title == "问诊" }
      assertEquals("咨询", local.aiDao().observeMessages(restoredSession.sessionId).first().single().contentMarkdown)
      assertEquals("主题", local.aiAdviceDao().observeAllAdvice().first().single().questionSummary)
      assertEquals(HospitalHistoryEntity("医院", 5, 20), local.hospitalHistoryDao().findByName("医院"))
      assertEquals("自定义", local.drugCatalogDao().observeAllDrugs().first().single().genericName)
      assertEquals(0, CloudArchiveSyncManager.mergeArchiveJsonNonDestructive(context, local, archive))
      local.openHelper.readableDatabase.query("PRAGMA foreign_key_check").use { assertFalse(it.moveToFirst()) }
    } finally {
      cloud.close()
      local.close()
    }
  }

  @Test fun diskSnapshotRecoversMissingRecordsWithoutReplacingCurrentDatabase() = runBlocking {
    val db = Room.databaseBuilder(context, MedTraceDatabase::class.java, "medtrace.db").build()
    try {
      db.medicationDao().insert(realMedication)
      val snapshot = DatabaseSafetyBackup.createSnapshotBeforeRiskyAction(context, db, "test")!!
      assertTrue(snapshot.resolve("medtrace.db").length() > 0)
      assertTrue(snapshot.resolve("meta.json").isFile)
      db.medicationDao().deleteAll()
      db.medicationDao().insert(realMedication.copy(name = "备份之后"))
      DatabaseSafetyBackup.restoreFromLatestBackup(context, db).getOrThrow()
      assertEquals(listOf("备份之后", "用户药品"), db.medicationDao().observeActiveMedications().first().map { it.name })
    } finally {
      db.close()
    }
  }

  @Test fun newerMedicationAndCompletedLogWinOnlyOnce() = runBlocking {
    val db = Room.inMemoryDatabaseBuilder(context, MedTraceDatabase::class.java).build()
    try {
      val id = db.medicationDao().insert(realMedication)
      val logId = db.logDao().insert(MedicationLogEntity(
        scheduleId = null, medicationId = id, medicationNameSnapshot = realMedication.name,
        shortNameSnapshot = "本地", specSnapshot = "5 mg", doseNoteSnapshot = "饭后",
        scheduledDate = "2026-01-02", scheduledTimeOfDay = "08:00", scheduledAt = 10,
      ))
      val archive = CloudArchiveSyncManager.exportArchiveJson(db)
      archive.getJSONArray("medications").getJSONObject(0)
        .put("remainingCount", 9.5).put("updatedAt", 201).put("shortName", "远程改名")
      val cloudLog = archive.getJSONArray("logs").getJSONObject(0)
        .put("status", MedStatus.TAKEN).put("note", "已服").put("actualTakenAt", 11)
      assertEquals(2, CloudArchiveSyncManager.mergeArchiveJsonNonDestructive(context, db, archive))
      assertEquals(realMedication.copy(id = id, remainingCount = 9.5, updatedAt = 201), db.medicationDao().getMedicationById(id))
      cloudLog.put("status", MedStatus.SKIPPED).put("note", "跳过")
      assertEquals(0, CloudArchiveSyncManager.mergeArchiveJsonNonDestructive(context, db, archive))
      val saved = db.logDao().getLogById(logId)!!
      assertEquals(MedStatus.TAKEN, saved.status)
      assertEquals("已服", saved.note)
      assertEquals(11L, saved.actualTakenAt)
    } finally {
      db.close()
    }
  }

  @Test fun versionTransitionBacksUpOnceAndKeepsFiveNewestSnapshots() = runBlocking {
    val prefs = context.getSharedPreferences("medtrace_db_safety", Context.MODE_PRIVATE)
    DatabaseSafetyBackup.backupBeforeOpenIfVersionChanged(context)
    assertEquals(BuildConfig.VERSION_CODE, prefs.getInt("last_opened_version_code", -1))
    assertTrue(DatabaseSafetyBackup.listBackups(context).isEmpty())
    val db = Room.databaseBuilder(context, MedTraceDatabase::class.java, "medtrace.db").build()
    try {
      db.medicationDao().insert(realMedication)
      prefs.edit().putInt("last_opened_version_code", 2).commit()
      repeat(2) { DatabaseSafetyBackup.backupBeforeOpenIfVersionChanged(context) }
      val upgrade = DatabaseSafetyBackup.listBackups(context).single()
      assertTrue(upgrade.name.startsWith("v2_to_v${BuildConfig.VERSION_CODE}_"))
      val meta = JSONObject(upgrade.resolve("meta.json").readText())
      assertEquals(2, meta.getInt("fromVersionCode"))
      assertEquals(BuildConfig.VERSION_CODE, meta.getInt("toVersionCode"))
      assertTrue(meta.getLong("sizeBytes") > 0)
      db.medicationDao().deleteAll()
      DatabaseSafetyBackup.restoreFromLatestBackup(context, db).getOrThrow()
      assertEquals("用户药品", db.medicationDao().observeActiveMedications().first().single().name)
      repeat(5) { DatabaseSafetyBackup.createSnapshotBeforeRiskyAction(context, db, "snapshot_$it") }
      assertEquals(5, DatabaseSafetyBackup.listBackups(context).size)
      assertFalse(upgrade.exists())
    } finally {
      db.close()
    }
  }

  @Test fun editingAnAlreadyTakenDoseDoesNotScheduleItAgain() = runBlocking {
    val db = Room.inMemoryDatabaseBuilder(context, MedTraceDatabase::class.java).build()
    try {
      val repo = MedTraceRepository(db)
      val plan = MedicationSchedulePlan(timesOfDay = listOf("08:00"))
      val id = repo.addMedicationWithPlan("原名", "5 mg", 10.0, 10, 3.0, "片", plan = plan)
      val log = repo.allLogs.first().single()
      db.logDao().updateLogDetail(log.id, MedStatus.TAKEN, 42, "已服")
      repo.updateMedicationWithPlan(realMedication.copy(id = id), plan.copy(timesOfDay = listOf("08:00", "12:00")))
      val logs = repo.allLogs.first()
      assertEquals(2, logs.size)
      val done = logs.single { it.scheduledTimeOfDay == "08:00" }
      assertEquals(MedStatus.TAKEN, done.status)
      assertEquals("原名", done.medicationNameSnapshot)
      assertEquals(repo.activeSchedules.first().single { it.timeOfDay == "08:00" }.id, done.scheduleId)
      assertEquals("用户药品", repo.activeMedications.first().single().name)
    } finally {
      db.close()
    }
  }

  @Test fun syncUsesInstallScopedJsonAndHandlesMissingSnapshot() = runBlocking {
    DiagnosticLogger.init(context)
    val id = DiagnosticLogger.getInstallId()
    val base = "https://example.org/medtrace/sync/health/"
    var pushed = false
    val http = OkHttpClient.Builder().addInterceptor { chain ->
      val request = chain.request()
      val result = when (request.url.encodedPath) {
        "/medtrace/sync/health" -> {
          assertNull(request.header("Authorization"))
          "healthy"
        }
        "/medtrace/sync/push" -> {
          assertEquals("POST", request.method)
          assertEquals("Bearer demo", request.header("Authorization"))
          val body = request.body!!
          assertEquals("application/json; charset=utf-8", body.contentType().toString())
          val data = JSONObject(Buffer().apply { body.writeTo(this) }.readUtf8())
          assertEquals(id, data.getString("installId"))
          assertEquals(BuildConfig.VERSION_NAME, data.getString("appVersion"))
          assertEquals(6, data.getInt("schemaVersion"))
          assertTrue(data.getLong("clientTimeMillis") > 0)
          assertEquals(1, data.getJSONObject("archive").getJSONArray("logs").length())
          pushed = true
          """{"ok":true,"revision":3,"acceptedCount":1,"serverTimeMillis":123}"""
        }
        else -> {
          assertEquals("/medtrace/sync/pull", request.url.encodedPath)
          assertEquals("GET", request.method)
          assertEquals("Bearer demo", request.header("Authorization"))
          assertEquals("application/json", request.header("Accept"))
          assertEquals(id, request.url.queryParameter("installId"))
          if (pushed) """{"ok":true,"hasSnapshot":true,"revision":3,"serverTimeMillis":123,"archive":{"logs":[{}]}}"""
          else """{"ok":true,"hasSnapshot":false,"revision":0,"serverTimeMillis":123,"archive":null}"""
        }
      }
      Response.Builder().protocol(Protocol.HTTP_1_1).code(200).message("OK").request(request).body(result.toResponseBody()).build()
    }.build()
    val client = SelfHostedDataSyncClient(http)
    assertTrue(client.checkHealth(base, "") is ConnectionTestResult.Success)
    assertNull(client.pullChanges(base, "demo").getOrThrow().archive)
    val receipt = client.pushChanges(base, "demo", JSONObject("""{"logs":[{}]}""")).getOrThrow()
    assertEquals(3L, receipt.revision)
    assertEquals(1, receipt.acceptedCount)
    assertEquals(1, client.pullChanges(base, "demo").getOrThrow().archive!!.getJSONArray("logs").length())
  }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class MedicationWizardTest {
  @get:Rule val compose = createComposeRule()

  @Test fun oneTimeDoseHidesScheduleAndDeductsOnlyMatchedStock() {
    var recorded = false
    val med = MedicationEntity(id = 7, name = "用户药品", shortName = "用户", specification = "5 mg", remainingCount = 8.0)
    compose.setContent {
      MedicationWizardScreen(emptyList(), listOf(med), null, emptyList(), false, {},
        { _, _ -> fail() }, { _, spec, _, _, dose, _, _, id, deduct ->
          assertEquals(7L, id)
          assertEquals("5 mg", spec)
          assertEquals(0.75, dose, 0.0)
          assertTrue(deduct)
          recorded = true
        }, initialOneTime = true)
    }
    compose.onNodeWithText("记一次服药").assertExists()
    compose.onNodeWithText("用药疗程").assertDoesNotExist()
    compose.onNodeWithText("2. 服药计划").assertDoesNotExist()
    compose.onNodeWithText("药品名称", substring = true).performTextInput("用户药品")
    compose.onNodeWithText("单次剂量").performTextReplacement("3/4")
    compose.onNodeWithText("确认记录已服").performClick()
    compose.runOnIdle { assertTrue(recorded) }
  }

  @Test fun editingPlanCanReturnToStockAndSaveFraction() {
    var saved: MedicationSchedulePlan? = null
    val med = MedicationEntity(id = 1, name = "测试药", shortName = "测试", specification = "5 mg", remainingCount = 8.0)
    compose.setContent {
      MedicationWizardScreen(emptyList(), listOf(med), med, emptyList(), true, {},
        { entries, _ -> saved = entries.single().second }, { _, _, _, _, _, _, _, _, _ -> fail() })
    }
    compose.onNodeWithTag("wizard_stock_toggle").performScrollTo().performClick()
    compose.onNodeWithText("每盒数量").assertExists()
    compose.onNodeWithText("单次剂量").performScrollTo().performClick()
    compose.onNodeWithText("1/4 (0.25)").performClick()
    compose.onNodeWithText("保存").performClick()
    compose.runOnIdle { assertEquals(0.25, saved?.fixedDoseAmount) }
  }
}
