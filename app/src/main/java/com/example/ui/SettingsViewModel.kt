package com.example.ui

import android.app.Activity
import android.app.Application
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.BuildConfig
import com.example.MedTraceApp
import com.example.auth.GoogleSignInHelper
import com.example.auth.GoogleSignInResult
import com.example.data.config.AppConfig
import com.example.data.config.UrlValidator
import com.example.data.config.WebAiTarget
import com.example.data.local.CloudArchiveSyncManager
import com.example.data.local.DatabaseSafetyBackup
import com.example.data.logging.DiagnosticLogSnapshot
import com.example.data.logging.DiagnosticLogUploader
import com.example.data.logging.DiagnosticLogger
import com.example.data.logging.LogTag
import com.example.data.logging.LogUploadResult
import com.example.data.remote.AuthExchangeClient
import com.example.data.remote.ConnectionTestResult
import com.example.data.remote.GitHubCheckResult
import com.example.data.remote.GitHubUpdater
import com.example.data.remote.SelfHostedDataSyncClient
import com.example.data.remote.ServerConnectionTester
import com.example.reminder.ReminderHealthStatus
import com.example.reminder.ReminderScheduler
import com.example.reminder.ReminderSyncResult
import com.example.reminder.reminderErrorDetail
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

sealed interface TestBadgeState {
  data object Idle : TestBadgeState
  data object Testing : TestBadgeState
  data class Success(val message: String) : TestBadgeState
  data class Error(val message: String) : TestBadgeState
}

internal object UpdatePromptPolicy {
  const val AUTO_CHECK_INTERVAL_MS = 10 * 60 * 1000L
  const val DISMISS_SUPPRESS_INTERVAL_MS = 6 * 60 * 60 * 1000L

  fun shouldAutoCheck(nowMs: Long, lastCheckedAtMs: Long, hasCheckedInProcess: Boolean): Boolean =
    !hasCheckedInProcess || lastCheckedAtMs <= 0L || nowMs - lastCheckedAtMs >= AUTO_CHECK_INTERVAL_MS

  fun shouldShowAutoPrompt(
    availableTag: String,
    currentVersion: String,
    dismissedTag: String,
    dismissedAtMs: Long,
    nowMs: Long,
  ): Boolean =
    GitHubUpdater.isVersionNewer(availableTag, currentVersion) &&
      (availableTag != dismissedTag || dismissedAtMs <= 0L || nowMs - dismissedAtMs >= DISMISS_SUPPRESS_INTERVAL_MS)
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
  val reminderHealth: ReminderHealthStatus = ReminderHealthStatus(),
  val reminderSync: ReminderSyncResult? = null,
  val reminderFeedback: String = "",
  val canInstallPackages: Boolean = false,
  val aiTestState: TestBadgeState = TestBadgeState.Idle,
  val imageTestState: TestBadgeState = TestBadgeState.Idle,
  val backupState: TestBadgeState = TestBadgeState.Idle,
  val localBackups: List<File> = emptyList(),
  val syncTestState: TestBadgeState = TestBadgeState.Idle,
  val logUploadState: TestBadgeState = TestBadgeState.Idle,
  val logSnapshot: DiagnosticLogSnapshot = DiagnosticLogSnapshot(),
  val fetchedModels: List<String> = emptyList(),
  val isFetchingModels: Boolean = false,
  val updateState: UpdateUiState = UpdateUiState.Idle,
  val isSigningIn: Boolean = false,
  val currentVersionName: String = BuildConfig.VERSION_NAME,
)

class SettingsViewModel(application: Application) : AndroidViewModel(application) {
  private companion object {
    const val AUTO_PUSH_INTERVAL_MS = 300_000L
    var hasCheckedInProcess = false
  }

  private val app = application as MedTraceApp
  private val configStore = app.container.configStore
  private val database = app.container.database
  private val syncClient = SelfHostedDataSyncClient()

  private data class PermissionSnapshot(
    val health: ReminderHealthStatus,
    val canInstallPackages: Boolean,
  )

