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
  version = 4,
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

    fun getInstance(context: Context): MedTraceDatabase =
      instance
        ?: synchronized(this) {
          instance
            ?: Room.databaseBuilder(
                context.applicationContext,
                MedTraceDatabase::class.java,
                "medtrace.db",
              )
              .addMigrations(MIGRATION_2_3, MIGRATION_3_4)
              .fallbackToDestructiveMigration(dropAllTables = true)
              .build()
              .also { instance = it }
        }
  }
}
