package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.example.data.local.AiAdviceEntity
import com.example.data.local.CheckupEnums
import com.example.data.local.CheckupRecordEntity
import com.example.data.local.CheckupStatus
import com.example.data.local.DateUtils
import com.example.data.local.DoctorOrderEntity
import com.example.data.local.HospitalHistoryEntity
import com.example.data.local.LinkedMedIds
import com.example.data.local.MedStatus
import com.example.data.local.MedicalDepartments
import com.example.data.local.MedicalImageEntity
import com.example.data.local.MedicalVisitEntity
import com.example.data.local.MedicationEntity
import com.example.data.local.MedicationLogEntity
import com.example.data.local.QuantityFormatter
import com.example.ui.components.DepartmentPickerField
import com.example.ui.components.EnumChipRow
import com.example.ui.components.EnumChipsWithInput
import com.example.ui.components.HospitalAutocompleteField
import com.example.ui.theme.MedAmber
import com.example.ui.theme.MedAmberSoft
import com.example.ui.theme.MedBlue
import com.example.ui.theme.MedBlueBg
import com.example.ui.theme.MedBlueSoft
import com.example.ui.theme.MedDivider
import com.example.ui.theme.MedGreen
import com.example.ui.theme.MedGreenDark
import com.example.ui.theme.MedGreenSoft
import com.example.ui.theme.MedNeutralPillBg
import com.example.ui.theme.MedPurple
import com.example.ui.theme.MedPurpleSoft
import com.example.ui.theme.MedRed
import com.example.ui.theme.MedRedSoft
import com.example.ui.theme.MedRedSoftStrong
import com.example.ui.theme.MedSurface
import com.example.ui.theme.MedSurfaceMuted
import com.example.ui.theme.MedTextPrimary
import com.example.ui.theme.MedTextSecondary
import com.example.util.formatDurationSeconds
import java.io.File

