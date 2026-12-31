package com.example.ui.screens

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.NotificationsNone
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Update
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil.compose.AsyncImage
import com.example.data.config.UrlValidator
import com.example.reminder.ReminderScheduler
import com.example.ui.SettingsUiState
import com.example.ui.SettingsViewModel
import com.example.ui.TodayUiState
import com.example.ui.UpdateUiState
import com.example.ui.theme.MedAmberDark
import com.example.ui.theme.MedAmberSoft
import com.example.ui.theme.MedBg
import com.example.ui.theme.MedBlue
import com.example.ui.theme.MedBlueSoft
import com.example.ui.theme.MedDivider
import com.example.ui.theme.MedGreenDark
import com.example.ui.theme.MedGreenSoft
import com.example.ui.theme.MedRed
import com.example.ui.theme.MedRedSoft
import com.example.ui.theme.MedSurface
import com.example.ui.theme.MedTextPrimary
import com.example.ui.theme.MedTextSecondary
import com.example.ui.theme.MedTextTertiary

@Composable
fun ProfileSettingsScreen(
  todayState: TodayUiState,
  settingsState: SettingsUiState,
  settingsViewModel: SettingsViewModel,
  onClearSampleData: () -> Unit,
  onRestoreSampleData: () -> Unit,
  onShowMessage: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val lifecycleOwner = LocalLifecycleOwner.current

  var showAiDialog by remember { mutableStateOf(false) }
  var showImageDialog by remember { mutableStateOf(false) }
  var showWebAiDialog by remember { mutableStateOf(false) }
  var showGoogleDialog by remember { mutableStateOf(false) }
  var showGithubRepoDialog by remember { mutableStateOf(false) }
  var showUpdateDialog by remember { mutableStateOf(false) }

  // 回到页面时自动刷新通知 / 精确闹钟 / 安装未知应用权限状态
  DisposableEffect(lifecycleOwner) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_RESUME) {
        settingsViewModel.refreshPermissions()
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
  }

  val notifLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
      settingsViewModel.refreshPermissions()
      if (granted) {
        settingsViewModel.syncReminders(silent = false)
      } else {
        onShowMessage("未授予通知权限，可点击状态标签前往系统设置开启")
      }
    }

  val config = settingsState.config

  LazyColumn(
    modifier = modifier.fillMaxSize().background(MedBg),
    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 28.dp),
    verticalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    item(key = "profile_header", contentType = "header") {
      Text(
        text = "我的",
        style = MaterialTheme.typography.headlineLarge,
        color = MedTextPrimary,
        modifier = Modifier.padding(bottom = 2.dp),
      )
    }

    // 1. Google 账号卡片
    item(key = "google_account_card", contentType = "card") {
      Surface(
        shape = RoundedCornerShape(22.dp),
        color = MedSurface,
        shadowElevation = 2.dp,
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
          ) {
            Box(
              modifier = Modifier.size(58.dp).clip(CircleShape).background(MedRedSoft),
              contentAlignment = Alignment.Center,
            ) {
              if (config.googleSignedIn && config.googleAvatarUrl.isNotBlank()) {
                AsyncImage(
                  model = config.googleAvatarUrl,
                  contentDescription = "Google 账号头像",
                  contentScale = ContentScale.Crop,
                  modifier = Modifier.fillMaxSize(),
                )
              } else if (config.googleSignedIn) {
                Text(
                  text = config.googleDisplayName.take(1).uppercase().ifBlank { "G" },
                  style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                  color = MedRed,
                )
              } else {
                Icon(
                  imageVector = Icons.Rounded.Person,
                  contentDescription = "未登录",
                  tint = MedRed,
                  modifier = Modifier.size(30.dp),
                )
              }
            }

            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
              Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                  text = if (config.googleSignedIn) config.googleDisplayName else "未登录 Google 账号",
                  style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                  color = MedTextPrimary,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
                if (config.googleSignedIn) {
                  Surface(shape = CircleShape, color = MedBlueSoft) {
                    Text(
                      text = "Google 账号",
                      style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                      color = MedBlue,
                      modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                  }
                }
              }
              Text(
                text =
                  when {
                    config.googleSignedIn -> config.googleEmail
                    config.googleWebClientId.isNotBlank() -> "已配置 Client ID，点击下方使用 Google 登录"
                    else -> "使用 Credential Manager 登录（需先配置 Web Client ID）"
                  },
                style = MaterialTheme.typography.bodySmall,
                color = MedTextSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
              )
            }

            if (settingsState.isSigningIn) {
              CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp, color = MedBlue)
            } else {
              IconButton(
                onClick = {
                  val activity = context.findActivity()
                  if (activity != null) {
                    settingsViewModel.signInWithGoogle(activity) { showGoogleDialog = true }
                  } else {
                    onShowMessage("当前环境无法发起登录弹窗")
                  }
                },
                modifier = Modifier.testTag("profile_google_switch_button"),
              ) {
                Icon(
                  imageVector = Icons.Rounded.SwapHoriz,
                  contentDescription = "登录或切换 Google 账号",
                  tint = MedTextSecondary,
                )
              }
            }
          }

          HorizontalDivider(color = MedDivider)

          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
              Icon(
                imageVector = if (config.googleSignedIn) Icons.Rounded.CloudDone else Icons.Rounded.CloudOff,
                contentDescription = null,
                tint = if (config.googleSignedIn) MedGreenDark else MedTextTertiary,
                modifier = Modifier.size(18.dp),
              )
              Text(
                text =
                  when {
                    config.googleSignedIn && config.authExchangeUrl.isNotBlank() -> "已连接账号并配置交换"
                    config.googleSignedIn -> "已登录（本地档案）"
                    else -> "仅使用本地档案"
                  },
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                color = if (config.googleSignedIn) MedGreenDark else MedTextSecondary,
              )
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
              Text(
                text = "配置 Client ID",
                style = MaterialTheme.typography.labelMedium,
                color = MedTextSecondary,
                modifier =
                  Modifier.clip(RoundedCornerShape(8.dp))
                    .clickable { showGoogleDialog = true }
                    .padding(horizontal = 8.dp, vertical = 6.dp)
                    .testTag("profile_google_config_button"),
              )
              Text("|", color = MedDivider, style = MaterialTheme.typography.labelMedium)
              if (config.googleSignedIn) {
                Text(
                  text = "退出登录",
                  style = MaterialTheme.typography.labelMedium,
                  color = MedTextSecondary,
                  modifier =
                    Modifier.clip(RoundedCornerShape(8.dp))
                      .clickable { settingsViewModel.signOutGoogle() }
                      .padding(horizontal = 8.dp, vertical = 6.dp)
                      .testTag("profile_google_signout_button"),
                )
              } else {
                Text(
                  text = "立即登录",
                  style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                  color = MedRed,
                  modifier =
                    Modifier.clip(RoundedCornerShape(8.dp))
                      .clickable {
                        val activity = context.findActivity()
                        if (activity != null) {
                          settingsViewModel.signInWithGoogle(activity) { showGoogleDialog = true }
                        }
                      }
                      .padding(horizontal = 8.dp, vertical = 6.dp)
                      .testTag("profile_google_signin_button"),
                )
              }
            }
          }
        }
      }
    }

    // 2. AI 接口配置
    item(key = "ai_config_card", contentType = "card") {
      SettingsSectionCard(
        icon = Icons.Rounded.AutoAwesome,
        title = "AI 接口配置",
      ) {
        SettingsValueRow(
          label = "服务器 Base URL",
          value = config.aiBaseUrl.ifBlank { "未配置" },
          onClick = {
            settingsViewModel.clearAiTestState()
            showAiDialog = true
          },
          testTag = "settings_ai_url_row",
        )
        HorizontalDivider(color = MedDivider.copy(alpha = 0.7f))
        SettingsStatusRow(
          label = "Token 状态",
          isPositive = config.aiBearerToken.isNotBlank(),
          positiveText = "已配置",
          negativeText = "未配置",
          onClick = {
            settingsViewModel.clearAiTestState()
            showAiDialog = true
          },
          testTag = "settings_ai_token_row",
        )
        HorizontalDivider(color = MedDivider.copy(alpha = 0.7f))
        SettingsValueRow(
          label = "当前模型",
          value = config.aiModel,
          onClick = {
            settingsViewModel.clearAiTestState()
            showAiDialog = true
          },
          testTag = "settings_ai_model_row",
        )
        HorizontalDivider(color = MedDivider.copy(alpha = 0.7f))
        SettingsValueRow(
          label = "网页 AI 默认目标",
          value = config.resolvedWebAiLabel,
          onClick = { showWebAiDialog = true },
          testTag = "settings_web_ai_row",
        )
      }
    }

    // 3. 病历图片存储
    item(key = "image_server_card", contentType = "card") {
      SettingsSectionCard(
        icon = Icons.Rounded.Dns,
        title = "病历图片存储",
      ) {
        SettingsValueRow(
          label = "自建服务器",
          value = config.imageBaseUrl.ifBlank { "未配置" },
          onClick = {
            settingsViewModel.clearImageTestState()
            showImageDialog = true
          },
          testTag = "settings_image_url_row",
        )
        HorizontalDivider(color = MedDivider.copy(alpha = 0.7f))
        SettingsStatusRow(
          label = "鉴权 Token",
          isPositive = config.imageBearerToken.isNotBlank(),
          positiveText = "已配置",
          negativeText = "未填 / 公开",
          onClick = {
            settingsViewModel.clearImageTestState()
            showImageDialog = true
          },
          testTag = "settings_image_token_row",
        )
      }
    }

    // 4. 提醒权限
    item(key = "reminder_permissions_card", contentType = "card") {
      SettingsSectionCard(
        icon = Icons.Rounded.NotificationsNone,
        title = "提醒权限",
      ) {
        SettingsStatusRow(
          label = "精确闹钟",
          isPositive = settingsState.canScheduleExactAlarms,
          positiveText = "已开启",
          negativeText = "去开启",
          onClick = { ReminderScheduler.openExactAlarmSettings(context) },
          testTag = "settings_exact_alarm_row",
        )
        HorizontalDivider(color = MedDivider.copy(alpha = 0.7f))
        SettingsStatusRow(
          label = "通知权限",
          isPositive = settingsState.hasNotificationPermission,
          positiveText = "已开启",
          negativeText = "去开启",
          onClick = {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !settingsState.hasNotificationPermission) {
              notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
              ReminderScheduler.openNotificationSettings(context)
            }
          },
          testTag = "settings_notif_perm_row",
        )
        HorizontalDivider(color = MedDivider.copy(alpha = 0.7f))
        SettingsValueRow(
          label = "本地定时任务",
          value = "已同步 ${settingsState.activeScheduledAlarmCount} 项",
          onClick = { settingsViewModel.syncReminders(silent = false) },
          testTag = "settings_sync_alarms_row",
        )
      }
    }

    // 5. 自动更新（GitHub Releases）
    item(key = "auto_update_card", contentType = "card") {
      SettingsSectionCard(
        icon = Icons.Rounded.Update,
        title = "自动更新",
      ) {
        SettingsValueRow(
          label = "GitHub 仓库",
          value = config.githubRepo,
          onClick = { showGithubRepoDialog = true },
          testTag = "settings_github_repo_row",
        )
        HorizontalDivider(color = MedDivider.copy(alpha = 0.7f))
        SettingsValueRow(
          label = "当前版本",
          value = "v${settingsState.currentVersionName}",
          onClick = { settingsViewModel.checkForUpdates() },
          testTag = "settings_check_update_row",
        )

        Spacer(modifier = Modifier.height(6.dp))
        UpdateActionBanner(
          updateState = settingsState.updateState,
          onCheck = { settingsViewModel.checkForUpdates() },
          onOpenDialog = { showUpdateDialog = true },
        )
      }
    }

    // 6. 本地示例健康档案（保留一键清空/恢复入口）
    item(key = "sample_data_card", contentType = "card") {
      Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = MedSurface,
        shadowElevation = 2.dp,
      ) {
        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth(),
          ) {
            Column(verticalArrangement = Arrangement.spacedBy(3.dp), modifier = Modifier.weight(1f)) {
              Text("本地示例健康档案", style = MaterialTheme.typography.titleMedium, color = MedTextPrimary)
              Text(
                "已内置 ${todayState.drugCatalog.size} 种常见药品词库（清空档案仍保留）",
                style = MaterialTheme.typography.bodySmall,
                color = MedTextSecondary,
              )
            }
            Surface(
              shape = CircleShape,
              color = if (todayState.isSampleDataActive) MedGreenSoft else MedRedSoft,
            ) {
              Text(
                text = if (todayState.isSampleDataActive) "已加载" else "已清空",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = if (todayState.isSampleDataActive) MedGreenDark else MedRed,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
              )
            }
          }

          Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Surface(
              onClick = onClearSampleData,
              shape = RoundedCornerShape(14.dp),
              color = MedSurface,
              border = BorderStroke(1.dp, MedDivider),
              modifier = Modifier.weight(1f).height(48.dp).testTag("profile_clear_sample_button"),
            ) {
              Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                Icon(Icons.Rounded.DeleteOutline, contentDescription = null, tint = MedRed, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("一键清空档案", style = MaterialTheme.typography.labelLarge, color = MedRed)
              }
            }
            Button(
              onClick = onRestoreSampleData,
              shape = RoundedCornerShape(14.dp),
              colors = ButtonDefaults.buttonColors(containerColor = MedRed, contentColor = MedSurface),
              modifier = Modifier.weight(1f).height(48.dp).testTag("profile_restore_sample_button"),
            ) {
              Icon(Icons.Rounded.Restore, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(modifier = Modifier.width(6.dp))
              Text("恢复示例档案", style = MaterialTheme.typography.labelLarge)
            }
          }
        }
      }
    }
  }

  if (showAiDialog) {
    AiServerConfigDialog(
      config = config,
      testState = settingsState.aiTestState,
      fetchedModels = settingsState.fetchedModels,
      isFetchingModels = settingsState.isFetchingModels,
      onFetchModels = settingsViewModel::fetchModels,
      onTest = settingsViewModel::testAiConnection,
      onDismiss = { showAiDialog = false },
      onSave = settingsViewModel::saveAiConfig,
    )
  }

  if (showImageDialog) {
    ImageServerConfigDialog(
      config = config,
      testState = settingsState.imageTestState,
      onTest = settingsViewModel::testImageConnection,
      onDismiss = { showImageDialog = false },
      onSave = settingsViewModel::saveImageServerConfig,
    )
  }

  if (showWebAiDialog) {
    WebAiTargetPickerDialog(
      current = config.webAiTarget,
      currentCustomUrl = config.customWebAiUrl,
      onDismiss = { showWebAiDialog = false },
      onSelect = { target, customUrl -> settingsViewModel.saveWebAiTarget(target, customUrl) },
    )
  }

  if (showGoogleDialog) {
    GoogleConfigDialog(
      config = config,
      onDismiss = { showGoogleDialog = false },
      onSave = settingsViewModel::saveGoogleConfig,
    )
  }

  if (showGithubRepoDialog) {
    GithubRepoDialog(
      currentRepo = config.githubRepo,
      onDismiss = { showGithubRepoDialog = false },
      onSave = settingsViewModel::saveGithubRepo,
    )
  }

  if (showUpdateDialog) {
    ReleaseUpdateDialog(
      updateState = settingsState.updateState,
      canInstallPackages = settingsState.canInstallPackages,
      onDownloadAndInstall = settingsViewModel::downloadAndInstallApk,
      onInstallReady = { ready -> settingsViewModel.installDownloadedApk(ready.apkFile) },
      onOpenReleasePage = { url ->
        if (UrlValidator.isValidHttpUrl(url)) {
          runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
          }
        }
      },
      onOpenUnknownSources = {
        com.example.data.remote.GitHubUpdater.openUnknownSourcesSettings(context)
      },
      onDismiss = { showUpdateDialog = false },
    )
  }
}

