package com.example

import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.media.MediaRecorder
import android.util.Base64
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import com.example.data.config.*
import com.example.data.local.MedicalImageEntity
import com.example.data.local.MedicalVisitEntity
import com.example.data.remote.*
import com.example.ui.*
import com.example.ui.screens.*
import com.example.ui.theme.*
import com.example.util.AssembledContext
import java.io.File
import java.io.RandomAccessFile
import java.net.ConnectException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowMediaMetadataRetriever
import org.robolectric.shadows.ShadowMediaRecorder
import org.robolectric.shadows.util.DataSource

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = MedTraceApp::class)
class V21AiTimelineProfileAndThemeTest {
  @get:Rule val compose = createComposeRule()
  private val app get() = ApplicationProvider.getApplicationContext<MedTraceApp>()

  private fun waitForSend(model: AiConsultationViewModel) {
    compose.waitUntil(5000) {
      shadowOf(android.os.Looper.getMainLooper()).idle()
      !model.isSending.value
    }
  }

  @Implements(MediaRecorder::class)
  class RecordingStub : ShadowMediaRecorder() {
    @Implementation
    override fun start() {
      super.start()
      File(outputPath).writeText("sample audio")
    }
  }

  @Config(qualifiers = "w420dp-h880dp", shadows = [RecordingStub::class])
  @Test fun failedChatKeepsRecordingAndQuestionForRetry() {
    shadowOf(app).grantPermissions(android.Manifest.permission.RECORD_AUDIO)
    val config = AppConfig(aiBaseUrl = "https://example.org", aiBearerToken = "test",
      aiModel = "demo", aiSupportsAudio = true)
    val requests = mutableListOf<List<ChatPayloadMessage>>()
    val retry = CompletableDeferred<Result<String>>()
    val model = AiConsultationViewModel(app) { _, messages ->
      requests.add(messages)
      if (requests.size == 1) Result.failure(ConnectException("断网")) else retry.await()
    }
    model.setMode(AiConsultMode.SERVER_AI)
    compose.setContent {
      AiConsultationScreen(TodayUiState(), config, model, 30, "近 30 天", null,
        { _, _ -> }, {}, {}, {}, { _, _, _ -> }, {}, {})
    }
    compose.onNodeWithContentDescription("开始录音").performClick()
    compose.onNodeWithContentDescription("停止录音").performClick()
    val chip = compose.onNodeWithText("录音 ", substring = true)
    chip.assertExists()
    val input = compose.onNodeWithTag("ai_chat_input")
    input.performTextInput("请听录音")
    val send = compose.onNodeWithTag("ai_send_button")
    send.performClick()
    compose.waitUntil(5000) { model.errorMessage.value == "断网" }
    val recording = requests.single().single { it.role == "user" }.attachments.single()
    assertEquals(ChatMediaType.AUDIO, recording.type)
    val audio = File(recording.localPath)
    assertTrue("断网后应保留录音文件", audio.exists())
    assertEquals("sample audio", audio.readText())
    input.assertTextContains("请听录音")
    chip.assertExists()

    send.assertIsEnabled().performClick()
    send.assertIsNotEnabled()
    chip.assertExists()
    input.assertTextContains("请听录音")
    assertEquals(2, requests.size)
    assertEquals(requests.first(), requests.last())
    assertTrue(audio.exists())

    retry.complete(Result.success("已收到"))
    compose.waitUntil(5000) {
      shadowOf(android.os.Looper.getMainLooper()).idle()
      !model.isSending.value && model.messages.value.size == 2
    }
    assertEquals(listOf("请听录音", "已收到"), model.messages.value.map { it.contentMarkdown })
    assertFalse(audio.exists())
    chip.assertDoesNotExist()
    input.assertTextContains("")
    send.assertIsNotEnabled()
    model.viewModelScope.cancel()
  }

