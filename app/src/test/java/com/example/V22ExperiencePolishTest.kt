package com.example

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import com.example.data.config.AppConfig
import com.example.reminder.ReminderHealthStatus
import com.example.ui.*
import com.example.ui.screens.*
import kotlinx.coroutines.cancel
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = MedTraceApp::class, qualifiers = "w420dp-h880dp")
class V22ExperiencePolishTest {
  @get:Rule val compose = createComposeRule()
  private val app get() = ApplicationProvider.getApplicationContext<MedTraceApp>()

  @Test fun longReleaseNotesScrollIndependentlyOfActions() {
    val notes = "## 更新内容\n\n" + (1..40).joinToString("\n\n") { "**改进 $it**" }
    val update = UpdateUiState.Available("v2.2", "https://example.org/app.apk", "app.apk", 1024, notes, "")
    var download: UpdateUiState.Available? = null
    var dismissed = false
    compose.setContent {
      ReleaseUpdateDialog(update, true, { download = it }, {}, {}, {}, { dismissed = true })
    }
    compose.onNodeWithTag("release_notes_scroll").assert(hasScrollAction())
    compose.onNodeWithText("更新内容").assertIsDisplayed()
    compose.onNodeWithText("改进 40").assertIsNotDisplayed().performScrollTo().assertIsDisplayed()
    compose.onNodeWithText("下载并安装").assertIsDisplayed().performClick()
    compose.onNodeWithText("稍后").assertIsDisplayed().performClick()
    assertEquals(update, download)
    assertTrue(dismissed)
  }

  @Test fun accountPrecedesReadyRemindersAndTestsStayCollapsed() {
    val model = SettingsViewModel(app)
    val health = ReminderHealthStatus(
      notificationPermissionGranted = true, notificationsEnabled = true,
      regularChannelEnabled = true, overdueChannelEnabled = true, canScheduleExactAlarms = true,
    )
    compose.setContent { ProfileSettingsScreen(SettingsUiState(reminderHealth = health), model, {}) }
    val account = compose.onNodeWithTag("profile_google_card_signed_out")
    val reminders = compose.onNodeWithText("提醒状态")
    assertTrue(account.getBoundsInRoot().top < reminders.getBoundsInRoot().top)
    compose.onNodeWithTag("settings_advanced_entry").assertIsDisplayed()
    val notification = compose.onNodeWithText("立即测试通知")
    val alarm = compose.onNodeWithText("15 秒后测试响铃")
    notification.assertDoesNotExist()
    alarm.assertDoesNotExist()
    compose.onNodeWithText("详情与测试").performClick()
    notification.performScrollTo().assertIsDisplayed()
    alarm.assertIsDisplayed()
    model.viewModelScope.cancel()
  }

  @Test fun missingPermissionsOpenReminderDetails() {
    val model = SettingsViewModel(app)
    compose.setContent { ProfileSettingsScreen(SettingsUiState(), model, {}) }
    compose.onNodeWithText("提醒状态").assertIsDisplayed()
    compose.onNodeWithTag("settings_exact_alarm_row").assertTextContains("去开启").assertHasClickAction()
    compose.onNodeWithText("立即测试通知").performScrollTo().assertIsDisplayed()
    model.viewModelScope.cancel()
  }

  private fun showServer(hints: MutableList<String> = mutableListOf()): AiConsultationViewModel {
    val model = AiConsultationViewModel(app)
    model.setMode(AiConsultMode.SERVER_AI)
    val config = AppConfig(aiBaseUrl = "https://example.org", aiBearerToken = "test",
      aiModel = "demo", aiSupportsImage = false)
    compose.setContent {
      AiConsultationScreen(TodayUiState(), config, model, 30, "近 30 天", null,
        { _, _ -> }, {}, {}, {}, { _, _, _ -> }, {}, { hints.add(it) })
    }
    return model
  }

  @Test fun quickQuestionsInsertDirectlyAboveComposer() {
    val model = showServer()
    val bar = compose.onNodeWithTag("ai_quick_template_bar")
    val input = compose.onNodeWithTag("ai_chat_input")
    assertTrue(bar.getBoundsInRoot().bottom <= input.getBoundsInRoot().top)
    compose.onNodeWithText("复诊前准备").assertIsDisplayed().performClick()
    input.assertTextContains("我即将去【科室】复诊", substring = true)
    for (title in listOf("解读化验单 / 病历", "用药反应咨询", "整理症状给医生看", "+ 管理")) {
      bar.performScrollToNode(hasText(title))
      compose.onNodeWithText(title).assertIsDisplayed()
    }
    model.viewModelScope.cancel()
  }

  @Test fun attachmentMenuChecksCapabilitiesBeforeLaunchingPickers() {
    val hints = mutableListOf<String>()
    val model = showServer(hints)
    for ((tag, label) in listOf("camera" to "拍照", "image" to "相册图片", "video" to "选择视频")) {
      compose.onNodeWithTag("ai_attach_menu_button").performClick()
      compose.onNodeWithTag("ai_attach_$tag").assertTextContains(label).performClick()
    }
    compose.onNodeWithTag("ai_attach_audio").performClick()
    compose.runOnIdle { assertEquals(List(4) { com.example.data.remote.MEDIA_CAPABILITY_HINT }, hints) }
    model.viewModelScope.cancel()
  }

  @Test fun compactArchiveAndPromptOpenSeparateDialogs() {
    val model = showServer()
    val archive = compose.onNodeWithTag("ai_view_archive_detail_card")
    val prompt = compose.onNodeWithTag("ai_server_template_toggle")
    assertEquals(archive.getBoundsInRoot().top, prompt.getBoundsInRoot().top)
    archive.assertTextContains("附带档案 · 0 条").performClick()
    compose.onNodeWithText("个人健康档案详情").assertIsDisplayed()
    compose.onNodeWithText("完成").performClick()
    prompt.assertTextContains("系统提示词").performClick()
    compose.onNode(hasTestTag("ai_prompt_template_input") and hasAnyAncestor(isDialog()))
      .assertIsDisplayed().performTextReplacement("复诊")
    compose.onNodeWithTag("ai_insert_placeholder_button").performClick()
    compose.onNodeWithTag("ai_prompt_template_input").assertTextContains("复诊" + AppConfig.HEALTH_ARCHIVE_PLACEHOLDER)
    model.viewModelScope.cancel()
  }
}
