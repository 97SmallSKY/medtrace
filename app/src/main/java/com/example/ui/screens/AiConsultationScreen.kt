package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AddComment
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.config.AppConfig
import com.example.data.config.UrlValidator
import com.example.data.local.AiConsultationEntity
import com.example.data.local.AiMessageEntity
import com.example.data.local.DateUtils
import com.example.ui.AdherenceSummary
import com.example.ui.AiConsultMode
import com.example.ui.AiConsultationViewModel
import com.example.ui.TodayUiState
import com.example.ui.theme.MedBg
import com.example.ui.theme.MedBlue
import com.example.ui.theme.MedBlueSoft
import com.example.ui.theme.MedDivider
import com.example.ui.theme.MedPurple
import com.example.ui.theme.MedPurpleSoft
import com.example.ui.theme.MedRed
import com.example.ui.theme.MedRedSoft
import com.example.ui.theme.MedSurface
import com.example.ui.theme.MedSurfaceMuted
import com.example.ui.theme.MedTextPrimary
import com.example.ui.theme.MedTextSecondary
import com.example.util.TimelineContextBuilder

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
  onSaveAiAdvice: (questionSummary: String, adviceBody: String, sourceLabel: String) -> Unit,
  onOpenSettings: () -> Unit,
  onShowMessage: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val mode by aiViewModel.mode.collectAsStateWithLifecycle()
  val sessions by aiViewModel.sessions.collectAsStateWithLifecycle()
  val selectedSessionId by aiViewModel.selectedSessionId.collectAsStateWithLifecycle()
  val messages by aiViewModel.messages.collectAsStateWithLifecycle()
  val isSending by aiViewModel.isSending.collectAsStateWithLifecycle()
  val errorMessage by aiViewModel.errorMessage.collectAsStateWithLifecycle()
  val showUnconfigured by aiViewModel.showUnconfiguredDialog.collectAsStateWithLifecycle()

  var inputText by remember { mutableStateOf("") }
  var webQuestion by remember { mutableStateOf("") }
  var contextExpanded by remember { mutableStateOf(false) }
  var showHistoryDialog by remember { mutableStateOf(false) }
  val listState = rememberLazyListState()

  val assembledContext =
    remember(uiState, contextDaysLimit, contextRangeLabel, reportSummary) {
      TimelineContextBuilder.buildForRange(
        uiState = uiState,
        daysLimit = contextDaysLimit,
        rangeLabel = contextRangeLabel,
        reportSummary = reportSummary,
      )
    }

  val webPrompt =
    remember(assembledContext, webQuestion) {
      TimelineContextBuilder.buildWebAiPrompt(assembledContext, webQuestion)
    }

  LaunchedEffect(messages.size) {
    if (messages.isNotEmpty()) {
      listState.animateScrollToItem(messages.lastIndex)
    }
  }

  val copyText: (String, String) -> Unit = { text, hint ->
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText("MedTrace AI", text))
    onShowMessage(hint)
  }

  val quickPrompts =
    remember {
      listOf(
        "综合分析近期用药依从性与血压/血糖变化",
        "最近有哪些需要重点关注的复查指标？",
        "漏服或推迟服药该如何科学调整？",
        "帮我梳理下次复诊要问医生的 3 个问题",
      )
    }

  Column(modifier = modifier.fillMaxSize().background(MedBg)) {
    // Header
    Row(
      modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 6.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("AI 问诊", style = MaterialTheme.typography.headlineLarge, color = MedTextPrimary)
        Surface(shape = RoundedCornerShape(8.dp), color = MedPurpleSoft) {
          Text(
            text = if (config.isAiConfigured) config.aiModel else "未配置接口",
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
          Icon(Icons.Rounded.AddComment, contentDescription = "新建问诊", tint = MedTextPrimary)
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
            color = if (active) MedRed else Color.Transparent,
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

    // Collapsible chronological context card
    Surface(
      shape = RoundedCornerShape(18.dp),
      color = MedSurface,
      shadowElevation = 1.dp,
      modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
    ) {
      Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
        Row(
          modifier =
            Modifier.fillMaxWidth()
              .clip(RoundedCornerShape(10.dp))
              .clickable { contextExpanded = !contextExpanded }
              .padding(vertical = 2.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.weight(1f),
          ) {
            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = MedBlue, modifier = Modifier.size(16.dp))
            Text(
              "已带入：${assembledContext.rangeLabel} · ${assembledContext.eventCount} 条",
              style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
              color = MedTextPrimary,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
          Icon(
            if (contextExpanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
            contentDescription = if (contextExpanded) "收起上下文" else "展开上下文",
            tint = MedTextSecondary,
          )
        }

        // Quick range chips
        LazyRow(
          horizontalArrangement = Arrangement.spacedBy(6.dp),
          modifier = Modifier.padding(top = 6.dp),
        ) {
          val ranges = listOf(7 to "近 7 天", 30 to "近 30 天", null to "全部")
          items(ranges) { (days, label) ->
            val sel = contextDaysLimit == days
            Surface(
              onClick = { onChangeContextRange(days, label) },
              shape = RoundedCornerShape(12.dp),
              color = if (sel) MedBlueSoft else MedSurfaceMuted,
              border = BorderStroke(1.dp, if (sel) MedBlue else MedDivider),
            ) {
              Text(
                label,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium),
                color = if (sel) MedBlue else MedTextSecondary,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
              )
            }
          }
          if (reportSummary != null) {
            item {
              Surface(
                onClick = onClearReportSummary,
                shape = RoundedCornerShape(12.dp),
                color = MedRedSoft,
              ) {
                Text(
                  "已附报告 ${reportSummary.formattedRate} ×",
                  style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                  color = MedRed,
                  modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                )
              }
            }
          }
        }

        if (contextExpanded) {
          Spacer(modifier = Modifier.height(8.dp))
          Surface(
            color = MedSurfaceMuted,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth().heightIn(max = 160.dp),
          ) {
            Text(
              text = assembledContext.markdown,
              style = MaterialTheme.typography.bodySmall,
              color = MedTextSecondary,
              modifier = Modifier.verticalScroll(rememberScrollState()).padding(10.dp),
            )
          }
        }
      }
    }

    Spacer(modifier = Modifier.height(10.dp))

    when (mode) {
      AiConsultMode.SERVER_AI -> {
        // Chat messages area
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
                    "基于你的时间线智能分析",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = MedTextPrimary,
                  )
                  Text(
                    "所有就诊、医嘱、检查、服药记录与体征会按时间正序注入对话上下文。点击下方快捷提问或直接输入你的问题：",
                    style = MaterialTheme.typography.bodySmall,
                    color = MedTextSecondary,
                  )
                  quickPrompts.forEach { prompt ->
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
                    "AI 问诊 · ${assembledContext.rangeLabel}",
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
                  CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = MedRed)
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

        // Bottom input bar
        Surface(color = MedSurface, shadowElevation = 4.dp, modifier = Modifier.fillMaxWidth()) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            OutlinedTextField(
              value = inputText,
              onValueChange = { inputText = it },
              placeholder = { Text("描述症状或提问…") },
              maxLines = 3,
              shape = RoundedCornerShape(22.dp),
              modifier = Modifier.weight(1f).testTag("ai_chat_input"),
            )
            Surface(
              onClick = {
                val q = inputText.trim()
                if (q.isNotEmpty() && !isSending) {
                  aiViewModel.sendMessage(q, config, assembledContext, contextDaysLimit)
                  inputText = ""
                }
              },
              shape = CircleShape,
              color = if (inputText.isNotBlank() && !isSending) MedRed else MedDivider,
              modifier = Modifier.size(48.dp).testTag("ai_send_button"),
            ) {
              Box(contentAlignment = Alignment.Center) {
                Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "发送问题", tint = Color.White, modifier = Modifier.size(20.dp))
              }
            }
          }
        }
      }

      AiConsultMode.WEB_COPY -> {
        Column(
          modifier =
            Modifier.weight(1f)
              .fillMaxWidth()
              .verticalScroll(rememberScrollState())
              .padding(horizontal = 16.dp)
              .padding(bottom = 24.dp),
          verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          Surface(
            shape = RoundedCornerShape(22.dp),
            color = MedSurface,
            shadowElevation = 1.dp,
            modifier = Modifier.fillMaxWidth(),
          ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
              Text(
                "一键打包病历提示词（网页 AI 模式）",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = MedTextPrimary,
              )
              Text(
                "无需配置服务器 API Key：自动将你选定范围的时间线按从早到晚正序组装成 Markdown 提示词，复制到剪贴板并跳转 ${config.resolvedWebAiLabel}。",
                style = MaterialTheme.typography.bodySmall,
                color = MedTextSecondary,
              )
              OutlinedTextField(
                value = webQuestion,
                onValueChange = { webQuestion = it },
                label = { Text("你想问的问题（选填）") },
                placeholder = { Text("默认：请综合分析我近期的病情趋势与用药依从性") },
                minLines = 2,
                modifier = Modifier.fillMaxWidth().testTag("web_ai_question_input"),
              )
              Button(
                onClick = { copyText(webPrompt, "已复制完整病历提示词，可直接粘贴到 AI 网页") },
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = MedRed),
                modifier = Modifier.fillMaxWidth().height(48.dp).testTag("web_ai_copy_button"),
              ) {
                Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("复制完整病历提示词")
              }
              OutlinedButton(
                onClick = {
                  val targetUrl = config.resolvedWebAiUrl
                  if (!UrlValidator.isValidHttpUrl(targetUrl)) {
                    onShowMessage("尚未设置有效的自定义网页 AI 地址，请先去「我的」配置")
                  } else {
                    copyText(webPrompt, "已复制提示词，正在打开 ${config.resolvedWebAiLabel}")
                    runCatching {
                      context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(targetUrl)))
                    }.onFailure {
                      onShowMessage("无法打开浏览器，请手动粘贴使用")
                    }
                  }
                },
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, MedBlue),
                modifier = Modifier.fillMaxWidth().height(48.dp).testTag("web_ai_open_button"),
              ) {
                Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, tint = MedBlue, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("复制并打开 ${config.resolvedWebAiLabel}", color = MedBlue)
              }
            }
          }

          Surface(
            shape = RoundedCornerShape(22.dp),
            color = MedSurface,
            modifier = Modifier.fillMaxWidth(),
          ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
              Text(
                "提示词预览（按时间正序）",
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                color = MedTextPrimary,
              )
              Text(
                text = webPrompt,
                style = MaterialTheme.typography.bodySmall,
                color = MedTextSecondary,
              )
            }
          }
        }
      }
    }
  }

  if (showUnconfigured) {
    AlertDialog(
      onDismissRequest = aiViewModel::dismissUnconfiguredDialog,
      containerColor = MedSurface,
      shape = RoundedCornerShape(24.dp),
      title = { Text("尚未配置 AI 服务器接口", style = MaterialTheme.typography.titleMedium) },
      text = {
        Text(
          "请先前往「我的 -> 配置 AI 接口」填写自建或兼容 OpenAI 的接口地址、Token 与模型名称，或直接切换为「网页 AI 快捷复制」模式。",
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
          aiViewModel.setMode(AiConsultMode.WEB_COPY)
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
      color = if (isUser) MedRed else MedSurface,
      shadowElevation = if (isUser) 0.dp else 1.dp,
      modifier = Modifier.padding(start = if (isUser) 48.dp else 0.dp, end = if (isUser) 0.dp else 20.dp),
    ) {
      Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
          text = message.contentMarkdown,
          style = MaterialTheme.typography.bodyMedium,
          color = if (isUser) Color.White else MedTextPrimary,
        )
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
    title = { Text("历史问诊会话", style = MaterialTheme.typography.titleMedium) },
    text = {
      if (sessions.isEmpty()) {
        Text("暂无历史问诊会话", style = MaterialTheme.typography.bodySmall, color = MedTextSecondary)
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
              color = if (selected) MedRedSoft else MedSurfaceMuted,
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
        Text("新建问诊")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("关闭", color = MedTextSecondary) }
    },
  )
}