  @Config(qualifiers = "w420dp-h880dp")
  @Test fun delayedFirstReplyKeepsSelectedHistoryAndNextQuestion() {
    val config = AppConfig(aiBaseUrl = "https://example.org", aiBearerToken = "test", aiModel = "demo")
    val repository = app.container.repository
    val historyId = runBlocking {
      val id = repository.createAiSession("历史复诊", 0, 1, 0, "demo")
      repository.insertAiMessage(id, "USER", "上次复诊")
      repository.insertAiMessage(id, "ASSISTANT", "上次回复")
      id
    }
    val reply = CompletableDeferred<String>()
    val requests = mutableListOf<List<ChatPayloadMessage>>()
    val model = AiConsultationViewModel(app) { _, messages ->
      requests.add(messages)
      Result.success(if (requests.size == 1) reply.await() else "复诊回复")
    }
    model.setMode(AiConsultMode.SERVER_AI)
    compose.setContent {
      AiConsultationScreen(TodayUiState(), config, model, 30, "近 30 天", null,
        { _, _ -> }, {}, {}, {}, { _, _, _ -> }, {}, {})
    }
    val input = compose.onNodeWithTag("ai_chat_input")
    val send = compose.onNodeWithTag("ai_send_button")
    input.performTextInput("新对话首问")
    send.performClick()
    send.assertIsNotEnabled()
    compose.onNodeWithTag("ai_history_button").performClick()
    compose.waitUntil(5000) { compose.onAllNodesWithText("历史复诊").fetchSemanticsNodes().isNotEmpty() }
    compose.onNodeWithText("历史复诊").performClick()
    input.performTextReplacement("继续复诊")
    reply.complete("首问回复")
    waitForSend(model)
    assertEquals(historyId, model.selectedSessionId.value)
    input.assertTextContains("继续复诊")
    send.performClick()
    waitForSend(model)
    assertEquals(listOf("上次复诊", "上次回复", "继续复诊"), requests[1].drop(1).map { it.content })

    compose.onNodeWithTag("ai_history_button").performClick()
    compose.onNodeWithText("新对话首问").performClick()
    compose.waitUntil(5000) {
      shadowOf(android.os.Looper.getMainLooper()).idle()
      model.messages.value.lastOrNull()?.contentMarkdown == "首问回复"
    }
    assertEquals(listOf("新对话首问", "首问回复"), model.messages.value.map { it.contentMarkdown })
    model.viewModelScope.cancel()
  }

  @Test fun sendingImmediatelyAfterSwitchUsesOnlySelectedSessionHistory() {
    val config = AppConfig(aiBaseUrl = "https://example.org", aiBearerToken = "test", aiModel = "demo")
    val repository = app.container.repository
    val (medicationId, followUpId) = runBlocking {
      listOf("用药", "复诊").map { topic ->
        val id = repository.createAiSession(topic, 0, 1, 0, "demo")
        repository.insertAiMessage(id, "USER", "${topic}问题")
        repository.insertAiMessage(id, "ASSISTANT", "${topic}回复")
        id
      }
    }
    val requests = mutableListOf<List<ChatPayloadMessage>>()
    val model = AiConsultationViewModel(app) { _, messages ->
      requests.add(messages)
      Result.success("已收到")
    }
    model.selectSession(medicationId)
    compose.setContent { model.messages.collectAsState() }
    compose.waitUntil(5000) {
      shadowOf(android.os.Looper.getMainLooper()).idle()
      model.messages.value.size == 2
    }
    compose.runOnIdle {
      model.draftQuestion = "继续复诊"
      model.selectSession(followUpId)
      assertEquals(listOf("用药问题", "用药回复"), model.messages.value.map { it.contentMarkdown })
      model.sendMessage(config, AssembledContext("", "", 0, ""), "系统提示", 30)
    }
    waitForSend(model)
    model.viewModelScope.cancel()
    assertEquals(
      listOf(
        ChatPayloadMessage("system", "系统提示"),
        ChatPayloadMessage("user", "复诊问题"),
        ChatPayloadMessage("assistant", "复诊回复"),
        ChatPayloadMessage("user", "继续复诊"),
      ),
      requests.single(),
    )
  }

  @Test fun delayedFirstReplyDoesNotSelectSessionAfterStartingAnotherChat() {
    val config = AppConfig(aiBaseUrl = "https://example.org", aiBearerToken = "test", aiModel = "demo")
    val reply = CompletableDeferred<String>()
    val model = AiConsultationViewModel(app) { _, _ -> Result.success(reply.await()) }
    model.draftQuestion = "首问"
    model.sendMessage(config, AssembledContext("", "", 0, ""), "", 30)
    model.startNewSession()
    model.draftQuestion = "另一条问题"
    reply.complete("首问回复")
    waitForSend(model)
    assertNull(model.selectedSessionId.value)
    assertEquals("另一条问题", model.draftQuestion)
    model.viewModelScope.cancel()
  }

