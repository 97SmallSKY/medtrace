package com.example.data.logging

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import com.example.BuildConfig
import com.example.data.config.AppConfig
import com.example.data.config.UrlValidator
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

sealed interface LogUploadResult {
  data object NothingToUpload : LogUploadResult
  data class Success(val uploadedCount: Int, val lastSeq: Long, val httpCode: Int) : LogUploadResult
  data class Error(val message: String, val httpCode: Int? = null) : LogUploadResult
}

/**
 * 完整诊断日志增量上报客户端（严格对齐线上协议）：
 * - POST {logServer.uploadUrl}
 * - Header: Authorization: Bearer <logServer.token>, Content-Type: application/json; charset=utf-8
 * - 独立 OkHttpClient: followRedirects(false), followSslRedirects(false), retryOnConnectionFailure(false)
 * - 仅收到 HTTP 2xx 时推进 lastUploadedSeq 游标；401/403 提示检查 Token；其他非 2xx 不推进游标。
 */
object DiagnosticLogUploader {
  private const val BATCH_SIZE = 200
  private const val MAX_BATCHES_PER_RUN = 10
  private const val AUTO_SYNC_MIN_INTERVAL_MS = 120_000L

  private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
  private val uploadingFlag = AtomicBoolean(false)
  @Volatile private var lastAutoSyncAttemptAt: Long = 0L

  private val client: OkHttpClient by lazy {
    OkHttpClient.Builder()
      .connectTimeout(15, TimeUnit.SECONDS)
      .readTimeout(30, TimeUnit.SECONDS)
      .writeTimeout(30, TimeUnit.SECONDS)
      .followRedirects(false)
      .followSslRedirects(false)
      .retryOnConnectionFailure(false)
      .build()
  }

  fun isNetworkConnected(context: Context): Boolean {
    return try {
      val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
      val network = cm.activeNetwork ?: return false
      val caps = cm.getNetworkCapabilities(network) ?: return false
      caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    } catch (_: Exception) {
      false
    }
  }

  /**
   * 前台/启动静默增量上报：仅在开关启用、配置合法、存在待传日志且已联网时执行一次，严禁后台轮询。
   */
  suspend fun syncPendingIfAutoEnabled(context: Context, config: AppConfig): LogUploadResult? {
    if (!config.logAutoSyncEnabled) return null
    val uploadUrl = config.logUploadUrl.trim()
    if (!UrlValidator.isValidHttpUrl(uploadUrl)) return null
    if (!DiagnosticLogger.hasPendingEntries()) return null
    if (!isNetworkConnected(context)) return null

    val now = System.currentTimeMillis()
    if (now - lastAutoSyncAttemptAt < AUTO_SYNC_MIN_INTERVAL_MS) return null
    lastAutoSyncAttemptAt = now

    return uploadPendingLogs(uploadUrl = uploadUrl, bearerToken = config.logBearerToken)
  }

  /**
   * 增量上传所有 seq > lastUploadedSeq 的日志（按批发送，收到 HTTP 2xx 推进游标）。
   */
  suspend fun uploadPendingLogs(
    uploadUrl: String,
    bearerToken: String,
  ): LogUploadResult =
    withContext(Dispatchers.IO) {
      val cleanUrl = uploadUrl.trim()
      if (!UrlValidator.isValidHttpUrl(cleanUrl)) {
        return@withContext LogUploadResult.Error("请先配置合法的 http:// 或 https:// 日志上报地址")
      }
      if (!uploadingFlag.compareAndSet(false, true)) {
        return@withContext LogUploadResult.Error("日志正在上传中，请稍候")
      }

      try {
        var totalUploaded = 0
        var latestUploadedSeq = 0L
        var lastHttpCode = 200

        repeat(MAX_BATCHES_PER_RUN) {
          val batch = DiagnosticLogger.getPendingEntries(limit = BATCH_SIZE)
          if (batch.isEmpty()) {
            return@withContext if (totalUploaded == 0) {
              LogUploadResult.NothingToUpload
            } else {
              LogUploadResult.Success(totalUploaded, latestUploadedSeq, lastHttpCode)
            }
          }

          val payloadJson = buildRequestBodyJson(batch)
          val requestBuilder =
            Request.Builder()
              .url(cleanUrl)
              .header("Content-Type", "application/json; charset=utf-8")
              .post(payloadJson.toRequestBody(JSON_MEDIA_TYPE))
          if (bearerToken.isNotBlank()) {
            requestBuilder.header("Authorization", "Bearer ${bearerToken.trim()}")
          }

          client.newCall(requestBuilder.build()).execute().use { response ->
            val code = response.code
            val respBody = response.body?.string().orEmpty()
            when {
              code in 200..299 -> {
                val batchMaxSeq = batch.last().seq
                DiagnosticLogger.markUploadedUpTo(batchMaxSeq)
                totalUploaded += batch.size
                latestUploadedSeq = batchMaxSeq
                lastHttpCode = code
              }
              code == 401 || code == 403 -> {
                return@withContext LogUploadResult.Error(
                  message = "日志服务鉴权失败（HTTP $code），请检查日志 Token",
                  httpCode = code,
                )
              }
              else -> {
                val snippet = respBody.trim().take(120).ifBlank { response.message }
                return@withContext LogUploadResult.Error(
                  message = "日志上传失败（HTTP $code）：$snippet",
                  httpCode = code,
                )
              }
            }
          }
        }

        if (totalUploaded > 0) {
          LogUploadResult.Success(totalUploaded, latestUploadedSeq, lastHttpCode)
        } else {
          LogUploadResult.NothingToUpload
        }
      } catch (e: Exception) {
        LogUploadResult.Error("日志上传网络异常：${e.javaClass.simpleName}: ${e.localizedMessage.orEmpty()}")
      } finally {
        uploadingFlag.set(false)
      }
    }

  internal fun buildRequestBodyJson(entries: List<DiagnosticLogEntry>): String {
    val entriesArray = JSONArray()
    entries.forEach { entry ->
      entriesArray.put(entry.toJsonObject())
    }
    return JSONObject()
      .put("installId", DiagnosticLogger.getInstallId())
      .put("appVersion", BuildConfig.VERSION_NAME)
      .put("device", "Android ${Build.VERSION.RELEASE} (${Build.MODEL})")
      .put("entries", entriesArray)
      .toString()
  }
}