@Composable
fun VisitDetailDialog(
  visit: MedicalVisitEntity,
  images: List<MedicalImageEntity>,
  hospitalHistory: List<HospitalHistoryEntity>,
  onSave: (MedicalVisitEntity) -> Unit,
  onDelete: (Long) -> Unit,
  onDismiss: () -> Unit,
) {
  var editing by remember { mutableStateOf(false) }
  var hospital by remember(visit.id) { mutableStateOf(visit.hospital) }
  val initialDept =
    if (visit.department in MedicalDepartments.ALL) visit.department else MedicalDepartments.CUSTOM
  var selectedDept by remember(visit.id) { mutableStateOf(initialDept) }
  var customDept by remember(visit.id) {
    mutableStateOf(if (initialDept == MedicalDepartments.CUSTOM) visit.department else "")
  }
  var diagnosis by remember(visit.id) { mutableStateOf(visit.diagnosis) }
  var advice by remember(visit.id) { mutableStateOf(visit.doctorAdvice) }
  var fullscreenImagePath by remember { mutableStateOf<String?>(null) }
  var showDeleteConfirm by remember { mutableStateOf(false) }

  val resolvedDept =
    if (selectedDept == MedicalDepartments.CUSTOM) customDept.trim().ifBlank { "其他" }
    else selectedDept

  AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = MedSurface,
    shape = RoundedCornerShape(24.dp),
    title = {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Text(if (editing) "编辑就诊记录" else "就诊详情", style = MaterialTheme.typography.titleMedium)
        if (!editing) {
          IconButton(onClick = { showDeleteConfirm = true }) {
            Icon(Icons.Rounded.DeleteOutline, contentDescription = "删除就诊", tint = MedRed)
          }
        }
      }
    },
    text = {
      Column(
        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        if (!editing) {
          Text(
            DateUtils.formatFullDateTime(visit.visitTime),
            style = MaterialTheme.typography.labelMedium,
            color = MedTextSecondary,
          )
          Text(
            "${visit.hospital} · ${visit.department}",
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            color = MedTextPrimary,
          )
          if (visit.isAiExtracted) {
            Surface(shape = RoundedCornerShape(8.dp), color = MedBlueSoft) {
              Row(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
              ) {
                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = MedBlue, modifier = Modifier.size(13.dp))
                Text("AI 识别归档", style = MaterialTheme.typography.labelSmall, color = MedBlue)
              }
            }
          }
          Surface(color = MedSurfaceMuted, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
              Text("诊断结果", style = MaterialTheme.typography.labelSmall, color = MedTextSecondary)
              Text(visit.diagnosis, style = MaterialTheme.typography.bodyMedium, color = MedTextPrimary)
            }
          }
          if (visit.doctorAdvice.isNotBlank()) {
            Surface(color = MedSurfaceMuted, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
              Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("医嘱与建议", style = MaterialTheme.typography.labelSmall, color = MedTextSecondary)
                Text(visit.doctorAdvice, style = MaterialTheme.typography.bodyMedium, color = MedTextPrimary)
              }
            }
          }
          if (images.isNotEmpty()) {
            Text("关联病历图片（点击全屏缩放）", style = MaterialTheme.typography.labelMedium, color = MedTextSecondary)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              items(items = images, key = { it.id }) { img ->
                val f = File(img.localPath)
                if (f.exists()) {
                  AsyncImage(
                    model = f,
                    contentDescription = "病历原图",
                    contentScale = ContentScale.Crop,
                    modifier =
                      Modifier.size(width = 112.dp, height = 88.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { fullscreenImagePath = img.localPath },
                  )
                }
              }
            }
          }
        } else {
          HospitalAutocompleteField(
            value = hospital,
            onValueChange = { hospital = it },
            hospitals = hospitalHistory,
          )
          DepartmentPickerField(
            selectedDepartment = selectedDept,
            customDepartment = customDept,
            onSelectDepartment = { selectedDept = it },
            onCustomDepartmentChange = { customDept = it },
          )
          OutlinedTextField(
            value = diagnosis,
            onValueChange = { diagnosis = it },
            label = { Text("诊断结果") },
            modifier = Modifier.fillMaxWidth(),
          )
          OutlinedTextField(
            value = advice,
            onValueChange = { advice = it },
            label = { Text("医嘱与用药建议") },
            minLines = 3,
            modifier = Modifier.fillMaxWidth(),
          )
        }
      }
    },
    confirmButton = {
      if (editing) {
        Button(
          enabled = diagnosis.isNotBlank(),
          onClick = {
            onSave(
              visit.copy(
                hospital = hospital.trim().ifBlank { "门诊就诊" },
                department = resolvedDept,
                diagnosis = diagnosis.trim(),
                doctorAdvice = advice.trim(),
              )
            )
            editing = false
          },
          colors = ButtonDefaults.buttonColors(containerColor = MedRed, contentColor = MedSurface),
        ) {
          Text("保存")
        }
      } else {
        Button(
          onClick = { editing = true },
          colors = ButtonDefaults.buttonColors(containerColor = MedRed, contentColor = MedSurface),
        ) {
          Text("编辑")
        }
      }
    },
    dismissButton = {
      if (editing) {
        TextButton(onClick = {
          hospital = visit.hospital
          selectedDept = initialDept
          customDept = if (initialDept == MedicalDepartments.CUSTOM) visit.department else ""
          diagnosis = visit.diagnosis
          advice = visit.doctorAdvice
          editing = false
        }) { Text("取消", color = MedTextSecondary) }
      } else {
        TextButton(onClick = onDismiss) { Text("关闭", color = MedTextSecondary) }
      }
    },
  )

  if (showDeleteConfirm) {
    ConfirmDeleteDialog(
      title = "删除该就诊记录？",
      message = "删除后无法恢复，关联的病历图片索引也会移除。",
      onConfirm = {
        showDeleteConfirm = false
        onDelete(visit.id)
        onDismiss()
      },
      onDismiss = { showDeleteConfirm = false },
    )
  }

  fullscreenImagePath?.let { path ->
    FullscreenZoomImageDialog(path = path, onDismiss = { fullscreenImagePath = null })
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DoctorOrderDetailDialog(
  order: DoctorOrderEntity,
  hospitalHistory: List<HospitalHistoryEntity>,
  allMedications: List<MedicationEntity>,
  isPlaying: Boolean,
  isTranscribing: Boolean = false,
  onTogglePlay: () -> Unit,
  onTranscribe: () -> Unit,
  onSave: (DoctorOrderEntity) -> Unit,
  onDelete: (Long) -> Unit,
  onDismiss: () -> Unit,
) {
  var editing by remember { mutableStateOf(false) }
  var title by remember(order.id) { mutableStateOf(order.title) }
  var detail by remember(order.id) { mutableStateOf(order.detail) }
  var transcript by remember(order.id, order.transcriptText) { mutableStateOf(order.transcriptText) }
  var hospital by remember(order.id) { mutableStateOf(order.hospital) }
  var selectedMedIds by remember(order.id, order.linkedMedicationIds) {
    mutableStateOf(LinkedMedIds.parse(order.linkedMedicationIds))
  }
  val initialDept =
    if (order.department in MedicalDepartments.ALL) order.department else MedicalDepartments.CUSTOM
  var selectedDept by remember(order.id) { mutableStateOf(initialDept) }
  var customDept by remember(order.id) {
    mutableStateOf(if (initialDept == MedicalDepartments.CUSTOM) order.department else "")
  }
  var showDeleteConfirm by remember { mutableStateOf(false) }

  val resolvedDept =
    if (selectedDept == MedicalDepartments.CUSTOM) customDept.trim().ifBlank { "其他" }
    else selectedDept

  AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = MedSurface,
    shape = RoundedCornerShape(24.dp),
    title = {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Text(if (editing) "编辑医嘱记录" else "医嘱与问诊详情", style = MaterialTheme.typography.titleMedium)
        if (!editing) {
          IconButton(onClick = { showDeleteConfirm = true }) {
            Icon(Icons.Rounded.DeleteOutline, contentDescription = "删除医嘱", tint = MedRed)
          }
        }
      }
    },
    text = {
      Column(
        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        if (!editing) {
          Text(DateUtils.formatFullDateTime(order.recordedAt), style = MaterialTheme.typography.labelMedium, color = MedTextSecondary)
          Text(order.title, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = MedTextPrimary)
          if (order.hospital.isNotBlank() || order.department.isNotBlank()) {
            Text(
              listOf(order.hospital, order.department).filter { it.isNotBlank() }.joinToString(" · "),
              style = MaterialTheme.typography.bodySmall,
              color = MedTextSecondary,
            )
          }
          val linkedMeds =
            remember(order.linkedMedicationIds, allMedications) {
              val idSet = LinkedMedIds.parse(order.linkedMedicationIds)
              allMedications.filter { it.id in idSet }
            }
          if (linkedMeds.isNotEmpty()) {
            FlowRow(
              horizontalArrangement = Arrangement.spacedBy(6.dp),
              verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              linkedMeds.forEach { med ->
                Surface(shape = RoundedCornerShape(8.dp), color = MedRedSoft) {
                  Text(
                    text = if (med.isDeleted) "药品：${med.shortName}（已停用）" else "药品：${med.shortName}",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MedRed,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                  )
                }
              }
            }
          }
          Surface(color = MedSurfaceMuted, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
            Text(
              order.detail.ifBlank { "暂无文字备注" },
              style = MaterialTheme.typography.bodyMedium,
              color = MedTextPrimary,
              modifier = Modifier.padding(12.dp),
            )
          }
          if (order.audioLocalPath != null) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              Surface(
                onClick = onTogglePlay,
                shape = RoundedCornerShape(12.dp),
                color = if (isPlaying) MedRedSoft else MedGreenSoft,
              ) {
                Row(
                  modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Icon(
                    if (isPlaying) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    tint = if (isPlaying) MedRed else MedGreenDark,
                    modifier = Modifier.size(18.dp),
                  )
                  Spacer(modifier = Modifier.width(6.dp))
                  Text(
                    if (isPlaying) "停止播放" else "播放录音 ${formatDurationSeconds(order.audioDurationSec)}",
                    style = MaterialTheme.typography.labelLarge,
                    color = if (isPlaying) MedRed else MedGreenDark,
                  )
                }
              }
              Surface(
                enabled = !isTranscribing,
                onClick = onTranscribe,
                shape = RoundedCornerShape(12.dp),
                color = MedBlueBg,
              ) {
                Row(
                  modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  if (isTranscribing) {
                    CircularProgressIndicator(
                      modifier = Modifier.size(14.dp),
                      strokeWidth = 2.dp,
                      color = MedBlue,
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("转写中…", style = MaterialTheme.typography.labelLarge, color = MedBlue)
                  } else {
                    Icon(Icons.Rounded.Mic, contentDescription = null, tint = MedBlue, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                      if (order.transcriptText.isNotBlank()) "重新转写" else "录音转文字",
                      style = MaterialTheme.typography.labelLarge,
                      color = MedBlue,
                    )
                  }
                }
              }
            }
          }
          if (order.transcriptText.isNotBlank()) {
            Surface(color = MedBlueBg, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
              Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("转写文字", style = MaterialTheme.typography.labelSmall, color = MedBlue)
                Text(order.transcriptText, style = MaterialTheme.typography.bodySmall, color = MedTextPrimary)
              }
            }
          }
        } else {
          OutlinedTextField(
            value = title,
            onValueChange = { title = it },
            label = { Text("记录标题") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
          )
          HospitalAutocompleteField(
            value = hospital,
            onValueChange = { hospital = it },
            hospitals = hospitalHistory,
          )
          DepartmentPickerField(
            selectedDepartment = selectedDept,
            customDepartment = customDept,
            onSelectDepartment = { selectedDept = it },
            onCustomDepartmentChange = { customDept = it },
          )
          OutlinedTextField(
            value = detail,
            onValueChange = { detail = it },
            label = { Text("医嘱 / 治疗决策 / 问诊大意") },
            minLines = 3,
            modifier = Modifier.fillMaxWidth(),
          )
          if (allMedications.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
              Text("关联药品（可选，支持多选）", style = MaterialTheme.typography.labelMedium, color = MedTextSecondary)
              FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                allMedications.forEach { med ->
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
          if (order.audioLocalPath != null || transcript.isNotBlank()) {
            OutlinedTextField(
              value = transcript,
              onValueChange = { transcript = it },
              label = { Text("录音转写文字（可校对编辑）") },
              minLines = 2,
              modifier = Modifier.fillMaxWidth(),
            )
          }
        }
      }
    },
    confirmButton = {
      if (editing) {
        Button(
          enabled = title.isNotBlank(),
          onClick = {
            onSave(
              order.copy(
                title = title.trim(),
                detail = detail.trim(),
                hospital = hospital.trim(),
                department = resolvedDept,
                transcriptText = transcript.trim(),
                linkedMedicationIds = LinkedMedIds.format(selectedMedIds),
              )
            )
            editing = false
          },
          colors = ButtonDefaults.buttonColors(containerColor = MedRed, contentColor = MedSurface),
        ) {
          Text("保存")
        }
      } else {
        Button(
          onClick = { editing = true },
          colors = ButtonDefaults.buttonColors(containerColor = MedRed, contentColor = MedSurface),
        ) {
          Text("编辑")
        }
      }
    },
    dismissButton = {
      if (editing) {
        TextButton(onClick = {
          title = order.title
          detail = order.detail
          transcript = order.transcriptText
          hospital = order.hospital
          selectedMedIds = LinkedMedIds.parse(order.linkedMedicationIds)
          selectedDept = initialDept
          customDept = if (initialDept == MedicalDepartments.CUSTOM) order.department else ""
          editing = false
        }) { Text("取消", color = MedTextSecondary) }
      } else {
        TextButton(onClick = onDismiss) { Text("关闭", color = MedTextSecondary) }
      }
    },
  )

  if (showDeleteConfirm) {
    ConfirmDeleteDialog(
      title = "删除该医嘱记录？",
      message = "删除后文字记录将从时间线移除。",
      onConfirm = {
        showDeleteConfirm = false
        onDelete(order.id)
        onDismiss()
      },
      onDismiss = { showDeleteConfirm = false },
    )
  }
}

