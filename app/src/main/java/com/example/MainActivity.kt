package com.example

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.EventAvailable
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Timeline
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.EventAvailable
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Timeline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.config.UrlValidator
import com.example.data.logging.DiagnosticLogger
import com.example.data.logging.LogTag
import com.example.ui.AdherenceSummary
import com.example.ui.AiConsultationViewModel
import com.example.ui.MainViewModel
import com.example.ui.SettingsViewModel
import com.example.ui.screens.AddCheckupDialog
import com.example.ui.screens.AddManualVisitDialog
import com.example.ui.screens.MedicationWizardScreen
import com.example.ui.screens.ReleaseUpdateDialog
import com.example.ui.screens.SavedPlanReminderDialog
import com.example.data.local.MedStatus
import com.example.data.local.MedicationEntity
import com.example.ui.screens.AdherenceReportScreen
import com.example.ui.screens.AiConsultationScreen
import com.example.ui.screens.DoctorOrderNoteDialog
import com.example.ui.screens.MedicationInventoryScreen
import com.example.ui.screens.ProfileSettingsScreen
import com.example.ui.screens.QuickRecordBottomSheet
import com.example.ui.screens.QuickRecordOption
import com.example.ui.screens.TimelineScreen
import com.example.ui.screens.TodayScreen
import com.example.ui.screens.VisitOcrReviewScreen
import com.example.ui.theme.MedBg
import com.example.ui.theme.MedDivider
import com.example.ui.theme.MedRed
import com.example.ui.theme.MedRedSoft
import com.example.ui.theme.MedSurface
import com.example.ui.theme.MedTextSecondary
import com.example.ui.theme.MedTraceTheme

class MainActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    setContent {
      MedTraceTheme {
        MedTraceRootApp()
      }
    }
  }
}

private enum class MainTab(
  val labelRes: Int,
  val selectedIcon: ImageVector,
  val unselectedIcon: ImageVector,
  val testTag: String,
) {
  TODAY(R.string.nav_today, Icons.Rounded.EventAvailable, Icons.Outlined.EventAvailable, "nav_today"),
  TIMELINE(R.string.nav_timeline, Icons.Rounded.Timeline, Icons.Outlined.Timeline, "nav_timeline"),
  AI(R.string.nav_ai, Icons.Rounded.AutoAwesome, Icons.Outlined.AutoAwesome, "nav_ai"),
  PROFILE(R.string.nav_profile, Icons.Rounded.Person, Icons.Outlined.Person, "nav_profile"),
}

private enum class SubScreen {
  NONE,
  INVENTORY,
  MEDICATION_WIZARD,
  ADHERENCE_REPORT,
  OCR_VISIT,
}

