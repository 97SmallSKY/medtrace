package com.example.data.config

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.local.AiProviderPresets
import java.net.URI
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

private val Context.secureSettingsDataStore by preferencesDataStore(name = "medtrace_secure_settings")

enum class WebAiTarget(val label: String, val url: String) {
  CHATGPT("ChatGPT", "https://chatgpt.com/"),
  GEMINI("Gemini", "https://gemini.google.com/app"),
  CLAUDE("Claude", "https://claude.ai/new"),
  DEEPSEEK("DeepSeek", "https://chat.deepseek.com/"),
  CUSTOM("自定义网址", ""),
}

data class ConfigImportSummary(
  val updatedSections: List<String>,
  val updatedFieldCount: Int,
)

data class QuestionTemplate(val id: String, val title: String, val body: String)

data class AppConfig(
  val aiProvider: String = "custom",
  val aiBaseUrl: String = "",
  val aiBearerToken: String = "",
  val aiModel: String = "gemini-4-carbon",
  val webAiTarget: WebAiTarget = WebAiTarget.CHATGPT,
  val customWebAiUrl: String = "",
  val imageBaseUrl: String = "",
  val imageBearerToken: String = "",
  val imageUploadField: String = "file",
  val syncBaseUrl: String = "",
  val syncBearerToken: String = "",
  val syncEnabled: Boolean = false,
  val logUploadUrl: String = "",
  val logBearerToken: String = "",
  val logAutoSyncEnabled: Boolean = false,
  val googleWebClientId: String = "",
  val authExchangeUrl: String = "",
  val googleDisplayName: String = "",
  val googleEmail: String = "",
  val googleAvatarUrl: String = "",
  val googleSignedIn: Boolean = false,
  val githubRepo: String = DEFAULT_GITHUB_REPO,
  val dismissedUpdateTag: String = "",
  val dismissedUpdateAt: Long = 0L,
  val lastCloudSyncHash: String = "",
  val lastUpdateCheckedAt: Long = 0L,
  val latestVersionTag: String = "",
  val latestApkUrl: String = "",
  val latestApkSize: Long = 0L,
  val latestReleaseNotes: String = "",
  val latestHtmlUrl: String = "",
  val aiSupportsImage: Boolean = true,
  val aiSupportsAudio: Boolean = false,
  val aiSupportsVideo: Boolean = false,
  val customQuestionTemplates: List<QuestionTemplate> = emptyList(),
  val aiPromptTemplate: String = DEFAULT_AI_PROMPT_TEMPLATE,
) {
  val isAiConfigured: Boolean
    get() = aiBaseUrl.isNotBlank() && aiBearerToken.isNotBlank() && aiModel.isNotBlank()

  val isImageServerConfigured: Boolean
    get() = imageBaseUrl.isNotBlank()

  val isSyncServerConfigured: Boolean
    get() = syncBaseUrl.isNotBlank()

  val isLogServerConfigured: Boolean
    get() = logUploadUrl.isNotBlank()

  val resolvedWebAiUrl: String
    get() = if (webAiTarget == WebAiTarget.CUSTOM) customWebAiUrl else webAiTarget.url

  val resolvedWebAiLabel: String
    get() =
      if (webAiTarget == WebAiTarget.CUSTOM && customWebAiUrl.isNotBlank()) {
        "自定义（${customWebAiUrl.removePrefix("https://").removePrefix("http://").take(20)}）"
      } else webAiTarget.label

  companion object {
    const val DEFAULT_GITHUB_REPO = "97SmallSKY/medtrace"
    const val HEALTH_ARCHIVE_PLACEHOLDER = "{{个人健康档案}}"
    val DEFAULT_AI_PROMPT_TEMPLATE =
      """
      你是 MedTrace 家庭医生助手。请根据健康档案回答我的问题，用日常用语，全文不超过 300 字。按以下四段作答：
      ### 核心结论
      先用一句话回答最关心的问题。
      ### 原因说明
      引用关键记录，说明判断依据和不确定之处，不凭空诊断。
      ### 建议行动
      给出一到两项具体行动和就医时机，不建议自行调药。
      ### 紧急警示
      简述需要立即就医的危险信号。若已出现危险信号，在开头先提醒急诊。注明建议仅供参考。

      {{个人健康档案}}
      """.trimIndent()

    internal val LEGACY_AI_PROMPT_TEMPLATE =
      """
      你是一位严谨、温和的家庭医生助手「私人医生 MedTrace AI」。请基于以下按时间从早到晚排列的个人健康档案，结合我的问题给出条理清晰、通俗且可执行的健康分析与随访建议（若出现胸痛、呼吸困难、意识改变等红旗警示症状请明确提醒立即线下就医，并注明建议仅供参考）：

      {{个人健康档案}}
      """.trimIndent()

    val STANDARD_JSON_TEMPLATE: String =
      """
      {
        "ai": {
          "provider": "custom",
          "baseUrl": "",
          "token": "",
          "model": "",
          "webAiTarget": "ChatGPT"
        },
        "imageServer": {
          "baseUrl": "",
          "token": ""
        },
        "syncServer": {
          "baseUrl": "",
          "token": "",
          "enabled": false
        },
        "logServer": {
          "uploadUrl": "",
          "token": "",
          "autoSyncEnabled": false
        }
      }
      """.trimIndent()
  }
}