@Composable
fun CheckupDetailEditDialog(
  checkup: CheckupRecordEntity,
  hospitalHistory: List<HospitalHistoryEntity>,
  onSave: (CheckupRecordEntity) -> Unit,
  onDelete: (Long) -> Unit,
  onDismiss: () -> Unit,
) {
  var editing by remember { mutableStateOf(false) }
  var title by remember(checkup.id) { mutableStateOf(checkup.title) }
  var hospital by remember(checkup.id) { mutableStateOf(checkup.hospital) }
  var location by remember(checkup.id) { mutableStateOf(checkup.location) }
  var dateIso by remember(checkup.id) { mutableStateOf(checkup.scheduledDate) }
  var time by remember(checkup.id) { mutableStateOf(checkup.scheduledTime) }
  var status by remember(checkup.id) { mutableStateOf(checkup.status) }
  var leadMinutes by remember(checkup.id) { mutableIntStateOf(checkup.reminderLeadMinutes) }
  var resultSummary by remember(checkup.id) { mutableStateOf(checkup.resultSummary) }
  var showDeleteConfirm by remember { mutableStateOf(false) }

  AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = MedSurface,
    shape = RoundedCornerShape(24.dp),
    title = {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Text(if (editing) "编辑检查 / 体检" else "检查 / 体检详情", style = MaterialTheme.typography.titleMedium)
        if (!editing) {
          IconButton(onClick = { showDeleteConfirm = true }) {
            Icon(Icons.Rounded.DeleteOutline, contentDescription = "删除检查", tint = MedRed)
          }
        }
      }
    },
    text = {
      Column(
        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        if (!editing) {
          val statusText =
            when (checkup.status) {
              CheckupStatus.DONE -> "已完成"
              CheckupStatus.MISSED -> "未完成"
              else -> "待完成"
            }
          val statusBg = if (checkup.status == CheckupStatus.DONE) MedGreenSoft else MedAmberSoft
          val statusFg = if (checkup.status == CheckupStatus.DONE) MedGreenDark else MedAmber
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Surface(shape = RoundedCornerShape(8.dp), color = statusBg) {
              Text(
                statusText,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = statusFg,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
              )
            }
            Text(
              "${checkup.scheduledDate} ${checkup.scheduledTime}",
              style = MaterialTheme.typography.labelMedium,
              color = MedTextSecondary,
            )
          }
          Text(
            checkup.title,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            color = MedTextPrimary,
          )
          Surface(color = MedSurfaceMuted, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
              ReadOnlyDetailRow("医院", checkup.hospital.ifBlank { "未填写" })
              ReadOnlyDetailRow("科室 / 地点", checkup.location.ifBlank { "未填写" })
              ReadOnlyDetailRow("提醒方式", CheckupEnums.leadLabel(checkup.reminderLeadMinutes))
            }
          }
          if (checkup.resultSummary.isNotBlank()) {
            Surface(color = MedBlueBg, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
              Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("检查结果摘要", style = MaterialTheme.typography.labelSmall, color = MedBlue)
                Text(checkup.resultSummary, style = MaterialTheme.typography.bodyMedium, color = MedTextPrimary)
              }
            }
          }
        } else {
          EnumChipsWithInput(
            label = "检查项目",
            value = title,
            onValueChange = { title = it },
            options = CheckupEnums.PRESET_ITEMS,
          )
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
              value = dateIso,
              onValueChange = { dateIso = it },
              label = { Text("日期 (yyyy-MM-dd)") },
              singleLine = true,
              modifier = Modifier.weight(1.2f),
            )
            OutlinedTextField(
              value = time,
              onValueChange = { time = it },
              label = { Text("时间 (HH:mm)") },
              singleLine = true,
              modifier = Modifier.weight(0.9f),
            )
          }
          EnumChipRow(
            options = CheckupEnums.TIME_PRESETS,
            selected = time,
            onSelect = { time = it },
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
          Text("检查状态", style = MaterialTheme.typography.labelMedium, color = MedTextSecondary)
          val statusOptions =
            listOf("待完成" to CheckupStatus.UPCOMING, "已完成" to CheckupStatus.DONE, "未完成" to CheckupStatus.MISSED)
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            statusOptions.forEach { (label, code) ->
              val sel = status == code
              Surface(
                onClick = { status = code },
                shape = RoundedCornerShape(10.dp),
                color = if (sel) MedBlueSoft else MedSurfaceMuted,
                border = BorderStroke(1.dp, if (sel) MedBlue else MedDivider),
              ) {
                Text(
                  label,
                  style = MaterialTheme.typography.labelMedium.copy(fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium),
                  color = if (sel) MedBlue else MedTextPrimary,
                  modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                )
              }
            }
          }
          Text("提前提醒时间", style = MaterialTheme.typography.labelMedium, color = MedTextSecondary)
          EnumChipRow(
            options = CheckupEnums.LEAD_TIME_OPTIONS.map { it.first },
            selected = CheckupEnums.leadLabel(leadMinutes),
            onSelect = { picked ->
              leadMinutes = CheckupEnums.LEAD_TIME_OPTIONS.firstOrNull { it.first == picked }?.second ?: 0
            },
          )
          OutlinedTextField(
            value = resultSummary,
            onValueChange = { resultSummary = it },
            label = { Text("检查结果摘要（选填）") },
            placeholder = { Text("例如：各项指标正常，胆固醇略偏高") },
            minLines = 2,
            modifier = Modifier.fillMaxWidth(),
          )
        }
      }
    },
    confirmButton = {
      if (editing) {
        Button(
          enabled = title.isNotBlank(),
          onClick = {
            onSave(
              checkup.copy(
                title = title.trim(),
                hospital = hospital.trim().ifBlank { "市人民医院" },
                location = location.trim().ifBlank { "门诊部" },
                scheduledDate = dateIso.trim().ifBlank { checkup.scheduledDate },
                scheduledTime = time.trim().ifBlank { "09:00" },
                status = status,
                reminderLeadMinutes = leadMinutes,
                resultSummary = resultSummary.trim(),
              )
            )
            editing = false
          },
          colors = ButtonDefaults.buttonColors(containerColor = MedRed, contentColor = MedSurface),
        ) {
          Text("保存")
        }
      } else {
        Button(
          onClick = { editing = true },
          colors = ButtonDefaults.buttonColors(containerColor = MedRed, contentColor = MedSurface),
        ) {
          Text("编辑")
        }
      }
    },
    dismissButton = {
      if (editing) {
        TextButton(onClick = {
          title = checkup.title
          hospital = checkup.hospital
          location = checkup.location
          dateIso = checkup.scheduledDate
          time = checkup.scheduledTime
          status = checkup.status
          leadMinutes = checkup.reminderLeadMinutes
          resultSummary = checkup.resultSummary
          editing = false
        }) { Text("取消", color = MedTextSecondary) }
      } else {
        TextButton(onClick = onDismiss) { Text("关闭", color = MedTextSecondary) }
      }
    },
  )

  if (showDeleteConfirm) {
    ConfirmDeleteDialog(
      title = "删除该检查计划？",
      message = "对应的本地提醒也会一并取消。",
      onConfirm = {
        showDeleteConfirm = false
        onDelete(checkup.id)
        onDismiss()
      },
      onDismiss = { showDeleteConfirm = false },
    )
  }
}

