package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.local.CourseType
import com.example.data.local.CycleUnit
import com.example.data.local.DateUtils
import com.example.data.local.DistributionMode
import com.example.data.local.FormPresets
import com.example.data.local.MedicationEnums
import com.example.data.local.MedicationSchedulePlan
import com.example.data.local.OverdueMode
import com.example.data.local.QuantityFormatter
import com.example.data.local.ScheduleDoseResolver
import com.example.data.local.ScheduleMode
import com.example.ui.components.CompactDropdownField
import com.example.ui.components.DatePickerTriggerField
import com.example.ui.components.DropdownOption
import com.example.ui.components.EditableDropdownField
import com.example.ui.components.WheelTimePickerDialog
import com.example.ui.components.asLabeledOptions
import com.example.ui.theme.MedAmberDark
import com.example.ui.theme.MedAmberSoft
import com.example.ui.theme.MedBlue
import com.example.ui.theme.MedBlueBg
import com.example.ui.theme.MedDivider
import com.example.ui.theme.MedEmptySlot
import com.example.ui.theme.MedGreenDark
import com.example.ui.theme.MedGreenSoft
import com.example.ui.theme.MedRed
import com.example.ui.theme.MedRedSoft
import com.example.ui.theme.MedSurface
import com.example.ui.theme.MedSurfaceMuted
import com.example.ui.theme.MedTextPrimary
import com.example.ui.theme.MedTextSecondary
import java.util.Calendar
import java.util.TimeZone

