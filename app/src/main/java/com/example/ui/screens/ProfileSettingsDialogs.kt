package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.data.config.AppConfig
import com.example.data.config.WebAiTarget
import com.example.data.remote.GitHubUpdater
import com.example.ui.TestBadgeState
import com.example.ui.UpdateUiState
import com.example.ui.theme.MedBlue
import com.example.ui.theme.MedBlueSoft
import com.example.ui.theme.MedDivider
import com.example.ui.theme.MedGreen
import com.example.ui.theme.MedGreenDark
import com.example.ui.theme.MedGreenSoft
import com.example.ui.theme.MedRed
import com.example.ui.theme.MedRedSoft
import com.example.ui.theme.MedSurface
import com.example.ui.theme.MedSurfaceMuted
import com.example.ui.theme.MedTextPrimary
import com.example.ui.theme.MedTextSecondary

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun AiServerConfigDialog(
  config: AppConfig,
  testState: TestBadgeState,
  fetchedModels: List<String>,
  isFetchingModels: Boolean,
  onFetchModels: (baseUrl: String, tokenInput: String) -> Unit,
  onTest: (baseUrl: String, tokenInput: String, model: String) -> Unit,
  onDismiss: () -> Unit,
  onSave: (baseUrl: String, tokenInput: String?, model: String) -> Unit,
) {
  val initialPresetId =
    remember(config.aiBaseUrl) {
      com.example.data.local.AiProviderPresets.ALL.firstOrNull {
        it.baseUrl.isNotEmpty() && config.aiBaseUrl.startsWith(it.baseUrl, ignoreCase = true)
      }?.id ?: "custom"
    }

  var savedCustomProxyUrl by remember(config.aiBaseUrl) {
    mutableStateOf(
      if (initialPresetId == "custom" && config.aiBaseUrl.isNotBlank()) config.aiBaseUrl else ""
    )
  }
  var savedCustomModel by remember(config.aiModel, initialPresetId) {
    mutableStateOf(
      if (initialPresetId == "custom") config.aiModel else ""
    )
  }

  var baseUrl by remember(config.aiBaseUrl) { mutableStateOf(config.aiBaseUrl) }
  var tokenInput by remember { mutableStateOf("") }
  var showToken by remember { mutableStateOf(false) }
  var model by remember(config.aiModel) { mutableStateOf(config.aiModel) }
  var selectedPresetId by remember(initialPresetId) { mutableStateOf(initialPresetId) }
  var showModelDropdown by remember { mutableStateOf(false) }

  val activePreset =
    com.example.data.local.AiProviderPresets.ALL.firstOrNull { it.id == selectedPresetId }
      ?: com.example.data.local.AiProviderPresets.ALL.last()

  val modelOptions =
    remember(selectedPresetId, activePreset.models, fetchedModels) {
      if (selectedPresetId == "custom") {
        fetchedModels.distinct()
      } else {
        (activePreset.models + fetchedModels).distinct()
      }
    }

  var showProviderDropdown by remember { mutableStateOf(false) }

  AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = MedSurface,
    shape = RoundedCornerShape(24.dp),
    title = { Text("配置 AI 接口（OpenAI 兼容）", style = MaterialTheme.typography.titleMedium) },
    text = {
      Column(
        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        ExposedDropdownMenuBox(
          expanded = showProviderDropdown,
          onExpandedChange = { showProviderDropdown = it },
          modifier = Modifier.fillMaxWidth(),
        ) {
          OutlinedTextField(
            value = activePreset.label,
            onValueChange = {},
            readOnly = true,
            label = { Text("常用服务商预设") },
            singleLine = true,
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = showProviderDropdown) },
            colors = ExposedDropdownMenuDefaults.outlinedTextFieldColors(),
            modifier =
              Modifier.menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                .fillMaxWidth()
                .testTag("ai_provider_dropdown"),
          )
          ExposedDropdownMenu(
            expanded = showProviderDropdown,
            onDismissRequest = { showProviderDropdown = false },
            modifier = Modifier.exposedDropdownSize().heightIn(max = 220.dp),
            containerColor = MedSurface,
          ) {
            com.example.data.local.AiProviderPresets.ALL.forEach { preset ->
              val selected = preset.id == selectedPresetId
              DropdownMenuItem(
                text = {
                  Text(
                    text = preset.label,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                    color = if (selected) MedRed else MedTextPrimary,
                  )
                },
                onClick = {
                  selectedPresetId = preset.id
                  showProviderDropdown = false
                  showModelDropdown = false
                  if (preset.id == "custom") {
                    baseUrl = savedCustomProxyUrl
                    model = savedCustomModel
                  } else {
                    baseUrl = preset.baseUrl
                    model = preset.defaultModel
                  }
                },
              )
            }
          }
        }

        OutlinedTextField(
          value = baseUrl,
          onValueChange = {
            baseUrl = it
            if (selectedPresetId == "custom") savedCustomProxyUrl = it
          },
          label = { Text("服务器 Base URL") },
          placeholder = {
            Text(
              if (selectedPresetId == "custom") "http://你的服务器IP:端口/v1"
              else activePreset.baseUrl
            )
          },
          singleLine = true,
          modifier = Modifier.fillMaxWidth().testTag("ai_base_url_input"),
        )
        OutlinedTextField(
          value = tokenInput,
          onValueChange = { tokenInput = it },
          label = {
            Text(if (config.aiBearerToken.isNotBlank()) "Bearer Token（留空保持已加密密钥）" else "Bearer Token")
          },
          placeholder = { Text("sk-...") },
          singleLine = true,
          visualTransformation = if (showToken) VisualTransformation.None else PasswordVisualTransformation(),
          leadingIcon = { Icon(Icons.Rounded.Lock, contentDescription = null, modifier = Modifier.size(18.dp)) },
          trailingIcon = {
            IconButton(onClick = { showToken = !showToken }) {
              Icon(
                imageVector = if (showToken) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                contentDescription = if (showToken) "隐藏密钥" else "显示密钥",
              )
            }
          },
          modifier = Modifier.fillMaxWidth().testTag("ai_token_input"),
        )

        ExposedDropdownMenuBox(
          expanded = showModelDropdown,
          onExpandedChange = { showModelDropdown = it },
          modifier = Modifier.fillMaxWidth(),
        ) {
          OutlinedTextField(
            value = model,
            onValueChange = {
              model = it
              if (selectedPresetId == "custom") savedCustomModel = it
            },
            label = { Text("默认模型名称") },
            placeholder = {
              Text(
                if (selectedPresetId == "custom") "手动输入或拉取 /v1/models"
                else activePreset.defaultModel
              )
            },
            singleLine = true,
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = showModelDropdown) },
            colors = ExposedDropdownMenuDefaults.outlinedTextFieldColors(),
            modifier =
              Modifier.menuAnchor(ExposedDropdownMenuAnchorType.PrimaryEditable)
                .fillMaxWidth()
                .testTag("ai_model_input"),
          )
          ExposedDropdownMenu(
            expanded = showModelDropdown,
            onDismissRequest = { showModelDropdown = false },
            modifier =
              Modifier.exposedDropdownSize()
                .heightIn(max = 220.dp),
            containerColor = MedSurface,
          ) {
            if (modelOptions.isEmpty()) {
              DropdownMenuItem(
                text = {
                  Text(
                    "暂无预设模型，请先点击下方「从服务器拉取模型列表」或直接手动输入",
                    style = MaterialTheme.typography.bodySmall,
                    color = MedTextSecondary,
                  )
                },
                onClick = { showModelDropdown = false },
              )
            } else {
              modelOptions.forEach { option ->
                DropdownMenuItem(
                  text = {
                    Text(
                      text = option,
                      fontWeight = if (option == model) FontWeight.Bold else FontWeight.Normal,
                      color = if (option == model) MedRed else MedTextPrimary,
                    )
                  },
                  onClick = {
                    model = option
                    if (selectedPresetId == "custom") savedCustomModel = option
                    showModelDropdown = false
                  },
                )
              }
            }
          }
        }

        Surface(
          onClick = { onFetchModels(baseUrl, tokenInput) },
          enabled = !isFetchingModels,
          shape = RoundedCornerShape(12.dp),
          color = MedSurfaceMuted,
          border = BorderStroke(1.dp, MedDivider),
          modifier = Modifier.fillMaxWidth().height(44.dp).testTag("ai_fetch_models_button"),
        ) {
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
            if (isFetchingModels) {
              CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = MedBlue)
              Spacer(modifier = Modifier.width(6.dp))
              Text("正在拉取模型列表…", style = MaterialTheme.typography.labelMedium, color = MedBlue)
            } else {
              Icon(Icons.Rounded.Refresh, contentDescription = null, tint = MedTextPrimary, modifier = Modifier.size(18.dp))
              Spacer(modifier = Modifier.width(6.dp))
              Text(
                if (fetchedModels.isEmpty()) "从服务器拉取模型列表" else "重新拉取模型（已获 ${fetchedModels.size} 个）",
                style = MaterialTheme.typography.labelMedium,
                color = MedTextPrimary,
              )
            }
          }
        }

        Surface(
          onClick = { onTest(baseUrl, tokenInput, model) },
          shape = RoundedCornerShape(12.dp),
          color = MedBlueSoft,
          modifier = Modifier.fillMaxWidth().height(48.dp).testTag("ai_test_conn_button"),
        ) {
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
            Icon(Icons.Rounded.NetworkCheck, contentDescription = null, tint = MedBlue, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("测试连通性（/v1/models）", style = MaterialTheme.typography.labelLarge, color = MedBlue)
          }
        }
        TestStatusBanner(testState)
      }
    },
    confirmButton = {
      Button(
        onClick = {
          onSave(baseUrl, tokenInput.takeIf { it.isNotBlank() }, model)
          onDismiss()
        },
        colors = ButtonDefaults.buttonColors(containerColor = MedRed, contentColor = MedSurface),
        modifier = Modifier.testTag("ai_config_save_button"),
      ) {
        Text("加密保存")
      }
    },
    dismissButton = { TextButton(onClick = onDismiss) { Text("取消", color = MedTextSecondary) } },
  )
}