@Composable
private fun SettingsSectionCard(
  icon: ImageVector,
  title: String,
  content: @Composable () -> Unit,
) {
  Surface(
    shape = RoundedCornerShape(22.dp),
    color = MedSurface,
    shadowElevation = 2.dp,
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp)) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.padding(bottom = 8.dp),
      ) {
        Icon(icon, contentDescription = null, tint = MedRed, modifier = Modifier.size(20.dp))
        Text(
          text = title,
          style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
          color = MedTextPrimary,
        )
      }
      content()
    }
  }
}

@Composable
private fun SettingsValueRow(
  label: String,
  value: String,
  onClick: () -> Unit,
  testTag: String,
) {
  Row(
    modifier =
      Modifier.fillMaxWidth()
        .heightIn(min = 48.dp)
        .clip(RoundedCornerShape(10.dp))
        .clickable(onClick = onClick)
        .padding(vertical = 8.dp)
        .testTag(testTag),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.SpaceBetween,
  ) {
    Text(text = label, style = MaterialTheme.typography.bodyLarge, color = MedTextPrimary)
    Spacer(modifier = Modifier.width(12.dp))
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f, fill = false)) {
      Text(
        text = value,
        style = MaterialTheme.typography.bodyMedium,
        color = MedTextSecondary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      Icon(
        imageVector = Icons.Rounded.ChevronRight,
        contentDescription = null,
        tint = MedTextTertiary,
        modifier = Modifier.size(20.dp),
      )
    }
  }
}