object UrlValidator {
  private val GITHUB_REPO_REGEX = Regex("^[A-Za-z0-9._-]+/[A-Za-z0-9._-]+$")

  fun isValidHttpUrl(raw: String): Boolean {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return false
    return try {
      val uri = URI(trimmed)
      val scheme = uri.scheme?.lowercase()
      (scheme == "http" || scheme == "https") && !uri.host.isNullOrBlank()
    } catch (_: Exception) {
      false
    }
  }

  fun normalizeBaseUrl(raw: String): String = raw.trim().trimEnd('/')

  fun isValidGithubRepo(raw: String): Boolean = GITHUB_REPO_REGEX.matches(raw.trim())
}

class SecureConfigStore(private val context: Context) {
  private val dataStore = context.secureSettingsDataStore

  private object Keys {
    val AI_SUGGESTED_QUESTIONS = stringPreferencesKey("ai_suggested_questions")
    val DISMISSED_UPDATE_TAG = stringPreferencesKey("dismissed_update_tag")
    val DISMISSED_UPDATE_AT = longPreferencesKey("dismissed_update_at")
    val LAST_CLOUD_SYNC_HASH = stringPreferencesKey("last_cloud_sync_hash")
    val AI_PROVIDER = stringPreferencesKey("ai_provider")
    val AI_BASE_URL = stringPreferencesKey("ai_base_url")
    val AI_TOKEN_ENC = stringPreferencesKey("ai_token_enc")
    val AI_MODEL = stringPreferencesKey("ai_model")
    val WEB_AI_TARGET = stringPreferencesKey("web_ai_target")
    val CUSTOM_WEB_AI_URL = stringPreferencesKey("custom_web_ai_url")
    val IMAGE_BASE_URL = stringPreferencesKey("image_base_url")
    val IMAGE_TOKEN_ENC = stringPreferencesKey("image_token_enc")
    val IMAGE_UPLOAD_FIELD = stringPreferencesKey("image_upload_field")
    val SYNC_BASE_URL = stringPreferencesKey("sync_base_url")
    val SYNC_TOKEN_ENC = stringPreferencesKey("sync_token_enc")
    val SYNC_ENABLED = booleanPreferencesKey("sync_enabled")
    val LOG_UPLOAD_URL = stringPreferencesKey("log_upload_url")
    val LOG_TOKEN_ENC = stringPreferencesKey("log_token_enc")
    val LOG_AUTO_SYNC_ENABLED = booleanPreferencesKey("log_auto_sync_enabled")
    val GOOGLE_WEB_CLIENT_ID = stringPreferencesKey("google_web_client_id")
    val AUTH_EXCHANGE_URL = stringPreferencesKey("auth_exchange_url")
    val GOOGLE_DISPLAY_NAME = stringPreferencesKey("google_display_name")
    val GOOGLE_EMAIL = stringPreferencesKey("google_email")
    val GOOGLE_AVATAR_URL = stringPreferencesKey("google_avatar_url")
    val GOOGLE_SIGNED_IN = booleanPreferencesKey("google_signed_in")
    val SESSION_TOKEN_ENC = stringPreferencesKey("session_token_enc")
    val GITHUB_REPO = stringPreferencesKey("github_repo")
    val LAST_UPDATE_CHECK = longPreferencesKey("last_update_check")
    val LATEST_VERSION_TAG = stringPreferencesKey("latest_version_tag")
    val LATEST_APK_URL = stringPreferencesKey("latest_apk_url")
    val LATEST_APK_SIZE = longPreferencesKey("latest_apk_size")
    val LATEST_RELEASE_NOTES = stringPreferencesKey("latest_release_notes")
    val LATEST_HTML_URL = stringPreferencesKey("latest_html_url")
    val AI_SUPPORTS_IMAGE = booleanPreferencesKey("ai_supports_image")
    val AI_SUPPORTS_AUDIO = booleanPreferencesKey("ai_supports_audio")
    val AI_SUPPORTS_VIDEO = booleanPreferencesKey("ai_supports_video")
    val CUSTOM_QUESTION_TEMPLATES = stringPreferencesKey("custom_question_templates")
    val AI_PROMPT_TEMPLATE = stringPreferencesKey("ai_prompt_template")
  }

