package com.example.data.remote

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.example.BuildConfig
import com.example.data.config.UrlValidator
import com.example.data.logging.DiagnosticLogger
import com.example.data.logging.LogTag
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject

/**
 * 统一网络客户端：严禁打印 Authorization Header 或敏感 Body 日志。
 */
object MedTraceHttpClient {
  val apiClient: OkHttpClient by lazy {
    OkHttpClient.Builder()
      .connectTimeout(15, TimeUnit.SECONDS)
      .readTimeout(30, TimeUnit.SECONDS)
      .writeTimeout(30, TimeUnit.SECONDS)
      .followRedirects(true)
      .build()
  }

  val downloadClient: OkHttpClient by lazy {
    OkHttpClient.Builder()
      .connectTimeout(20, TimeUnit.SECONDS)
      .readTimeout(120, TimeUnit.SECONDS)
      .followRedirects(true)
      .build()
  }
}

sealed interface ConnectionTestResult {
  data class Success(val message: String, val latencyMs: Long) : ConnectionTestResult
  data class Error(val message: String) : ConnectionTestResult
}

object ServerConnectionTester {
  /**
   * 对 OpenAI 兼容接口发起真实 GET /models 连通性测试（自动兼容是否携带 /v1 后缀）。
   */
  suspend fun testAiServer(
    baseUrl: String,
    bearerToken: String,
    model: String,
  ): ConnectionTestResult =
    withContext(Dispatchers.IO) {
      val cleanBase = UrlValidator.normalizeBaseUrl(baseUrl)
      if (!UrlValidator.isValidHttpUrl(cleanBase)) {
        return@withContext ConnectionTestResult.Error("请输入合法的 http:// 或 https:// 服务器地址")
      }
      if (bearerToken.isBlank()) {
        return@withContext ConnectionTestResult.Error("请先填写 AI 服务器 Bearer Token")
      }

      val candidates =
        if (cleanBase.endsWith("/v1")) listOf("$cleanBase/models")
        else listOf("$cleanBase/v1/models", "$cleanBase/models")

      var lastError = "无法连接到 AI 服务器"
      val startMs = System.currentTimeMillis()

      for (endpoint in candidates) {
        try {
          val request =
            Request.Builder()
              .url(endpoint)
              .addHeader("Authorization", "Bearer ${bearerToken.trim()}")
              .addHeader("Accept", "application/json")
              .get()
              .build()
          MedTraceHttpClient.apiClient.newCall(request).execute().use { response ->
            val latency = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
            val bodyText = response.body?.string().orEmpty()
            when {
              response.isSuccessful -> {
                val modelCount = parseModelCount(bodyText)
                val containsTarget =
                  model.isNotBlank() && bodyText.contains(model.trim(), ignoreCase = true)
                val detail =
                  buildString {
                    append("连接成功（HTTP ${response.code} · ${latency}ms）")
                    if (modelCount > 0) append("，发现 $modelCount 个模型")
                    if (containsTarget) append("，包含当前模型")
                  }
                return@withContext ConnectionTestResult.Success(detail, latency)
              }
              response.code == 401 || response.code == 403 -> {
                return@withContext ConnectionTestResult.Error(
                  "鉴权失败（HTTP ${response.code}），请检查 Bearer Token 是否有效"
                )
              }
              response.code == 404 && endpoint != candidates.last() -> {
                lastError = "未找到模型列表接口（HTTP 404），正在尝试备用路径"
              }
              else -> {
                lastError = "服务器返回 HTTP ${response.code}：${bodyText.take(100).ifBlank { response.message }}"
              }
            }
          }
        } catch (e: Exception) {
          lastError = "网络错误：${e.localizedMessage ?: e.javaClass.simpleName}"
          DiagnosticLogger.error(LogTag.AI, "AI 连通性测试网络异常: endpoint=$endpoint", throwable = e)
        }
      }
      DiagnosticLogger.warn(LogTag.AI, "AI 连通性测试失败: baseUrl=$cleanBase, reason=$lastError")
      ConnectionTestResult.Error(lastError)
    }

