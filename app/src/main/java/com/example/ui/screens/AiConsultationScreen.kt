package com.example.ui.screens

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AddComment
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.config.AppConfig
import com.example.data.config.QuestionTemplate
import com.example.data.config.UrlValidator
import com.example.data.local.AiConsultationEntity
import com.example.data.local.AiMessageEntity
import com.example.data.local.DateUtils
import com.example.data.remote.ChatMediaAttachment
import com.example.data.remote.ChatMediaType
import com.example.data.remote.MEDIA_CAPABILITY_HINT
import com.example.data.remote.MedicalImageProcessor
import com.example.ui.AdherenceSummary
import com.example.ui.AiConsultMode
import com.example.ui.AiConsultationViewModel
import com.example.ui.TodayUiState
import com.example.ui.components.MarkdownText
import com.example.ui.theme.MedAmber
import com.example.ui.theme.MedAmberSoft
import com.example.ui.theme.MedBg
import com.example.ui.theme.MedBlue
import com.example.ui.theme.MedBlueBg
import com.example.ui.theme.MedBlueSoft
import com.example.ui.theme.MedDivider
import com.example.ui.theme.MedGreenDark
import com.example.ui.theme.MedGreenSoft
import com.example.ui.theme.MedPurple
import com.example.ui.theme.MedPurpleSoft
import com.example.ui.theme.MedRed
import com.example.ui.theme.MedRedSoft
import com.example.ui.theme.MedSurface
import com.example.ui.theme.MedSurfaceMuted
import com.example.ui.theme.MedTextPrimary
import com.example.ui.theme.MedTextSecondary
import com.example.util.AssembledContext
import com.example.util.AudioNoteRecorder
import com.example.util.ContextCategory
import com.example.util.TimelineContextBuilder
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun AiConsultationScreen(
  uiState: TodayUiState,
  config: AppConfig,
  aiViewModel: AiConsultationViewModel,
  contextDaysLimit: Int?,
  contextRangeLabel: String,
  reportSummary: AdherenceSummary?,
  onChangeContextRange: (daysLimit: Int?, rangeLabel: String) -> Unit,
  onClearReportSummary: () -> Unit,
  onSavePromptTemplate: (String) -> Unit,
  onResetPromptTemplate: () -> Unit,
  onSaveAiAdvice: (questionSummary: String, adviceBody: String, sourceLabel: String) -> Unit,
  onOpenSettings: () -> Unit,
  onShowMessage: (String) -> Unit,
  modifier: Modifier = Modifier,
  onSaveCustomQuestionTemplate: (String, String) -> Unit = { _, _ -> },
  onDeleteCustomQuestionTemplate: (String) -> Unit = {},
) {
  val context = LocalContext.current
  val mode by aiViewModel.mode.collectAsStateWithLifecycle()
  val sessions by aiViewModel.sessions.collectAsStateWithLifecycle()
  val selectedSessionId by aiViewModel.selectedSessionId.collectAsStateWithLifecycle()
  val messages by aiViewModel.messages.collectAsStateWithLifecycle()
  val isSending by aiViewModel.isSending.collectAsStateWithLifecycle()
  val suggestedQuestions by aiViewModel.suggestedQuestions.collectAsStateWithLifecycle()
  val isLoadingSuggestions by aiViewModel.isLoadingSuggestions.collectAsStateWithLifecycle()
  val suggestionsError by aiViewModel.suggestionsError.collectAsStateWithLifecycle()
  val errorMessage by aiViewModel.errorMessage.collectAsStateWithLifecycle()
  val showUnconfigured by aiViewModel.showUnconfiguredDialog.collectAsStateWithLifecycle()

  var inputText by aiViewModel::draftQuestion
  var webQuestion by remember { mutableStateOf("") }
  var includedCategories by remember { mutableStateOf(ContextCategory.entries.toSet()) }
  var showArchiveDetailDialog by remember { mutableStateOf(false) }
  var templateExpanded by remember(mode) { mutableStateOf(false) }
  var showTemplates by remember { mutableStateOf(false) }
  var preview by remember { mutableStateOf<String?>(null) }
  var showHistoryDialog by remember { mutableStateOf(false) }
  var templateField by remember(config.aiPromptTemplate) {
    mutableStateOf(TextFieldValue(config.aiPromptTemplate))
  }
  val listState = rememberLazyListState()

  val assembledContext =
    remember(uiState, contextDaysLimit, contextRangeLabel, reportSummary, includedCategories) {
      TimelineContextBuilder.buildForRange(
        uiState = uiState,
        daysLimit = contextDaysLimit,
        rangeLabel = contextRangeLabel,
        reportSummary = reportSummary,
        includedCategories = includedCategories,
      )
    }

  LaunchedEffect(mode, messages.size) {
    if (mode == AiConsultMode.SERVER_AI && messages.isNotEmpty()) {
      listState.animateScrollToItem(messages.lastIndex)
    }
  }

  val copyText: (String, String) -> Unit = { text, hint ->
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText("MedTrace AI", text))
    onShowMessage(hint)
  }

  val insertPlaceholderAtCursor: () -> Unit = {
    val placeholder = AppConfig.HEALTH_ARCHIVE_PLACEHOLDER
    val text = templateField.text
    val start = templateField.selection.min.coerceIn(0, text.length)
    val end = templateField.selection.max.coerceIn(start, text.length)
    val updated = text.substring(0, start) + placeholder + text.substring(end)
    val nextCursor = start + placeholder.length
    templateField = TextFieldValue(text = updated, selection = TextRange(nextCursor))
  }

  val renderWebPrompt = { TimelineContextBuilder.renderPrompt(templateField.text, assembledContext, webQuestion) }
  val insertQuestion: (String) -> Unit = { body ->
    val draft = if (mode == AiConsultMode.WEB_AI) webQuestion else inputText
    val updated = if (draft.isBlank()) body else "$draft\n$body"
    if (mode == AiConsultMode.WEB_AI) webQuestion = updated else inputText = updated
    showTemplates = false
  }
  val quickTemplates: @Composable () -> Unit = {
    LazyRow(
      modifier = Modifier.fillMaxWidth().testTag("ai_quick_template_bar"),
      horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      items(builtInQuestions + config.customQuestionTemplates) { template ->
        Surface(onClick = { insertQuestion(template.body) }, shape = CircleShape, color = MedBlueSoft) {
          Text(template.title, Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            style = MaterialTheme.typography.labelMedium, color = MedBlue)
        }
      }
      item {
        TextButton(onClick = { showTemplates = true }, modifier = Modifier.testTag("ai_question_templates_button")) {
          Text("+ 管理", color = MedBlue)
        }
      }
    }
  }
  val reportChip: @Composable () -> Unit = {
    if (reportSummary != null) {
      Surface(
        onClick = onClearReportSummary,
        shape = RoundedCornerShape(10.dp),
        color = MedBlueSoft,
      ) {
        Text(
          "已附加依从性报告 ${reportSummary.formattedRate} · 点击移除 ×",
          style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
          color = MedBlue,
          modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
        )
      }
    }
  }
  val promptEditor: @Composable () -> Unit = {
    PromptTemplateEditorBody(
      templateField = templateField,
      eventCount = assembledContext.eventCount,
      onTemplateChange = { templateField = it },
      onInsertPlaceholder = insertPlaceholderAtCursor,
      onSaveDefault = { onSavePromptTemplate(templateField.text) },
      onResetDefault = {
        onResetPromptTemplate()
        templateField = TextFieldValue(AppConfig.DEFAULT_AI_PROMPT_TEMPLATE)
      },
    )
  }
  val archiveCard: @Composable () -> Unit = {
    Surface(
      onClick = { showArchiveDetailDialog = true },
      shape = RoundedCornerShape(18.dp),
      color = MedSurface,
      shadowElevation = 1.dp,
      modifier = Modifier.fillMaxWidth().testTag("ai_view_archive_detail_card"),
    ) {
      Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.weight(1f),
          ) {
            Box(
              modifier = Modifier.size(32.dp).clip(RoundedCornerShape(10.dp)).background(MedBlueBg),
              contentAlignment = Alignment.Center,
            ) {
              Icon(Icons.Rounded.Description, contentDescription = null, tint = MedBlue, modifier = Modifier.size(18.dp))
            }
            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
              Text(
                text = "本次附带健康档案 · ${assembledContext.eventCount} 条事件",
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                color = MedTextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
              Text(
                text = "${assembledContext.rangeLabel} · 点击调整范围和类别",
                style = MaterialTheme.typography.labelSmall,
                color = MedTextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
          }
          Icon(
            imageVector = Icons.Rounded.ChevronRight,
            contentDescription = "打开个人健康档案详情",
            tint = MedTextSecondary,
            modifier = Modifier.size(20.dp),
          )
        }

        TextButton(onClick = { preview = renderWebPrompt() }) {
          Text("预览将复制的全文", color = MedBlue)
        }
        reportChip()
      }
    }
  }
  val promptCard: @Composable () -> Unit = {
    Surface(
      shape = RoundedCornerShape(18.dp),
      color = MedSurface,
      shadowElevation = 1.dp,
      modifier = Modifier.fillMaxWidth(),
    ) {
      Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
        Row(
          modifier =
            Modifier.fillMaxWidth()
              .clip(RoundedCornerShape(10.dp))
              .clickable { templateExpanded = !templateExpanded }
              .padding(vertical = 4.dp)
              .testTag("ai_web_template_toggle"),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(Icons.Rounded.Tune, contentDescription = null, tint = MedPurple, modifier = Modifier.size(16.dp))
            Text(
              text = "高级设置 · 编辑提示词",
              style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
              color = MedTextPrimary,
            )
          }
          Icon(
            imageVector = if (templateExpanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
            contentDescription = if (templateExpanded) "收起提示词模板" else "展开提示词模板",
            tint = MedTextSecondary,
          )
        }
        if (templateExpanded) {
          Spacer(modifier = Modifier.height(8.dp))
          promptEditor()
        }
      }
    }
  }

  Column(modifier = modifier.fillMaxSize().background(MedBg)) {
    // Header
    Row(
      modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 6.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("AI 助手", style = MaterialTheme.typography.headlineLarge, color = MedTextPrimary)
        if (config.isAiConfigured) Surface(shape = RoundedCornerShape(8.dp), color = MedPurpleSoft) {
          Text(
            text = config.aiModel,
            style = MaterialTheme.typography.labelSmall,
            color = MedPurple,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
          )
        }
      }
      Row {
        IconButton(onClick = { showHistoryDialog = true }, modifier = Modifier.testTag("ai_history_button")) {
          Icon(Icons.Rounded.History, contentDescription = "历史会话", tint = MedTextPrimary)
        }
        IconButton(onClick = aiViewModel::startNewSession, modifier = Modifier.testTag("ai_new_chat_button")) {
          Icon(Icons.Rounded.AddComment, contentDescription = "新建对话", tint = MedTextPrimary)
        }
      }
    }

    // Dual-mode segmented toggle
    Surface(
      shape = RoundedCornerShape(16.dp),
      color = MedSurface,
      modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
      shadowElevation = 1.dp,
    ) {
      Row(modifier = Modifier.padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        AiConsultMode.entries.forEach { tabMode ->
          val active = tabMode == mode
          Surface(
            onClick = { aiViewModel.setMode(tabMode) },
            shape = RoundedCornerShape(12.dp),
            color = if (active) MedBlue else Color.Transparent,
            modifier = Modifier.weight(1f).testTag("ai_mode_${tabMode.name.lowercase()}"),
          ) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 10.dp)) {
              Text(
                tabMode.label,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = if (active) FontWeight.Bold else FontWeight.Medium),
                color = if (active) Color.White else MedTextSecondary,
              )
            }
          }
        }
      }
    }

    Spacer(modifier = Modifier.height(10.dp))

    when (mode) {
      AiConsultMode.SERVER_AI -> {
        Row(
          Modifier.fillMaxWidth().padding(horizontal = 16.dp),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Surface(
            onClick = { showArchiveDetailDialog = true }, shape = CircleShape, color = MedBlueSoft,
            modifier = Modifier.testTag("ai_view_archive_detail_card"),
          ) {
            Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
              Icon(Icons.Rounded.Description, null, Modifier.size(16.dp), tint = MedBlue)
              Spacer(Modifier.width(4.dp))
              Text("附带档案 · ${assembledContext.eventCount} 条", style = MaterialTheme.typography.labelMedium, color = MedBlue)
            }
          }
          Surface(
            onClick = { templateExpanded = true }, shape = CircleShape, color = MedSurface,
            modifier = Modifier.testTag("ai_server_template_toggle"),
          ) {
            Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
              Icon(Icons.Rounded.Tune, null, Modifier.size(16.dp), tint = MedBlue)
              Spacer(Modifier.width(4.dp))
              Text("系统提示词", style = MaterialTheme.typography.labelMedium, color = MedBlue)
            }
          }
        }
        Box(Modifier.padding(horizontal = 16.dp)) { reportChip() }
        if (templateExpanded) {
          AlertDialog(
            onDismissRequest = { templateExpanded = false },
            containerColor = MedSurface,
            properties = DialogProperties(usePlatformDefaultWidth = false),
            modifier = Modifier.padding(horizontal = 24.dp).fillMaxWidth(),
            title = { Text("系统提示词") },
            text = { Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) { promptEditor() } },
            confirmButton = { TextButton(onClick = { templateExpanded = false }) { Text("完成", color = MedBlue) } },
          )
        }
        LazyColumn(
          state = listState,
          modifier = Modifier.weight(1f).fillMaxWidth(),
          contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          if (messages.isEmpty()) {
            item {
              Surface(
                shape = RoundedCornerShape(22.dp),
                color = MedSurface,
                shadowElevation = 1.dp,
                modifier = Modifier.fillMaxWidth(),
              ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                  Text(
                    "结合个人健康档案提问",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = MedTextPrimary,
                  )
                  Text(
                    "可以直接输入问题，也可以点击生成，将选定的档案发给自建 AI。点选建议后可修改，再手动发送。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MedTextSecondary,
                  )
                  if (suggestedQuestions.isNotEmpty()) {
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                      Text("基于当前档案的建议提问", modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                      TextButton(
                        onClick = { aiViewModel.generateSuggestedQuestions(config, assembledContext) },
                        enabled = !isLoadingSuggestions,
                        modifier = Modifier.testTag("ai_refresh_suggestions_button"),
                      ) { Text("换一批", color = MedBlue) }
                    }
                  } else if (!isLoadingSuggestions) {
                    val hasRecords = assembledContext.eventCount > 0
                    OutlinedButton(
                      onClick = { aiViewModel.generateSuggestedQuestions(config, assembledContext) },
                      enabled = hasRecords,
                      modifier = Modifier.fillMaxWidth().testTag("ai_generate_suggestions_button"),
                    ) { Text("根据我的档案生成建议提问") }
                    if (!hasRecords) {
                      Text(
                        "当前时间范围暂无健康记录，添加用药或就诊记录后即可生成针对性提问",
                        style = MaterialTheme.typography.bodySmall,
                        color = MedTextSecondary,
                      )
                    }
                  }
                  if (isLoadingSuggestions) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                      CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = MedPurple)
                      Text("正在读取档案并生成建议提问…", style = MaterialTheme.typography.bodySmall, color = MedTextSecondary)
                    }
                  }
                  suggestionsError?.let { error ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                      Text(error, color = MedRed, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                      TextButton(onClick = aiViewModel::dismissSuggestionsError) { Text("忽略", color = MedRed) }
                    }
                  }
                  suggestedQuestions.forEach { prompt ->
                    Surface(
                      onClick = { inputText = prompt },
                      shape = RoundedCornerShape(12.dp),
                      color = MedSurfaceMuted,
                      border = BorderStroke(1.dp, MedDivider),
                      modifier = Modifier.fillMaxWidth(),
                    ) {
                      Text(
                        prompt,
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                        color = MedTextPrimary,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                      )
                    }
                  }
                }
              }
            }
          } else {
            items(items = messages, key = { it.id }) { msg ->
              val prevUserQuestion =
                if (msg.role == "ASSISTANT") {
                  val idx = messages.indexOf(msg)
                  messages.take(idx).lastOrNull { it.role == "USER" }?.contentMarkdown
                    ?: assembledContext.title
                } else ""
              ChatMessageItem(
                message = msg,
                onCopy = { copyText(msg.contentMarkdown, "已复制回复内容") },
                onSaveAsAdvice = {
                  onSaveAiAdvice(
                    prevUserQuestion.take(36),
                    msg.contentMarkdown,
                    "AI 助手",
                  )
                },
              )
            }
          }

          if (isSending) {
            item {
              Surface(
                shape = RoundedCornerShape(18.dp),
                color = MedSurface,
                modifier = Modifier.padding(end = 48.dp),
              ) {
                Row(
                  modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                  CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = MedBlue)
                  Text("AI 正在结合病历分析中…", style = MaterialTheme.typography.bodySmall, color = MedTextSecondary)
                }
              }
            }
          }

          if (errorMessage != null) {
            item {
              Surface(shape = RoundedCornerShape(14.dp), color = MedRedSoft, modifier = Modifier.fillMaxWidth()) {
                Row(
                  modifier = Modifier.padding(12.dp),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                  Text(
                    errorMessage.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MedRed,
                    modifier = Modifier.weight(1f),
                  )
                  TextButton(onClick = aiViewModel::dismissError) {
                    Text("忽略", color = MedRed)
                  }
                }
              }
            }
          }
        }

        Box(Modifier.padding(horizontal = 12.dp)) { quickTemplates() }
        ServerInputBar(
          config = config,
          question = inputText,
          onQuestionChange = { inputText = it },
          attachments = aiViewModel.draftAttachments,
          isSending = isSending,
          onShowMessage = onShowMessage,
          onSend = {
            aiViewModel.sendMessage(config, assembledContext, templateField.text, contextDaysLimit)
          },
        )
      }
      AiConsultMode.WEB_AI -> {
        Column(
          modifier = Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp).padding(bottom = 24.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Surface(shape = RoundedCornerShape(18.dp), color = MedSurface, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(horizontal = 14.dp).padding(bottom = 14.dp)) {
              Text("这次想了解什么？", Modifier.padding(top = 12.dp), style = MaterialTheme.typography.titleMedium, color = MedTextPrimary)
              quickTemplates()
              OutlinedTextField(
                value = webQuestion,
                onValueChange = { webQuestion = it },
                placeholder = { Text("输入问题，或选择模板后填空") },
                minLines = 2,
                maxLines = 6,
                modifier = Modifier.fillMaxWidth().testTag("web_ai_question_input"),
              )
            }
          }
          archiveCard()
          Button(
            onClick = {
              val url = config.resolvedWebAiUrl
              if (!UrlValidator.isValidHttpUrl(url)) {
                onShowMessage("尚未设置有效的自定义网页 AI 地址，请先去「我的」配置")
              } else {
                copyText(renderWebPrompt(), "已复制完整内容，正在打开 ${config.resolvedWebAiLabel}")
                try {
                  context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                } catch (_: android.content.ActivityNotFoundException) {
                  onShowMessage("无法打开浏览器，请手动粘贴使用")
                }
              }
            },
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(containerColor = MedRed),
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("web_ai_open_button"),
          ) {
            Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("复制并打开 ${config.resolvedWebAiLabel}")
          }
          Text("内容会复制到剪贴板，打开网页后需自行粘贴发送",
            color = MedTextSecondary, style = MaterialTheme.typography.bodySmall)
          OutlinedButton(
            onClick = { copyText(renderWebPrompt(), "已复制完整内容") },
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, MedBlue),
            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("web_ai_copy_button"),
          ) {
            Icon(Icons.Rounded.ContentCopy, contentDescription = null, tint = MedBlue, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("仅复制完整内容", color = MedBlue)
          }
          promptCard()
        }
      }
    }
  }

  preview?.let { text ->
    AlertDialog(
      onDismissRequest = { preview = null },
      title = { Text("将复制的全文") },
      text = { Text(text, modifier = Modifier.verticalScroll(rememberScrollState())) },
      confirmButton = { TextButton(onClick = { preview = null }) { Text("关闭") } },
    )
  }

  if (showTemplates) {
    QuestionTemplatesDialog(
      custom = config.customQuestionTemplates,
      onSave = onSaveCustomQuestionTemplate,
      onDelete = onDeleteCustomQuestionTemplate,
      onSelect = insertQuestion,
      onDismiss = { showTemplates = false },
    )
  }

  if (showArchiveDetailDialog) {
    HealthArchiveDetailDialog(
      assembledContext = assembledContext,
      contextDaysLimit = contextDaysLimit,
      includedCategories = includedCategories,
      onChangeRange = onChangeContextRange,
      onToggleCategory = { cat ->
        includedCategories =
          if (cat in includedCategories) {
            if (includedCategories.size > 1) includedCategories - cat else includedCategories
          } else {
            includedCategories + cat
          }
      },
      onCopyRawArchive = {
        copyText(assembledContext.markdown, "已复制个人健康档案原文（共 ${assembledContext.eventCount} 条）")
      },
      onDismiss = { showArchiveDetailDialog = false },
    )
  }

  if (showUnconfigured) {
    AlertDialog(
      onDismissRequest = aiViewModel::dismissUnconfiguredDialog,
      containerColor = MedSurface,
      shape = RoundedCornerShape(24.dp),
      title = { Text("尚未配置 AI 服务器接口", style = MaterialTheme.typography.titleMedium) },
      text = {
        Text(
          "请先前往「我的 -> 高级 -> AI 接口配置」填写自建或兼容 OpenAI 的接口地址、Token 与模型名称，或直接切换为「网页 AI 快捷复制」模式。",
          style = MaterialTheme.typography.bodySmall,
          color = MedTextSecondary,
        )
      },
      confirmButton = {
        Button(
          onClick = {
            aiViewModel.dismissUnconfiguredDialog()
            onOpenSettings()
          },
          colors = ButtonDefaults.buttonColors(containerColor = MedRed),
        ) {
          Text("去设置")
        }
      },
      dismissButton = {
        TextButton(onClick = {
          aiViewModel.dismissUnconfiguredDialog()
          aiViewModel.setMode(AiConsultMode.WEB_AI)
        }) {
          Text("改用网页 AI", color = MedBlue)
        }
      },
    )
  }

  if (showHistoryDialog) {
    SessionHistoryDialog(
      sessions = sessions,
      selectedSessionId = selectedSessionId,
      onSelect = { id ->
        aiViewModel.selectSession(id)
        showHistoryDialog = false
      },
      onDelete = aiViewModel::deleteSession,
      onNewSession = {
        aiViewModel.startNewSession()
        showHistoryDialog = false
      },
      onDismiss = { showHistoryDialog = false },
    )
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PromptTemplateEditorBody(
  templateField: TextFieldValue,
  eventCount: Int,
  onTemplateChange: (TextFieldValue) -> Unit,
  onInsertPlaceholder: () -> Unit,
  onSaveDefault: () -> Unit,
  onResetDefault: () -> Unit,
) {
  val hasPlaceholder = templateField.text.contains(AppConfig.HEALTH_ARCHIVE_PLACEHOLDER)

  Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    OutlinedTextField(
      value = templateField,
      onValueChange = onTemplateChange,
      label = { Text("提示词模板（自由编辑，支持 ${AppConfig.HEALTH_ARCHIVE_PLACEHOLDER}）") },
      minLines = 5,
      maxLines = 9,
      modifier = Modifier.fillMaxWidth().testTag("ai_prompt_template_input"),
    )

    // Status indicator for placeholder presence
    Surface(
      shape = RoundedCornerShape(10.dp),
      color = if (hasPlaceholder) MedGreenSoft else MedAmberSoft,
      modifier = Modifier.fillMaxWidth(),
    ) {
      Text(
        text =
          if (hasPlaceholder) "已包含 ${AppConfig.HEALTH_ARCHIVE_PLACEHOLDER} · 复制或发送时实时替换为 $eventCount 条正序健康档案"
          else "当前模板未包含 ${AppConfig.HEALTH_ARCHIVE_PLACEHOLDER}，不会自动注入病历；可点击下方按钮在光标处重新插入",
        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
        color = if (hasPlaceholder) MedGreenDark else MedAmber,
        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
      )
    }

    // Action buttons: insert placeholder at cursor / save as default / reset default
    FlowRow(
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Surface(
        onClick = onInsertPlaceholder,
        shape = RoundedCornerShape(12.dp),
        color = MedBlueBg,
        border = BorderStroke(1.dp, MedBlue.copy(alpha = 0.4f)),
        modifier = Modifier.testTag("ai_insert_placeholder_button"),
      ) {
        Row(
          modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          Icon(Icons.Rounded.Add, contentDescription = null, tint = MedBlue, modifier = Modifier.size(15.dp))
          Text(
            "插入 ${AppConfig.HEALTH_ARCHIVE_PLACEHOLDER}",
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
            color = MedBlue,
          )
        }
      }

      Surface(
        onClick = onSaveDefault,
        shape = RoundedCornerShape(12.dp),
        color = MedRedSoft,
        border = BorderStroke(1.dp, MedRed.copy(alpha = 0.4f)),
        modifier = Modifier.testTag("ai_save_default_template_button"),
      ) {
        Row(
          modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          Icon(Icons.Rounded.Save, contentDescription = null, tint = MedRed, modifier = Modifier.size(15.dp))
          Text(
            "保存为默认模板",
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
            color = MedRed,
          )
        }
      }

      Surface(
        onClick = onResetDefault,
        shape = RoundedCornerShape(12.dp),
        color = MedSurfaceMuted,
        border = BorderStroke(1.dp, MedDivider),
        modifier = Modifier.testTag("ai_reset_default_template_button"),
      ) {
        Row(
          modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          Icon(Icons.Rounded.RestartAlt, contentDescription = null, tint = MedTextSecondary, modifier = Modifier.size(15.dp))
          Text(
            "恢复默认",
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
            color = MedTextSecondary,
          )
        }
      }
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HealthArchiveDetailDialog(
  assembledContext: AssembledContext,
  contextDaysLimit: Int?,
  includedCategories: Set<ContextCategory>,
  onChangeRange: (daysLimit: Int?, rangeLabel: String) -> Unit,
  onToggleCategory: (ContextCategory) -> Unit,
  onCopyRawArchive: () -> Unit,
  onDismiss: () -> Unit,
) {
  AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = MedSurface,
    shape = RoundedCornerShape(24.dp),
    title = {
      Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text("个人健康档案详情", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
        Text(
          "${assembledContext.rangeLabel} · 共 ${assembledContext.eventCount} 条（按时间从早到晚正序）",
          style = MaterialTheme.typography.labelSmall,
          color = MedTextSecondary,
        )
      }
    },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("时间范围", style = MaterialTheme.typography.labelSmall, color = MedTextSecondary)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          val ranges = listOf(7 to "近 7 天", 30 to "近 30 天", 90 to "近 90 天", null to "全部")
          items(ranges) { (days, label) ->
            val sel = contextDaysLimit == days
            Surface(
              onClick = { onChangeRange(days, label) },
              shape = RoundedCornerShape(10.dp),
              color = if (sel) MedBlueSoft else MedSurfaceMuted,
              border = BorderStroke(1.dp, if (sel) MedBlue else MedDivider),
            ) {
              Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium),
                color = if (sel) MedBlue else MedTextPrimary,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
              )
            }
          }
        }

        Text("包含的数据类别（至少保留 1 项）", style = MaterialTheme.typography.labelSmall, color = MedTextSecondary)
        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(6.dp),
          verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          ContextCategory.entries.forEach { cat ->
            val sel = cat in includedCategories
            Surface(
              onClick = { onToggleCategory(cat) },
              shape = RoundedCornerShape(10.dp),
              color = if (sel) MedBlueSoft else MedSurfaceMuted,
              border = BorderStroke(1.dp, if (sel) MedBlue else MedDivider),
            ) {
              Text(
                text = if (sel) "✓ ${cat.label}" else cat.label,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium),
                color = if (sel) MedBlue else MedTextSecondary,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
              )
            }
          }
        }

        Surface(
          color = MedSurfaceMuted,
          shape = RoundedCornerShape(14.dp),
          border = BorderStroke(1.dp, MedDivider),
          modifier = Modifier.fillMaxWidth().heightIn(min = 160.dp, max = 320.dp),
        ) {
          Text(
            text = assembledContext.markdown,
            style = MaterialTheme.typography.bodySmall,
            color = MedTextPrimary,
            modifier = Modifier.verticalScroll(rememberScrollState()).padding(12.dp),
          )
        }
      }
    },
    dismissButton = {
      TextButton(onClick = onCopyRawArchive) {
        Text("仅复制档案原文", color = MedBlue)
      }
    },
    confirmButton = {
      Button(
        onClick = onDismiss,
        colors = ButtonDefaults.buttonColors(containerColor = MedRed),
      ) {
        Text("完成")
      }
    },
  )
}

