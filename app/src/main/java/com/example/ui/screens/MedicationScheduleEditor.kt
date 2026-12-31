package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.local.CourseType
import com.example.data.local.CycleUnit
import com.example.data.local.DateUtils
import com.example.data.local.DistributionMode
import com.example.data.local.MedicationEntity
import com.example.data.local.MedicationEnums
import com.example.data.local.MedicationScheduleEntity
import com.example.data.local.MedicationSchedulePlan
import com.example.data.local.OverdueMode
import com.example.data.local.QuantityFormatter
import com.example.data.local.ScheduleDoseResolver
import com.example.data.local.ScheduleMode
import com.example.ui.components.CompactDropdownField
import com.example.ui.components.DatePickerTriggerField
import com.example.ui.components.FractionQuickChips
import com.example.ui.components.WheelTimePickerDialog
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
  showCourseSwitcher: Boolean = false,
) {
  var fixedDoseText by remember(plan.scheduleMode, plan.courseType) {
    mutableStateOf(QuantityFormatter.format(plan.fixedDoseAmount))
  }
  var specialCountText by remember(plan.cycleUnit) {
    mutableStateOf(plan.specialDaysCount.toString())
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
    // 0. 编辑态可选疗程下拉（短期疗程 / 长期用药）
    if (showCourseSwitcher) {
      val courseOptions = listOf(CourseType.SHORT_TERM to "短期疗程", CourseType.LONG_TERM to "长期用药")
      CompactDropdownField(
        label = "用药疗程",
        selectedLabel = CourseType.labelOf(plan.courseType),
        options = courseOptions.map { it.second },
        onSelect = { idx, _ ->
          val type = courseOptions[idx].first
          if (plan.courseType != type) {
            val nextEnd =
              if (type == CourseType.SHORT_TERM) {
                plan.endDate.takeIf { it.isNotBlank() && it >= safeStart }
                  ?: ScheduleDoseResolver.addDaysIso(safeStart, 6)
              } else ""
            onPlanChange(
              plan.copy(
                courseType = type,
                endDate = nextEnd,
                scheduleMode = if (type == CourseType.SHORT_TERM) ScheduleMode.DAILY_FIXED else plan.scheduleMode,
              )
            )
          }
        },
      )
    }

    // 0.5 短期疗程起止设置：疗程时长下拉 + 单一日历选择起止日期
    if (isShortTerm) {
      val durationPresets = MedicationEnums.SHORT_TERM_DAY_PRESETS
      val durationLabels = durationPresets.map { "$it 天" } + "自定义起止日期"
      val matchedPresetIdx = durationPresets.indexOf(currentDurationDays)
      val durationDisplay =
        if (matchedPresetIdx >= 0) "$currentDurationDays 天" else "自定义（共 $currentDurationDays 天）"

      Surface(
        shape = RoundedCornerShape(14.dp),
        color = MedBlueBg,
        border = BorderStroke(1.dp, MedBlue.copy(alpha = 0.25f)),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Text(
            text = "短期疗程起止设置（到期后自动结束并停发闹钟）",
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
            color = MedBlue,
          )
          // 第一行：等宽「疗程时长」下拉框
          CompactDropdownField(
            label = "疗程时长",
            selectedLabel = durationDisplay,
            options = durationLabels,
            onSelect = { idx, _ ->
              if (idx < durationPresets.size) {
                val days = durationPresets[idx]
                val computedEnd = ScheduleDoseResolver.addDaysIso(safeStart, days - 1)
                onPlanChange(plan.copy(startDate = safeStart, endDate = computedEnd))
              } else {
                showShortTermRangePicker = true
              }
            },
          )
          // 第二行：统一「起止日期」入口，点击在同一个日历中依次选择开始与结束日期
          DatePickerTriggerField(
            label = "起止日期（点击日历选择开始与结束）",
            value = "$safeStart  至  $safeEnd",
            onClick = { showShortTermRangePicker = true },
            modifier = Modifier.fillMaxWidth().testTag("short_term_date_range"),
          )
        }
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
      }

      OutlinedButton(
        onClick = {
          val suggested = suggestNextTime(plan.timesOfDay)
          wheelTimeTarget = WheelTimeTarget(editingExistingTime = null, initialTime = suggested)
        },
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, MedRed.copy(alpha = 0.55f)),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = MedRed),
        modifier = Modifier.fillMaxWidth().testTag("add_time_wheel_button"),
      ) {
        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text("添加服药时间", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
      }
    }

    // 2. 服药说明（统一紧凑下拉框）
    val normalizedMealNote = MedicationEnums.normalizeMealNote(plan.mealNote)
    CompactDropdownField(
      label = "服药说明",
      selectedLabel = normalizedMealNote,
      options = MedicationEnums.MEAL_NOTES,
      onSelect = { _, chosen -> onPlanChange(plan.copy(mealNote = chosen)) },
    )

    // 3. 频次与剂量模式（仅长期用药提供等宽下拉切换）
    if (!isShortTerm) {
      val modeOptions =
        listOf(
          ScheduleMode.DAILY_FIXED to "每日固定（默认）",
          ScheduleMode.CYCLE_VARIABLE to "周期变频",
        )
      CompactDropdownField(
        label = "频次与剂量模式",
        selectedLabel = modeOptions.firstOrNull { it.first == plan.scheduleMode }?.second ?: "每日固定（默认）",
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

    if (isShortTerm || plan.scheduleMode == ScheduleMode.DAILY_FIXED) {
      OutlinedTextField(
        value = fixedDoseText,
        onValueChange = { raw ->
          val cleaned = filterDecimalInput(raw)
          fixedDoseText = cleaned
          QuantityFormatter.parsePositive(cleaned)?.let { parsed ->
            onPlanChange(plan.copy(fixedDoseAmount = parsed))
          }
        },
        label = { Text("单次剂量（支持小数）") },
        suffix = { Text(safeUnit, color = MedTextSecondary) },
        isError = fixedDoseText.isNotEmpty() && QuantityFormatter.parsePositive(fixedDoseText) == null,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
      )
      FractionQuickChips(
        currentText = fixedDoseText,
        onSelect = { selected ->
          fixedDoseText = selected
          QuantityFormatter.parsePositive(selected)?.let { parsed ->
            onPlanChange(plan.copy(fixedDoseAmount = parsed))
          }
        },
      )
      Surface(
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
      CompactDropdownField(
        label = "周期单位",
        selectedLabel = CycleUnit.labelOf(plan.cycleUnit),
        options = cycleOptions.map { CycleUnit.labelOf(it) },
        onSelect = { idx, _ ->
          val unitCode = cycleOptions[idx]
          val nextLen = CycleUnit.lengthOf(unitCode)
          val nextN = plan.specialDaysCount.coerceIn(1, nextLen)
          val auto = ScheduleDoseResolver.computeAutoEvenOffsets(nextLen, nextN)
          specialCountText = nextN.toString()
          yearManualText = auto.sorted().joinToString(",") { (it + 1).toString() }
          onPlanChange(
            plan.copy(
              cycleUnit = unitCode,
              specialDaysCount = nextN,
              manualSpecialOffsets = auto,
            )
          )
        },
      )

      OutlinedTextField(
        value = specialCountText,
        onValueChange = { raw ->
          val digits = raw.filter(Char::isDigit).take(3)
          specialCountText = digits
          val parsed = digits.toIntOrNull()?.coerceIn(1, cycleLen)
          if (parsed != null) {
            val auto = ScheduleDoseResolver.computeAutoEvenOffsets(cycleLen, parsed)
            onPlanChange(
              plan.copy(
                specialDaysCount = parsed,
                manualSpecialOffsets =
                  if (plan.distributionMode == DistributionMode.AUTO_EVEN) auto
                  else plan.manualSpecialOffsets,
              )
            )
          }
        },
        label = { Text("每周期特殊服药天数 N（1..$cycleLen）") },
        suffix = { Text("天", color = MedTextSecondary) },
        isError = specialCountText.toIntOrNull()?.let { it !in 1..cycleLen } ?: true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
      )

      OutlinedTextField(
        value = specialDoseText,
        onValueChange = { raw ->
          val cleaned = filterDecimalInput(raw)
          specialDoseText = cleaned
          QuantityFormatter.parsePositive(cleaned)?.let { v ->
            onPlanChange(plan.copy(specialDoseAmount = v))
          }
        },
        label = { Text("特殊日单次剂量（必须 > 0）") },
        suffix = { Text(safeUnit, color = MedTextSecondary) },
        isError = specialDoseText.isNotEmpty() && QuantityFormatter.parsePositive(specialDoseText) == null,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
      )
      FractionQuickChips(
        currentText = specialDoseText,
        onSelect = { sel ->
          specialDoseText = sel
          QuantityFormatter.parsePositive(sel)?.let { v ->
            onPlanChange(plan.copy(specialDoseAmount = v))
          }
        },
      )

      OutlinedTextField(
        value = regularDoseText,
        onValueChange = { raw ->
          val cleaned = filterDecimalInput(raw)
          regularDoseText = cleaned
          QuantityFormatter.parseNonNegative(cleaned)?.let { v ->
            onPlanChange(plan.copy(regularDoseAmount = v))
          }
        },
        label = { Text("其余常规日单次剂量（填 0 表示停药）") },
        suffix = { Text(safeUnit, color = MedTextSecondary) },
        isError = regularDoseText.isNotEmpty() && QuantityFormatter.parseNonNegative(regularDoseText) == null,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
      )

      val distOptions =
        listOf(
          DistributionMode.AUTO_EVEN to "自动均匀分布",
          DistributionMode.MANUAL to "手动微调",
        )
      CompactDropdownField(
        label = "特殊日分布方式",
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
                    specialCountText = next.size.toString()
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
                        specialCountText = next.size.toString()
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
                  specialCountText = parsed.size.toString()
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
            Text(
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
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
              Text(
                text = "最晚时间未服响铃（强提醒）",
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                color = MedTextPrimary,
              )
              Text(
                text = "超时未打卡将持续响铃震动，手动确认才停",
                style = MaterialTheme.typography.labelSmall,
                color = MedTextSecondary,
              )
            }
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
          val sortedTimes = plan.timesOfDay.sorted()
          val singleTime = sortedTimes.size == 1

          if (singleTime) {
            val overdueModeOptions =
              listOf(
                OverdueMode.GRACE_MINUTES to "按宽限时长",
                OverdueMode.CUSTOM_TIME to "自定义最晚时间",
              )
            CompactDropdownField(
              label = "响铃触发方式",
              selectedLabel = overdueModeOptions.firstOrNull { it.first == plan.overdueMode }?.second ?: "按宽限时长",
              options = overdueModeOptions.map { it.second },
              onSelect = { idx, _ ->
                val mode = overdueModeOptions[idx].first
                if (plan.overdueMode != mode) {
                  val defaultCustom =
                    plan.overdueCustomTime.takeIf {
                      ScheduleDoseResolver.isValidCustomOverdueTime(sortedTimes.first(), it)
                    }
                      ?: ScheduleDoseResolver.computeOverdueTimeOfDay(
                        sortedTimes.first(),
                        OverdueMode.GRACE_MINUTES,
                        plan.overdueGraceMinutes,
                        "",
                        1,
                      ).first
                  onPlanChange(plan.copy(overdueMode = mode, overdueCustomTime = defaultCustom))
                }
              },
            )
          }

          if (singleTime && plan.overdueMode == OverdueMode.CUSTOM_TIME) {
            val baseTime = sortedTimes.first()
            val effectiveCustom =
              plan.overdueCustomTime.ifBlank {
                ScheduleDoseResolver.computeOverdueTimeOfDay(
                  baseTime,
                  OverdueMode.GRACE_MINUTES,
                  plan.overdueGraceMinutes,
                  "",
                  1,
                ).first
              }
            val customValid = ScheduleDoseResolver.isValidCustomOverdueTime(baseTime, effectiveCustom)
            DatePickerTriggerField(
              label = "具体最晚响铃时间（需晚于 $baseTime）",
              value = effectiveCustom,
              onClick = { showCustomOverdueWheel = true },
              modifier = Modifier.testTag("overdue_custom_time_button"),
            )
            if (!customValid) {
              Text(
                text = "最晚响铃时间必须严格晚于提醒时间 $baseTime",
                style = MaterialTheme.typography.labelSmall,
                color = MedRed,
              )
            }
          } else {
            val gracePresets = MedicationEnums.OVERDUE_GRACE_PRESETS
            val graceLabels = gracePresets.map { "$it 分钟" }
            val currentGraceLabel =
              if (plan.overdueGraceMinutes in gracePresets) "${plan.overdueGraceMinutes} 分钟"
              else "${plan.overdueGraceMinutes} 分钟"
            CompactDropdownField(
              label = "最晚响铃宽限时长",
              selectedLabel = currentGraceLabel,
              options = graceLabels,
              onSelect = { idx, _ ->
                onPlanChange(
                  plan.copy(
                    overdueGraceMinutes = gracePresets[idx],
                    overdueMode = OverdueMode.GRACE_MINUTES,
                  )
                )
              },
            )

            val previewPairs =
              sortedTimes.joinToString(" · ") { t ->
                val (deadline, carry) =
                  ScheduleDoseResolver.computeOverdueTimeOfDay(
                    reminderTime = t,
                    overdueMode = OverdueMode.GRACE_MINUTES,
                    graceMinutes = plan.overdueGraceMinutes,
                    customOverdueTime = "",
                    dailyTimeCount = sortedTimes.size,
                  )
                if (carry > 0) "$t→次日$deadline" else "$t→$deadline"
              }
            Text(
              text = "最晚响铃预览：$previewPairs",
              style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
              color = MedAmberDark,
            )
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

@Composable
fun EditMedicationScheduleDialog(
  medication: MedicationEntity,
  existingSchedules: List<MedicationScheduleEntity>,
  onDismiss: () -> Unit,
  onSave: (MedicationSchedulePlan) -> Unit,
) {
  var plan by remember(medication.id, existingSchedules) {
    val initial =
      MedicationSchedulePlan.fromExistingSchedules(
        schedules = existingSchedules,
        fallbackDailyDosage = medication.dailyDosage,
        fallbackMealNote = MedicationEnums.normalizeMealNote(medication.dosageNote),
      )
    mutableStateOf(initial.copy(mealNote = MedicationEnums.normalizeMealNote(initial.mealNote)))
  }

  val isValid = validateSchedulePlan(plan)

  AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = MedSurface,
    shape = RoundedCornerShape(24.dp),
    title = {
      Column {
        Text("编辑服药计划 · ${medication.shortName}", style = MaterialTheme.typography.titleMedium)
        Text(
          "修改仅影响今日未打卡及未来日期，历史依从记录完整保留",
          style = MaterialTheme.typography.labelSmall,
          color = MedTextSecondary,
        )
      }
    },
    text = {
      Column(
        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        MedicationScheduleEditorSection(
          plan = plan,
          unit = medication.unit,
          onPlanChange = { plan = it },
          showCourseSwitcher = true,
        )
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("取消", color = MedTextSecondary) }
    },
    confirmButton = {
      Button(
        enabled = isValid,
        onClick = { onSave(plan) },
        colors = ButtonDefaults.buttonColors(containerColor = MedRed),
        modifier = Modifier.testTag("save_medication_schedule_button"),
      ) {
        Text("保存计划")
      }
    },
  )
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