  private data class AuxSettingsState(
    val syncTest: TestBadgeState,
    val logUpload: TestBadgeState,
    val logSnapshot: DiagnosticLogSnapshot,
    val backup: TestBadgeState,
    val backups: List<File>,
  )

  private val _permissions =
    MutableStateFlow(
      PermissionSnapshot(
        health = ReminderScheduler.getReminderHealth(application),
        canInstallPackages = GitHubUpdater.canInstallPackages(application),
      )
    )
  private val _reminderFeedback = MutableStateFlow("")
  private val _aiTestState = MutableStateFlow<TestBadgeState>(TestBadgeState.Idle)
  private val _imageTestState = MutableStateFlow<TestBadgeState>(TestBadgeState.Idle)
  private val _backupState = MutableStateFlow<TestBadgeState>(TestBadgeState.Idle)
  private val _localBackups = MutableStateFlow<List<File>>(emptyList())
  private var lastAutoPush = -AUTO_PUSH_INTERVAL_MS
  private val _syncTestState = MutableStateFlow<TestBadgeState>(TestBadgeState.Idle)
  private val _logUploadState = MutableStateFlow<TestBadgeState>(TestBadgeState.Idle)
  private val _fetchedModels = MutableStateFlow<List<String>>(emptyList())
  private val _isFetchingModels = MutableStateFlow(false)
  private val _updateState = MutableStateFlow<UpdateUiState>(UpdateUiState.Idle)
  private val _showUpdateDialog = MutableStateFlow(false)
  val showUpdateDialog: StateFlow<Boolean> = _showUpdateDialog
  private var autoCheckJob: Job? = null
  private val _isSigningIn = MutableStateFlow(false)

  private val _feedbackMessage = MutableStateFlow<String?>(null)
  val feedbackMessage: StateFlow<String?> = _feedbackMessage

  private val auxFlow =
    combine(_syncTestState, _logUploadState, DiagnosticLogger.snapshotFlow, _backupState, _localBackups) {
      syncTest, logUpload, logSnap, backup, backups ->
      AuxSettingsState(syncTest, logUpload, logSnap, backup, backups)
    }