  @Config(qualifiers = "w420dp-h880dp")
  @Test fun timelineOpensLatestVisitAndOnlyShowsLocatorOnDemand() {
    val visit = MedicalVisitEntity(2, System.currentTimeMillis(), "中心医院", "内科", "复查", "最新医嘱", isAiExtracted = true)
    val old = visit.copy(id = 1, visitTime = visit.visitTime - 86400000L, doctorAdvice = "旧医嘱", isAiExtracted = false)
    val image = File(app.cacheDir, "visit.jpg")
    image.outputStream().use { output ->
      Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.JPEG, 80, output)
    }
    compose.setContent {
      TimelineScreen(AppConfig(), TodayUiState(allVisits = listOf(old, visit),
        allImages = listOf(MedicalImageEntity(1, visit.id, image.path))), null,
        {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, { _, _, _, _, _ -> }, {})
    }
    compose.onNodeWithTag("timeline_ocr_badge", true).assertTextEquals("病历识别")
    compose.onNodeWithText("AI 诊断", useUnmergedTree = true).assertDoesNotExist()
    compose.onNodeWithTag("timeline_overview_minimap").assertDoesNotExist()
    compose.onNodeWithTag("timeline_minimap_toggle").assertTextContains("时间定位 · 近 30 天 · 2 项").performClick()
    compose.onNodeWithTag("timeline_overview_minimap").assertExists()
    compose.onNodeWithTag("timeline_minimap_toggle").performClick()
    compose.onNodeWithTag("timeline_recent_visit_card").assertTextContains("最近一次就诊").performClick()
    compose.onNodeWithText("就诊详情").assertExists()
    compose.onNodeWithContentDescription("病历原图").assertHasClickAction()
    compose.onNode(hasAnyAncestor(isDialog()) and hasText("最新医嘱", substring = true)).assertExists()
  }

  @Test fun remindersShowOnHomeAndServerSettingsRequireAdvanced() {
    val model = SettingsViewModel(app)
    compose.setContent { ProfileSettingsScreen(SettingsUiState(), model, {}) }
    compose.onNodeWithText("提醒状态").assertIsDisplayed()
    compose.onNodeWithTag("settings_ai_url_row").assertDoesNotExist()
    compose.onNodeWithTag("settings_json_config_card").assertDoesNotExist()
    val list = compose.onNode(hasScrollToIndexAction())
    list.performScrollToNode(hasTestTag("settings_advanced_entry"))
    compose.onNodeWithTag("settings_advanced_entry").performClick()
    compose.onNodeWithTag("settings_json_config_card").assertExists()
    compose.onNodeWithTag("settings_ai_url_row").performScrollTo().performClick()
    compose.onNodeWithTag("ai_cap_image").assertIsOn()
    compose.onNodeWithTag("ai_cap_audio").assertIsOff()
    compose.onNodeWithTag("ai_cap_video").assertIsOff().performScrollTo().performClick().assertIsOn()
    compose.onNodeWithText("取消").performClick()
    compose.onNodeWithContentDescription("返回我的").performClick()
    compose.onNodeWithTag("settings_advanced_entry").assertExists()
    compose.onNodeWithTag("settings_json_config_card").assertDoesNotExist()
    model.viewModelScope.cancel()
  }

  @Config(qualifiers = "w420dp-h880dp")
  @Test fun webQuestionPrecedesArchiveAndPromptStartsCollapsed() {
    val model = AiConsultationViewModel(app)
    compose.setContent {
      AiConsultationScreen(TodayUiState(), AppConfig(), model, 30, "近 30 天", null,
        { _, _ -> }, {}, {}, {}, { _, _, _ -> }, {}, {})
    }
    compose.onNodeWithText("AI 助手").assertIsDisplayed()
    val question = compose.onNodeWithTag("web_ai_question_input")
    val archive = compose.onNodeWithTag("ai_view_archive_detail_card")
    assertTrue(question.fetchSemanticsNode().boundsInRoot.top < archive.fetchSemanticsNode().boundsInRoot.top)
    compose.onNodeWithTag("ai_prompt_template_input").assertDoesNotExist()
    compose.onNodeWithText("复诊前准备").performClick()
    question.assertTextContains("我即将去【科室】复诊", substring = true)
    compose.onNodeWithText("预览将复制的全文").performClick()
    compose.onNode(hasAnyAncestor(isDialog()) and hasText("我即将去【科室】复诊", substring = true)).assertExists()
    compose.onNodeWithText("关闭").performClick()
    compose.onNodeWithTag("ai_web_template_toggle").performClick()
    compose.onNodeWithTag("ai_prompt_template_input").assertExists()
    model.viewModelScope.cancel()
  }

