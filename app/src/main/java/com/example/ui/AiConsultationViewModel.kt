package com.example.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.MedTraceApp
import com.example.data.config.AppConfig
import com.example.data.local.AiConsultationEntity
import com.example.data.local.AiMessageEntity
import com.example.data.remote.AiChatClient
import com.example.data.remote.ChatPayloadMessage
import com.example.util.AiSuggestedQuestionsHelper
import com.example.util.AssembledContext
import com.example.util.TimelineContextBuilder
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class AiConsultMode(val label: String) {
  SERVER_AI("自建服务器 AI"),
  WEB_AI("网页 AI 快捷复制"),
}

@OptIn(ExperimentalCoroutinesApi::class)
class AiConsultationViewModel(application: Application) : AndroidViewModel(application) {
  private val app = application as MedTraceApp
  private val repository = app.container.repository

  private val _mode = MutableStateFlow(AiConsultMode.WEB_AI)
  val mode: StateFlow<AiConsultMode> = _mode.asStateFlow()

  private val _selectedSessionId = MutableStateFlow<Long?>(null)
  val selectedSessionId: StateFlow<Long?> = _selectedSessionId.asStateFlow()

  val sessions: StateFlow<List<AiConsultationEntity>> =
    repository.observeAiSessions()
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

  val messages: StateFlow<List<AiMessageEntity>> =
    _selectedSessionId
      .flatMapLatest { id ->
        if (id == null) flowOf(emptyList()) else repository.observeAiMessages(id)
      }
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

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
  private var suggestionsJob: Job? = null

  init {
    viewModelScope.launch {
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
    _selectedSessionId.value = null
    _errorMessage.value = null
  }

  fun selectSession(sessionId: Long) {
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

  fun resetSuggestions() {
    suggestionsJob?.cancel()
    _isLoadingSuggestions.value = false
    _suggestedQuestions.value = emptyList()
    dismissSuggestionsError()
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
    suggestionsJob = viewModelScope.launch {
      AiChatClient.sendChat(config, AiSuggestedQuestionsHelper.buildSuggestionMessages(assembledContext))
        .onSuccess { reply ->
          val questions = AiSuggestedQuestionsHelper.parseSuggestedQuestions(reply)
          if (questions.isEmpty()) {
            _suggestionsError.value = "AI 未返回可用的建议提问，请重试"
          } else {
            _suggestedQuestions.value = questions
          }
        }
        .onFailure {
          _suggestionsError.value = "生成建议提问失败，请检查网络和 AI 接口配置后重试"
        }
      _isLoadingSuggestions.value = false
    }
  }

  fun sendMessage(
    question: String,
    config: AppConfig,
    assembledContext: AssembledContext,
    promptTemplate: String,
    daysLimit: Int?,
  ) {
    val cleanQ = question.trim()
    if (cleanQ.isEmpty()) return
    if (!config.isAiConfigured) {
      _showUnconfiguredDialog.value = true
      return
    }
    if (_isSending.value) return

    _errorMessage.value = null
    _isSending.value = true

    viewModelScope.launch {
      try {
        val now = System.currentTimeMillis()
        val existingId = _selectedSessionId.value
        val isFirstTurn = existingId == null
        val sessionId =
          existingId
            ?: repository.createAiSession(
              title = cleanQ.take(22),
              rangeStartAt = if (daysLimit != null) now - daysLimit * 86_400_000L else 0L,
              rangeEndAt = now,
              selectedEventCount = assembledContext.eventCount,
              modelName = config.aiModel,
            ).also { _selectedSessionId.value = it }

        // Save user message with context snapshot on first turn
        repository.insertAiMessage(
          sessionId = sessionId,
          role = "USER",
          contentMarkdown = cleanQ,
          injectedContextSnapshot = if (isFirstTurn) assembledContext.markdown else "",
        )

        // Build payload with dynamically rendered prompt template ({{个人健康档案}} -> full archive)
        val systemPrompt = TimelineContextBuilder.renderPrompt(promptTemplate, assembledContext)
        val payload = mutableListOf<ChatPayloadMessage>()
        payload.add(
          ChatPayloadMessage(
            role = "system",
            content = systemPrompt,
          )
        )

        val currentHistory = messages.value
        currentHistory.takeLast(12).forEach { msg ->
          val apiRole = if (msg.role == "ASSISTANT") "assistant" else "user"
          payload.add(ChatPayloadMessage(apiRole, msg.contentMarkdown))
        }
        // Ensure latest user prompt is present even if Flow hasn't emitted yet
        if (payload.lastOrNull()?.role != "user" || payload.lastOrNull()?.content != cleanQ) {
          payload.add(ChatPayloadMessage("user", cleanQ))
        }

        AiChatClient.sendChat(config, payload)
          .onSuccess { reply ->
            repository.insertAiMessage(
              sessionId = sessionId,
              role = "ASSISTANT",
              contentMarkdown = reply,
            )
          }
          .onFailure { err ->
            _errorMessage.value = err.message ?: "请求 AI 接口失败，请检查地址与 Token"
          }
      } finally {
        _isSending.value = false
      }
    }
  }
}
