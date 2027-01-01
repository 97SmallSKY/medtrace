package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.DateRange
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Medication
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil.compose.AsyncImage
import com.example.data.local.AiAdviceEntity
import com.example.data.config.AppConfig
import com.example.data.local.AppointmentType
import com.example.data.local.CheckupRecordEntity
import com.example.data.local.CheckupStatus
import com.example.data.local.DateUtils
import com.example.data.local.DoctorOrderEntity
import com.example.data.local.LinkedMedIds
import com.example.data.local.MedStatus
import com.example.data.local.isPendingDose
import com.example.data.local.MedicalVisitEntity
import com.example.data.local.MedicationEntity
import com.example.data.local.MedicationLogEntity
import com.example.data.local.QuantityFormatter
import com.example.ui.ReportRange
import com.example.ui.ReportStatsHelper
import com.example.ui.TodayUiState
import com.example.ui.theme.MedAmber
import com.example.ui.theme.MedAmberSoft
import com.example.ui.theme.MedBg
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
import com.example.ui.theme.MedRedSoftStrong
import com.example.ui.theme.MedSurface
import com.example.ui.theme.MedSurfaceMuted
import com.example.ui.theme.MedTextPrimary
import com.example.ui.theme.MedTextSecondary
import com.example.util.AudioNotePlayer
import com.example.util.formatDurationSeconds
import java.io.File
import kotlin.math.abs
import kotlinx.coroutines.launch

internal enum class TimelineFilter(val label: String) {
  ALL("全部"),
  VISIT("就诊"),
  MED("服药"),
  ORDER("医嘱"),
  CHECKUP("就医 / 检查"),
  AI_ADVICE("AI建议"),
}

sealed interface TimelineDateRange {
  val label: String

  data class LastDays(val days: Int) : TimelineDateRange {
    override val label: String = "近 $days 天"
  }

  data class CustomRange(val startIso: String, val endIso: String) : TimelineDateRange {
    override val label: String = "${startIso.substring(5)} ~ ${endIso.substring(5)}"
  }

  data object All : TimelineDateRange {
    override val label: String = "全部"
  }

  fun includes(timestamp: Long, dateIsoFallback: String? = null): Boolean {
    val iso = dateIsoFallback ?: DateUtils.formatIsoDate(timestamp)
    return when (this) {
      is All -> true
      is LastDays -> {
        val startIso = DateUtils.offsetDaysIso(-(days - 1).coerceAtLeast(0))
        iso >= startIso
      }
      is CustomRange -> iso in startIso..endIso
    }
  }
}

internal sealed interface TimelineEvent {
  val key: String
  val timestamp: Long
  val dateIso: String
  val filter: TimelineFilter
  val dotColor: Color

  data class Visit(
    val visit: MedicalVisitEntity,
    val thumbnailPath: String?,
  ) : TimelineEvent {
    override val key: String = "visit_${visit.id}"
    override val timestamp: Long = visit.visitTime
    override val dateIso: String = DateUtils.formatIsoDate(visit.visitTime)
    override val filter: TimelineFilter = TimelineFilter.VISIT
    override val dotColor: Color = MedBlue
  }

  data class MedAggregated(
    override val dateIso: String,
    val medKey: String,
    val medName: String,
    val unit: String,
    override val timestamp: Long,
    val logs: List<MedicationLogEntity>,
    val doseFormula: String,
    val takenCount: Int,
    val delayedCount: Int,
    val skippedCount: Int,
    val missedCount: Int,
  ) : TimelineEvent {
    override val key: String = "medagg_${dateIso}_$medKey"
    override val filter: TimelineFilter = TimelineFilter.MED
    // Unified severity priority: missed (red) > delayed (amber) > normal (green)
    override val dotColor: Color =
      when {
        missedCount > 0 -> MedRed
        delayedCount > 0 -> MedAmber
        else -> MedGreen
      }
  }

  data class OrderNote(val order: DoctorOrderEntity) : TimelineEvent {
    override val key: String = "order_${order.id}"
    override val timestamp: Long = order.recordedAt
    override val dateIso: String = DateUtils.formatIsoDate(order.recordedAt)
    override val filter: TimelineFilter = TimelineFilter.ORDER
    override val dotColor: Color = MedAmber // 橙=医嘱/调整
  }

  data class Checkup(val checkup: CheckupRecordEntity) : TimelineEvent {
    override val key: String = "checkup_${checkup.id}"
    override val timestamp: Long = checkup.scheduledAt
    override val dateIso: String = checkup.scheduledDate
    override val filter: TimelineFilter = TimelineFilter.CHECKUP
    override val dotColor: Color = appointmentColor(checkup.appointmentType)
  }

  data class AiAdvice(val advice: AiAdviceEntity) : TimelineEvent {
    override val key: String = "ai_advice_${advice.id}"
    override val timestamp: Long = advice.createdAt
    override val dateIso: String = DateUtils.formatIsoDate(advice.createdAt)
    override val filter: TimelineFilter = TimelineFilter.AI_ADVICE
    override val dotColor: Color = MedPurple // 靛紫=AI建议
  }
}

