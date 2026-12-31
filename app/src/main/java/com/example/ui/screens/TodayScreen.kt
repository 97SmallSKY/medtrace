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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Medication
import androidx.compose.material.icons.rounded.PriorityHigh
import androidx.compose.material.icons.rounded.Restore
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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.local.CheckupStatus
import com.example.data.local.DateUtils
import com.example.data.local.MedStatus
import com.example.data.local.QuantityFormatter
import com.example.ui.DayStripItem
import com.example.ui.TodayItem
import com.example.ui.TodayTimeGroup
import com.example.ui.TodayUiState
import com.example.ui.theme.MedAmber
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
import com.example.ui.theme.MedTextTertiary

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TodayScreen(
  uiState: TodayUiState,
  onSelectDate: (String) -> Unit,
  onGoToToday: () -> Unit,
  onOpenInventory: () -> Unit,
  onOpenQuickRecord: () -> Unit,
  onToggleMed: (TodayItem.MedItem, Boolean) -> Unit,
  onSaveMedStatus: (TodayItem.MedItem, String, String?, String, Boolean) -> Unit,
  onToggleCheckup: (TodayItem.CheckupItem) -> Unit,
  onConfirmGroupAll: (TodayTimeGroup, Boolean) -> Unit,
  onRestoreSampleData: () -> Unit,
  modifier: Modifier = Modifier,
) {
  var statusDialogMed by remember { mutableStateOf<TodayItem.MedItem?>(null) }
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
          onDateClick = { showDatePicker = true },
          onGoToToday = onGoToToday,
          onOpenInventory = onOpenInventory,
        )
      }

      item(key = "week_strip", contentType = "week_strip") {
        WeekProgressStripCard(
          days = uiState.weekStrip,
          onSelectDate = onSelectDate,
        )
      }

      if (!uiState.isViewingToday) {
        item(key = "history_banner", contentType = "history_banner") {
          Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            color = MedBlueSoft.copy(alpha = 0.7f),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Text(
                text = "正在查看历史日期 · 点击条目可补录或修正状态",
                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                color = MedBlue,
              )
              Text(
                text = "回到今天",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = MedRed,
                modifier = Modifier.clickable(onClick = onGoToToday),
              )
            }
          }
        }
      }

      if (uiState.groups.isEmpty()) {
        item(key = "empty", contentType = "empty") {
          TodayEmptyCard(
            onOpenQuickRecord = onOpenQuickRecord,
            onRestoreSampleData = onRestoreSampleData,
          )
        }
      } else {
        items(
          items = uiState.groups,
          key = { "${uiState.selectedDateIso}_${it.timeOfDay}" },
          contentType = { "time_group" },
        ) { group ->
          TimeGroupSection(
            group = group,
            isPastDate = uiState.selectedDateIso < uiState.todayIso,
            onToggleMed = { item ->
              if (!uiState.isViewingToday) {
                statusDialogMed = item
              } else {
                onToggleMed(item, true)
              }
            },
            onOpenMedStatusSheet = { statusDialogMed = it },
            onToggleCheckup = onToggleCheckup,
            onConfirmAll = { onConfirmGroupAll(group, true) },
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
    MedicationStatusDialog(
      item = medItem,
      isHistoryMode = !uiState.isViewingToday,
      onDismiss = { statusDialogMed = null },
      onSave = { status, actualTime, note, syncStock ->
        onSaveMedStatus(medItem, status, actualTime, note, syncStock)
        statusDialogMed = null
      },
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
              if (pickedIso <= uiState.todayIso) {
                onSelectDate(pickedIso)
              } else {
                onSelectDate(uiState.todayIso)
              }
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
          color = MedRedSoft,
          modifier = Modifier.testTag("today_return_button"),
        ) {
          Text(
            text = "回到今天",
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
            color = MedRed,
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
            imageVector = Icons.Outlined.CalendarMonth,
            contentDescription = "选择日期",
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
private fun WeekProgressStripCard(
  days: List<DayStripItem>,
  onSelectDate: (String) -> Unit,
) {
  Surface(
    modifier = Modifier.fillMaxWidth(),
    shape = RoundedCornerShape(24.dp),
    color = MedSurface,
    shadowElevation = 2.dp,
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 10.dp),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      days.forEach { day ->
        val highlighted = day.isSelected
        Column(
          modifier =
            Modifier.width(46.dp)
              .clip(RoundedCornerShape(22.dp))
              .background(if (highlighted) MedRed else Color.Transparent)
              .clickable { onSelectDate(day.dateIso) }
              .padding(vertical = 7.dp)
              .testTag("strip_day_${day.dateIso}"),
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          Text(
            text = if (day.isToday) "今天" else day.weekdayLabel,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = if (highlighted) MedSurface else MedTextSecondary,
          )
          if (highlighted) {
            Box(
              modifier = Modifier.size(28.dp).clip(CircleShape).background(MedSurface),
              contentAlignment = Alignment.Center,
            ) {
              Text(
                text = day.dayNumber.toString(),
                style =
                  MaterialTheme.typography.labelLarge.copy(
                    fontWeight = FontWeight.Bold,
                    fontFeatureSettings = "tnum",
                  ),
                color = MedRed,
              )
            }
          } else {
            val circleColor =
              when {
                day.allCompleted -> MedGreen
                day.hasMissedOrSkipped -> MedAmber
                day.hasLogs -> MedGreen
                else -> MedSurfaceMuted
              }
            Box(
              modifier = Modifier.size(28.dp).clip(CircleShape).background(circleColor),
              contentAlignment = Alignment.Center,
            ) {
              if (day.hasLogs) {
                Icon(
                  imageVector =
                    if (day.hasMissedOrSkipped && !day.allCompleted) Icons.Rounded.Schedule
                    else Icons.Rounded.Check,
                  contentDescription = null,
                  tint = MedSurface,
                  modifier = Modifier.size(16.dp),
                )
              } else {
                Text(
                  text = day.dayNumber.toString(),
                  style = MaterialTheme.typography.labelSmall,
                  color = MedTextTertiary,
                )
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun TimeGroupSection(
  group: TodayTimeGroup,
  isPastDate: Boolean,
  onToggleMed: (TodayItem.MedItem) -> Unit,
  onOpenMedStatusSheet: (TodayItem.MedItem) -> Unit,
  onToggleCheckup: (TodayItem.CheckupItem) -> Unit,
  onConfirmAll: () -> Unit,
) {
  Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
    Row(
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      modifier = Modifier.padding(start = 2.dp),
    ) {
      Icon(
        imageVector = Icons.Outlined.Schedule,
        contentDescription = null,
        tint = MedRed,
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
        color = MedRed,
      )
    }

    Surface(
      modifier = Modifier.fillMaxWidth(),
      shape = RoundedCornerShape(22.dp),
      color = MedSurface,
      shadowElevation = 2.dp,
    ) {
      Column {
        group.items.forEachIndexed { index, item ->
          when (item) {
            is TodayItem.MedItem -> {
              val kind =
                when {
                  item.isVirtualUnrecorded && isPastDate -> TaskStatusKind.MISSED
                  item.log.status == MedStatus.TAKEN -> TaskStatusKind.DONE
                  item.log.status == MedStatus.DELAYED -> TaskStatusKind.DELAYED
                  item.log.status == MedStatus.SKIPPED -> TaskStatusKind.SKIPPED
                  item.log.status == MedStatus.MISSED -> TaskStatusKind.MISSED
                  else -> TaskStatusKind.PENDING
                }
              val statusHint =
                when {
                  item.isVirtualUnrecorded && isPastDate -> " · 未记录"
                  item.log.status == MedStatus.DELAYED -> " · 已推迟"
                  item.log.status == MedStatus.SKIPPED -> " · 已跳过"
                  item.log.status == MedStatus.MISSED -> " · 漏服"
                  item.log.actualTakenAt != null && item.log.status == MedStatus.TAKEN && isPastDate ->
                    " · 实服 ${DateUtils.formatTime(item.log.actualTakenAt)}"
                  else -> ""
                }
              val noteHint = if (item.log.note.isNotBlank()) " (${item.log.note})" else ""
              TodayTaskRow(
                icon = Icons.Rounded.Medication,
                iconBg = MedRedSoft,
                iconTint = MedRed,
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
                badgeText = null,
                badgeIsAlert = false,
                statusKind =
                  when (item.checkup.status) {
                    CheckupStatus.DONE -> TaskStatusKind.DONE
                    else -> TaskStatusKind.PENDING
                  },
                onRowClick = { onToggleCheckup(item) },
                onCheckClick = { onToggleCheckup(item) },
                checkTag = "today_check_${item.key}",
              )
          }

          if (index < group.items.lastIndex) {
            HorizontalDivider(
              modifier = Modifier.padding(start = 76.dp, end = 16.dp),
              color = MedDivider.copy(alpha = 0.65f),
            )
          }
        }

        HorizontalDivider(color = MedDivider.copy(alpha = 0.7f))

        Row(
          modifier =
            Modifier.fillMaxWidth()
              .height(48.dp)
              .clickable(enabled = !group.allDone, onClick = onConfirmAll)
              .testTag("today_confirm_all_${group.timeOfDay}"),
          horizontalArrangement = Arrangement.Center,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Icon(
            imageVector = Icons.Rounded.Check,
            contentDescription = null,
            tint = if (group.allDone) MedGreenDark else MedRed,
            modifier = Modifier.size(18.dp),
          )
          Spacer(modifier = Modifier.width(6.dp))
          Text(
            text = if (group.allDone) "本组已全部确认" else stringResource(R.string.action_confirm_all),
            style = MaterialTheme.typography.labelLarge,
            color = if (group.allDone) MedGreenDark else MedRed,
          )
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
                Modifier.border(2.dp, MedRed, CircleShape)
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
  onRestoreSampleData: () -> Unit,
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
        modifier = Modifier.size(56.dp).clip(CircleShape).background(MedRedSoft),
        contentAlignment = Alignment.Center,
      ) {
        Icon(Icons.Rounded.Medication, contentDescription = null, tint = MedRed, modifier = Modifier.size(28.dp))
      }
      Text("当日暂无定时提醒", style = MaterialTheme.typography.titleMedium, color = MedTextPrimary)
      Text(
        "点击右下角「+」一步直达录入服药计划或检查提醒，也可以恢复示例档案用于验收。",
        style = MaterialTheme.typography.bodySmall,
        color = MedTextSecondary,
      )
      Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Surface(
          onClick = onRestoreSampleData,
          shape = RoundedCornerShape(20.dp),
          color = MedSurfaceMuted,
          border = BorderStroke(1.dp, MedDivider),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Icon(Icons.Rounded.Restore, contentDescription = null, tint = MedTextPrimary, modifier = Modifier.size(16.dp))
            Text("恢复示例档案", style = MaterialTheme.typography.labelLarge, color = MedTextPrimary)
          }
        }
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
}

@Composable
private fun MedicationStatusDialog(
  item: TodayItem.MedItem,
  isHistoryMode: Boolean,
  onDismiss: () -> Unit,
  onSave: (status: String, actualTimeOfDay: String?, note: String, syncStock: Boolean) -> Unit,
) {
  var selectedStatus by remember {
    mutableStateOf(
      if (item.isVirtualUnrecorded && isHistoryMode) MedStatus.TAKEN else item.log.status
    )
  }
  var actualTime by remember {
    mutableStateOf(
      item.log.actualTakenAt?.let { DateUtils.formatTime(it) } ?: item.log.scheduledTimeOfDay
    )
  }
  var note by remember { mutableStateOf(item.log.note) }
  var syncStock by remember { mutableStateOf(true) }

  AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = MedSurface,
    title = {
      Text(
        text = if (isHistoryMode) "补录 / 修改记录 · ${item.title}" else item.title,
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

        StatusChoiceRow("已服（按时完成）", MedGreen, MedGreenSoft, selectedStatus == MedStatus.TAKEN) {
          selectedStatus = MedStatus.TAKEN
        }
        StatusChoiceRow("推迟（稍后补服）", MedAmber, MedAmberSoft, selectedStatus == MedStatus.DELAYED) {
          selectedStatus = MedStatus.DELAYED
        }
        StatusChoiceRow("跳过（本次不服）", MedTextSecondary, MedSurfaceMuted, selectedStatus == MedStatus.SKIPPED) {
          selectedStatus = MedStatus.SKIPPED
        }
        StatusChoiceRow("漏服 / 未服", MedRed, MedRedSoft, selectedStatus == MedStatus.MISSED) {
          selectedStatus = MedStatus.MISSED
        }

        if (selectedStatus == MedStatus.TAKEN || selectedStatus == MedStatus.DELAYED) {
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
          label = { Text("备注（可选，如餐后补服）") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )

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
              colors = CheckboxDefaults.colors(checkedColor = MedRed),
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
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("取消", color = MedTextSecondary) }
    },
    confirmButton = {
      Button(
        onClick = { onSave(selectedStatus, actualTime.trim(), note.trim(), syncStock) },
        colors = ButtonDefaults.buttonColors(containerColor = MedRed),
        modifier = Modifier.testTag("save_log_status_button"),
      ) {
        Text("保存")
      }
    },
  )
}

@Composable
private fun StatusChoiceRow(
  label: String,
  accent: Color,
  bg: Color,
  selected: Boolean,
  onClick: () -> Unit,
) {
  Surface(
    onClick = onClick,
    shape = RoundedCornerShape(14.dp),
    color = if (selected) bg else MedSurface,
    border = BorderStroke(1.dp, if (selected) accent else MedDivider),
    modifier = Modifier.fillMaxWidth().height(48.dp),
  ) {
    Row(
      modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Text(label, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium), color = MedTextPrimary)
      if (selected) {
        Icon(Icons.Rounded.Check, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
      }
    }
  }
}
