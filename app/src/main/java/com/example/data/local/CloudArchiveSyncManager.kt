package com.example.data.local

import android.content.Context
import android.database.Cursor
import androidx.room.withTransaction
import com.example.reminder.ReminderScheduler
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

private data class Archive(
  val medications: List<MedicationEntity> = emptyList(),
  val schedules: List<MedicationScheduleEntity> = emptyList(),
  val logs: List<MedicationLogEntity> = emptyList(),
  val visits: List<MedicalVisitEntity> = emptyList(),
  val images: List<MedicalImageEntity> = emptyList(),
  val doctorOrders: List<DoctorOrderEntity> = emptyList(),
  val checkups: List<CheckupRecordEntity> = emptyList(),
  val vitals: List<VitalRecordEntity> = emptyList(),
  val aiSessions: List<AiConsultationEntity> = emptyList(),
  val aiMessages: List<AiMessageEntity> = emptyList(),
  val aiAdvice: List<AiAdviceEntity> = emptyList(),
  val hospitals: List<HospitalHistoryEntity> = emptyList(),
  val customDrugs: List<DrugCatalogEntity> = emptyList(),
)

object CloudArchiveSyncManager {
  private val adapter = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build().adapter(Archive::class.java)
  private val tables = mapOf(
    "medications" to "medications", "schedules" to "medication_schedules", "logs" to "medication_logs",
    "visits" to "medical_visits", "images" to "medical_images", "doctorOrders" to "doctor_orders",
    "checkups" to "checkup_records", "vitals" to "vital_records", "aiSessions" to "ai_consultations",
    "aiMessages" to "ai_messages", "aiAdvice" to "ai_advice", "hospitals" to "hospital_history",
    "customDrugs" to "drug_catalog",
  )
  private val booleans = setOf(
    "reminderEnabled", "restockReminderEnabled", "isActive", "isDeleted", "enabled", "overdueAlarmEnabled", "isAiExtracted", "isUserCustom",
  )

  // 同一份字段映射用于 Room 和旧版只读 SQLite 文件。旧版缺失的列沿用实体默认值。
  internal fun readArchive(query: (String) -> Cursor): JSONObject {
    val available = query("SELECT name FROM sqlite_master WHERE type='table'").use { cursor ->
      buildSet { while (cursor.moveToNext()) add(cursor.getString(0)) }
    }
    val result = JSONObject()
    for ((key, table) in tables) {
      val rows = JSONArray()
      result.put(key, rows)
      if (table !in available) continue
      val filter = if (key == "customDrugs") " WHERE isUserCustom = 1" else ""
      query("SELECT * FROM $table$filter").use { cursor ->
        val names = cursor.columnNames
        while (cursor.moveToNext()) {
          val row = JSONObject()
          names.forEachIndexed { i, name ->
            val value = when (cursor.getType(i)) {
              Cursor.FIELD_TYPE_NULL -> JSONObject.NULL
              Cursor.FIELD_TYPE_INTEGER -> if (name in booleans) cursor.getInt(i) != 0 else cursor.getLong(i)
              Cursor.FIELD_TYPE_FLOAT -> cursor.getDouble(i)
              else -> cursor.getString(i)
            }
            row.put(name, value)
          }
          rows.put(row)
        }
      }
    }
    return result
  }

  fun computeArchiveHash(archive: JSONObject): String {
    // JSON 对象按字段名排序，数组保留原顺序。
    fun canonical(value: Any): String = when (value) {
      is JSONObject -> value.keys().asSequence().sorted().joinToString(",", "{", "}") { key ->
        JSONObject.quote(key) + ":" + canonical(value.get(key))
      }
      is JSONArray -> (0 until value.length()).joinToString(",", "[", "]") { canonical(value.get(it)) }
      is String -> JSONObject.quote(value)
      else -> value.toString()
    }
    return MessageDigest.getInstance("SHA-256").digest(canonical(archive).toByteArray())
      .joinToString("") { "%02x".format(it) }
  }

  suspend fun exportArchiveJson(db: MedTraceDatabase): JSONObject = db.withTransaction {
    readArchive { db.openHelper.readableDatabase.query(it) }
  }

