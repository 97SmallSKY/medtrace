package com.example.data.local

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import com.example.BuildConfig
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

object DatabaseSafetyBackup {
  private const val NAME = "medtrace.db"

  fun listBackups(context: Context): List<File> =
    File(context.filesDir, "db_backups").listFiles().orEmpty()
      .filter { !it.name.startsWith(".") && it.resolve(NAME).length() > 0 }
      .sortedByDescending { it.lastModified() }

  fun backupBeforeOpenIfVersionChanged(context: Context) {
    val prefs = context.getSharedPreferences("medtrace_db_safety", Context.MODE_PRIVATE)
    val lastVer = prefs.getInt("last_opened_version_code", -1)
    if (lastVer == BuildConfig.VERSION_CODE) return
    if (context.getDatabasePath(NAME).length() > 0) {
      snapshot(context, "version_change", lastVer)
    }
    prefs.edit().putInt("last_opened_version_code", BuildConfig.VERSION_CODE).apply()
  }

  fun createSnapshotBeforeRiskyAction(context: Context, db: MedTraceDatabase?, reason: String): File? {
    if (context.getDatabasePath(NAME).length() == 0L) return null
    val sqlite = db?.openHelper?.writableDatabase
    // Android 的查询在移动游标时才执行。未能刷盘时一并保留 WAL。
    runCatching { sqlite?.query("PRAGMA wal_checkpoint(FULL)")?.use { it.moveToFirst() } }
    sqlite?.beginTransactionNonExclusive()
    return try {
      snapshot(context, reason, BuildConfig.VERSION_CODE)
    } finally {
      sqlite?.endTransaction()
    }
  }

  private fun snapshot(context: Context, reason: String, fromVersion: Int): File {
    val now = System.currentTimeMillis()
    val version = BuildConfig.VERSION_CODE
    val prefix = if (reason == "version_change") "v${fromVersion}_to_v$version" else reason
    val dir = File(context.filesDir, "db_backups/${prefix}_$now")
    val temp = File(dir.parentFile, ".${dir.name}")
    if (!temp.mkdirs()) throw IOException("无法创建本地备份目录")
    try {
      var bytes = 0L
      for (suffix in listOf("", "-wal", "-shm")) {
        val source = context.getDatabasePath(NAME + suffix)
        if (suffix.isEmpty() || source.exists()) bytes += source.copyTo(temp.resolve(source.name)).length()
      }
      temp.resolve("meta.json").writeText(
        JSONObject().put("reason", reason).put("createdAt", now)
          .put("fromVersionCode", fromVersion).put("toVersionCode", version).put("sizeBytes", bytes).toString()
      )
      if (!temp.renameTo(dir)) throw IOException("无法保存本地备份")
    } finally {
      if (temp.exists()) temp.deleteRecursively()
    }
    listBackups(context).drop(5).forEach { it.deleteRecursively() }
    return dir
  }

  suspend fun restoreFromLatestBackup(
    context: Context,
    targetDb: MedTraceDatabase,
    backup: File? = null,
  ): Result<String> = withContext(Dispatchers.IO) {
    runCatching {
      val dir = backup ?: listBackups(context).firstOrNull() ?: error("暂无本地自动备份")
      val backupFile = dir.resolve(NAME)
      val archive = SQLiteDatabase.openDatabase(backupFile.absolutePath, null, SQLiteDatabase.OPEN_READONLY).use { source ->
        CloudArchiveSyncManager.readArchive { sql -> source.rawQuery(sql, null) }
      }
      val count = CloudArchiveSyncManager.mergeArchiveJsonNonDestructive(context, targetDb, archive)
      "已从本地备份合并 $count 条记录"
    }.onFailure { if (it is CancellationException) throw it }
  }
}
