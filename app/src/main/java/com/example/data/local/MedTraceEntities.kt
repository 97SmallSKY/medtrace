package com.example.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

object MedStatus {
  const val PENDING = "PENDING"
  const val TAKEN = "TAKEN"
  const val DELAYED = "DELAYED"
  const val SKIPPED = "SKIPPED"
  const val MISSED = "MISSED"
  const val DELETED = "DELETED"
}

object CheckupStatus {
  const val UPCOMING = "UPCOMING"
  const val DONE = "DONE"
  const val MISSED = "MISSED"
}

object VitalType {
  const val BLOOD_PRESSURE = "BLOOD_PRESSURE"
  const val BLOOD_GLUCOSE = "BLOOD_GLUCOSE"
}

object MedFormType {
  const val TABLET = "TABLET"
  const val CAPSULE = "CAPSULE"
  const val GRANULE = "GRANULE"
  const val ORAL_LIQUID = "ORAL_LIQUID"
  const val EYE_DROPS = "EYE_DROPS"
  const val PATCH = "PATCH"
  const val INJECTION = "INJECTION"
  const val PILL = "PILL" // 兼容旧版数据
}

object ImageUploadStatus {
  const val LOCAL_ONLY = "LOCAL_ONLY"
  const val UPLOADING = "UPLOADING"
  const val UPLOADED = "UPLOADED"
  const val FAILED = "FAILED"
}

@Entity(tableName = "medications")
data class MedicationEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0,
  val name: String,
  val shortName: String,
  val specification: String,
  val formType: String = MedFormType.CAPSULE,
  val remainingCount: Double,
  val packSize: Int = 20,
  val lowStockThreshold: Double = 10.0,
  val dailyDosage: Double = 1.0,
  val unit: String = "片",
  val dosageNote: String = "口服",
  val reminderEnabled: Boolean = true,
  val isActive: Boolean = true,
  val isDeleted: Boolean = false,
  val updatedAt: Long = System.currentTimeMillis(),
  @ColumnInfo(defaultValue = "0") val restockReminderEnabled: Boolean = false,
)

@Entity(
  tableName = "medication_schedules",
  foreignKeys =
    [
      ForeignKey(
        entity = MedicationEntity::class,
        parentColumns = ["id"],
        childColumns = ["medicationId"],
        onDelete = ForeignKey.RESTRICT,
      )
    ],
  indices = [Index("medicationId")],
)
data class MedicationScheduleEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0,
  val medicationId: Long,
  val timeOfDay: String,
  val doseAmount: Double = 1.0,
  val mealNote: String = "口服",
  val daysMask: Int = 0b1111111,
  val enabled: Boolean = true,
  val isDeleted: Boolean = false,
  val startDate: String = "",
  val scheduleMode: String = ScheduleMode.DAILY_FIXED,
  val cycleUnit: String = CycleUnit.WEEK,
  val specialDaysCount: Int = 1,
  val specialDoseAmount: Double = 1.0,
  val regularDoseAmount: Double = 0.0,
  val distributionMode: String = DistributionMode.AUTO_EVEN,
  val manualSpecialOffsets: String = "",
  val courseType: String = CourseType.LONG_TERM,
  val endDate: String = "",
  val overdueAlarmEnabled: Boolean = true,
  val overdueMode: String = OverdueMode.GRACE_MINUTES,
  val overdueGraceMinutes: Int = 60,
  val overdueCustomTime: String = "",
  @ColumnInfo(defaultValue = "''") val groupId: String = "",
  @ColumnInfo(defaultValue = "''") val groupName: String = "",
)

/**
 * 每日服药打卡日志：严禁随药品或计划删除而 CASCADE 级联删除！
 * 使用 ForeignKey.SET_NULL + 冗余快照字段，确保停药/改计划后历史依从性报告依然完整。
 */
@Entity(
  tableName = "medication_logs",
  foreignKeys =
    [
      ForeignKey(
        entity = MedicationScheduleEntity::class,
        parentColumns = ["id"],
        childColumns = ["scheduleId"],
        onDelete = ForeignKey.SET_NULL,
      ),
      ForeignKey(
        entity = MedicationEntity::class,
        parentColumns = ["id"],
        childColumns = ["medicationId"],
        onDelete = ForeignKey.SET_NULL,
      ),
    ],
  indices = [Index("scheduleId"), Index("medicationId"), Index("scheduledDate")],
)
data class MedicationLogEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0,
  val scheduleId: Long?,
  val medicationId: Long?,
  val medicationNameSnapshot: String,
  val shortNameSnapshot: String,
  val specSnapshot: String,
  val doseNoteSnapshot: String,
  val doseAmount: Double = 1.0,
  val scheduledDate: String,
  val scheduledTimeOfDay: String,
  val scheduledAt: Long,
  val status: String = MedStatus.PENDING,
  val actualTakenAt: Long? = null,
  val note: String = "",
)

val MedicationLogEntity.isPendingDose: Boolean
  get() = status == MedStatus.PENDING || (status == MedStatus.DELAYED && actualTakenAt == null)

@Entity(tableName = "medical_visits")
data class MedicalVisitEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0,
  val visitTime: Long,
  val hospital: String,
  val department: String,
  val diagnosis: String,
  val doctorAdvice: String,
  val aiRawSummary: String = "",
  val linkedCheckupId: Long? = null,
  val isAiExtracted: Boolean = false,
  val createdAt: Long = System.currentTimeMillis(),
)

