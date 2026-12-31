package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.config.AppConfig
import com.example.data.logging.DiagnosticLogEntry
import com.example.data.logging.DiagnosticLogSnapshot
import com.example.data.logging.DiagnosticLogger
import com.example.data.logging.LogLevel
import com.example.data.logging.LogTag
import com.example.ui.TestBadgeState
import com.example.ui.SettingsUiState
import com.example.ui.SettingsViewModel
import com.example.ui.components.CompactDropdownField
import com.example.ui.theme.MedAmberDark
import com.example.ui.theme.MedAmberSoft
import com.example.ui.theme.MedBlue
import com.example.ui.theme.MedBlueSoft
import com.example.ui.theme.MedDivider
import com.example.ui.theme.MedEmptySlot
import com.example.ui.theme.MedGreenDark
import com.example.ui.theme.MedGreenSoft
import com.example.ui.theme.MedRed
import com.example.ui.theme.MedRedSoft
import com.example.ui.theme.MedSurface
import com.example.ui.theme.MedSurfaceMuted
import com.example.ui.theme.MedTextPrimary
import com.example.ui.theme.MedTextSecondary
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.launch

private const val MAX_JSON_IMPORT_BYTES = 512 * 1024

@Composable
fun JsonConfigImportExportDialog(
  onImportJson: (rawJson: String, onSuccess: () -> Unit) -> Unit,
  onExportJson: suspend (includeTokens: Boolean) -> String,
  onShowMessage: (String) -> Unit,
  onDismiss: () -> Unit,
) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()

  var jsonText by remember { mutableStateOf("") }
  var includeTokensOnExport by remember { mutableStateOf(false) }

  val openJsonFileLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
      if (uri == null) return@rememberLauncherForActivityResult
      runCatching {
        context.contentResolver.openInputStream(uri)?.use { stream ->
          val bytes = stream.readBytes()
          if (bytes.size > MAX_JSON_IMPORT_BYTES) {
            throw IllegalArgumentException("所选 JSON 文件超过 512 KB 限制")
          }
          String(bytes, StandardCharsets.UTF_8)
        } ?: throw IllegalStateException("无法读取所选文件")
      }.fold(
        onSuccess = { loaded ->
          jsonText = loaded
          onShowMessage("已加载本地 JSON 文件，点击「增量导入」即可生效")
        },
        onFailure = { err ->
          onShowMessage("读取 JSON 文件失败：${err.localizedMessage ?: "文件不可读"}")
        },
      )
    }

  val saveJsonFileLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
      if (uri == null) return@rememberLauncherForActivityResult
      scope.launch {
        runCatching {
          val exported = onExportJson(includeTokensOnExport)
          context.contentResolver.openOutputStream(uri)?.use { out ->
            out.write(exported.toByteArray(StandardCharsets.UTF_8))
          } ?: throw IllegalStateException("无法写入目标文件")
        }.fold(
          onSuccess = { onShowMessage("已导出 JSON 配置文件") },
          onFailure = { err -> onShowMessage("保存 JSON 文件失败：${err.localizedMessage ?: "写入错误"}") },
        )
      }
    }

  AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = MedSurface,
    shape = RoundedCornerShape(24.dp),
    title = { Text("导入 / 导出配置（JSON）", style = MaterialTheme.typography.titleMedium) },
    text = {
      Column(
        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Text(
          text = "采用增量合并写入：JSON 中缺省或留空的字段将保留现有配置；所有 Token 均经 Keystore 加密存储。",
          style = MaterialTheme.typography.bodySmall,
          color = MedTextSecondary,
        )

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          OutlinedButton(
            onClick = { openJsonFileLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) },
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, MedDivider),
            modifier = Modifier.weight(1f).height(48.dp).testTag("json_pick_file_button"),
          ) {
            Icon(Icons.Rounded.FileOpen, contentDescription = null, tint = MedBlue, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text("选 .json 文件", style = MaterialTheme.typography.labelMedium, color = MedTextPrimary, maxLines = 1)
          }
          OutlinedButton(
            onClick = {
              copyToClipboard(context, "MedTrace 配置模板", AppConfig.STANDARD_JSON_TEMPLATE)
              if (jsonText.isBlank()) {
                jsonText = AppConfig.STANDARD_JSON_TEMPLATE
              }
              onShowMessage("已复制标准 JSON 模板")
            },
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, MedDivider),
            modifier = Modifier.weight(1f).height(48.dp).testTag("json_copy_template_button"),
          ) {
            Icon(Icons.Rounded.ContentCopy, contentDescription = null, tint = MedBlue, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text("复制标准模板", style = MaterialTheme.typography.labelMedium, color = MedTextPrimary, maxLines = 1)
          }
        }

        OutlinedTextField(
          value = jsonText,
          onValueChange = { jsonText = it },
          label = { Text("粘贴或编辑配置 JSON") },
          placeholder = { Text("{\"ai\": {...}, \"imageServer\": {...}, \"syncServer\": {...}, \"logServer\": {...}}") },
          minLines = 5,
          maxLines = 9,
          textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
          modifier = Modifier.fillMaxWidth().testTag("json_config_input"),
        )

        Surface(
          shape = RoundedCornerShape(14.dp),
          color = MedSurfaceMuted,
          border = BorderStroke(1.dp, MedDivider),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = "导出当前配置",
                  style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                  color = MedTextPrimary,
                )
                Text(
                  text = if (includeTokensOnExport) "将包含明文 Token，请妥善保管" else "默认隐藏所有 Token（更安全）",
                  style = MaterialTheme.typography.labelSmall,
                  color = if (includeTokensOnExport) MedRed else MedTextSecondary,
                )
              }
              Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("含 Token", style = MaterialTheme.typography.labelSmall, color = MedTextSecondary)
                Switch(
                  checked = includeTokensOnExport,
                  onCheckedChange = { includeTokensOnExport = it },
                  colors =
                    SwitchDefaults.colors(
                      checkedThumbColor = MedSurface,
                      checkedTrackColor = MedRed,
                      uncheckedThumbColor = MedSurface,
                      uncheckedTrackColor = MedEmptySlot,
                    ),
                  modifier = Modifier.testTag("json_export_include_tokens_switch"),
                )
              }
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              Surface(
                onClick = {
                  scope.launch {
                    val exported = onExportJson(includeTokensOnExport)
                    jsonText = exported
                    copyToClipboard(context, "MedTrace 当前配置", exported)
                    onShowMessage(
                      if (includeTokensOnExport) "已复制当前配置（含 Token）" else "已复制当前配置（不含 Token）"
                    )
                  }
                },
                shape = RoundedCornerShape(10.dp),
                color = MedBlueSoft,
                modifier = Modifier.weight(1f).height(48.dp).testTag("json_export_copy_button"),
              ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                  Icon(Icons.Rounded.ContentCopy, contentDescription = null, tint = MedBlue, modifier = Modifier.size(16.dp))
                  Spacer(Modifier.width(4.dp))
                  Text("复制当前配置", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold), color = MedBlue)
                }
              }
              Surface(
                onClick = { saveJsonFileLauncher.launch("medtrace-config.json") },
                shape = RoundedCornerShape(10.dp),
                color = MedSurface,
                border = BorderStroke(1.dp, MedDivider),
                modifier = Modifier.weight(1f).height(48.dp).testTag("json_export_save_button"),
              ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                  Icon(Icons.Rounded.SaveAlt, contentDescription = null, tint = MedTextPrimary, modifier = Modifier.size(16.dp))
                  Spacer(Modifier.width(4.dp))
                  Text("导出 .json", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold), color = MedTextPrimary)
                }
              }
            }
          }
        }
      }
    },
    confirmButton = {
      Button(
        enabled = jsonText.isNotBlank(),
        onClick = { onImportJson(jsonText) { onDismiss() } },
        colors = ButtonDefaults.buttonColors(containerColor = MedRed, contentColor = MedSurface),
        modifier = Modifier.testTag("json_import_confirm_button"),
      ) {
        Text("增量导入")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("取消", color = MedTextSecondary) }
    },
  )
}