  suspend fun mergeArchiveJsonNonDestructive(
    context: Context,
    db: MedTraceDatabase,
    archiveObj: JSONObject,
  ): Int = withContext(Dispatchers.IO) {
    val cloud = requireNotNull(adapter.fromJson(archiveObj.toString()))
    DatabaseSafetyBackup.createSnapshotBeforeRiskyAction(context, db, "pre_cloud_pull")
    var changed = 0
    db.withTransaction {
      val local = requireNotNull(adapter.fromJson(exportArchiveJson(db).toString()))
      val medIdMap = mutableMapOf<Long, Long>()
      val meds = local.medications.associateByTo(mutableMapOf()) { it.name.trim() to it.specification.trim() }
      for (item in cloud.medications) {
        val key = item.name.trim() to item.specification.trim()
        val old = meds[key]
        val merged = when {
          old == null -> {
            changed++
            item.copy(id = db.medicationDao().insert(item.copy(id = 0)))
          }
          item.updatedAt > old.updatedAt -> {
            changed++
            old.copy(
              remainingCount = item.remainingCount, packSize = item.packSize,
              lowStockThreshold = item.lowStockThreshold, dailyDosage = item.dailyDosage,
              dosageNote = item.dosageNote, reminderEnabled = item.reminderEnabled,
              restockReminderEnabled = item.restockReminderEnabled,
              isActive = item.isActive, isDeleted = item.isDeleted, updatedAt = item.updatedAt,
            ).also { db.medicationDao().update(it) }
          }
          else -> old
        }
        meds[key] = merged
        medIdMap[item.id] = merged.id
      }

      fun scheduleKey(s: MedicationScheduleEntity) =
        listOf(s.medicationId, s.timeOfDay, s.courseType, s.scheduleMode, s.isDeleted, s.groupId, s.groupName)
      val schedules = local.schedules.associateTo(mutableMapOf()) { scheduleKey(it) to it.id }
      val schedIdMap = mutableMapOf<Long, Long>()
      for (item in cloud.schedules) {
        val mapped = item.copy(id = 0, medicationId = medIdMap[item.medicationId] ?: continue)
        schedIdMap[item.id] = schedules.getOrPut(scheduleKey(mapped)) {
          changed++
          db.scheduleDao().insert(mapped)
        }
      }

      val logs = local.logs.associateByTo(mutableMapOf()) {
        Triple(it.medicationNameSnapshot, it.scheduledDate, it.scheduledTimeOfDay)
      }
      for (item in cloud.logs) {
        val key = Triple(item.medicationNameSnapshot, item.scheduledDate, item.scheduledTimeOfDay)
        val old = logs[key]
        if (old == null) {
          val mapped = item.copy(id = 0, medicationId = medIdMap[item.medicationId], scheduleId = schedIdMap[item.scheduleId])
          logs[key] = mapped.copy(id = db.logDao().insert(mapped))
          changed++
        } else if (old.status == MedStatus.PENDING && item.status != MedStatus.PENDING) {
          db.logDao().updateLogDetail(old.id, item.status, item.actualTakenAt, item.note)
          logs[key] = old.copy(status = item.status)
          changed++
        }
      }

      val visits = local.visits.associateByTo(mutableMapOf()) { Triple(it.visitTime, it.hospital, it.diagnosis) }
      val visitIdMap = mutableMapOf<Long, Long>()
      val newVisits = mutableListOf<MedicalVisitEntity>()
      for (item in cloud.visits) {
        val visit = visits.getOrPut(Triple(item.visitTime, item.hospital, item.diagnosis)) {
          val id = db.visitDao().insert(item.copy(id = 0, linkedCheckupId = null))
          changed++
          item.copy(id = id).also { newVisits.add(it) }
        }
        visitIdMap[item.id] = visit.id
      }
      val images = local.images.associateByTo(mutableMapOf()) { it.visitId to it.sortOrder }
      for (item in cloud.images) {
        val visit = visitIdMap[item.visitId] ?: continue
        val key = visit to item.sortOrder
        val old = images[key]
        val image = old?.copy(
          localPath = old.localPath.takeIf { File(it).isFile } ?: item.localPath,
          remoteUrl = item.remoteUrl?.takeIf { it.isNotBlank() } ?: old.remoteUrl,
        ) ?: item.copy(id = 0, visitId = visit)
        if (image != old) {
          images[key] = image.copy(id = db.visitDao().insertImage(image))
          changed++
        }
      }
      val orders = local.doctorOrders.mapTo(mutableSetOf()) { it.recordedAt to it.title }
      for (item in cloud.doctorOrders) {
        if (!orders.add(item.recordedAt to item.title)) continue
        val ids = LinkedMedIds.parse(item.linkedMedicationIds).mapNotNull { medIdMap[it] }
        db.orderDao().insert(item.copy(id = 0, visitId = visitIdMap[item.visitId], linkedMedicationIds = LinkedMedIds.format(ids)))
        changed++
      }
      fun checkupKey(record: CheckupRecordEntity) =
        listOf(record.scheduledDate, record.scheduledTime, record.title, record.hospital)
      val checkups = local.checkups.associateByTo(mutableMapOf(), ::checkupKey)
      val checkupIds = mutableMapOf<Long, Long>()
      for (item in cloud.checkups) {
        val key = checkupKey(item)
        val old = checkups[key]
        val merged = if (old == null) {
          val mapped = item.copy(id = 0, visitId = visitIdMap[item.visitId])
          mapped.copy(id = db.checkupDao().insert(mapped))
        } else {
          old.copy(
            appointmentType = if (old.appointmentType == AppointmentType.CHECKUP) item.appointmentType else old.appointmentType,
            hospitalAddress = old.hospitalAddress.ifBlank { item.hospitalAddress },
            hospitalLat = old.hospitalLat ?: item.hospitalLat,
            hospitalLon = old.hospitalLon ?: item.hospitalLon,
          ).also { if (it != old) db.checkupDao().update(it) }
        }
        if (merged != old) changed++
        checkups[key] = merged
        checkupIds[item.id] = merged.id
      }
      for (visit in newVisits) {
        val checkupId = checkupIds[visit.linkedCheckupId] ?: continue
        db.visitDao().update(visit.copy(linkedCheckupId = checkupId))
      }
      val vitals = local.vitals.mapTo(mutableSetOf()) { it.type to it.measuredAt }
      for (item in cloud.vitals) {
        if (!vitals.add(item.type to item.measuredAt)) continue
        db.vitalDao().insert(item.copy(id = 0))
        changed++
      }
      val sessions = local.aiSessions.associateTo(mutableMapOf()) { Triple(it.title, it.rangeStartAt, it.rangeEndAt) to it.sessionId }
      val sessionIdMap = mutableMapOf<Long, Long>()
      for (item in cloud.aiSessions) {
        sessionIdMap[item.sessionId] = sessions.getOrPut(Triple(item.title, item.rangeStartAt, item.rangeEndAt)) {
          changed++
          db.aiDao().insertSession(item.copy(sessionId = 0))
        }
      }
      val messages = local.aiMessages.mapTo(mutableSetOf()) { Triple(it.sessionId, it.createdAt, it.role) }
      for (item in cloud.aiMessages) {
        val sessionId = sessionIdMap[item.sessionId] ?: continue
        if (!messages.add(Triple(sessionId, item.createdAt, item.role))) continue
        db.aiDao().insertMessage(item.copy(id = 0, sessionId = sessionId))
        changed++
      }
      val advice = local.aiAdvice.mapTo(mutableSetOf()) { it.createdAt to it.questionSummary }
      for (item in cloud.aiAdvice) {
        if (!advice.add(item.createdAt to item.questionSummary)) continue
        db.aiAdviceDao().insert(item.copy(id = 0))
        changed++
      }
      for (item in cloud.hospitals) {
        val old = db.hospitalHistoryDao().findByName(item.name)
        val merged = if (old == null) item else item.copy(
          address = old.address.ifBlank { item.address },
          latitude = old.latitude ?: item.latitude,
          longitude = old.longitude ?: item.longitude,
          usageCount = maxOf(old.usageCount, item.usageCount), lastUsedAt = maxOf(old.lastUsedAt, item.lastUsedAt),
        )
        if (old != merged) {
          db.hospitalHistoryDao().upsert(merged)
          changed++
        }
      }
      for (item in cloud.customDrugs) {
        if (item.isUserCustom && db.drugCatalogDao().findExact(item.genericName, item.specification) == null) {
          db.drugCatalogDao().insert(item.copy(id = 0))
          changed++
        }
      }
    }
    ReminderScheduler.scheduleAllActiveReminders(context, db)
    changed
  }
}
