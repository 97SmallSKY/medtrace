package com.example

import android.app.Application
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Looper
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import com.example.data.config.AppConfig
import com.example.data.config.SecureConfigStore
import com.example.data.local.CloudArchiveSyncManager
import com.example.data.local.DoctorOrderEntity
import com.example.data.logging.DiagnosticLogEntry
import com.example.data.logging.DiagnosticLogUploader
import com.example.data.logging.DiagnosticLogger
import com.example.data.logging.LogTag
import com.example.ui.AiConsultationViewModel
import com.example.ui.SettingsViewModel
import com.example.ui.TestBadgeState
import com.example.ui.TodayUiState
import com.example.ui.UpdatePromptPolicy
import com.example.ui.screens.AiConsultationScreen
import com.example.ui.screens.MinimapPoint
import com.example.ui.screens.buildTimelineCapsules
import com.example.ui.screens.buildTimelineEvents
import java.io.File
import java.util.Calendar
import kotlinx.coroutines.cancel
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowNetworkCapabilities

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = MedTraceApp::class)
class V18ExperienceAndSyncTest {
  @get:Rule val compose = createComposeRule()
  private val app get() = ApplicationProvider.getApplicationContext<MedTraceApp>()

  @Test fun suggestionsSurviveRecreationAndLeavingThePage() {
    val questions = listOf("饭后多久服药？", "如何记录“血压”？")
    runBlocking {
      app.container.configStore.saveAiSuggestedQuestions(questions)
      assertEquals(questions, SecureConfigStore(app).getAiSuggestedQuestions())
    }
    val model = AiConsultationViewModel(app)
    compose.waitUntil(5000) {
      shadowOf(Looper.getMainLooper()).idle()
      model.suggestedQuestions.value == questions
    }
    val days = mutableStateOf<Int?>(30)
    compose.setContent {
      days.value?.let { range ->
        AiConsultationScreen(
          TodayUiState(), AppConfig(), model, range, "近 ${range} 天", null,
          { _, _ -> }, {}, {}, {}, { _, _, _ -> }, {}, {},
        )
      }
    }
    compose.runOnIdle { days.value = null }
    compose.runOnIdle { days.value = 7 }
    compose.runOnIdle { assertEquals(questions, model.suggestedQuestions.value) }
    model.viewModelScope.cancel()
  }

  @Test fun coldStartAndTenMinuteCheckBoundary() {
    val last = 1_000L
    assertTrue(UpdatePromptPolicy.shouldAutoCheck(last, last, false))
    assertTrue(UpdatePromptPolicy.shouldAutoCheck(last, 0L, true))
    assertFalse(UpdatePromptPolicy.shouldAutoCheck(last + 599_999L, last, true))
    assertTrue(UpdatePromptPolicy.shouldAutoCheck(last + 600_000L, last, true))
  }

  @Test fun dismissalSuppressesOnlyTheSameReleaseForSixHours() = runBlocking {
    val store = app.container.configStore
    store.dismissUpdatePrompt("v1.9", 100L)
    val config = SecureConfigStore(app).getCurrentConfig()
    fun show(tag: String, elapsed: Long) = UpdatePromptPolicy.shouldShowAutoPrompt(
      tag, "1.8", config.dismissedUpdateTag, config.dismissedUpdateAt, 100L + elapsed,
    )
    assertFalse(show("v1.8", 0))
    assertFalse(show("v1.9", 21_599_999))
    assertTrue(show("v1.9", 21_600_000))
    assertTrue(show("v1.10", 1))
  }

  @Test fun eventsDaysAndMonthsStartAtEarliestEventAcrossYears() {
    fun order(id: Long, year: Int, month: Int, day: Int, hour: Int) = DoctorOrderEntity(
      id = id, title = "复诊", detail = "",
      recordedAt = Calendar.getInstance().apply { clear(); set(year, month - 1, day, hour, 0) }.timeInMillis,
    )
    val orders = listOf(
      order(5, 2027, 2, 1, 8), order(3, 2027, 1, 1, 13), order(4, 2027, 1, 4, 8),
      order(1, 2026, 12, 31, 12), order(2, 2027, 1, 1, 8),
    )
    val events = buildTimelineEvents(TodayUiState(doctorOrders = orders))
    assertEquals((1..5).map { "order_$it" }, events.map { it.key })
    val points = events.reversed().map { MinimapPoint(it.key, it.timestamp, it.dotColor) }
    val days = buildTimelineCapsules(points, false)
    assertEquals(listOf("2026-12-31", "2027-01-01", "2027-01-04", "2027-02-01"), days.map { it.key })
    assertEquals(listOf("order_1", "order_2", "order_4", "order_5"), days.map { it.targetEventKey })
    val months = buildTimelineCapsules(points, true)
    assertEquals(listOf("2026-12", "2027-01", "2027-02"), months.map { it.key })
    assertEquals(listOf("order_1", "order_2", "order_5"), months.map { it.targetEventKey })
  }