  val configFlow: Flow<AppConfig> =
    dataStore.data.map { prefs ->
      val targetName = prefs[Keys.WEB_AI_TARGET]
      val target = WebAiTarget.entries.firstOrNull { it.name == targetName } ?: WebAiTarget.CHATGPT
      val storedBaseUrl = prefs[Keys.AI_BASE_URL].orEmpty()
      val inferredProvider =
        prefs[Keys.AI_PROVIDER]?.takeIf { it.isNotBlank() }
          ?: AiProviderPresets.ALL.firstOrNull {
            it.baseUrl.isNotEmpty() && storedBaseUrl.startsWith(it.baseUrl, ignoreCase = true)
          }?.id
          ?: "custom"
      val templates = JSONArray(prefs[Keys.CUSTOM_QUESTION_TEMPLATES] ?: "[]")
      AppConfig(
        aiSupportsImage = prefs[Keys.AI_SUPPORTS_IMAGE] ?: true,
        aiSupportsAudio = prefs[Keys.AI_SUPPORTS_AUDIO] ?: false,
        aiSupportsVideo = prefs[Keys.AI_SUPPORTS_VIDEO] ?: false,
        customQuestionTemplates = List(templates.length()) { index ->
          val item = templates.getJSONObject(index)
          QuestionTemplate(item.getString("id"), item.getString("title"), item.getString("body"))
        },
        aiProvider = inferredProvider,
        aiBaseUrl = storedBaseUrl,
        aiBearerToken = prefs[Keys.AI_TOKEN_ENC]?.let { CryptoManager.decrypt(it) }.orEmpty(),
        aiModel = prefs[Keys.AI_MODEL]?.takeIf { it.isNotBlank() } ?: "gemini-4-carbon",
        webAiTarget = target,
        customWebAiUrl = prefs[Keys.CUSTOM_WEB_AI_URL].orEmpty(),
        imageBaseUrl = prefs[Keys.IMAGE_BASE_URL].orEmpty(),
        imageBearerToken = prefs[Keys.IMAGE_TOKEN_ENC]?.let { CryptoManager.decrypt(it) }.orEmpty(),
        imageUploadField = prefs[Keys.IMAGE_UPLOAD_FIELD]?.takeIf { it.isNotBlank() } ?: "file",
        syncBaseUrl = prefs[Keys.SYNC_BASE_URL].orEmpty(),
        syncBearerToken = prefs[Keys.SYNC_TOKEN_ENC]?.let { CryptoManager.decrypt(it) }.orEmpty(),
        syncEnabled = prefs[Keys.SYNC_ENABLED] ?: false,
        logUploadUrl = prefs[Keys.LOG_UPLOAD_URL].orEmpty(),
        logBearerToken = prefs[Keys.LOG_TOKEN_ENC]?.let { CryptoManager.decrypt(it) }.orEmpty(),
        logAutoSyncEnabled = prefs[Keys.LOG_AUTO_SYNC_ENABLED] ?: false,
        googleWebClientId = prefs[Keys.GOOGLE_WEB_CLIENT_ID].orEmpty(),
        authExchangeUrl = prefs[Keys.AUTH_EXCHANGE_URL].orEmpty(),
        googleDisplayName = prefs[Keys.GOOGLE_DISPLAY_NAME].orEmpty(),
        googleEmail = prefs[Keys.GOOGLE_EMAIL].orEmpty(),
        googleAvatarUrl = prefs[Keys.GOOGLE_AVATAR_URL].orEmpty(),
        googleSignedIn = prefs[Keys.GOOGLE_SIGNED_IN] ?: false,
        githubRepo = prefs[Keys.GITHUB_REPO]?.takeIf { it.isNotBlank() } ?: AppConfig.DEFAULT_GITHUB_REPO,
        lastUpdateCheckedAt = prefs[Keys.LAST_UPDATE_CHECK] ?: 0L,
        dismissedUpdateTag = prefs[Keys.DISMISSED_UPDATE_TAG].orEmpty(),
        dismissedUpdateAt = prefs[Keys.DISMISSED_UPDATE_AT] ?: 0L,
        lastCloudSyncHash = prefs[Keys.LAST_CLOUD_SYNC_HASH].orEmpty(),
        latestVersionTag = prefs[Keys.LATEST_VERSION_TAG].orEmpty(),
        latestApkUrl = prefs[Keys.LATEST_APK_URL].orEmpty(),
        latestApkSize = prefs[Keys.LATEST_APK_SIZE] ?: 0L,
        latestReleaseNotes = prefs[Keys.LATEST_RELEASE_NOTES].orEmpty(),
        latestHtmlUrl = prefs[Keys.LATEST_HTML_URL].orEmpty(),
        aiPromptTemplate =
          prefs[Keys.AI_PROMPT_TEMPLATE]?.takeIf { it.isNotBlank() && it != AppConfig.LEGACY_AI_PROMPT_TEMPLATE }
            ?: AppConfig.DEFAULT_AI_PROMPT_TEMPLATE,
      )
    }

