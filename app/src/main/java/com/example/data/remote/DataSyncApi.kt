package com.example.data.remote

import com.example.BuildConfig
import com.example.data.config.UrlValidator
import com.example.data.logging.DiagnosticLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject

data class SyncReceipt(val revision: Long, val acceptedCount: Int, val serverTimeMillis: Long)
data class SyncPullPayload(val revision: Long, val serverTimeMillis: Long, val archive: JSONObject?)

interface DataSyncApi {
  suspend fun checkHealth(baseUrl: String, bearerToken: String): ConnectionTestResult
  suspend fun pullChanges(baseUrl: String, bearerToken: String): Result<SyncPullPayload>
  suspend fun pushChanges(baseUrl: String, bearerToken: String, archive: JSONObject): Result<SyncReceipt>
}

class SelfHostedDataSyncClient(private val client: okhttp3.OkHttpClient = MedTraceHttpClient.apiClient) : DataSyncApi {
  private suspend fun <T> request(
    baseUrl: String,
    bearerToken: String,
    path: String,
    archive: JSONObject? = null,
    decode: (JSONObject) -> T,
  ): Result<T> = withContext(Dispatchers.IO) {
    runCatching {
      val cleanBase = UrlValidator.normalizeBaseUrl(baseUrl)
      require(UrlValidator.isValidHttpUrl(cleanBase)) { "请输入有效的同步服务器地址" }
      val root = if (cleanBase.endsWith("/health", ignoreCase = true)) cleanBase.dropLast(7) else cleanBase
      val url = "$root/$path".toHttpUrl().newBuilder()
      if (path == "pull") url.addQueryParameter("installId", DiagnosticLogger.getInstallId())
      val builder = Request.Builder().url(url.build()).header("Accept", "application/json")
      if (bearerToken.isNotBlank()) builder.header("Authorization", "Bearer ${bearerToken.trim()}")
      if (archive != null) {
        val body = JSONObject()
          .put("installId", DiagnosticLogger.getInstallId())
          .put("appVersion", BuildConfig.VERSION_NAME)
          .put("schemaVersion", 6)
          .put("clientTimeMillis", System.currentTimeMillis())
          .put("archive", archive)
        builder.post(body.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
      } else {
        builder.get()
      }
      client.newCall(builder.build()).execute().use { response ->
        check(response.isSuccessful) {
          if (response.code in listOf(401, 403)) "同步服务鉴权失败，请核对 Token（HTTP ${response.code}）"
          else "同步服务返回 HTTP ${response.code}"
        }
        if (path == "health") return@use decode(JSONObject())
        val data = JSONObject(response.body?.string().orEmpty())
        check(data.getBoolean("ok")) { "同步服务未确认操作成功" }
        decode(data)
      }
    }
  }

  override suspend fun checkHealth(baseUrl: String, bearerToken: String): ConnectionTestResult {
    val start = System.currentTimeMillis()
    return request(baseUrl, bearerToken, "health") {
      val latency = System.currentTimeMillis() - start
      ConnectionTestResult.Success("同步服务连通正常（${latency}ms）", latency)
    }.getOrElse { ConnectionTestResult.Error(it.localizedMessage ?: "连接失败") }
  }

  override suspend fun pullChanges(baseUrl: String, bearerToken: String) =
    request(baseUrl, bearerToken, "pull") {
      SyncPullPayload(
        it.getLong("revision"), it.getLong("serverTimeMillis"),
        if (it.getBoolean("hasSnapshot")) it.getJSONObject("archive") else null,
      )
    }

  override suspend fun pushChanges(baseUrl: String, bearerToken: String, archive: JSONObject) =
    request(baseUrl, bearerToken, "push", archive) {
      SyncReceipt(it.getLong("revision"), it.getInt("acceptedCount"), it.getLong("serverTimeMillis"))
    }
}
