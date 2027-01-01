package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface MedicationDao {
  @Query("SELECT * FROM medications WHERE isDeleted = 0 ORDER BY (remainingCount - lowStockThreshold) ASC, id ASC")
  fun observeActiveMedications(): Flow<List<MedicationEntity>>

  @Query("SELECT * FROM medications WHERE isDeleted = 1 ORDER BY updatedAt DESC, id DESC")
  fun observeStoppedMedications(): Flow<List<MedicationEntity>>

  @Query("SELECT * FROM medications ORDER BY isDeleted ASC, id ASC")
  fun observeAllMedicationsIncludingDeleted(): Flow<List<MedicationEntity>>

  @Query("SELECT * FROM medications WHERE id = :id LIMIT 1")
  suspend fun getMedicationById(id: Long): MedicationEntity?

  @Query("SELECT * FROM medications WHERE isDeleted = 0 AND name = :name LIMIT 1")
  suspend fun findActiveByName(name: String): MedicationEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insert(medication: MedicationEntity): Long

  @Update
  suspend fun update(medication: MedicationEntity)

  @Query("UPDATE medications SET restockReminderEnabled = :enabled, updatedAt = :now WHERE id = :id")
  suspend fun setRestockReminder(id: Long, enabled: Boolean, now: Long = System.currentTimeMillis())

  @Query("UPDATE medications SET remainingCount = MAX(0.0, ROUND((remainingCount + :delta) * 100.0) / 100.0), updatedAt = :now WHERE id = :id")
  suspend fun adjustStock(id: Long, delta: Double, now: Long = System.currentTimeMillis())

  @Query("UPDATE medications SET isActive = 0, isDeleted = 1, reminderEnabled = 0, updatedAt = :now WHERE id = :id")
  suspend fun softDeleteMedication(id: Long, now: Long = System.currentTimeMillis())

  @Query("UPDATE medications SET isActive = 1, isDeleted = 0, reminderEnabled = 1, updatedAt = :now WHERE id = :id")
  suspend fun reactivateMedication(id: Long, now: Long = System.currentTimeMillis())

  @Query("DELETE FROM medications WHERE id = :id")
  suspend fun hardDeleteMedication(id: Long)

  @Query("DELETE FROM medications")
  suspend fun deleteAll()
}

@Dao
interface MedicationScheduleDao {
  @Query("SELECT * FROM medication_schedules WHERE isDeleted = 0 AND enabled = 1 ORDER BY timeOfDay ASC")
  fun observeActiveSchedules(): Flow<List<MedicationScheduleEntity>>

  @Query("SELECT * FROM medication_schedules WHERE id = :id LIMIT 1")
  suspend fun getScheduleById(id: Long): MedicationScheduleEntity?

  @Query("SELECT * FROM medication_schedules WHERE medicationId = :medicationId AND isDeleted = 0 ORDER BY timeOfDay ASC")
  suspend fun getSchedulesByMedication(medicationId: Long): List<MedicationScheduleEntity>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insert(schedule: MedicationScheduleEntity): Long

  @Query("UPDATE medication_schedules SET isDeleted = 1, enabled = 0 WHERE medicationId = :medicationId")
  suspend fun softDeleteByMedication(medicationId: Long)

  @Query("UPDATE medication_schedules SET enabled = 0 WHERE medicationId = :medicationId AND isDeleted = 0")
  suspend fun pauseByMedication(medicationId: Long)

  @Query("UPDATE medication_schedules SET enabled = 1 WHERE medicationId = :medicationId AND isDeleted = 0")
  suspend fun reactivateByMedication(medicationId: Long)

  @Query("SELECT COUNT(*) FROM medication_schedules WHERE medicationId = :medicationId AND isDeleted = 0")
  suspend fun countNonDeletedByMedication(medicationId: Long): Int

  @Query("UPDATE medication_schedules SET isDeleted = 0, enabled = 1 WHERE medicationId = :medicationId")
  suspend fun reviveDeletedByMedication(medicationId: Long)

  @Query("DELETE FROM medication_schedules WHERE medicationId = :medicationId")
  suspend fun hardDeleteByMedication(medicationId: Long)

  @Query("DELETE FROM medication_schedules")
  suspend fun deleteAll()
}

@Dao
interface MedicationLogDao {
  @Query("DELETE FROM medication_logs WHERE id = :id AND scheduleId IS NULL")
  suspend fun deleteById(id: Long)