  suspend fun getAiSuggestedQuestions(): List<String> {
    val questions = JSONArray(dataStore.data.first()[Keys.AI_SUGGESTED_QUESTIONS] ?: "[]")
    return List(questions.length()) { questions.getString(it) }
  }

  suspend fun saveAiSuggestedQuestions(questions: List<String>) {
    dataStore.edit { it[Keys.AI_SUGGESTED_QUESTIONS] = JSONArray(questions).toString() }
  }

  suspend fun dismissUpdatePrompt(versionTag: String, dismissedAt: Long = System.currentTimeMillis()) {
    dataStore.edit {
      it[Keys.DISMISSED_UPDATE_TAG] = versionTag
      it[Keys.DISMISSED_UPDATE_AT] = dismissedAt
    }
  }

  suspend fun saveLastCloudSyncHash(hash: String) {
    dataStore.edit { it[Keys.LAST_CLOUD_SYNC_HASH] = hash }
  }

  suspend fun getCurrentConfig(): AppConfig = configFlow.first()

  suspend fun saveCustomQuestionTemplate(title: String, body: String) {
    dataStore.edit { prefs ->
      val templates = JSONArray(prefs[Keys.CUSTOM_QUESTION_TEMPLATES] ?: "[]")
      templates.put(JSONObject().put("id", UUID.randomUUID().toString()).put("title", title).put("body", body))
      prefs[Keys.CUSTOM_QUESTION_TEMPLATES] = templates.toString()
    }
  }

  suspend fun deleteCustomQuestionTemplate(id: String) {
    dataStore.edit { prefs ->
      val templates = JSONArray(prefs[Keys.CUSTOM_QUESTION_TEMPLATES] ?: "[]")
      for (index in 0 until templates.length()) {
        if (templates.getJSONObject(index).getString("id") == id) {
          templates.remove(index)
          break
        }
      }
      prefs[Keys.CUSTOM_QUESTION_TEMPLATES] = templates.toString()
    }
  }

