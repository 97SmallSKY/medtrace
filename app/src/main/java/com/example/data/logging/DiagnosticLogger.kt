package com.example.data.logging

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import com.example.BuildConfig
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStreamWriter
import java.nio.charset.StandardCharsets
import java.security.SecureRandom
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject

object LogTag {
  const val SYNC = "Sync"
  const val UPDATE = "Update"
  const val NOTIFY = "Notify"
  const val AUTH = "Auth"
  const val AI = "AI"
  const val OCR = "OCR"
  const val DB = "DB"
  const val UI = "UI"
  const val CRASH = "Crash"

  val ALL: List<String> = listOf(SYNC, UPDATE, NOTIFY, AUTH, AI, OCR, DB, UI, CRASH)
}

object LogLevel {
  const val INFO = "INFO"
  const val WARN = "WARN"
  const val ERROR = "ERROR"

  val ALL: List<String> = listOf(ERROR, WARN, INFO)
}

data class DiagnosticLogEntry(
  val seq: Long,
  val ts: Long,
  val level: String,
  val tag: String,
  val message: String,
  val error: String? = null,
) {
  fun toJsonObject(): JSONObject =
    JSONObject().apply {
      put("seq", seq)
      put("ts", ts)
      put("level", level)
      put("tag", tag)
      put("message", message)
      if (!error.isNullOrBlank()) {
        put("error", error)
      }
    }

  companion object {
    fun fromJsonLine(line: String): DiagnosticLogEntry? =
      try {
        val obj = JSONObject(line)
        val seq = obj.optLong("seq", -1L)
        if (seq <= 0L) null
        else {
          DiagnosticLogEntry(
            seq = seq,
            ts = obj.optLong("ts", 0L),
            level = obj.optString("level", LogLevel.INFO),
            tag = obj.optString("tag", LogTag.UI),
            message = obj.optString("message", ""),
            error = obj.optString("error", "").takeIf { obj.has("error") && it.isNotBlank() },
          )
        }
      } catch (_: Exception) {
        null
      }
  }
}

data class DiagnosticLogSnapshot(
  val installId: String = "",
  val totalCount: Int = 0,
  val pendingCount: Int = 0,
  val lastSeq: Long = 0L,
  val lastUploadedSeq: Long = 0L,
  val lastUploadedAt: Long = 0L,
  val recentEntries: List<DiagnosticLogEntry> = emptyList(),
)

/**
 * 本地持久化完整诊断与异常日志收集器：
 * - 持久化 16 位十六进制随机 installId、单调递增 seq 与已上报游标 lastUploadedSeq；
 * - 注册全局 Thread.setDefaultUncaughtExceptionHandler 捕获未处理崩溃堆栈；
 * - 完整日志模式（不做脱敏截断），保留完整异常类名、堆栈与上下文（但调用方严禁传入 Authorization Token）；
 * - 写入应用私有目录 filesDir/diagnostics/diagnostic_logs.jsonl，超限自动滚动裁剪。
 */
object DiagnosticLogger {
  private const val PREFS_NAME = "medtrace_diagnostic_meta"
  private const val KEY_INSTALL_ID = "install_id"
  private const val KEY_LAST_SEQ = "last_seq"
  private const val KEY_LAST_UPLOADED_SEQ = "last_uploaded_seq"
  private const val KEY_LAST_UPLOADED_AT = "last_uploaded_at"
  private const val SUBDIR = "diagnostics"
  private const val LOG_FILE_NAME = "diagnostic_logs.jsonl"
  private const val MAX_RETAINED_ENTRIES = 1800
  const val MAX_RETENTION_MILLIS = 3L * 24L * 60L * 60L * 1000L

  internal fun pruneExpiredEntries(entries: List<DiagnosticLogEntry>, nowMillis: Long): List<DiagnosticLogEntry> =
    entries.filter { it.ts > 0L && it.ts >= nowMillis - MAX_RETENTION_MILLIS }

  private const val RECENT_PREVIEW_LIMIT = 400

  private val lock = Any()
  @Volatile private var initialized = false
  private lateinit var prefs: SharedPreferences
  private lateinit var logFile: File
  private var installId: String = ""
  private var lastSeq: Long = 0L
  private var lastUploadedSeq: Long = 0L
  private var lastUploadedAt: Long = 0L
  private val entriesCache = ArrayList<DiagnosticLogEntry>()

  private val _snapshotFlow = MutableStateFlow(DiagnosticLogSnapshot())
  val snapshotFlow: StateFlow<DiagnosticLogSnapshot> = _snapshotFlow.asStateFlow()