@Composable
private fun SettingsStatusRow(
  label: String,
  isPositive: Boolean,
  positiveText: String,
  negativeText: String,
  onClick: () -> Unit,
  testTag: String,
) {
  Row(
    modifier =
      Modifier.fillMaxWidth()
        .heightIn(min = 48.dp)
        .clip(RoundedCornerShape(10.dp))
        .clickable(onClick = onClick)
        .padding(vertical = 8.dp)
        .testTag(testTag),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.SpaceBetween,
  ) {
    Text(text = label, style = MaterialTheme.typography.bodyLarge, color = MedTextPrimary)
    Surface(
      shape = CircleShape,
      color = if (isPositive) MedGreenSoft else MedAmberSoft,
    ) {
      Row(
        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        Icon(
          imageVector = if (isPositive) Icons.Rounded.Check else Icons.Rounded.WarningAmber,
          contentDescription = null,
          tint = if (isPositive) MedGreenDark else MedAmberDark,
          modifier = Modifier.size(14.dp),
        )
        Text(
          text = if (isPositive) positiveText else negativeText,
          style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
          color = if (isPositive) MedGreenDark else MedAmberDark,
        )
      }
    }
  }
}

@Composable
private fun UpdateActionBanner(
  updateState: UpdateUiState,
  onCheck: () -> Unit,
  onOpenDialog: () -> Unit,
) {
  when (updateState) {
    UpdateUiState.Idle -> {
      Surface(
        onClick = onCheck,
        shape = RoundedCornerShape(14.dp),
        color = MedRedSoft,
        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("settings_update_banner"),
      ) {
        Row(
          modifier = Modifier.padding(horizontal = 14.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Rounded.Update, contentDescription = null, tint = MedRed, modifier = Modifier.size(18.dp))
            Text("检查 GitHub Releases 更新", style = MaterialTheme.typography.labelLarge, color = MedRed)
          }
          Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = MedRed, modifier = Modifier.size(20.dp))
        }
      }
    }
    UpdateUiState.Checking -> {
      Surface(
        shape = RoundedCornerShape(14.dp),
        color = MedBlueSoft,
        modifier = Modifier.fillMaxWidth().height(48.dp),
      ) {
        Row(
          modifier = Modifier.padding(horizontal = 14.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = MedBlue)
          Text("正在检查最新版本…", style = MaterialTheme.typography.labelLarge, color = MedBlue)
        }
      }
    }
    is UpdateUiState.UpToDate -> {
      Surface(
        onClick = onCheck,
        shape = RoundedCornerShape(14.dp),
        color = MedGreenSoft,
        modifier = Modifier.fillMaxWidth().height(48.dp),
      ) {
        Row(
          modifier = Modifier.padding(horizontal = 14.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Rounded.Check, contentDescription = null, tint = MedGreenDark, modifier = Modifier.size(18.dp))
            Text("已是最新版本（${updateState.versionTag}）", style = MaterialTheme.typography.labelLarge, color = MedGreenDark)
          }
          Text("重新检查", style = MaterialTheme.typography.labelSmall, color = MedGreenDark)
        }
      }
    }
    is UpdateUiState.Available -> {
      Surface(
        onClick = onOpenDialog,
        shape = RoundedCornerShape(14.dp),
        color = MedRedSoft,
        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("settings_update_available_banner"),
      ) {
        Row(
          modifier = Modifier.padding(horizontal = 14.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Rounded.Update, contentDescription = null, tint = MedRed, modifier = Modifier.size(18.dp))
            Text(
              "发现 ${updateState.versionTag} APK，点击更新",
              style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
              color = MedRed,
            )
          }
          Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = MedRed, modifier = Modifier.size(20.dp))
        }
      }
    }
    is UpdateUiState.Downloading -> {
      Surface(
        onClick = onOpenDialog,
        shape = RoundedCornerShape(14.dp),
        color = MedRedSoft,
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
          val pct = (updateState.progress * 100).toInt().coerceIn(0, 100)
          Text("正在下载 ${updateState.versionTag}（$pct%）", style = MaterialTheme.typography.labelMedium, color = MedRed)
          LinearProgressIndicator(
            progress = { updateState.progress },
            color = MedRed,
            trackColor = MedSurface,
            modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape),
          )
        }
      }
    }
    is UpdateUiState.ReadyToInstall -> {
      Surface(
        onClick = onOpenDialog,
        shape = RoundedCornerShape(14.dp),
        color = MedGreenSoft,
        modifier = Modifier.fillMaxWidth().height(48.dp),
      ) {
        Row(
          modifier = Modifier.padding(horizontal = 14.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Text("${updateState.versionTag} 已就绪，点击安装", style = MaterialTheme.typography.labelLarge, color = MedGreenDark)
          Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = MedGreenDark, modifier = Modifier.size(20.dp))
        }
      }
    }
    is UpdateUiState.Error -> {
      Surface(
        onClick = onCheck,
        shape = RoundedCornerShape(14.dp),
        color = MedAmberSoft,
        modifier = Modifier.fillMaxWidth(),
      ) {
        Row(
          modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Text(
            updateState.message,
            style = MaterialTheme.typography.bodySmall,
            color = MedAmberDark,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
          )
          Spacer(modifier = Modifier.width(8.dp))
          Text("重试", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = MedAmberDark)
        }
      }
    }
  }
}

private tailrec fun Context.findActivity(): Activity? =
  when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
  }