  @Test fun medicationActionsUseDistinctNonAlertColors() {
    assertEquals(MedSurfaceMuted, QuickRecordOption.ONE_TIME_MED.iconBg)
    assertEquals(MedTextPrimary, QuickRecordOption.ONE_TIME_MED.iconTint)
    assertEquals(MedGreenSoft, QuickRecordOption.MEDICATION_PLAN.iconBg)
    assertEquals(MedGreenDark, QuickRecordOption.MEDICATION_PLAN.iconTint)
  }

  @Test fun capabilitiesAndTemplatesSurviveReopening() = runBlocking {
    val store = app.container.configStore
    val defaults = store.getCurrentConfig()
    assertTrue(defaults.aiSupportsImage)
    assertFalse(defaults.aiSupportsAudio)
    assertFalse(defaults.aiSupportsVideo)
    store.updateAiConfig("https://example.org", null, "vision-audio", supportsImage = false,
      supportsAudio = true, supportsVideo = true)
    store.saveCustomQuestionTemplate("复查", "指标“变化”\n【数值】")
    val config = SecureConfigStore(app).getCurrentConfig()
    assertFalse(config.aiSupportsImage)
    assertTrue(config.aiSupportsAudio)
    assertTrue(config.aiSupportsVideo)
    val template = config.customQuestionTemplates.single { it.title == "复查" }
    assertEquals("复查", template.title)
    assertEquals("指标“变化”\n【数值】", template.body)
    store.deleteCustomQuestionTemplate(template.id)
    assertEquals(defaults.customQuestionTemplates, SecureConfigStore(app).getCurrentConfig().customQuestionTemplates)
    store.updateAiConfig(defaults.aiBaseUrl, null, defaults.aiModel, defaults.aiProvider)
  }

  @Test fun chatRetainsTextAndEncodesMediaOnlyForAttachedMessage() {
    val image = ChatMediaAttachment(ChatMediaType.IMAGE, "a.jpg", "图片", "jpeg")
    val audio = ChatMediaAttachment(ChatMediaType.AUDIO, "a.m4a", "录音", "m4a")
    val video = ChatMediaAttachment(ChatMediaType.VIDEO, "a.mp4", "视频", "mp4")
    val messages = listOf(ChatPayloadMessage("system", "健康档案"),
      ChatPayloadMessage("user", "请解读", listOf(image, audio, video)))
    val plain = AiChatClient.buildChatRequestBody("demo", messages.take(1))
    assertEquals("健康档案", plain.getJSONArray("messages").getJSONObject(0).get("content"))
    val payload = AiChatClient.buildChatRequestBody("demo", messages, mapOf(
      image to ChatMediaData("YQ=="), audio to ChatMediaData("Yg=="),
      video to ChatMediaData(jpegFrames = listOf("Yw==", "ZA==")),
    ))
    val turns = payload.getJSONArray("messages")
    assertEquals("健康档案", turns.getJSONObject(0).get("content"))
    val parts = turns.getJSONObject(1).getJSONArray("content")
    assertEquals(5, parts.length())
    assertEquals("text", parts.getJSONObject(0).getString("type"))
    assertEquals("请解读", parts.getJSONObject(0).getString("text"))
    for ((index, data) in listOf(1 to "YQ==", 3 to "Yw==", 4 to "ZA==")) {
      val part = parts.getJSONObject(index)
      assertEquals("image_url", part.getString("type"))
      assertEquals("data:image/jpeg;base64,$data", part.getJSONObject("image_url").getString("url"))
    }
    assertEquals("input_audio", parts.getJSONObject(2).getString("type"))
    val clip = parts.getJSONObject(2).getJSONObject("input_audio")
    assertEquals("Yg==", clip.getString("data"))
    assertEquals("m4a", clip.getString("format"))
  }