internal fun buildTimelineEvents(uiState: TodayUiState): List<TimelineEvent> {
  val imageByVisit = uiState.allImages.groupBy { it.visitId }
  val medUnitMap = uiState.allMedications.associate { it.id to it.unit }
  val events = mutableListOf<TimelineEvent>()

  uiState.allVisits.forEach { visit ->
    val thumb = imageByVisit[visit.id]?.firstOrNull()?.localPath
    events.add(TimelineEvent.Visit(visit, thumb))
  }
  uiState.doctorOrders.forEach { order ->
    events.add(TimelineEvent.OrderNote(order))
  }
  uiState.allCheckups.forEach { checkup ->
    events.add(TimelineEvent.Checkup(checkup))
  }
  uiState.aiAdvice.forEach { advice ->
    events.add(TimelineEvent.AiAdvice(advice))
  }

  // Completely exclude PENDING logs from Timeline (pending stays strictly on 01 今日)
  val completedLogs = uiState.allLogs.filter { it.status != MedStatus.DELETED && !it.isPendingDose }
  val groupedLogs =
    completedLogs.groupBy { log ->
      val medKey = log.medicationId?.toString() ?: log.medicationNameSnapshot
      log.scheduledDate to medKey
    }
  groupedLogs.forEach { (keyPair, logs) ->
    if (logs.isEmpty()) return@forEach
    val (dateIso, medKey) = keyPair
    val first = logs.first()
    val unit = first.medicationId?.let { medUnitMap[it] } ?: "片"
    val doseFormula = formatDoseFormula(logs, unit)
    val latestTs = logs.maxOf { it.scheduledAt }
    events.add(
      TimelineEvent.MedAggregated(
        dateIso = dateIso,
        medKey = medKey,
        medName = first.medicationNameSnapshot,
        unit = unit,
        timestamp = latestTs,
        logs = logs,
        doseFormula = doseFormula,
        takenCount = logs.count { it.status == MedStatus.TAKEN },
        delayedCount = logs.count { it.status == MedStatus.DELAYED },
        skippedCount = logs.count { it.status == MedStatus.SKIPPED },
        missedCount = logs.count { it.status == MedStatus.MISSED },
      )
    )
  }
  return events.sortedBy { it.timestamp }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimelineScreen(
  config: AppConfig,
  uiState: TodayUiState,
  transcribingOrderId: Long? = null,
  onOpenAdherenceReport: () -> Unit,
  onUpdateVisit: (MedicalVisitEntity) -> Unit,
  onDeleteVisit: (Long) -> Unit,
  onUpdateDoctorOrder: (DoctorOrderEntity) -> Unit,
  onDeleteDoctorOrder: (Long) -> Unit,
  onTranscribeOrder: (DoctorOrderEntity) -> Unit,
  onUpdateCheckup: (CheckupRecordEntity) -> Unit,
  onDeleteCheckup: (Long) -> Unit,
  onUpdateAiAdvice: (AiAdviceEntity) -> Unit,
  onDeleteAiAdvice: (Long) -> Unit,
  onSaveMedLogStatus: (log: MedicationLogEntity, newStatus: String, actualTime: String?, note: String, syncStock: Boolean) -> Unit,
  onShowMessage: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  val lifecycleOwner = LocalLifecycleOwner.current
  val audioPlayer = remember { AudioNotePlayer() }
  val listState = rememberLazyListState()
  val coroutineScope = rememberCoroutineScope()
  var playingOrderId by remember { mutableStateOf<Long?>(null) }

  DisposableEffect(lifecycleOwner) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
        audioPlayer.stop()
        playingOrderId = null
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose {
      lifecycleOwner.lifecycle.removeObserver(observer)
      audioPlayer.stop()
    }
  }

  var activeFilter by remember { mutableStateOf(TimelineFilter.ALL) }
  var dateRange by remember { mutableStateOf<TimelineDateRange>(TimelineDateRange.LastDays(30)) }
  var selectedLocatorKey by remember { mutableStateOf<String?>(null) }
  var showCustomDaysDialog by remember { mutableStateOf(false) }
  var showDateRangePicker by remember { mutableStateOf(false) }

  // Interactive detail sheets
  var openedVisit by remember { mutableStateOf<MedicalVisitEntity?>(null) }
  var openedOrder by remember { mutableStateOf<DoctorOrderEntity?>(null) }
  var openedCheckup by remember { mutableStateOf<CheckupRecordEntity?>(null) }
  var openedAiAdvice by remember { mutableStateOf<AiAdviceEntity?>(null) }
  var openedMedAgg by remember { mutableStateOf<TimelineEvent.MedAggregated?>(null) }

  val report30 by
    remember(uiState.allLogs, uiState.todayIso) {
      derivedStateOf {
        ReportStatsHelper.compute(uiState.allLogs, ReportRange.LAST_30, uiState.todayIso)
      }
    }

  val allEvents by
    remember(
      uiState.allVisits,
      uiState.allImages,
      uiState.allLogs,
      uiState.doctorOrders,
      uiState.allCheckups,
      uiState.aiAdvice,
      uiState.allMedications,
    ) {
      derivedStateOf {
        buildTimelineEvents(uiState)
      }
    }

  // Real-time synchronized range filtering for Minimap + Event List
  val rangeEvents by
    remember(allEvents, dateRange) {
      derivedStateOf {
        allEvents.filter { dateRange.includes(it.timestamp, it.dateIso) }
      }
    }

  val filteredEvents by
    remember(rangeEvents, activeFilter) {
      derivedStateOf {
        if (activeFilter == TimelineFilter.ALL) rangeEvents
        else rangeEvents.filter { it.filter == activeFilter }
      }
    }

  val minimapPoints by
    remember(filteredEvents) {
      derivedStateOf {
        filteredEvents.map { MinimapPoint(it.key, it.timestamp, it.dotColor) }
      }
    }

  val recentVisit = remember(uiState.allVisits) { uiState.allVisits.maxByOrNull { it.visitTime } }

  // Fixed header item count before event list items:
  // 0: header, 1: adherence_summary, 2: date_range_bar, 3: minimap, 4: filter_chips
  val listHeaderOffset = 5

  Box(modifier = modifier.fillMaxSize().background(MedBg)) {
    LazyColumn(
      state = listState,
      modifier = Modifier.fillMaxSize(),
      contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      item(key = "header", contentType = "header") {
        Row(
          modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Text("时间线", style = MaterialTheme.typography.headlineLarge, color = MedTextPrimary)
        }
      }

      // Top 30-day adherence summary card matching Screenshot 04
      item(key = "adherence_summary", contentType = "adherence_summary") {
        Surface(
          onClick = onOpenAdherenceReport,
          shape = RoundedCornerShape(24.dp),
          color = MedSurface,
          shadowElevation = 2.dp,
          modifier = Modifier.fillMaxWidth().testTag("timeline_open_report_card"),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            AdherenceMiniRing(percent = report30.adherenceRatePercent, hasRecords = report30.hasRecords)
            Spacer(modifier = Modifier.width(16.dp))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
              Text(
                text = "近 30 天服药完成率",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = MedTextPrimary,
              )
              Text(
                text = report30.rangeLabel,
                style = MaterialTheme.typography.bodySmall,
                color = MedTextSecondary,
              )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
              Text(
                text = "查看完整报告",
                style = MaterialTheme.typography.labelLarge,
                color = MedBlue,
              )
              Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = MedBlue, modifier = Modifier.size(18.dp))
            }
          }
        }
        if (recentVisit != null) {
          Spacer(Modifier.height(10.dp))
          Surface(
            onClick = { openedVisit = recentVisit },
            shape = RoundedCornerShape(18.dp),
            color = MedSurface,
            modifier = Modifier.fillMaxWidth().testTag("timeline_recent_visit_card"),
          ) {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
              Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                  Text("最近一次就诊", style = MaterialTheme.typography.titleSmall, color = MedTextPrimary)
                  Text(DateUtils.formatIsoDate(recentVisit.visitTime), style = MaterialTheme.typography.labelMedium, color = MedTextSecondary)
                }
                Text("${recentVisit.hospital} · ${recentVisit.department}", style = MaterialTheme.typography.bodyMedium,
                  color = MedTextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(recentVisit.diagnosis, style = MaterialTheme.typography.bodySmall,
                  color = MedTextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
              }
              Icon(Icons.Rounded.ChevronRight, contentDescription = "查看最近就诊详情", tint = MedTextSecondary)
            }
          }
        }
      }

      // Date range chips: 近7天 / 近30天 / 全部 / 自定义近N天 / 指定时间段
      item(key = "date_range_bar", contentType = "date_range_bar") {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          item(key = "range_7") {
            RangeChip(
              label = "近 7 天",
              selected = dateRange is TimelineDateRange.LastDays && (dateRange as TimelineDateRange.LastDays).days == 7,
              onClick = {
                dateRange = TimelineDateRange.LastDays(7)
                selectedLocatorKey = null
              },
            )
          }
          item(key = "range_30") {
            RangeChip(
              label = "近 30 天",
              selected = dateRange is TimelineDateRange.LastDays && (dateRange as TimelineDateRange.LastDays).days == 30,
              onClick = {
                dateRange = TimelineDateRange.LastDays(30)
                selectedLocatorKey = null
              },
            )
          }
          item(key = "range_all") {
            RangeChip(
              label = "全部",
              selected = dateRange is TimelineDateRange.All,
              onClick = {
                dateRange = TimelineDateRange.All
                selectedLocatorKey = null
              },
            )
          }
          item(key = "range_custom_n") {
            val isCustomN =
              dateRange is TimelineDateRange.LastDays &&
                (dateRange as TimelineDateRange.LastDays).days !in setOf(7, 30)
            RangeChip(
              label = if (isCustomN) dateRange.label else "自定义近 N 天",
              selected = isCustomN,
              onClick = { showCustomDaysDialog = true },
              testTag = "timeline_custom_days_chip",
            )
          }
          item(key = "range_picker") {
            val isPicked = dateRange is TimelineDateRange.CustomRange
            Surface(
              onClick = { showDateRangePicker = true },
              shape = RoundedCornerShape(16.dp),
              color = if (isPicked) MedBlueSoft else MedSurface,
              border = BorderStroke(1.dp, if (isPicked) MedBlue else MedDivider),
              modifier = Modifier.testTag("timeline_date_range_picker_chip"),
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
              ) {
                Icon(
                  Icons.Rounded.DateRange,
                  contentDescription = null,
                  tint = if (isPicked) MedBlue else MedTextSecondary,
                  modifier = Modifier.size(14.dp),
                )
                Text(
                  text = if (isPicked) dateRange.label else "指定时间段",
                  style = MaterialTheme.typography.labelMedium.copy(fontWeight = if (isPicked) FontWeight.Bold else FontWeight.Medium),
                  color = if (isPicked) MedBlue else MedTextPrimary,
                )
              }
            }
          }
        }
      }

      // Compact collapsible horizontal capsule locator bar synced with selected date range & filter
      item(key = "overview_minimap", contentType = "overview_minimap") {
        val forceYm =
          dateRange is TimelineDateRange.All ||
            (dateRange is TimelineDateRange.LastDays && (dateRange as TimelineDateRange.LastDays).days > 45)
        TimelineOverviewMinimap(
          points = minimapPoints,
          selectedLocatorKey = selectedLocatorKey,
          forceYearMonthMode = forceYm,
          rangeLabel = "${dateRange.label} · ${filteredEvents.size} 项",
          onLocatorClick = { locatorKey, targetKey ->
            selectedLocatorKey = locatorKey
            val eventIdx = filteredEvents.indexOfFirst { it.key == targetKey }
            if (eventIdx >= 0) {
              coroutineScope.launch {
                listState.animateScrollToItem(listHeaderOffset + eventIdx)
              }
            }
          },
        )
      }

      // Horizontal category filter chips
      item(key = "filter_chips", contentType = "filter_chips") {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
          items(
            items = TimelineFilter.entries,
            key = { it.name },
            contentType = { "filter_chip" },
          ) { filter ->
            val selected = filter == activeFilter
            Surface(
              onClick = {
                activeFilter = filter
                selectedLocatorKey = null
              },
              shape = RoundedCornerShape(20.dp),
              color = if (selected) MedBlue else MedSurface,
              shadowElevation = if (selected) 2.dp else 1.dp,
              modifier = Modifier.testTag("timeline_filter_${filter.name.lowercase()}"),
            ) {
              Text(
                text = filter.label,
                style =
                  MaterialTheme.typography.labelLarge.copy(
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                  ),
                color = if (selected) MedSurface else MedTextPrimary,
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 9.dp),
              )
            }
          }
        }
      }

      if (filteredEvents.isEmpty()) {
        item(key = "empty", contentType = "empty") {
          Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(22.dp),
            color = MedSurface,
          ) {
            Column(
              modifier = Modifier.padding(24.dp),
              horizontalAlignment = Alignment.CenterHorizontally,
              verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              Text("该筛选范围内暂无记录", style = MaterialTheme.typography.titleMedium, color = MedTextPrimary)
              Text("可切换时间范围，或通过首页右下角「+」补录事件", style = MaterialTheme.typography.bodySmall, color = MedTextSecondary)
            }
          }
        }
      } else {
        items(
          items = filteredEvents,
          key = { it.key },
          contentType = { it.filter.name },
        ) { event ->
          TimelineAxisRow(
            event = event,
            allMedications = uiState.allMedications,
            isPlayingOrder = event is TimelineEvent.OrderNote && playingOrderId == event.order.id,
            isTranscribingOrder = event is TimelineEvent.OrderNote && transcribingOrderId == event.order.id,
            onCardClick = {
              when (event) {
                is TimelineEvent.Visit -> openedVisit = event.visit
                is TimelineEvent.OrderNote -> openedOrder = event.order
                is TimelineEvent.Checkup -> openedCheckup = event.checkup
                is TimelineEvent.AiAdvice -> openedAiAdvice = event.advice
                is TimelineEvent.MedAggregated -> openedMedAgg = event
              }
            },
            onTogglePlayOrder = { order ->
              val path = order.audioLocalPath ?: return@TimelineAxisRow
              if (playingOrderId == order.id) {
                audioPlayer.stop()
                playingOrderId = null
              } else {
                val res = audioPlayer.play(path) { playingOrderId = null }
                if (res.isSuccess) playingOrderId = order.id
                else onShowMessage("播放失败：文件不存在")
              }
            },
            onTranscribeOrder = { order -> onTranscribeOrder(order) },
          )
        }
      }
    }
  }

  if (showCustomDaysDialog) {
    CustomDaysInputDialog(
      initialDays = (dateRange as? TimelineDateRange.LastDays)?.days ?: 45,
      onConfirm = { days ->
        dateRange = TimelineDateRange.LastDays(days)
        selectedLocatorKey = null
        showCustomDaysDialog = false
      },
      onDismiss = { showCustomDaysDialog = false },
    )
  }

  if (showDateRangePicker) {
    val rangePickerState = rememberDateRangePickerState()
    DatePickerDialog(
      onDismissRequest = { showDateRangePicker = false },
      confirmButton = {
        Button(
          onClick = {
            val start = rangePickerState.selectedStartDateMillis
            val end = rangePickerState.selectedEndDateMillis
            if (start != null && end != null) {
              val sIso = DateUtils.parseIsoUtcToLocalIso(minOf(start, end))
              val eIso = DateUtils.parseIsoUtcToLocalIso(maxOf(start, end))
              dateRange = TimelineDateRange.CustomRange(sIso, eIso)
              selectedLocatorKey = null
              showDateRangePicker = false
            } else {
              onShowMessage("请先选择起始与结束日期")
            }
          },
          colors = ButtonDefaults.buttonColors(containerColor = MedRed),
        ) {
          Text("确定")
        }
      },
      dismissButton = {
        TextButton(onClick = { showDateRangePicker = false }) { Text("取消", color = MedTextSecondary) }
      },
    ) {
      DateRangePicker(
        state = rangePickerState,
        title = { Text("选择时间线起止日期", modifier = Modifier.padding(16.dp)) },
        modifier = Modifier.height(480.dp),
      )
    }
  }

  // Detail & edit dialogs
  openedVisit?.let { v ->
    val liveVisit = uiState.allVisits.firstOrNull { it.id == v.id } ?: v
    val imgs = uiState.allImages.filter { it.visitId == liveVisit.id }
    VisitDetailDialog(
      visit = liveVisit,
      images = imgs,
      hospitalHistory = uiState.hospitalHistory,
      onSave = onUpdateVisit,
      onDelete = onDeleteVisit,
      onDismiss = { openedVisit = null },
    )
  }

  openedOrder?.let { o ->
    val liveOrder = uiState.doctorOrders.firstOrNull { it.id == o.id } ?: o
    DoctorOrderDetailDialog(
      order = liveOrder,
      hospitalHistory = uiState.hospitalHistory,
      allMedications = uiState.allMedications,
      isPlaying = playingOrderId == liveOrder.id,
      isTranscribing = transcribingOrderId == liveOrder.id,
      onTogglePlay = {
        val path = liveOrder.audioLocalPath ?: return@DoctorOrderDetailDialog
        if (playingOrderId == liveOrder.id) {
          audioPlayer.stop()
          playingOrderId = null
        } else {
          val res = audioPlayer.play(path) { playingOrderId = null }
          if (res.isSuccess) playingOrderId = liveOrder.id
          else onShowMessage("播放失败：文件不存在")
        }
      },
      onTranscribe = { onTranscribeOrder(liveOrder) },
      onSave = onUpdateDoctorOrder,
      onDelete = onDeleteDoctorOrder,
      onDismiss = { openedOrder = null },
    )
  }

  openedCheckup?.let { c ->
    val liveCheckup = uiState.allCheckups.firstOrNull { it.id == c.id } ?: c
    CheckupDetailEditDialog(
      config = config,
      checkup = liveCheckup,
      hospitalHistory = uiState.hospitalHistory,
      onSave = onUpdateCheckup,
      onDelete = onDeleteCheckup,
      onDismiss = { openedCheckup = null },
    )
  }

  openedAiAdvice?.let { a ->
    val liveAdvice = uiState.aiAdvice.firstOrNull { it.id == a.id } ?: a
    AiAdviceDetailDialog(
      advice = liveAdvice,
      onSave = onUpdateAiAdvice,
      onDelete = onDeleteAiAdvice,
      onDismiss = { openedAiAdvice = null },
    )
  }

  openedMedAgg?.let { agg ->
    val liveLogs =
      uiState.allLogs.filter {
        it.status != MedStatus.DELETED && !it.isPendingDose &&
          it.scheduledDate == agg.dateIso &&
          (it.medicationId?.toString() ?: it.medicationNameSnapshot) == agg.medKey
      }
    MedAggregatedDetailDialog(
      dateIso = agg.dateIso,
      medicationName = agg.medName,
      unit = agg.unit,
      logs = if (liveLogs.isNotEmpty()) liveLogs else agg.logs,
      onUpdateLog = onSaveMedLogStatus,
      onDismiss = { openedMedAgg = null },
    )
  }
}