  val uiState: StateFlow<SettingsUiState> =
    combine(
      configStore.configFlow,
      _permissions,
      ReminderScheduler.latestSync,
      _aiTestState,
      _imageTestState,
      _fetchedModels,
      _isFetchingModels,
      _updateState,
      _isSigningIn,
      auxFlow,
      _reminderFeedback,
    ) { values ->
      val config = values[0] as AppConfig
      val perms = values[1] as PermissionSnapshot
      val sync = values[2] as ReminderSyncResult?
      val aiTest = values[3] as TestBadgeState
      val imgTest = values[4] as TestBadgeState
      @Suppress("UNCHECKED_CAST")
      val fetched = values[5] as List<String>
      val isFetching = values[6] as Boolean
      val update = values[7] as UpdateUiState
      val signingIn = values[8] as Boolean
      val aux = values[9] as AuxSettingsState

      val effectiveUpdate =
        if (
          update is UpdateUiState.Idle &&
            config.latestVersionTag.isNotBlank() &&
            GitHubUpdater.isVersionNewer(config.latestVersionTag, BuildConfig.VERSION_NAME)
        ) {
          config.cachedUpdate()
        } else update

      SettingsUiState(
        config = config,
        reminderHealth = perms.health,
        reminderSync = sync?.takeIf { it.health.canScheduleExactAlarms == perms.health.canScheduleExactAlarms },
        reminderFeedback = values[10] as String,
        canInstallPackages = perms.canInstallPackages,
        aiTestState = aiTest,
        imageTestState = imgTest,
        syncTestState = aux.syncTest,
        backupState = aux.backup,
        localBackups = aux.backups,
        logUploadState = aux.logUpload,
        logSnapshot = aux.logSnapshot,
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
    refreshLocalBackups()
  }

  fun clearFeedback() {
    _feedbackMessage.value = null
  }

  fun refreshReminderPermissions() {
    val previous = _permissions.value.health
    val health = ReminderScheduler.getReminderHealth(app)
    _permissions.value = PermissionSnapshot(health, GitHubUpdater.canInstallPackages(app))
    if (health != previous) _reminderFeedback.value = ""
    if (previous.canScheduleExactAlarms != health.canScheduleExactAlarms) syncLocalReminders()
  }

  fun syncLocalReminders() {
    viewModelScope.launch {
      try {
        val result = ReminderScheduler.scheduleAllActiveRemindersDetailed(app, database)
        _permissions.value = _permissions.value.copy(health = result.health)
        _reminderFeedback.value = ""
        _feedbackMessage.value = result.message
      } catch (e: RuntimeException) {
        DiagnosticLogger.error(LogTag.NOTIFY, "sync result=FAILED", errorDetail = e.reminderErrorDetail())
        _reminderFeedback.value = "提醒同步失败，请重新同步"
      }
    }
  }

  fun runTestNotification() {
    _reminderFeedback.value = ReminderScheduler.sendTestNotificationNow(app).message
  }

  fun scheduleTestOverdueAlarm() {
    _reminderFeedback.value = ReminderScheduler.scheduleTestOverdueAlarm(app).message
  }

  fun saveCustomQuestionTemplate(title: String, body: String) {
    viewModelScope.launch { configStore.saveCustomQuestionTemplate(title.trim(), body.trim()) }
  }

  fun deleteCustomQuestionTemplate(id: String) {
    viewModelScope.launch { configStore.deleteCustomQuestionTemplate(id) }
  }

  fun saveAiConfig(
    baseUrl: String, tokenInput: String?, model: String, provider: String?,
    supportsImage: Boolean, supportsAudio: Boolean, supportsVideo: Boolean,
  ) {
    val cleanUrl = UrlValidator.normalizeBaseUrl(baseUrl)
    if (cleanUrl.isNotEmpty() && !UrlValidator.isValidHttpUrl(cleanUrl)) {
      _feedbackMessage.value = "请输入合法的 http:// 或 https:// 服务器地址"
      return
    }
    viewModelScope.launch {
      configStore.updateAiConfig(cleanUrl, tokenInput, model, provider, supportsImage, supportsAudio, supportsVideo)
      _aiTestState.value = TestBadgeState.Idle
      DiagnosticLogger.info(LogTag.AI, "更新 AI 接口配置: provider=${provider ?: "auto"}, baseUrl=$cleanUrl, model=$model")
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
      DiagnosticLogger.info(LogTag.AI, "更新网页 AI 目标: target=${target.name}")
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
          _aiTestState.value = TestBadgeState.Idle
          _feedbackMessage.value = "找到 ${models.size} 个可用模型"
          DiagnosticLogger.info(LogTag.AI, "拉取模型列表成功: url=$effectiveUrl, count=${models.size}")
        },
        onFailure = { err ->
          _aiTestState.value = TestBadgeState.Error("无法获取模型，请检查网络和密钥")
          DiagnosticLogger.error(LogTag.AI, "拉取模型列表失败: url=$effectiveUrl", throwable = err)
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
        is ConnectionTestResult.Success -> {
          _aiTestState.value = TestBadgeState.Idle
          _feedbackMessage.value = "AI 服务连接正常"
        }
        is ConnectionTestResult.Error -> _aiTestState.value = TestBadgeState.Error("AI 服务连接失败，请检查网络、地址和密钥")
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
      DiagnosticLogger.info(LogTag.OCR, "更新病历图床配置: baseUrl=$cleanUrl, field=$uploadField")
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
        is ConnectionTestResult.Success -> {
          _imageTestState.value = TestBadgeState.Idle
          _feedbackMessage.value = "图片服务连接正常"
        }
        is ConnectionTestResult.Error -> _imageTestState.value = TestBadgeState.Error("图片服务连接失败，请检查网络、地址和密钥")
      }
    }
  }

  fun clearImageTestState() {
    _imageTestState.value = TestBadgeState.Idle
  }

