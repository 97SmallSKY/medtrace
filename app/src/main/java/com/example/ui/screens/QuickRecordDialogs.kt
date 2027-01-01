package com.example.ui.screens

import android.Manifest
import android.content.ClipboardManager
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.data.config.AppConfig
import com.example.data.local.AppointmentType
import com.example.data.local.CheckupEnums
import com.example.data.local.CheckupRecordEntity
import com.example.data.local.DateUtils
import com.example.data.local.FormPresets
import com.example.data.local.HospitalHistoryEntity
import com.example.data.local.LinkedMedIds
import com.example.data.local.MedicalDepartments
import com.example.data.local.MedicationEntity
import com.example.data.local.RegistrationSmsParser
import com.example.data.local.VitalEnums
import com.example.data.local.VitalType
import com.example.ui.components.CompactDropdownField
import com.example.ui.components.DatePickerTriggerField
import com.example.ui.components.DepartmentPickerField
import com.example.ui.components.EditableDropdownField
import com.example.ui.components.HospitalAutocompleteField
import com.example.ui.components.asOptions
import com.example.ui.theme.MedBlue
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
        EditableDropdownField("医嘱标题", title, FormPresets.orderTitles.asOptions(), { title = it })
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
          LinkedMedicationDropdown(medications, selectedMedIds) { selectedMedIds = it }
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
  initialDate: String,
  config: AppConfig,
  onDismiss: () -> Unit,
  onSave: (CheckupRecordEntity) -> Unit,
) {
  var draft by remember {
    val recent = hospitalHistory.firstOrNull()
    mutableStateOf(CheckupRecordEntity(
      title = "", hospital = recent?.name.orEmpty(), location = "",
      hospitalAddress = recent?.address.orEmpty(), hospitalLat = recent?.latitude, hospitalLon = recent?.longitude,
      scheduledDate = initialDate, scheduledTime = "08:30", scheduledAt = 0L, reminderLeadMinutes = 60,
    ))
  }
  val context = LocalContext.current
  var sms by remember { mutableStateOf("") }
  var notice by remember { mutableStateOf("") }
  val time = normalizeTimeText(draft.scheduledTime)
  AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = MedSurface,
    title = { Text("新建就医 / 检查计划") },
    text = {
      Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(
          value = sms, onValueChange = { sms = it; notice = "" },
          label = { Text("粘贴挂号短信（仅在本机解析）") },
          modifier = Modifier.fillMaxWidth(), maxLines = 3,
        )
        TextButton(onClick = {
          val message = sms.ifBlank {
            context.getSystemService(ClipboardManager::class.java)?.primaryClip
              ?.getItemAt(0)?.text?.toString().orEmpty()
          }
          val parsed = RegistrationSmsParser.parse(message)
          if (parsed == null) {
            notice = "未识别到完整预约信息，请手动填写"
          } else {
            val recent = hospitalHistory.find { it.name == parsed.hospital }
            draft = draft.copy(
              appointmentType = parsed.appointmentType, title = parsed.title, hospital = parsed.hospital,
              hospitalAddress = recent?.address.orEmpty(), hospitalLat = recent?.latitude, hospitalLon = recent?.longitude,
              location = parsed.department, scheduledDate = parsed.date, scheduledTime = parsed.time,
              resultSummary = parsed.note,
            )
            sms = ""
            notice = "已填入，请核对医院、科室和时间"
          }
        }) { Text(if (sms.isBlank()) "粘贴并填入" else "一键填入") }
        if (notice.isNotEmpty()) Text(notice, style = MaterialTheme.typography.bodySmall)
        AppointmentFields(draft, hospitalHistory, config) { draft = it }
      }
    },
    dismissButton = { TextButton(onClick = onDismiss) { Text("取消", color = MedTextSecondary) } },
    confirmButton = {
      Button(
        enabled = draft.title.isNotBlank() && time != null,
        onClick = { onSave(draft.copy(scheduledTime = time!!, scheduledAt = DateUtils.epochForIsoAndTime(draft.scheduledDate, time))) },
        colors = ButtonDefaults.buttonColors(containerColor = MedRed),
      ) { Text("创建") }
    },
  )
}

