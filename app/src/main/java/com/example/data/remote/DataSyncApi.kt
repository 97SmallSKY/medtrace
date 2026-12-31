package com.example.data.remote

import com.example.data.config.UrlValidator
import com.example.data.logging.DiagnosticLogger
import com.example.data.logging.LogTag
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request

/**
 * 预留自建数据同步（REST API / 后端对接 PostgreSQL）数据结构与接口契约。
 * 当前版本实现 GET /health 连通性测试；全量拉推合并逻辑后续按该契约接入。
 */
data class SyncCursor(
  val cursorToken: String = "",
  val updatedAtMillis: Long = 0L,
)

data class SyncPushPayload(
  val installId: String,
  val schemaVersion: Int,
  val changedEntitiesJson: String,
)

data class SyncPullPayload(
  val nextCursor: SyncCursor,
  val changedEntitiesJson: String,
  val hasMore: Boolean = false,
)

data class SyncReceipt(
  val acceptedCount: Int,
  val serverTimeMillis: Long,
  val nextCursor: SyncCursor,
)

interface DataSyncApi {
  suspend fun checkHealth(baseUrl: String, bearerToken: String): ConnectionTestResult

  suspend fun pullChanges(
    baseUrl: String,
    bearerToken: String,
    cursor: SyncCursor,
  ): Result<SyncPullPayload>

  suspend fun pushChanges(
    baseUrl: String,
    bearerToken: String,
    payload: SyncPushPayload,
  ): Result<SyncReceipt>
}

object SelfHostedDataSyncClient : DataSyncApi {
  override suspend fun checkHealth(
    baseUrl: String,
    bearerToken: String,
  ): ConnectionTestResult =
    withContext(Dispatchers.IO) {
      val cleanBase = UrlValidator.normalizeBaseUrl(baseUrl)
      if (!UrlValidator.isValidHttpUrl(cleanBase)) {
        return@withContext ConnectionTestResult.Error("请输入合法的 http:// 或 https:// 同步服务器地址")
      }

      val endpoint =
        if (cleanBase.endsWith("/health", ignoreCase = true)) cleanBase else "$cleanBase/health"
      val startMs = System.currentTimeMillis()
      try {
        val reqBuilder =
          Request.Builder()
            .url(endpoint)
            .addHeader("Accept", "application/json")
            .get()
        if (bearerToken.isNotBlank()) {
          reqBuilder.addHeader("Authorization", "Bearer ${bearerToken.trim()}")
        }
        MedTraceHttpClient.apiClient.newCall(reqBuilder.build()).execute().use { response ->
          val latency = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
          val bodyText = response.body?.string().orEmpty().trim()
          when {
            response.isSuccessful -> {
              DiagnosticLogger.info(LogTag.SYNC, "Sync /health 连通正常: url=$endpoint, code=${response.code}, latency=${latency}ms")
              ConnectionTestResult.Success("同步服务连通正常（HTTP ${response.code} · ${latency}ms）", latency)
            }
            response.code == 401 || response.code == 403 -> {
              val msg = "同步服务鉴权失败（HTTP ${response.code}），请核对同步 Token"
              DiagnosticLogger.warn(LogTag.SYNC, "Sync /health 鉴权失败: url=$endpoint, code=${response.code}")
              ConnectionTestResult.Error(msg)
            }
            else -> {
              val msg = "同步服务返回 HTTP ${response.code}：${bodyText.take(120).ifBlank { response.message }}"
              DiagnosticLogger.warn(LogTag.SYNC, "Sync /health 响应异常: url=$endpoint, code=${response.code}, body=$bodyText")
              ConnectionTestResult.Error(msg)
            }
          }
        }
      } catch (e: Exception) {
        val msg = "同步服务网络错误：${e.javaClass.simpleName}: ${e.localizedMessage.orEmpty()}"
        DiagnosticLogger.error(LogTag.SYNC, "Sync /health 请求异常: url=$endpoint", throwable = e)
        ConnectionTestResult.Error(msg)
      }
    }

  override suspend fun pullChanges(
    baseUrl: String,
    bearerToken: String,
    cursor: SyncCursor,
  ): Result<SyncPullPayload> =
    Result.failure(UnsupportedOperationException("自建同步拉取协议已预留，待后端 PG 接口上线后启用"))

  override suspend fun pushChanges(
    baseUrl: String,
    bearerToken: String,
    payload: SyncPushPayload,
  ): Result<SyncReceipt> =
    Result.failure(UnsupportedOperationException("自建同步推送协议已预留，待后端 PG 接口上线后启用"))
}
