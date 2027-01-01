package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Medication
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.FormPresets
import com.example.data.local.MedicationEntity
import com.example.data.local.MedicationScheduleEntity
import com.example.data.local.QuantityFormatter
import com.example.data.local.ScheduleDoseResolver
import com.example.ui.components.CompactDropdownField
import com.example.ui.components.DropdownOption
import com.example.ui.components.EditableDropdownField
import com.example.ui.components.asLabeledOptions
import com.example.ui.components.asOptions
import com.example.ui.theme.MedBg
import com.example.ui.theme.MedDivider
import com.example.ui.theme.MedEmptySlot
import com.example.ui.theme.MedEmptySlotBg
import com.example.ui.theme.MedGreen
import com.example.ui.theme.MedGreenDark
import com.example.ui.theme.MedGreenSoft
import com.example.ui.theme.MedRed
import com.example.ui.theme.MedRedSoft
import com.example.ui.theme.MedRedSoftStrong
import com.example.ui.theme.MedSurface
import com.example.ui.theme.MedSurfaceMuted
import com.example.ui.theme.MedTextPrimary
import com.example.ui.theme.MedTextSecondary
import kotlin.math.ceil

private enum class MedEditField(val title: String, val hint: String, val allowZero: Boolean) {
  REMAINING("修改当前剩余", "支持小数（如 5.5 片）", true),
  THRESHOLD("修改低库存提醒阈值", "低于此数量时显示红色预警（需 > 0）", false),
  DAILY_DOSAGE("修改每日用量", "支持半片/四分之一片（如 0.5、0.25）", false),
}