@Composable
private fun ChatMessageItem(
  message: AiMessageEntity,
  onCopy: () -> Unit,
  onSaveAsAdvice: () -> Unit,
) {
  val isUser = message.role == "USER"
  Column(
    modifier = Modifier.fillMaxWidth(),
    horizontalAlignment = if (isUser) Alignment.End else Alignment.Start,
  ) {
    Surface(
      shape =
        if (isUser) RoundedCornerShape(topStart = 20.dp, topEnd = 6.dp, bottomStart = 20.dp, bottomEnd = 20.dp)
        else RoundedCornerShape(topStart = 6.dp, topEnd = 20.dp, bottomStart = 20.dp, bottomEnd = 20.dp),
      color = if (isUser) MedBlue else MedSurface,
      shadowElevation = if (isUser) 0.dp else 1.dp,
      modifier = Modifier.padding(start = if (isUser) 48.dp else 0.dp, end = if (isUser) 0.dp else 20.dp),
    ) {
      Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (isUser) {
          Text(message.contentMarkdown, style = MaterialTheme.typography.bodyMedium, color = Color.White)
        } else {
          MarkdownText(message.contentMarkdown)
        }
        if (!isUser) {
          HorizontalDivider(color = MedDivider.copy(alpha = 0.6f))
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Surface(
              onClick = onCopy,
              shape = RoundedCornerShape(10.dp),
              color = MedSurfaceMuted,
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Icon(Icons.Rounded.ContentCopy, contentDescription = null, tint = MedTextSecondary, modifier = Modifier.size(14.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("复制", style = MaterialTheme.typography.labelSmall, color = MedTextSecondary)
              }
            }
            Surface(
              onClick = onSaveAsAdvice,
              shape = RoundedCornerShape(10.dp),
              color = MedPurpleSoft,
              modifier = Modifier.testTag("ai_save_advice_button_${message.id}"),
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Icon(Icons.Rounded.BookmarkAdd, contentDescription = null, tint = MedPurple, modifier = Modifier.size(14.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("保存为时间线 AI 建议", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold), color = MedPurple)
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun SessionHistoryDialog(
  sessions: List<AiConsultationEntity>,
  selectedSessionId: Long?,
  onSelect: (Long) -> Unit,
  onDelete: (Long) -> Unit,
  onNewSession: () -> Unit,
  onDismiss: () -> Unit,
) {
  AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = MedSurface,
    shape = RoundedCornerShape(24.dp),
    title = { Text("历史对话", style = MaterialTheme.typography.titleMedium) },
    text = {
      if (sessions.isEmpty()) {
        Text("暂无历史对话", style = MaterialTheme.typography.bodySmall, color = MedTextSecondary)
      } else {
        Column(
          modifier = Modifier.fillMaxWidth().heightIn(max = 300.dp).verticalScroll(rememberScrollState()),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          sessions.forEach { s ->
            val selected = s.sessionId == selectedSessionId
            Surface(
              onClick = { onSelect(s.sessionId) },
              shape = RoundedCornerShape(14.dp),
              color = if (selected) MedBlueSoft else MedSurfaceMuted,
              modifier = Modifier.fillMaxWidth(),
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                  Text(
                    s.title,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MedTextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                  Text(
                    "${DateUtils.formatFullDateTime(s.updatedAt)} · ${s.selectedEventCount} 条病历",
                    style = MaterialTheme.typography.labelSmall,
                    color = MedTextSecondary,
                  )
                }
                IconButton(onClick = { onDelete(s.sessionId) }) {
                  Icon(Icons.Rounded.DeleteOutline, contentDescription = "删除会话", tint = MedRed, modifier = Modifier.size(18.dp))
                }
              }
            }
          }
        }
      }
    },
    confirmButton = {
      Button(onClick = onNewSession, colors = ButtonDefaults.buttonColors(containerColor = MedRed)) {
        Text("新建对话")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("关闭", color = MedTextSecondary) }
    },
  )
}

private val builtInQuestions = listOf(
  QuestionTemplate("follow-up", "复诊前准备",
    "我即将去【科室】复诊，结合我近期的用药和就诊记录，请帮我整理 3～5 个最应该向医生确认的问题，并指出我需要重点向医生反馈的变化：【近期症状或指标变化】"),
  QuestionTemplate("report", "解读化验单 / 病历",
    "请用通俗语言帮我解读这份【检查项目/病历】，重点说明异常指标可能的原因、是否需要尽快复查，以及结合我目前在服药品有哪些注意事项。"),
  QuestionTemplate("reaction", "用药反应咨询",
    "我最近服用【药品名称】后出现【不适表现/持续时间】，结合我的健康档案，请分析可能原因，说明什么情况需要立即停药或就医。"),
  QuestionTemplate("symptoms", "整理症状给医生看",
    "请帮我把下面情况整理成给医生看的简明病史摘要：主要不舒服是【症状】，持续了【多久】，诱因或规律是【补充说明】。"),
)

@Composable
private fun QuestionTemplatesDialog(
  custom: List<QuestionTemplate>,
  onSave: (String, String) -> Unit,
  onDelete: (String) -> Unit,
  onSelect: (String) -> Unit,
  onDismiss: () -> Unit,
) {
  var creating by remember { mutableStateOf(false) }
  var title by remember { mutableStateOf("") }
  var body by remember { mutableStateOf("") }
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(if (creating) "新建模板" else "提问模板") },
    text = {
      Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (creating) {
          OutlinedTextField(title, { title = it }, label = { Text("模板标题") }, singleLine = true)
          OutlinedTextField(body, { body = it }, label = { Text("提问内容") }, minLines = 3)
        } else {
          Text("选中后插入输入框，可以继续修改。", color = MedTextSecondary)
          for (template in builtInQuestions + custom) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
              Surface(
                onClick = { onSelect(template.body) },
                color = MedSurfaceMuted,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1f),
              ) {
                Text(template.title, Modifier.padding(14.dp), color = MedTextPrimary)
              }
              if (template !in builtInQuestions) {
                IconButton(onClick = { onDelete(template.id) }) {
                  Icon(Icons.Rounded.DeleteOutline, contentDescription = "删除模板${template.title}", tint = MedTextSecondary)
                }
              }
            }
          }
        }
      }
    },
    confirmButton = {
      if (creating) {
        Button(
          enabled = title.isNotBlank() && body.isNotBlank(),
          onClick = {
            onSave(title, body)
            title = ""
            body = ""
            creating = false
          },
        ) { Text("保存模板") }
      } else {
        TextButton(onClick = { creating = true }) { Text("+ 新建模板", color = MedBlue) }
      }
    },
    dismissButton = {
      TextButton(onClick = { if (creating) creating = false else onDismiss() }) { Text("取消", color = MedTextSecondary) }
    },
  )
}