@Composable
fun MedAggregatedDetailDialog(
  dateIso: String,
  medicationName: String,
  unit: String,
  logs: List<MedicationLogEntity>,
  onUpdateLog: (log: MedicationLogEntity, newStatus: String, actualTime: String?, note: String, syncStock: Boolean) -> Unit,
  onDismiss: () -> Unit,
) {
  var editingLog by remember { mutableStateOf<MedicationLogEntity?>(null) }

  AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = MedSurface,
    shape = RoundedCornerShape(24.dp),
    title = {
      Column {
        Text(medicationName, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
        Text("$dateIso · 单次服药明细（点击修改/补录）", style = MaterialTheme.typography.bodySmall, color = MedTextSecondary)
      }
    },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        logs.sortedBy { it.scheduledTimeOfDay }.forEach { log ->
          val (statusLabel, bg, fg) = statusBadgeStyle(log.status)
          Surface(
            onClick = { editingLog = log },
            shape = RoundedCornerShape(14.dp),
            color = MedSurfaceMuted,
            border = BorderStroke(1.dp, MedDivider),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Row(
              modifier = Modifier.padding(12.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                  "计划 ${log.scheduledTimeOfDay} · ${QuantityFormatter.formatWithUnit(log.doseAmount, unit)}",
                  style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                  color = MedTextPrimary,
                )
                val actualStr = log.actualTakenAt?.let { "实际 ${DateUtils.formatTime(it)}" }.orEmpty()
                val noteStr = log.note.takeIf { it.isNotBlank() }.orEmpty()
                val sub = listOf(actualStr, noteStr).filter { it.isNotBlank() }.joinToString(" · ")
                if (sub.isNotBlank()) {
                  Text(sub, style = MaterialTheme.typography.labelSmall, color = MedTextSecondary)
                }
              }
              Surface(shape = RoundedCornerShape(8.dp), color = bg) {
                Text(
                  statusLabel,
                  style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                  color = fg,
                  modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                )
              }
            }
          }
        }
      }
    },
    confirmButton = {
      Button(
        onClick = onDismiss,
        colors = ButtonDefaults.buttonColors(containerColor = MedRed, contentColor = MedSurface),
      ) {
        Text("关闭")
      }
    },
  )

  editingLog?.let { log ->
    TimelineLogStatusEditDialog(
      log = log,
      unit = unit,
      onSave = { newStatus, actualTime, note, syncStock ->
        onUpdateLog(log, newStatus, actualTime, note, syncStock)
        editingLog = null
      },
      onDismiss = { editingLog = null },
    )
  }
}