  // --- 云端备份与同步 ---

  fun refreshLocalBackups() {
    viewModelScope.launch(Dispatchers.IO) {
      _localBackups.value = DatabaseSafetyBackup.listBackups(app)
    }
  }

  private fun runBackup(action: suspend () -> String) {
    if (_backupState.value == TestBadgeState.Testing) return
    _backupState.value = TestBadgeState.Testing
    viewModelScope.launch {
      _backupState.value = runCatching { withContext(Dispatchers.IO) { action() } }.fold(
        onSuccess = {
          _feedbackMessage.value = it
          TestBadgeState.Idle
        },
        onFailure = {
          if (it is CancellationException) throw it
          TestBadgeState.Error("备份或恢复失败，请检查网络、密钥或备份文件")
        },
      )
      refreshLocalBackups()
    }
  }

  private suspend fun push(config: AppConfig, skipUnchanged: Boolean): String {
    val archive = CloudArchiveSyncManager.exportArchiveJson(database)
    if (archive.keys().asSequence().all { archive.getJSONArray(it).length() == 0 }) return "本地暂无记录，未上传"
    val hash = CloudArchiveSyncManager.computeArchiveHash(archive)
    if (skipUnchanged && hash == config.lastCloudSyncHash) return ""
    val receipt = syncClient.pushChanges(config.syncBaseUrl, config.syncBearerToken, archive).getOrThrow()
    configStore.saveLastCloudSyncHash(hash)
    return "已备份到云端（共 ${receipt.acceptedCount} 条健康记录）"
  }

  fun pushCloudBackupManual() = runBackup { push(configStore.getCurrentConfig(), skipUnchanged = false) }

  fun pullCloudBackupManual() = runBackup {
    val config = configStore.getCurrentConfig()
    val snapshot = syncClient.pullChanges(config.syncBaseUrl, config.syncBearerToken).getOrThrow()
    val archive = snapshot.archive ?: return@runBackup "云端暂无备份，本地记录未变动"
    val count = CloudArchiveSyncManager.mergeArchiveJsonNonDestructive(app, database, archive)
    "已从云端合并 $count 条健康记录"
  }

  fun restoreLatestLocalDbBackup(backup: File? = null) = runBackup {
    DatabaseSafetyBackup.restoreFromLatestBackup(app, database, backup).getOrThrow()
  }

  fun triggerForegroundCloudSync(fromImport: Boolean = false) {
    viewModelScope.launch {
      val config = configStore.getCurrentConfig()
      if (!config.syncEnabled || !UrlValidator.isValidHttpUrl(config.syncBaseUrl) ||
        !DiagnosticLogUploader.isNetworkConnected(app)) return@launch
      val now = SystemClock.elapsedRealtime()
      if (!fromImport && now - lastAutoPush < AUTO_PUSH_INTERVAL_MS) return@launch
      lastAutoPush = now
      runCatching {
        withContext(Dispatchers.IO) { push(config, skipUnchanged = !fromImport) }
      }.onFailure {
        if (it is CancellationException) throw it
        DiagnosticLogger.warn(LogTag.SYNC, "自动云端备份失败：${it.javaClass.simpleName}")
      }
    }
  }

  fun saveSyncServerConfig(baseUrl: String, tokenInput: String?, enabled: Boolean) {
    val cleanUrl = UrlValidator.normalizeBaseUrl(baseUrl)
    if (cleanUrl.isNotEmpty() && !UrlValidator.isValidHttpUrl(cleanUrl)) {
      _feedbackMessage.value = "云端地址格式有误，请检查后重试"
      return
    }
    viewModelScope.launch {
      configStore.updateSyncServerConfig(cleanUrl, tokenInput, enabled)
      _syncTestState.value = TestBadgeState.Idle
      DiagnosticLogger.info(LogTag.SYNC, "更新自建同步配置: baseUrl=$cleanUrl, enabled=$enabled")
      _feedbackMessage.value = "已保存云端同步设置"
    }
  }