private fun formatDoseFormula(logs: List<MedicationLogEntity>, unit: String): String {
  if (logs.isEmpty()) return ""
  val firstDose = logs.first().doseAmount
  val uniformDose = logs.all { abs(it.doseAmount - firstDose) < 0.001 }
  return if (uniformDose) {
    "每次 ${QuantityFormatter.formatWithUnit(firstDose, unit)}"
  } else {
    val total = logs.sumOf { it.doseAmount }
    "共 ${QuantityFormatter.formatWithUnit(total, unit)}"
  }
}

@Composable
private fun RangeChip(
  label: String,
  selected: Boolean,
  onClick: () -> Unit,
  testTag: String? = null,
) {
  Surface(
    onClick = onClick,
    shape = RoundedCornerShape(16.dp),
    color = if (selected) MedBlueSoft else MedSurface,
    border = BorderStroke(1.dp, if (selected) MedBlue else MedDivider),
    modifier = if (testTag != null) Modifier.testTag(testTag) else Modifier,
  ) {
    Text(
      text = label,
      style = MaterialTheme.typography.labelMedium.copy(fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium),
      color = if (selected) MedBlue else MedTextPrimary,
      modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
    )
  }
}

@Composable
private fun AdherenceMiniRing(percent: Float, hasRecords: Boolean) {
  val sweep = (percent.coerceIn(0f, 100f) / 100f) * 360f
  Box(modifier = Modifier.size(60.dp), contentAlignment = Alignment.Center) {
    Canvas(modifier = Modifier.fillMaxSize()) {
      val strokeWidth = 6.5.dp.toPx()
      drawArc(
        color = MedDivider.copy(alpha = 0.55f),
        startAngle = 0f,
        sweepAngle = 360f,
        useCenter = false,
        style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
      )
      if (hasRecords && sweep > 0f) drawArc(
        color = MedGreen,
        startAngle = -90f,
        sweepAngle = sweep,
        useCenter = false,
        style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
      )
    }
    Text(
      text = if (hasRecords) "${percent.toInt()}%" else "--",
      style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum"),
      color = MedTextPrimary,
    )
  }
}

