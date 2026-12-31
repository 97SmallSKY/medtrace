package com.example.ui

import android.app.Activity
import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.BuildConfig
import com.example.MedTraceApp
import com.example.auth.GoogleSignInHelper
import com.example.auth.GoogleSignInResult
import com.example.data.config.AppConfig
import com.example.data.config.UrlValidator
import com.example.data.config.WebAiTarget
import com.example.data.remote.AuthExchangeClient
import com.example.data.remote.ConnectionTestResult
import com.example.data.remote.GitHubCheckResult
import com.example.data.remote.GitHubUpdater
import com.example.data.remote.ServerConnectionTester
import com.example.reminder.ReminderScheduler
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface TestBadgeState {
  data object Idle : TestBadgeState
  data object Testing : TestBadgeState
  data class Success(val message: String) : TestBadgeState
  data class Error(val message: String) : TestBadgeState
}

sealed interface UpdateUiState {
  data object Idle : UpdateUiState
  data object Checking : UpdateUiState
  data class UpToDate(val versionTag: String) : UpdateUiState
  data class Available(
    val versionTag: String,
    val apkUrl: String,
    val apkName: String,
    val apkSizeBytes: Long,
    val notes: String,
    val htmlUrl: String,
  ) : UpdateUiState
  data class Downloading(val versionTag: String, val progress: Float) : UpdateUiState
  data class ReadyToInstall(val versionTag: String, val apkFile: File) : UpdateUiState
  data class Error(val message: String) : UpdateUiState
}

data class SettingsUiState(
  val config: AppConfig = AppConfig(),
  val hasNotificationPermission: Boolean = false,
  val canScheduleExactAlarms: Boolean = false,
  val canInstallPackages: Boolean = false,
  val activeScheduledAlarmCount: Int = 0,
  val aiTestState: TestBadgeState = TestBadgeState.Idle,
  val imageTestState: TestBadgeState = TestBadgeState.Idle,
  val fetchedModels: List<String> = emptyList(),
  val isFetchingModels: Boolean = false,
  val updateState: UpdateUiState = UpdateUiState.Idle,
  val isSigningIn: Boolean = false,
  val currentVersionName: String = BuildConfig.VERSION_NAME,
)

class SettingsViewModel(application: Application) : AndroidViewModel(application) {
  private val app = application as MedTraceApp
  private val configStore = app.container.configStore
  private val database = app.container.database

  private val _permissions =
    MutableStateFlow(
      Triple(
        ReminderScheduler.hasNotificationPermission(application),
        ReminderScheduler.canScheduleExactAlarms(application),
        GitHubUpdater.canInstallPackages(application),
      )
    )
  private val _alarmCount = MutableStateFlow(0)
  private val _aiTestState = MutableStateFlow<TestBadgeState>(TestBadgeState.Idle)
  private val _imageTestState = MutableStateFlow<TestBadgeState>(TestBadgeState.Idle)
  private val _fetchedModels = MutableStateFlow<List<String>>(emptyList())
  private val _isFetchingModels = MutableStateFlow(false)
  private val _updateState = MutableStateFlow<UpdateUiState>(UpdateUiState.Idle)
  private val _isSigningIn = MutableStateFlow(false)

  private val _feedbackMessage = MutableStateFlow<String?>(null)
  val feedbackMessage: StateFlow<String?> = _feedbackMessage

