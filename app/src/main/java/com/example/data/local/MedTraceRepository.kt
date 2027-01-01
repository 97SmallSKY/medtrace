package com.example.data.local

import androidx.room.withTransaction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

internal fun replacedScheduleIds(schedules: List<MedicationScheduleEntity>): Set<Long> =
  schedules.mapTo(mutableSetOf()) { it.id }

data class CheckInUndo(
  val logId: Long,
  val previous: MedicationLogEntity?,
  val medicationId: Long?,
  val stockDelta: Double,
)

class MedTraceRepository(
  private val db: MedTraceDatabase,
  private val onLowStock: (MedicationEntity) -> Unit = {},
) {
  private inner class DoseChanges {
    val notifications = mutableListOf<MedicationEntity>()

    suspend fun adjustStock(id: Long, delta: Double): Double {
      val dao = db.medicationDao()
      val before = dao.getMedicationById(id)!!.remainingCount
      dao.adjustStock(id, delta)
      val med = dao.getMedicationById(id)!!
      if (med.remainingCount < before && med.isActive && !med.isDeleted &&
        med.restockReminderEnabled && med.remainingCount <= med.lowStockThreshold
      ) {
        notifications.add(med)
      }
      return med.remainingCount - before
    }
  }

  // 同一批次可多次扣减同一种药。每次保留扣减后的余量，事务成功后再发通知。
  private suspend fun <T> doseTransaction(block: suspend DoseChanges.() -> T): T {
    val changes = DoseChanges()
    val result = db.withTransaction { changes.block() }
    changes.notifications.forEach(onLowStock)
    return result
  }

  suspend fun setRestockReminder(id: Long, enabled: Boolean) =
    db.medicationDao().setRestockReminder(id, enabled)

  suspend fun undoCheckIn(changes: List<CheckInUndo>) {
    db.withTransaction {
      changes.forEach { change ->
        val old = change.previous
        if (old == null) db.logDao().deleteInsertedCheckIn(change.logId)
        else db.logDao().updateLogDetail(old.id, old.status, old.actualTakenAt, old.note)
        if (change.stockDelta != 0.0) {
          db.medicationDao().adjustStock(change.medicationId!!, -change.stockDelta)
        }
      }
    }
  }

  val activeMedications: Flow<List<MedicationEntity>> =
    db.medicationDao().observeActiveMedications()
  val stoppedMedications: Flow<List<MedicationEntity>> = db.medicationDao().observeStoppedMedications()
  val allMedicationsIncludingDeleted: Flow<List<MedicationEntity>> =
    db.medicationDao().observeAllMedicationsIncludingDeleted()
  val activeSchedules: Flow<List<MedicationScheduleEntity>> =
    db.scheduleDao().observeActiveSchedules()

  val allLogs: Flow<List<MedicationLogEntity>> = db.logDao().observeAllLogs()
  val allVisits: Flow<List<MedicalVisitEntity>> = db.visitDao().observeAllVisits()
  val allImages: Flow<List<MedicalImageEntity>> = db.visitDao().observeAllImages()
  val allDoctorOrders: Flow<List<DoctorOrderEntity>> = db.orderDao().observeAllOrders()
  val allCheckups: Flow<List<CheckupRecordEntity>> = db.checkupDao().observeAllCheckups()
  val allAiAdvice: Flow<List<AiAdviceEntity>> = db.aiAdviceDao().observeAllAdvice()
  val recentHospitals: Flow<List<HospitalHistoryEntity>> =
    db.hospitalHistoryDao().observeRecentHospitals()
  val drugCatalog: Flow<List<DrugCatalogEntity>> = db.drugCatalogDao().observeAllDrugs()

  fun observeLogsBetween(startDate: String, endDate: String): Flow<List<MedicationLogEntity>> =
    db.logDao().observeLogsBetween(startDate, endDate)

  fun observeLogsByDate(date: String): Flow<List<MedicationLogEntity>> =
    db.logDao().observeLogsByDate(date)

  fun observeCheckupsByDate(date: String): Flow<List<CheckupRecordEntity>> =
    db.checkupDao().observeCheckupsByDate(date)

  fun observeVitals(type: String): Flow<List<VitalRecordEntity>> =
    db.vitalDao().observeVitalsByType(type)

  suspend fun deleteMedicationLog(id: Long) = db.logDao().deleteById(id)

  suspend fun deleteSingleDayMedicationDose(
    existingLogId: Long?,
    scheduleId: Long?,
    medicationId: Long?,
    medicationName: String,
    shortName: String,
    spec: String,
    doseNote: String,
    doseAmount: Double,
    scheduledDate: String,
    scheduledTimeOfDay: String,
    restoreStock: Boolean,
  ) = withContext(Dispatchers.IO) {
    db.withTransaction {
      val existing = existingLogId?.takeIf { it > 0L }?.let { db.logDao().getLogById(it) }
        ?: scheduleId?.let { db.logDao().findByScheduleAndDate(it, scheduledDate) }
      val wasConsumed = existing != null && (existing.status == MedStatus.TAKEN ||
        (existing.status == MedStatus.DELAYED && existing.actualTakenAt != null))

      if (scheduleId == null) {
        if (restoreStock && wasConsumed && existing?.medicationId != null) {
          db.medicationDao().adjustStock(existing.medicationId, existing.doseAmount)
        }
        if (existing != null) db.logDao().deleteById(existing.id)
        return@withTransaction
      }

      // 保留计划和日期的对应关系，避免今日页再次生成同一任务。
      if (existing != null) {
        db.logDao().updateLogDetail(existing.id, MedStatus.DELETED, null, "")
      } else {
        db.logDao().insert(
          MedicationLogEntity(
            scheduleId = scheduleId,
            medicationId = medicationId,
            medicationNameSnapshot = medicationName,
            shortNameSnapshot = shortName,
            specSnapshot = spec,
            doseNoteSnapshot = doseNote,
            doseAmount = doseAmount,
            scheduledDate = scheduledDate,
            scheduledTimeOfDay = scheduledTimeOfDay,
            scheduledAt = DateUtils.epochForIsoAndTime(scheduledDate, scheduledTimeOfDay),
            status = MedStatus.DELETED,
            actualTakenAt = null,
          )
        )
      }
      val targetMedId = existing?.medicationId ?: medicationId
      if (restoreStock && wasConsumed && targetMedId != null) {
        db.medicationDao().adjustStock(targetMedId, existing?.doseAmount ?: doseAmount)
      }
    }
  }

  suspend fun recordHospitalUsed(
    rawName: String,
    address: String = "",
    latitude: Double? = null,
    longitude: Double? = null,
  ) {
    val clean = rawName.trim()
    if (clean.isEmpty()) return
    val existing = db.hospitalHistoryDao().findByName(clean)
    db.hospitalHistoryDao()
      .upsert(
        HospitalHistoryEntity(
          name = clean,
          address = address.ifBlank { existing?.address.orEmpty() },
          latitude = latitude ?: existing?.latitude,
          longitude = longitude ?: existing?.longitude,
          usageCount = (existing?.usageCount ?: 0) + 1,
          lastUsedAt = System.currentTimeMillis(),
        )
      )
  }

  /**
   * 原子更新或补录服药日志（支持历史日期、自定义实际服药时间、备注以及可选「同步更新库存」开关）。
   */
  suspend fun upsertMedicationLogStatus(
    existingLogId: Long?,
    scheduleId: Long?,
    medicationId: Long?,
    medicationName: String,
    shortName: String,
    spec: String,
    doseNote: String,
    doseAmount: Double,
    scheduledDate: String,
    scheduledTimeOfDay: String,
    newStatus: String,
    actualTimeOfDay: String? = null,
    note: String = "",
    syncStock: Boolean = true,
  ) =
    withContext(Dispatchers.IO) {
      doseTransaction {
        val newConsumed = newStatus == MedStatus.TAKEN || newStatus == MedStatus.DELAYED
        val actualAt =
          if (newConsumed) {
            DateUtils.epochForIsoAndTime(
              scheduledDate,
              actualTimeOfDay?.takeIf { it.isNotBlank() } ?: scheduledTimeOfDay,
            )
          } else null

        val existing =
          existingLogId?.takeIf { it > 0L }?.let { db.logDao().getLogById(it) }
            ?: scheduleId?.let { db.logDao().findByScheduleAndDate(it, scheduledDate) }

        val oldConsumed =
          existing?.let {
            it.status == MedStatus.TAKEN || (it.status == MedStatus.DELAYED && it.actualTakenAt != null)
          } ?: false

        val logId = if (existing != null) {
          db.logDao().updateLogDetail(existing.id, newStatus, actualAt, note.trim())
          existing.id
        } else {
          db.logDao()
            .insert(
              MedicationLogEntity(
                scheduleId = scheduleId,
                medicationId = medicationId,
                medicationNameSnapshot = medicationName,
                shortNameSnapshot = shortName,
                specSnapshot = spec,
                doseNoteSnapshot = doseNote,
                doseAmount = doseAmount,
                scheduledDate = scheduledDate,
                scheduledTimeOfDay = scheduledTimeOfDay,
                scheduledAt = DateUtils.epochForIsoAndTime(scheduledDate, scheduledTimeOfDay),
                status = newStatus,
                actualTakenAt = actualAt,
                note = note.trim(),
              )
            )
        }

        val stockDelta = if (syncStock && medicationId != null && oldConsumed != newConsumed) {
          adjustStock(medicationId, if (newConsumed) -doseAmount else doseAmount)
        } else 0.0
        CheckInUndo(logId, existing, medicationId, stockDelta)
      }
    }

  suspend fun setCheckupStatus(checkupId: Long, newStatus: String) =
    withContext(Dispatchers.IO) {
      db.checkupDao().updateStatus(checkupId, newStatus)
    }

  suspend fun confirmAllForDate(
    items: List<Pair<MedicationLogEntity, Boolean>>, // (log, isVirtual)
    checkupIds: List<Long> = emptyList(),
    syncStock: Boolean = true,
  ) =
    withContext(Dispatchers.IO) {
      doseTransaction {
        val now = System.currentTimeMillis()
        val changes = items.mapNotNull { (item, isVirtual) ->
          val current = if (isVirtual) {
            item.scheduleId?.let { db.logDao().findByScheduleAndDate(it, item.scheduledDate) }
          } else db.logDao().getLogById(item.id) ?: return@mapNotNull null
          val log = current ?: item
          if (current != null && !current.isPendingDose) return@mapNotNull null
          val id = if (current == null) {
            db.logDao().insert(log.copy(id = 0, status = MedStatus.TAKEN, actualTakenAt = now))
          } else {
            db.logDao().updateLogDetail(log.id, MedStatus.TAKEN, now, log.note)
            log.id
          }
          val delta = if (syncStock && log.medicationId != null) adjustStock(log.medicationId, -log.doseAmount) else 0.0
          CheckInUndo(id, current, log.medicationId, delta)
        }
        checkupIds.forEach { id -> db.checkupDao().updateStatus(id, CheckupStatus.DONE) }
        changes
      }
    }

  suspend fun adjustMedicationStock(medicationId: Long, delta: Double) =
    withContext(Dispatchers.IO) {
      db.medicationDao().adjustStock(medicationId, delta)
    }

  suspend fun updateMedication(medication: MedicationEntity) =
    withContext(Dispatchers.IO) {
      db.medicationDao().update(medication.copy(updatedAt = System.currentTimeMillis()))
    }

  suspend fun softDeleteMedication(medicationId: Long) =
    withContext(Dispatchers.IO) {
      db.withTransaction {
        db.scheduleDao().pauseByMedication(medicationId)
        db.medicationDao().softDeleteMedication(medicationId)
        db.logDao().deletePendingLogsForMedicationOnDate(medicationId, DateUtils.todayIso())
      }
    }

  suspend fun stopMedicationPlan(medicationId: Long) = softDeleteMedication(medicationId)

  suspend fun reactivateMedicationPlan(medicationId: Long) = withContext(Dispatchers.IO) {
    db.withTransaction {
      db.medicationDao().reactivateMedication(medicationId)
      if (db.scheduleDao().countNonDeletedByMedication(medicationId) > 0) {
        db.scheduleDao().reactivateByMedication(medicationId)
      } else {
        // v1.4 停用药品时会把全部计划标为已删除。
        db.scheduleDao().reviveDeletedByMedication(medicationId)
      }
      val med = db.medicationDao().getMedicationById(medicationId) ?: return@withTransaction
      val today = DateUtils.todayIso()
      db.scheduleDao().getSchedulesByMedication(medicationId).forEach { schedule ->
        if (db.logDao().findByScheduleAndDate(schedule.id, today) == null) {
          insertPendingDoseForDate(med, schedule, today)
        }
      }
    }
  }

  suspend fun hardDeleteMedication(medicationId: Long, deleteHistoryLogs: Boolean) = withContext(Dispatchers.IO) {
    db.withTransaction {
      if (deleteHistoryLogs) db.logDao().deleteByMedicationId(medicationId)
      db.scheduleDao().hardDeleteByMedication(medicationId)
      db.medicationDao().hardDeleteMedication(medicationId)
    }
  }

  private suspend fun insertPendingDoseForDate(
    medication: MedicationEntity,
    schedule: MedicationScheduleEntity,
    date: String,
  ) {
    val dose = ScheduleDoseResolver.resolveDoseForDate(schedule, date) ?: return
    db.logDao().insert(
      MedicationLogEntity(
        scheduleId = schedule.id,
        medicationId = medication.id,
        medicationNameSnapshot = medication.name,
        shortNameSnapshot = medication.shortName,
        specSnapshot = medication.specification,
        doseNoteSnapshot = schedule.mealNote,
        doseAmount = dose,
        scheduledDate = date,
        scheduledTimeOfDay = schedule.timeOfDay,
        scheduledAt = DateUtils.epochForIsoAndTime(date, schedule.timeOfDay),
        status = MedStatus.PENDING,
      )
    )
  }

  suspend fun addMedicationWithPlan(
    name: String,
    spec: String,
    remaining: Double,
    packSize: Int,
    lowThreshold: Double,
    unit: String,
    formType: String = MedFormType.TABLET,
    plan: MedicationSchedulePlan,
  ): Long {
    val med = MedicationEntity(
      name = name, shortName = if (name.length > 5) name.take(4) else name,
      specification = spec, formType = formType, unit = unit.ifBlank { "片" },
      remainingCount = remaining.coerceAtLeast(0.0), packSize = packSize.coerceAtLeast(1),
      lowStockThreshold = lowThreshold.coerceAtLeast(0.1),
    )
    return addMedicationsWithPlan(listOf(med to plan), "").single()
  }

  suspend fun addMedicationsWithPlan(
    entries: List<Pair<MedicationEntity, MedicationSchedulePlan>>,
    groupName: String,
  ): List<Long> = db.withTransaction {
    val groupId = if (entries.size > 1) java.util.UUID.randomUUID().toString() else ""
    val nameForGroup = if (entries.size > 1) groupName.trim().ifBlank { "同服药组" } else ""
    val todayIso = DateUtils.todayIso()
    entries.map { (draft, plan) ->
      val name = draft.name
      val spec = draft.specification
      val medication = draft.copy(
        dailyDosage = ScheduleDoseResolver.computeAverageDailyDose(plan.toEntities(0L)).coerceAtLeast(0.01),
        dosageNote = plan.mealNote.trim().ifBlank { "口服" },
      )
      val medId = db.medicationDao().insert(medication)
      plan.toEntities(medicationId = medId).forEach { schedule ->
        val scheduleId = db.scheduleDao().insert(schedule.copy(groupId = groupId, groupName = nameForGroup))
        insertPendingDoseForDate(medication.copy(id = medId), schedule.copy(id = scheduleId), todayIso)
      }

      if (db.drugCatalogDao().findExact(name, spec) == null) {
        db.drugCatalogDao()
          .insert(
            DrugCatalogEntity(
              genericName = name,
              specification = spec,
              formType = medication.formType,
              packSize = medication.packSize,
              unit = medication.unit,
              defaultDailyDosage = medication.dailyDosage,
              defaultMealNote = medication.dosageNote,
              isUserCustom = true,
              searchKeywords = "$name $spec 自定义",
              specsSpecPackList = "$spec|${medication.packSize}",
              category = "自定义常用",
            )
          )
      }
      medId
    }
  }

  /**
   * 一次性 / 临时服药记录：不生成定时计划，直接写入当日已服记录，可选同步扣减同名在服药品库存。
   */
  suspend fun recordOneTimeMedicationLog(
    name: String,
    spec: String,
    unit: String,
    formType: String,
    doseAmount: Double,
    takenTimeOfDay: String,
    note: String,
    linkedMedicationId: Long?,
    syncStock: Boolean,
  ) =
    withContext(Dispatchers.IO) {
      doseTransaction {
        val cleanName = name.trim()
        val shortName = if (cleanName.length > 5) cleanName.take(4) else cleanName
        val safeSpec = spec.trim().ifBlank { "常规规格" }
        val safeUnit = MedicationEnums.normalizeUnitForForm(formType, unit)
        val safeDose = doseAmount.coerceAtLeast(0.01)
        val todayIso = DateUtils.todayIso()
        val safeTime = takenTimeOfDay.trim().ifBlank { DateUtils.formatTime(System.currentTimeMillis()) }
        val actualAt = DateUtils.epochForIsoAndTime(todayIso, safeTime)

        db.logDao()
          .insert(
            MedicationLogEntity(
              scheduleId = null,
              medicationId = linkedMedicationId,
              medicationNameSnapshot = cleanName,
              shortNameSnapshot = shortName,
              specSnapshot = safeSpec,
              doseNoteSnapshot = "临时服药",
              doseAmount = safeDose,
              scheduledDate = todayIso,
              scheduledTimeOfDay = safeTime,
              scheduledAt = actualAt,
              status = MedStatus.TAKEN,
              actualTakenAt = actualAt,
              note = note.trim(),
            )
          )

        if (syncStock && linkedMedicationId != null) {
          adjustStock(linkedMedicationId, -safeDose)
        }

        if (db.drugCatalogDao().findExact(cleanName, safeSpec) == null) {
          db.drugCatalogDao()
            .insert(
              DrugCatalogEntity(
                genericName = cleanName,
                specification = safeSpec,
                formType = formType,
                packSize = 10,
                unit = safeUnit,
                defaultDailyDosage = safeDose,
                defaultMealNote = "口服",
                isUserCustom = true,
                searchKeywords = "$cleanName $safeSpec 自定义",
                specsSpecPackList = "$safeSpec|10",
                category = "自定义常用",
              )
            )
        }
      }
    }

  /**
   * 锁屏响铃界面点击「已服」：直接落库为 TAKEN 并同步扣减库存。
   */
  suspend fun markAlarmDoseTaken(
    scheduleId: Long,
    scheduledDate: String,
    doseAmount: Double,
  ) =
    withContext(Dispatchers.IO) {
      doseTransaction {
        val schedule = db.scheduleDao().getScheduleById(scheduleId) ?: return@doseTransaction
        val med = db.medicationDao().getMedicationById(schedule.medicationId) ?: return@doseTransaction
        val existing = db.logDao().findByScheduleAndDate(scheduleId, scheduledDate)
        if (existing?.status == MedStatus.DELETED) return@doseTransaction
        val alreadyConsumed =
          existing?.let {
            it.status == MedStatus.TAKEN || (it.status == MedStatus.DELAYED && it.actualTakenAt != null)
          } ?: false
        val now = System.currentTimeMillis()
        val effectiveDose = doseAmount.coerceAtLeast(0.01)

        if (existing != null) {
          db.logDao().updateLogDetail(existing.id, MedStatus.TAKEN, now, existing.note)
        } else {
          db.logDao()
            .insert(
              MedicationLogEntity(
                scheduleId = schedule.id,
                medicationId = med.id,
                medicationNameSnapshot = med.name,
                shortNameSnapshot = med.shortName,
                specSnapshot = med.specification,
                doseNoteSnapshot = schedule.mealNote,
                doseAmount = effectiveDose,
                scheduledDate = scheduledDate,
                scheduledTimeOfDay = schedule.timeOfDay,
                scheduledAt = DateUtils.epochForIsoAndTime(scheduledDate, schedule.timeOfDay),
                status = MedStatus.TAKEN,
                actualTakenAt = now,
                note = "闹钟确认已服",
              )
            )
        }
        if (!alreadyConsumed) {
          adjustStock(med.id, -effectiveDose)
        }
      }
    }

  /**
   * 锁屏响铃界面点击「推迟 15 分钟」：保持待服，续响后确认已服才扣库存。
   */
  suspend fun markAlarmDoseSnoozed(
    scheduleId: Long,
    scheduledDate: String,
    doseAmount: Double,
    snoozeAtMillis: Long = System.currentTimeMillis() + 15 * 60_000L,
  ) =
    withContext(Dispatchers.IO) {
      db.withTransaction {
        val schedule = db.scheduleDao().getScheduleById(scheduleId) ?: return@withTransaction
        val med = db.medicationDao().getMedicationById(schedule.medicationId) ?: return@withTransaction
        val existing = db.logDao().findByScheduleAndDate(scheduleId, scheduledDate)
        val note = "已推迟至 ${DateUtils.formatTime(snoozeAtMillis)} 再响"
        if (existing != null) {
          if (existing.isPendingDose) {
            db.logDao().updateLogDetail(existing.id, MedStatus.PENDING, null, note)
          }
        } else {
          db.logDao()
            .insert(
              MedicationLogEntity(
                scheduleId = schedule.id,
                medicationId = med.id,
                medicationNameSnapshot = med.name,
                shortNameSnapshot = med.shortName,
                specSnapshot = med.specification,
                doseNoteSnapshot = schedule.mealNote,
                doseAmount = doseAmount.coerceAtLeast(0.01),
                scheduledDate = scheduledDate,
                scheduledTimeOfDay = schedule.timeOfDay,
                scheduledAt = DateUtils.epochForIsoAndTime(scheduledDate, schedule.timeOfDay),
                status = MedStatus.PENDING,
                actualTakenAt = null,
                note = note,
              )
            )
        }
      }
    }

  suspend fun updateMedicationWithPlan(
    medication: MedicationEntity,
    plan: MedicationSchedulePlan,
  ): Set<Long> =
    withContext(Dispatchers.IO) {
      db.withTransaction {
        val todayIso = DateUtils.todayIso()
        val safeNote = plan.mealNote.trim().ifBlank { "口服" }
        val oldSchedules = db.scheduleDao().getSchedulesByMedication(medication.id)
        val oldIds = replacedScheduleIds(oldSchedules)
        val group = oldSchedules.firstOrNull { it.groupId.isNotBlank() }
        // 1. Soft-delete existing schedules (never cascades to medication_logs)
        db.scheduleDao().softDeleteByMedication(medication.id)
        // 2. Remove only uncompleted PENDING logs for today so completed history is untouched
        db.logDao().deletePendingLogsForMedicationOnDate(medication.id, todayIso)

        val newEntities = plan.toEntities(medicationId = medication.id).map {
          it.copy(groupId = group?.groupId.orEmpty(), groupName = group?.groupName.orEmpty())
        }
        val avgDaily = ScheduleDoseResolver.computeAverageDailyDose(newEntities).coerceAtLeast(0.01)

        db.medicationDao()
          .update(
            medication.copy(
              dailyDosage = avgDaily,
              dosageNote = safeNote,
              updatedAt = System.currentTimeMillis(),
            )
          )

        // 同一时间已打卡时，保留打卡快照，只关联新计划，避免再次响铃。
        newEntities.forEach { schedule ->
          val scheduleId = db.scheduleDao().insert(schedule)
          val linked = db.openHelper.writableDatabase.compileStatement(
            """UPDATE medication_logs SET scheduleId = ? WHERE medicationId = ?
              AND scheduledDate = ? AND scheduledTimeOfDay = ? AND scheduleId IS NOT NULL"""
          ).use { statement ->
            statement.bindLong(1, scheduleId)
            statement.bindLong(2, medication.id)
            statement.bindString(3, todayIso)
            statement.bindString(4, schedule.timeOfDay)
            statement.executeUpdateDelete()
          }
          if (linked == 0) insertPendingDoseForDate(medication, schedule.copy(id = scheduleId), todayIso)
        }
        oldIds
      }
    }

  suspend fun addDoctorOrderNote(
    title: String,
    detail: String,
    hospital: String,
    department: String,
    audioLocalPath: String?,
    audioDurationSec: Int,
    linkedMedicationIds: String = "",
  ) =
    withContext(Dispatchers.IO) {
      db.withTransaction {
        db.orderDao()
          .insert(
            DoctorOrderEntity(
              title = title,
              detail = detail,
              hospital = hospital.trim(),
              department = department.trim(),
              recordedAt = System.currentTimeMillis(),
              audioLocalPath = audioLocalPath,
              audioDurationSec = audioDurationSec,
              linkedMedicationIds = linkedMedicationIds,
            )
          )
        recordHospitalUsed(hospital)
      }
    }

  suspend fun addCheckup(
    title: String,
    hospital: String,
    location: String,
    scheduledDate: String,
    scheduledTime: String,
    reminderEnabled: Boolean = true,
    reminderLeadMinutes: Int = 0,
    appointmentType: String = AppointmentType.CHECKUP,
    hospitalAddress: String = "",
    hospitalLat: Double? = null,
    hospitalLon: Double? = null,
    resultSummary: String = "",
  ) =
    withContext(Dispatchers.IO) {
      db.withTransaction {
        db.checkupDao()
          .insert(
            CheckupRecordEntity(
              title = title,
              hospital = hospital.trim(),
              location = location.trim(),
              appointmentType = appointmentType,
              hospitalAddress = hospitalAddress,
              hospitalLat = hospitalLat,
              hospitalLon = hospitalLon,
              resultSummary = resultSummary,
              scheduledDate = scheduledDate,
              scheduledTime = scheduledTime,
              scheduledAt = DateUtils.epochForIsoAndTime(scheduledDate, scheduledTime),
              reminderEnabled = reminderEnabled,
              reminderLeadMinutes = reminderLeadMinutes.coerceAtLeast(0),
            )
          )
        recordHospitalUsed(hospital, hospitalAddress, hospitalLat, hospitalLon)
      }
    }

  suspend fun updateCheckup(checkup: CheckupRecordEntity) =
    withContext(Dispatchers.IO) {
      db.withTransaction {
        val updated =
          checkup.copy(
            scheduledAt = DateUtils.epochForIsoAndTime(checkup.scheduledDate, checkup.scheduledTime)
          )
        db.checkupDao().update(updated)
        recordHospitalUsed(checkup.hospital, checkup.hospitalAddress, checkup.hospitalLat, checkup.hospitalLon)
      }
    }

  suspend fun deleteCheckup(id: Long) =
    withContext(Dispatchers.IO) { db.checkupDao().deleteById(id) }

  suspend fun updateDoctorOrder(order: DoctorOrderEntity) =
    withContext(Dispatchers.IO) {
      db.withTransaction {
        db.orderDao().update(order)
        recordHospitalUsed(order.hospital)
      }
    }

  suspend fun deleteDoctorOrder(id: Long) =
    withContext(Dispatchers.IO) { db.orderDao().deleteById(id) }

  suspend fun addManualVisit(
    hospital: String,
    department: String,
    diagnosis: String,
    advice: String,
    visitTime: Long = System.currentTimeMillis(),
  ) =
    withContext(Dispatchers.IO) {
      db.withTransaction {
        db.visitDao()
          .insert(
            MedicalVisitEntity(
              visitTime = visitTime,
              hospital = hospital.trim().ifBlank { "门诊就诊" },
              department = department.trim().ifBlank { "普内科" },
              diagnosis = diagnosis.trim(),
              doctorAdvice = advice.trim(),
              isAiExtracted = false,
            )
          )
        recordHospitalUsed(hospital)
      }
    }

  suspend fun updateVisit(visit: MedicalVisitEntity) =
    withContext(Dispatchers.IO) {
      db.withTransaction {
        db.visitDao().update(visit)
        recordHospitalUsed(visit.hospital)
      }
    }

  suspend fun deleteVisit(id: Long) =
    withContext(Dispatchers.IO) { db.visitDao().deleteById(id) }

  suspend fun addVitalRecord(
    type: String,
    primaryValue: Float,
    secondaryValue: Float?,
    heartRate: Int?,
    note: String,
    measuredAt: Long = System.currentTimeMillis(),
  ) =
    withContext(Dispatchers.IO) {
      db.vitalDao()
        .insert(
          VitalRecordEntity(
            type = type,
            measuredAt = measuredAt,
            primaryValue = primaryValue,
            secondaryValue = secondaryValue,
            heartRate = heartRate,
            note = note.trim(),
          )
        )
    }

  suspend fun addAiAdvice(
    questionSummary: String,
    adviceBody: String,
    sourceLabel: String = "AI 助手",
    createdAt: Long = System.currentTimeMillis(),
  ) =
    withContext(Dispatchers.IO) {
      db.aiAdviceDao()
        .insert(
          AiAdviceEntity(
            questionSummary = questionSummary.trim(),
            adviceBody = adviceBody.trim(),
            sourceLabel = sourceLabel.trim().ifBlank { "AI 助手" },
            createdAt = createdAt,
          )
        )
    }

  suspend fun updateAiAdvice(advice: AiAdviceEntity) =
    withContext(Dispatchers.IO) {
      db.aiAdviceDao().update(advice)
    }

  suspend fun deleteAiAdvice(id: Long) =
    withContext(Dispatchers.IO) {
      db.aiAdviceDao().deleteById(id)
    }

  suspend fun updateDoctorOrderTranscript(orderId: Long, transcript: String) =
    withContext(Dispatchers.IO) {
      db.orderDao().updateTranscript(orderId, transcript.trim())
    }

  suspend fun saveOcrVisitArchive(
    visit: MedicalVisitEntity,
    images: List<MedicalImageEntity>,
    linkedCheckup: CheckupRecordEntity?,
  ): Long =
    withContext(Dispatchers.IO) {
      db.withTransaction {
        val checkupId =
          if (linkedCheckup != null) {
            db.checkupDao().insert(linkedCheckup)
          } else null
        val visitId =
          db.visitDao()
            .insert(
              visit.copy(linkedCheckupId = checkupId)
            )
        if (checkupId != null && linkedCheckup != null) {
          db.checkupDao().update(linkedCheckup.copy(id = checkupId, visitId = visitId))
        }
        images.forEachIndexed { idx, img ->
          db.visitDao().insertImage(img.copy(visitId = visitId, sortOrder = idx))
        }
        recordHospitalUsed(visit.hospital)
        visitId
      }
    }

  fun observeAiSessions(): Flow<List<AiConsultationEntity>> = db.aiDao().observeSessions()

  fun observeAiMessages(sessionId: Long): Flow<List<AiMessageEntity>> =
    db.aiDao().observeMessages(sessionId)

  suspend fun createAiSession(
    title: String,
    rangeStartAt: Long,
    rangeEndAt: Long,
    selectedEventCount: Int,
    modelName: String,
  ): Long =
    withContext(Dispatchers.IO) {
      db.aiDao()
        .insertSession(
          AiConsultationEntity(
            title = title.trim().ifBlank { "AI 助手" },
            rangeStartAt = rangeStartAt,
            rangeEndAt = rangeEndAt,
            selectedEventCount = selectedEventCount,
            modelName = modelName,
            updatedAt = System.currentTimeMillis(),
          )
        )
    }

  suspend fun insertAiMessage(
    sessionId: Long,
    role: String,
    contentMarkdown: String,
    injectedContextSnapshot: String = "",
  ): Long =
    withContext(Dispatchers.IO) {
      db.withTransaction {
        val id =
          db.aiDao()
            .insertMessage(
              AiMessageEntity(
                sessionId = sessionId,
                role = role,
                contentMarkdown = contentMarkdown,
                injectedContextSnapshot = injectedContextSnapshot,
                createdAt = System.currentTimeMillis(),
              )
            )
        db.aiDao().updateSessionTimestamp(sessionId)
        id
      }
    }

  suspend fun deleteAiSession(sessionId: Long) =
    withContext(Dispatchers.IO) {
      db.aiDao().deleteSessionById(sessionId)
    }
}