@Composable
private fun MedTraceRootApp(
  viewModel: MainViewModel = viewModel(),
  settingsViewModel: SettingsViewModel = viewModel(),
  aiViewModel: AiConsultationViewModel = viewModel(),
) {
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()
  val settingsState by settingsViewModel.uiState.collectAsStateWithLifecycle()
  val showUpdateDialog by settingsViewModel.showUpdateDialog.collectAsStateWithLifecycle()
  val snackbarMessage by viewModel.snackbarMessage.collectAsStateWithLifecycle()
  val settingsFeedback by settingsViewModel.feedbackMessage.collectAsStateWithLifecycle()
  val transcribingOrderId by viewModel.transcribingOrderId.collectAsStateWithLifecycle()
  val snackbarHostState = remember { SnackbarHostState() }

  if (showUpdateDialog) {
    val context = LocalContext.current
    ReleaseUpdateDialog(
      updateState = settingsState.updateState,
      canInstallPackages = settingsState.canInstallPackages,
      onDownloadAndInstall = settingsViewModel::downloadAndInstallApk,
      onInstallReady = { ready -> settingsViewModel.installDownloadedApk(ready.apkFile) },
      onOpenReleasePage = { url ->
        if (UrlValidator.isValidHttpUrl(url)) {
          runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
          }
        }
      },
      onOpenUnknownSources = {
        com.example.data.remote.GitHubUpdater.openUnknownSourcesSettings(context)
      },
      onDismiss = settingsViewModel::dismissUpdateDialog,
    )
  }

  var currentTab by remember { mutableStateOf(MainTab.TODAY) }
  var subScreen by remember { mutableStateOf(SubScreen.NONE) }
  var showQuickRecordSheet by remember { mutableStateOf(false) }
  var showTranscribeUnconfiguredDialog by remember { mutableStateOf(false) }

  var aiContextDaysLimit by remember { mutableStateOf<Int?>(30) }
  var aiContextRangeLabel by remember { mutableStateOf("近 30 天") }
  var aiReportSummary by remember { mutableStateOf<AdherenceSummary?>(null) }

  var wizardOrigin by remember { mutableStateOf(SubScreen.NONE) }
  var editingMedication by remember { mutableStateOf<MedicationEntity?>(null) }
  var startAtPlan by remember { mutableStateOf(false) }
  var initialOneTime by remember { mutableStateOf(false) }
  fun openWizard(med: MedicationEntity? = null, plan: Boolean = false, oneTime: Boolean = false) {
    wizardOrigin = subScreen
    editingMedication = med
    initialOneTime = oneTime
    startAtPlan = plan
    subScreen = SubScreen.MEDICATION_WIZARD
  }
  var showDoctorOrderDialog by remember { mutableStateOf(false) }
  var showAddCheckupDialog by remember { mutableStateOf(false) }
  var showAddVisitDialog by remember { mutableStateOf(false) }

  val lifecycleOwner = LocalLifecycleOwner.current

  // 应用启动或切回前台时，如已开启「自动同步日志」且存在待传日志并联网，静默增量上报一次（不轮询）
  DisposableEffect(lifecycleOwner) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_RESUME) {
        settingsViewModel.refreshReminderPermissions()
        viewModel.refreshMissedOverdueTasks()
      }
      if (event == Lifecycle.Event.ON_START) {
        settingsViewModel.triggerAutoUpdateCheck()
        settingsViewModel.triggerForegroundLogSync()
        settingsViewModel.triggerForegroundCloudSync()
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
  }

  LaunchedEffect(currentTab, subScreen) {
    DiagnosticLogger.info(
      LogTag.UI,
      "页面路由切换: tab=${currentTab.name}, subScreen=${subScreen.name}",
    )
  }

  val checkInUndo by viewModel.checkInUndo.collectAsStateWithLifecycle()
  LaunchedEffect(checkInUndo) {
    checkInUndo?.let { change ->
      val action = if (change.singleOrNull()?.previous?.status == MedStatus.TAKEN) "已取消打卡" else "已标记为已服"
      val stock = if (change.all { it.stockDelta == 0.0 }) "未改动库存" else "已同步更新库存"
      val result = snackbarHostState.showSnackbar(
        "$action（$stock）", actionLabel = "撤销", duration = SnackbarDuration.Short,
      )
      if (result == SnackbarResult.ActionPerformed) viewModel.undoCheckIn(change)
      else viewModel.dismissCheckInUndo()
    }
  }

  LaunchedEffect(snackbarMessage) {
    snackbarMessage?.let { msg ->
      snackbarHostState.showSnackbar(msg)
      viewModel.clearSnackbar()
    }
  }

  LaunchedEffect(settingsFeedback) {
    settingsFeedback?.let { msg ->
      snackbarHostState.showSnackbar(msg)
      settingsViewModel.clearFeedback()
    }
  }

  val reminderPrompt by viewModel.reminderPrompt.collectAsStateWithLifecycle()
  reminderPrompt?.let { SavedPlanReminderDialog(it, viewModel::dismissReminderPrompt) }

  when (subScreen) {
    SubScreen.MEDICATION_WIZARD -> MedicationWizardScreen(
      drugCatalog = uiState.drugCatalog,
      existingMedications = uiState.medications,
      medication = editingMedication,
      schedules = uiState.schedules,
      startAtPlan = startAtPlan,
      initialOneTime = initialOneTime,
      onDismiss = { subScreen = wizardOrigin },
      onSave = { entries, groupName ->
        if (editingMedication == null) {
          viewModel.addMedicationsWithPlan(entries, groupName)
        } else {
          val (med, plan) = entries.single()
          viewModel.updateMedicationWithPlan(med, plan)
        }
        subScreen = wizardOrigin
      },
      onSaveOneTime = { name, spec, unit, form, dose, time, note, id, deduct ->
        viewModel.recordOneTimeMedication(name, spec, unit, form, dose, time, note, id, deduct)
        subScreen = wizardOrigin
      },
    )

    SubScreen.INVENTORY -> {
      BackHandler { subScreen = SubScreen.NONE }
      Scaffold(
        containerColor = MedBg,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
      ) { innerPadding ->
        MedicationInventoryScreen(
          medications = uiState.medications,
          stoppedMedications = uiState.stoppedMedications,
          schedules = uiState.schedules,
          selectedMedicationId = uiState.selectedMedicationId,
          lowStockCount = uiState.lowStockCount,
          onBack = { subScreen = SubScreen.NONE },
          onAddMedicationClick = { openWizard() },
          onSelectMedication = viewModel::selectMedication,
          onRestock = viewModel::restockMedication,
          onUpdateMedication = viewModel::updateMedicationField,
          onSetRestockReminder = viewModel::setRestockReminder,
          onEditMedication = ::openWizard,
          onStopMedicationPlan = viewModel::stopMedicationPlan,
          onReactivateMedicationPlan = viewModel::reactivateMedicationPlan,
          onHardDeleteMedication = viewModel::hardDeleteMedication,
          modifier = Modifier.padding(innerPadding),
        )
      }
    }

    SubScreen.ADHERENCE_REPORT -> {
      BackHandler { subScreen = SubScreen.NONE }
      Scaffold(
        containerColor = MedBg,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
      ) { innerPadding ->
        AdherenceReportScreen(
          uiState = uiState,
          onBack = { subScreen = SubScreen.NONE },
          onAskAiWithReport = { summary ->
            aiReportSummary = summary
            subScreen = SubScreen.NONE
            currentTab = MainTab.AI
            viewModel.showMessage("已携带「${summary.rangeLabel}」依从率 ${summary.formattedRate} 报告跳转 AI 助手")
          },
          onAddVital = viewModel::addVitalRecord,
          onShowMessage = viewModel::showMessage,
          modifier = Modifier.padding(innerPadding),
        )
      }
    }

    SubScreen.OCR_VISIT -> {
      BackHandler { subScreen = SubScreen.NONE }
      Scaffold(
        containerColor = MedBg,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
      ) { innerPadding ->
        VisitOcrReviewScreen(
          config = settingsState.config,
          hospitalHistory = uiState.hospitalHistory,
          onBack = { subScreen = SubScreen.NONE },
          onOpenSettings = {
            subScreen = SubScreen.NONE
            currentTab = MainTab.PROFILE
          },
          onSaveArchive = { visit, images, linkedCheckup ->
            viewModel.saveOcrVisit(visit, images, linkedCheckup) {
              subScreen = SubScreen.NONE
              currentTab = MainTab.TIMELINE
            }
          },
          onShowMessage = viewModel::showMessage,
          modifier = Modifier.padding(innerPadding),
        )
      }
    }

    SubScreen.NONE -> {
      Scaffold(
        containerColor = MedBg,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
          MedTraceBottomBar(
            currentTab = currentTab,
            onTabSelected = { currentTab = it },
          )
        },
      ) { innerPadding ->
        Box(
          modifier =
            Modifier.fillMaxSize()
              .padding(innerPadding)
              .statusBarsPadding()
        ) {
          when (currentTab) {
            MainTab.TODAY ->
              TodayScreen(
                uiState = uiState,
                config = settingsState.config,
                onEditMedication = { openWizard(it, plan = true) },
                onDeleteSingleDayMedicationDose = viewModel::deleteSingleDayMedicationDose,
                onUpdateCheckup = viewModel::updateCheckup,
                onDeleteCheckup = viewModel::deleteCheckup,
                onSelectDate = viewModel::selectDate,
                onGoToToday = viewModel::goToToday,
                onOpenInventory = { subScreen = SubScreen.INVENTORY },
                onOpenQuickRecord = { showQuickRecordSheet = true },
                onConfirmMedicationGroup = viewModel::confirmMedicationGroup,
                onToggleMed = viewModel::toggleMedicationItem,
                onSaveMedStatus = viewModel::saveMedicationLogStatus,
                onToggleCheckup = { viewModel.toggleCheckup(it.checkup) },
              )
            MainTab.TIMELINE ->
              TimelineScreen(
                config = settingsState.config,
                uiState = uiState,
                transcribingOrderId = transcribingOrderId,
                onOpenAdherenceReport = { subScreen = SubScreen.ADHERENCE_REPORT },
                onUpdateVisit = viewModel::updateVisit,
                onDeleteVisit = viewModel::deleteVisit,
                onUpdateDoctorOrder = viewModel::updateDoctorOrder,
                onDeleteDoctorOrder = viewModel::deleteDoctorOrder,
                onTranscribeOrder = { order ->
                  viewModel.transcribeDoctorOrder(
                    order = order,
                    config = settingsState.config,
                    onUnconfigured = { showTranscribeUnconfiguredDialog = true },
                  )
                },
                onUpdateCheckup = viewModel::updateCheckup,
                onDeleteCheckup = viewModel::deleteCheckup,
                onUpdateAiAdvice = viewModel::updateAiAdvice,
                onDeleteAiAdvice = viewModel::deleteAiAdvice,
                onSaveMedLogStatus = viewModel::saveExistingLogStatus,
                onShowMessage = viewModel::showMessage,
              )
            MainTab.AI ->
              AiConsultationScreen(
                uiState = uiState,
                config = settingsState.config,
                aiViewModel = aiViewModel,
                contextDaysLimit = aiContextDaysLimit,
                contextRangeLabel = aiContextRangeLabel,
                reportSummary = aiReportSummary,
                onChangeContextRange = { days, label ->
                  aiContextDaysLimit = days
                  aiContextRangeLabel = label
                },
                onClearReportSummary = { aiReportSummary = null },
                onSavePromptTemplate = settingsViewModel::saveAiPromptTemplate,
                onSaveCustomQuestionTemplate = settingsViewModel::saveCustomQuestionTemplate,
                onDeleteCustomQuestionTemplate = settingsViewModel::deleteCustomQuestionTemplate,
                onResetPromptTemplate = settingsViewModel::resetAiPromptTemplate,
                onSaveAiAdvice = viewModel::saveAiAdviceFromChat,
                onOpenSettings = { currentTab = MainTab.PROFILE },
                onShowMessage = viewModel::showMessage,
              )
            MainTab.PROFILE ->
              ProfileSettingsScreen(
                settingsState = settingsState,
                settingsViewModel = settingsViewModel,
                onShowMessage = viewModel::showMessage,
              )
          }
        }
      }
    }
  }

  if (showQuickRecordSheet) {
    QuickRecordBottomSheet(
      onDismiss = { showQuickRecordSheet = false },
      onSelectOption = { option ->
        showQuickRecordSheet = false
        when (option) {
          QuickRecordOption.ONE_TIME_MED -> openWizard(oneTime = true)
          QuickRecordOption.RECORD_VISIT -> showAddVisitDialog = true
          QuickRecordOption.DOCTOR_ORDER -> showDoctorOrderDialog = true
          QuickRecordOption.CHECKUP_PLAN -> showAddCheckupDialog = true
          QuickRecordOption.MEDICATION_PLAN -> openWizard()
        }
      },
    )
  }

  if (showTranscribeUnconfiguredDialog) {
    AlertDialog(
      onDismissRequest = { showTranscribeUnconfiguredDialog = false },
      containerColor = MedSurface,
      shape = RoundedCornerShape(24.dp),
      title = { Text("尚未配置 AI 服务器接口", style = MaterialTheme.typography.titleMedium) },
      text = {
        Text(
          "医嘱「录音转文字」需要调用你的 OpenAI 兼容语音转写接口（/v1/audio/transcriptions）。请先前往「我的 -> 高级 -> AI 接口配置」完成设置。",
          style = MaterialTheme.typography.bodySmall,
          color = MedTextSecondary,
        )
      },
      confirmButton = {
        Button(
          onClick = {
            showTranscribeUnconfiguredDialog = false
            currentTab = MainTab.PROFILE
          },
          colors = ButtonDefaults.buttonColors(containerColor = MedRed),
        ) {
          Text("去设置")
        }
      },
      dismissButton = {
        TextButton(onClick = { showTranscribeUnconfiguredDialog = false }) {
          Text("取消", color = MedTextSecondary)
        }
      },
    )
  }

  if (showDoctorOrderDialog) {
    DoctorOrderNoteDialog(
      hospitalHistory = uiState.hospitalHistory,
      medications = uiState.allMedications,
      onShowMessage = viewModel::showMessage,
      onDismiss = { showDoctorOrderDialog = false },
      onSave = { title, detail, hospital, department, audioPath, durationSec, linkedMedicationIds ->
        viewModel.addDoctorOrderNote(
          title, detail, hospital, department, audioPath, durationSec, linkedMedicationIds
        )
        showDoctorOrderDialog = false
      },
    )
  }

  if (showAddCheckupDialog) {
    AddCheckupDialog(
      config = settingsState.config,
      initialDate = uiState.selectedDateIso,
      hospitalHistory = uiState.hospitalHistory,
      onDismiss = { showAddCheckupDialog = false },
      onSave = { plan ->
        viewModel.addCheckup(plan)
        showAddCheckupDialog = false
      },
    )
  }

  if (showAddVisitDialog) {
    AddManualVisitDialog(
      onOpenOcr = { showAddVisitDialog = false; subScreen = SubScreen.OCR_VISIT },
      hospitalHistory = uiState.hospitalHistory,
      onDismiss = { showAddVisitDialog = false },
      onSave = { hospital, department, diagnosis, advice ->
        viewModel.addManualVisit(hospital, department, diagnosis, advice)
        showAddVisitDialog = false
      },
    )
  }
}