@Composable
internal fun BackupActions(
  state: SettingsUiState,
  viewModel: SettingsViewModel,
  saved: Boolean = true,
) {
  val available = state.backupState !is TestBadgeState.Testing
  val cloud = saved && state.config.isSyncServerConfigured && available
  val backups = state.localBackups
  var selected by remember(backups) { mutableStateOf(0) }
  Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
    if (!saved) Text("请先保存同步地址和密钥，再操作云端备份", style = MaterialTheme.typography.bodySmall)
    Button(onClick = viewModel::pushCloudBackupManual, enabled = cloud, modifier = Modifier.fillMaxWidth()) {
      Text("立即备份到云端")
    }
    OutlinedButton(onClick = viewModel::pullCloudBackupManual, enabled = cloud, modifier = Modifier.fillMaxWidth()) {
      Text("从云端合并恢复")
    }
    if (backups.isNotEmpty()) {
      val labels = backups.map {
        val reason = when {
          it.name.startsWith("pre_sample_reset") -> "清空前"
          it.name.startsWith("pre_cloud_pull") -> "合并前"
          else -> "升级前"
        }
        "$reason · " + SimpleDateFormat("MM-dd HH:mm:ss", Locale.CHINA).format(Date(it.lastModified()))
      }
      CompactDropdownField("本地自动备份", labels[selected], labels, { index, _ -> selected = index })
    }
    OutlinedButton(
      onClick = { viewModel.restoreLatestLocalDbBackup(backups[selected]) },
      enabled = available && backups.isNotEmpty(),
      modifier = Modifier.fillMaxWidth(),
    ) { Text("恢复本地升级备份") }
    if (!available) Text("正在处理档案，请稍候…")
    else TestStatusBanner(state.backupState)
  }
}