@Composable
fun MedicationInventoryScreen(
  medications: List<MedicationEntity>,
  stoppedMedications: List<MedicationEntity>,
  schedules: List<MedicationScheduleEntity>,
  selectedMedicationId: Long?,
  lowStockCount: Int,
  onBack: () -> Unit,
  onAddMedicationClick: () -> Unit,
  onSelectMedication: (Long) -> Unit,
  onRestock: (MedicationEntity, Double, String?) -> Unit,
  onUpdateMedication: (MedicationEntity, String) -> Unit,
  onSetRestockReminder: (Long, Boolean, String) -> Unit,
  onEditMedication: (MedicationEntity, Boolean) -> Unit,
  onStopMedicationPlan: (Long) -> Unit,
  onReactivateMedicationPlan: (Long) -> Unit,
  onHardDeleteMedication: (Long, Boolean) -> Unit,
  modifier: Modifier = Modifier,
) {
  val primaryMed by
    remember(medications, selectedMedicationId) {
      derivedStateOf {
        medications.firstOrNull { it.id == selectedMedicationId } ?: medications.firstOrNull()
      }
    }
  val otherMeds by
    remember(medications, primaryMed) {
      derivedStateOf { medications.filter { it.id != primaryMed?.id } }
    }

  var editingField by remember { mutableStateOf<Pair<MedicationEntity, MedEditField>?>(null) }
  var restockTarget by remember { mutableStateOf<MedicationEntity?>(null) }
  var stopConfirmTarget by remember { mutableStateOf<MedicationEntity?>(null) }
  var deleteConfirmTarget by remember { mutableStateOf<MedicationEntity?>(null) }
  var showStopped by remember { mutableStateOf(false) }

  Column(modifier = modifier.fillMaxSize().background(MedBg).statusBarsPadding()) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack, modifier = Modifier.testTag("inventory_back_button")) {
          Icon(
            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
            contentDescription = stringResource(R.string.cd_back),
            tint = MedTextPrimary,
          )
        }
        Text(
          text = stringResource(R.string.title_medication_inventory),
          style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
          color = MedTextPrimary,
        )
      }
      IconButton(
        onClick = onAddMedicationClick,
        modifier = Modifier.testTag("inventory_add_button"),
      ) {
        Icon(
          imageVector = Icons.Rounded.Add,
          contentDescription = stringResource(R.string.cd_add_medication),
          tint = MedTextPrimary,
          modifier = Modifier.size(26.dp),
        )
      }
    }

    LazyColumn(
      modifier = Modifier.fillMaxSize(),
      contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 32.dp),
      verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
      item(key = "alert_banner", contentType = "alert_banner") {
        val hasAlert = lowStockCount > 0
        Surface(
          modifier = Modifier.fillMaxWidth(),
          shape = RoundedCornerShape(16.dp),
          color = if (hasAlert) MedRedSoft else MedGreenSoft,
        ) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Icon(
              imageVector = Icons.Rounded.WarningAmber,
              contentDescription = null,
              tint = if (hasAlert) MedRed else MedGreenDark,
              modifier = Modifier.size(20.dp),
            )
            Text(
              text =
                if (hasAlert) "$lowStockCount 种药品余量不足，建议 3 天内续方补药"
                else "全部在服药品余量充足",
              style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
              color = if (hasAlert) MedRed else MedGreenDark,
            )
          }
        }
      }

      val hero = primaryMed
      if (hero == null) {
        item(key = "empty_meds", contentType = "empty") {
          Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(22.dp),
            color = MedSurface,
          ) {
            Column(
              modifier = Modifier.padding(24.dp),
              horizontalAlignment = Alignment.CenterHorizontally,
              verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              Text("暂无在服药品", style = MaterialTheme.typography.titleMedium, color = MedTextPrimary)
              Text("点击右上角「+」搜索常见药品词库并添加", style = MaterialTheme.typography.bodySmall, color = MedTextSecondary)
            }
          }
        }
      } else {
        item(key = "hero_${hero.id}", contentType = "hero_card") {
          val heroSchedules = remember(schedules, hero.id) { schedules.filter { it.medicationId == hero.id } }
          FeaturedMedicationCard(
            medication = hero,
            scheduleSummary = ScheduleDoseResolver.summarizeMedicationSchedules(heroSchedules, hero.unit),
            isCourseEnded = ScheduleDoseResolver.isCourseEnded(heroSchedules),
            onEditRemaining = { editingField = hero to MedEditField.REMAINING },
            onEditThreshold = { editingField = hero to MedEditField.THRESHOLD },
            onEditDailyDosage = { editingField = hero to MedEditField.DAILY_DOSAGE },
            onEditSchedulePlan = { onEditMedication(hero, true) },
            onEditMedication = { onEditMedication(hero, false) },
            onToggleReminder = { enabled ->
              onUpdateMedication(
                hero.copy(reminderEnabled = enabled),
                "${if (enabled) "已开启" else "已关闭"} ${hero.shortName} 服药提醒",
              )
            },
            onToggleRestockReminder = { enabled ->
              onSetRestockReminder(
                hero.id, enabled,
                "${if (enabled) "已开启" else "已关闭"} ${hero.shortName} 低库存通知",
              )
            },
            onRestockClick = { restockTarget = hero },
            onStopClick = { stopConfirmTarget = hero },
            onDeleteClick = { deleteConfirmTarget = hero },
          )
        }
      }

      if (otherMeds.isNotEmpty()) {
        item(key = "other_header", contentType = "section_header") {
          Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              text = stringResource(R.string.label_other_medications),
              style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
              color = MedTextPrimary,
            )
            Text(
              text = "共 ${otherMeds.size} 种",
              style = MaterialTheme.typography.bodySmall,
              color = MedTextSecondary,
            )
          }
        }

        items(items = otherMeds, key = { it.id }, contentType = { "other_med_card" }) { med ->
          val medSchedules = remember(schedules, med.id) { schedules.filter { it.medicationId == med.id } }
          OtherMedicationCard(
            medication = med,
            isCourseEnded = ScheduleDoseResolver.isCourseEnded(medSchedules),
            onSelect = { onSelectMedication(med.id) },
            onPlusOneBox = {
              onRestock(
                med,
                med.packSize.toDouble(),
                "${med.shortName} 已补货 1 盒（+${med.packSize} ${med.unit}）",
              )
            },
          )
        }
      }

      if (stoppedMedications.isNotEmpty()) {
        item(key = "stopped_header") {
          Row(
            modifier = Modifier.fillMaxWidth().clickable { showStopped = !showStopped }.padding(vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text("已停用药品 (${stoppedMedications.size})", style = MaterialTheme.typography.titleMedium, color = MedTextPrimary)
            Icon(
              if (showStopped) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
              contentDescription = if (showStopped) "收起" else "展开",
            )
          }
        }
        if (showStopped) {
          items(stoppedMedications, key = { "stopped_${it.id}" }) { med ->
            Surface(shape = RoundedCornerShape(16.dp), color = MedSurface, modifier = Modifier.fillMaxWidth()) {
              Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                Text(med.name, style = MaterialTheme.typography.titleMedium, color = MedTextPrimary)
                Text(med.specification, style = MaterialTheme.typography.bodySmall, color = MedTextSecondary)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                  TextButton(onClick = { onReactivateMedicationPlan(med.id) }) { Text("重新启用", color = MedGreenDark) }
                  TextButton(onClick = { deleteConfirmTarget = med }) { Text("彻底删除", color = MedRed) }
                }
              }
            }
          }
        }
      }
    }
  }

  editingField?.let { (med, field) ->
    EditDecimalValueDialog(
      title = field.title,
      hint = field.hint,
      options = when (field) {
        MedEditField.REMAINING -> FormPresets.remaining(med.packSize)
        MedEditField.THRESHOLD -> FormPresets.thresholds(med.dailyDosage)
        MedEditField.DAILY_DOSAGE -> FormPresets.doses(med.unit)
      }.asLabeledOptions(),
      initialValue =
        when (field) {
          MedEditField.REMAINING -> med.remainingCount
          MedEditField.THRESHOLD -> med.lowStockThreshold
          MedEditField.DAILY_DOSAGE -> med.dailyDosage
        },
      unit = med.unit,
      allowZero = field.allowZero,
      onDismiss = { editingField = null },
      onSave = { value ->
        val updated =
          when (field) {
            MedEditField.REMAINING -> med.copy(remainingCount = value)
            MedEditField.THRESHOLD -> med.copy(lowStockThreshold = value)
            MedEditField.DAILY_DOSAGE -> med.copy(dailyDosage = value)
          }
        onUpdateMedication(updated, "已更新${field.title.removePrefix("修改")}")
        editingField = null
      },
    )
  }

  restockTarget?.let { med ->
    RestockDialog(
      medication = med,
      onDismiss = { restockTarget = null },
      onConfirm = { addCount, hint ->
        onRestock(med, addCount, hint)
        restockTarget = null
      },
    )
  }

  stopConfirmTarget?.let { med ->
    AlertDialog(
      onDismissRequest = { stopConfirmTarget = null },
      containerColor = MedSurface,
      title = { Text("停用「${med.name}」的服药计划？") },
      text = {
        Text(
          "停用后不再提醒服药，历史打卡记录完整保留，可随时在「已停用药品」中重新启用。",
          style = MaterialTheme.typography.bodyMedium,
          color = MedTextSecondary,
        )
      },
      dismissButton = {
        TextButton(onClick = { stopConfirmTarget = null }) {
          Text("取消", color = MedTextSecondary)
        }
      },
      confirmButton = {
        Button(
          onClick = {
            onStopMedicationPlan(med.id)
            stopConfirmTarget = null
          },
          colors = ButtonDefaults.buttonColors(containerColor = MedRed),
        ) {
          Text("确认停用")
        }
      },
    )
  }

  deleteConfirmTarget?.let { med ->
    var deleteHistoryLogs by remember(med.id) { mutableStateOf(true) }
    AlertDialog(
      onDismissRequest = { deleteConfirmTarget = null },
      containerColor = MedSurface,
      title = { Text("彻底删除「${med.name}」？") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
          Text("删除后该药品及其服药计划将无法恢复。")
          Row(
            modifier = Modifier
              .toggleable(deleteHistoryLogs, role = Role.Checkbox) { deleteHistoryLogs = it }
              .padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Checkbox(checked = deleteHistoryLogs, onCheckedChange = null)
            Spacer(Modifier.width(8.dp))
            Text("同时删除该药品的历史服药打卡记录")
          }
        }
      },
      dismissButton = { TextButton(onClick = { deleteConfirmTarget = null }) { Text("取消") } },
      confirmButton = {
        Button(
          onClick = {
            onHardDeleteMedication(med.id, deleteHistoryLogs)
            deleteConfirmTarget = null
          },
          colors = ButtonDefaults.buttonColors(containerColor = MedRed),
        ) { Text("确认删除") }
      },
    )
  }
}