  suspend fun updateAiConfig(
    baseUrl: String, token: String?, model: String, provider: String? = null,
    supportsImage: Boolean = true, supportsAudio: Boolean = false, supportsVideo: Boolean = false,
  ) {
    val cleanBase = UrlValidator.normalizeBaseUrl(baseUrl)
    val resolvedProvider =
      provider?.trim()?.lowercase()?.takeIf { it.isNotBlank() }
        ?: AiProviderPresets.ALL.firstOrNull {
          it.baseUrl.isNotEmpty() && cleanBase.startsWith(it.baseUrl, ignoreCase = true)
        }?.id
        ?: "custom"
    dataStore.edit { prefs ->
      prefs[Keys.AI_SUPPORTS_IMAGE] = supportsImage
      prefs[Keys.AI_SUPPORTS_AUDIO] = supportsAudio
      prefs[Keys.AI_SUPPORTS_VIDEO] = supportsVideo
      prefs[Keys.AI_PROVIDER] = resolvedProvider
      prefs[Keys.AI_BASE_URL] = cleanBase
      if (token != null) {
        prefs[Keys.AI_TOKEN_ENC] = if (token.isBlank()) "" else CryptoManager.encrypt(token.trim())
      }
      prefs[Keys.AI_MODEL] = model.trim().ifBlank { "gemini-4-carbon" }
    }
  }

  suspend fun updateAiBaseUrl(baseUrl: String) {
    dataStore.edit { it[Keys.AI_BASE_URL] = UrlValidator.normalizeBaseUrl(baseUrl) }
  }

  suspend fun updateAiToken(token: String) {
    dataStore.edit {
      it[Keys.AI_TOKEN_ENC] = if (token.isBlank()) "" else CryptoManager.encrypt(token.trim())
    }
  }

  suspend fun updateAiModel(model: String) {
    dataStore.edit { it[Keys.AI_MODEL] = model.trim().ifBlank { "gemini-4-carbon" } }
  }

  suspend fun updateWebAiTarget(target: WebAiTarget, customUrl: String? = null) {
    dataStore.edit { prefs ->
      prefs[Keys.WEB_AI_TARGET] = target.name
      if (customUrl != null) {
        prefs[Keys.CUSTOM_WEB_AI_URL] = UrlValidator.normalizeBaseUrl(customUrl)
      }
    }
  }

  suspend fun updateImageServerConfig(baseUrl: String, token: String?, uploadField: String) {
    dataStore.edit { prefs ->
      prefs[Keys.IMAGE_BASE_URL] = UrlValidator.normalizeBaseUrl(baseUrl)
      if (token != null) {
        prefs[Keys.IMAGE_TOKEN_ENC] = if (token.isBlank()) "" else CryptoManager.encrypt(token.trim())
      }
      prefs[Keys.IMAGE_UPLOAD_FIELD] = uploadField.trim().ifBlank { "file" }
    }
  }

  suspend fun updateSyncServerConfig(baseUrl: String, token: String?, enabled: Boolean) {
    dataStore.edit { prefs ->
      val url = UrlValidator.normalizeBaseUrl(baseUrl)
      if (url != prefs[Keys.SYNC_BASE_URL] || token != null) prefs.remove(Keys.LAST_CLOUD_SYNC_HASH)
      prefs[Keys.SYNC_BASE_URL] = url
      if (token != null) {
        prefs[Keys.SYNC_TOKEN_ENC] = if (token.isBlank()) "" else CryptoManager.encrypt(token.trim())
      }
      prefs[Keys.SYNC_ENABLED] = enabled
    }
  }

  suspend fun updateSyncEnabled(enabled: Boolean) {
    dataStore.edit { prefs ->
      prefs[Keys.SYNC_ENABLED] = enabled
    }
  }

  suspend fun updateLogServerConfig(uploadUrl: String, token: String?, autoSyncEnabled: Boolean) {
    dataStore.edit { prefs ->
      prefs[Keys.LOG_UPLOAD_URL] = uploadUrl.trim()
      if (token != null) {
        prefs[Keys.LOG_TOKEN_ENC] = if (token.isBlank()) "" else CryptoManager.encrypt(token.trim())
      }
      prefs[Keys.LOG_AUTO_SYNC_ENABLED] = autoSyncEnabled
    }
  }