  fun toggleSyncEnabled(enabled: Boolean) {
    viewModelScope.launch {
      configStore.updateSyncEnabled(enabled)
      DiagnosticLogger.info(LogTag.SYNC, "切换自建同步开关: enabled=$enabled")
      _feedbackMessage.value = if (enabled) "已开启前台自动备份" else "已关闭自动备份"
    }
  }

  fun testSyncConnection(baseUrl: String = "", tokenInput: String = "") {
    viewModelScope.launch {
      _syncTestState.value = TestBadgeState.Testing
      val current = configStore.getCurrentConfig()
      val effectiveUrl = baseUrl.ifBlank { current.syncBaseUrl }
      val effectiveToken = tokenInput.ifBlank { current.syncBearerToken }
      when (val result = syncClient.checkHealth(effectiveUrl, effectiveToken)) {
        is ConnectionTestResult.Success -> {
          _syncTestState.value = TestBadgeState.Idle
          _feedbackMessage.value = "云端同步连接正常"
        }
        is ConnectionTestResult.Error -> _syncTestState.value = TestBadgeState.Error("云端同步连接失败，请检查网络、地址和密钥")
      }
    }
  }

  fun clearSyncTestState() {
    _syncTestState.value = TestBadgeState.Idle
  }

  // --- JSON 一键导入 / 导出配置 ---

  fun importConfigJson(rawJson: String, onSuccess: () -> Unit = {}) {
    viewModelScope.launch {
      configStore.importConfigJson(rawJson).fold(
        onSuccess = { summary ->
          _aiTestState.value = TestBadgeState.Idle
          _imageTestState.value = TestBadgeState.Idle
          _syncTestState.value = TestBadgeState.Idle
          _logUploadState.value = TestBadgeState.Idle
          val sectionsText = summary.updatedSections.joinToString("、")
          DiagnosticLogger.info(
            LogTag.UI,
            "JSON 配置增量导入成功: sections=$sectionsText, fieldCount=${summary.updatedFieldCount}",
          )
          _feedbackMessage.value = "已更新 ${summary.updatedFieldCount} 项设置（$sectionsText）"
          if ("自建同步" in summary.updatedSections && JSONObject(rawJson).optJSONObject("syncServer")?.optBoolean("enabled") == true) {
            triggerForegroundCloudSync(fromImport = true)
          }
          onSuccess()
        },
        onFailure = { err ->
          DiagnosticLogger.warn(LogTag.UI, "JSON 配置导入失败: ${err.localizedMessage.orEmpty()}", throwable = err)
          _feedbackMessage.value = err.localizedMessage ?: "JSON 配置导入失败"
        },
      )
    }
  }

  suspend fun exportConfigJson(includeTokens: Boolean): String {
    DiagnosticLogger.info(LogTag.UI, "导出 JSON 配置: includeTokens=$includeTokens")
    return configStore.exportConfigJson(includeTokens)
  }

  // --- 诊断与日志同步 ---

  fun saveLogServerConfig(uploadUrl: String, tokenInput: String?, autoSyncEnabled: Boolean) {
    val cleanUrl = uploadUrl.trim()
    if (cleanUrl.isNotEmpty() && !UrlValidator.isValidHttpUrl(cleanUrl)) {
      _feedbackMessage.value = "日志同步地址格式有误，请检查后重试"
      return
    }
    viewModelScope.launch {
      configStore.updateLogServerConfig(cleanUrl, tokenInput, autoSyncEnabled)
      _logUploadState.value = TestBadgeState.Idle
      DiagnosticLogger.info(LogTag.SYNC, "更新日志上报配置: uploadUrl=$cleanUrl, autoSyncEnabled=$autoSyncEnabled")
      _feedbackMessage.value = "已保存日志同步设置"
    }
  }

  fun toggleLogAutoSync(enabled: Boolean) {
    viewModelScope.launch {
      configStore.updateLogAutoSyncEnabled(enabled)
      DiagnosticLogger.info(LogTag.SYNC, "切换自动同步日志开关: autoSyncEnabled=$enabled")
      if (enabled) {
        triggerForegroundLogSync()
      }
    }
  }

