package com.example.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Medication
import androidx.compose.material.icons.rounded.PriorityHigh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.config.AppConfig
import com.example.data.local.AppointmentType
import com.example.data.local.CheckupRecordEntity
import com.example.data.local.CheckupStatus
import com.example.data.local.DateUtils
import com.example.data.local.FormPresets
import com.example.data.local.MedStatus
import com.example.data.local.MedicationEntity
import com.example.data.local.MedicationEnums
import com.example.data.local.QuantityFormatter
import com.example.data.local.isPendingDose
import com.example.ui.TodayItem
import com.example.ui.TodayTimeGroup
import com.example.ui.TodayUiState
import com.example.ui.components.CompactDropdownField
import com.example.ui.components.EditableDropdownField
import com.example.ui.components.SwipeToRevealDeleteRow
import com.example.ui.components.asOptions
import com.example.ui.theme.MedAmber
import com.example.ui.theme.MedAmberDark
import com.example.ui.theme.MedOutline
import com.example.ui.theme.MedAmberSoft
import com.example.ui.theme.MedBg
import com.example.ui.theme.MedBlue
import com.example.ui.theme.MedBlueSoft
import com.example.ui.theme.MedDivider
import com.example.ui.theme.MedGreen
import com.example.ui.theme.MedGreenDark
import com.example.ui.theme.MedGreenSoft
import com.example.ui.theme.MedRed
import com.example.ui.theme.MedRedSoft
import com.example.ui.theme.MedSurface
import com.example.ui.theme.MedSurfaceMuted
import com.example.ui.theme.MedTextPrimary
import com.example.ui.theme.MedTextSecondary

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TodayScreen(
  uiState: TodayUiState,
  config: AppConfig,
  onEditMedication: (MedicationEntity) -> Unit,
  onDeleteSingleDayMedicationDose: (TodayItem.MedItem, Boolean) -> Unit,
  onUpdateCheckup: (CheckupRecordEntity) -> Unit,
  onDeleteCheckup: (Long) -> Unit,
  onSelectDate: (String) -> Unit,
  onGoToToday: () -> Unit,
  onOpenInventory: () -> Unit,
  onOpenQuickRecord: () -> Unit,
  onToggleMed: (TodayItem.MedItem, Boolean) -> Unit,
  onSaveMedStatus: (TodayItem.MedItem, String, String?, String, Boolean) -> Unit,
  onToggleCheckup: (TodayItem.CheckupItem) -> Unit,
  modifier: Modifier = Modifier,
  onConfirmMedicationGroup: (List<TodayItem.MedItem>) -> Unit = {},
) {
  var calendarExpanded by rememberSaveable { mutableStateOf(false) }
  val overdueKeys = if (uiState.isViewingToday) uiState.missedOverdueItems.map { it.key }.toSet() else emptySet()
  val visibleGroups = if (overdueKeys.isEmpty()) uiState.groups else uiState.groups.mapNotNull { group ->
    val remaining = group.items.filterNot { it.key in overdueKeys }
    if (remaining.isEmpty()) null else group.copy(items = remaining)
  }
  var statusDialogMed by remember { mutableStateOf<TodayItem.MedItem?>(null) }
  var openedCheckup by remember { mutableStateOf<CheckupRecordEntity?>(null) }
  var pendingDelete by remember { mutableStateOf<TodayItem?>(null) }
  var showDatePicker by remember { mutableStateOf(false) }

  Box(modifier = modifier.fillMaxSize().background(MedBg)) {
    LazyColumn(
      modifier = Modifier.fillMaxSize(),
      contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 104.dp),
      verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
      item(key = "header", contentType = "header") {
        TodayHeader(
          isViewingToday = uiState.isViewingToday,
          dateLabel = uiState.headerDateLabel,
          hasLowStock = uiState.lowStockCount > 0,
          calendarExpanded = calendarExpanded,
          onDateClick = { calendarExpanded = !calendarExpanded },
          onGoToToday = onGoToToday,
          onOpenInventory = onOpenInventory,
        )
      }

      if (calendarExpanded) {
        item(key = "week_strip") {
          Column {
            TodayCalendarCard(
              weekStrip = uiState.weekStrip,
              selectedDateIso = uiState.selectedDateIso,
              todayIso = uiState.todayIso,
              dayStatusByIso = uiState.dayStatusByIso,
              onSelectDate = onSelectDate,
              onGoToToday = onGoToToday,
            )
            TextButton(onClick = { showDatePicker = true }, modifier = Modifier.align(Alignment.End)) {
              Text("选择其他日期")
            }
          }
        }
      }

      if (overdueKeys.isNotEmpty()) {
        item(key = "missed_overdue") {
          Surface(
            modifier = Modifier.fillMaxWidth().testTag("today_missed_overdue"),
            shape = RoundedCornerShape(16.dp),
            color = MedAmberSoft,
            border = BorderStroke(1.dp, MedAmber),
          ) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
              Text("超时未确认", color = MedAmberDark, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
              uiState.missedOverdueItems.forEach { item ->
                Row(Modifier.fillMaxWidth().clickable { statusDialogMed = item }, verticalAlignment = Alignment.CenterVertically) {
                  Text("原定 ${item.timeOfDay} · ${item.title} · ${QuantityFormatter.formatWithUnit(item.log.doseAmount, item.unit)}", Modifier.weight(1f), color = MedAmberDark)
                  TextButton(onClick = { onToggleMed(item, true) }) { Text("确认已服", color = MedAmberDark) }
                }
              }
            }
          }
        }
      }

      if (!uiState.isViewingToday) {
        item(key = "history_banner", contentType = "history_banner") {
          Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            color = if (uiState.isViewingFuture) MedGreenSoft else MedBlueSoft.copy(alpha = 0.7f),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Text(
                text =
                  if (uiState.isViewingFuture) "可查看和编辑计划，暂不能打卡"
                  else "点击任务查看详情，可补录或修改记录",
                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                color = if (uiState.isViewingFuture) MedGreenDark else MedBlue,
                modifier = Modifier.weight(1f),
              )
              Spacer(modifier = Modifier.width(8.dp))
              Text(
                text = "回到今天",
                maxLines = 1,
                softWrap = false,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = MedBlue,
                modifier = Modifier.clickable(onClick = onGoToToday),
              )
            }
          }
        }
      }

      if (visibleGroups.isEmpty() && overdueKeys.isEmpty()) {
        item(key = "empty", contentType = "empty") {
          TodayEmptyCard(onOpenQuickRecord)
        }
      } else {
        items(
          items = visibleGroups,
          key = { "${uiState.selectedDateIso}_${it.timeOfDay}" },
          contentType = { "time_group" },
        ) { group ->
          TimeGroupSection(
            group = group,
            isFutureDate = uiState.isViewingFuture,
            onConfirmMedicationGroup = onConfirmMedicationGroup,
            isPastDate = uiState.selectedDateIso < uiState.todayIso,
            onToggleMed = { item ->
              if (uiState.isViewingFuture) {
                // Future preview mode does not allow premature check-off
                return@TimeGroupSection
              }
              if (!uiState.isViewingToday) {
                statusDialogMed = item
              } else {
                onToggleMed(item, true)
              }
            },
            onOpenMedStatusSheet = { statusDialogMed = it },
            onOpenCheckup = { openedCheckup = it.checkup },
            onRequestDelete = { pendingDelete = it },
            onToggleCheckup = { item ->
              if (!uiState.isViewingFuture) onToggleCheckup(item)
            },
          )
        }
      }
    }

    Surface(
      onClick = onOpenQuickRecord,
      shape = RoundedCornerShape(18.dp),
      color = MedRed,
      shadowElevation = 6.dp,
      modifier =
        Modifier.align(Alignment.BottomEnd)
          .padding(end = 18.dp, bottom = 18.dp)
          .size(58.dp)
          .testTag("today_quick_record_fab"),
    ) {
      Box(contentAlignment = Alignment.Center) {
        Icon(
          imageVector = Icons.Rounded.Add,
          contentDescription = stringResource(R.string.cd_quick_record),
          tint = MedSurface,
          modifier = Modifier.size(30.dp),
        )
      }
    }
  }

  statusDialogMed?.let { medItem ->
    val medication = uiState.medications.find { it.id == medItem.log.medicationId }
    MedicationTaskDetailDialog(
      item = medItem,
      isFutureDate = uiState.isViewingFuture,
      onEditPlan = medication?.let { med ->
        {
          statusDialogMed = null
          onEditMedication(med)
        }
      },
      isHistoryMode = uiState.selectedDateIso < uiState.todayIso,
      onDismiss = { statusDialogMed = null },
      onSave = { status, actualTime, note, syncStock ->
        onSaveMedStatus(medItem, status, actualTime, note, syncStock)
        statusDialogMed = null
      },
    )
  }

  openedCheckup?.let { checkup ->
    CheckupDetailEditDialog(
      config = config,
      checkup = uiState.allCheckups.firstOrNull { it.id == checkup.id } ?: checkup,
      hospitalHistory = uiState.hospitalHistory,
      onSave = onUpdateCheckup,
      onDelete = onDeleteCheckup,
      onDismiss = { openedCheckup = null },
    )
  }

  pendingDelete?.let { item ->
    val canRestore = item is TodayItem.MedItem && item.log.medicationId != null &&
      (item.log.status == MedStatus.TAKEN || (item.log.status == MedStatus.DELAYED && item.log.actualTakenAt != null))
    var restoreStock by remember(item.key) { mutableStateOf(canRestore) }
    AlertDialog(
      onDismissRequest = { pendingDelete = null },
      title = { Text(if (item is TodayItem.MedItem) "删除本次服药记录？" else "删除「${item.title}」？") },
      text = {
        when (item) {
          is TodayItem.CheckupItem -> Text("删除就医计划后将取消提醒。")
          is TodayItem.MedItem -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("仅删除「${item.log.shortNameSnapshot}」在 ${item.log.scheduledDate} ${item.log.scheduledTimeOfDay} 的这一次记录，不影响其他日期的服药计划。")
            if (canRestore) {
              Row(
                modifier = Modifier
                  .toggleable(restoreStock, role = Role.Checkbox) { restoreStock = it }
                  .padding(vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Checkbox(checked = restoreStock, onCheckedChange = null)
                Spacer(Modifier.width(8.dp))
                Text("同时退回本次已扣库存（+${QuantityFormatter.format(item.log.doseAmount)} ${item.unit}）")
              }
            }
          }
        }
      },
      confirmButton = {
        TextButton(onClick = {
          when (item) {
            is TodayItem.CheckupItem -> onDeleteCheckup(item.checkup.id)
            is TodayItem.MedItem -> onDeleteSingleDayMedicationDose(item, restoreStock)
          }
          pendingDelete = null
        }) { Text("确认删除", color = MedRed) }
      },
      dismissButton = { TextButton(onClick = { pendingDelete = null }) { Text("取消") } },
    )
  }

  if (showDatePicker) {
    val datePickerState =
      rememberDatePickerState(
        initialSelectedDateMillis = DateUtils.parseIsoToEpoch(uiState.selectedDateIso) + 43_200_000L
      )
    DatePickerDialog(
      onDismissRequest = { showDatePicker = false },
      confirmButton = {
        TextButton(
          onClick = {
            datePickerState.selectedDateMillis?.let { utcMillis ->
              val pickedIso = DateUtils.parseIsoUtcToLocalIso(utcMillis)
              onSelectDate(pickedIso)
            }
            showDatePicker = false
          }
        ) {
          Text("确定", color = MedRed, fontWeight = FontWeight.Bold)
        }
      },
      dismissButton = {
        TextButton(onClick = { showDatePicker = false }) {
          Text("取消", color = MedTextSecondary)
        }
      },
    ) {
      DatePicker(state = datePickerState)
    }
  }
}

