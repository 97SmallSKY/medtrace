package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import com.example.data.local.CheckupEnums
import com.example.data.local.DrugCatalogEntity
import com.example.data.local.HospitalHistoryEntity
import com.example.data.local.MedFormType
import com.example.data.local.MedicalDepartments
import com.example.data.local.MedicationEnums
import com.example.data.local.QuantityFormatter
import com.example.data.local.VitalEnums
import com.example.data.local.VitalType
import com.example.ui.components.DepartmentPickerField
import com.example.ui.components.DrugCatalogSearchField
import com.example.ui.components.EnumChipRow
import com.example.ui.components.EnumChipsWithInput
import com.example.ui.components.FractionQuickChips
import com.example.ui.components.HospitalAutocompleteField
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

@Composable
fun AddMedicationDialog(
  drugCatalog: List<DrugCatalogEntity>,
  onDismiss: () -> Unit,
  onSave: (
    name: String,
    spec: String,
    remaining: Double,
    packSize: Int,
    lowThreshold: Double,
    dailyDosage: Double,
    doseAmount: Double,
    unit: String,
    timeOfDay: String,
    mealNote: String,
    formType: String,
  ) -> Unit,
) {
  var name by remember { mutableStateOf("") }
  var spec by remember { mutableStateOf("5 mg") }
  var remaining by remember { mutableStateOf("14") }
  var packSize by remember { mutableStateOf("14") }
  var lowThreshold by remember { mutableStateOf("7") }
  var dailyDosage by remember { mutableStateOf("1") }
  var doseAmount by remember { mutableStateOf("1") }
  var unit by remember { mutableStateOf("片") }
  var timeOfDay by remember { mutableStateOf("08:00") }
  var mealNote by remember { mutableStateOf("饭后") }
  var formLabel by remember { mutableStateOf("片剂") }
  var formType by remember { mutableStateOf(MedFormType.TABLET) }

  val parsedDose = QuantityFormatter.parsePositive(doseAmount)
  val parsedDaily = QuantityFormatter.parsePositive(dailyDosage)
  val parsedRemaining = QuantityFormatter.parseNonNegative(remaining)
  val parsedThreshold = QuantityFormatter.parsePositive(lowThreshold)
  val parsedPack = packSize.toIntOrNull()?.takeIf { it > 0 }
  val canSave =
    name.isNotBlank() &&
      parsedDose != null &&
      parsedDaily != null &&
      parsedRemaining != null &&
      parsedThreshold != null &&
      parsedPack != null

  AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = MedSurface,
    title = { Text("新增药品与库存") },
    text = {
      Column(
        modifier = Modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        DrugCatalogSearchField(
          query = name,
          onQueryChange = { name = it },
          catalog = drugCatalog,
          onPickDrug = { drug ->
            name = drug.genericName
            spec = drug.specification
            packSize = drug.packSize.toString()
            remaining = drug.packSize.toString()
            lowThreshold = (drug.packSize / 2).coerceAtLeast(3).toString()
            dailyDosage = QuantityFormatter.format(drug.defaultDailyDosage)
            doseAmount = QuantityFormatter.format(drug.defaultDailyDosage.coerceAtMost(1.0))
            unit = drug.unit
            mealNote = drug.defaultMealNote
            formType = drug.formType
          },
        )

        Text("药品剂型", style = MaterialTheme.typography.labelMedium, color = MedTextSecondary)
        EnumChipRow(
          options = MedicationEnums.FORMS.map { it.label },
          selected = formLabel,
          onSelect = { label ->
            formLabel = label
            MedicationEnums.FORMS.firstOrNull { it.label == label }?.let { formType = it.storedType }
          },
        )

        OutlinedTextField(
          value = spec,
          onValueChange = { spec = it },
          label = { Text("规格") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
        EnumChipsWithInput(
          label = "计量单位（快捷选择或自定义）",
          value = unit,
          onValueChange = { unit = it },
          options = MedicationEnums.UNITS,
        )

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          OutlinedTextField(
            value = remaining,
            onValueChange = { remaining = filterDecimalInput(it) },
            label = { Text("当前余量") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            singleLine = true,
            modifier = Modifier.weight(1f),
          )
          OutlinedTextField(
            value = packSize,
            onValueChange = { packSize = it.filter(Char::isDigit) },
            label = { Text("每盒标准数量") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            singleLine = true,
            modifier = Modifier.weight(1f),
          )
        }

        OutlinedTextField(
          value = doseAmount,
          onValueChange = { doseAmount = filterDecimalInput(it) },
          label = { Text("单次剂量（支持小数，必须 > 0）") },
          isError = doseAmount.isNotEmpty() && parsedDose == null,
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
        FractionQuickChips(
          currentText = doseAmount,
          onSelect = { selected ->
            doseAmount = selected
            dailyDosage = selected
          },
        )

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          OutlinedTextField(
            value = dailyDosage,
            onValueChange = { dailyDosage = filterDecimalInput(it) },
            label = { Text("每日总用量") },
            isError = dailyDosage.isNotEmpty() && parsedDaily == null,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            singleLine = true,
            modifier = Modifier.weight(1f),
          )
          OutlinedTextField(
            value = lowThreshold,
            onValueChange = { lowThreshold = filterDecimalInput(it) },
            label = { Text("预警阈值") },
            isError = lowThreshold.isNotEmpty() && parsedThreshold == null,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            singleLine = true,
            modifier = Modifier.weight(1f),
          )
        }

        EnumChipsWithInput(
          label = "提醒时间（HH:mm）",
          value = timeOfDay,
          onValueChange = { timeOfDay = it },
          options = MedicationEnums.TIME_PRESETS,
          placeholder = "08:00",
        )
        EnumChipsWithInput(
          label = "服药说明（快捷选择或自定义）",
          value = mealNote,
          onValueChange = { mealNote = it },
          options = MedicationEnums.MEAL_NOTES,
        )
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("取消", color = MedTextSecondary) }
    },
    confirmButton = {
      Button(
        enabled = canSave,
        onClick = {
          onSave(
            name.trim(),
            spec.trim().ifBlank { "常规规格" },
            parsedRemaining ?: 0.0,
            parsedPack ?: 14,
            parsedThreshold ?: 7.0,
            parsedDaily ?: 1.0,
            parsedDose ?: 1.0,
            unit.trim().ifBlank { "片" },
            timeOfDay.trim().ifBlank { "08:00" },
            mealNote.trim().ifBlank { "口服" },
            formType,
          )
        },
        colors = ButtonDefaults.buttonColors(containerColor = MedRed),
      ) {
        Text("保存")
      }
    },
  )
}

@Composable
fun DoctorOrderNoteDialog(
  hospitalHistory: List<HospitalHistoryEntity>,
  onShowMessage: (String) -> Unit,
  onDismiss: () -> Unit,
  onSave: (
    title: String,
    detail: String,
    hospital: String,
    department: String,
    audioLocalPath: String?,
    audioDurationSec: Int,
  ) -> Unit,
) {
  val context = LocalContext.current
  val lifecycleOwner = LocalLifecycleOwner.current

  var title by remember { mutableStateOf("") }
  var hospital by remember { mutableStateOf(hospitalHistory.firstOrNull()?.name ?: "") }
  var selectedDepartment by remember { mutableStateOf(MedicalDepartments.ALL.first()) }
  var customDepartment by remember { mutableStateOf("") }
  var detail by remember { mutableStateOf("") }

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
              Surface(
                onClick = {
                  onShowMessage("「录音转文字」将在 Milestone 4 对接自建服务器语音转写接口")
                },
                shape = RoundedCornerShape(10.dp),
                color = MedBlueBg,
                modifier = Modifier.fillMaxWidth(),
              ) {
                Row(
                  modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.Center,
                ) {
                  Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = MedBlue, modifier = Modifier.size(16.dp))
                  Spacer(modifier = Modifier.width(6.dp))
                  Text("录音转文字（预留接口）", style = MaterialTheme.typography.labelMedium, color = MedBlue)
                }
              }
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