  suspend fun updateLogAutoSyncEnabled(autoSyncEnabled: Boolean) {
    dataStore.edit { prefs ->
      prefs[Keys.LOG_AUTO_SYNC_ENABLED] = autoSyncEnabled
    }
  }

  /**
   * 增量合并导入 JSON 配置：
   * - JSON 中缺省或留空字符串的字段保持当前已保存配置不变；
   * - 非空 URL 先校验合法 http/https；
   * - 所有 Token 均经 Android Keystore 加密落盘。
   */
  suspend fun importConfigJson(rawJson: String): Result<ConfigImportSummary> {
    val trimmed = rawJson.trim()
    if (trimmed.isEmpty()) {
      return Result.failure(IllegalArgumentException("JSON 内容为空"))
    }
    val root =
      try {
        JSONObject(trimmed)
      } catch (e: Exception) {
        return Result.failure(IllegalArgumentException("JSON 格式解析失败：${e.localizedMessage ?: "语法错误"}"))
      }

    // Pre-validate all non-blank URLs before committing any changes
    val aiObj = root.optJSONObject("ai")
    val imgObj = root.optJSONObject("imageServer")
    val syncObj = root.optJSONObject("syncServer")
    val logObj = root.optJSONObject("logServer")

    val aiBaseUrl = aiObj?.optNonBlankString("baseUrl")?.let(UrlValidator::normalizeBaseUrl)
    if (aiBaseUrl != null && !UrlValidator.isValidHttpUrl(aiBaseUrl)) {
      return Result.failure(IllegalArgumentException("ai.baseUrl 格式不合法，需以 http:// 或 https:// 开头"))
    }
    val imageBaseUrl = imgObj?.optNonBlankString("baseUrl")?.let(UrlValidator::normalizeBaseUrl)
    if (imageBaseUrl != null && !UrlValidator.isValidHttpUrl(imageBaseUrl)) {
      return Result.failure(IllegalArgumentException("imageServer.baseUrl 格式不合法"))
    }
    val syncBaseUrl = syncObj?.optNonBlankString("baseUrl")?.let(UrlValidator::normalizeBaseUrl)
    if (syncBaseUrl != null && !UrlValidator.isValidHttpUrl(syncBaseUrl)) {
      return Result.failure(IllegalArgumentException("syncServer.baseUrl 格式不合法"))
    }
    val logUploadUrl = logObj?.optNonBlankString("uploadUrl")?.trim()
    if (logUploadUrl != null && !UrlValidator.isValidHttpUrl(logUploadUrl)) {
      return Result.failure(IllegalArgumentException("logServer.uploadUrl 格式不合法"))
    }

    val updatedSections = linkedSetOf<String>()
    var updatedFieldCount = 0

    dataStore.edit { prefs ->
      if (aiObj != null) {
        var sectionTouched = false
        val provider = aiObj.optNonBlankString("provider")?.lowercase()
        if (provider != null) {
          prefs[Keys.AI_PROVIDER] = provider
          updatedFieldCount++
          sectionTouched = true
          // If baseUrl omitted in JSON and current baseUrl is empty, apply preset baseUrl if known
          if (aiBaseUrl == null && prefs[Keys.AI_BASE_URL].isNullOrBlank()) {
            val preset = AiProviderPresets.ALL.firstOrNull { it.id == provider }
            if (preset != null && preset.baseUrl.isNotBlank()) {
              prefs[Keys.AI_BASE_URL] = preset.baseUrl
            }
          }
        }
        if (aiBaseUrl != null) {
          prefs[Keys.AI_BASE_URL] = aiBaseUrl
          updatedFieldCount++
          sectionTouched = true
        }
        aiObj.optNonBlankString("token")?.let { token ->
          prefs[Keys.AI_TOKEN_ENC] = CryptoManager.encrypt(token)
          updatedFieldCount++
          sectionTouched = true
        }
        aiObj.optNonBlankString("model")?.let { model ->
          prefs[Keys.AI_MODEL] = model
          updatedFieldCount++
          sectionTouched = true
        }
        aiObj.optNonBlankString("webAiTarget")?.let { rawTarget ->
          val matched =
            WebAiTarget.entries.firstOrNull {
              it.label.equals(rawTarget, ignoreCase = true) || it.name.equals(rawTarget, ignoreCase = true)
            }
          if (matched != null) {
            prefs[Keys.WEB_AI_TARGET] = matched.name
            updatedFieldCount++
            sectionTouched = true
          } else if (UrlValidator.isValidHttpUrl(rawTarget)) {
            prefs[Keys.WEB_AI_TARGET] = WebAiTarget.CUSTOM.name
            prefs[Keys.CUSTOM_WEB_AI_URL] = UrlValidator.normalizeBaseUrl(rawTarget)
            updatedFieldCount++
            sectionTouched = true
          }
        }
        if (sectionTouched) updatedSections.add("AI 接口")
      }

      if (imgObj != null) {
        var sectionTouched = false
        if (imageBaseUrl != null) {
          prefs[Keys.IMAGE_BASE_URL] = imageBaseUrl
          updatedFieldCount++
          sectionTouched = true
        }
        imgObj.optNonBlankString("token")?.let { token ->
          prefs[Keys.IMAGE_TOKEN_ENC] = CryptoManager.encrypt(token)
          updatedFieldCount++
          sectionTouched = true
        }
        imgObj.optNonBlankString("uploadField")?.let { field ->
          prefs[Keys.IMAGE_UPLOAD_FIELD] = field
          updatedFieldCount++
          sectionTouched = true
        }
        if (sectionTouched) updatedSections.add("病历图床")
      }

      if (syncObj != null) {
        var sectionTouched = false
        if (syncBaseUrl != null) {
          if (syncBaseUrl != prefs[Keys.SYNC_BASE_URL]) prefs.remove(Keys.LAST_CLOUD_SYNC_HASH)
          prefs[Keys.SYNC_BASE_URL] = syncBaseUrl
          updatedFieldCount++
          sectionTouched = true
        }
        syncObj.optNonBlankString("token")?.let { token ->
          prefs.remove(Keys.LAST_CLOUD_SYNC_HASH)
          prefs[Keys.SYNC_TOKEN_ENC] = CryptoManager.encrypt(token)
          updatedFieldCount++
          sectionTouched = true
        }
        if (syncObj.has("enabled") && !syncObj.isNull("enabled")) {
          prefs[Keys.SYNC_ENABLED] = syncObj.optBoolean("enabled", false)
          updatedFieldCount++
          sectionTouched = true
        }
        if (sectionTouched) updatedSections.add("自建同步")
      }

      if (logObj != null) {
        var sectionTouched = false
        if (logUploadUrl != null) {
          prefs[Keys.LOG_UPLOAD_URL] = logUploadUrl
          updatedFieldCount++
          sectionTouched = true
        }
        logObj.optNonBlankString("token")?.let { token ->
          prefs[Keys.LOG_TOKEN_ENC] = CryptoManager.encrypt(token)
          updatedFieldCount++
          sectionTouched = true
        }
        if (logObj.has("autoSyncEnabled") && !logObj.isNull("autoSyncEnabled")) {
          prefs[Keys.LOG_AUTO_SYNC_ENABLED] = logObj.optBoolean("autoSyncEnabled", false)
          updatedFieldCount++
          sectionTouched = true
        }
        if (sectionTouched) updatedSections.add("日志同步")
      }
    }

    if (updatedFieldCount == 0) {
      return Result.failure(IllegalArgumentException("未在 JSON 中检测到可更新的有效配置字段"))
    }
    return Result.success(
      ConfigImportSummary(
        updatedSections = updatedSections.toList(),
        updatedFieldCount = updatedFieldCount,
      )
    )
  }

