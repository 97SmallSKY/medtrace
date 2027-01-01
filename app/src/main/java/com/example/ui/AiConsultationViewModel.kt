package com.example.ui

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.MedTraceApp
import com.example.data.config.AppConfig
import com.example.data.local.AiConsultationEntity
import com.example.data.local.AiMessageEntity
import com.example.data.remote.AiChatClient
import com.example.data.remote.ChatMediaAttachment
import com.example.data.remote.ChatPayloadMessage
import com.example.util.AiSuggestedQuestionsHelper
import com.example.util.AssembledContext
import com.example.util.TimelineContextBuilder
import java.io.File
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class AiConsultMode(val label: String) {
  SERVER_AI("自建服务器 AI"),
  WEB_AI("网页 AI 快捷复制"),
}

@OptIn(ExperimentalCoroutinesApi::class)
class AiConsultationViewModel @JvmOverloads constructor(
  application: Application,
  private val sendChat: suspend (AppConfig, List<ChatPayloadMessage>) -> Result<String> = AiChatClient::sendChat,
) : AndroidViewModel(application) {
  private val app = application as MedTraceApp
  private val repository = app.container.repository

  private val _mode = MutableStateFlow(AiConsultMode.WEB_AI)
  val mode: StateFlow<AiConsultMode> = _mode.asStateFlow()

  private val _selectedSessionId = MutableStateFlow<Long?>(null)
  val selectedSessionId: StateFlow<Long?> = _selectedSessionId.asStateFlow()
  // 连续新建对话时会话 ID 都为空，仍需区分每次选择。
  private var selectionVersion = 0L

  val sessions: StateFlow<List<AiConsultationEntity>> =
    repository.observeAiSessions()
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

  val messages: StateFlow<List<AiMessageEntity>> =
    _selectedSessionId
      .flatMapLatest { id ->
        if (id == null) flowOf(emptyList()) else repository.observeAiMessages(id)
      }
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

  var draftQuestion by mutableStateOf("")
  val draftAttachments = mutableStateListOf<ChatMediaAttachment>()

  override fun onCleared() {
    draftAttachments.forEach { File(it.localPath).delete() }
  }

  private val _isSending = MutableStateFlow(false)
  val isSending: StateFlow<Boolean> = _isSending.asStateFlow()

  private val _errorMessage = MutableStateFlow<String?>(null)
  val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

  private val _showUnconfiguredDialog = MutableStateFlow(false)
  val showUnconfiguredDialog: StateFlow<Boolean> = _showUnconfiguredDialog.asStateFlow()

  private val _suggestedQuestions = MutableStateFlow<List<String>>(emptyList())
  val suggestedQuestions: StateFlow<List<String>> = _suggestedQuestions.asStateFlow()
  private val _isLoadingSuggestions = MutableStateFlow(false)
  val isLoadingSuggestions: StateFlow<Boolean> = _isLoadingSuggestions.asStateFlow()
  private val _suggestionsError = MutableStateFlow<String?>(null)
  val suggestionsError: StateFlow<String?> = _suggestionsError.asStateFlow()

  init {
    viewModelScope.launch {
      _suggestedQuestions.value = app.container.configStore.getAiSuggestedQuestions()
      var configured = false
      app.container.configStore.configFlow.collect { config ->
        if (configured != config.isAiConfigured) {
          configured = config.isAiConfigured
          setMode(if (configured) AiConsultMode.SERVER_AI else AiConsultMode.WEB_AI)
        }
      }
    }
  }

  fun setMode(newMode: AiConsultMode) {
    _mode.value = newMode
  }

  fun startNewSession() {
    selectionVersion++
    _selectedSessionId.value = null
    _errorMessage.value = null
  }

  fun selectSession(sessionId: Long) {
    selectionVersion++
    _selectedSessionId.value = sessionId
    _errorMessage.value = null
  }

  fun deleteSession(sessionId: Long) {
    viewModelScope.launch {
      repository.deleteAiSession(sessionId)
      if (_selectedSessionId.value == sessionId) {
        _selectedSessionId.value = null
      }
    }
  }

  fun dismissError() {
    _errorMessage.value = null
  }

  fun dismissUnconfiguredDialog() {
    _showUnconfiguredDialog.value = false
  }

  fun dismissSuggestionsError() {
    _suggestionsError.value = null
  }

  fun generateSuggestedQuestions(config: AppConfig, assembledContext: AssembledContext) {
    if (!config.isAiConfigured) {
      _showUnconfiguredDialog.value = true
      return
    }
    if (assembledContext.eventCount == 0 || assembledContext.markdown.isBlank()) {
      _suggestionsError.value = "当前时间范围内暂无健康记录，请先添加用药、就诊或检查记录后再生成"
      return
    }
    if (_isLoadingSuggestions.value) return
    _isLoadingSuggestions.value = true
    dismissSuggestionsError()
    viewModelScope.launch {
      AiChatClient.sendChat(config, AiSuggestedQuestionsHelper.buildSuggestionMessages(assembledContext))
        .onSuccess { reply ->
          val questions = AiSuggestedQuestionsHelper.parseSuggestedQuestions(reply)
          if (questions.isEmpty()) {
            _suggestionsError.value = "AI 未返回可用的建议提问，请重试"
          } else {
            _suggestedQuestions.value = questions
            app.container.configStore.saveAiSuggestedQuestions(questions)
          }
        }
        .onFailure {
          _suggestionsError.value = "生成建议提问失败，请检查网络和 AI 接口配置后重试"
        }
      _isLoadingSuggestions.value = false
    }
  }

  fun sendMessage(
    config: AppConfig,
    assembledContext: AssembledContext,
    promptTemplate: String,
    daysLimit: Int?,
  ) {
    val question = draftQuestion
    val cleanQ = question.trim()
    if (cleanQ.isEmpty() || _isSending.value) return
    if (!config.isAiConfigured) {
      _showUnconfiguredDialog.value = true
      return
    }

    val attachments = draftAttachments.toList()
    val existingId = _selectedSessionId.value
    val selectionAtSend = selectionVersion
    _errorMessage.value = null
    _isSending.value = true

    viewModelScope.launch {
      try {
        val history =
          if (existingId == null) emptyList()
          else repository.observeAiMessages(existingId).first().takeLast(12)
        val now = System.currentTimeMillis()
        val systemPrompt = TimelineContextBuilder.renderPrompt(promptTemplate, assembledContext)
        val payload = mutableListOf(ChatPayloadMessage("system", systemPrompt))
        history.forEach { msg ->
          val apiRole = if (msg.role == "ASSISTANT") "assistant" else "user"
          payload.add(ChatPayloadMessage(apiRole, msg.contentMarkdown))
        }
        payload.add(ChatPayloadMessage("user", cleanQ, attachments))

        val reply = sendChat(config, payload).getOrElse { err ->
          _errorMessage.value = err.message ?: "请求 AI 接口失败，请检查地址与 Token"
          return@launch
        }

        // 收到回复后再保存本轮问答，避免重试时把失败的问题带进历史。
        val sessionId =
          existingId
            ?: repository.createAiSession(
              title = cleanQ.take(22),
              rangeStartAt = if (daysLimit != null) now - daysLimit * 86_400_000L else 0L,
              rangeEndAt = now,
              selectedEventCount = assembledContext.eventCount,
              modelName = config.aiModel,
            )

        repository.insertAiMessage(
          sessionId = sessionId,
          role = "USER",
          contentMarkdown = cleanQ,
          injectedContextSnapshot = if (existingId == null) assembledContext.markdown else "",
        )
        repository.insertAiMessage(
          sessionId = sessionId,
          role = "ASSISTANT",
          contentMarkdown = reply,
        )
        if (existingId == null && selectionVersion == selectionAtSend) {
          _selectedSessionId.value = sessionId
        }
        if (draftQuestion == question) draftQuestion = ""
        draftAttachments.removeAll(attachments)
        attachments.forEach { File(it.localPath).delete() }
      } finally {
        _isSending.value = false
      }
    }
  }
}