@Composable
fun SyncServerConfigDialog(
  state: SettingsUiState,
  viewModel: SettingsViewModel,
  config: AppConfig,
  testState: TestBadgeState,
  onTest: (baseUrl: String, tokenInput: String) -> Unit,
  onDismiss: () -> Unit,
  onSave: (baseUrl: String, tokenInput: String?, enabled: Boolean) -> Unit,
) {
  var baseUrl by remember(config.syncBaseUrl) { mutableStateOf(config.syncBaseUrl) }
  var tokenInput by remember { mutableStateOf("") }
  var showToken by remember { mutableStateOf(false) }
  var enabled by remember(config.syncEnabled) { mutableStateOf(config.syncEnabled) }

  AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = MedSurface,
    shape = RoundedCornerShape(24.dp),
    title = { Text("配置自建数据同步（REST API / PG）", style = MaterialTheme.typography.titleMedium) },
    text = {
      Column(
        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Text(
          text = "自动备份会上传健康记录和 AI 对话到自建服务器。恢复时合并记录，保留本地档案。",
          style = MaterialTheme.typography.bodySmall,
          color = MedTextSecondary,
        )
        OutlinedTextField(
          value = baseUrl,
          onValueChange = { baseUrl = it },
          label = { Text("同步服务 Base URL") },
          placeholder = { Text("https://sync.your-domain.com") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth().testTag("sync_base_url_input"),
        )
        OutlinedTextField(
          value = tokenInput,
          onValueChange = { tokenInput = it },
          label = {
            Text(if (config.syncBearerToken.isNotBlank()) "Bearer Token（留空保持已加密密钥）" else "Bearer Token（可选）")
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
          modifier = Modifier.fillMaxWidth().testTag("sync_token_input"),
        )
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Text("启用自建数据同步", style = MaterialTheme.typography.bodyMedium, color = MedTextPrimary)
          Switch(
            checked = enabled,
            onCheckedChange = { enabled = it },
            colors =
              SwitchDefaults.colors(
                checkedThumbColor = MedSurface,
                checkedTrackColor = MedRed,
                uncheckedThumbColor = MedSurface,
                uncheckedTrackColor = MedEmptySlot,
              ),
          )
        }
        Surface(
          onClick = { onTest(baseUrl, tokenInput) },
          shape = RoundedCornerShape(12.dp),
          color = MedBlueSoft,
          modifier = Modifier.fillMaxWidth().height(48.dp).testTag("sync_dialog_test_button"),
        ) {
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
            Icon(Icons.Rounded.NetworkCheck, contentDescription = null, tint = MedBlue, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("测试连通性（GET /health）", style = MaterialTheme.typography.labelLarge, color = MedBlue)
          }
        }
        TestStatusBanner(testState)
        BackupActions(state, viewModel, baseUrl == config.syncBaseUrl && tokenInput.isBlank())
      }
    },
    confirmButton = {
      Button(
        onClick = {
          onSave(baseUrl, tokenInput.takeIf { it.isNotBlank() }, enabled)
          onDismiss()
        },
        colors = ButtonDefaults.buttonColors(containerColor = MedRed, contentColor = MedSurface),
        modifier = Modifier.testTag("sync_config_save_button"),
      ) {
        Text("加密保存")
      }
    },
    dismissButton = { TextButton(onClick = onDismiss) { Text("取消", color = MedTextSecondary) } },
  )
}