  /**
   * 对自建病历图片存储服务器发起真实连通性与鉴权测试。
   */
  suspend fun testImageServer(
    baseUrl: String,
    bearerToken: String,
  ): ConnectionTestResult =
    withContext(Dispatchers.IO) {
      val cleanBase = UrlValidator.normalizeBaseUrl(baseUrl)
      if (!UrlValidator.isValidHttpUrl(cleanBase)) {
        return@withContext ConnectionTestResult.Error("请输入合法的 http:// 或 https:// 图床地址")
      }

      val candidates = listOf("$cleanBase/health", cleanBase)
      var lastError = "无法连接到病历图片服务器"
      val startMs = System.currentTimeMillis()

      for (endpoint in candidates) {
        try {
          val builder = Request.Builder().url(endpoint).get()
          if (bearerToken.isNotBlank()) {
            builder.addHeader("Authorization", "Bearer ${bearerToken.trim()}")
          }
          MedTraceHttpClient.apiClient.newCall(builder.build()).execute().use { response ->
            val latency = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
            when {
              response.isSuccessful -> {
                return@withContext ConnectionTestResult.Success(
                  "图床连通正常（HTTP ${response.code} · ${latency}ms）",
                  latency,
                )
              }
              response.code == 401 || response.code == 403 -> {
                return@withContext ConnectionTestResult.Error(
                  "图床鉴权失败（HTTP ${response.code}），请核对 Token"
                )
              }
              response.code == 405 -> {
                // 部分纯上传接口仅接受 POST，说明服务在线可达
                return@withContext ConnectionTestResult.Success(
                  "图床服务在线（HTTP 405 · ${latency}ms，仅接受上传请求）",
                  latency,
                )
              }
              response.code == 404 && endpoint != candidates.last() -> {
                lastError = "健康检查路径不存在，尝试根路径"
              }
              else -> {
                lastError = "图床返回 HTTP ${response.code}（${response.message}）"
              }
            }
          }
        } catch (e: Exception) {
          lastError = "网络错误：${e.localizedMessage ?: e.javaClass.simpleName}"
          DiagnosticLogger.error(LogTag.OCR, "图床连通性测试网络异常: endpoint=$endpoint", throwable = e)
        }
      }
      DiagnosticLogger.warn(LogTag.OCR, "图床连通性测试失败: baseUrl=$cleanBase, reason=$lastError")
      ConnectionTestResult.Error(lastError)
    }

  /**
   * 从 OpenAI 兼容接口动态拉取可用模型 ID 列表（GET /v1/models）。
   */
  suspend fun fetchAvailableModels(
    baseUrl: String,
    bearerToken: String,
  ): Result<List<String>> =
    withContext(Dispatchers.IO) {
      val cleanBase = UrlValidator.normalizeBaseUrl(baseUrl)
      if (!UrlValidator.isValidHttpUrl(cleanBase)) {
        return@withContext Result.failure(IllegalArgumentException("请输入合法的 http:// 或 https:// 服务器地址"))
      }
      if (bearerToken.isBlank()) {
        return@withContext Result.failure(IllegalArgumentException("请先填写 Bearer Token"))
      }

      val candidates =
        if (cleanBase.endsWith("/v1")) listOf("$cleanBase/models")
        else listOf("$cleanBase/v1/models", "$cleanBase/models")

      var lastErr: Exception = IllegalStateException("无法拉取模型列表")
      for (endpoint in candidates) {
        try {
          val request =
            Request.Builder()
              .url(endpoint)
              .addHeader("Authorization", "Bearer ${bearerToken.trim()}")
              .addHeader("Accept", "application/json")
              .get()
              .build()
          MedTraceHttpClient.apiClient.newCall(request).execute().use { response ->
            val bodyText = response.body?.string().orEmpty()
            if (response.isSuccessful) {
              val ids = parseModelIds(bodyText)
              return@withContext if (ids.isNotEmpty()) Result.success(ids)
              else Result.failure(IllegalStateException("服务器返回成功但未包含模型列表"))
            } else if (response.code == 401 || response.code == 403) {
              return@withContext Result.failure(IllegalStateException("鉴权失败（HTTP ${response.code}），请核对 Token"))
            } else {
              lastErr = IllegalStateException("HTTP ${response.code}：${response.message}")
            }
          }
        } catch (e: Exception) {
          lastErr = e
        }
      }
      Result.failure(lastErr)
    }

  private fun parseModelIds(jsonText: String): List<String> {
    return try {
      val root = JSONObject(jsonText)
      val arr = root.optJSONArray("data") ?: return emptyList()
      buildList {
        for (i in 0 until arr.length()) {
          val item = arr.optJSONObject(i) ?: continue
          val id = item.optString("id").trim()
          if (id.isNotEmpty()) add(id)
        }
      }.distinct().sorted()
    } catch (_: Exception) {
      emptyList()
    }
  }

  private fun parseModelCount(jsonText: String): Int = parseModelIds(jsonText).size
}

/**
 * 预留后端 Token 交换接口契约：将 Credential Manager 获取的 Google ID Token 兑换为自建业务 Session Token。
 */
object AuthExchangeClient {
  data class ExchangeResult(val success: Boolean, val sessionToken: String = "", val message: String = "")