  fun uploadDiagnosticLogsManual() {
    viewModelScope.launch {
      val cfg = configStore.getCurrentConfig()
      if (cfg.logUploadUrl.isBlank()) {
        _logUploadState.value = TestBadgeState.Error("请先填写日志同步地址")
        return@launch
      }
      _logUploadState.value = TestBadgeState.Testing
      showLogResult(DiagnosticLogUploader.uploadPendingLogs(cfg.logUploadUrl, cfg.logBearerToken))
    }
  }

  fun triggerForegroundLogSync() {
    viewModelScope.launch {
      val cfg = configStore.getCurrentConfig()
      DiagnosticLogUploader.syncPendingIfAutoEnabled(getApplication(), cfg)
    }
  }

  private fun showLogResult(result: LogUploadResult) {
    if (result is LogUploadResult.Error) {
      _logUploadState.value = TestBadgeState.Error("日志同步失败，请检查网络、地址和密钥")
      return
    }
    _logUploadState.value = TestBadgeState.Idle
    val snapshot = DiagnosticLogger.snapshotFlow.value
    _feedbackMessage.value = if (result is LogUploadResult.Success) {
      val progress = if (snapshot.pendingCount == 0) "本地共 ${snapshot.totalCount} 条已全部同步"
        else "还有 ${snapshot.pendingCount} 条待同步"
      "本次新增同步 ${result.uploadedCount} 条，$progress"
    } else {
      "当前所有日志均已同步，无需重复上传"
    }
  }

  fun clearDiagnosticLogs() {
    DiagnosticLogger.clearAllLogs()
    _logUploadState.value = TestBadgeState.Idle
    _feedbackMessage.value = "已清空本地诊断日志"
  }

  // --- Google 账号登录（使用内置常量 DEFAULT_WEB_CLIENT_ID） ---