@Composable
private fun FeaturedMedicationCard(
  medication: MedicationEntity,
  scheduleSummary: String,
  isCourseEnded: Boolean,
  onEditRemaining: () -> Unit,
  onEditThreshold: () -> Unit,
  onEditDailyDosage: () -> Unit,
  onEditSchedulePlan: () -> Unit,
  onEditMedication: () -> Unit,
  onToggleReminder: (Boolean) -> Unit,
  onToggleRestockReminder: (Boolean) -> Unit,
  onRestockClick: () -> Unit,
  onStopClick: () -> Unit,
  onDeleteClick: () -> Unit,
) {
  val isLow = medication.remainingCount <= medication.lowStockThreshold
  val daysLeft =
    if (medication.dailyDosage > 0.0) {
      ceil(medication.remainingCount / medication.dailyDosage).toInt()
    } else 0
  val progress =
    (medication.remainingCount / medication.packSize.coerceAtLeast(1).toDouble())
      .toFloat()
      .coerceIn(0f, 1f)

  Surface(
    modifier = Modifier.fillMaxWidth(),
    shape = RoundedCornerShape(24.dp),
    color = MedSurface,
    shadowElevation = 2.dp,
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      BlisterPackGrid(
        filledCount = ceil(medication.remainingCount).toInt().coerceIn(0, 20),
        isLowStock = isLow,
      )

      Box(
        modifier =
          Modifier.fillMaxWidth()
            .height(6.dp)
            .clip(RoundedCornerShape(3.dp))
            .background(MedEmptySlotBg)
      ) {
        Box(
          modifier =
            Modifier.fillMaxWidth(progress)
              .height(6.dp)
              .clip(RoundedCornerShape(3.dp))
              .background(if (isLow) MedRed else MedGreen)
        )
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(10.dp),
          modifier = Modifier.weight(1f),
        ) {
          Text(
            text = medication.name,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            color = MedTextPrimary,
          )
          Text(
            text = medication.specification,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
            color = MedTextPrimary,
          )
        }
        Surface(
          shape = RoundedCornerShape(10.dp),
          color =
            when {
              isCourseEnded -> MedSurfaceMuted
              isLow -> MedRedSoft
              else -> MedGreenSoft
            },
        ) {
          Text(
            text =
              when {
                isCourseEnded -> "疗程已结束"
                isLow -> stringResource(R.string.label_low_stock)
                else -> "余量充足"
              },
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color =
              when {
                isCourseEnded -> MedTextSecondary
                isLow -> MedRed
                else -> MedGreenDark
              },
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
          )
        }
      }

      Column {
        TextButton(onClick = onEditMedication, modifier = Modifier.testTag("inventory_edit_medication")) {
          Text("编辑药品", color = MedRed)
        }
        EditableDetailRow(
          label = stringResource(R.string.label_current_remaining),
          value = QuantityFormatter.formatWithUnit(medication.remainingCount, medication.unit),
          valueColor = if (isLow) MedRed else MedGreenDark,
          extra = "（预计可用 $daysLeft 天）",
          onClick = onEditRemaining,
          testTag = "inventory_edit_remaining",
        )
        HorizontalDivider(color = MedDivider.copy(alpha = 0.6f))
        EditableDetailRow(
          label = stringResource(R.string.label_low_threshold),
          value = "低于 ${QuantityFormatter.formatWithUnit(medication.lowStockThreshold, medication.unit)}",
          valueColor = MedTextPrimary,
          extra = "",
          onClick = onEditThreshold,
          testTag = "inventory_edit_threshold",
        )
        HorizontalDivider(color = MedDivider.copy(alpha = 0.6f))
        EditableDetailRow(
          label = stringResource(R.string.label_daily_dosage),
          value = "${QuantityFormatter.formatWithUnit(medication.dailyDosage, medication.unit)}/日",
          valueColor = MedTextPrimary,
          extra = " · ${medication.packSize}${medication.unit}/盒",
          onClick = onEditDailyDosage,
          testTag = "inventory_edit_dosage",
        )
        HorizontalDivider(color = MedDivider.copy(alpha = 0.6f))
        Row(
          modifier =
            Modifier.fillMaxWidth()
              .clickable(onClick = onEditSchedulePlan)
              .padding(vertical = 12.dp)
              .testTag("inventory_edit_schedule_plan"),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(text = "服药计划（多时段 / 周期变频）", style = MaterialTheme.typography.bodyLarge, color = MedTextPrimary)
            Text(
              text = scheduleSummary,
              style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
              color = MedRed,
            )
          }
          Icon(
            imageVector = Icons.Rounded.ChevronRight,
            contentDescription = "编辑服药计划",
            tint = MedTextSecondary,
            modifier = Modifier.size(20.dp),
          )
        }
        HorizontalDivider(color = MedDivider.copy(alpha = 0.6f))
        InventoryReminderRow(
          "服药提醒", "控制本药到点提醒与超时响铃闹钟",
          medication.reminderEnabled, onToggleReminder, "inventory_reminder_switch",
        )
        HorizontalDivider(color = MedDivider.copy(alpha = 0.6f))
        InventoryReminderRow(
          stringResource(R.string.label_restock_reminder), "服药扣库存后余量低于或等于预警阈值时发送通知",
          medication.restockReminderEnabled, onToggleRestockReminder, "inventory_restock_reminder_switch",
        )
      }

      Button(
        onClick = onRestockClick,
        shape = RoundedCornerShape(18.dp),
        colors = ButtonDefaults.buttonColors(containerColor = MedRed, contentColor = MedSurface),
        modifier = Modifier.fillMaxWidth().height(52.dp).testTag("inventory_restock_button"),
      ) {
        Icon(imageVector = Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(20.dp))
        Spacer(modifier = Modifier.width(6.dp))
        Text(
          text = stringResource(R.string.action_restock),
          style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
        )
      }

      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
        TextButton(onClick = onStopClick) { Text("停用计划", color = MedTextSecondary) }
        TextButton(onClick = onDeleteClick) { Text("删除药品", color = MedRed) }
      }
    }
  }
}