  suspend fun exchangeGoogleIdToken(exchangeUrl: String, idToken: String): ExchangeResult =
    withContext(Dispatchers.IO) {
      val cleanUrl = UrlValidator.normalizeBaseUrl(exchangeUrl)
      if (!UrlValidator.isValidHttpUrl(cleanUrl)) {
        return@withContext ExchangeResult(false, message = "Token 交换接口地址无效")
      }
      try {
        val payload =
          JSONObject()
            .put("provider", "google")
            .put("id_token", idToken)
            .toString()
        val request =
          Request.Builder()
            .url(cleanUrl)
            .post(payload.toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()
        MedTraceHttpClient.apiClient.newCall(request).execute().use { response ->
          val body = response.body?.string().orEmpty()
          if (response.isSuccessful) {
            val token =
              try {
                val obj = JSONObject(body)
                obj.optString("session_token").ifBlank { obj.optString("token") }
              } catch (_: Exception) {
                ""
              }
            ExchangeResult(true, sessionToken = token, message = "已完成后端 Token 交换")
          } else {
            ExchangeResult(false, message = "Token 交换返回 HTTP ${response.code}")
          }
        }
      } catch (e: Exception) {
        ExchangeResult(false, message = "Token 交换失败：${e.localizedMessage ?: "网络异常"}")
      }
    }
}

data class GitHubReleaseInfo(
  val tagName: String,
  val normalizedVersion: String,
  val releaseNotes: String,
  val htmlUrl: String,
  val apkDownloadUrl: String,
  val apkAssetName: String,
  val apkSizeBytes: Long,
  val hasNewerVersion: Boolean,
)

sealed interface GitHubCheckResult {
  data class Success(val release: GitHubReleaseInfo) : GitHubCheckResult
  data class Error(val message: String) : GitHubCheckResult
}

object GitHubUpdater {
  private const val UPDATES_SUBDIR = "updates"

  suspend fun checkLatestRelease(repo: String): GitHubCheckResult =
    withContext(Dispatchers.IO) {
      val cleanRepo = repo.trim()
      if (!UrlValidator.isValidGithubRepo(cleanRepo)) {
        return@withContext GitHubCheckResult.Error("仓库格式应为 owner/repo，例如 97SmallSKY/medtrace")
      }
      val url = "https://api.github.com/repos/$cleanRepo/releases/latest"
      try {
        val request =
          Request.Builder()
            .url(url)
            .addHeader("Accept", "application/vnd.github+json")
            .addHeader("User-Agent", "MedTrace-Android/${BuildConfig.VERSION_NAME}")
            .get()
            .build()
        MedTraceHttpClient.apiClient.newCall(request).execute().use { response ->
          val body = response.body?.string().orEmpty()
          if (response.code == 404) {
            return@withContext GitHubCheckResult.Error("未找到正式 Release 版本（HTTP 404）")
          }
          if (!response.isSuccessful) {
            return@withContext GitHubCheckResult.Error("检查更新失败（HTTP ${response.code}）")
          }
          val root = JSONObject(body)
          val tagName = root.optString("tag_name").trim()
          if (tagName.isEmpty()) {
            return@withContext GitHubCheckResult.Error("Release 信息缺少版本号")
          }
          val releaseNotes = root.optString("body").trim()
          val htmlUrl = root.optString("html_url").trim()
          val assets = root.optJSONArray("assets")

          var apkUrl = ""
          var apkName = ""
          var apkSize = 0L
          if (assets != null) {
            for (i in 0 until assets.length()) {
              val asset = assets.optJSONObject(i) ?: continue
              val name = asset.optString("name")
              if (name.endsWith(".apk", ignoreCase = true)) {
                apkName = name
                apkUrl = asset.optString("browser_download_url")
                apkSize = asset.optLong("size", 0L)
                break
              }
            }
          }

          val isNewer = isVersionNewer(remote = tagName, current = BuildConfig.VERSION_NAME)
          DiagnosticLogger.info(LogTag.UPDATE, "检查更新成功: repo=$cleanRepo, latest=$tagName, current=${BuildConfig.VERSION_NAME}, hasNewer=$isNewer")
          GitHubCheckResult.Success(
            GitHubReleaseInfo(
              tagName = tagName,
              normalizedVersion = tagName.removePrefix("v").removePrefix("V"),
              releaseNotes = releaseNotes,
              htmlUrl = htmlUrl,
              apkDownloadUrl = apkUrl,
              apkAssetName = apkName.ifBlank { "medtrace-$tagName.apk" },
              apkSizeBytes = apkSize,
              hasNewerVersion = isNewer,
            )
          )
        }
      } catch (e: Exception) {
        DiagnosticLogger.error(LogTag.UPDATE, "检查 GitHub Release 更新异常: repo=$cleanRepo", throwable = e)
        GitHubCheckResult.Error("检查更新失败：${e.localizedMessage ?: e.javaClass.simpleName}")
      }
    }