@Composable
private fun TimelineAxisRow(
  event: TimelineEvent,
  allMedications: List<MedicationEntity>,
  isPlayingOrder: Boolean,
  isTranscribingOrder: Boolean,
  onCardClick: () -> Unit,
  onTogglePlayOrder: (DoctorOrderEntity) -> Unit,
  onTranscribeOrder: (DoctorOrderEntity) -> Unit,
) {
  Row(modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
    Column(
      modifier = Modifier.width(20.dp).fillMaxHeight(),
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      Spacer(modifier = Modifier.height(6.dp))
      Box(modifier = Modifier.size(11.dp).clip(CircleShape).background(event.dotColor))
      Spacer(modifier = Modifier.height(4.dp))
      Box(modifier = Modifier.width(2.dp).weight(1f).background(MedDivider))
    }

    Spacer(modifier = Modifier.width(10.dp))

    Column(
      modifier = Modifier.weight(1f).padding(bottom = 8.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Text(
        text = DateUtils.formatMonthDayWeekday(event.timestamp),
        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
        color = MedTextSecondary,
      )

      when (event) {
        is TimelineEvent.Visit -> VisitTimelineCard(event, onCardClick)
        is TimelineEvent.MedAggregated -> MedAggregatedTimelineCard(event, onCardClick)
        is TimelineEvent.OrderNote ->
          OrderTimelineCard(
            order = event.order,
            allMedications = allMedications,
            isPlaying = isPlayingOrder,
            isTranscribing = isTranscribingOrder,
            onClick = onCardClick,
            onTogglePlay = { onTogglePlayOrder(event.order) },
            onTranscribe = { onTranscribeOrder(event.order) },
          )
        is TimelineEvent.Checkup -> CheckupTimelineCard(event.checkup, onCardClick)
        is TimelineEvent.AiAdvice -> AiAdviceTimelineCard(event.advice, onCardClick)
      }
    }
  }
}

@Composable
private fun VisitTimelineCard(item: TimelineEvent.Visit, onClick: () -> Unit) {
  Surface(
    onClick = onClick,
    modifier = Modifier.fillMaxWidth().testTag("timeline_visit_card_${item.visit.id}"),
    shape = RoundedCornerShape(22.dp),
    color = MedSurface,
    shadowElevation = 2.dp,
  ) {
    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.weight(1f)) {
          BadgeChip("就诊", MedBlueSoft, MedBlue)
          Text(
            "${item.visit.hospital} · ${item.visit.department}",
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            color = MedTextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
        Icon(Icons.Rounded.ChevronRight, contentDescription = "查看就诊详情", tint = MedTextSecondary, modifier = Modifier.size(18.dp))
      }

      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
          if (item.visit.isAiExtracted) {
            Surface(shape = RoundedCornerShape(10.dp), color = MedBlueSoft) {
              Row(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
              ) {
                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = MedBlue, modifier = Modifier.size(13.dp))
                Text("病历识别", modifier = Modifier.testTag("timeline_ocr_badge"), style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold), color = MedBlue)
              }
            }
          }
          Text(
            text = item.visit.diagnosis,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
            color = MedTextPrimary,
          )
          if (item.visit.doctorAdvice.isNotBlank()) {
            Text(
              text = item.visit.doctorAdvice,
              style = MaterialTheme.typography.bodySmall,
              color = MedTextSecondary,
              maxLines = 2,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
        if (item.thumbnailPath != null && File(item.thumbnailPath).exists()) {
          AsyncImage(
            model = File(item.thumbnailPath),
            contentDescription = "病历缩略图",
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(width = 86.dp, height = 68.dp).clip(RoundedCornerShape(12.dp)),
          )
        }
      }
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MedAggregatedTimelineCard(item: TimelineEvent.MedAggregated, onClick: () -> Unit) {
  val iconTint =
    when {
      item.missedCount > 0 -> MedRed
      item.delayedCount > 0 -> MedAmber
      else -> MedGreen
    }
  val iconBg =
    when {
      item.missedCount > 0 -> MedRedSoftStrong
      item.delayedCount > 0 -> MedAmberSoft
      else -> MedGreenSoft
    }

  Surface(
    onClick = onClick,
    modifier = Modifier.fillMaxWidth().testTag("timeline_med_card_${item.key}"),
    shape = RoundedCornerShape(22.dp),
    color = MedSurface,
    shadowElevation = 2.dp,
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Box(
        modifier = Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(iconBg),
        contentAlignment = Alignment.Center,
      ) {
        Icon(Icons.Rounded.Medication, contentDescription = null, tint = iconTint, modifier = Modifier.size(21.dp))
      }
      Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          BadgeChip("服药", iconBg, iconTint)
          Text(
            text = item.medName,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
            color = MedTextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
          )
        }
        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(6.dp),
          verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          if (item.takenCount > 0) {
            BadgeChip("已服 ${item.takenCount}", MedGreenSoft, MedGreen)
          }
          if (item.delayedCount > 0) {
            BadgeChip("推迟已服 ${item.delayedCount}", MedAmberSoft, MedAmber)
          }
          if (item.skippedCount > 0) {
            BadgeChip("跳过 ${item.skippedCount}", MedNeutralPillBg, MedTextSecondary)
          }
          if (item.missedCount > 0) {
            BadgeChip("漏服 ${item.missedCount}", MedRedSoftStrong, MedRed)
          }
          if (item.doseFormula.isNotBlank()) {
            Text(
              text = item.doseFormula,
              style = MaterialTheme.typography.labelSmall,
              color = MedTextSecondary,
              modifier = Modifier.align(Alignment.CenterVertically),
            )
          }
        }
      }
      Icon(Icons.Rounded.ChevronRight, contentDescription = "展开服药明细", tint = MedTextSecondary, modifier = Modifier.size(18.dp))
    }
  }
}