@Composable
private fun BlisterPackGrid(filledCount: Int, isLowStock: Boolean) {
  val totalSlots = 20
  val fillColor = if (isLowStock) MedRed else MedGreen
  Box(
    modifier =
      Modifier.fillMaxWidth()
        .clip(RoundedCornerShape(18.dp))
        .background(MedSurfaceMuted)
        .padding(horizontal = 12.dp, vertical = 14.dp)
  ) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
      for (row in 0 until 2) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          for (col in 0 until 10) {
            val index = row * 10 + col
            val isFilled = index < filledCount && index < totalSlots
            Canvas(modifier = Modifier.size(28.dp)) {
              val radius = size.minDimension / 2f
              val center = Offset(size.width / 2f, size.height / 2f)
              drawCircle(color = Color.White, radius = radius, center = center)
              if (isFilled) {
                drawCircle(color = fillColor, radius = radius - 2.dp.toPx(), center = center)
                drawCircle(
                  color = Color.White.copy(alpha = 0.65f),
                  radius = radius - 5.dp.toPx(),
                  center = center,
                  style = Stroke(width = 1.dp.toPx()),
                )
                drawLine(
                  color = Color.White.copy(alpha = 0.8f),
                  start = Offset(center.x - 5.dp.toPx(), center.y + 5.dp.toPx()),
                  end = Offset(center.x + 5.dp.toPx(), center.y - 5.dp.toPx()),
                  strokeWidth = 1.4.dp.toPx(),
                  cap = StrokeCap.Round,
                )
              } else {
                drawCircle(color = MedEmptySlot, radius = radius - 2.dp.toPx(), center = center)
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun EditableDetailRow(
  label: String,
  value: String,
  valueColor: Color,
  extra: String,
  onClick: () -> Unit,
  testTag: String,
) {
  Row(
    modifier = Modifier.fillMaxWidth().height(52.dp).clickable(onClick = onClick).testTag(testTag),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.SpaceBetween,
  ) {
    Text(text = label, style = MaterialTheme.typography.bodyLarge, color = MedTextPrimary)
    Row(verticalAlignment = Alignment.CenterVertically) {
      Text(
        text = value,
        style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum"),
        color = valueColor,
      )
      if (extra.isNotEmpty()) {
        Text(
          text = extra,
          style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
          color = MedTextSecondary,
        )
      }
      Spacer(modifier = Modifier.width(2.dp))
      Icon(
        imageVector = Icons.Rounded.ChevronRight,
        contentDescription = "点击修改",
        tint = MedTextSecondary,
        modifier = Modifier.size(20.dp),
      )
    }
  }
}

@Composable
private fun OtherMedicationCard(
  medication: MedicationEntity,
  isCourseEnded: Boolean,
  onSelect: () -> Unit,
  onPlusOneBox: () -> Unit,
) {
  val isLow = medication.remainingCount <= medication.lowStockThreshold
  val progress =
    (medication.remainingCount / medication.packSize.coerceAtLeast(1).toDouble())
      .toFloat()
      .coerceIn(0f, 1f)

  Surface(
    onClick = onSelect,
    shape = RoundedCornerShape(22.dp),
    color = MedSurface,
    shadowElevation = 2.dp,
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Box(
          modifier = Modifier.size(48.dp).clip(RoundedCornerShape(14.dp)).background(MedRedSoft),
          contentAlignment = Alignment.Center,
        ) {
          Icon(
            imageVector = Icons.Rounded.Medication,
            contentDescription = null,
            tint = MedRed,
            modifier = Modifier.size(26.dp),
          )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Text(
              text = medication.name,
              style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
              color = MedTextPrimary,
            )
            if (isCourseEnded) {
              Surface(shape = RoundedCornerShape(6.dp), color = MedSurfaceMuted) {
                Text(
                  text = "疗程已结束",
                  style = MaterialTheme.typography.labelSmall,
                  color = MedTextSecondary,
                  modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                )
              }
            }
          }
          Text(
            text = "${medication.specification} · 剩余 ${QuantityFormatter.formatWithUnit(medication.remainingCount, medication.unit)} · ${medication.packSize}${medication.unit}/盒",
            style = MaterialTheme.typography.bodySmall,
            color = MedTextSecondary,
          )
        }
        Surface(
          onClick = onPlusOneBox,
          shape = RoundedCornerShape(12.dp),
          color = MedRedSoftStrong.copy(alpha = 0.7f),
          border = BorderStroke(1.dp, MedRedSoftStrong),
          modifier = Modifier.testTag("inventory_plus_box_${medication.id}"),
        ) {
          Box(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            contentAlignment = Alignment.Center,
          ) {
            Text(
              text = stringResource(R.string.action_plus_one_box),
              style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
              color = MedRed,
            )
          }
        }
      }

      Box(
        modifier =
          Modifier.fillMaxWidth()
            .height(6.dp)
            .clip(RoundedCornerShape(3.dp))
            .background(MedEmptySlotBg)
      ) {
        Box(
          modifier =
            Modifier.fillMaxWidth(progress)
              .height(6.dp)
              .clip(RoundedCornerShape(3.dp))
              .background(if (isLow) MedRed else MedGreen)
        )
      }
    }
  }
}

@Composable
private fun EditDecimalValueDialog(
  title: String,
  hint: String,
  options: List<DropdownOption>,
  initialValue: Double,
  unit: String,
  allowZero: Boolean,
  onDismiss: () -> Unit,
  onSave: (Double) -> Unit,
) {
  var text by remember { mutableStateOf(QuantityFormatter.format(initialValue)) }
  val validValue =
    if (allowZero) QuantityFormatter.parseNonNegative(text)
    else QuantityFormatter.parsePositive(text)

  AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = MedSurface,
    title = { Text(title) },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(hint, style = MaterialTheme.typography.bodySmall, color = MedTextSecondary)
        EditableDropdownField("数量", text, options, { text = it }, suffix = unit, isError = validValue == null)
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("取消", color = MedTextSecondary) }
    },
    confirmButton = {
      Button(
        enabled = validValue != null,
        onClick = { onSave(validValue ?: initialValue) },
        colors = ButtonDefaults.buttonColors(containerColor = MedRed),
      ) {
        Text("保存")
      }
    },
  )
}