  fun init(context: Context) {
    val appCtx = context.applicationContext
    synchronized(lock) {
      if (initialized) return
      prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
      val dir = File(appCtx.filesDir, SUBDIR).apply { mkdirs() }
      logFile = File(dir, LOG_FILE_NAME)

      installId = prefs.getString(KEY_INSTALL_ID, null).orEmpty()
      if (installId.length != 16 || !installId.all { it in '0'..'9' || it in 'a'..'f' }) {
        installId = generateInstallId()
        prefs.edit().putString(KEY_INSTALL_ID, installId).commit()
      }

      lastSeq = prefs.getLong(KEY_LAST_SEQ, 0L)
      lastUploadedSeq = prefs.getLong(KEY_LAST_UPLOADED_SEQ, 0L)
      lastUploadedAt = prefs.getLong(KEY_LAST_UPLOADED_AT, 0L)

      loadFromDiskLocked()
      installUncaughtExceptionHandlerLocked()
      initialized = true
      emitSnapshotLocked()
    }

    info(LogTag.UI, "应用启动完成 (version=${BuildConfig.VERSION_NAME}, installId=$installId)")
  }

  fun getInstallId(): String = synchronized(lock) { installId }

  fun info(tag: String, message: String) {
    append(level = LogLevel.INFO, tag = normalizeTag(tag), message = message, error = null, syncCommit = false)
  }

  fun warn(tag: String, message: String, throwable: Throwable? = null, errorDetail: String? = null) {
    append(
      level = LogLevel.WARN,
      tag = normalizeTag(tag),
      message = message,
      error = buildErrorText(throwable, errorDetail),
      syncCommit = false,
    )
  }

  fun error(tag: String, message: String, throwable: Throwable? = null, errorDetail: String? = null) {
    append(
      level = LogLevel.ERROR,
      tag = normalizeTag(tag),
      message = message,
      error = buildErrorText(throwable, errorDetail),
      syncCommit = false,
    )
  }

  fun getPendingEntries(limit: Int = 200): List<DiagnosticLogEntry> {
    synchronized(lock) {
      if (!initialized) return emptyList()
      pruneLocked(System.currentTimeMillis())
      return entriesCache.filter { it.seq > lastUploadedSeq }.take(limit.coerceAtLeast(1))
    }
  }

  fun hasPendingEntries(): Boolean {
    synchronized(lock) {
      if (!initialized) return false
      pruneLocked(System.currentTimeMillis())
      return entriesCache.any { it.seq > lastUploadedSeq }
    }
  }

  fun markUploadedUpTo(seq: Long, uploadedAtMillis: Long = System.currentTimeMillis()) {
    synchronized(lock) {
      if (!initialized) return
      if (seq > lastUploadedSeq) {
        lastUploadedSeq = seq
      }
      lastUploadedAt = uploadedAtMillis
      prefs
        .edit()
        .putLong(KEY_LAST_UPLOADED_SEQ, lastUploadedSeq)
        .putLong(KEY_LAST_UPLOADED_AT, lastUploadedAt)
        .apply()
      emitSnapshotLocked()
    }
  }

  fun clearAllLogs() {
    synchronized(lock) {
      if (!initialized) return
      entriesCache.clear()
      runCatching {
        if (logFile.exists()) {
          logFile.writeText("", StandardCharsets.UTF_8)
        }
      }
      if (lastSeq > lastUploadedSeq) {
        lastUploadedSeq = lastSeq
        prefs.edit().putLong(KEY_LAST_UPLOADED_SEQ, lastUploadedSeq).apply()
      }
      emitSnapshotLocked()
    }
  }

  fun exportAllAsText(): String {
    synchronized(lock) {
      if (!initialized) return ""
      pruneLocked(System.currentTimeMillis())
      return entriesCache.joinToString("\n") { it.toJsonObject().toString() }
    }
  }

  private fun append(
    level: String,
    tag: String,
    message: String,
    error: String?,
    syncCommit: Boolean,
  ) {
    synchronized(lock) {
      if (!initialized) return
      val nextSeq = lastSeq + 1L
      lastSeq = nextSeq
      val entry =
        DiagnosticLogEntry(
          seq = nextSeq,
          ts = System.currentTimeMillis(),
          level = level,
          tag = tag,
          message = message,
          error = error?.takeIf { it.isNotBlank() },
        )
      entriesCache.add(entry)
      val editor = prefs.edit().putLong(KEY_LAST_SEQ, lastSeq)
      if (syncCommit) editor.commit() else editor.apply()

      if (!pruneLocked(entry.ts)) {
        appendEntryToFileLocked(entry, flushNow = syncCommit)
        emitSnapshotLocked()
      }
    }
  }