@Composable
private fun AiAdviceTimelineCard(advice: AiAdviceEntity, onClick: () -> Unit) {
  var expanded by remember(advice.id) { mutableStateOf(false) }
  var hasOverflow by remember(advice.id, advice.adviceBody) { mutableStateOf(false) }

  Surface(
    onClick = onClick,
    modifier = Modifier.fillMaxWidth().testTag("timeline_ai_advice_card_${advice.id}"),
    shape = RoundedCornerShape(22.dp),
    color = MedSurface,
    shadowElevation = 2.dp,
  ) {
    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          modifier = Modifier.weight(1f),
        ) {
          BadgeChip("AI建议", MedPurpleSoft, MedPurple)
          if (advice.sourceLabel.isNotBlank()) {
            Text(
              text = advice.sourceLabel,
              style = MaterialTheme.typography.labelSmall,
              color = MedTextSecondary,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
        Icon(Icons.Rounded.ChevronRight, contentDescription = "查看 AI 建议详情", tint = MedTextSecondary, modifier = Modifier.size(18.dp))
      }

      Text(
        text = advice.questionSummary,
        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
        color = MedTextPrimary,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
      )

      Text(
        text = advice.adviceBody,
        style = MaterialTheme.typography.bodySmall,
        color = MedTextSecondary,
        maxLines = if (expanded) Int.MAX_VALUE else 3,
        overflow = TextOverflow.Ellipsis,
        onTextLayout = { layoutResult ->
          if (!expanded && layoutResult.hasVisualOverflow) {
            hasOverflow = true
          }
        },
      )

      if (hasOverflow) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.End,
        ) {
          Surface(
            onClick = { expanded = !expanded },
            shape = CircleShape,
            color = MedPurpleSoft,
            modifier = Modifier.testTag("timeline_ai_advice_toggle_${advice.id}"),
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
              Text(
                text = if (expanded) "收起" else "查看全部",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = MedPurple,
              )
              Icon(
                imageVector = if (expanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                contentDescription = if (expanded) "收起全文" else "展开全部",
                tint = MedPurple,
                modifier = Modifier.size(14.dp),
              )
            }
          }
        }
      }
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OrderTimelineCard(
  order: DoctorOrderEntity,
  allMedications: List<MedicationEntity>,
  isPlaying: Boolean,
  isTranscribing: Boolean,
  onClick: () -> Unit,
  onTogglePlay: () -> Unit,
  onTranscribe: () -> Unit,
) {
  val linkedMeds =
    remember(order.linkedMedicationIds, allMedications) {
      val ids = LinkedMedIds.parse(order.linkedMedicationIds)
      if (ids.isEmpty()) emptyList() else allMedications.filter { it.id in ids }
    }
  Surface(
    onClick = onClick,
    modifier = Modifier.fillMaxWidth(),
    shape = RoundedCornerShape(22.dp),
    color = MedSurface,
    shadowElevation = 2.dp,
  ) {
    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        BadgeChip("医嘱", MedAmberSoft, MedAmber)
        Text(order.title, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = MedTextPrimary, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        Icon(Icons.Rounded.ChevronRight, contentDescription = "查看医嘱详情", tint = MedTextSecondary, modifier = Modifier.size(18.dp))
      }
      if (order.hospital.isNotBlank() || order.department.isNotBlank()) {
        Text(
          listOf(order.hospital, order.department).filter { it.isNotBlank() }.joinToString(" · "),
          style = MaterialTheme.typography.labelSmall,
          color = MedTextSecondary,
        )
      }
      if (linkedMeds.isNotEmpty()) {
        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(6.dp),
          verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          linkedMeds.forEach { med ->
            BadgeChip(
              label = if (med.isDeleted) "药品·${med.shortName}（停）" else "药品·${med.shortName}",
              bg = MedBlueSoft,
              fg = MedBlue,
            )
          }
        }
      }
      if (order.detail.isNotBlank()) {
        Text(order.detail, style = MaterialTheme.typography.bodySmall, color = MedTextPrimary, maxLines = 3, overflow = TextOverflow.Ellipsis)
      }
      if (order.audioLocalPath != null) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          Surface(
            onClick = onTogglePlay,
            shape = RoundedCornerShape(10.dp),
            color = if (isPlaying) MedBlueSoft else MedGreenSoft,
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Icon(
                if (isPlaying) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                contentDescription = null,
                tint = if (isPlaying) MedBlue else MedGreenDark,
                modifier = Modifier.size(16.dp),
              )
              Spacer(modifier = Modifier.width(4.dp))
              Text(
                if (isPlaying) "停止" else "播放录音 ${formatDurationSeconds(order.audioDurationSec)}",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = if (isPlaying) MedBlue else MedGreenDark,
              )
            }
          }
          Surface(
            enabled = !isTranscribing,
            onClick = onTranscribe,
            shape = RoundedCornerShape(10.dp),
            color = MedBlueBg,
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              if (isTranscribing) {
                CircularProgressIndicator(
                  modifier = Modifier.size(12.dp),
                  strokeWidth = 1.8.dp,
                  color = MedBlue,
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text("转写中…", style = MaterialTheme.typography.labelSmall, color = MedBlue)
              } else {
                Icon(Icons.Rounded.Mic, contentDescription = null, tint = MedBlue, modifier = Modifier.size(14.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                  if (order.transcriptText.isNotBlank()) "重新转写" else "录音转文字",
                  style = MaterialTheme.typography.labelSmall,
                  color = MedBlue,
                )
              }
            }
          }
        }
      }
      if (order.transcriptText.isNotBlank()) {
        Text(
          "转写：${order.transcriptText}",
          style = MaterialTheme.typography.labelSmall,
          color = MedBlue,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
  }
}