  @Query("DELETE FROM medication_logs WHERE id = :id")
  suspend fun deleteInsertedCheckIn(id: Long)

  @Query("SELECT * FROM medication_logs WHERE scheduledDate >= :today AND scheduleId IS NOT NULL AND (status IN ('TAKEN', 'SKIPPED', 'DELETED') OR (status = 'DELAYED' AND actualTakenAt IS NOT NULL))")
  suspend fun getHandledDosesFrom(today: String): List<MedicationLogEntity>

  @Query("SELECT * FROM medication_logs WHERE scheduledDate BETWEEN :startDate AND :endDate ORDER BY scheduledDate ASC, scheduledTimeOfDay ASC")
  fun observeLogsBetween(startDate: String, endDate: String): Flow<List<MedicationLogEntity>>

  @Query("SELECT * FROM medication_logs WHERE scheduledDate = :date ORDER BY scheduledTimeOfDay ASC, id ASC")
  fun observeLogsByDate(date: String): Flow<List<MedicationLogEntity>>

  @Query("SELECT * FROM medication_logs ORDER BY scheduledDate DESC, scheduledTimeOfDay DESC")
  fun observeAllLogs(): Flow<List<MedicationLogEntity>>

  @Query("SELECT * FROM medication_logs WHERE id = :id LIMIT 1")
  suspend fun getLogById(id: Long): MedicationLogEntity?

  @Query("SELECT * FROM medication_logs WHERE scheduleId = :scheduleId AND scheduledDate = :date LIMIT 1")
  suspend fun findByScheduleAndDate(scheduleId: Long, date: String): MedicationLogEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insert(log: MedicationLogEntity): Long

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertAll(logs: List<MedicationLogEntity>)

  @Query("UPDATE medication_logs SET status = :status, actualTakenAt = :actualTakenAt, note = :note WHERE id = :id")
  suspend fun updateLogDetail(id: Long, status: String, actualTakenAt: Long?, note: String)

  @Query("DELETE FROM medication_logs WHERE medicationId = :medicationId AND scheduledDate = :date AND status = 'PENDING'")
  suspend fun deletePendingLogsForMedicationOnDate(medicationId: Long, date: String)

  @Query("DELETE FROM medication_logs WHERE medicationId = :medicationId")
  suspend fun deleteByMedicationId(medicationId: Long)

  @Query("DELETE FROM medication_logs")
  suspend fun deleteAll()
}

@Dao
interface DoctorOrderDao {
  @Query("SELECT * FROM doctor_orders ORDER BY recordedAt DESC, id DESC")
  fun observeAllOrders(): Flow<List<DoctorOrderEntity>>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insert(order: DoctorOrderEntity): Long

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertAll(orders: List<DoctorOrderEntity>)

  @Update
  suspend fun update(order: DoctorOrderEntity)

  @Query("DELETE FROM doctor_orders WHERE id = :id")
  suspend fun deleteById(id: Long)

  @Query("UPDATE doctor_orders SET transcriptText = :transcript WHERE id = :id")
  suspend fun updateTranscript(id: Long, transcript: String)

  @Query("DELETE FROM doctor_orders")
  suspend fun deleteAll()
}

@Dao
interface CheckupDao {
  @Query("SELECT * FROM checkup_records WHERE scheduledDate = :date ORDER BY scheduledTime ASC, id ASC")
  fun observeCheckupsByDate(date: String): Flow<List<CheckupRecordEntity>>

  @Query("SELECT * FROM checkup_records ORDER BY scheduledAt DESC")
  fun observeAllCheckups(): Flow<List<CheckupRecordEntity>>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insert(checkup: CheckupRecordEntity): Long

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertAll(checkups: List<CheckupRecordEntity>)

  @Update
  suspend fun update(checkup: CheckupRecordEntity)

  @Query("DELETE FROM checkup_records WHERE id = :id")
  suspend fun deleteById(id: Long)

  @Query("UPDATE checkup_records SET status = :status WHERE id = :id")
  suspend fun updateStatus(id: Long, status: String)

  @Query("DELETE FROM checkup_records")
  suspend fun deleteAll()
}