@Entity(
  tableName = "medical_images",
  foreignKeys =
    [
      ForeignKey(
        entity = MedicalVisitEntity::class,
        parentColumns = ["id"],
        childColumns = ["visitId"],
        onDelete = ForeignKey.CASCADE,
      )
    ],
  indices = [Index("visitId")],
)
data class MedicalImageEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0,
  val visitId: Long,
  val localPath: String, // 持久化于 filesDir/medical_images/，非 cacheDir
  val remoteUrl: String? = null,
  val mimeType: String = "image/jpeg",
  val width: Int = 0,
  val height: Int = 0,
  val fileSizeBytes: Long = 0,
  val uploadStatus: String = ImageUploadStatus.LOCAL_ONLY,
  val sortOrder: Int = 0,
  val createdAt: Long = System.currentTimeMillis(),
)

/**
 * 医嘱与问诊记录（取消定时提醒）：记录医生治疗决策、问诊聊天大意与本地轻量录音。
 */
@Entity(
  tableName = "doctor_orders",
  indices = [Index("recordedAt"), Index("visitId")],
)
data class DoctorOrderEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0,
  val visitId: Long? = null,
  val title: String,
  val detail: String,
  val hospital: String = "",
  val department: String = "",
  val recordedAt: Long = System.currentTimeMillis(),
  val audioLocalPath: String? = null, // 持久化于 filesDir/audio_notes/
  val audioDurationSec: Int = 0,
  val transcriptText: String = "",
  val linkedMedicationIds: String = "", // 逗号分隔的药品 ID（可选关联）
  val createdAt: Long = System.currentTimeMillis(),
)

@Entity(
  tableName = "checkup_records",
  indices = [Index("scheduledAt"), Index("visitId")],
)
data class CheckupRecordEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0,
  val visitId: Long? = null,
  val title: String,
  val hospital: String,
  val location: String,
  val scheduledDate: String,
  val scheduledTime: String,
  val scheduledAt: Long,
  val status: String = CheckupStatus.UPCOMING,
  val resultSummary: String = "",
  val reminderEnabled: Boolean = true,
  val reminderLeadMinutes: Int = 0,
  val createdAt: Long = System.currentTimeMillis(),
  @ColumnInfo(defaultValue = "'CHECKUP'") val appointmentType: String = AppointmentType.CHECKUP,
  @ColumnInfo(defaultValue = "''") val hospitalAddress: String = "",
  val hospitalLat: Double? = null,
  val hospitalLon: Double? = null,
)

@Entity(
  tableName = "vital_records",
  indices = [Index("measuredAt"), Index("type")],
)
data class VitalRecordEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0,
  val type: String,
  val measuredAt: Long,
  val primaryValue: Float, // 收缩压 mmHg 或血糖 mmol/L
  val secondaryValue: Float? = null, // 舒张压 mmHg
  val heartRate: Int? = null,
  val note: String = "",
)

@Entity(tableName = "ai_consultations")
data class AiConsultationEntity(
  @PrimaryKey(autoGenerate = true) val sessionId: Long = 0,
  val title: String,
  val rangeStartAt: Long,
  val rangeEndAt: Long,
  val selectedEventCount: Int,
  val modelName: String,
  val updatedAt: Long = System.currentTimeMillis(),
)

@Entity(
  tableName = "ai_messages",
  foreignKeys =
    [
      ForeignKey(
        entity = AiConsultationEntity::class,
        parentColumns = ["sessionId"],
        childColumns = ["sessionId"],
        onDelete = ForeignKey.CASCADE,
      )
    ],
  indices = [Index("sessionId")],
)
data class AiMessageEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0,
  val sessionId: Long,
  val role: String, // USER / ASSISTANT / SYSTEM
  val contentMarkdown: String,
  val injectedContextSnapshot: String = "",
  val createdAt: Long = System.currentTimeMillis(),
)

/**
 * 医院历史自动记忆表：自由文本输入，保存就诊/医嘱/检查时自动沉淀。
 */
@Entity(tableName = "hospital_history")
data class HospitalHistoryEntity(
  @PrimaryKey val name: String,
  val usageCount: Int = 1,
  val lastUsedAt: Long = System.currentTimeMillis(),
  @ColumnInfo(defaultValue = "''") val address: String = "",
  val latitude: Double? = null,
  val longitude: Double? = null,
)

/**
 * 本地常见药品词库表：预置 170+ 种常见临床/家庭药（支持多规格联动），并自动沉淀用户自定义药品模板。
 */
@Entity(
  tableName = "drug_catalog",
  indices = [Index("genericName")],
)
data class DrugCatalogEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0,
  val genericName: String,
  val specification: String,
  val formType: String = MedFormType.TABLET,
  val packSize: Int = 14,
  val unit: String = "片",
  val defaultDailyDosage: Double = 1.0,
  val defaultMealNote: String = "口服",
  val isUserCustom: Boolean = false,
  val searchKeywords: String = "",
  val specsSpecPackList: String = "",
  val category: String = "",
)

/**
 * AI 建议时间线事件表：沉淀 AI 问诊回复或手动保存的健康建议摘要，独立于对话流展示与编辑。
 */
@Entity(
  tableName = "ai_advice",
  indices = [Index("createdAt")],
)
data class AiAdviceEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0,
  val questionSummary: String,
  val adviceBody: String,
  val sourceLabel: String = "AI 问诊",
  val createdAt: Long = System.currentTimeMillis(),
)