  private fun installUncaughtExceptionHandlerLocked() {
    val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
    Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
      try {
        val fullError = buildErrorText(throwable, null)
        append(
          level = LogLevel.ERROR,
          tag = LogTag.CRASH,
          message = "UncaughtException on thread=${thread.name} (id=${thread.id}): ${throwable.javaClass.name}: ${throwable.message.orEmpty()}",
          error = fullError,
          syncCommit = true,
        )
      } catch (_: Throwable) {
        // Never swallow or break default crash propagation
      } finally {
        previousHandler?.uncaughtException(thread, throwable)
      }
    }
  }

  private fun loadFromDiskLocked() {
    entriesCache.clear()
    if (!logFile.exists()) return
    runCatching {
      logFile.bufferedReader(StandardCharsets.UTF_8).useLines { lines ->
        lines.forEach { line ->
          val trimmed = line.trim()
          if (trimmed.isNotEmpty()) {
            DiagnosticLogEntry.fromJsonLine(trimmed)?.let { entriesCache.add(it) }
          }
        }
      }
    }
    val maxSeq = maxOf(lastUploadedSeq, entriesCache.maxOfOrNull { it.seq } ?: 0L)
    if (maxSeq > lastSeq) {
      lastSeq = maxSeq
      prefs.edit().putLong(KEY_LAST_SEQ, lastSeq).commit()
    }
    pruneLocked(System.currentTimeMillis(), scanAll = true)
  }

  private fun appendEntryToFileLocked(entry: DiagnosticLogEntry, flushNow: Boolean) {
    runCatching {
      if (logFile.parentFile?.exists() != true) {
        logFile.parentFile?.mkdirs()
      }
      FileOutputStream(logFile, true).use { fos ->
        OutputStreamWriter(fos, StandardCharsets.UTF_8).use { writer ->
          writer.write(entry.toJsonObject().toString())
          writer.write("\n")
          writer.flush()
        }
        if (flushNow) {
          runCatching { fos.fd.sync() }
        }
      }
    }
  }

  private fun pruneLocked(nowMillis: Long, scanAll: Boolean = false): Boolean {
    val oldest = entriesCache.firstOrNull() ?: return false
    if (!scanAll && entriesCache.size <= MAX_RETAINED_ENTRIES &&
      oldest.ts > 0L && oldest.ts >= nowMillis - MAX_RETENTION_MILLIS) return false
    val trimmed = pruneExpiredEntries(entriesCache, nowMillis).takeLast(MAX_RETAINED_ENTRIES)
    if (trimmed.size == entriesCache.size) return false
    entriesCache.clear()
    entriesCache.addAll(trimmed)
    runCatching {
      FileOutputStream(logFile, false).use { fos ->
        OutputStreamWriter(fos, StandardCharsets.UTF_8).use { writer ->
          entriesCache.forEach { item ->
            writer.write(item.toJsonObject().toString())
            writer.write("\n")
          }
          writer.flush()
        }
      }
    }
    emitSnapshotLocked()
    return true
  }

  private fun emitSnapshotLocked() {
    val pending = entriesCache.count { it.seq > lastUploadedSeq }
    val recent = entriesCache.takeLast(RECENT_PREVIEW_LIMIT).asReversed()
    _snapshotFlow.value =
      DiagnosticLogSnapshot(
        installId = installId,
        totalCount = entriesCache.size,
        pendingCount = pending,
        lastSeq = lastSeq,
        lastUploadedSeq = lastUploadedSeq,
        lastUploadedAt = lastUploadedAt,
        recentEntries = recent,
      )
  }

  private fun normalizeTag(raw: String): String =
    if (raw in LogTag.ALL) raw else LogTag.UI

  private fun buildErrorText(throwable: Throwable?, errorDetail: String?): String? {
    val parts = mutableListOf<String>()
    if (!errorDetail.isNullOrBlank()) {
      parts.add(errorDetail)
    }
    if (throwable != null) {
      val header = "${throwable.javaClass.name}: ${throwable.message.orEmpty()}"
      val trace = Log.getStackTraceString(throwable).trim()
      parts.add(if (trace.isNotBlank()) trace else header)
    }
    return parts.joinToString("\n").takeIf { it.isNotBlank() }
  }

  private fun generateInstallId(): String {
    val bytes = ByteArray(8)
    SecureRandom().nextBytes(bytes)
    return bytes.joinToString("") { "%02x".format(it.toInt() and 0xFF) }
  }
}
