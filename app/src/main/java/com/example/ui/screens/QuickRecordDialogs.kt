package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.ui.platform.testTag
import com.example.data.local.CheckupEnums
import com.example.data.local.CourseType
import com.example.data.local.DateUtils
import com.example.data.local.DrugCatalogEntity
import com.example.data.local.DrugSpecCodec
import com.example.data.local.DrugSpecOption
import com.example.data.local.HospitalHistoryEntity
import com.example.data.local.LinkedMedIds
import com.example.data.local.MedFormType
import com.example.data.local.MedicalDepartments
import com.example.data.local.MedicationEntity
import com.example.data.local.MedicationEnums
import com.example.data.local.MedicationSchedulePlan
import com.example.data.local.QuantityFormatter
import com.example.data.local.ScheduleDoseResolver
import com.example.data.local.ScheduleMode
import com.example.data.local.VitalEnums
import com.example.data.local.VitalType
import com.example.ui.components.CompactDropdownField
import com.example.ui.components.DatePickerTriggerField
import com.example.ui.components.DepartmentPickerField
import com.example.ui.components.DrugCatalogSearchField
import com.example.ui.components.EnumChipRow
import com.example.ui.components.EnumChipsWithInput
import com.example.ui.components.FractionQuickChips
import com.example.ui.components.HospitalAutocompleteField
import com.example.ui.components.WheelTimePickerDialog
import com.example.ui.theme.MedBlue
import com.example.ui.theme.MedBlueBg
import com.example.ui.theme.MedDivider
import com.example.ui.theme.MedGreenDark
import com.example.ui.theme.MedGreenSoft
import com.example.ui.theme.MedRed
import com.example.ui.theme.MedRedSoft
import com.example.ui.theme.MedSurface
import com.example.ui.theme.MedSurfaceMuted
import com.example.ui.theme.MedTextPrimary
import com.example.ui.theme.MedTextSecondary
import com.example.util.AudioNotePlayer
import com.example.util.AudioNoteRecorder
import com.example.util.formatDurationSeconds
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddMedicationDialog(
  drugCatalog: List<DrugCatalogEntity>,
  existingMedications: List<MedicationEntity>,
  onDismiss: () -> Unit,
  onSave: (
    name: String,
    spec: String,
    remaining: Double,
    packSize: Int,
    lowThreshold: Double,
    unit: String,
    formType: String,
    plan: MedicationSchedulePlan,
  ) -> Unit,
  onSaveOneTime: (
    name: String,
    spec: String,
    unit: String,
    formType: String,
    doseAmount: Double,
    takenTimeOfDay: String,
    note: String,
    linkedMedicationId: Long?,
    syncStock: Boolean,
  ) -> Unit,
) {
  var courseType by remember { mutableStateOf(CourseType.LONG_TERM) }
  var name by remember { mutableStateOf("") }
  var spec by remember { mutableStateOf("") }
  var remaining by remember { mutableStateOf("14") }
  var packSize by remember { mutableStateOf("14") }
  var lowThreshold by remember { mutableStateOf("7") }
  var formType by remember { mutableStateOf(MedFormType.TABLET) }
  // 隐式计数单位：完全由剂型或药品词库自动决定，不再提供独立单位框
  var implicitUnit by remember { mutableStateOf(MedicationEnums.defaultUnitFor(MedFormType.TABLET)) }

  // 选中词库药品时自动锁定剂型并提供多规格下拉联动
  var pickedCatalogName by remember { mutableStateOf<String?>(null) }
  var specOptions by remember { mutableStateOf<List<DrugSpecOption>>(emptyList()) }
  var selectedSpecOption by remember { mutableStateOf<DrugSpecOption?>(null) }

  // 一次性服药字段
  var oneTimeDoseText by remember { mutableStateOf("1") }
  var oneTimeTakenTime by remember { mutableStateOf(DateUtils.formatTime(System.currentTimeMillis())) }
  var oneTimeNote by remember { mutableStateOf("") }
  var oneTimeSyncStock by remember { mutableStateOf(true) }
  var showOneTimeWheel by remember { mutableStateOf(false) }

  var schedulePlan by remember {
    mutableStateOf(
      MedicationSchedulePlan(
        courseType = CourseType.LONG_TERM,
        timesOfDay = listOf("08:00"),
        mealNote = "饭后",
        fixedDoseAmount = 1.0,
        endDate = ScheduleDoseResolver.addDaysIso(DateUtils.todayIso(), 6),
      )
    )
  }

  val isFormLockedByCatalog = pickedCatalogName != null && pickedCatalogName == name.trim()
  val matchedInventoryMed =
    remember(name, existingMedications) {
      val clean = name.trim()
      if (clean.isEmpty()) null else existingMedications.firstOrNull { !it.isDeleted && it.name.equals(clean, ignoreCase = true) }
    }

  val parsedRemaining = QuantityFormatter.parseNonNegative(remaining)
  val parsedThreshold = QuantityFormatter.parsePositive(lowThreshold)
  val parsedPack = packSize.toIntOrNull()?.takeIf { it > 0 }
  val parsedOneTimeDose = QuantityFormatter.parsePositive(oneTimeDoseText)

  val effectivePlan =
    remember(schedulePlan, courseType) {
      schedulePlan.copy(
        courseType = if (courseType == CourseType.SHORT_TERM) CourseType.SHORT_TERM else CourseType.LONG_TERM,
        scheduleMode = if (courseType == CourseType.SHORT_TERM) ScheduleMode.DAILY_FIXED else schedulePlan.scheduleMode,
        mealNote = MedicationEnums.normalizeMealNote(schedulePlan.mealNote),
      )
    }

  val canSave =
    when (courseType) {
      CourseType.ONE_TIME -> name.isNotBlank() && parsedOneTimeDose != null && normalizeTimeText(oneTimeTakenTime) != null
      CourseType.SHORT_TERM ->
        name.isNotBlank() && parsedRemaining != null && parsedPack != null && validateSchedulePlan(effectivePlan)
      else ->
        name.isNotBlank() &&
          parsedRemaining != null &&
          parsedThreshold != null &&
          parsedPack != null &&
          validateSchedulePlan(effectivePlan)
    }

  val courseOptions =
    listOf(
      CourseType.ONE_TIME to "一次性（临时服药）",
      CourseType.SHORT_TERM to "短期疗程（固定天数）",
      CourseType.LONG_TERM to "长期用药（慢病规律服药）",
    )

  AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = MedSurface,
    shape = RoundedCornerShape(24.dp),
    title = { Text("新增用药与服药计划", style = MaterialTheme.typography.titleMedium) },
    text = {
      Column(
        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        // 1. 用药疗程等宽下拉枚举（随主滚动区域一起滚动）
        CompactDropdownField(
          label = "用药疗程",
          selectedLabel = courseOptions.firstOrNull { it.first == courseType }?.second ?: "长期用药（慢病规律服药）",
          options = courseOptions.map { it.second },
          onSelect = { idx, _ ->
            val type = courseOptions[idx].first
            courseType = type
            if (type == CourseType.SHORT_TERM && schedulePlan.endDate.isBlank()) {
              schedulePlan =
                schedulePlan.copy(
                  courseType = CourseType.SHORT_TERM,
                  scheduleMode = ScheduleMode.DAILY_FIXED,
                  endDate = ScheduleDoseResolver.addDaysIso(schedulePlan.startDate.ifBlank { DateUtils.todayIso() }, 6),
                )
            } else if (type == CourseType.LONG_TERM) {
              schedulePlan = schedulePlan.copy(courseType = CourseType.LONG_TERM)
            }
          },
          modifier = Modifier.testTag("course_type_dropdown"),
        )

        // 2. 药品名称（拼音/商品名联想搜索）
        DrugCatalogSearchField(
          query = name,
          onQueryChange = { newText ->
            name = newText
            if (pickedCatalogName != null && newText.trim() != pickedCatalogName) {
              pickedCatalogName = null
              specOptions = emptyList()
              selectedSpecOption = null
            }
          },
          catalog = drugCatalog,
          onPickDrug = { drug ->
            name = drug.genericName
            pickedCatalogName = drug.genericName
            val resolvedForm = MedicationEnums.findForm(drug.formType).storedType
            formType = resolvedForm
            implicitUnit =
              drug.unit.trim().takeIf { it.isNotBlank() && it in MedicationEnums.allowedUnitsFor(resolvedForm) }
                ?: MedicationEnums.defaultUnitFor(resolvedForm)
            val parsedSpecs = DrugSpecCodec.parse(drug.specsSpecPackList, drug.specification, drug.packSize)
            specOptions = parsedSpecs
            val firstSpec = parsedSpecs.firstOrNull() ?: DrugSpecOption(drug.specification, drug.packSize)
            selectedSpecOption = firstSpec
            spec = firstSpec.spec
            packSize = firstSpec.packSize.toString()
            remaining = firstSpec.packSize.toString()
            lowThreshold = (firstSpec.packSize / 2).coerceAtLeast(3).toString()
            val initDose = drug.defaultDailyDosage.coerceIn(0.25, 4.0)
            oneTimeDoseText = QuantityFormatter.format(initDose)
            schedulePlan =
              schedulePlan.copy(
                fixedDoseAmount = initDose,
                mealNote = MedicationEnums.normalizeMealNote(drug.defaultMealNote),
              )
          },
        )

        // 3. 药品剂型紧凑下拉框（切换剂型自动联动隐式单位并清理旧默认规格）
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          CompactDropdownField(
            label = if (isFormLockedByCatalog) "药品剂型（词库已锁定）" else "药品剂型",
            selectedLabel = MedicationEnums.labelFor(formType),
            options = MedicationEnums.FORMS.map { it.label },
            locked = isFormLockedByCatalog,
            onSelect = { idx, _ ->
              val chosen = MedicationEnums.FORMS[idx]
              if (chosen.storedType != formType) {
                formType = chosen.storedType
                implicitUnit = MedicationEnums.defaultUnitFor(chosen.storedType)
                // 切换剂型时清理不匹配的旧规格残留
                spec = ""
                specOptions = emptyList()
                selectedSpecOption = null
              }
            },
            modifier = Modifier.weight(1f),
          )
          if (isFormLockedByCatalog) {
            TextButton(onClick = { pickedCatalogName = null }) {
              Text("解锁", style = MaterialTheme.typography.labelMedium, color = MedBlue)
            }
          }
        }

        // 4. 规格字段独占一行（多规格药品自动展示等宽下拉框；否则按剂型显示动态占位提示）
        if (specOptions.size > 1) {
          val activeOpt = selectedSpecOption ?: specOptions.first()
          CompactDropdownField(
            label = "规格（${specOptions.size}种官方规格）",
            selectedLabel = activeOpt.displayLabel(implicitUnit),
            options = specOptions.map { it.displayLabel(implicitUnit) },
            onSelect = { idx, _ ->
              val chosen = specOptions[idx]
              selectedSpecOption = chosen
              spec = chosen.spec
              packSize = chosen.packSize.toString()
              remaining = chosen.packSize.toString()
              lowThreshold = (chosen.packSize / 2).coerceAtLeast(3).toString()
            },
          )
        } else {
          OutlinedTextField(
            value = spec,
            onValueChange = { spec = it },
            label = { Text("规格（选填）") },
            placeholder = { Text(MedicationEnums.specPlaceholderFor(formType)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
          )
        }

        // 5. 按疗程类型动态展示下方表单（所有数量输入框内置隐式单位后缀）
        when (courseType) {
          CourseType.ONE_TIME -> {
            Surface(
              shape = RoundedCornerShape(12.dp),
              color = MedBlueBg,
              modifier = Modifier.fillMaxWidth(),
            ) {
              Text(
                text = "一次性临时服药仅记录本次已服明细，写入今日与时间线，不生成定时闹钟",
                style = MaterialTheme.typography.labelSmall,
                color = MedBlue,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
              )
            }

            OutlinedTextField(
              value = oneTimeDoseText,
              onValueChange = { oneTimeDoseText = filterDecimalInput(it) },
              label = { Text("单次剂量") },
              suffix = { Text(implicitUnit, color = MedTextSecondary) },
              isError = oneTimeDoseText.isNotEmpty() && parsedOneTimeDose == null,
              keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
              singleLine = true,
              modifier = Modifier.fillMaxWidth(),
            )
            FractionQuickChips(
              currentText = oneTimeDoseText,
              onSelect = { oneTimeDoseText = it },
            )

            DatePickerTriggerField(
              label = "服药时间（今日）",
              value = oneTimeTakenTime,
              onClick = { showOneTimeWheel = true },
              modifier = Modifier.testTag("onetime_taken_time_button"),
            )

            OutlinedTextField(
              value = oneTimeNote,
              onValueChange = { oneTimeNote = it },
              label = { Text("备注（选填）") },
              placeholder = { Text("如：发热 38.5℃ 临时退烧") },
              singleLine = true,
              modifier = Modifier.fillMaxWidth(),
            )

            if (matchedInventoryMed != null) {
              Surface(
                shape = RoundedCornerShape(12.dp),
                color = MedGreenSoft,
                border = BorderStroke(1.dp, MedGreenDark.copy(alpha = 0.25f)),
                modifier = Modifier.fillMaxWidth(),
              ) {
                Row(
                  modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Checkbox(
                    checked = oneTimeSyncStock,
                    onCheckedChange = { oneTimeSyncStock = it },
                    colors = CheckboxDefaults.colors(checkedColor = MedGreenDark),
                  )
                  Column(modifier = Modifier.weight(1f)) {
                    Text(
                      text = "同步扣减库存",
                      style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                      color = MedGreenDark,
                    )
                    Text(
                      text = "已匹配药箱「${matchedInventoryMed.name}」，当前余量 ${QuantityFormatter.formatWithUnit(matchedInventoryMed.remainingCount, matchedInventoryMed.unit)}",
                      style = MaterialTheme.typography.labelSmall,
                      color = MedTextSecondary,
                    )
                  }
                }
              }
            }
          }

          CourseType.SHORT_TERM -> {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              OutlinedTextField(
                value = remaining,
                onValueChange = { remaining = filterDecimalInput(it) },
                label = { Text("当前余量") },
                suffix = { Text(implicitUnit, color = MedTextSecondary) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                modifier = Modifier.weight(1f),
              )
              OutlinedTextField(
                value = packSize,
                onValueChange = { packSize = it.filter(Char::isDigit) },
                label = { Text("每盒数量") },
                suffix = { Text(implicitUnit, color = MedTextSecondary) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                modifier = Modifier.weight(1f),
              )
            }

            MedicationScheduleEditorSection(
              plan = effectivePlan,
              unit = implicitUnit,
              onPlanChange = { schedulePlan = it },
              showCourseSwitcher = false,
            )
          }

          else -> {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              OutlinedTextField(
                value = remaining,
                onValueChange = { remaining = filterDecimalInput(it) },
                label = { Text("当前余量") },
                suffix = { Text(implicitUnit, color = MedTextSecondary) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                modifier = Modifier.weight(1f),
              )
              OutlinedTextField(
                value = packSize,
                onValueChange = { packSize = it.filter(Char::isDigit) },
                label = { Text("每盒数量") },
                suffix = { Text(implicitUnit, color = MedTextSecondary) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                modifier = Modifier.weight(1f),
              )
            }

            OutlinedTextField(
              value = lowThreshold,
              onValueChange = { lowThreshold = filterDecimalInput(it) },
              label = { Text("低库存预警阈值") },
              suffix = { Text(implicitUnit, color = MedTextSecondary) },
              isError = lowThreshold.isNotEmpty() && parsedThreshold == null,
              keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
              singleLine = true,
              modifier = Modifier.fillMaxWidth(),
            )

            MedicationScheduleEditorSection(
              plan = effectivePlan,
              unit = implicitUnit,
              onPlanChange = { schedulePlan = it },
              showCourseSwitcher = false,
            )
          }
        }
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("取消", color = MedTextSecondary) }
    },
    confirmButton = {
      Button(
        enabled = canSave,
        onClick = {
          if (courseType == CourseType.ONE_TIME) {
            onSaveOneTime(
              name.trim(),
              spec.trim().ifBlank { "常规规格" },
              implicitUnit,
              formType,
              parsedOneTimeDose ?: 1.0,
              normalizeTimeText(oneTimeTakenTime) ?: DateUtils.formatTime(System.currentTimeMillis()),
              oneTimeNote.trim(),
              matchedInventoryMed?.id,
              matchedInventoryMed != null && oneTimeSyncStock,
            )
          } else {
            val safePack = parsedPack ?: 14
            val safeThreshold =
              if (courseType == CourseType.SHORT_TERM) {
                (safePack / 3.0).coerceAtLeast(1.0)
              } else {
                parsedThreshold ?: 7.0
              }
            onSave(
              name.trim(),
              spec.trim().ifBlank { "常规规格" },
              parsedRemaining ?: 0.0,
              safePack,
              safeThreshold,
              implicitUnit,
              formType,
              effectivePlan,
            )
          }
        },
        colors = ButtonDefaults.buttonColors(containerColor = MedRed),
        modifier = Modifier.testTag("confirm_save_medication_button"),
      ) {
        Text(if (courseType == CourseType.ONE_TIME) "记录已服" else "保存")
      }
    },
  )

  if (showOneTimeWheel) {
    WheelTimePickerDialog(
      title = "选择本次服药时间",
      initialTime = oneTimeTakenTime,
      onDismiss = { showOneTimeWheel = false },
      onConfirm = { picked ->
        oneTimeTakenTime = picked
        showOneTimeWheel = false
      },
    )
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DoctorOrderNoteDialog(
  hospitalHistory: List<HospitalHistoryEntity>,
  medications: List<MedicationEntity>,
  onShowMessage: (String) -> Unit,
  onDismiss: () -> Unit,
  onSave: (
    title: String,
    detail: String,
    hospital: String,
    department: String,
    audioLocalPath: String?,
    audioDurationSec: Int,
    linkedMedicationIds: String,
  ) -> Unit,
) {
  val context = LocalContext.current
  val lifecycleOwner = LocalLifecycleOwner.current

  var title by remember { mutableStateOf("") }
  var hospital by remember { mutableStateOf(hospitalHistory.firstOrNull()?.name ?: "") }
  var selectedDepartment by remember { mutableStateOf(MedicalDepartments.ALL.first()) }
  var customDepartment by remember { mutableStateOf("") }
  var detail by remember { mutableStateOf("") }
  var selectedMedIds by remember { mutableStateOf<Set<Long>>(emptySet()) }

  // Native local audio recording state
  val recorder = remember { AudioNoteRecorder(context) }
  val player = remember { AudioNotePlayer() }
  var isRecording by remember { mutableStateOf(false) }
  var isPlaying by remember { mutableStateOf(false) }
  var elapsedSec by remember { mutableIntStateOf(0) }
  var savedAudioPath by remember { mutableStateOf<String?>(null) }
  var savedDurationSec by remember { mutableIntStateOf(0) }
  var permissionDeniedHint by remember { mutableStateOf(false) }

  // Release MediaRecorder & MediaPlayer immediately when dialog disposes or app goes background
  DisposableEffect(lifecycleOwner) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
        if (isRecording) {
          savedDurationSec = recorder.stopRecordingAndGetDurationSec()
          savedAudioPath = recorder.currentFilePath
          isRecording = false
        }
        if (isPlaying) {
          player.stop()
          isPlaying = false
        }
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose {
      lifecycleOwner.lifecycle.removeObserver(observer)
      recorder.release()
      player.stop()
    }
  }

  LaunchedEffect(isRecording) {
    if (isRecording) {
      elapsedSec = 0
      while (isRecording) {
        delay(1000L)
        elapsedSec += 1
      }
    }
  }

  val micPermissionLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
      if (granted) {
        permissionDeniedHint = false
        val res = recorder.startRecording()
        if (res.isSuccess) {
          isRecording = true
        } else {
          onShowMessage("启动录音失败：${res.exceptionOrNull()?.localizedMessage ?: "未知错误"}")
        }
      } else {
        permissionDeniedHint = true
      }
    }

  val resolvedDepartment =
    if (selectedDepartment == MedicalDepartments.CUSTOM) customDepartment.trim().ifBlank { "其他" }
    else selectedDepartment

  AlertDialog(
    onDismissRequest = {
      if (isRecording) recorder.cancelAndDelete()
      player.stop()
      onDismiss()
    },
    containerColor = MedSurface,
    title = { Text("医嘱与问诊记录") },
    text = {
      Column(
        modifier = Modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Text(
          "用于沉淀医生治疗决策与问诊聊天大意（不创建定时闹钟提醒）。",
          style = MaterialTheme.typography.bodySmall,
          color = MedTextSecondary,
        )
        OutlinedTextField(
          value = title,
          onValueChange = { title = it },
          label = { Text("记录标题（必填）") },
          placeholder = { Text("例如：调整降压与调脂方案") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
        HospitalAutocompleteField(
          value = hospital,
          onValueChange = { hospital = it },
          hospitals = hospitalHistory,
        )
        DepartmentPickerField(
          selectedDepartment = selectedDepartment,
          customDepartment = customDepartment,
          onSelectDepartment = { selectedDepartment = it },
          onCustomDepartmentChange = { customDepartment = it },
        )
        OutlinedTextField(
          value = detail,
          onValueChange = { detail = it },
          label = { Text("医嘱 / 治疗决策 / 问诊大意") },
          minLines = 3,
          modifier = Modifier.fillMaxWidth(),
        )

        if (medications.isNotEmpty()) {
          Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
              text = "关联药品（可选，默认不选，支持多选）",
              style = MaterialTheme.typography.labelMedium,
              color = MedTextSecondary,
            )
            FlowRow(
              horizontalArrangement = Arrangement.spacedBy(6.dp),
              verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              medications.forEach { med ->
                val sel = med.id in selectedMedIds
                val label = if (med.isDeleted) "${med.shortName}（已停用）" else med.shortName
                Surface(
                  onClick = {
                    selectedMedIds = if (sel) selectedMedIds - med.id else selectedMedIds + med.id
                  },
                  shape = RoundedCornerShape(10.dp),
                  color = if (sel) MedRedSoft else MedSurfaceMuted,
                  border = BorderStroke(1.dp, if (sel) MedRed else MedDivider),
                ) {
                  Text(
                    text = if (sel) "✓ $label" else label,
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium),
                    color = if (sel) MedRed else MedTextPrimary,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                  )
                }
              }
            }
          }
        }

        // Native local audio recording card (AAC/m4a -> filesDir/audio_notes/)
        Surface(
          modifier = Modifier.fillMaxWidth(),
          shape = RoundedCornerShape(14.dp),
          color = MedSurfaceMuted,
          border = BorderStroke(1.dp, MedDivider),
        ) {
          Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Text(
                text = "问诊语音备忘（AAC 本地保存）",
                style = MaterialTheme.typography.labelLarge,
                color = MedTextPrimary,
              )
              if (isRecording) {
                Text(
                  text = "录音中 ${formatDurationSeconds(elapsedSec)}",
                  style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                  color = MedRed,
                )
              } else if (savedAudioPath != null) {
                Text(
                  text = formatDurationSeconds(savedDurationSec),
                  style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                  color = MedGreenDark,
                )
              }
            }

            if (permissionDeniedHint) {
              Text(
                "未授予麦克风权限，无法录制语音备忘；仍可直接保存文字记录。",
                style = MaterialTheme.typography.labelSmall,
                color = MedRed,
              )
            }

            Row(
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              if (isRecording) {
                Button(
                  onClick = {
                    savedDurationSec = recorder.stopRecordingAndGetDurationSec()
                    savedAudioPath = recorder.currentFilePath
                    isRecording = false
                  },
                  colors = ButtonDefaults.buttonColors(containerColor = MedRed),
                  shape = RoundedCornerShape(12.dp),
                ) {
                  Icon(Icons.Rounded.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                  Spacer(modifier = Modifier.width(6.dp))
                  Text("停止录音")
                }
              } else {
                Surface(
                  onClick = {
                    if (isPlaying) {
                      player.stop()
                      isPlaying = false
                    }
                    val granted =
                      ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                        PackageManager.PERMISSION_GRANTED
                    if (granted) {
                      val res = recorder.startRecording()
                      if (res.isSuccess) isRecording = true
                      else onShowMessage("启动录音失败")
                    } else {
                      micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    }
                  },
                  shape = RoundedCornerShape(12.dp),
                  color = MedRedSoft,
                ) {
                  Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                  ) {
                    Icon(Icons.Rounded.Mic, contentDescription = null, tint = MedRed, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                      if (savedAudioPath == null) "开始录音" else "重新录音",
                      style = MaterialTheme.typography.labelLarge,
                      color = MedRed,
                    )
                  }
                }
              }

              if (!isRecording && savedAudioPath != null) {
                Surface(
                  onClick = {
                    if (isPlaying) {
                      player.stop()
                      isPlaying = false
                    } else {
                      val path = savedAudioPath ?: return@Surface
                      val res = player.play(path) { isPlaying = false }
                      if (res.isSuccess) isPlaying = true
                      else onShowMessage("播放失败")
                    }
                  },
                  shape = RoundedCornerShape(12.dp),
                  color = MedGreenSoft,
                ) {
                  Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                  ) {
                    Icon(
                      if (isPlaying) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                      contentDescription = null,
                      tint = MedGreenDark,
                      modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                      if (isPlaying) "停止" else "回听",
                      style = MaterialTheme.typography.labelLarge,
                      color = MedGreenDark,
                    )
                  }
                }
                IconButton(
                  onClick = {
                    player.stop()
                    isPlaying = false
                    recorder.cancelAndDelete()
                    savedAudioPath = null
                    savedDurationSec = 0
                  }
                ) {
                  Icon(Icons.Rounded.DeleteOutline, contentDescription = "删除录音", tint = MedTextSecondary)
                }
              }
            }

            if (!isRecording && savedAudioPath != null) {
              Text(
                text = "保存后可在时间线详情页点击「录音转文字」调用 AI 语音转写",
                style = MaterialTheme.typography.labelSmall,
                color = MedBlue,
              )
            }
          }
        }
      }
    },
    dismissButton = {
      TextButton(
        onClick = {
          if (isRecording) recorder.cancelAndDelete()
          player.stop()
          onDismiss()
        }
      ) {
        Text("取消", color = MedTextSecondary)
      }
    },
    confirmButton = {
      Button(
        enabled = title.isNotBlank() && !isRecording,
        onClick = {
          player.stop()
          onSave(
            title.trim(),
            detail.trim(),
            hospital.trim(),
            resolvedDepartment,
            savedAudioPath,
            savedDurationSec,
            LinkedMedIds.format(selectedMedIds),
          )
        },
        colors = ButtonDefaults.buttonColors(containerColor = MedRed),
      ) {
        Text("保存记录")
      }
    },
  )
}