@Composable
private fun ServerInputBar(
  config: AppConfig,
  question: String,
  onQuestionChange: (String) -> Unit,
  attachments: MutableList<ChatMediaAttachment>,
  isSending: Boolean,
  onShowMessage: (String) -> Unit,
  onSend: () -> Unit,
) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  var preparing by remember { mutableStateOf(false) }
  val recorder = remember { AudioNoteRecorder(context) }
  var recording by remember { mutableStateOf(false) }

  var menuOpen by remember { mutableStateOf(false) }
  var cameraFile by rememberSaveable { mutableStateOf<File?>(null) }
  fun addImage(uri: Uri, photo: File? = null) {
    scope.launch {
      preparing = true
      MedicalImageProcessor.compressAndSave(context, uri)
        .onSuccess { attachments.add(ChatMediaAttachment(ChatMediaType.IMAGE, it.localPath, "图片", "jpeg")) }
        .onFailure { onShowMessage("图片处理失败，请重新选择") }
      photo?.delete()
      preparing = false
    }
  }
  val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
    if (uri != null) addImage(uri)
  }
  val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { success ->
    val photo = cameraFile ?: return@rememberLauncherForActivityResult
    cameraFile = null
    if (success) addImage(Uri.fromFile(photo), photo) else photo.delete()
  }
  val cameraPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
    if (granted) {
      val directory = File(context.cacheDir, "camera_tmp").apply { mkdirs() }
      val photo = File(directory, "chat_${System.nanoTime()}.jpg")
      cameraFile = photo
      camera.launch(FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", photo))
    } else {
      onShowMessage("未授予相机权限，可从相册选择图片")
    }
  }
  val videoPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
    if (uri != null) scope.launch {
      preparing = true
      val resolver = context.contentResolver
      val file = File(context.cacheDir, "chat_${System.nanoTime()}.video")
      try {
        val format = withContext(Dispatchers.IO) {
          val input = resolver.openInputStream(uri) ?: throw IOException("无法读取视频")
          input.use { source -> file.outputStream().use { source.copyTo(it) } }
          resolver.getType(uri)?.substringAfter('/') ?: "mp4"
        }
        attachments.add(ChatMediaAttachment(ChatMediaType.VIDEO, file.path, "视频", format))
      } catch (_: IOException) {
        onShowMessage("视频读取失败，请检查可用空间或重新选择")
      } finally {
        if (attachments.none { it.localPath == file.path }) file.delete()
        preparing = false
      }
    }
  }
  val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
    if (granted) {
      recorder.startRecording()
        .onSuccess { recording = true }
        .onFailure { onShowMessage("无法开始录音，请检查麦克风") }
    } else {
      onShowMessage("请允许麦克风权限后再录音")
    }
  }
  val stopRecording = {
    val seconds = recorder.stopRecordingAndGetDurationSec()
    val file = File(requireNotNull(recorder.currentFilePath))
    recording = false
    if (file.length() > 0) {
      attachments.add(ChatMediaAttachment(ChatMediaType.AUDIO, file.path, "录音 ${seconds} 秒", file.extension))
    } else {
      file.delete()
      onShowMessage("未录到声音，请重新录音")
    }
  }
  val lifecycle = LocalLifecycleOwner.current.lifecycle
  DisposableEffect(lifecycle) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_STOP && recording) stopRecording()
    }
    lifecycle.addObserver(observer)
    onDispose {
      lifecycle.removeObserver(observer)
      if (recording) recorder.cancelAndDelete()
    }
  }

  Surface(
    color = MedSurface,
    shape = RoundedCornerShape(22.dp),
    border = BorderStroke(1.dp, MedDivider),
    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp).padding(bottom = 10.dp),
  ) {
    Column(Modifier.padding(8.dp)) {
      if (recording || preparing) {
        Text(if (recording) "正在录音，点击停止后添加" else "正在处理附件…", color = MedBlue, style = MaterialTheme.typography.bodySmall)
      }
      if (attachments.isNotEmpty()) {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          items(attachments, key = { it.localPath }) { attachment ->
            Surface(
              enabled = !isSending,
              onClick = {
                attachments.remove(attachment)
                File(attachment.localPath).delete()
              },
              color = MedBlueSoft,
              shape = CircleShape,
            ) {
              Text("${attachment.displayName}  ×", Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                color = MedBlue, style = MaterialTheme.typography.labelMedium)
            }
          }
        }
      }
      BasicTextField(
        value = question,
        onValueChange = onQuestionChange,
        maxLines = 4,
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = MedTextPrimary),
        modifier = Modifier.fillMaxWidth().padding(8.dp).testTag("ai_chat_input"),
        decorationBox = { field ->
          Box {
            if (question.isEmpty()) Text("描述症状或提问…", color = MedTextSecondary, style = MaterialTheme.typography.bodyLarge)
            field()
          }
        },
      )
      Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box {
          IconButton(
            onClick = { menuOpen = true },
            enabled = !preparing && !recording,
            modifier = Modifier.testTag("ai_attach_menu_button").background(MedSurfaceMuted, CircleShape),
          ) {
            Icon(Icons.Rounded.Add, contentDescription = "添加附件")
          }
          DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
            for ((tag, label, icon) in listOf(
              Triple("camera", "拍照", Icons.Rounded.CameraAlt),
              Triple("image", "相册图片", Icons.Rounded.Image),
              Triple("video", "选择视频", Icons.Rounded.Videocam),
            )) {
              val supported = if (tag == "video") config.aiSupportsVideo else config.aiSupportsImage
              val tint = if (supported) MedTextPrimary else MedTextSecondary.copy(alpha = 0.4f)
              DropdownMenuItem(
                modifier = Modifier.testTag("ai_attach_$tag"),
                text = { Text(label, color = tint) },
                leadingIcon = { Icon(icon, null, tint = tint) },
                onClick = {
                  menuOpen = false
                  when {
                    !supported -> onShowMessage(MEDIA_CAPABILITY_HINT)
                    tag == "camera" -> cameraPermission.launch(Manifest.permission.CAMERA)
                    tag == "image" -> imagePicker.launch("image/*")
                    else -> videoPicker.launch("video/*")
                  }
                },
              )
            }
          }
        }
        Spacer(Modifier.weight(1f))
        IconButton(
          modifier = Modifier.testTag("ai_attach_audio"),
          enabled = !preparing,
          onClick = {
            when {
              recording -> stopRecording()
              !config.aiSupportsAudio -> onShowMessage(MEDIA_CAPABILITY_HINT)
              else -> permission.launch(Manifest.permission.RECORD_AUDIO)
            }
          },
        ) {
          if (recording) Icon(Icons.Rounded.Stop, "停止录音", tint = MedRed)
          else Icon(Icons.Rounded.Mic, "开始录音", tint = if (config.aiSupportsAudio) MedBlue else MedTextSecondary.copy(alpha = 0.4f))
        }
        val canSend = question.isNotBlank() && !isSending && !recording && !preparing
        Surface(
          enabled = canSend,
          onClick = onSend,
          shape = CircleShape,
          color = if (canSend) MedRed else MedDivider,
          modifier = Modifier.size(48.dp).testTag("ai_send_button"),
        ) {
          Box(contentAlignment = Alignment.Center) {
            Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "发送问题", tint = Color.White, modifier = Modifier.size(20.dp))
          }
        }
      }
    }
  }
}