@Dao
interface MedicalVisitDao {
  @Query("SELECT * FROM medical_visits ORDER BY visitTime DESC")
  fun observeAllVisits(): Flow<List<MedicalVisitEntity>>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insert(visit: MedicalVisitEntity): Long

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertAll(visits: List<MedicalVisitEntity>)

  @Update
  suspend fun update(visit: MedicalVisitEntity)

  @Query("DELETE FROM medical_visits WHERE id = :id")
  suspend fun deleteById(id: Long)

  @Query("SELECT * FROM medical_images WHERE visitId = :visitId ORDER BY sortOrder ASC")
  fun observeImagesForVisit(visitId: Long): Flow<List<MedicalImageEntity>>

  @Query("SELECT * FROM medical_images ORDER BY visitId ASC, sortOrder ASC")
  fun observeAllImages(): Flow<List<MedicalImageEntity>>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertImage(image: MedicalImageEntity): Long

  @Query("DELETE FROM medical_visits")
  suspend fun deleteAllVisits()

  @Query("DELETE FROM medical_images")
  suspend fun deleteAllImages()
}

@Dao
interface VitalRecordDao {
  @Query("SELECT * FROM vital_records WHERE type = :type ORDER BY measuredAt ASC")
  fun observeVitalsByType(type: String): Flow<List<VitalRecordEntity>>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insert(record: VitalRecordEntity): Long

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertAll(records: List<VitalRecordEntity>)

  @Query("DELETE FROM vital_records")
  suspend fun deleteAll()
}

@Dao
interface AiConsultationDao {
  @Query("SELECT * FROM ai_consultations ORDER BY updatedAt DESC")
  fun observeSessions(): Flow<List<AiConsultationEntity>>

  @Query("SELECT * FROM ai_messages WHERE sessionId = :sessionId ORDER BY createdAt ASC")
  fun observeMessages(sessionId: Long): Flow<List<AiMessageEntity>>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertSession(session: AiConsultationEntity): Long

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertMessage(message: AiMessageEntity): Long

  @Query("UPDATE ai_consultations SET updatedAt = :updatedAt WHERE sessionId = :sessionId")
  suspend fun updateSessionTimestamp(sessionId: Long, updatedAt: Long = System.currentTimeMillis())

  @Query("DELETE FROM ai_consultations WHERE sessionId = :sessionId")
  suspend fun deleteSessionById(sessionId: Long)

  @Query("DELETE FROM ai_consultations")
  suspend fun deleteAllSessions()

  @Query("DELETE FROM ai_messages")
  suspend fun deleteAllMessages()
}

@Dao
interface HospitalHistoryDao {
  @Query("SELECT * FROM hospital_history ORDER BY usageCount DESC, lastUsedAt DESC LIMIT 20")
  fun observeRecentHospitals(): Flow<List<HospitalHistoryEntity>>

  @Query("SELECT * FROM hospital_history WHERE name = :name LIMIT 1")
  suspend fun findByName(name: String): HospitalHistoryEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsert(entity: HospitalHistoryEntity)

  @Query("DELETE FROM hospital_history")
  suspend fun deleteAll()
}

@Dao
interface DrugCatalogDao {
  @Query("SELECT * FROM drug_catalog ORDER BY isUserCustom DESC, genericName ASC")
  fun observeAllDrugs(): Flow<List<DrugCatalogEntity>>

  @Query("SELECT COUNT(*) FROM drug_catalog")
  suspend fun count(): Int

  @Query("SELECT * FROM drug_catalog WHERE genericName = :name AND specification = :spec LIMIT 1")
  suspend fun findExact(name: String, spec: String): DrugCatalogEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertAll(items: List<DrugCatalogEntity>)

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insert(item: DrugCatalogEntity): Long

  @Query("DELETE FROM drug_catalog WHERE isUserCustom = 0")
  suspend fun deleteBuiltInDrugs()
}

@Dao
interface AiAdviceDao {
  @Query("SELECT * FROM ai_advice ORDER BY createdAt DESC, id DESC")
  fun observeAllAdvice(): Flow<List<AiAdviceEntity>>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insert(advice: AiAdviceEntity): Long

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertAll(items: List<AiAdviceEntity>)

  @Update
  suspend fun update(advice: AiAdviceEntity)

  @Query("DELETE FROM ai_advice WHERE id = :id")
  suspend fun deleteById(id: Long)

  @Query("DELETE FROM ai_advice")
  suspend fun deleteAll()
}