@Composable
private fun TimelineLogStatusEditDialog(
  log: MedicationLogEntity,
  unit: String,
  onSave: (newStatus: String, actualTime: String?, note: String, syncStock: Boolean) -> Unit,
  onDismiss: () -> Unit,
) {
  var editing by remember { mutableStateOf(false) }
  var status by remember(log.id, log.status) { mutableStateOf(log.status) }
  var actualTime by remember(log.id, log.actualTakenAt) {
    mutableStateOf(log.actualTakenAt?.let { DateUtils.formatTime(it) } ?: log.scheduledTimeOfDay)
  }
  var note by remember(log.id, log.note) { mutableStateOf(log.note) }
  var syncStock by remember(log.id) { mutableStateOf(true) }

  val statusChoices =
    listOf(
      "已服" to MedStatus.TAKEN,
      "推迟" to MedStatus.DELAYED,
      "跳过" to MedStatus.SKIPPED,
      "漏服" to MedStatus.MISSED,
    )

  AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = MedSurface,
    shape = RoundedCornerShape(24.dp),
    title = { Text(if (editing) "编辑服药记录" else "服药记录详情", style = MaterialTheme.typography.titleMedium) },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (!editing) {
          val (sLabel, sBg, sFg) = statusBadgeStyle(status)
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Surface(shape = RoundedCornerShape(8.dp), color = sBg) {
              Text(
                sLabel,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = sFg,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
              )
            }
            Text(log.scheduledDate, style = MaterialTheme.typography.labelMedium, color = MedTextSecondary)
          }
          Surface(color = MedSurfaceMuted, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
              ReadOnlyDetailRow("药品", log.medicationNameSnapshot)
              ReadOnlyDetailRow("剂量", QuantityFormatter.formatWithUnit(log.doseAmount, unit))
              ReadOnlyDetailRow("计划时间", log.scheduledTimeOfDay)
              if (status == MedStatus.TAKEN || status == MedStatus.DELAYED) {
                ReadOnlyDetailRow("实际时间", actualTime.ifBlank { log.scheduledTimeOfDay })
              }
              if (note.isNotBlank()) {
                ReadOnlyDetailRow("备注", note)
              }
            }
          }
        } else {
          Text(
            "${log.medicationNameSnapshot} · ${QuantityFormatter.formatWithUnit(log.doseAmount, unit)}",
            style = MaterialTheme.typography.bodySmall,
            color = MedTextSecondary,
          )
          Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            statusChoices.forEach { (label, code) ->
              val sel = status == code
              Surface(
                onClick = { status = code },
                shape = RoundedCornerShape(10.dp),
                color = if (sel) MedRedSoft else MedSurfaceMuted,
                border = BorderStroke(1.dp, if (sel) MedRed else MedDivider),
                modifier = Modifier.weight(1f),
              ) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 8.dp)) {
                  Text(
                    label,
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium),
                    color = if (sel) MedRed else MedTextPrimary,
                  )
                }
              }
            }
          }
          if (status == MedStatus.TAKEN || status == MedStatus.DELAYED) {
            OutlinedTextField(
              value = actualTime,
              onValueChange = { actualTime = it },
              label = { Text("实际服药时间（HH:mm）") },
              singleLine = true,
              modifier = Modifier.fillMaxWidth(),
            )
          }
          OutlinedTextField(
            value = note,
            onValueChange = { note = it },
            label = { Text("备注（选填）") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
          )
          Row(
            modifier =
              Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .clickable { syncStock = !syncStock }
                .padding(vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Checkbox(
              checked = syncStock,
              onCheckedChange = { syncStock = it },
              colors = CheckboxDefaults.colors(checkedColor = MedRed),
            )
            Text("同步更新当前药品库存", style = MaterialTheme.typography.bodySmall, color = MedTextPrimary)
          }
        }
      }
    },
    confirmButton = {
      if (editing) {
        Button(
          onClick = {
            onSave(status, actualTime.takeIf { it.isNotBlank() }, note, syncStock)
            editing = false
          },
          colors = ButtonDefaults.buttonColors(containerColor = MedRed, contentColor = MedSurface),
          modifier = Modifier.testTag("timeline_log_save_button"),
        ) {
          Text("保存")
        }
      } else {
        Button(
          onClick = { editing = true },
          colors = ButtonDefaults.buttonColors(containerColor = MedRed, contentColor = MedSurface),
        ) {
          Text("编辑")
        }
      }
    },
    dismissButton = {
      if (editing) {
        TextButton(onClick = {
          status = log.status
          actualTime = log.actualTakenAt?.let { DateUtils.formatTime(it) } ?: log.scheduledTimeOfDay
          note = log.note
          editing = false
        }) { Text("取消", color = MedTextSecondary) }
      } else {
        TextButton(onClick = onDismiss) { Text("关闭", color = MedTextSecondary) }
      }
    },
  )
}