@Composable
private fun TodayHeader(
  isViewingToday: Boolean,
  dateLabel: String,
  hasLowStock: Boolean,
  calendarExpanded: Boolean,
  onDateClick: () -> Unit,
  onGoToToday: () -> Unit,
  onOpenInventory: () -> Unit,
) {
  Row(
    modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.SpaceBetween,
  ) {
    Row(
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      modifier = Modifier.weight(1f),
    ) {
      Text(
        text = if (isViewingToday) stringResource(R.string.nav_today) else dateLabel,
        modifier = Modifier.weight(1f, fill = false),
        style =
          if (isViewingToday) MaterialTheme.typography.headlineLarge
          else MaterialTheme.typography.headlineMedium,
        color = MedTextPrimary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      if (!isViewingToday) {
        Surface(
          onClick = onGoToToday,
          shape = RoundedCornerShape(14.dp),
          color = MedBlueSoft,
          modifier = Modifier.testTag("today_return_button"),
        ) {
          Text(
            text = "回到今天",
            maxLines = 1,
            softWrap = false,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
            color = MedBlue,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
          )
        }
      }
    }

    Row(verticalAlignment = Alignment.CenterVertically) {
      Surface(
        onClick = onDateClick,
        shape = RoundedCornerShape(12.dp),
        color = Color.Transparent,
        modifier = Modifier.testTag("today_date_picker_button"),
      ) {
        Row(
          modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          Icon(
            imageVector = if (calendarExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
            contentDescription = if (calendarExpanded) "收起日历" else "展开日历",
            tint = MedTextSecondary,
            modifier = Modifier.size(16.dp),
          )
          Text(
            text = if (isViewingToday) dateLabel else "选日期",
            style = MaterialTheme.typography.bodyMedium,
            color = MedTextSecondary,
          )
        }
      }
      IconButton(
        onClick = onOpenInventory,
        modifier = Modifier.testTag("today_inventory_button"),
      ) {
        Box {
          Icon(
            imageVector = Icons.Outlined.Inventory2,
            contentDescription = stringResource(R.string.cd_inventory_entry),
            tint = MedTextPrimary,
            modifier = Modifier.size(26.dp),
          )
          if (hasLowStock) {
            Box(
              modifier =
                Modifier.align(Alignment.TopEnd)
                  .offset(x = 2.dp, y = (-2).dp)
                  .size(10.dp)
                  .clip(CircleShape)
                  .background(MedSurface)
                  .padding(1.5.dp)
                  .clip(CircleShape)
                  .background(MedRed)
            )
          }
        }
      }
    }
  }
}

@Composable
private fun TimeGroupSection(
  group: TodayTimeGroup,
  isFutureDate: Boolean,
  onConfirmMedicationGroup: (List<TodayItem.MedItem>) -> Unit,
  isPastDate: Boolean,
  onToggleMed: (TodayItem.MedItem) -> Unit,
  onOpenMedStatusSheet: (TodayItem.MedItem) -> Unit,
  onOpenCheckup: (TodayItem.CheckupItem) -> Unit,
  onRequestDelete: (TodayItem) -> Unit,
  onToggleCheckup: (TodayItem.CheckupItem) -> Unit,
) {
  var expanded by rememberSaveable(group.allDone) { mutableStateOf(false) }
  Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
    if (group.allDone) {
      Surface(
        onClick = { expanded = !expanded },
        modifier = Modifier.fillMaxWidth().testTag("today_collapsed_group_${group.timeOfDay}"),
        color = MedSurface, shape = RoundedCornerShape(16.dp),
      ) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
          Text(group.timeOfDay, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
          Text("已完成 ${group.items.size} 项", color = MedTextSecondary)
          Icon(if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
            if (expanded) "收起明细" else "展开明细")
        }
      }
      if (!expanded) return@Column
    } else Row(
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      modifier = Modifier.padding(start = 2.dp),
    ) {
      Icon(
        imageVector = Icons.Outlined.Schedule,
        contentDescription = null,
        tint = MedTextSecondary,
        modifier = Modifier.size(20.dp),
      )
      Text(
        text = group.timeOfDay,
        style =
          MaterialTheme.typography.titleLarge.copy(
            fontWeight = FontWeight.Bold,
            fontFeatureSettings = "tnum",
            fontSize = 19.sp,
          ),
        color = MedTextPrimary,
      )
    }

    val sections = group.items.groupBy { item ->
      (item as? TodayItem.MedItem)?.groupId?.takeIf { it.isNotBlank() }
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
      sections.values.forEach { section ->
        Surface(
          modifier = Modifier.fillMaxWidth(),
          shape = RoundedCornerShape(22.dp),
          color = MedSurface,
          shadowElevation = 2.dp,
        ) {
          Column {
            val first = section.first()
            if (first is TodayItem.MedItem && first.groupId.isNotBlank()) {
              val pending = section.filterIsInstance<TodayItem.MedItem>().filter {
                it.isVirtualUnrecorded || it.log.isPendingDose
              }
              Row(Modifier.fillMaxWidth().background(MedSurfaceMuted).padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text(first.groupName.ifBlank { "同服药组" }, Modifier.weight(1f), color = MedTextPrimary, fontWeight = FontWeight.Bold)
                if (!isFutureDate && pending.distinctBy { it.log.medicationId }.size >= 2) {
                  TextButton(
                    onClick = { onConfirmMedicationGroup(pending) },
                    modifier = Modifier.testTag("today_confirm_group_${first.groupId}_${group.timeOfDay}"),
                  ) { Text("确认", color = MedRed) }
                }
              }
            }
            section.forEachIndexed { index, item ->
              key(item.key) {
                SwipeToRevealDeleteRow(onDeleteClick = { onRequestDelete(item) }) {
                  when (item) {
                    is TodayItem.MedItem -> {
                      val kind =
                        when {
                          item.isVirtualUnrecorded && isPastDate -> TaskStatusKind.MISSED
                          item.log.status == MedStatus.TAKEN -> TaskStatusKind.DONE
                          item.log.status == MedStatus.DELAYED && item.log.actualTakenAt != null -> TaskStatusKind.DELAYED
                          item.log.status == MedStatus.SKIPPED -> TaskStatusKind.SKIPPED
                          item.log.status == MedStatus.MISSED -> TaskStatusKind.MISSED
                          else -> TaskStatusKind.PENDING
                        }
                      val statusHint =
                        when {
                          item.isVirtualUnrecorded && isPastDate -> " · 未记录"
                          item.log.status == MedStatus.DELAYED && item.log.actualTakenAt != null -> " · 已推迟"
                          item.log.status == MedStatus.SKIPPED -> " · 已跳过"
                          item.log.status == MedStatus.MISSED -> " · 漏服"
                          item.log.actualTakenAt != null && item.log.status == MedStatus.TAKEN && isPastDate ->
                            " · 实服 ${DateUtils.formatTime(item.log.actualTakenAt)}"
                          else -> ""
                        }
                      val noteHint = if (item.log.note.isNotBlank()) " (${item.log.note})" else ""
                      TodayTaskRow(
                        icon = Icons.Rounded.Medication,
                        iconBg = MedSurfaceMuted,
                        iconTint = MedTextPrimary,
                        title = item.title,
                        subtitle = "${item.subtitle}$statusHint$noteHint",
                        badgeText =
                          if (item.isVirtualUnrecorded && isPastDate) "未记录"
                          else item.remainingCount?.let { "余 ${QuantityFormatter.formatWithUnit(it, item.unit)}" },
                        badgeIsAlert = item.isLowStock || (item.isVirtualUnrecorded && isPastDate),
                        statusKind = kind,
                        onRowClick = { onOpenMedStatusSheet(item) },
                        onCheckClick = { onToggleMed(item) },
                        checkTag = "today_check_${item.key}",
                      )
                    }
                    is TodayItem.CheckupItem ->
                      TodayTaskRow(
                        icon = Icons.Rounded.Science,
                        iconBg = MedBlueSoft,
                        iconTint = MedBlue,
                        title = item.title,
                        subtitle = item.subtitle,
                        badgeText = AppointmentType.shortLabel(item.checkup.appointmentType),
                        badgeIsAlert = false,
                        statusKind =
                          when (item.checkup.status) {
                            CheckupStatus.DONE -> TaskStatusKind.DONE
                            else -> TaskStatusKind.PENDING
                          },
                        onRowClick = { onOpenCheckup(item) },
                        onCheckClick = { onToggleCheckup(item) },
                        checkTag = "today_check_${item.key}",
                      )
                  }
                }
              }

              if (index < section.lastIndex) {
                HorizontalDivider(Modifier.padding(start = 76.dp, end = 16.dp), color = MedDivider.copy(alpha = 0.65f))
              }
            }
          }
        }
      }
    }
  }
}

