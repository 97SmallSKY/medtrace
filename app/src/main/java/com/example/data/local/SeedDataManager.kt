package com.example.data.local

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.room.withTransaction
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

internal val Context.appMetaDataStore by preferencesDataStore(name = "medtrace_meta")

object SeedDataManager {
  private val KEY_INITIALIZED = booleanPreferencesKey("sample_data_initialized_v2")
  private val KEY_IS_SAMPLE_ACTIVE = booleanPreferencesKey("sample_data_active_v2")
  private val KEY_DRUG_CATALOG_VERSION = intPreferencesKey("drug_catalog_seed_version")
  private const val CURRENT_CATALOG_VERSION = 2

  fun observeIsSampleActive(context: Context): Flow<Boolean> =
    context.appMetaDataStore.data.map { prefs -> prefs[KEY_IS_SAMPLE_ACTIVE] ?: false }

  private suspend fun ensureDrugCatalogUpToDate(context: Context, db: MedTraceDatabase) {
    val prefs = context.appMetaDataStore.data.first()
    val storedVer = prefs[KEY_DRUG_CATALOG_VERSION] ?: 0
    if (storedVer < CURRENT_CATALOG_VERSION || db.drugCatalogDao().count() == 0) {
      db.withTransaction {
        db.drugCatalogDao().deleteBuiltInDrugs()
        db.drugCatalogDao().insertAll(DrugCatalogSeed.items)
      }
      context.appMetaDataStore.edit {
        it[KEY_DRUG_CATALOG_VERSION] = CURRENT_CATALOG_VERSION
      }
    }
  }

  suspend fun seedIfFirstLaunch(context: Context, db: MedTraceDatabase) {
    // 本地常见药品词库始终确保升级并预置完成（保留用户自定义药品，不受示例档案清空影响）
    ensureDrugCatalogUpToDate(context, db)
    val prefs = context.appMetaDataStore.data.first()
    if (prefs[KEY_INITIALIZED] == true) return
    val seeded = db.withTransaction {
      val hasRecords = db.openHelper.readableDatabase.query(
        """SELECT EXISTS(SELECT 1 FROM medications) OR EXISTS(SELECT 1 FROM medical_visits)
          OR EXISTS(SELECT 1 FROM medication_logs) OR EXISTS(SELECT 1 FROM doctor_orders)
          OR EXISTS(SELECT 1 FROM checkup_records) OR EXISTS(SELECT 1 FROM vital_records)
          OR EXISTS(SELECT 1 FROM ai_consultations) OR EXISTS(SELECT 1 FROM ai_advice)
          OR EXISTS(SELECT 1 FROM hospital_history) OR EXISTS(SELECT 1 FROM drug_catalog WHERE isUserCustom = 1)"""
      ).use { it.moveToFirst() && it.getInt(0) != 0 }
      if (!hasRecords) populateSampleArchive(db)
      !hasRecords
    }
    context.appMetaDataStore.edit {
      it[KEY_INITIALIZED] = true
      it[KEY_IS_SAMPLE_ACTIVE] = seeded
    }
  }

  suspend fun restoreSampleArchive(context: Context, db: MedTraceDatabase) {
    DatabaseSafetyBackup.createSnapshotBeforeRiskyAction(context, db, "pre_sample_reset")
    ensureDrugCatalogUpToDate(context, db)
    db.withTransaction {
      clearRecords(db)
      populateSampleArchive(db)
    }
    context.appMetaDataStore.edit {
      it[KEY_INITIALIZED] = true
      it[KEY_IS_SAMPLE_ACTIVE] = true
    }
  }

  suspend fun clearAllData(context: Context, db: MedTraceDatabase) {
    DatabaseSafetyBackup.createSnapshotBeforeRiskyAction(context, db, "pre_sample_reset")
    db.withTransaction { clearRecords(db) }
    context.appMetaDataStore.edit {
      it[KEY_INITIALIZED] = true
      it[KEY_IS_SAMPLE_ACTIVE] = false
    }
  }