@Composable
private fun RestockDialog(
  medication: MedicationEntity,
  onDismiss: () -> Unit,
  onConfirm: (Double, String) -> Unit,
) {
  var byBoxMode by remember { mutableStateOf(true) }
  var boxText by remember { mutableStateOf("1") }
  var pieceText by remember { mutableStateOf(medication.packSize.toString()) }

  val boxCount = QuantityFormatter.parsePositive(boxText)
  val pieceCount = QuantityFormatter.parsePositive(pieceText)
  val calculatedAdd by
    remember(byBoxMode, boxCount, pieceCount, medication.packSize) {
      derivedStateOf {
        if (byBoxMode) boxCount?.let { it * medication.packSize } else pieceCount
      }
    }

  AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = MedSurface,
    title = { Text("补货入库 · ${medication.shortName}") },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
          "当前剩余 ${QuantityFormatter.formatWithUnit(medication.remainingCount, medication.unit)}，标准规格 ${medication.packSize} ${medication.unit}/盒",
          style = MaterialTheme.typography.bodySmall,
          color = MedTextSecondary,
        )

        val modes = listOf("按盒补药", "按${medication.unit}调整")
        CompactDropdownField("补货方式", modes[if (byBoxMode) 0 else 1], modes, { i, _ -> byBoxMode = i == 0 })
        if (byBoxMode) {
          EditableDropdownField("补货盒数", boxText, listOf("0.5", "1", "2", "3", "4", "5").asOptions(),
            { boxText = it }, suffix = "盒", isError = boxCount == null)
          calculatedAdd?.let { total ->
            Surface(
              shape = RoundedCornerShape(10.dp),
              color = MedGreenSoft,
              modifier = Modifier.fillMaxWidth(),
            ) {
              Text(
                text = "${QuantityFormatter.format(boxCount ?: 0.0)} 盒 × ${medication.packSize} ${medication.unit} = +${QuantityFormatter.formatWithUnit(total, medication.unit)}",
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                color = MedGreenDark,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
              )
            }
          }
        } else {
          EditableDropdownField("增加数量", pieceText, FormPresets.remaining(medication.packSize).asLabeledOptions(),
            { pieceText = it }, suffix = medication.unit, isError = pieceCount == null)
        }
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("取消", color = MedTextSecondary) }
    },
    confirmButton = {
      Button(
        enabled = calculatedAdd != null && (calculatedAdd ?: 0.0) > 0.0,
        onClick = {
          val add = calculatedAdd ?: return@Button
          val msg =
            if (byBoxMode) {
              "${medication.shortName} 已补货 ${QuantityFormatter.format(boxCount ?: 0.0)} 盒（+${QuantityFormatter.formatWithUnit(add, medication.unit)}）"
            } else {
              "${medication.shortName} 已补货 +${QuantityFormatter.formatWithUnit(add, medication.unit)}"
            }
          onConfirm(add, msg)
        },
        colors = ButtonDefaults.buttonColors(containerColor = MedRed),
      ) {
        Text("确认入库")
      }
    },
  )
}

@Composable
private fun InventoryReminderRow(
  title: String,
  description: String,
  checked: Boolean,
  onCheckedChange: (Boolean) -> Unit,
  tag: String,
) {
  Row(
    modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    Column(Modifier.weight(1f)) {
      Text(title, style = MaterialTheme.typography.bodyLarge, color = MedTextPrimary)
      Text(description, style = MaterialTheme.typography.bodySmall, color = MedTextSecondary)
    }
    Switch(
      checked = checked,
      onCheckedChange = onCheckedChange,
      colors = SwitchDefaults.colors(
        checkedThumbColor = MedSurface,
        checkedTrackColor = MedGreen,
        uncheckedThumbColor = MedSurface,
        uncheckedTrackColor = MedEmptySlot,
      ),
      modifier = Modifier.testTag(tag),
    )
  }
}