private enum class TaskStatusKind {
  PENDING,
  DONE,
  DELAYED,
  SKIPPED,
  MISSED,
}

@Composable
private fun TodayTaskRow(
  icon: ImageVector,
  iconBg: Color,
  iconTint: Color,
  title: String,
  subtitle: String,
  badgeText: String?,
  badgeIsAlert: Boolean,
  statusKind: TaskStatusKind,
  onRowClick: () -> Unit,
  onCheckClick: () -> Unit,
  checkTag: String,
) {
  val isDoneOrSkipped = statusKind == TaskStatusKind.DONE || statusKind == TaskStatusKind.SKIPPED
  Row(
    modifier =
      Modifier.fillMaxWidth()
        .clickable(onClick = onRowClick)
        .padding(start = 16.dp, end = 8.dp, top = 14.dp, bottom = 14.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Box(
      modifier = Modifier.size(48.dp).clip(RoundedCornerShape(14.dp)).background(iconBg),
      contentAlignment = Alignment.Center,
    ) {
      Icon(
        imageVector = icon,
        contentDescription = null,
        tint = iconTint,
        modifier = Modifier.size(25.dp),
      )
    }

    Spacer(modifier = Modifier.width(12.dp))

    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Text(
          text = title,
          style =
            MaterialTheme.typography.titleMedium.copy(
              textDecoration = if (isDoneOrSkipped) TextDecoration.LineThrough else TextDecoration.None
            ),
          color = if (isDoneOrSkipped) MedTextSecondary else MedTextPrimary,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.weight(1f, fill = false),
        )
        if (badgeText != null) {
          Surface(
            shape = RoundedCornerShape(8.dp),
            color = if (badgeIsAlert) MedRedSoft else MedGreenSoft,
          ) {
            Text(
              text = badgeText,
              style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
              color = if (badgeIsAlert) MedRed else MedGreenDark,
              modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
            )
          }
        }
      }
      Text(
        text = subtitle,
        style = MaterialTheme.typography.bodySmall,
        color = MedTextSecondary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }

    Spacer(modifier = Modifier.width(4.dp))

    val bgColor by
      animateColorAsState(
        targetValue =
          when (statusKind) {
            TaskStatusKind.DONE -> MedGreen
            TaskStatusKind.DELAYED -> MedAmber
            TaskStatusKind.SKIPPED -> MedSurfaceMuted
            TaskStatusKind.MISSED -> MedRedSoft
            TaskStatusKind.PENDING -> Color.Transparent
          },
        label = "check_bg",
      )

    Box(
      modifier =
        Modifier.minimumInteractiveComponentSize()
          .size(48.dp)
          .clip(CircleShape)
          .clickable(onClick = onCheckClick)
          .testTag(checkTag),
      contentAlignment = Alignment.Center,
    ) {
      Box(
        modifier =
          Modifier.size(28.dp)
            .clip(CircleShape)
            .background(bgColor)
            .then(
              if (statusKind == TaskStatusKind.PENDING || statusKind == TaskStatusKind.MISSED) {
                Modifier.border(2.dp, if (statusKind == TaskStatusKind.MISSED) MedRed else MedOutline, CircleShape)
              } else {
                Modifier
              }
            ),
        contentAlignment = Alignment.Center,
      ) {
        when (statusKind) {
          TaskStatusKind.DONE ->
            Icon(Icons.Rounded.Check, contentDescription = stringResource(R.string.cd_check_taken), tint = MedSurface, modifier = Modifier.size(18.dp))
          TaskStatusKind.DELAYED ->
            Icon(Icons.Rounded.Schedule, contentDescription = "已推迟", tint = MedSurface, modifier = Modifier.size(16.dp))
          TaskStatusKind.SKIPPED ->
            Icon(Icons.Rounded.Close, contentDescription = "已跳过", tint = MedTextSecondary, modifier = Modifier.size(16.dp))
          TaskStatusKind.MISSED ->
            Icon(Icons.Rounded.PriorityHigh, contentDescription = "漏服或未记录", tint = MedRed, modifier = Modifier.size(16.dp))
          TaskStatusKind.PENDING -> Unit
        }
      }
    }
  }
}

