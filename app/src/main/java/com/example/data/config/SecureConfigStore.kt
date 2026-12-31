package com.example.data.config

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import java.net.URI
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.secureSettingsDataStore by preferencesDataStore(name = "medtrace_secure_settings")

enum class WebAiTarget(val label: String, val url: String) {
  CHATGPT("ChatGPT", "https://chatgpt.com/"),
  GEMINI("Gemini", "https://gemini.google.com/app"),
  CLAUDE("Claude", "https://claude.ai/new"),
  DEEPSEEK("DeepSeek", "https://chat.deepseek.com/"),
  CUSTOM("自定义网址", ""),
}

data class AppConfig(
  val aiBaseUrl: String = "",
  val aiBearerToken: String = "",
  val aiModel: String = "gemini-4-carbon",
  val webAiTarget: WebAiTarget = WebAiTarget.CHATGPT,
  val customWebAiUrl: String = "",
  val imageBaseUrl: String = "",
  val imageBearerToken: String = "",
  val imageUploadField: String = "file",
  val googleWebClientId: String = DEFAULT_GOOGLE_WEB_CLIENT_ID,
  val authExchangeUrl: String = "",
  val googleDisplayName: String = "",
  val googleEmail: String = "",
  val googleAvatarUrl: String = "",
  val googleSignedIn: Boolean = false,
  val githubRepo: String = DEFAULT_GITHUB_REPO,
  val lastUpdateCheckedAt: Long = 0L,
  val latestVersionTag: String = "",
  val latestApkUrl: String = "",
  val latestApkSize: Long = 0L,
  val latestReleaseNotes: String = "",
  val latestHtmlUrl: String = "",
) {
  val isAiConfigured: Boolean
    get() = aiBaseUrl.isNotBlank() && aiBearerToken.isNotBlank() && aiModel.isNotBlank()

  val isImageServerConfigured: Boolean
    get() = imageBaseUrl.isNotBlank()

  val resolvedWebAiUrl: String
    get() = if (webAiTarget == WebAiTarget.CUSTOM) customWebAiUrl else webAiTarget.url

  val resolvedWebAiLabel: String
    get() =
      if (webAiTarget == WebAiTarget.CUSTOM && customWebAiUrl.isNotBlank()) {
        "自定义（${customWebAiUrl.removePrefix("https://").removePrefix("http://").take(20)}）"
      } else webAiTarget.label

  companion object {
    const val DEFAULT_GOOGLE_WEB_CLIENT_ID =
      "417156948098-qtb4t7pnd7hbejjdqcp37t3dmrrckckg.apps.googleusercontent.com"
    const val DEFAULT_GITHUB_REPO = "97SmallSKY/medtrace"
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
    val AI_BASE_URL = stringPreferencesKey("ai_base_url")
    val AI_TOKEN_ENC = stringPreferencesKey("ai_token_enc")
    val AI_MODEL = stringPreferencesKey("ai_model")
    val WEB_AI_TARGET = stringPreferencesKey("web_ai_target")
    val CUSTOM_WEB_AI_URL = stringPreferencesKey("custom_web_ai_url")
    val IMAGE_BASE_URL = stringPreferencesKey("image_base_url")
    val IMAGE_TOKEN_ENC = stringPreferencesKey("image_token_enc")
    val IMAGE_UPLOAD_FIELD = stringPreferencesKey("image_upload_field")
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
  }

  val configFlow: Flow<AppConfig> =
    dataStore.data.map { prefs ->
      val targetName = prefs[Keys.WEB_AI_TARGET]
      val target = WebAiTarget.entries.firstOrNull { it.name == targetName } ?: WebAiTarget.CHATGPT
      AppConfig(
        aiBaseUrl = prefs[Keys.AI_BASE_URL].orEmpty(),
        aiBearerToken = prefs[Keys.AI_TOKEN_ENC]?.let { CryptoManager.decrypt(it) }.orEmpty(),
        aiModel = prefs[Keys.AI_MODEL]?.takeIf { it.isNotBlank() } ?: "gemini-4-carbon",
        webAiTarget = target,
        customWebAiUrl = prefs[Keys.CUSTOM_WEB_AI_URL].orEmpty(),
        imageBaseUrl = prefs[Keys.IMAGE_BASE_URL].orEmpty(),
        imageBearerToken = prefs[Keys.IMAGE_TOKEN_ENC]?.let { CryptoManager.decrypt(it) }.orEmpty(),
        imageUploadField = prefs[Keys.IMAGE_UPLOAD_FIELD]?.takeIf { it.isNotBlank() } ?: "file",
        googleWebClientId =
          prefs[Keys.GOOGLE_WEB_CLIENT_ID].orEmpty().ifBlank { AppConfig.DEFAULT_GOOGLE_WEB_CLIENT_ID },
        authExchangeUrl = prefs[Keys.AUTH_EXCHANGE_URL].orEmpty(),
        googleDisplayName = prefs[Keys.GOOGLE_DISPLAY_NAME].orEmpty(),
        googleEmail = prefs[Keys.GOOGLE_EMAIL].orEmpty(),
        googleAvatarUrl = prefs[Keys.GOOGLE_AVATAR_URL].orEmpty(),
        googleSignedIn = prefs[Keys.GOOGLE_SIGNED_IN] ?: false,
        githubRepo = prefs[Keys.GITHUB_REPO]?.takeIf { it.isNotBlank() } ?: AppConfig.DEFAULT_GITHUB_REPO,
        lastUpdateCheckedAt = prefs[Keys.LAST_UPDATE_CHECK] ?: 0L,
        latestVersionTag = prefs[Keys.LATEST_VERSION_TAG].orEmpty(),
        latestApkUrl = prefs[Keys.LATEST_APK_URL].orEmpty(),
        latestApkSize = prefs[Keys.LATEST_APK_SIZE] ?: 0L,
        latestReleaseNotes = prefs[Keys.LATEST_RELEASE_NOTES].orEmpty(),
        latestHtmlUrl = prefs[Keys.LATEST_HTML_URL].orEmpty(),
      )
    }

  suspend fun getCurrentConfig(): AppConfig = configFlow.first()

  suspend fun updateAiConfig(baseUrl: String, token: String?, model: String) {
    dataStore.edit { prefs ->
      prefs[Keys.AI_BASE_URL] = UrlValidator.normalizeBaseUrl(baseUrl)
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

  suspend fun updateGoogleConfig(webClientId: String, authExchangeUrl: String) {
    dataStore.edit { prefs ->
      prefs[Keys.GOOGLE_WEB_CLIENT_ID] = webClientId.trim()
      prefs[Keys.AUTH_EXCHANGE_URL] = UrlValidator.normalizeBaseUrl(authExchangeUrl)
    }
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
}