@Composable
internal fun AppointmentFields(
  draft: CheckupRecordEntity,
  hospitalHistory: List<HospitalHistoryEntity>,
  config: AppConfig,
  update: (CheckupRecordEntity) -> Unit,
) {
  val type = draft.appointmentType
  CompactDropdownField("就医类型", AppointmentType.labels[type].orEmpty(), AppointmentType.labels.values.toList(),
    { index, _ -> update(draft.copy(appointmentType = AppointmentType.labels.keys.elementAt(index))) })
  EditableDropdownField("预约项目", draft.title, CheckupEnums.presetItemsFor(type).asOptions(),
    { update(draft.copy(title = it)) })
  HospitalAutocompleteField(
    value = draft.hospital, hospitals = hospitalHistory, config = config, selectedAddress = draft.hospitalAddress,
    onValueChange = { update(draft.copy(hospital = it, hospitalAddress = "", hospitalLat = null, hospitalLon = null)) },
    onPickPlace = { name, address, lat, lon ->
      update(draft.copy(hospital = name, hospitalAddress = address, hospitalLat = lat, hospitalLon = lon))
    },
  )
  EditableDropdownField("科室 / 地点", draft.location, CheckupEnums.locationsFor(type).asOptions(),
    { update(draft.copy(location = it)) })
  RecordDateTimeRow("预约日期", draft.scheduledDate, { update(draft.copy(scheduledDate = it)) },
    draft.scheduledTime, { update(draft.copy(scheduledTime = it)) })
  val options = CheckupEnums.LEAD_TIME_OPTIONS + ("不提醒" to -1)
  CompactDropdownField("提前提醒", if (draft.reminderEnabled) CheckupEnums.leadLabel(draft.reminderLeadMinutes) else "不提醒",
    options.map { it.first }, { i, _ ->
      val minutes = options[i].second
      update(draft.copy(reminderEnabled = minutes >= 0, reminderLeadMinutes = minutes.coerceAtLeast(0)))
    })
  OutlinedTextField(value = draft.resultSummary, onValueChange = { update(draft.copy(resultSummary = it)) },
    label = { Text("备注 / 结果摘要（选填）") }, modifier = Modifier.fillMaxWidth(), minLines = 2)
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
        val types = listOf("血压 (mmHg)", "血糖 (mmol/L)")
        CompactDropdownField("体征类型", types[if (isBp) 0 else 1], types, { i, _ ->
          if (isBp != (i == 0)) {
            isBp = i == 0
            primary = if (isBp) "128" else "5.8"
          }
        })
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
        EditableDropdownField("测量场景", scene, VitalEnums.SCENES.asOptions(), { scene = it })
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
  onOpenOcr: () -> Unit,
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
    title = { Text("拍照或手动记就诊") },
    text = {
      Column(
        modifier = Modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Button(onClick = onOpenOcr, modifier = Modifier.fillMaxWidth().testTag("visit_dialog_open_ocr")) {
          Text("拍照识别病历（OCR）")
        }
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun RecordDateTimeRow(
  label: String,
  date: String,
  onDateChange: (String) -> Unit,
  time: String,
  onTimeChange: (String) -> Unit,
) {
  var showCalendar by remember { mutableStateOf(false) }
  Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    DatePickerTriggerField(label, date, { showCalendar = true }, Modifier.weight(1.2f))
    EditableDropdownField("时间", time, CheckupEnums.TIME_PRESETS.asOptions(), onTimeChange,
      Modifier.weight(1f), isError = normalizeTimeText(time) == null)
  }
  if (showCalendar) {
    val state = rememberDatePickerState(initialSelectedDateMillis = isoToUtcPickerMillis(date))
    DatePickerDialog(
      onDismissRequest = { showCalendar = false },
      confirmButton = {
        TextButton(onClick = {
          state.selectedDateMillis?.let { onDateChange(utcPickerMillisToIso(it)) }
          showCalendar = false
        }) { Text("确定") }
      },
      dismissButton = { TextButton(onClick = { showCalendar = false }) { Text("取消") } },
    ) { DatePicker(state) }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LinkedMedicationDropdown(
  medications: List<MedicationEntity>,
  selectedIds: Set<Long>,
  onChange: (Set<Long>) -> Unit,
) {
  var expanded by remember { mutableStateOf(false) }
  ExposedDropdownMenuBox(expanded, { expanded = it }) {
    OutlinedTextField(
      value = medications.filter { it.id in selectedIds }.joinToString("、") { it.shortName },
      onValueChange = {},
      label = { Text("关联药品（可多选）") },
      readOnly = true,
      singleLine = true,
      trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
      modifier = Modifier.fillMaxWidth().menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable),
    )
    ExposedDropdownMenu(expanded, { expanded = false }, modifier = Modifier.heightIn(max = 220.dp)) {
      medications.forEach { med ->
        val selected = med.id in selectedIds
        DropdownMenuItem(
          text = { Text(med.name + " " + med.specification + if (med.isDeleted) "（停用）" else "") },
          leadingIcon = { Checkbox(selected, null) },
          onClick = { onChange(if (selected) selectedIds - med.id else selectedIds + med.id) },
        )
      }
    }
  }
}