  suspend fun exportConfigJson(includeTokens: Boolean): String {
    val cfg = getCurrentConfig()
    val aiJson =
      JSONObject()
        .put("provider", cfg.aiProvider)
        .put("baseUrl", cfg.aiBaseUrl)
        .put("token", if (includeTokens) cfg.aiBearerToken else "")
        .put("model", cfg.aiModel)
        .put(
          "webAiTarget",
          if (cfg.webAiTarget == WebAiTarget.CUSTOM && cfg.customWebAiUrl.isNotBlank()) cfg.customWebAiUrl
          else cfg.webAiTarget.label,
        )

    val imageJson =
      JSONObject()
        .put("baseUrl", cfg.imageBaseUrl)
        .put("token", if (includeTokens) cfg.imageBearerToken else "")

    val syncJson =
      JSONObject()
        .put("baseUrl", cfg.syncBaseUrl)
        .put("token", if (includeTokens) cfg.syncBearerToken else "")
        .put("enabled", cfg.syncEnabled)

    val logJson =
      JSONObject()
        .put("uploadUrl", cfg.logUploadUrl)
        .put("token", if (includeTokens) cfg.logBearerToken else "")
        .put("autoSyncEnabled", cfg.logAutoSyncEnabled)

    return JSONObject()
      .put("ai", aiJson)
      .put("imageServer", imageJson)
      .put("syncServer", syncJson)
      .put("logServer", logJson)
      .toString(2)
  }