@Composable
fun LogServerConfigDialog(
  config: AppConfig,
  onDismiss: () -> Unit,
  onSave: (uploadUrl: String, tokenInput: String?, autoSyncEnabled: Boolean) -> Unit,
) {
  var uploadUrl by remember(config.logUploadUrl) { mutableStateOf(config.logUploadUrl) }
  var tokenInput by remember { mutableStateOf("") }
  var showToken by remember { mutableStateOf(false) }
  var autoSync by remember(config.logAutoSyncEnabled) { mutableStateOf(config.logAutoSyncEnabled) }

  AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = MedSurface,
    shape = RoundedCornerShape(24.dp),
    title = { Text("配置诊断日志上报接口", style = MaterialTheme.typography.titleMedium) },
    text = {
      Column(
        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Text(
          text = "客户端将按线上 JSON 协议以 POST 方式增量上报诊断与崩溃日志，并携带 Authorization: Bearer Token。",
          style = MaterialTheme.typography.bodySmall,
          color = MedTextSecondary,
        )
        OutlinedTextField(
          value = uploadUrl,
          onValueChange = { uploadUrl = it },
          label = { Text("日志上报地址（uploadUrl）") },
          placeholder = { Text("https://your-server.com/api/logs") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth().testTag("log_upload_url_input"),
        )
        OutlinedTextField(
          value = tokenInput,
          onValueChange = { tokenInput = it },
          label = {
            Text(if (config.logBearerToken.isNotBlank()) "Bearer Token（留空保持已加密密钥）" else "Bearer Token")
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
          modifier = Modifier.fillMaxWidth().testTag("log_token_input"),
        )
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Column(modifier = Modifier.weight(1f)) {
            Text("自动同步日志", style = MaterialTheme.typography.bodyMedium, color = MedTextPrimary)
            Text("启动或进入前台时联网静默增量上报一次", style = MaterialTheme.typography.labelSmall, color = MedTextSecondary)
          }
          Switch(
            checked = autoSync,
            onCheckedChange = { autoSync = it },
            colors =
              SwitchDefaults.colors(
                checkedThumbColor = MedSurface,
                checkedTrackColor = MedRed,
                uncheckedThumbColor = MedSurface,
                uncheckedTrackColor = MedEmptySlot,
              ),
          )
        }
      }
    },
    confirmButton = {
      Button(
        onClick = {
          onSave(uploadUrl, tokenInput.takeIf { it.isNotBlank() }, autoSync)
          onDismiss()
        },
        colors = ButtonDefaults.buttonColors(containerColor = MedRed, contentColor = MedSurface),
        modifier = Modifier.testTag("log_config_save_button"),
      ) {
        Text("加密保存")
      }
    },
    dismissButton = { TextButton(onClick = onDismiss) { Text("取消", color = MedTextSecondary) } },
  )
}