@Composable
private fun MedTraceBottomBar(
  currentTab: MainTab,
  onTabSelected: (MainTab) -> Unit,
) {
  Surface(
    color = MedSurface,
    shadowElevation = 4.dp,
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars)) {
      HorizontalDivider(color = MedDivider.copy(alpha = 0.6f))
      Row(
        modifier = Modifier.fillMaxWidth().height(68.dp).padding(horizontal = 8.dp),
        horizontalArrangement = Arrangement.SpaceAround,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        MainTab.entries.forEach { tab ->
          val selected = tab == currentTab
          Column(
            modifier =
              Modifier.weight(1f)
                .height(60.dp)
                .clickable(
                  interactionSource = remember { MutableInteractionSource() },
                  indication = null,
                  onClick = { onTabSelected(tab) },
                )
                .testTag(tab.testTag),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
          ) {
            Box(
              modifier =
                Modifier.width(62.dp)
                  .height(32.dp)
                  .clip(RoundedCornerShape(16.dp))
                  .background(if (selected) MedRedSoft else MedSurface),
              contentAlignment = Alignment.Center,
            ) {
              Icon(
                imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                contentDescription = stringResource(tab.labelRes),
                tint = if (selected) MedRed else MedTextSecondary,
                modifier = Modifier.size(23.dp),
              )
            }
            Text(
              text = stringResource(tab.labelRes),
              style =
                MaterialTheme.typography.labelSmall.copy(
                  fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                ),
              color = if (selected) MedRed else MedTextSecondary,
              modifier = Modifier.padding(top = 2.dp),
            )
          }
        }
      }
    }
  }
}