  val uiState: StateFlow<SettingsUiState> =
    combine(
      configStore.configFlow,
      _permissions,
      _alarmCount,
      _aiTestState,
      _imageTestState,
      _fetchedModels,
      _isFetchingModels,
      _updateState,
      _isSigningIn,
    ) { values ->
      val config = values[0] as AppConfig
      @Suppress("UNCHECKED_CAST")
      val perms = values[1] as Triple<Boolean, Boolean, Boolean>
      val alarmCount = values[2] as Int
      val aiTest = values[3] as TestBadgeState
      val imgTest = values[4] as TestBadgeState
      @Suppress("UNCHECKED_CAST")
      val fetched = values[5] as List<String>
      val isFetching = values[6] as Boolean
      val update = values[7] as UpdateUiState
      val signingIn = values[8] as Boolean

      val effectiveUpdate =
        if (
          update is UpdateUiState.Idle &&
            config.latestVersionTag.isNotBlank() &&
            GitHubUpdater.isVersionNewer(config.latestVersionTag, BuildConfig.VERSION_NAME)
        ) {
          UpdateUiState.Available(
            versionTag = config.latestVersionTag,
            apkUrl = config.latestApkUrl,
            apkName = "medtrace-${config.latestVersionTag}.apk",
            apkSizeBytes = config.latestApkSize,
            notes = config.latestReleaseNotes,
            htmlUrl = config.latestHtmlUrl,
          )
        } else update

      SettingsUiState(
        config = config,
        hasNotificationPermission = perms.first,
        canScheduleExactAlarms = perms.second,
        canInstallPackages = perms.third,
        activeScheduledAlarmCount = alarmCount,
        aiTestState = aiTest,
        imageTestState = imgTest,
        fetchedModels = fetched,
        isFetchingModels = isFetching,
        updateState = effectiveUpdate,
        isSigningIn = signingIn,
      )
    }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = SettingsUiState(),
      )

  init {
    refreshPermissions()
    syncReminders(silent = true)
  }

  fun clearFeedback() {
    _feedbackMessage.value = null
  }

  fun refreshPermissions() {
    val ctx = getApplication<Application>()
    _permissions.value =
      Triple(
        ReminderScheduler.hasNotificationPermission(ctx),
        ReminderScheduler.canScheduleExactAlarms(ctx),
        GitHubUpdater.canInstallPackages(ctx),
      )
  }

  fun syncReminders(silent: Boolean = false) {
    viewModelScope.launch {
      val count = ReminderScheduler.scheduleAllActiveReminders(getApplication(), database)
      _alarmCount.value = count
      if (!silent) {
        _feedbackMessage.value =
          if (count > 0) "已同步 $count 个用药与复查精确提醒"
          else "当前无启用的服药或复查提醒"
      }
    }
  }

  fun saveAiConfig(baseUrl: String, tokenInput: String?, model: String) {
    val cleanUrl = UrlValidator.normalizeBaseUrl(baseUrl)
    if (cleanUrl.isNotEmpty() && !UrlValidator.isValidHttpUrl(cleanUrl)) {
      _feedbackMessage.value = "请输入合法的 http:// 或 https:// 服务器地址"
      return
    }
    viewModelScope.launch {
      configStore.updateAiConfig(cleanUrl, tokenInput, model)
      _aiTestState.value = TestBadgeState.Idle
      _feedbackMessage.value = "已加密保存 AI 接口配置"
    }
  }

  fun saveWebAiTarget(target: WebAiTarget, customUrl: String? = null) {
    if (target == WebAiTarget.CUSTOM && !customUrl.isNullOrBlank() && !UrlValidator.isValidHttpUrl(customUrl)) {
      _feedbackMessage.value = "请输入合法的 http:// 或 https:// 自定义网址"
      return
    }
    viewModelScope.launch {
      configStore.updateWebAiTarget(target, customUrl)
      _feedbackMessage.value =
        if (target == WebAiTarget.CUSTOM) "已保存自定义网页 AI 地址"
        else "网页 AI 默认目标已切换为 ${target.label}"
    }
  }

  fun fetchModels(baseUrl: String, tokenInput: String) {
    viewModelScope.launch {
      _isFetchingModels.value = true
      val current = configStore.getCurrentConfig()
      val effectiveUrl = baseUrl.ifBlank { current.aiBaseUrl }
      val effectiveToken = tokenInput.ifBlank { current.aiBearerToken }
      ServerConnectionTester.fetchAvailableModels(effectiveUrl, effectiveToken).fold(
        onSuccess = { models ->
          _fetchedModels.value = models
          _aiTestState.value = TestBadgeState.Success("已拉取 ${models.size} 个可用模型")
        },
        onFailure = { err ->
          _aiTestState.value = TestBadgeState.Error("拉取模型失败：${err.localizedMessage ?: "网络异常"}")
        },
      )
      _isFetchingModels.value = false
    }
  }

  fun testAiConnection(baseUrl: String, tokenInput: String, model: String) {
    viewModelScope.launch {
      _aiTestState.value = TestBadgeState.Testing
      val current = configStore.getCurrentConfig()
      val effectiveUrl = baseUrl.ifBlank { current.aiBaseUrl }
      val effectiveToken = tokenInput.ifBlank { current.aiBearerToken }
      val effectiveModel = model.ifBlank { current.aiModel }
      when (val result = ServerConnectionTester.testAiServer(effectiveUrl, effectiveToken, effectiveModel)) {
        is ConnectionTestResult.Success -> _aiTestState.value = TestBadgeState.Success(result.message)
        is ConnectionTestResult.Error -> _aiTestState.value = TestBadgeState.Error(result.message)
      }
    }
  }

  fun clearAiTestState() {
    _aiTestState.value = TestBadgeState.Idle
  }

  fun saveImageServerConfig(baseUrl: String, tokenInput: String?, uploadField: String) {
    val cleanUrl = UrlValidator.normalizeBaseUrl(baseUrl)
    if (cleanUrl.isNotEmpty() && !UrlValidator.isValidHttpUrl(cleanUrl)) {
      _feedbackMessage.value = "请输入合法的 http:// 或 https:// 图床地址"
      return
    }
    viewModelScope.launch {
      configStore.updateImageServerConfig(cleanUrl, tokenInput, uploadField)
      _imageTestState.value = TestBadgeState.Idle
      _feedbackMessage.value = "已加密保存病历图床配置"
    }
  }

  fun testImageConnection(baseUrl: String, tokenInput: String) {
    viewModelScope.launch {
      _imageTestState.value = TestBadgeState.Testing
      val current = configStore.getCurrentConfig()
      val effectiveUrl = baseUrl.ifBlank { current.imageBaseUrl }
      val effectiveToken = tokenInput.ifBlank { current.imageBearerToken }
      when (val result = ServerConnectionTester.testImageServer(effectiveUrl, effectiveToken)) {
        is ConnectionTestResult.Success -> _imageTestState.value = TestBadgeState.Success(result.message)
        is ConnectionTestResult.Error -> _imageTestState.value = TestBadgeState.Error(result.message)
      }
    }
  }

  fun clearImageTestState() {
    _imageTestState.value = TestBadgeState.Idle
  }

  fun saveGoogleConfig(webClientId: String, authExchangeUrl: String) {
    val cleanExchange = UrlValidator.normalizeBaseUrl(authExchangeUrl)
    if (cleanExchange.isNotEmpty() && !UrlValidator.isValidHttpUrl(cleanExchange)) {
      _feedbackMessage.value = "Token 交换接口地址格式不正确"
      return
    }
    viewModelScope.launch {
      configStore.updateGoogleConfig(webClientId, cleanExchange)
      _feedbackMessage.value = "已保存 Google 登录配置"
    }
  }

  fun signInWithGoogle(activity: Activity, onMissingClientId: () -> Unit) {
    viewModelScope.launch {
      val config = configStore.getCurrentConfig()
      if (config.googleWebClientId.isBlank()) {
        onMissingClientId()
        return@launch
      }
      _isSigningIn.value = true
      try {
        when (val result = GoogleSignInHelper.signIn(activity, config.googleWebClientId)) {
          is GoogleSignInResult.Success -> {
            val profile = result.profile
            var sessionToken = ""
            var extraMsg = ""
            if (config.authExchangeUrl.isNotBlank()) {
              val exchanged =
                AuthExchangeClient.exchangeGoogleIdToken(config.authExchangeUrl, profile.idToken)
              if (exchanged.success) {
                sessionToken = exchanged.sessionToken
                extraMsg = "（已同步自建后端 Session）"
              } else {
                extraMsg = "（后端交换未完成：${exchanged.message}）"
              }
            }
            configStore.saveGoogleAccount(
              displayName = profile.displayName,
              email = profile.email,
              avatarUrl = profile.avatarUrl,
              sessionToken = sessionToken,
            )
            _feedbackMessage.value = "欢迎，${profile.displayName}$extraMsg"
          }
          GoogleSignInResult.MissingClientId -> onMissingClientId()
          GoogleSignInResult.Cancelled -> _feedbackMessage.value = "已取消 Google 登录"
          is GoogleSignInResult.Error -> _feedbackMessage.value = result.message
        }
      } finally {
        _isSigningIn.value = false
      }
    }
  }

  fun signOutGoogle() {
    viewModelScope.launch {
      GoogleSignInHelper.signOut(getApplication())
      configStore.clearGoogleAccount()
      _feedbackMessage.value = "已退出 Google 账号"
    }
  }

  fun saveGithubRepo(repo: String) {
    val clean = repo.trim().ifBlank { AppConfig.DEFAULT_GITHUB_REPO }
    if (!UrlValidator.isValidGithubRepo(clean)) {
      _feedbackMessage.value = "仓库格式应为 owner/repo，例如 97SmallSKY/medtrace"
      return
    }
    viewModelScope.launch {
      configStore.updateGithubRepo(clean)
      _updateState.value = UpdateUiState.Idle
      _feedbackMessage.value = "已更新 GitHub 仓库为 $clean"
    }
  }

  fun checkForUpdates() {
    viewModelScope.launch {
      val repo = configStore.getCurrentConfig().githubRepo
      _updateState.value = UpdateUiState.Checking
      when (val result = GitHubUpdater.checkLatestRelease(repo)) {
        is GitHubCheckResult.Success -> {
          val rel = result.release
          configStore.saveLatestRelease(
            checkedAt = System.currentTimeMillis(),
            versionTag = rel.tagName,
            apkUrl = rel.apkDownloadUrl,
            apkSize = rel.apkSizeBytes,
            notes = rel.releaseNotes,
            htmlUrl = rel.htmlUrl,
          )
          if (rel.hasNewerVersion) {
            _updateState.value =
              UpdateUiState.Available(
                versionTag = rel.tagName,
                apkUrl = rel.apkDownloadUrl,
                apkName = rel.apkAssetName,
                apkSizeBytes = rel.apkSizeBytes,
                notes = rel.releaseNotes,
                htmlUrl = rel.htmlUrl,
              )
            _feedbackMessage.value = "发现新版本 ${rel.tagName}"
          } else {
            _updateState.value = UpdateUiState.UpToDate(rel.tagName)
            _feedbackMessage.value = "当前已是最新版本（v${BuildConfig.VERSION_NAME}）"
          }
        }
        is GitHubCheckResult.Error -> {
          _updateState.value = UpdateUiState.Error(result.message)
        }
      }
    }
  }

  fun downloadAndInstallApk(available: UpdateUiState.Available) {
    if (available.apkUrl.isBlank()) {
      _feedbackMessage.value = "该 Release 暂未附带 .apk 安装包，请前往 GitHub 页面查看"
      return
    }
    viewModelScope.launch {
      val ctx = getApplication<Application>()
      _updateState.value = UpdateUiState.Downloading(available.versionTag, 0f)
      val result =
        GitHubUpdater.downloadApk(
          context = ctx,
          downloadUrl = available.apkUrl,
          fileName = available.apkName,
          onProgress = { progress ->
            _updateState.value = UpdateUiState.Downloading(available.versionTag, progress)
          },
        )
      result.fold(
        onSuccess = { apkFile ->
          _updateState.value = UpdateUiState.ReadyToInstall(available.versionTag, apkFile)
          installDownloadedApk(apkFile)
        },
        onFailure = { err ->
          _updateState.value = UpdateUiState.Error("下载安装包失败：${err.localizedMessage ?: "网络异常"}")
        },
      )
    }
  }

  fun installDownloadedApk(apkFile: File) {
    val ctx = getApplication<Application>()
    refreshPermissions()
    if (!GitHubUpdater.canInstallPackages(ctx)) {
      _feedbackMessage.value = "请先允许“安装未知应用”权限，返回后点击安装"
      GitHubUpdater.openUnknownSourcesSettings(ctx)
      return
    }
    val launched = GitHubUpdater.launchApkInstaller(ctx, apkFile)
    if (!launched) {
      _feedbackMessage.value = "无法调起系统安装器，请检查安装包是否完整"
    }
  }
}