@Composable
fun DiagnosticLogViewerDialog(
  snapshot: DiagnosticLogSnapshot,
  onClearLogs: () -> Unit,
  onShowMessage: (String) -> Unit,
  onDismiss: () -> Unit,
) {
  val context = LocalContext.current
  var selectedLevel by remember { mutableStateOf("ALL") }
  var selectedTag by remember { mutableStateOf("ALL") }
  var confirmClear by remember { mutableStateOf(false) }

  val filteredEntries =
    remember(snapshot.recentEntries, selectedLevel, selectedTag) {
      snapshot.recentEntries.filter { entry ->
        (selectedLevel == "ALL" || entry.level == selectedLevel) &&
          (selectedTag == "ALL" || entry.tag == selectedTag)
      }
    }

  AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = MedSurface,
    shape = RoundedCornerShape(24.dp),
    title = {
      Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text("本地诊断日志（完整模式）", style = MaterialTheme.typography.titleMedium)
        Text(
          text = "设备 ${snapshot.installId} · 本地 ${snapshot.totalCount} 条 · 待传 ${snapshot.pendingCount} 条 · 已传至 #${snapshot.lastUploadedSeq}",
          style = MaterialTheme.typography.labelSmall,
          color = MedTextSecondary,
        )
      }
    },
    text = {
      Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // Level filter row
        Row(
          modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          (listOf("ALL") + LogLevel.ALL).forEach { lvl ->
            val active = selectedLevel == lvl
            Surface(
              onClick = { selectedLevel = lvl },
              shape = CircleShape,
              color = if (active) MedRedSoft else MedSurfaceMuted,
              border = BorderStroke(1.dp, if (active) MedRed else MedDivider),
            ) {
              Text(
                text = if (lvl == "ALL") "全部级别" else lvl,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = if (active) FontWeight.Bold else FontWeight.Medium),
                color = if (active) MedRed else MedTextSecondary,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
              )
            }
          }
        }

        // Tag filter row
        Row(
          modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          (listOf("ALL") + LogTag.ALL).forEach { tag ->
            val active = selectedTag == tag
            Surface(
              onClick = { selectedTag = tag },
              shape = CircleShape,
              color = if (active) MedBlueSoft else MedSurfaceMuted,
              border = BorderStroke(1.dp, if (active) MedBlue else MedDivider),
            ) {
              Text(
                text = if (tag == "ALL") "全部模块" else tag,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = if (active) FontWeight.Bold else FontWeight.Medium),
                color = if (active) MedBlue else MedTextSecondary,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
              )
            }
          }
        }

        if (filteredEntries.isEmpty()) {
          Box(
            modifier = Modifier.fillMaxWidth().height(160.dp).background(MedSurfaceMuted, RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center,
          ) {
            Text("暂无匹配的诊断日志", style = MaterialTheme.typography.bodySmall, color = MedTextSecondary)
          }
        } else {
          LazyColumn(
            modifier = Modifier.fillMaxWidth().heightIn(min = 160.dp, max = 340.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            items(items = filteredEntries, key = { it.seq }) { entry ->
              DiagnosticLogRowItem(entry = entry, isPending = entry.seq > snapshot.lastUploadedSeq)
            }
          }
        }

        HorizontalDivider(color = MedDivider)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          OutlinedButton(
            onClick = {
              val text = DiagnosticLogger.exportAllAsText()
              if (text.isBlank()) {
                onShowMessage("当前无本地日志可复制")
              } else {
                copyToClipboard(context, "MedTrace 诊断日志", text)
                onShowMessage("已复制全部 ${snapshot.totalCount} 条完整日志（JSONL）")
              }
            },
            shape = RoundedCornerShape(10.dp),
            border = BorderStroke(1.dp, MedDivider),
            modifier = Modifier.weight(1f).height(48.dp).testTag("diag_copy_all_logs_button"),
          ) {
            Icon(Icons.Rounded.ContentCopy, contentDescription = null, tint = MedBlue, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text("复制全部", style = MaterialTheme.typography.labelMedium, color = MedTextPrimary)
          }
          OutlinedButton(
            onClick = {
              if (!confirmClear) {
                confirmClear = true
              } else {
                onClearLogs()
                confirmClear = false
              }
            },
            shape = RoundedCornerShape(10.dp),
            border = BorderStroke(1.dp, if (confirmClear) MedRed else MedDivider),
            modifier = Modifier.weight(1f).height(48.dp).testTag("diag_clear_logs_button"),
          ) {
            Icon(Icons.Rounded.DeleteOutline, contentDescription = null, tint = MedRed, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text(
              if (confirmClear) "确认清空？" else "清空日志",
              style = MaterialTheme.typography.labelMedium.copy(fontWeight = if (confirmClear) FontWeight.Bold else FontWeight.Medium),
              color = MedRed,
            )
          }
        }
      }
    },
    confirmButton = {
      TextButton(onClick = onDismiss) { Text("关闭", color = MedRed) }
    },
  )
}