  private suspend fun clearRecords(db: MedTraceDatabase) {
    db.aiDao().deleteAllMessages()
    db.aiDao().deleteAllSessions()
    db.aiAdviceDao().deleteAll()
    db.visitDao().deleteAllImages()
    db.visitDao().deleteAllVisits()
    db.logDao().deleteAll()
    db.orderDao().deleteAll()
    db.checkupDao().deleteAll()
    db.scheduleDao().deleteAll()
    db.medicationDao().deleteAll()
    db.vitalDao().deleteAll()
    db.hospitalHistoryDao().deleteAll()
  }

  private suspend fun populateSampleArchive(db: MedTraceDatabase) {
    db.withTransaction {
      val amlodipineId =
        db.medicationDao()
          .insert(
            MedicationEntity(
              name = "苯磺酸氨氯地平片",
              shortName = "氨氯地平",
              specification = "5 mg",
              formType = MedFormType.TABLET,
              remainingCount = 6.0,
              packSize = 14,
              lowStockThreshold = 10.0,
              dailyDosage = 1.0,
              unit = "片",
              dosageNote = "口服",
              reminderEnabled = true,
            )
          )
      val metforminId =
        db.medicationDao()
          .insert(
            MedicationEntity(
              name = "二甲双胍缓释片",
              shortName = "二甲双胍",
              specification = "0.5 g",
              formType = MedFormType.TABLET,
              remainingCount = 32.0,
              packSize = 30,
              lowStockThreshold = 10.0,
              dailyDosage = 1.0,
              unit = "片",
              dosageNote = "随晚餐服用",
              reminderEnabled = true,
            )
          )
      val atorvastatinId =
        db.medicationDao()
          .insert(
            MedicationEntity(
              name = "阿托伐他汀钙片",
              shortName = "阿托伐他汀",
              specification = "20 mg",
              formType = MedFormType.TABLET,
              remainingCount = 24.5,
              packSize = 7,
              lowStockThreshold = 10.0,
              dailyDosage = 0.5,
              unit = "片",
              dosageNote = "睡前口服",
              reminderEnabled = true,
            )
          )

      val sAmlodipine =
        db.scheduleDao()
          .insert(
            MedicationScheduleEntity(
              medicationId = amlodipineId,
              timeOfDay = "08:00",
              doseAmount = 1.0,
              mealNote = "口服",
            )
          )
      val sMetformin =
        db.scheduleDao()
          .insert(
            MedicationScheduleEntity(
              medicationId = metforminId,
              timeOfDay = "20:00",
              doseAmount = 1.0,
              mealNote = "随晚餐服用",
            )
          )
      val sAtorvastatin =
        db.scheduleDao()
          .insert(
            MedicationScheduleEntity(
              medicationId = atorvastatinId,
              timeOfDay = "20:00",
              doseAmount = 0.5,
              mealNote = "睡前口服",
            )
          )

      val logs = mutableListOf<MedicationLogEntity>()
      for (offset in -29..-1) {
        val date = DateUtils.offsetDaysIso(offset)
        val amlodipineStatus =
          when (offset) {
            -21 -> MedStatus.DELAYED
            -14 -> MedStatus.MISSED
            else -> MedStatus.TAKEN
          }
        val metforminStatus =
          when (offset) {
            -10 -> MedStatus.DELAYED
            else -> MedStatus.TAKEN
          }
        val atorvastatinStatus =
          when (offset) {
            -24 -> MedStatus.SKIPPED
            -1 -> MedStatus.MISSED
            else -> MedStatus.TAKEN
          }

        logs.add(
          MedicationLogEntity(
            scheduleId = sAmlodipine,
            medicationId = amlodipineId,
            medicationNameSnapshot = "苯磺酸氨氯地平片",
            shortNameSnapshot = "氨氯地平",
            specSnapshot = "5 mg",
            doseNoteSnapshot = "口服",
            doseAmount = 1.0,
            scheduledDate = date,
            scheduledTimeOfDay = "08:00",
            scheduledAt = DateUtils.epochForDateAndTime(offset, "08:00"),
            status = amlodipineStatus,
            actualTakenAt =
              if (amlodipineStatus == MedStatus.TAKEN || amlodipineStatus == MedStatus.DELAYED) {
                DateUtils.epochForDateAndTime(offset, if (amlodipineStatus == MedStatus.DELAYED) "09:15" else "08:04")
              } else null,
          )
        )
        logs.add(
          MedicationLogEntity(
            scheduleId = sMetformin,
            medicationId = metforminId,
            medicationNameSnapshot = "二甲双胍缓释片",
            shortNameSnapshot = "二甲双胍",
            specSnapshot = "0.5 g",
            doseNoteSnapshot = "随晚餐服用",
            doseAmount = 1.0,
            scheduledDate = date,
            scheduledTimeOfDay = "20:00",
            scheduledAt = DateUtils.epochForDateAndTime(offset, "20:00"),
            status = metforminStatus,
            actualTakenAt =
              if (metforminStatus == MedStatus.TAKEN || metforminStatus == MedStatus.DELAYED) {
                DateUtils.epochForDateAndTime(offset, if (metforminStatus == MedStatus.DELAYED) "21:10" else "20:06")
              } else null,
          )
        )
        logs.add(
          MedicationLogEntity(
            scheduleId = sAtorvastatin,
            medicationId = atorvastatinId,
            medicationNameSnapshot = "阿托伐他汀钙片",
            shortNameSnapshot = "阿托伐他汀",
            specSnapshot = "20 mg",
            doseNoteSnapshot = "睡前口服",
            doseAmount = 0.5,
            scheduledDate = date,
            scheduledTimeOfDay = "20:00",
            scheduledAt = DateUtils.epochForDateAndTime(offset, "20:00"),
            status = atorvastatinStatus,
            actualTakenAt =
              if (atorvastatinStatus == MedStatus.TAKEN) {
                DateUtils.epochForDateAndTime(offset, "20:08")
              } else null,
          )
        )
      }

      val today = DateUtils.todayIso()
      logs.add(
        MedicationLogEntity(
          scheduleId = sAmlodipine,
          medicationId = amlodipineId,
          medicationNameSnapshot = "苯磺酸氨氯地平片",
          shortNameSnapshot = "氨氯地平",
          specSnapshot = "5 mg",
          doseNoteSnapshot = "口服",
          doseAmount = 1.0,
          scheduledDate = today,
          scheduledTimeOfDay = "08:00",
          scheduledAt = DateUtils.epochForDateAndTime(0, "08:00"),
          status = MedStatus.PENDING,
        )
      )
      logs.add(
        MedicationLogEntity(
          scheduleId = sMetformin,
          medicationId = metforminId,
          medicationNameSnapshot = "二甲双胍缓释片",
          shortNameSnapshot = "二甲双胍",
          specSnapshot = "0.5 g",
          doseNoteSnapshot = "随晚餐服用",
          doseAmount = 1.0,
          scheduledDate = today,
          scheduledTimeOfDay = "20:00",
          scheduledAt = DateUtils.epochForDateAndTime(0, "20:00"),
          status = MedStatus.PENDING,
        )
      )
      logs.add(
        MedicationLogEntity(
          scheduleId = sAtorvastatin,
          medicationId = atorvastatinId,
          medicationNameSnapshot = "阿托伐他汀钙片",
          shortNameSnapshot = "阿托伐他汀",
          specSnapshot = "20 mg",
          doseNoteSnapshot = "睡前口服",
          doseAmount = 0.5,
          scheduledDate = today,
          scheduledTimeOfDay = "20:00",
          scheduledAt = DateUtils.epochForDateAndTime(0, "20:00"),
          status = MedStatus.PENDING,
        )
      )
      db.logDao().insertAll(logs)

      // Hospital history seed
      db.hospitalHistoryDao().upsert(HospitalHistoryEntity("市人民医院", usageCount = 3))
      db.hospitalHistoryDao().upsert(HospitalHistoryEntity("市人民医院体检中心", usageCount = 1))

      // Medical visits
      val visitId =
        db.visitDao()
          .insert(
            MedicalVisitEntity(
              visitTime = DateUtils.epochForDateAndTime(-2, "09:30"),
              hospital = "市人民医院",
              department = "心血管内科",
              diagnosis = "原发性高血压、2 型糖尿病",
              doctorAdvice = "继续服用氨氯地平片 5 mg，每日 1 次；阿托伐他汀 20 mg 减为每晚 0.5 片。记录晨间血压，复查血常规。",
              aiRawSummary = "血压 132/82 mmHg，心率 72 次/分，建议继续原方案并监测晨间血压。",
              isAiExtracted = true,
            )
          )

      // 医嘱与问诊记录（不再作为今日定时闹钟提醒）
      db.orderDao()
        .insert(
          DoctorOrderEntity(
            visitId = visitId,
            title = "降脂方案调整与晨间血压观察",
            detail = "医生建议低脂饮食、每周监测空腹血糖 2 次；阿托伐他汀 20mg 改为睡前半片，若出现肌肉酸痛随时复诊。",
            hospital = "市人民医院",
            department = "心血管内科",
            recordedAt = DateUtils.epochForDateAndTime(-2, "10:05"),
          )
        )

      // Checkups (still appear in Today reminders)
      db.checkupDao()
        .insertAll(
          listOf(
            CheckupRecordEntity(
              visitId = visitId,
              title = "复查血常规",
              hospital = "市人民医院",
              location = "门诊楼 2 层检验科",
              scheduledDate = today,
              scheduledTime = "12:30",
              scheduledAt = DateUtils.epochForDateAndTime(0, "12:30"),
              status = CheckupStatus.UPCOMING,
              reminderEnabled = true,
            ),
            CheckupRecordEntity(
              title = "年度健康体检",
              hospital = "市人民医院体检中心",
              location = "体检中心 3 楼",
              scheduledDate = DateUtils.offsetDaysIso(4),
              scheduledTime = "08:30",
              scheduledAt = DateUtils.epochForDateAndTime(4, "08:30"),
              status = CheckupStatus.UPCOMING,
              reminderEnabled = true,
            ),
          )
        )

      // Vital records
      val bpValues =
        listOf(
          139, 136, 137, 135, 132, 134, 136, 131, 133, 132, 130, 131, 129, 132, 133,
          129, 128, 130, 128, 126, 129, 127, 130, 128, 126, 128, 125, 124, 126, 124,
        )
      val glucoseValues =
        listOf(
          6.8f, 6.6f, 6.7f, 6.5f, 6.4f, 6.6f, 6.3f, 6.2f, 6.4f, 6.1f, 6.0f, 6.2f, 5.9f, 6.1f, 5.8f,
        )
      val vitals = mutableListOf<VitalRecordEntity>()
      bpValues.forEachIndexed { idx, sys ->
        vitals.add(
          VitalRecordEntity(
            type = VitalType.BLOOD_PRESSURE,
            measuredAt = DateUtils.epochForDateAndTime(idx - 29, "08:15"),
            primaryValue = sys.toFloat(),
            secondaryValue = (sys - 52).toFloat(),
            heartRate = 70 + (idx % 5),
          )
        )
      }
      glucoseValues.forEachIndexed { idx, mmol ->
        vitals.add(
          VitalRecordEntity(
            type = VitalType.BLOOD_GLUCOSE,
            measuredAt = DateUtils.epochForDateAndTime((idx * 2) - 28, "07:20"),
            primaryValue = mmol,
            note = "空腹血糖",
          )
        )
      }
      db.vitalDao().insertAll(vitals)

      // Pre-seed 1 multi-line AI advice event so collapse/expand & detail editing can be verified immediately
      db.aiAdviceDao()
        .insert(
          AiAdviceEntity(
            questionSummary = "近期血压波动与阿托伐他汀减量后的复查建议",
            adviceBody =
              "1. 血压控制趋势良好：近 30 天晨间收缩压从 139 mmHg 稳步回落至 124 mmHg 左右，建议继续保持每日固定时间静坐 5 分钟后测压并记录。\n" +
                "2. 用药依从性提醒：氨氯地平与阿托伐他汀偶有延迟或漏服，建议将睡前服药与刷牙习惯绑定；氨氯地平余量已低于阈值，请于 3 天内续方补药。\n" +
                "3. 复查与警惕信号：阿托伐他汀减量至每晚半片后，建议 6-8 周复查血脂四项与肝功能（AST/ALT），如出现持续性肌肉酸痛、乏力或深色尿液请及时就医。\n" +
                "4. 饮食与作息：坚持低盐低脂饮食（每日食盐 ≤ 5g），晚餐后适度快走 20-30 分钟有助于进一步平稳空腹血糖。",
            sourceLabel = "AI 问诊 · 近30天总结",
            createdAt = DateUtils.epochForDateAndTime(-1, "21:15"),
          )
        )
    }
  }
}