@Composable
fun AddCheckupDialog(
  hospitalHistory: List<HospitalHistoryEntity>,
  onDismiss: () -> Unit,
  onSave: (title: String, hospital: String, location: String, time: String, leadMinutes: Int) -> Unit,
) {
  var title by remember { mutableStateOf("") }
  var hospital by remember { mutableStateOf(hospitalHistory.firstOrNull()?.name ?: "") }
  var location by remember { mutableStateOf("门诊楼 2 层检验科") }
  var time by remember { mutableStateOf("08:30") }
  var leadMinutes by remember { mutableIntStateOf(60) }

  AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = MedSurface,
    title = { Text("新建检查 / 体检计划") },
    text = {
      Column(
        modifier = Modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        EnumChipsWithInput(
          label = "检查项目（必填，快捷选择或自定义）",
          value = title,
          onValueChange = { title = it },
          options = CheckupEnums.PRESET_ITEMS,
          placeholder = "例如：复查肝肾功能",
        )
        HospitalAutocompleteField(
          value = hospital,
          onValueChange = { hospital = it },
          hospitals = hospitalHistory,
        )
        OutlinedTextField(
          value = location,
          onValueChange = { location = it },
          label = { Text("科室 / 地点") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
        EnumChipsWithInput(
          label = "预约时间（HH:mm）",
          value = time,
          onValueChange = { time = it },
          options = CheckupEnums.TIME_PRESETS,
        )
        Text("复查提前提醒时间", style = MaterialTheme.typography.labelMedium, color = MedTextSecondary)
        EnumChipRow(
          options = CheckupEnums.LEAD_TIME_OPTIONS.map { it.first },
          selected = CheckupEnums.leadLabel(leadMinutes),
          onSelect = { picked ->
            leadMinutes = CheckupEnums.LEAD_TIME_OPTIONS.firstOrNull { it.first == picked }?.second ?: 0
          },
        )
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("取消", color = MedTextSecondary) }
    },
    confirmButton = {
      Button(
        enabled = title.isNotBlank(),
        onClick = {
          onSave(title.trim(), hospital.trim(), location.trim(), time.trim().ifBlank { "08:30" }, leadMinutes)
        },
        colors = ButtonDefaults.buttonColors(containerColor = MedRed),
      ) {
        Text("创建")
      }
    },
  )
}

@Composable
fun AddVitalDialog(
  initialBloodPressure: Boolean = true,
  onDismiss: () -> Unit,
  onSave: (type: String, primary: Float, secondary: Float?, heartRate: Int?, scene: String, note: String) -> Unit,
) {
  var isBp by remember { mutableStateOf(initialBloodPressure) }
  var primary by remember { mutableStateOf(if (initialBloodPressure) "128" else "5.8") }
  var secondary by remember { mutableStateOf("80") }
  var heartRate by remember { mutableStateOf("") }
  var scene by remember { mutableStateOf(VitalEnums.SCENES.first()) }
  var note by remember { mutableStateOf("") }

  val pVal = primary.toFloatOrNull()?.takeIf { it > 0f }
  val sVal = if (isBp) secondary.toFloatOrNull()?.takeIf { it > 0f } else null
  val hrVal = heartRate.toIntOrNull()?.takeIf { it > 0 }
  val canSave = pVal != null && (!isBp || sVal != null)

  AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = MedSurface,
    shape = RoundedCornerShape(24.dp),
    title = { Text("记录体征数据", style = MaterialTheme.typography.titleMedium) },
    text = {
      Column(
        modifier = Modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          listOf(true to "血压 (mmHg)", false to "血糖 (mmol/L)").forEach { (flag, label) ->
            val sel = isBp == flag
            Surface(
              onClick = {
                isBp = flag
                primary = if (flag) "128" else "5.8"
              },
              shape = RoundedCornerShape(10.dp),
              color = if (sel) MedRedSoft else MedSurfaceMuted,
              border = BorderStroke(1.dp, if (sel) MedRed else MedDivider),
              modifier = Modifier.weight(1f),
            ) {
              Row(
                modifier = Modifier.padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.Center,
              ) {
                Text(
                  label,
                  style = MaterialTheme.typography.labelMedium.copy(fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium),
                  color = if (sel) MedRed else MedTextPrimary,
                )
              }
            }
          }
        }
        if (isBp) {
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
              value = primary,
              onValueChange = { primary = filterDecimalInput(it) },
              label = { Text("收缩压") },
              keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
              singleLine = true,
              modifier = Modifier.weight(1f),
            )
            OutlinedTextField(
              value = secondary,
              onValueChange = { secondary = filterDecimalInput(it) },
              label = { Text("舒张压") },
              keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
              singleLine = true,
              modifier = Modifier.weight(1f),
            )
          }
          OutlinedTextField(
            value = heartRate,
            onValueChange = { heartRate = it.filter(Char::isDigit).take(3) },
            label = { Text("心率 (bpm，选填)") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
          )
        } else {
          OutlinedTextField(
            value = primary,
            onValueChange = { primary = filterDecimalInput(it) },
            label = { Text("血糖值 (mmol/L)") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
          )
        }
        EnumChipsWithInput(
          label = "测量场景（快捷选择或自定义）",
          value = scene,
          onValueChange = { scene = it },
          options = VitalEnums.SCENES,
        )
        OutlinedTextField(
          value = note,
          onValueChange = { note = it },
          label = { Text("备注（选填）") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
      }
    },
    dismissButton = { TextButton(onClick = onDismiss) { Text("取消", color = MedTextSecondary) } },
    confirmButton = {
      Button(
        enabled = canSave,
        onClick = {
          onSave(
            if (isBp) VitalType.BLOOD_PRESSURE else VitalType.BLOOD_GLUCOSE,
            pVal ?: return@Button,
            sVal,
            hrVal,
            scene.trim().ifBlank { "常规测量" },
            note.trim(),
          )
          onDismiss()
        },
        colors = ButtonDefaults.buttonColors(containerColor = MedRed),
      ) {
        Text("保存")
      }
    },
  )
}

@Composable
fun AddManualVisitDialog(
  hospitalHistory: List<HospitalHistoryEntity>,
  onDismiss: () -> Unit,
  onSave: (hospital: String, department: String, diagnosis: String, advice: String) -> Unit,
) {
  var hospital by remember { mutableStateOf(hospitalHistory.firstOrNull()?.name ?: "") }
  var selectedDepartment by remember { mutableStateOf(MedicalDepartments.ALL.first()) }
  var customDepartment by remember { mutableStateOf("") }
  var diagnosis by remember { mutableStateOf("") }
  var advice by remember { mutableStateOf("") }

  val resolvedDepartment =
    if (selectedDepartment == MedicalDepartments.CUSTOM) customDepartment.trim().ifBlank { "其他" }
    else selectedDepartment

  AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = MedSurface,
    title = { Text("手动补录就诊记录") },
    text = {
      Column(
        modifier = Modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        HospitalAutocompleteField(
          value = hospital,
          onValueChange = { hospital = it },
          hospitals = hospitalHistory,
        )
        DepartmentPickerField(
          selectedDepartment = selectedDepartment,
          customDepartment = customDepartment,
          onSelectDepartment = { selectedDepartment = it },
          onCustomDepartmentChange = { customDepartment = it },
        )
        OutlinedTextField(
          value = diagnosis,
          onValueChange = { diagnosis = it },
          label = { Text("诊断结果（必填）") },
          modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
          value = advice,
          onValueChange = { advice = it },
          label = { Text("医嘱与用药建议") },
          minLines = 2,
          modifier = Modifier.fillMaxWidth(),
        )
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("取消", color = MedTextSecondary) }
    },
    confirmButton = {
      Button(
        enabled = diagnosis.isNotBlank(),
        onClick = { onSave(hospital.trim(), resolvedDepartment, diagnosis.trim(), advice.trim()) },
        colors = ButtonDefaults.buttonColors(containerColor = MedRed),
      ) {
        Text("保存")
      }
    },
  )
}

internal fun filterDecimalInput(raw: String): String {
  val cleaned = raw.filter { it.isDigit() || it == '.' }
  val firstDot = cleaned.indexOf('.')
  return if (firstDot == -1) cleaned
  else cleaned.substring(0, firstDot + 1) + cleaned.substring(firstDot + 1).replace(".", "").take(2)
}