  suspend fun downloadApk(
    context: Context,
    downloadUrl: String,
    fileName: String,
    onProgress: (Float) -> Unit,
  ): Result<File> =
    withContext(Dispatchers.IO) {
      if (!UrlValidator.isValidHttpUrl(downloadUrl)) {
        return@withContext Result.failure(IllegalArgumentException("APK 下载地址无效"))
      }
      try {
        val updatesDir = File(context.cacheDir, UPDATES_SUBDIR).apply { mkdirs() }
        // Clean old APK files to save storage
        updatesDir.listFiles()?.forEach { old ->
          if (old.isFile && old.name.endsWith(".apk", ignoreCase = true)) old.delete()
        }
        val safeName = fileName.replace(Regex("[^A-Za-z0-9._-]"), "_").let {
          if (it.endsWith(".apk", ignoreCase = true)) it else "$it.apk"
        }
        val targetFile = File(updatesDir, safeName)
        if (!targetFile.canonicalPath.startsWith(updatesDir.canonicalPath + File.separator)) {
          return@withContext Result.failure(SecurityException("非法的更新包路径"))
        }

        val request =
          Request.Builder()
            .url(downloadUrl)
            .addHeader("User-Agent", "MedTrace-Android/${BuildConfig.VERSION_NAME}")
            .get()
            .build()
        MedTraceHttpClient.downloadClient.newCall(request).execute().use { response ->
          if (!response.isSuccessful) {
            return@withContext Result.failure(IllegalStateException("下载失败（HTTP ${response.code}）"))
          }
          val body = response.body ?: return@withContext Result.failure(IllegalStateException("响应体为空"))
          val totalBytes = body.contentLength()
          var downloaded = 0L
          var lastReported = -1f

          body.byteStream().use { input ->
            FileOutputStream(targetFile).use { output ->
              val buffer = ByteArray(16 * 1024)
              while (true) {
                val read = input.read(buffer)
                if (read == -1) break
                output.write(buffer, 0, read)
                downloaded += read
                if (totalBytes > 0L) {
                  val progress = (downloaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
                  if (progress - lastReported >= 0.02f || progress >= 1f) {
                    lastReported = progress
                    onProgress(progress)
                  }
                }
              }
            }
          }
          onProgress(1f)
          DiagnosticLogger.info(LogTag.UPDATE, "APK 下载完成: file=${targetFile.name}, bytes=$downloaded")
          Result.success(targetFile)
        }
      } catch (e: Exception) {
        DiagnosticLogger.error(LogTag.UPDATE, "APK 下载异常: url=$downloadUrl", throwable = e)
        Result.failure(e)
      }
    }

  fun canInstallPackages(context: Context): Boolean {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      context.packageManager.canRequestPackageInstalls()
    } else true
  }

  fun openUnknownSourcesSettings(context: Context) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      val intent =
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply {
          data = Uri.parse("package:${context.packageName}")
          addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
      context.startActivity(intent)
    }
  }

  fun launchApkInstaller(context: Context, apkFile: File): Boolean {
    return try {
      val updatesDir = File(context.cacheDir, UPDATES_SUBDIR)
      if (!apkFile.exists() || !apkFile.canonicalPath.startsWith(updatesDir.canonicalPath + File.separator)) {
        return false
      }
      val uri =
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apkFile)
      val intent =
        Intent(Intent.ACTION_VIEW).apply {
          setDataAndType(uri, "application/vnd.android.package-archive")
          addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
      context.startActivity(intent)
      true
    } catch (_: Exception) {
      false
    }
  }

  fun isVersionNewer(remote: String, current: String): Boolean {
    val rParts = parseNumericParts(remote)
    val cParts = parseNumericParts(current)
    val maxLen = maxOf(rParts.size, cParts.size)
    for (i in 0 until maxLen) {
      val r = rParts.getOrElse(i) { 0 }
      val c = cParts.getOrElse(i) { 0 }
      if (r != c) return r > c
    }
    return false
  }

  private fun parseNumericParts(version: String): List<Int> {
    val clean = version.trim().removePrefix("v").removePrefix("V").substringBefore("-")
    return clean.split(".").map { it.toIntOrNull() ?: 0 }
  }

  fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return ""
    val mb = bytes / (1024.0 * 1024.0)
    return if (mb >= 1.0) String.format("%.1f MB", mb) else String.format("%d KB", (bytes / 1024L).coerceAtLeast(1L))
  }
}