private data class WheelTimeTarget(
  val editingExistingTime: String?, // null = 新增时间点，非 null = 替换已有时间点
  val initialTime: String,
)

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun MedicationScheduleEditorSection(
  plan: MedicationSchedulePlan,
  unit: String,
  onPlanChange: (MedicationSchedulePlan) -> Unit,
  modifier: Modifier = Modifier,
  showDoseFields: Boolean = true,
) {
  var fixedDoseText by remember(plan.scheduleMode, plan.courseType) {
    mutableStateOf(QuantityFormatter.format(plan.fixedDoseAmount))
  }
  var specialDoseText by remember(plan.scheduleMode) {
    mutableStateOf(QuantityFormatter.format(plan.specialDoseAmount))
  }
  var regularDoseText by remember(plan.scheduleMode) {
    mutableStateOf(QuantityFormatter.format(plan.regularDoseAmount))
  }
  var yearManualText by remember(plan.cycleUnit, plan.distributionMode) {
    mutableStateOf(plan.manualSpecialOffsets.sorted().joinToString(",") { (it + 1).toString() })
  }

  val safeStart = plan.startDate.ifBlank { DateUtils.todayIso() }
  val safeEnd =
    plan.endDate.takeIf { it.isNotBlank() && it >= safeStart }
      ?: ScheduleDoseResolver.addDaysIso(safeStart, 6)
  val currentDurationDays = (ScheduleDoseResolver.daysBetween(safeStart, safeEnd) + 1).coerceAtLeast(1)

  var showStartDatePicker by remember { mutableStateOf(false) }
  var showShortTermRangePicker by remember { mutableStateOf(false) }
  var wheelTimeTarget by remember { mutableStateOf<WheelTimeTarget?>(null) }
  var showCustomOverdueWheel by remember { mutableStateOf(false) }

  val cycleLen = CycleUnit.lengthOf(plan.cycleUnit)
  val safeUnit = unit.ifBlank { "片" }
  val previewAverageDaily =
    remember(plan) { ScheduleDoseResolver.computeAverageDailyDose(plan.toEntities(0L)) }
  val isShortTerm = plan.courseType == CourseType.SHORT_TERM

  Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
    if (isShortTerm) {
      val durations = MedicationEnums.SHORT_TERM_DAY_PRESETS
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        CompactDropdownField(
          "疗程时长", "$currentDurationDays 天", durations.map { "$it 天" } + "自定义起止日期",
          { i, _ ->
            if (i == durations.size) showShortTermRangePicker = true
            else onPlanChange(plan.copy(startDate = safeStart, endDate = ScheduleDoseResolver.addDaysIso(safeStart, durations[i] - 1)))
          }, Modifier.weight(0.4f),
        )
        DatePickerTriggerField(
          "起止日期", "${safeStart.takeLast(5)} 至 ${safeEnd.takeLast(5)}", { showShortTermRangePicker = true },
          Modifier.weight(0.6f).testTag("short_term_date_range"),
        )
      }
    }

    // 1. 每日服药时间点（紧凑胶囊列表 + 单一「+ 添加服药时间」滚轮选择器入口）
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
      Text(
        text = "每日服药时间点（共 ${plan.timesOfDay.size} 次/日，点击时间可修改）",
        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
        color = MedTextPrimary,
      )

      FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        plan.timesOfDay.sorted().forEach { time ->
          Surface(
            onClick = { wheelTimeTarget = WheelTimeTarget(editingExistingTime = time, initialTime = time) },
            shape = RoundedCornerShape(12.dp),
            color = MedRedSoft,
            border = BorderStroke(1.dp, MedRed.copy(alpha = 0.45f)),
            modifier = Modifier.testTag("time_capsule_$time"),
          ) {
            Row(
              modifier =
                Modifier.padding(
                  start = 12.dp,
                  end = if (plan.timesOfDay.size > 1) 4.dp else 12.dp,
                  top = 6.dp,
                  bottom = 6.dp,
                ),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
              Icon(
                imageVector = Icons.Rounded.Schedule,
                contentDescription = null,
                tint = MedRed,
                modifier = Modifier.size(15.dp),
              )
              Text(
                text = time,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                color = MedRed,
              )
              if (plan.timesOfDay.size > 1) {
                Box(
                  modifier =
                    Modifier.minimumInteractiveComponentSize()
                      .size(24.dp)
                      .clip(RoundedCornerShape(8.dp))
                      .clickable {
                        val next = plan.timesOfDay.filterNot { it == time }
                        if (next.isNotEmpty()) onPlanChange(plan.copy(timesOfDay = next))
                      }
                      .testTag("remove_time_$time"),
                  contentAlignment = Alignment.Center,
                ) {
                  Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "删除时间 $time",
                    tint = MedRed,
                    modifier = Modifier.size(14.dp),
                  )
                }
              }
            }
          }
        }
        OutlinedButton(
          onClick = { wheelTimeTarget = WheelTimeTarget(null, suggestNextTime(plan.timesOfDay)) },
          shape = RoundedCornerShape(12.dp),
          modifier = Modifier.testTag("add_time_wheel_button"),
        ) {
          Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
          Text("添加时间", style = MaterialTheme.typography.labelLarge)
        }
      }
    }

    val fixed = isShortTerm || plan.scheduleMode == ScheduleMode.DAILY_FIXED
    val doses = FormPresets.doses(safeUnit).asLabeledOptions()
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      if (fixed && showDoseFields) {
        EditableDropdownField(
          "单次剂量", fixedDoseText, doses,
          { fixedDoseText = it; onPlanChange(plan.copy(fixedDoseAmount = QuantityFormatter.parsePositive(it) ?: 0.0)) },
          Modifier.weight(1f), safeUnit, isError = plan.fixedDoseAmount <= 0,
        )
      }
      CompactDropdownField(
        "服药说明", MedicationEnums.normalizeMealNote(plan.mealNote), MedicationEnums.MEAL_NOTES,
        { _, value -> onPlanChange(plan.copy(mealNote = value)) }, Modifier.weight(1f),
      )
    }

    // 3. 频次模式（仅长期用药提供等宽下拉切换）
    if (!isShortTerm) {
      val modeOptions =
        listOf(
          ScheduleMode.DAILY_FIXED to "每日固定",
          ScheduleMode.CYCLE_VARIABLE to "周期变频",
        )
      CompactDropdownField(
        label = "频次模式",
        selectedLabel = modeOptions.firstOrNull { it.first == plan.scheduleMode }?.second ?: "每日固定",
        options = modeOptions.map { it.second },
        onSelect = { idx, _ ->
          val mode = modeOptions[idx].first
          if (plan.scheduleMode != mode) {
            val autoOffsets =
              ScheduleDoseResolver.computeAutoEvenOffsets(
                CycleUnit.lengthOf(plan.cycleUnit),
                plan.specialDaysCount,
              )
            onPlanChange(
              plan.copy(
                scheduleMode = mode,
                manualSpecialOffsets = plan.manualSpecialOffsets.ifEmpty { autoOffsets },
              )
            )
          }
        },
      )
    }

    if (fixed) {
      if (showDoseFields) Surface(
        shape = RoundedCornerShape(12.dp),
        color = MedGreenSoft,
        modifier = Modifier.fillMaxWidth(),
      ) {
        val summaryLine =
          if (isShortTerm) {
            "共 $currentDurationDays 天（至 $safeEnd）· 每日 ${plan.timesOfDay.size} 次 · 合计 ${QuantityFormatter.formatWithUnit(previewAverageDaily, safeUnit)}/日"
          } else {
            "每日共 ${plan.timesOfDay.size} 次 · 合计 ${QuantityFormatter.formatWithUnit(previewAverageDaily, safeUnit)}/日"
          }
        Text(
          text = summaryLine,
          style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
          color = MedGreenDark,
          modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
        )
      }
    } else {
      // 周期变频配置（全部枚举使用统一紧凑下拉框）
      DatePickerTriggerField(
        label = "开始日期（周期第 1 天）",
        value = "$safeStart · 周${DateUtils.weekdayShortFromIso(safeStart)}",
        onClick = { showStartDatePicker = true },
        modifier = Modifier.testTag("schedule_start_date_button"),
      )

      val cycleOptions = listOf(CycleUnit.WEEK, CycleUnit.MONTH, CycleUnit.YEAR)
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        CompactDropdownField(
          "周期单位", CycleUnit.labelOf(plan.cycleUnit), cycleOptions.map(CycleUnit::labelOf),
          { i, _ ->
            val nextUnit = cycleOptions[i]
            val length = CycleUnit.lengthOf(nextUnit)
            val count = plan.specialDaysCount.coerceAtMost(length)
            val offsets = ScheduleDoseResolver.computeAutoEvenOffsets(length, count)
            onPlanChange(plan.copy(cycleUnit = nextUnit, specialDaysCount = count, manualSpecialOffsets = offsets))
          }, Modifier.weight(1f),
        )
        CompactDropdownField(
          "特殊天数", "${plan.specialDaysCount} 天", (1..cycleLen).map { "$it 天" },
          { i, _ ->
            val offsets = ScheduleDoseResolver.computeAutoEvenOffsets(cycleLen, i + 1)
            yearManualText = offsets.sorted().joinToString(",") { (it + 1).toString() }
            onPlanChange(plan.copy(specialDaysCount = i + 1, manualSpecialOffsets = offsets))
          }, Modifier.weight(1f),
        )
      }
      if (showDoseFields) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        EditableDropdownField(
          "特殊日剂量", specialDoseText, doses,
          { specialDoseText = it; onPlanChange(plan.copy(specialDoseAmount = QuantityFormatter.parsePositive(it) ?: 0.0)) },
          Modifier.weight(1f), safeUnit, isError = plan.specialDoseAmount <= 0,
        )
        EditableDropdownField(
          "常规日剂量", regularDoseText, listOf(DropdownOption("0 停药", "0")) + doses,
          { regularDoseText = it; onPlanChange(plan.copy(regularDoseAmount = QuantityFormatter.parseNonNegative(it) ?: -1.0)) },
          Modifier.weight(1f), safeUnit, isError = plan.regularDoseAmount < 0,
        )
      }

      val distOptions =
        listOf(
          DistributionMode.AUTO_EVEN to "自动均匀分布",
          DistributionMode.MANUAL to "手动微调",
        )
      CompactDropdownField(
        label = "分布方式",
        selectedLabel = distOptions.firstOrNull { it.first == plan.distributionMode }?.second ?: "自动均匀分布",
        options = distOptions.map { it.second },
        onSelect = { idx, _ ->
          val dist = distOptions[idx].first
          val nextOffsets =
            if (dist == DistributionMode.MANUAL && plan.manualSpecialOffsets.isEmpty()) {
              ScheduleDoseResolver.computeAutoEvenOffsets(cycleLen, plan.specialDaysCount)
            } else {
              plan.manualSpecialOffsets
            }
          yearManualText = nextOffsets.sorted().joinToString(",") { (it + 1).toString() }
          onPlanChange(plan.copy(distributionMode = dist, manualSpecialOffsets = nextOffsets))
        },
      )

      if (plan.distributionMode == DistributionMode.MANUAL) {
        when (plan.cycleUnit) {
          CycleUnit.WEEK -> {
            val weekdays =
              listOf(
                Calendar.MONDAY to "周一",
                Calendar.TUESDAY to "周二",
                Calendar.WEDNESDAY to "周三",
                Calendar.THURSDAY to "周四",
                Calendar.FRIDAY to "周五",
                Calendar.SATURDAY to "周六",
                Calendar.SUNDAY to "周日",
              )
            val startDow = ScheduleDoseResolver.offsetToWeekdayFromStart(safeStart, 0)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
              weekdays.forEach { (dow, label) ->
                val offset = ScheduleDoseResolver.weekdayToOffsetFromStart(safeStart, dow)
                val sel = offset in plan.manualSpecialOffsets
                val isStartDay = dow == startDow
                Surface(
                  onClick = {
                    val next =
                      if (sel) {
                        if (plan.manualSpecialOffsets.size > 1) plan.manualSpecialOffsets - offset
                        else plan.manualSpecialOffsets
                      } else {
                        plan.manualSpecialOffsets + offset
                      }
                    onPlanChange(plan.copy(manualSpecialOffsets = next, specialDaysCount = next.size))
                  },
                  shape = RoundedCornerShape(10.dp),
                  color = if (sel) MedRedSoft else MedSurfaceMuted,
                  border = BorderStroke(1.dp, if (sel) MedRed else MedDivider),
                ) {
                  Text(
                    text = if (isStartDay) "$label·起点" else label,
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium),
                    color = if (sel) MedRed else MedTextPrimary,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                  )
                }
              }
            }
          }

          CycleUnit.MONTH -> {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
              for (row in 0 until 5) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
                  for (col in 0 until 6) {
                    val dayNum = row * 6 + col + 1
                    val off = dayNum - 1
                    val sel = off in plan.manualSpecialOffsets
                    Surface(
                      onClick = {
                        val next =
                          if (sel) {
                            if (plan.manualSpecialOffsets.size > 1) plan.manualSpecialOffsets - off
                            else plan.manualSpecialOffsets
                          } else {
                            plan.manualSpecialOffsets + off
                          }
                        onPlanChange(plan.copy(manualSpecialOffsets = next, specialDaysCount = next.size))
                      },
                      shape = RoundedCornerShape(8.dp),
                      color = if (sel) MedRed else MedSurfaceMuted,
                      border = BorderStroke(1.dp, if (sel) MedRed else MedDivider),
                      modifier = Modifier.weight(1f),
                    ) {
                      Box(modifier = Modifier.padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                        Text(
                          text = dayNum.toString(),
                          style = MaterialTheme.typography.labelSmall.copy(fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium),
                          color = if (sel) MedSurface else MedTextPrimary,
                        )
                      }
                    }
                  }
                }
              }
            }
          }

          CycleUnit.YEAR -> {
            OutlinedTextField(
              value = yearManualText,
              onValueChange = { raw ->
                yearManualText = raw.filter { it.isDigit() || it == ',' || it == ' ' }
                val parsed =
                  yearManualText
                    .split(",")
                    .mapNotNull { it.trim().toIntOrNull() }
                    .filter { it in 1..365 }
                    .map { it - 1 }
                    .toSet()
                if (parsed.isNotEmpty()) {
                  onPlanChange(plan.copy(manualSpecialOffsets = parsed, specialDaysCount = parsed.size))
                }
              },
              label = { Text("周期内第几天（1..365，逗号分隔）") },
              placeholder = { Text("例如：1,92,183,274") },
              singleLine = true,
              modifier = Modifier.fillMaxWidth(),
            )
          }
        }
      }

      val previewItems =
        remember(
          safeStart,
          plan.cycleUnit,
          plan.specialDaysCount,
          plan.distributionMode,
          plan.manualSpecialOffsets,
        ) {
          ScheduleDoseResolver.previewSpecialDates(
            startDate = safeStart,
            cycleUnit = plan.cycleUnit,
            specialDaysCount = plan.specialDaysCount,
            distributionMode = plan.distributionMode,
            manualOffsets = plan.manualSpecialOffsets,
          )
        }
      Surface(
        shape = RoundedCornerShape(14.dp),
        color = MedBlueBg,
        border = BorderStroke(1.dp, MedBlue.copy(alpha = 0.25f)),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              text = "本轮特殊日预览（共 ${previewItems.size} 天）",
              style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
              color = MedBlue,
            )
            if (showDoseFields) Text(
              text = "折合日均 ${QuantityFormatter.formatWithUnit(previewAverageDaily, safeUnit)}",
              style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
              color = MedGreenDark,
            )
          }
          FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            previewItems.take(10).forEach { item ->
              Surface(
                shape = RoundedCornerShape(8.dp),
                color = MedSurface,
                border = BorderStroke(1.dp, MedBlue.copy(alpha = 0.25f)),
              ) {
                Text(
                  text = item.displayLabel,
                  style = MaterialTheme.typography.labelSmall,
                  color = MedTextPrimary,
                  modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                )
              }
            }
            if (previewItems.size > 10) {
              Text(
                text = "…等共 ${previewItems.size} 天",
                style = MaterialTheme.typography.labelSmall,
                color = MedTextSecondary,
                modifier = Modifier.align(Alignment.CenterVertically),
              )
            }
          }
        }
      }
    }

    // 4. 最晚时间未服响铃防漏闹钟配置（统一使用紧凑下拉框 + 滚轮时间选择）
    Surface(
      shape = RoundedCornerShape(14.dp),
      color = if (plan.overdueAlarmEnabled) MedAmberSoft else MedSurfaceMuted,
      border = BorderStroke(1.dp, if (plan.overdueAlarmEnabled) MedAmberDark.copy(alpha = 0.35f) else MedDivider),
      modifier = Modifier.fillMaxWidth(),
    ) {
      Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Icon(
              imageVector = Icons.Rounded.Alarm,
              contentDescription = null,
              tint = if (plan.overdueAlarmEnabled) MedRed else MedTextSecondary,
              modifier = Modifier.size(20.dp),
            )
            Text("最晚未服强提醒", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
          }
          Switch(
            checked = plan.overdueAlarmEnabled,
            onCheckedChange = { onPlanChange(plan.copy(overdueAlarmEnabled = it)) },
            colors =
              SwitchDefaults.colors(
                checkedThumbColor = MedSurface,
                checkedTrackColor = MedRed,
                uncheckedThumbColor = MedSurface,
                uncheckedTrackColor = MedEmptySlot,
              ),
            modifier = Modifier.testTag("overdue_alarm_switch"),
          )
        }

        if (plan.overdueAlarmEnabled) {
          val single = plan.timesOfDay.singleOrNull()
          val custom = single != null && plan.overdueMode == OverdueMode.CUSTOM_TIME
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val modes = if (single == null) listOf("宽限时长") else listOf("宽限时长", "最晚时间")
            CompactDropdownField(
              "触发方式", modes[if (custom) 1 else 0], modes,
              { i, _ ->
                if (i == 0) onPlanChange(plan.copy(overdueMode = OverdueMode.GRACE_MINUTES))
                else showCustomOverdueWheel = true
              }, Modifier.weight(1f),
            )
            if (custom) {
              val choices = (MedicationEnums.TIME_PRESETS + listOf("21:00", "23:00", plan.overdueCustomTime))
                .distinct().filter { ScheduleDoseResolver.isValidCustomOverdueTime(single, it) }.sorted()
              CompactDropdownField(
                "最晚时间", plan.overdueCustomTime, choices + "自定义时间",
                { index, time ->
                  if (index == choices.size) showCustomOverdueWheel = true
                  else onPlanChange(plan.copy(overdueCustomTime = time))
                }, Modifier.weight(1f).testTag("overdue_custom_time_button"),
              )
            } else {
              val minutes = MedicationEnums.OVERDUE_GRACE_PRESETS
              CompactDropdownField("宽限时长", "${plan.overdueGraceMinutes} 分钟", minutes.map { "$it 分钟" },
                { i, _ -> onPlanChange(plan.copy(overdueGraceMinutes = minutes[i], overdueMode = OverdueMode.GRACE_MINUTES)) },
                Modifier.weight(1f))
            }
          }
          if (custom && !ScheduleDoseResolver.isValidCustomOverdueTime(single, plan.overdueCustomTime)) {
            Text("最晚响铃时间必须晚于 $single", color = MedRed)
          }
        }
      }
    }
  }

  // 双列时/分滑动滚轮时间选择器（新增或修改每日服药时间点）
  wheelTimeTarget?.let { target ->
    WheelTimePickerDialog(
      title = if (target.editingExistingTime == null) "添加服药时间" else "修改服药时间",
      initialTime = target.initialTime,
      onDismiss = { wheelTimeTarget = null },
      onConfirm = { pickedTime ->
        val updated =
          if (target.editingExistingTime == null) {
            (plan.timesOfDay + pickedTime).distinct().sorted()
          } else {
            (plan.timesOfDay.filterNot { it == target.editingExistingTime } + pickedTime).distinct().sorted()
          }
        onPlanChange(plan.copy(timesOfDay = updated))
        wheelTimeTarget = null
      },
    )
  }

  // 自定义最晚响铃时间滚轮选择器
  if (showCustomOverdueWheel) {
    val baseTime = plan.timesOfDay.sorted().firstOrNull() ?: "08:00"
    val fallback =
      ScheduleDoseResolver.computeOverdueTimeOfDay(
        baseTime,
        OverdueMode.GRACE_MINUTES,
        plan.overdueGraceMinutes,
        "",
        1,
      ).first
    val initTime = plan.overdueCustomTime.ifBlank { fallback }
    WheelTimePickerDialog(
      title = "选择最晚响铃时间",
      initialTime = initTime,
      minExclusiveTime = baseTime,
      onDismiss = { showCustomOverdueWheel = false },
      onConfirm = { candidate ->
        onPlanChange(plan.copy(overdueMode = OverdueMode.CUSTOM_TIME, overdueCustomTime = candidate))
        showCustomOverdueWheel = false
      },
    )
  }

  if (showShortTermRangePicker) {
    val initialStartMillis = remember(safeStart) { isoToUtcPickerMillis(safeStart) }
    val initialEndMillis = remember(safeEnd) { isoToUtcPickerMillis(safeEnd) }
    val rangePickerState =
      rememberDateRangePickerState(
        initialSelectedStartDateMillis = initialStartMillis,
        initialSelectedEndDateMillis = initialEndMillis,
      )
    val startPickedMillis = rangePickerState.selectedStartDateMillis
    val endPickedMillis = rangePickerState.selectedEndDateMillis
    val previewHeadline =
      when {
        startPickedMillis != null && endPickedMillis != null -> {
          val sIso = utcPickerMillisToIso(minOf(startPickedMillis, endPickedMillis))
          val eIso = utcPickerMillisToIso(maxOf(startPickedMillis, endPickedMillis))
          val d = (ScheduleDoseResolver.daysBetween(sIso, eIso) + 1).coerceAtLeast(1)
          "$sIso 至 $eIso（共 $d 天）"
        }
        startPickedMillis != null -> {
          "${utcPickerMillisToIso(startPickedMillis)} 至 请选择结束日期"
        }
        else -> "请依次点选开始与结束日期"
      }

    DatePickerDialog(
      onDismissRequest = { showShortTermRangePicker = false },
      confirmButton = {
        TextButton(
          enabled = startPickedMillis != null,
          onClick = {
            if (startPickedMillis != null) {
              val rawEnd = endPickedMillis ?: startPickedMillis
              val sIso = utcPickerMillisToIso(minOf(startPickedMillis, rawEnd))
              val eIso = utcPickerMillisToIso(maxOf(startPickedMillis, rawEnd))
              onPlanChange(plan.copy(startDate = sIso, endDate = eIso))
              showShortTermRangePicker = false
            }
          },
        ) { Text("确定", color = if (startPickedMillis != null) MedRed else MedTextSecondary) }
      },
      dismissButton = {
        TextButton(onClick = { showShortTermRangePicker = false }) { Text("取消", color = MedTextSecondary) }
      },
    ) {
      DateRangePicker(
        state = rangePickerState,
        showModeToggle = false,
        title = {
          Text(
            text = "选择短期疗程起止日期",
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
            color = MedTextSecondary,
            modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp),
          )
        },
        headline = {
          Text(
            text = previewHeadline,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            color = MedTextPrimary,
            modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 12.dp),
          )
        },
        modifier = Modifier.height(480.dp),
      )
    }
  }

  if (showStartDatePicker) {
    val initialUtcMillis = remember(safeStart) { isoToUtcPickerMillis(safeStart) }
    val pickerState = rememberDatePickerState(initialSelectedDateMillis = initialUtcMillis)
    DatePickerDialog(
      onDismissRequest = { showStartDatePicker = false },
      confirmButton = {
        TextButton(
          onClick = {
            pickerState.selectedDateMillis?.let { millis ->
              val pickedIso = utcPickerMillisToIso(millis)
              onPlanChange(plan.copy(startDate = pickedIso))
            }
            showStartDatePicker = false
          }
        ) { Text("确定", color = MedRed) }
      },
      dismissButton = {
        TextButton(onClick = { showStartDatePicker = false }) { Text("取消", color = MedTextSecondary) }
      },
    ) {
      DatePicker(state = pickerState)
    }
  }
}