  fun signInWithGoogle(activity: Activity) {
    viewModelScope.launch {
      val config = configStore.getCurrentConfig()
      _isSigningIn.value = true
      try {
        when (val result = GoogleSignInHelper.signIn(activity, GoogleSignInHelper.DEFAULT_WEB_CLIENT_ID)) {
          is GoogleSignInResult.Success -> {
            val profile = result.profile
            var sessionToken = ""
            var extraMsg = ""
            if (config.authExchangeUrl.isNotBlank()) {
              val exchanged =
                AuthExchangeClient.exchangeGoogleIdToken(config.authExchangeUrl, profile.idToken)
              if (exchanged.success) {
                sessionToken = exchanged.sessionToken
                extraMsg = "（已同步后端 Session）"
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
          GoogleSignInResult.MissingClientId -> {
            _feedbackMessage.value = "请先在 GoogleSignInHelper.DEFAULT_WEB_CLIENT_ID 中替换为真实 Web Client ID"
          }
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
      DiagnosticLogger.info(LogTag.UPDATE, "更新 GitHub 仓库: repo=$clean")
      _feedbackMessage.value = "已更新 GitHub 仓库为 $clean"
    }
  }

  private fun AppConfig.cachedUpdate() = UpdateUiState.Available(
    versionTag = latestVersionTag,
    apkUrl = latestApkUrl,
    apkName = "medtrace-$latestVersionTag.apk",
    apkSizeBytes = latestApkSize,
    notes = latestReleaseNotes,
    htmlUrl = latestHtmlUrl,
  )

  fun openUpdateDialog() {
    if (_updateState.value == UpdateUiState.Idle) _updateState.value = uiState.value.updateState
    _showUpdateDialog.value = true
  }

  fun dismissUpdateDialog() {
    _showUpdateDialog.value = false
    val available = _updateState.value as? UpdateUiState.Available ?: return
    viewModelScope.launch { configStore.dismissUpdatePrompt(available.versionTag) }
  }

  fun triggerAutoUpdateCheck() {
    if (autoCheckJob?.isActive == true || !DiagnosticLogUploader.isNetworkConnected(app)) return
    when (_updateState.value) {
      UpdateUiState.Checking, is UpdateUiState.Downloading, is UpdateUiState.ReadyToInstall -> return
      else -> Unit
    }
    autoCheckJob = viewModelScope.launch {
      var config = configStore.getCurrentConfig()
      if (UpdatePromptPolicy.shouldAutoCheck(System.currentTimeMillis(), config.lastUpdateCheckedAt, hasCheckedInProcess)) {
        if (checkAndCacheRelease(config) is GitHubCheckResult.Error) return@launch
        config = configStore.getCurrentConfig()
      }
      val show = UpdatePromptPolicy.shouldShowAutoPrompt(
        config.latestVersionTag, BuildConfig.VERSION_NAME, config.dismissedUpdateTag,
        config.dismissedUpdateAt, System.currentTimeMillis(),
      )
      if (show) {
        _updateState.value = config.cachedUpdate()
        openUpdateDialog()
      }
    }
  }

  private suspend fun checkAndCacheRelease(config: AppConfig): GitHubCheckResult {
    hasCheckedInProcess = true
    val result = GitHubUpdater.checkLatestRelease(config.githubRepo)
    if (result is GitHubCheckResult.Success) {
      val rel = result.release
      configStore.saveLatestRelease(
        checkedAt = System.currentTimeMillis(),
        versionTag = rel.tagName,
        apkUrl = rel.apkDownloadUrl,
        apkSize = rel.apkSizeBytes,
        notes = rel.releaseNotes,
        htmlUrl = rel.htmlUrl,
      )
    }
    return result
  }

  fun checkForUpdates() {
    autoCheckJob?.cancel()
    _updateState.value = UpdateUiState.Checking
    viewModelScope.launch {
      when (val result = checkAndCacheRelease(configStore.getCurrentConfig())) {
        is GitHubCheckResult.Success -> {
          val rel = result.release
          if (rel.hasNewerVersion) {
            _updateState.value = UpdateUiState.Available(
              versionTag = rel.tagName,
              apkUrl = rel.apkDownloadUrl,
              apkName = rel.apkAssetName,
              apkSizeBytes = rel.apkSizeBytes,
              notes = rel.releaseNotes,
              htmlUrl = rel.htmlUrl,
            )
            openUpdateDialog()
            _feedbackMessage.value = "发现新版本 ${rel.tagName}"
          } else {
            _updateState.value = UpdateUiState.UpToDate(rel.tagName)
            _feedbackMessage.value = "当前已是最新版本（v${BuildConfig.VERSION_NAME}）"
          }
        }
        is GitHubCheckResult.Error -> _updateState.value = UpdateUiState.Error(result.message)
      }
    }
  }

  fun downloadAndInstallApk(available: UpdateUiState.Available) {
    if (available.apkUrl.isBlank()) {
      _feedbackMessage.value = "该 Release 暂未附带 .apk 安装包，请前往 GitHub 页面查看"
      return
    }
    autoCheckJob?.cancel()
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
    refreshReminderPermissions()
    if (!GitHubUpdater.canInstallPackages(ctx)) {
      _feedbackMessage.value = "请先允许“安装未知应用”权限，返回后点击安装"
      GitHubUpdater.openUnknownSourcesSettings(ctx)
      return
    }
    val launched = GitHubUpdater.launchApkInstaller(ctx, apkFile)
    if (!launched) {
      DiagnosticLogger.warn(LogTag.UPDATE, "无法调起系统安装器: file=${apkFile.name}")
      _feedbackMessage.value = "无法调起系统安装器，请检查安装包是否完整"
    }
  }

  fun saveAiPromptTemplate(template: String) {
    viewModelScope.launch {
      configStore.updateAiPromptTemplate(template)
      _feedbackMessage.value = "已保存为默认 AI 提示词模板"
    }
  }

  fun resetAiPromptTemplate() {
    viewModelScope.launch {
      configStore.resetAiPromptTemplate()
      _feedbackMessage.value = "已恢复默认 AI 提示词模板"
    }
  }
}