private fun appointmentColor(type: String) = when (type) {
  AppointmentType.CONSULTATION -> MedPurple
  AppointmentType.FOLLOW_UP -> MedAmber
  AppointmentType.PHYSICAL_EXAM -> MedGreenDark
  else -> MedBlue
}

@Composable
private fun CheckupTimelineCard(checkup: CheckupRecordEntity, onClick: () -> Unit) {
  val done = checkup.status == CheckupStatus.DONE
  Surface(
    onClick = onClick,
    modifier = Modifier.fillMaxWidth(),
    shape = RoundedCornerShape(22.dp),
    color = MedSurface,
    shadowElevation = 2.dp,
  ) {
    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.weight(1f)) {
          val color = appointmentColor(checkup.appointmentType)
          BadgeChip(AppointmentType.shortLabel(checkup.appointmentType), color.copy(alpha = 0.12f), color)
          Text(checkup.title, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = MedTextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        BadgeChip(
          when (checkup.status) {
            CheckupStatus.DONE -> "已完成"
            CheckupStatus.MISSED -> "未完成"
            else -> "待完成"
          },
          if (done) MedGreenSoft else MedAmberSoft,
          if (done) MedGreenDark else MedAmber,
        )
      }
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(Icons.Rounded.Science, contentDescription = null, tint = MedBlue, modifier = Modifier.size(16.dp))
        Text(
          "预约 ${checkup.scheduledDate} ${checkup.scheduledTime} · ${checkup.hospital} ${checkup.location}",
          style = MaterialTheme.typography.bodySmall,
          color = MedTextSecondary,
        )
      }
      if (checkup.resultSummary.isNotBlank()) {
        Text(
          "结果：${checkup.resultSummary}",
          style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
          color = MedTextPrimary,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
  }
}

@Composable
private fun BadgeChip(label: String, bg: Color, fg: Color) {
  Surface(shape = RoundedCornerShape(8.dp), color = bg) {
    Text(
      text = label,
      style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
      color = fg,
      modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
    )
  }
}

@Composable
private fun CustomDaysInputDialog(
  initialDays: Int,
  onConfirm: (Int) -> Unit,
  onDismiss: () -> Unit,
) {
  var text by remember { mutableStateOf(initialDays.toString()) }
  val presets = remember { listOf(14, 45, 60, 90) }
  val parsed = text.toIntOrNull()?.takeIf { it in 1..3650 }

  AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = MedSurface,
    shape = RoundedCornerShape(24.dp),
    title = { Text("自定义近 N 天", style = MaterialTheme.typography.titleMedium) },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(
          value = text,
          onValueChange = { text = it.filter(Char::isDigit).take(4) },
          label = { Text("天数（1 - 3650）") },
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
          singleLine = true,
          modifier = Modifier.fillMaxWidth().testTag("timeline_custom_days_input"),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          presets.forEach { d ->
            val sel = parsed == d
            Surface(
              onClick = { text = d.toString() },
              shape = RoundedCornerShape(10.dp),
              color = if (sel) MedBlueSoft else MedSurfaceMuted,
              border = BorderStroke(1.dp, if (sel) MedBlue else MedDivider),
              modifier = Modifier.weight(1f),
            ) {
              Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 8.dp)) {
                Text("${d}天", style = MaterialTheme.typography.labelMedium, color = if (sel) MedBlue else MedTextPrimary)
              }
            }
          }
        }
      }
    },
    confirmButton = {
      Button(
        enabled = parsed != null,
        onClick = { parsed?.let(onConfirm) },
        colors = ButtonDefaults.buttonColors(containerColor = MedRed),
      ) {
        Text("应用")
      }
    },
    dismissButton = { TextButton(onClick = onDismiss) { Text("取消", color = MedTextSecondary) } },
  )
}