  @Test fun archiveFingerprintIgnoresObjectFieldOrderAndPersists() = runBlocking {
    val archive = JSONObject("""{"visits":[{"id":1,"name":"初诊"}],"logs":[]}""")
    val reordered = JSONObject("""{"logs":[],"visits":[{"name":"初诊","id":1}]}""")
    val hash = CloudArchiveSyncManager.computeArchiveHash(archive)
    assertTrue(hash.matches(Regex("[0-9a-f]{64}")))
    assertEquals(hash, CloudArchiveSyncManager.computeArchiveHash(reordered))
    archive.getJSONArray("visits").getJSONObject(0).put("name", "复诊")
    assertNotEquals(hash, CloudArchiveSyncManager.computeArchiveHash(archive))
    app.container.configStore.saveLastCloudSyncHash(hash)
    assertEquals(hash, SecureConfigStore(app).getCurrentConfig().lastCloudSyncHash)
  }

  @Test fun retentionIncludesExactThreeDayBoundary() {
    val now = 1_800_000_000_000L
    val cutoff = now - 259_200_000L
    val entries = listOf(0L, cutoff - 1, cutoff, cutoff + 1, now).mapIndexed { index, ts ->
      DiagnosticLogEntry(index + 1L, ts, "INFO", LogTag.UI, "test")
    }
    assertEquals(entries.takeLast(3), DiagnosticLogger.pruneExpiredEntries(entries, now))
    assertTrue(DiagnosticLogger.pruneExpiredEntries(entries.take(1), 1L).isEmpty())
  }

  @Test
  @Config(application = Application::class, instrumentedPackages = ["com.example.data.logging"])
  fun loadingExpiredFileKeepsSequenceNumbersAndRewritesDisk() {
    val context = ApplicationProvider.getApplicationContext<Application>()
    val file = File(context.filesDir, "diagnostics/diagnostic_logs.jsonl")
    file.parentFile!!.mkdirs()
    android.os.SystemClock.setCurrentTimeMillis(1_800_000_000_000L)
    val expired = DiagnosticLogEntry(45, 1L, "INFO", LogTag.UI, "expired")
    file.writeText(expired.toJsonObject().toString())
    context.getSharedPreferences("medtrace_diagnostic_meta", 0).edit()
      .putLong("last_seq", 44).putLong("last_uploaded_seq", 43).commit()
    DiagnosticLogger.init(context)
    val snapshot = DiagnosticLogger.snapshotFlow.value
    assertEquals(46L, snapshot.lastSeq)
    assertEquals(43L, snapshot.lastUploadedSeq)
    assertTrue(DiagnosticLogger.hasPendingEntries())
    assertEquals(snapshot.recentEntries.map { it.ts }.toString(), listOf(46L), DiagnosticLogger.getPendingEntries().map { it.seq })
    assertEquals(46L, JSONObject(file.readLines().single()).getLong("seq"))
  }

  @Test fun automaticBackupAndLogUploadLeaveFeedbackAndBannersAlone() {
    val cm = app.getSystemService(ConnectivityManager::class.java)
    val caps = ShadowNetworkCapabilities.newInstance()
    shadowOf(caps).addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    shadowOf(cm).setNetworkCapabilities(cm.activeNetwork, caps)
    assertTrue(DiagnosticLogUploader.isNetworkConnected(app))
    val model = SettingsViewModel(app)
    compose.setContent { model.uiState.collectAsState() }
    runBlocking {
      val store = app.container.configStore
      store.updateSyncServerConfig("https://localhost:99999", null, true)
      store.updateLogServerConfig("https://localhost:99999", null, true)
    }
    DiagnosticLogger.info(LogTag.UI, "test")
    compose.waitUntil(5000) {
      shadowOf(Looper.getMainLooper()).idle()
      model.uiState.value.config.logAutoSyncEnabled
    }
    val scope = model.viewModelScope
    val existing = scope.coroutineContext.job.children.toSet()
    model.triggerForegroundCloudSync()
    model.triggerForegroundLogSync()
    compose.waitUntil(5000) {
      shadowOf(Looper.getMainLooper()).idle()
      scope.coroutineContext.job.children.all { it in existing }
    }
    compose.waitForIdle()
    assertNull(model.feedbackMessage.value)
    assertEquals(TestBadgeState.Idle, model.uiState.value.backupState)
    assertEquals(TestBadgeState.Idle, model.uiState.value.logUploadState)
    scope.cancel()
  }
}