@Composable
fun ImageServerConfigDialog(
  config: AppConfig,
  testState: TestBadgeState,
  onTest: (baseUrl: String, tokenInput: String) -> Unit,
  onDismiss: () -> Unit,
  onSave: (baseUrl: String, tokenInput: String?, uploadField: String) -> Unit,
) {
  var baseUrl by remember(config.imageBaseUrl) { mutableStateOf(config.imageBaseUrl) }
  var tokenInput by remember { mutableStateOf("") }
  var showToken by remember { mutableStateOf(false) }
  var uploadField by remember(config.imageUploadField) { mutableStateOf(config.imageUploadField) }

  AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = MedSurface,
    shape = RoundedCornerShape(24.dp),
    title = { Text("配置病历图片存储服务器", style = MaterialTheme.typography.titleMedium) },
    text = {
      Column(
        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Text(
          "病历原图将压缩保存至本地并上传存档；多模态识别时直接传递本地压缩图，避免内网拉取失败。",
          style = MaterialTheme.typography.bodySmall,
          color = MedTextSecondary,
        )
        OutlinedTextField(
          value = baseUrl,
          onValueChange = { baseUrl = it },
          label = { Text("图床 Base URL") },
          placeholder = { Text("http://192.168.1.20:8080") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth().testTag("image_base_url_input"),
        )
        OutlinedTextField(
          value = tokenInput,
          onValueChange = { tokenInput = it },
          label = {
            Text(if (config.imageBearerToken.isNotBlank()) "Bearer Token（留空保持原密钥）" else "Bearer Token（可选）")
          },
          singleLine = true,
          visualTransformation = if (showToken) VisualTransformation.None else PasswordVisualTransformation(),
          leadingIcon = { Icon(Icons.Rounded.Lock, contentDescription = null, modifier = Modifier.size(18.dp)) },
          trailingIcon = {
            IconButton(onClick = { showToken = !showToken }) {
              Icon(
                imageVector = if (showToken) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                contentDescription = if (showToken) "隐藏密钥" else "显示密钥",
              )
            }
          },
          modifier = Modifier.fillMaxWidth().testTag("image_token_input"),
        )
        OutlinedTextField(
          value = uploadField,
          onValueChange = { uploadField = it },
          label = { Text("Multipart 上传字段名") },
          placeholder = { Text("file") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
        Surface(
          onClick = { onTest(baseUrl, tokenInput) },
          shape = RoundedCornerShape(12.dp),
          color = MedBlueSoft,
          modifier = Modifier.fillMaxWidth().height(48.dp).testTag("image_test_conn_button"),
        ) {
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
            Icon(Icons.Rounded.NetworkCheck, contentDescription = null, tint = MedBlue, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("测试图床连通性", style = MaterialTheme.typography.labelLarge, color = MedBlue)
          }
        }
        TestStatusBanner(testState)
      }
    },
    confirmButton = {
      Button(
        onClick = {
          onSave(baseUrl, tokenInput.takeIf { it.isNotBlank() }, uploadField)
          onDismiss()
        },
        colors = ButtonDefaults.buttonColors(containerColor = MedRed, contentColor = MedSurface),
        modifier = Modifier.testTag("image_config_save_button"),
      ) {
        Text("加密保存")
      }
    },
    dismissButton = { TextButton(onClick = onDismiss) { Text("取消", color = MedTextSecondary) } },
  )
}

@Composable
fun WebAiTargetPickerDialog(
  current: WebAiTarget,
  currentCustomUrl: String,
  onDismiss: () -> Unit,
  onSelect: (WebAiTarget, String?) -> Unit,
) {
  var pickedTarget by remember(current) { mutableStateOf(current) }
  var customUrl by remember(currentCustomUrl) { mutableStateOf(currentCustomUrl) }

  AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = MedSurface,
    shape = RoundedCornerShape(24.dp),
    title = { Text("选择网页 AI 默认目标", style = MaterialTheme.typography.titleMedium) },
    text = {
      Column(
        modifier = Modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        WebAiTarget.entries.forEach { target ->
          Row(
            modifier =
              Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .clickable { pickedTarget = target }
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            RadioButton(
              selected = target == pickedTarget,
              onClick = { pickedTarget = target },
              colors = RadioButtonDefaults.colors(selectedColor = MedRed),
            )
            Column {
              Text(target.label, style = MaterialTheme.typography.bodyLarge, color = MedTextPrimary)
              Text(
                if (target == WebAiTarget.CUSTOM) currentCustomUrl.ifBlank { "手动填写任意网页 AI 网址" } else target.url,
                style = MaterialTheme.typography.bodySmall,
                color = MedTextSecondary,
              )
            }
          }
        }
        if (pickedTarget == WebAiTarget.CUSTOM) {
          OutlinedTextField(
            value = customUrl,
            onValueChange = { customUrl = it },
            label = { Text("自定义网页 AI 地址") },
            placeholder = { Text("https://...") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(top = 6.dp).testTag("web_ai_custom_url_input"),
          )
        }
      }
    },
    confirmButton = {
      Button(
        onClick = {
          onSelect(pickedTarget, if (pickedTarget == WebAiTarget.CUSTOM) customUrl else null)
          onDismiss()
        },
        colors = ButtonDefaults.buttonColors(containerColor = MedRed),
      ) {
        Text("保存")
      }
    },
    dismissButton = { TextButton(onClick = onDismiss) { Text("取消", color = MedTextSecondary) } },
  )
}

@Composable
fun GoogleConfigDialog(
  config: AppConfig,
  onDismiss: () -> Unit,
  onSave: (webClientId: String, authExchangeUrl: String) -> Unit,
) {
  var clientId by remember(config.googleWebClientId) { mutableStateOf(config.googleWebClientId) }
  var exchangeUrl by remember(config.authExchangeUrl) { mutableStateOf(config.authExchangeUrl) }

  AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = MedSurface,
    shape = RoundedCornerShape(24.dp),
    title = { Text("Google 登录配置", style = MaterialTheme.typography.titleMedium) },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
          "请填入 Google Cloud OAuth 2.0 Web Client ID，客户端将通过 Android Credential Manager 发起真实登录。",
          style = MaterialTheme.typography.bodySmall,
          color = MedTextSecondary,
        )
        OutlinedTextField(
          value = clientId,
          onValueChange = { clientId = it },
          label = { Text("Web Client ID") },
          placeholder = { Text("xxxx.apps.googleusercontent.com") },
          modifier = Modifier.fillMaxWidth().testTag("google_client_id_input"),
        )
        OutlinedTextField(
          value = exchangeUrl,
          onValueChange = { exchangeUrl = it },
          label = { Text("后端 Token 交换接口（预留可选）") },
          placeholder = { Text("https://api.example.com/auth/google") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
      }
    },
    confirmButton = {
      Button(
        onClick = {
          onSave(clientId, exchangeUrl)
          onDismiss()
        },
        colors = ButtonDefaults.buttonColors(containerColor = MedRed, contentColor = MedSurface),
        modifier = Modifier.testTag("google_config_save_button"),
      ) {
        Text("保存")
      }
    },
    dismissButton = { TextButton(onClick = onDismiss) { Text("取消", color = MedTextSecondary) } },
  )
}