  suspend fun saveGoogleAccount(
    displayName: String,
    email: String,
    avatarUrl: String,
    sessionToken: String = "",
  ) {
    dataStore.edit { prefs ->
      prefs[Keys.GOOGLE_SIGNED_IN] = true
      prefs[Keys.GOOGLE_DISPLAY_NAME] = displayName
      prefs[Keys.GOOGLE_EMAIL] = email
      prefs[Keys.GOOGLE_AVATAR_URL] = avatarUrl
      if (sessionToken.isNotBlank()) {
        prefs[Keys.SESSION_TOKEN_ENC] = CryptoManager.encrypt(sessionToken)
      }
    }
  }

  suspend fun clearGoogleAccount() {
    dataStore.edit { prefs ->
      prefs[Keys.GOOGLE_SIGNED_IN] = false
      prefs[Keys.GOOGLE_DISPLAY_NAME] = ""
      prefs[Keys.GOOGLE_EMAIL] = ""
      prefs[Keys.GOOGLE_AVATAR_URL] = ""
      prefs[Keys.SESSION_TOKEN_ENC] = ""
    }
  }

  suspend fun updateGithubRepo(repo: String) {
    val clean = repo.trim().ifBlank { AppConfig.DEFAULT_GITHUB_REPO }
    dataStore.edit { prefs ->
      prefs[Keys.GITHUB_REPO] = clean
      prefs[Keys.LATEST_VERSION_TAG] = ""
      prefs[Keys.LATEST_APK_URL] = ""
      prefs[Keys.LATEST_APK_SIZE] = 0L
      prefs[Keys.LATEST_RELEASE_NOTES] = ""
      prefs[Keys.LATEST_HTML_URL] = ""
    }
  }

  suspend fun saveLatestRelease(
    checkedAt: Long,
    versionTag: String,
    apkUrl: String,
    apkSize: Long,
    notes: String,
    htmlUrl: String,
  ) {
    dataStore.edit { prefs ->
      prefs[Keys.LAST_UPDATE_CHECK] = checkedAt
      prefs[Keys.LATEST_VERSION_TAG] = versionTag
      prefs[Keys.LATEST_APK_URL] = apkUrl
      prefs[Keys.LATEST_APK_SIZE] = apkSize
      prefs[Keys.LATEST_RELEASE_NOTES] = notes
      prefs[Keys.LATEST_HTML_URL] = htmlUrl
    }
  }

  suspend fun updateAiPromptTemplate(template: String) {
    dataStore.edit { prefs ->
      prefs[Keys.AI_PROMPT_TEMPLATE] = template.ifBlank { AppConfig.DEFAULT_AI_PROMPT_TEMPLATE }
    }
  }

  suspend fun resetAiPromptTemplate() {
    dataStore.edit { prefs ->
      prefs[Keys.AI_PROMPT_TEMPLATE] = AppConfig.DEFAULT_AI_PROMPT_TEMPLATE
    }
  }

  private fun JSONObject.optNonBlankString(key: String): String? {
    if (!has(key) || isNull(key)) return null
    val raw = optString(key, "").trim()
    return raw.takeIf { it.isNotEmpty() }
  }
}