  @Config(qualifiers = "w420dp-h880dp")
  @Test fun serverInsertsCustomTemplateAndBlocksUnsupportedAttachments() {
    val config = AppConfig(aiBaseUrl = "https://example.org", aiBearerToken = "test",
      aiModel = "vision-audio-video", aiSupportsImage = false,
      customQuestionTemplates = listOf(QuestionTemplate("1", "自定义复查", "复查【时间】")))
    val model = AiConsultationViewModel(app)
    model.setMode(AiConsultMode.SERVER_AI)
    val hints = mutableListOf<String>()
    compose.setContent {
      AiConsultationScreen(TodayUiState(), config, model, 30, "近 30 天", null,
        { _, _ -> }, {}, {}, {}, { _, _, _ -> }, {}, { hints.add(it) })
    }
    compose.onNodeWithTag("ai_prompt_template_input").assertDoesNotExist()
    listOf("image", "audio", "video").forEach {
      if (it != "audio") compose.onNodeWithTag("ai_attach_menu_button").performClick()
      compose.onNodeWithTag("ai_attach_$it").performClick()
    }
    compose.runOnIdle {
      assertEquals(List(3) { "当前模型未开启该能力，请前往「我的 -> 高级 -> AI 接口配置」勾选" }, hints)
    }
    compose.onNodeWithTag("ai_send_button").assertIsNotEnabled()
    val bar = compose.onNodeWithTag("ai_quick_template_bar")
    bar.performScrollToNode(hasText("用药反应咨询"))
    compose.onNodeWithText("用药反应咨询").assertIsDisplayed()
    bar.performScrollToNode(hasText("自定义复查"))
    compose.onNodeWithText("自定义复查").performClick()
    compose.onNodeWithTag("ai_chat_input").assertTextContains("复查【时间】").performTextReplacement("复查明天")
    compose.onNodeWithTag("ai_send_button").assertIsEnabled()
    model.viewModelScope.cancel()
  }

  @Test fun oversizedVideoBatchStopsBeforeNextFileAndKeepsDraft() {
    val config = AppConfig(aiBaseUrl = "https://example.org", aiBearerToken = "test",
      aiModel = "demo", aiSupportsVideo = true)
    val model = AiConsultationViewModel(app)
    val videos = List(2) { index ->
      val file = File(app.cacheDir, "clip-$index.mp4")
      RandomAccessFile(file, "rw").use { it.setLength(8L * 1024 * 1024) }
      ChatMediaAttachment(ChatMediaType.VIDEO, file.path, file.name, "mp4")
    }
    // 超出总量后必须停止读取，不能继续处理最后一个不存在的文件。
    val attachments = videos + videos.first().copy(localPath = File(app.cacheDir, "missing.mp4").path)
    model.draftAttachments.addAll(attachments)
    model.draftQuestion = "请比较两段视频"
    model.sendMessage(config, AssembledContext("", "", 0, ""), "", 30)
    waitForSend(model)
    assertEquals("附件编码后总大小超过 12 MiB，请减少附件后重试", model.errorMessage.value)
    assertEquals("请比较两段视频", model.draftQuestion)
    assertEquals(attachments, model.draftAttachments.toList())
    assertTrue(videos.all { File(it.localPath).exists() })
    assertNull(model.selectedSessionId.value)
    model.viewModelScope.cancel()
  }

  @Test fun videoWithoutFramesOnlyFallsBackUpToEightMegabytes() {
    val file = File(app.cacheDir, "clip.mp4")
    file.writeText("abc")
    val video = ChatMediaAttachment(ChatMediaType.VIDEO, file.path, "视频", "mp4")
    val message = ChatPayloadMessage("user", "查看视频", listOf(video))
    val payload = AiChatClient.buildChatRequestBody("demo", listOf(message), mapOf(video to AiChatClient.readMedia(video)))
    val part = payload.getJSONArray("messages").getJSONObject(0).getJSONArray("content").getJSONObject(1)
    assertEquals("video_url", part.getString("type"))
    assertEquals("data:video/mp4;base64,YWJj", part.getJSONObject("video_url").getString("url"))
    RandomAccessFile(file, "rw").use { it.setLength(8L * 1024 * 1024 + 1) }
    val error = assertThrows(IllegalArgumentException::class.java) { AiChatClient.readMedia(video) }
    assertTrue(error.message!!.contains("8 MB"))
  }