private fun suggestNextTime(existing: List<String>): String {
  val candidates = listOf("08:00", "12:00", "18:00", "20:00", "22:00", "07:30", "14:00")
  return candidates.firstOrNull { it !in existing } ?: "12:00"
}

internal fun validateSchedulePlan(plan: MedicationSchedulePlan): Boolean {
  if (plan.timesOfDay.isEmpty()) return false
  val doseValid =
    if (plan.courseType == CourseType.SHORT_TERM || plan.scheduleMode == ScheduleMode.DAILY_FIXED) {
      plan.fixedDoseAmount > 0.0
    } else {
      plan.specialDoseAmount > 0.0 &&
        plan.regularDoseAmount >= 0.0 &&
        plan.specialDaysCount in 1..CycleUnit.lengthOf(plan.cycleUnit) &&
        (plan.distributionMode != DistributionMode.MANUAL || plan.manualSpecialOffsets.isNotEmpty())
    }
  if (!doseValid) return false
  if (plan.overdueAlarmEnabled &&
    plan.timesOfDay.size == 1 &&
    plan.overdueMode == OverdueMode.CUSTOM_TIME
  ) {
    val base = plan.timesOfDay.first()
    if (!ScheduleDoseResolver.isValidCustomOverdueTime(base, plan.overdueCustomTime)) return false
  }
  return true
}

internal fun normalizeTimeText(raw: String): String? {
  val trimmed = raw.trim()
  val parts = trimmed.split(":")
  if (parts.size != 2) return null
  val h = parts[0].toIntOrNull() ?: return null
  val m = parts[1].toIntOrNull() ?: return null
  if (h !in 0..23 || m !in 0..59) return null
  return "%02d:%02d".format(h, m)
}

internal fun isoToUtcPickerMillis(iso: String): Long {
  val parts = iso.split("-")
  if (parts.size != 3) return System.currentTimeMillis()
  val y = parts[0].toIntOrNull() ?: return System.currentTimeMillis()
  val m = parts[1].toIntOrNull() ?: return System.currentTimeMillis()
  val d = parts[2].toIntOrNull() ?: return System.currentTimeMillis()
  return Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
    clear()
    set(y, m - 1, d, 0, 0, 0)
  }.timeInMillis
}

internal fun utcPickerMillisToIso(millis: Long): String {
  val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { timeInMillis = millis }
  return "%04d-%02d-%02d".format(
    cal.get(Calendar.YEAR),
    cal.get(Calendar.MONTH) + 1,
    cal.get(Calendar.DAY_OF_MONTH),
  )
}
