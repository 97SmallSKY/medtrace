package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
  entities =
    [
      MedicationEntity::class,
      MedicationScheduleEntity::class,
      MedicationLogEntity::class,
      MedicalVisitEntity::class,
      MedicalImageEntity::class,
      DoctorOrderEntity::class,
      CheckupRecordEntity::class,
      VitalRecordEntity::class,
      AiConsultationEntity::class,
      AiMessageEntity::class,
      AiAdviceEntity::class,
      HospitalHistoryEntity::class,
      DrugCatalogEntity::class,
    ],
  version = 8,
  exportSchema = false,
)
abstract class MedTraceDatabase : RoomDatabase() {
  abstract fun medicationDao(): MedicationDao
  abstract fun scheduleDao(): MedicationScheduleDao
  abstract fun logDao(): MedicationLogDao
  abstract fun orderDao(): DoctorOrderDao
  abstract fun checkupDao(): CheckupDao
  abstract fun visitDao(): MedicalVisitDao
  abstract fun vitalDao(): VitalRecordDao
  abstract fun aiDao(): AiConsultationDao
  abstract fun aiAdviceDao(): AiAdviceDao
  abstract fun hospitalHistoryDao(): HospitalHistoryDao
  abstract fun drugCatalogDao(): DrugCatalogDao

  companion object {
    @Volatile private var instance: MedTraceDatabase? = null

    private val MIGRATION_2_3 =
      object : Migration(2, 3) {
        override fun migrate(db: SupportSQLiteDatabase) {
          db.execSQL(
            "ALTER TABLE checkup_records ADD COLUMN reminderLeadMinutes INTEGER NOT NULL DEFAULT 0"
          )
        }
      }

    private val MIGRATION_3_4 =
      object : Migration(3, 4) {
        override fun migrate(db: SupportSQLiteDatabase) {
          db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS ai_advice (
              id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
              questionSummary TEXT NOT NULL,
              adviceBody TEXT NOT NULL,
              sourceLabel TEXT NOT NULL,
              createdAt INTEGER NOT NULL
            )
            """.trimIndent()
          )
          db.execSQL(
            "CREATE INDEX IF NOT EXISTS index_ai_advice_createdAt ON ai_advice (createdAt)"
          )
        }
      }

    private val MIGRATION_4_5 =
      object : Migration(4, 5) {
        override fun migrate(db: SupportSQLiteDatabase) {
          db.execSQL(
            "ALTER TABLE doctor_orders ADD COLUMN linkedMedicationIds TEXT NOT NULL DEFAULT ''"
          )
          db.execSQL(
            "ALTER TABLE medication_schedules ADD COLUMN startDate TEXT NOT NULL DEFAULT ''"
          )
          db.execSQL(
            "ALTER TABLE medication_schedules ADD COLUMN scheduleMode TEXT NOT NULL DEFAULT 'DAILY_FIXED'"
          )
          db.execSQL(
            "ALTER TABLE medication_schedules ADD COLUMN cycleUnit TEXT NOT NULL DEFAULT 'WEEK'"
          )
          db.execSQL(
            "ALTER TABLE medication_schedules ADD COLUMN specialDaysCount INTEGER NOT NULL DEFAULT 1"
          )
          db.execSQL(
            "ALTER TABLE medication_schedules ADD COLUMN specialDoseAmount REAL NOT NULL DEFAULT 1.0"
          )
          db.execSQL(
            "ALTER TABLE medication_schedules ADD COLUMN regularDoseAmount REAL NOT NULL DEFAULT 0.0"
          )
          db.execSQL(
            "ALTER TABLE medication_schedules ADD COLUMN distributionMode TEXT NOT NULL DEFAULT 'AUTO_EVEN'"
          )
          db.execSQL(
            "ALTER TABLE medication_schedules ADD COLUMN manualSpecialOffsets TEXT NOT NULL DEFAULT ''"
          )
        }
      }

    private val MIGRATION_5_6 =
      object : Migration(5, 6) {
        override fun migrate(db: SupportSQLiteDatabase) {
          db.execSQL(
            "ALTER TABLE medication_schedules ADD COLUMN courseType TEXT NOT NULL DEFAULT 'LONG_TERM'"
          )
          db.execSQL(
            "ALTER TABLE medication_schedules ADD COLUMN endDate TEXT NOT NULL DEFAULT ''"
          )
          db.execSQL(
            "ALTER TABLE medication_schedules ADD COLUMN overdueAlarmEnabled INTEGER NOT NULL DEFAULT 1"
          )
          db.execSQL(
            "ALTER TABLE medication_schedules ADD COLUMN overdueMode TEXT NOT NULL DEFAULT 'GRACE_MINUTES'"
          )
          db.execSQL(
            "ALTER TABLE medication_schedules ADD COLUMN overdueGraceMinutes INTEGER NOT NULL DEFAULT 60"
          )
          db.execSQL(
            "ALTER TABLE medication_schedules ADD COLUMN overdueCustomTime TEXT NOT NULL DEFAULT ''"
          )
          db.execSQL(
            "ALTER TABLE drug_catalog ADD COLUMN specsSpecPackList TEXT NOT NULL DEFAULT ''"
          )
          db.execSQL(
            "ALTER TABLE drug_catalog ADD COLUMN category TEXT NOT NULL DEFAULT ''"
          )
        }
      }

    val MIGRATION_6_7 =
      object : Migration(6, 7) {
        override fun migrate(db: SupportSQLiteDatabase) {
          db.execSQL("ALTER TABLE checkup_records ADD COLUMN appointmentType TEXT NOT NULL DEFAULT 'CHECKUP'")
          db.execSQL("ALTER TABLE checkup_records ADD COLUMN hospitalAddress TEXT NOT NULL DEFAULT ''")
          db.execSQL("ALTER TABLE checkup_records ADD COLUMN hospitalLat REAL")
          db.execSQL("ALTER TABLE checkup_records ADD COLUMN hospitalLon REAL")
          db.execSQL("ALTER TABLE hospital_history ADD COLUMN address TEXT NOT NULL DEFAULT ''")
          db.execSQL("ALTER TABLE hospital_history ADD COLUMN latitude REAL")
          db.execSQL("ALTER TABLE hospital_history ADD COLUMN longitude REAL")
        }
      }

    val MIGRATION_7_8 = object : Migration(7, 8) {
      override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE medications ADD COLUMN restockReminderEnabled INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE medication_schedules ADD COLUMN groupId TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE medication_schedules ADD COLUMN groupName TEXT NOT NULL DEFAULT ''")
      }
    }

    fun getInstance(context: Context): MedTraceDatabase =
      instance
        ?: synchronized(this) {
          instance ?: run {
            DatabaseSafetyBackup.backupBeforeOpenIfVersionChanged(context.applicationContext)
            Room.databaseBuilder(
              context.applicationContext,
              MedTraceDatabase::class.java,
              "medtrace.db",
            )
              .addMigrations(MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8)
              .build()
              .also { instance = it }
          }
        }
  }
}
