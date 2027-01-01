package com.example.data.local

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.room.withTransaction
import kotlinx.coroutines.flow.first

internal val Context.appMetaDataStore by preferencesDataStore(name = "medtrace_meta")

object SeedDataManager {
  private val KEY_DRUG_CATALOG_VERSION = intPreferencesKey("drug_catalog_seed_version")
  private const val CURRENT_CATALOG_VERSION = 2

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
    ensureDrugCatalogUpToDate(context, db)
  }
}