@Composable
private fun DiagnosticLogRowItem(
  entry: DiagnosticLogEntry,
  isPending: Boolean,
) {
  val (badgeBg, badgeFg) =
    when (entry.level) {
      LogLevel.ERROR -> MedRedSoft to MedRed
      LogLevel.WARN -> MedAmberSoft to MedAmberDark
      else -> MedGreenSoft to MedGreenDark
    }
  val timeStr = remember(entry.ts) { formatLogTimestamp(entry.ts) }

  Surface(
    shape = RoundedCornerShape(12.dp),
    color = MedSurfaceMuted,
    border = BorderStroke(1.dp, if (entry.level == LogLevel.ERROR) MedRed.copy(alpha = 0.35f) else MedDivider),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        Surface(shape = RoundedCornerShape(6.dp), color = badgeBg) {
          Text(
            text = entry.level,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, fontSize = 10.sp),
            color = badgeFg,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
          )
        }
        Surface(shape = RoundedCornerShape(6.dp), color = MedBlueSoft) {
          Text(
            text = entry.tag,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold, fontSize = 10.sp),
            color = MedBlue,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
          )
        }
        Text(
          text = "#${entry.seq} · $timeStr",
          style = MaterialTheme.typography.labelSmall,
          color = MedTextSecondary,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.weight(1f),
        )
        if (isPending) {
          Text(
            text = "待传",
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
            color = MedAmberDark,
          )
        }
      }
      Text(
        text = entry.message,
        style = MaterialTheme.typography.bodySmall,
        color = MedTextPrimary,
      )
      if (!entry.error.isNullOrBlank()) {
        Surface(
          shape = RoundedCornerShape(8.dp),
          color = MedSurface,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Text(
            text = entry.error,
            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = 11.sp),
            color = MedRed,
            modifier = Modifier.padding(8.dp),
          )
        }
      }
    }
  }
}

private fun formatLogTimestamp(ts: Long): String {
  if (ts <= 0L) return "--"
  return SimpleDateFormat("MM-dd HH:mm:ss", Locale.getDefault()).format(Date(ts))
}

internal fun formatLastUploadedTime(ts: Long): String {
  if (ts <= 0L) return "尚未上报"
  return SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date(ts))
}

private fun copyToClipboard(context: Context, label: String, text: String) {
  val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
  cm.setPrimaryClip(ClipData.newPlainText(label, text))
}