@Composable
fun GithubRepoDialog(
  currentRepo: String,
  onDismiss: () -> Unit,
  onSave: (String) -> Unit,
) {
  var repo by remember(currentRepo) { mutableStateOf(currentRepo) }
  AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = MedSurface,
    shape = RoundedCornerShape(24.dp),
    title = { Text("编辑 GitHub 更新仓库", style = MaterialTheme.typography.titleMedium) },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("填写 owner/repo 格式，将自动检测该仓库最新正式 Release 中的 APK 安装包。", style = MaterialTheme.typography.bodySmall, color = MedTextSecondary)
        OutlinedTextField(
          value = repo,
          onValueChange = { repo = it },
          label = { Text("GitHub 仓库") },
          placeholder = { Text("97SmallSKY/medtrace") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth().testTag("github_repo_input"),
        )
      }
    },
    confirmButton = {
      Button(
        onClick = {
          onSave(repo)
          onDismiss()
        },
        colors = ButtonDefaults.buttonColors(containerColor = MedRed, contentColor = MedSurface),
      ) {
        Text("保存")
      }
    },
    dismissButton = { TextButton(onClick = onDismiss) { Text("取消", color = MedTextSecondary) } },
  )
}

@Composable
fun ReleaseUpdateDialog(
  updateState: UpdateUiState,
  canInstallPackages: Boolean,
  onDownloadAndInstall: (UpdateUiState.Available) -> Unit,
  onInstallReady: (UpdateUiState.ReadyToInstall) -> Unit,
  onOpenReleasePage: (String) -> Unit,
  onOpenUnknownSources: () -> Unit,
  onDismiss: () -> Unit,
) {
  AlertDialog(
    onDismissRequest = { if (updateState !is UpdateUiState.Downloading) onDismiss() },
    containerColor = MedSurface,
    shape = RoundedCornerShape(24.dp),
    title = {
      Text(
        when (updateState) {
          is UpdateUiState.Available -> "发现新版本 ${updateState.versionTag}"
          is UpdateUiState.Downloading -> "正在下载 ${updateState.versionTag}"
          is UpdateUiState.ReadyToInstall -> "下载完成，准备安装"
          else -> "应用更新"
        },
        style = MaterialTheme.typography.titleMedium,
      )
    },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        when (updateState) {
          is UpdateUiState.Available -> {
            if (updateState.apkSizeBytes > 0L) {
              Text(
                "安装包大小：${GitHubUpdater.formatBytes(updateState.apkSizeBytes)}",
                style = MaterialTheme.typography.labelMedium,
                color = MedTextSecondary,
              )
            }
            Surface(
              color = MedSurfaceMuted,
              shape = RoundedCornerShape(12.dp),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Text(
                text = updateState.notes.ifBlank { "包含体验优化与问题修复。" },
                style = MaterialTheme.typography.bodySmall,
                color = MedTextPrimary,
                modifier = Modifier.padding(12.dp),
              )
            }
            if (!canInstallPackages) {
              Text(
                "提示：首次应用内安装需开启“允许安装未知应用”权限。",
                style = MaterialTheme.typography.bodySmall,
                color = MedRed,
              )
            }
          }
          is UpdateUiState.Downloading -> {
            val pct = (updateState.progress * 100).toInt().coerceIn(0, 100)
            LinearProgressIndicator(
              progress = { updateState.progress },
              color = MedRed,
              trackColor = MedRedSoft,
              modifier = Modifier.fillMaxWidth().height(8.dp).clip(CircleShape),
            )
            Text("已下载 $pct% …", style = MaterialTheme.typography.bodySmall, color = MedTextSecondary)
          }
          is UpdateUiState.ReadyToInstall -> {
            Text(
              "安装包已缓存至应用临时目录：${updateState.apkFile.name}",
              style = MaterialTheme.typography.bodySmall,
              color = MedTextSecondary,
            )
          }
          else -> Unit
        }
      }
    },
    confirmButton = {
      when (updateState) {
        is UpdateUiState.Available -> {
          if (updateState.apkUrl.isNotBlank()) {
            Button(
              onClick = { onDownloadAndInstall(updateState) },
              colors = ButtonDefaults.buttonColors(containerColor = MedRed, contentColor = MedSurface),
            ) {
              Text("下载并安装")
            }
          } else {
            Button(
              onClick = {
                onOpenReleasePage(updateState.htmlUrl)
                onDismiss()
              },
              colors = ButtonDefaults.buttonColors(containerColor = MedRed, contentColor = MedSurface),
            ) {
              Text("前往 Release 页面")
            }
          }
        }
        is UpdateUiState.ReadyToInstall -> {
          Button(
            onClick = {
              if (canInstallPackages) onInstallReady(updateState) else onOpenUnknownSources()
            },
            colors = ButtonDefaults.buttonColors(containerColor = MedRed, contentColor = MedSurface),
          ) {
            Text(if (canInstallPackages) "立即安装" else "前往授权安装")
          }
        }
        else -> Unit
      }
    },
    dismissButton = {
      if (updateState !is UpdateUiState.Downloading) {
        TextButton(onClick = onDismiss) { Text("稍后", color = MedTextSecondary) }
      }
    },
  )
}

@Composable
private fun TestStatusBanner(state: TestBadgeState) {
  when (state) {
    TestBadgeState.Idle -> Unit
    TestBadgeState.Testing -> {
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = MedBlue)
        Text("正在验证连接...", style = MaterialTheme.typography.bodySmall, color = MedBlue)
      }
    }
    is TestBadgeState.Success -> {
      Surface(color = MedGreenSoft, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
        Row(
          modifier = Modifier.padding(10.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = MedGreenDark, modifier = Modifier.size(18.dp))
          Text(state.message, style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium), color = MedGreenDark)
        }
      }
    }
    is TestBadgeState.Error -> {
      Surface(color = MedRedSoft, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
        Row(
          modifier = Modifier.padding(10.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = MedRed, modifier = Modifier.size(18.dp))
          Text(state.message, style = MaterialTheme.typography.bodySmall, color = MedRed)
        }
      }
    }
  }
}