@Composable
private fun TodayEmptyCard(
  onOpenQuickRecord: () -> Unit,
) {
  Surface(
    modifier = Modifier.fillMaxWidth(),
    shape = RoundedCornerShape(22.dp),
    color = MedSurface,
    shadowElevation = 2.dp,
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(24.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Box(
        modifier = Modifier.size(56.dp).clip(CircleShape).background(MedSurfaceMuted),
        contentAlignment = Alignment.Center,
      ) {
        Icon(Icons.Rounded.Medication, contentDescription = null, tint = MedTextPrimary, modifier = Modifier.size(28.dp))
      }
      Text("当日暂无定时提醒", style = MaterialTheme.typography.titleMedium, color = MedTextPrimary)
      Text(
        "点击右下角「+」添加药品或就诊任务。",
        style = MaterialTheme.typography.bodySmall,
        color = MedTextSecondary,
      )
      Surface(
        onClick = onOpenQuickRecord,
        shape = RoundedCornerShape(20.dp),
        color = MedRed,
      ) {
        Text(
          "立即录入",
          style = MaterialTheme.typography.labelLarge,
          color = MedSurface,
          modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
        )
      }
    }
  }
}

@Composable
private fun MedicationTaskDetailDialog(
  isFutureDate: Boolean,
  onEditPlan: (() -> Unit)?,
  item: TodayItem.MedItem,
  isHistoryMode: Boolean,
  onDismiss: () -> Unit,
  onSave: (status: String, actualTimeOfDay: String?, note: String, syncStock: Boolean) -> Unit,
) {
  var editing by remember { mutableStateOf(false) }
  var selectedStatus by remember {
    mutableStateOf(
      when {
        item.isVirtualUnrecorded && isHistoryMode -> MedStatus.TAKEN
        item.log.isPendingDose -> MedStatus.PENDING
        else -> item.log.status
      }
    )
  }
  var actualTime by remember {
    mutableStateOf(
      item.log.actualTakenAt?.let { DateUtils.formatTime(it) } ?: item.log.scheduledTimeOfDay
    )
  }
  var note by remember { mutableStateOf(item.log.note) }
  var syncStock by remember { mutableStateOf(true) }
  val needsTime = selectedStatus == MedStatus.TAKEN || selectedStatus == MedStatus.DELAYED
  val normalizedTime = if (needsTime) normalizeTimeText(actualTime) else null

  AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = MedSurface,
    title = {
      Text(
        text = if (editing) "编辑记录 · ${item.title}" else item.title,
        style = MaterialTheme.typography.titleMedium,
        color = MedTextPrimary,
      )
    },
    text = {
      Column(
        modifier = Modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Text(
          text = "${item.log.scheduledDate} ${item.log.scheduledTimeOfDay} · 单次 ${QuantityFormatter.formatWithUnit(item.log.doseAmount, item.unit)}",
          style = MaterialTheme.typography.bodySmall,
          color = MedTextSecondary,
        )

        if (!editing) {
          val status = if (item.isVirtualUnrecorded && isHistoryMode) "未记录"
            else FormPresets.statuses[selectedStatus] ?: "待服"
          val actual = item.log.actualTakenAt?.let { DateUtils.formatFullDateTime(it) } ?: "未记录"
          val remaining = item.remainingCount?.let { QuantityFormatter.formatWithUnit(it, item.unit) } ?: "未关联库存"
          Surface(color = MedSurfaceMuted, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
              Text("规格  ${item.log.specSnapshot.ifBlank { "未填写" }}")
              Text("打卡状态  $status")
              Text("实服时间  $actual")
              Text("备注  ${item.log.note.ifBlank { "无" }}")
              Text("当前余量  $remaining")
            }
          }
        } else {
          CompactDropdownField("打卡状态", FormPresets.statuses[selectedStatus] ?: "待服", FormPresets.statuses.values.toList(),
            { i, _ -> selectedStatus = FormPresets.statuses.keys.elementAt(i) })
          if (needsTime) {
            EditableDropdownField("实际服药时间", actualTime, MedicationEnums.TIME_PRESETS.asOptions(),
              { actualTime = it }, isError = normalizedTime == null)
          }
          EditableDropdownField("备注原因", note, FormPresets.logNotes.asOptions(), { note = it })

          // 历史补录/修改库存同步开关（防重复扣药）
          Surface(
            shape = RoundedCornerShape(12.dp),
            color = MedSurfaceMuted,
            modifier = Modifier.fillMaxWidth().clickable { syncStock = !syncStock },
          ) {
            Row(
              modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Checkbox(
                checked = syncStock,
                onCheckedChange = { syncStock = it },
                colors = CheckboxDefaults.colors(checkedColor = MedBlue),
                modifier = Modifier.testTag("sync_stock_checkbox"),
              )
              Column {
                Text(
                  "同步更新当前药品库存",
                  style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                  color = MedTextPrimary,
                )
                Text(
                  "若已手动校准余量，可取消勾选仅修正记录",
                  style = MaterialTheme.typography.labelSmall,
                  color = MedTextSecondary,
                )
              }
            }
          }
        }
      }
    },
    dismissButton = {
      if (editing) {
        TextButton(onClick = onDismiss) { Text("取消") }
      } else if (onEditPlan != null) {
        TextButton(onClick = onEditPlan) { Text("编辑服药计划") }
      } else if (!isFutureDate) {
        TextButton(onClick = onDismiss) { Text("关闭") }
      }
    },
    confirmButton = {
      when {
        isFutureDate -> TextButton(onClick = onDismiss) { Text("关闭") }
        !editing -> Button(onClick = { editing = true }) { Text("编辑记录") }
        else -> Button(
          enabled = selectedStatus != MedStatus.PENDING && (!needsTime || normalizedTime != null),
          onClick = { onSave(selectedStatus, normalizedTime, note.trim(), syncStock) },
          colors = ButtonDefaults.buttonColors(containerColor = MedRed),
          modifier = Modifier.testTag("save_log_status_button"),
        ) { Text("保存") }
      }
    },
  )
}
