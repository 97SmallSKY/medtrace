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
import com.example.util.AssembledContext
import kotlinx.coroutines.ExperimentalCoroutinesApi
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
  WEB_COPY("网页 AI 快捷复制"),
}

@OptIn(ExperimentalCoroutinesApi::class)
class AiConsultationViewModel(application: Application) : AndroidViewModel(application) {
  private val app = application as MedTraceApp
  private val repository = app.container.repository

  private val _mode = MutableStateFlow(AiConsultMode.SERVER_AI)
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

  fun sendMessage(
    question: String,
    config: AppConfig,
    assembledContext: AssembledContext,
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

        // Build payload with chronological context as system prompt + prior messages
        val payload = mutableListOf<ChatPayloadMessage>()
        payload.add(
          ChatPayloadMessage(
            role = "system",
            content =
              """
              你是一位严谨、温和的家庭医生助手「私人医生 MedTrace AI」。
              请基于以下按时间从早到晚（正序）排列的个人健康记录，结合患者问题给出条理清晰、通俗且可执行的健康分析与随访建议。
              如果出现胸痛、严重呼吸困难、意识改变、持续高热等红旗警示症状，请明确提示立即线下急诊就医，并注明建议仅供参考，不替代医生面诊诊断。

              ${assembledContext.markdown}
              """.trimIndent(),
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