  @Test fun templateDialogCreatesAndDeletesWithoutOverwritingDraft() {
    val settings = SettingsViewModel(app)
    val model = AiConsultationViewModel(app)
    val store = app.container.configStore
    compose.setContent {
      val config = store.configFlow.collectAsState(AppConfig()).value
      AiConsultationScreen(TodayUiState(), config, model, 30, "近 30 天", null,
        { _, _ -> }, {}, {}, {}, { _, _, _ -> }, {}, {},
        onSaveCustomQuestionTemplate = settings::saveCustomQuestionTemplate,
        onDeleteCustomQuestionTemplate = settings::deleteCustomQuestionTemplate)
    }
    val input = compose.onNodeWithTag("web_ai_question_input")
    input.performTextInput("血压记录")
    compose.onNodeWithTag("ai_quick_template_bar").performScrollToNode(hasTestTag("ai_question_templates_button"))
    compose.onNodeWithTag("ai_question_templates_button").performClick()
    compose.onNodeWithText("+ 新建模板").performClick()
    compose.onNodeWithText("模板标题").performTextInput("问医生")
    compose.onNodeWithText("提问内容").performTextInput("需要复查吗？")
    compose.onNodeWithText("保存模板").performClick()
    compose.waitUntil(5000) { compose.onAllNodes(hasAnyAncestor(isDialog()) and hasText("问医生")).fetchSemanticsNodes().isNotEmpty() }
    compose.onNode(hasAnyAncestor(isDialog()) and hasText("问医生")).performScrollTo().performClick()
    input.assertTextContains("血压记录\n需要复查吗？")
    compose.onNodeWithTag("ai_quick_template_bar").performScrollToNode(hasTestTag("ai_question_templates_button"))
    compose.onNodeWithTag("ai_question_templates_button").performClick()
    compose.onNodeWithContentDescription("删除模板问医生").performScrollTo().performClick()
    compose.waitUntil(5000) { compose.onAllNodes(hasAnyAncestor(isDialog()) and hasText("问医生")).fetchSemanticsNodes().isEmpty() }
    assertTrue(runBlocking { store.getCurrentConfig().customQuestionTemplates.isEmpty() })
    settings.viewModelScope.cancel()
    model.viewModelScope.cancel()
  }

  @Test fun longVideoUsesFourCompressedFramesWithoutReadingOriginal() {
    val path = File(app.cacheDir, "long.mp4").path
    val source = DataSource.toDataSource(path)
    ShadowMediaMetadataRetriever.addMetadata(source, MediaMetadataRetriever.METADATA_KEY_DURATION, "8000")
    for (second in 0..7) {
      val frame = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888)
      frame.eraseColor(android.graphics.Color.rgb(second * 30, 20, 100))
      ShadowMediaMetadataRetriever.addScaledFrame(source, second * 1_000_000L, 768, 768, frame)
    }
    val video = ChatMediaAttachment(ChatMediaType.VIDEO, path, "视频", "mp4")
    val data = AiChatClient.readMedia(video)
    assertEquals("", data.base64)
    assertEquals(4, data.jpegFrames.size)
    for (frame in data.jpegFrames) {
      val bytes = Base64.decode(frame, Base64.NO_WRAP)
      assertArrayEquals(byteArrayOf(0xff.toByte(), 0xd8.toByte()), bytes.copyOf(2))
    }
  }

  @Test fun unsupportedMediaIsRejectedBeforeAccessingFileOrServer() = runBlocking {
    val config = AppConfig(aiBaseUrl = "https://example.org", aiBearerToken = "test",
      aiModel = "vision-audio-video", aiSupportsImage = false)
    for (type in ChatMediaType.entries) {
      val attachment = ChatMediaAttachment(type, "unavailable", "附件", "demo")
      val result = AiChatClient.sendChat(config, listOf(ChatPayloadMessage("user", "测试", listOf(attachment))))
      assertEquals("当前模型未开启该能力，请前往「我的 -> 高级 -> AI 接口配置」勾选", result.exceptionOrNull()?.message)
    }
  }
}