@Composable
private fun FullscreenZoomImageDialog(
  path: String,
  onDismiss: () -> Unit,
) {
  var scale by remember { mutableFloatStateOf(1f) }
  var offsetX by remember { mutableFloatStateOf(0f) }
  var offsetY by remember { mutableFloatStateOf(0f) }

  Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false),
  ) {
    Box(
      modifier =
        Modifier.fillMaxSize()
          .background(Color.Black.copy(alpha = 0.94f))
          .pointerInput(Unit) {
            detectTransformGestures { _, pan, zoom, _ ->
              val nextScale = (scale * zoom).coerceIn(1f, 4f)
              scale = nextScale
              if (nextScale > 1f) {
                offsetX += pan.x
                offsetY += pan.y
              } else {
                offsetX = 0f
                offsetY = 0f
              }
            }
          },
      contentAlignment = Alignment.Center,
    ) {
      AsyncImage(
        model = File(path),
        contentDescription = "病历原图全屏预览",
        contentScale = ContentScale.Fit,
        modifier =
          Modifier.fillMaxSize()
            .graphicsLayer(
              scaleX = scale,
              scaleY = scale,
              translationX = offsetX,
              translationY = offsetY,
            ),
      )
      IconButton(
        onClick = onDismiss,
        modifier =
          Modifier.align(Alignment.TopEnd)
            .padding(20.dp)
            .size(48.dp)
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.5f)),
      ) {
        Icon(Icons.Rounded.Close, contentDescription = "关闭全屏图片", tint = Color.White)
      }
      Surface(
        shape = CircleShape,
        color = Color.Black.copy(alpha = 0.5f),
        modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 28.dp),
      ) {
        Text(
          "双指缩放 / 拖动查看病历原图",
          style = MaterialTheme.typography.labelSmall,
          color = Color.White,
          modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
        )
      }
    }
  }
}

@Composable
private fun ConfirmDeleteDialog(
  title: String,
  message: String,
  onConfirm: () -> Unit,
  onDismiss: () -> Unit,
) {
  AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = MedSurface,
    title = { Text(title, style = MaterialTheme.typography.titleMedium) },
    text = { Text(message, style = MaterialTheme.typography.bodySmall, color = MedTextSecondary) },
    confirmButton = {
      Button(onClick = onConfirm, colors = ButtonDefaults.buttonColors(containerColor = MedRed)) {
        Text("确认删除")
      }
    },
    dismissButton = { TextButton(onClick = onDismiss) { Text("取消", color = MedTextSecondary) } },
  )
}

@Composable
fun AiAdviceDetailDialog(
  advice: AiAdviceEntity,
  onSave: (AiAdviceEntity) -> Unit,
  onDelete: (Long) -> Unit,
  onDismiss: () -> Unit,
) {
  var editing by remember { mutableStateOf(false) }
  var questionSummary by remember(advice.id) { mutableStateOf(advice.questionSummary) }
  var adviceBody by remember(advice.id) { mutableStateOf(advice.adviceBody) }
  var sourceLabel by remember(advice.id) { mutableStateOf(advice.sourceLabel) }
  var showDeleteConfirm by remember { mutableStateOf(false) }

  AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = MedSurface,
    shape = RoundedCornerShape(24.dp),
    title = {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Text(if (editing) "编辑 AI 建议" else "AI 建议详情", style = MaterialTheme.typography.titleMedium)
        if (!editing) {
          IconButton(onClick = { showDeleteConfirm = true }) {
            Icon(Icons.Rounded.DeleteOutline, contentDescription = "删除 AI 建议", tint = MedRed)
          }
        }
      }
    },
    text = {
      Column(
        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        if (!editing) {
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Surface(shape = RoundedCornerShape(8.dp), color = MedPurpleSoft) {
              Text(
                text = advice.sourceLabel.ifBlank { "AI 问诊" },
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = MedPurple,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
              )
            }
            Text(
              text = DateUtils.formatFullDateTime(advice.createdAt),
              style = MaterialTheme.typography.labelSmall,
              color = MedTextSecondary,
            )
          }
          Text(
            text = advice.questionSummary,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            color = MedTextPrimary,
          )
          Surface(color = MedPurpleSoft.copy(alpha = 0.45f), shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
            Text(
              text = advice.adviceBody,
              style = MaterialTheme.typography.bodyMedium,
              color = MedTextPrimary,
              modifier = Modifier.padding(14.dp),
            )
          }
        } else {
          OutlinedTextField(
            value = questionSummary,
            onValueChange = { questionSummary = it },
            label = { Text("问题 / 主题摘要") },
            singleLine = false,
            maxLines = 2,
            modifier = Modifier.fillMaxWidth(),
          )
          OutlinedTextField(
            value = sourceLabel,
            onValueChange = { sourceLabel = it },
            label = { Text("来源标签") },
            placeholder = { Text("例如：AI 问诊 · 近30天总结") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
          )
          OutlinedTextField(
            value = adviceBody,
            onValueChange = { adviceBody = it },
            label = { Text("AI 建议正文") },
            minLines = 5,
            modifier = Modifier.fillMaxWidth(),
          )
        }
      }
    },
    confirmButton = {
      if (editing) {
        Button(
          enabled = questionSummary.isNotBlank() && adviceBody.isNotBlank(),
          onClick = {
            onSave(
              advice.copy(
                questionSummary = questionSummary.trim(),
                adviceBody = adviceBody.trim(),
                sourceLabel = sourceLabel.trim().ifBlank { "AI 问诊" },
              )
            )
            editing = false
          },
          colors = ButtonDefaults.buttonColors(containerColor = MedRed, contentColor = MedSurface),
        ) {
          Text("保存")
        }
      } else {
        Button(
          onClick = { editing = true },
          colors = ButtonDefaults.buttonColors(containerColor = MedRed, contentColor = MedSurface),
        ) {
          Text("编辑")
        }
      }
    },
    dismissButton = {
      if (editing) {
        TextButton(onClick = {
          questionSummary = advice.questionSummary
          adviceBody = advice.adviceBody
          sourceLabel = advice.sourceLabel
          editing = false
        }) { Text("取消", color = MedTextSecondary) }
      } else {
        TextButton(onClick = onDismiss) { Text("关闭", color = MedTextSecondary) }
      }
    },
  )

  if (showDeleteConfirm) {
    ConfirmDeleteDialog(
      title = "删除该 AI 建议记录？",
      message = "删除后将从时间线移除，无法恢复。",
      onConfirm = {
        showDeleteConfirm = false
        onDelete(advice.id)
        onDismiss()
      },
      onDismiss = { showDeleteConfirm = false },
    )
  }
}

@Composable
private fun ReadOnlyDetailRow(label: String, value: String) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.Top,
  ) {
    Text(label, style = MaterialTheme.typography.labelMedium, color = MedTextSecondary)
    Spacer(modifier = Modifier.width(12.dp))
    Text(
      value,
      style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
      color = MedTextPrimary,
    )
  }
}

private fun statusBadgeStyle(status: String): Triple<String, Color, Color> =
  when (status) {
    MedStatus.TAKEN -> Triple("已服", MedGreenSoft, MedGreen)
    MedStatus.DELAYED -> Triple("推迟", MedAmberSoft, MedAmber)
    MedStatus.SKIPPED -> Triple("跳过", MedNeutralPillBg, MedTextSecondary)
    MedStatus.MISSED -> Triple("漏服", MedRedSoftStrong, MedRed)
    else -> Triple("待服", MedBlueSoft, MedBlue)
  }
