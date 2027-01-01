package com.example.data.local

import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import kotlin.math.floor

object ScheduleMode {
  const val DAILY_FIXED = "DAILY_FIXED"
  const val CYCLE_VARIABLE = "CYCLE_VARIABLE"
}

object CycleUnit {
  const val WEEK = "WEEK"
  const val MONTH = "MONTH"
  const val YEAR = "YEAR"

  fun lengthOf(unit: String): Int =
    when (unit) {
      MONTH -> 30
      YEAR -> 365
      else -> 7
    }

  fun labelOf(unit: String): String =
    when (unit) {
      MONTH -> "按月（30天）"
      YEAR -> "按年（365天）"
      else -> "按周（7天）"
    }
}

object DistributionMode {
  const val AUTO_EVEN = "AUTO_EVEN"
  const val MANUAL = "MANUAL"
}

data class CyclePreviewItem(
  val offset: Int,
  val dateIso: String,
  val displayLabel: String,
)

data class OverdueTriggerInfo(
  val triggerMillis: Long,
  val doseAmount: Double,
  val scheduledDateIso: String,
  val overdueTimeLabel: String,
)

data class MedicationSchedulePlan(
  val courseType: String = CourseType.LONG_TERM,
  val timesOfDay: List<String> = listOf("08:00"),
  val mealNote: String = "口服",
  val scheduleMode: String = ScheduleMode.DAILY_FIXED,
  val fixedDoseAmount: Double = 1.0,
  val startDate: String = DateUtils.todayIso(),
  val endDate: String = "",
  val cycleUnit: String = CycleUnit.WEEK,
  val specialDaysCount: Int = 2,
  val specialDoseAmount: Double = 1.0,
  val regularDoseAmount: Double = 0.0,
  val distributionMode: String = DistributionMode.AUTO_EVEN,
  val manualSpecialOffsets: Set<Int> = emptySet(),
  val overdueAlarmEnabled: Boolean = true,
  val overdueMode: String = OverdueMode.GRACE_MINUTES,
  val overdueGraceMinutes: Int = 60,
  val overdueCustomTime: String = "",
) {
  fun toEntities(medicationId: Long): List<MedicationScheduleEntity> {
    val cleanTimes =
      timesOfDay.map { it.trim() }.filter { it.matches(Regex("^\\d{2}:\\d{2}$")) }.distinct().sorted()
        .ifEmpty { listOf("08:00") }
    val safeStart = startDate.trim().ifBlank { DateUtils.todayIso() }
    val effectiveCourse =
      when (courseType) {
        CourseType.SHORT_TERM -> CourseType.SHORT_TERM
        else -> CourseType.LONG_TERM
      }
    val safeEnd =
      if (effectiveCourse == CourseType.SHORT_TERM) {
        endDate.trim().takeIf { it.isNotBlank() && it >= safeStart }
          ?: ScheduleDoseResolver.addDaysIso(safeStart, 6)
      } else {
        ""
      }
    val effectiveScheduleMode =
      if (effectiveCourse == CourseType.SHORT_TERM) ScheduleMode.DAILY_FIXED else scheduleMode
    val cycleLen = CycleUnit.lengthOf(cycleUnit)
    val safeSpecialCount = specialDaysCount.coerceIn(1, cycleLen)
    val safeSpecialDose = specialDoseAmount.coerceAtLeast(0.01)
    val safeRegularDose = regularDoseAmount.coerceAtLeast(0.0)
    val safeFixedDose = fixedDoseAmount.coerceAtLeast(0.01)
    val cleanManual = manualSpecialOffsets.filter { it in 0 until cycleLen }.toSet()
    val safeGrace = overdueGraceMinutes.coerceIn(5, 720)
    val effectiveOverdueMode =
      if (cleanTimes.size == 1 && overdueMode == OverdueMode.CUSTOM_TIME &&
        ScheduleDoseResolver.isValidCustomOverdueTime(cleanTimes.first(), overdueCustomTime)
      ) {
        OverdueMode.CUSTOM_TIME
      } else {
        OverdueMode.GRACE_MINUTES
      }
    val safeCustomOverdue =
      if (effectiveOverdueMode == OverdueMode.CUSTOM_TIME) overdueCustomTime.trim() else ""

    return cleanTimes.map { time ->
      MedicationScheduleEntity(
        medicationId = medicationId,
        timeOfDay = time,
        doseAmount = if (effectiveScheduleMode == ScheduleMode.CYCLE_VARIABLE) safeSpecialDose else safeFixedDose,
        mealNote = mealNote.trim().ifBlank { "口服" },
        startDate = safeStart,
        scheduleMode = effectiveScheduleMode,
        cycleUnit = cycleUnit,
        specialDaysCount = safeSpecialCount,
        specialDoseAmount = safeSpecialDose,
        regularDoseAmount = safeRegularDose,
        distributionMode = distributionMode,
        manualSpecialOffsets = ScheduleDoseResolver.formatManualOffsets(cleanManual),
        courseType = effectiveCourse,
        endDate = safeEnd,
        overdueAlarmEnabled = overdueAlarmEnabled,
        overdueMode = effectiveOverdueMode,
        overdueGraceMinutes = safeGrace,
        overdueCustomTime = safeCustomOverdue,
      )
    }
  }

  companion object {
    fun fromExistingSchedules(
      schedules: List<MedicationScheduleEntity>,
      fallbackDailyDosage: Double,
      fallbackMealNote: String,
    ): MedicationSchedulePlan {
      val active = schedules.filter { it.enabled && !it.isDeleted }.sortedBy { it.timeOfDay }
      if (active.isEmpty()) {
        return MedicationSchedulePlan(
          timesOfDay = listOf("08:00"),
          mealNote = fallbackMealNote.ifBlank { "口服" },
          fixedDoseAmount = fallbackDailyDosage.coerceAtLeast(0.25),
        )
      }
      val first = active.first()
      val len = CycleUnit.lengthOf(first.cycleUnit)
      val parsedManual = ScheduleDoseResolver.parseManualOffsets(first.manualSpecialOffsets, len)
      return MedicationSchedulePlan(
        courseType = if (first.courseType == CourseType.SHORT_TERM) CourseType.SHORT_TERM else CourseType.LONG_TERM,
        timesOfDay = active.map { it.timeOfDay }.distinct(),
        mealNote = first.mealNote.ifBlank { fallbackMealNote.ifBlank { "口服" } },
        scheduleMode = first.scheduleMode,
        fixedDoseAmount = first.doseAmount.coerceAtLeast(0.01),
        startDate = first.startDate.ifBlank { DateUtils.todayIso() },
        endDate = first.endDate,
        cycleUnit = first.cycleUnit,
        specialDaysCount = first.specialDaysCount.coerceIn(1, len),
        specialDoseAmount = first.specialDoseAmount.coerceAtLeast(0.01),
        regularDoseAmount = first.regularDoseAmount.coerceAtLeast(0.0),
        distributionMode = first.distributionMode,
        manualSpecialOffsets =
          if (parsedManual.isNotEmpty()) parsedManual
          else ScheduleDoseResolver.computeAutoEvenOffsets(len, first.specialDaysCount),
        overdueAlarmEnabled = first.overdueAlarmEnabled,
        overdueMode = first.overdueMode,
        overdueGraceMinutes = first.overdueGraceMinutes.coerceIn(5, 720),
        overdueCustomTime = first.overdueCustomTime,
      )
    }
  }
}

object LinkedMedIds {
  fun parse(raw: String): Set<Long> =
    raw.split(",").mapNotNull { it.trim().toLongOrNull() }.toSet()

  fun format(ids: Collection<Long>): String =
    ids.distinct().sorted().joinToString(",")
}

/**
 * 统一服药剂量与最晚响铃时间解析引擎：
 * 根据计划疗程类型（短期/长期）、起止日期与周期变频配置计算应服剂量与最晚响铃时间。
 */
object ScheduleDoseResolver {

  fun computeAutoEvenOffsets(cycleLength: Int, specialDaysCount: Int): Set<Int> {
    val safeLen = cycleLength.coerceAtLeast(1)
    val n = specialDaysCount.coerceIn(1, safeLen)
    return (0 until n).map { k -> floor(k.toDouble() * safeLen.toDouble() / n.toDouble()).toInt() }.toSet()
  }

  fun parseManualOffsets(raw: String, cycleLength: Int): Set<Int> {
    if (raw.isBlank()) return emptySet()
    return raw
      .split(",")
      .mapNotNull { it.trim().toIntOrNull() }
      .filter { it in 0 until cycleLength }
      .toSet()
  }

  fun formatManualOffsets(offsets: Set<Int>): String =
    offsets.sorted().joinToString(",")

  fun resolveSpecialOffsets(schedule: MedicationScheduleEntity): Set<Int> {
    val len = CycleUnit.lengthOf(schedule.cycleUnit)
    return if (schedule.distributionMode == DistributionMode.MANUAL) {
      val parsed = parseManualOffsets(schedule.manualSpecialOffsets, len)
      if (parsed.isEmpty()) computeAutoEvenOffsets(len, schedule.specialDaysCount) else parsed
    } else {
      computeAutoEvenOffsets(len, schedule.specialDaysCount)
    }
  }

  fun daysBetween(startIso: String, targetIso: String): Int {
    val s = parseIsoUtcDayNumber(startIso) ?: return 0
    val t = parseIsoUtcDayNumber(targetIso) ?: return 0
    return (t - s).toInt()
  }

  fun addDaysIso(startIso: String, deltaDays: Int): String {
    val base = DateUtils.parseIsoToEpoch(startIso)
    val cal = Calendar.getInstance().apply {
      timeInMillis = base
      add(Calendar.DAY_OF_YEAR, deltaDays)
    }
    return DateUtils.formatIsoDate(cal.timeInMillis)
  }

  fun isCourseEnded(schedules: List<MedicationScheduleEntity>, todayIso: String = DateUtils.todayIso()): Boolean {
    val active = schedules.filter { it.enabled && !it.isDeleted }
    if (active.isEmpty()) return false
    return active.all {
      it.courseType == CourseType.SHORT_TERM && it.endDate.isNotBlank() && todayIso > it.endDate
    }
  }

  fun parseMinutesOfDay(timeOfDay: String): Int? {
    val parts = timeOfDay.trim().split(":")
    if (parts.size != 2) return null
    val h = parts[0].toIntOrNull() ?: return null
    val m = parts[1].toIntOrNull() ?: return null
    if (h !in 0..23 || m !in 0..59) return null
    return h * 60 + m
  }

  fun formatMinutesOfDay(totalMinutes: Int): String {
    val mod = ((totalMinutes % 1440) + 1440) % 1440
    return String.format(Locale.CHINA, "%02d:%02d", mod / 60, mod % 60)
  }

  fun isValidCustomOverdueTime(reminderTime: String, customOverdueTime: String): Boolean {
    val rMin = parseMinutesOfDay(reminderTime) ?: return false
    val cMin = parseMinutesOfDay(customOverdueTime) ?: return false
    return cMin > rMin
  }

  /**
   * 计算给定提醒时间对应的最晚响铃时间，返回 (HH:mm, 跨天偏移 0 或 1)。
   */
  fun computeOverdueTimeOfDay(
    reminderTime: String,
    overdueMode: String,
    graceMinutes: Int,
    customOverdueTime: String,
    dailyTimeCount: Int,
  ): Pair<String, Int> {
    if (dailyTimeCount == 1 && overdueMode == OverdueMode.CUSTOM_TIME &&
      isValidCustomOverdueTime(reminderTime, customOverdueTime)
    ) {
      return customOverdueTime.trim() to 0
    }
    val base = parseMinutesOfDay(reminderTime) ?: (8 * 60)
    val total = base + graceMinutes.coerceIn(5, 720)
    val carryDays = total / 1440
    return formatMinutesOfDay(total) to carryDays
  }

  /**
   * 返回目标日期该时间点应服剂量；若计划未启用、一次性、早于 startDate、晚于短期 endDate 或剂量为 0，则返回 null。
   */
  fun resolveDoseForDate(schedule: MedicationScheduleEntity, targetDateIso: String): Double? {
    if (!schedule.enabled || schedule.isDeleted) return null
    if (schedule.courseType == CourseType.ONE_TIME) return null
    if (schedule.startDate.isNotBlank() && targetDateIso < schedule.startDate) return null
    if (schedule.courseType == CourseType.SHORT_TERM &&
      schedule.endDate.isNotBlank() &&
      targetDateIso > schedule.endDate
    ) {
      return null
    }

    if (schedule.scheduleMode != ScheduleMode.CYCLE_VARIABLE) {
      return schedule.doseAmount.takeIf { it > 0.0 }
    }

    val start = schedule.startDate.ifBlank { DateUtils.todayIso() }
    val diff = daysBetween(start, targetDateIso)
    if (diff < 0) return null

    val len = CycleUnit.lengthOf(schedule.cycleUnit)
    val offset = diff % len
    val specialOffsets = resolveSpecialOffsets(schedule)
    val dose = if (offset in specialOffsets) schedule.specialDoseAmount else schedule.regularDoseAmount
    return dose.takeIf { it > 0.0 }
  }

  fun computeAverageDailyDose(schedules: List<MedicationScheduleEntity>): Double {
    val active = schedules.filter { it.enabled && !it.isDeleted && it.courseType != CourseType.ONE_TIME }
    if (active.isEmpty()) return 0.0
    return active.sumOf { s ->
      if (s.scheduleMode != ScheduleMode.CYCLE_VARIABLE) {
        s.doseAmount.coerceAtLeast(0.0)
      } else {
        val len = CycleUnit.lengthOf(s.cycleUnit).toDouble()
        val specialCount = resolveSpecialOffsets(s).size.toDouble().coerceIn(0.0, len)
        val regularCount = (len - specialCount).coerceAtLeast(0.0)
        (specialCount * s.specialDoseAmount.coerceAtLeast(0.0) +
          regularCount * s.regularDoseAmount.coerceAtLeast(0.0)) / len
      }
    }
  }

  fun previewSpecialDates(
    startDate: String,
    cycleUnit: String,
    specialDaysCount: Int,
    distributionMode: String,
    manualOffsets: Set<Int>,
  ): List<CyclePreviewItem> {
    val safeStart = startDate.ifBlank { DateUtils.todayIso() }
    val len = CycleUnit.lengthOf(cycleUnit)
    val offsets =
      if (distributionMode == DistributionMode.MANUAL) {
        manualOffsets.filter { it in 0 until len }.sorted()
      } else {
        computeAutoEvenOffsets(len, specialDaysCount).sorted()
      }
    return offsets.map { off ->
      val iso = addDaysIso(safeStart, off)
      val wd = DateUtils.weekdayShortFromIso(iso)
      val shortMd = DateUtils.formatShortMonthDay(DateUtils.parseIsoToEpoch(iso))
      CyclePreviewItem(
        offset = off,
        dateIso = iso,
        displayLabel = "$shortMd(周$wd)",
      )
    }
  }

  // 每跳过一次已处理的剂量，还要能找到下一个周期的服药日。
  private fun reminderLookAheadDays(
    schedule: MedicationScheduleEntity,
    completedDateKeys: Set<Pair<Long, String>>,
  ): Int {
    val cycleDays = if (schedule.scheduleMode == ScheduleMode.CYCLE_VARIABLE) CycleUnit.lengthOf(schedule.cycleUnit) else 1
    return cycleDays * (1 + completedDateKeys.count { it.first == schedule.id })
  }

  fun findNextTriggerMillis(
    schedule: MedicationScheduleEntity,
    nowMillis: Long,
    completedDateKeys: Set<Pair<Long, String>> = emptySet(),
  ): Pair<Long, Double>? {
    if (!schedule.enabled || schedule.isDeleted || schedule.courseType == CourseType.ONE_TIME) return null
    val todayIso = DateUtils.formatIsoDate(nowMillis)
    if (schedule.courseType == CourseType.SHORT_TERM && schedule.endDate.isNotBlank() && todayIso > schedule.endDate) {
      return null
    }
    val startScanIso =
      if (schedule.startDate.isNotBlank() && schedule.startDate > todayIso) schedule.startDate
      else todayIso
    val maxLookAhead = reminderLookAheadDays(schedule, completedDateKeys)
    for (step in 0..maxLookAhead) {
      val candidateIso = addDaysIso(startScanIso, step)
      if (schedule.courseType == CourseType.SHORT_TERM &&
        schedule.endDate.isNotBlank() &&
        candidateIso > schedule.endDate
      ) {
        break
      }
      if ((schedule.id to candidateIso) in completedDateKeys) continue
      val dose = resolveDoseForDate(schedule, candidateIso) ?: continue
      val triggerAt = DateUtils.epochForIsoAndTime(candidateIso, schedule.timeOfDay)
      if (triggerAt > nowMillis) {
        return triggerAt to dose
      }
    }
    return null
  }

  /**
   * 查找从 nowMillis 起的下一次「最晚未服响铃」触发信息；跳过已处理的日期。
   */
  fun findNextOverdueTriggerMillis(
    schedule: MedicationScheduleEntity,
    nowMillis: Long,
    dailyTimeCount: Int,
    completedDateKeys: Set<Pair<Long, String>> = emptySet(),
  ): OverdueTriggerInfo? {
    if (!schedule.enabled || schedule.isDeleted || !schedule.overdueAlarmEnabled) return null
    if (schedule.courseType == CourseType.ONE_TIME) return null
    val todayIso = DateUtils.formatIsoDate(nowMillis)
    if (schedule.courseType == CourseType.SHORT_TERM && schedule.endDate.isNotBlank() && todayIso > schedule.endDate) {
      return null
    }
    val startScanIso =
      if (schedule.startDate.isNotBlank() && schedule.startDate > todayIso) schedule.startDate
      else todayIso
    val maxLookAhead = reminderLookAheadDays(schedule, completedDateKeys)
    val (overdueTime, carryDays) =
      computeOverdueTimeOfDay(
        reminderTime = schedule.timeOfDay,
        overdueMode = schedule.overdueMode,
        graceMinutes = schedule.overdueGraceMinutes,
        customOverdueTime = schedule.overdueCustomTime,
        dailyTimeCount = dailyTimeCount,
      )
    for (step in 0..maxLookAhead) {
      val candidateIso = addDaysIso(startScanIso, step)
      if (schedule.courseType == CourseType.SHORT_TERM &&
        schedule.endDate.isNotBlank() &&
        candidateIso > schedule.endDate
      ) {
        break
      }
      if ((schedule.id to candidateIso) in completedDateKeys) continue
      val dose = resolveDoseForDate(schedule, candidateIso) ?: continue
      val triggerDateIso = if (carryDays > 0) addDaysIso(candidateIso, carryDays) else candidateIso
      val triggerAt = DateUtils.epochForIsoAndTime(triggerDateIso, overdueTime)
      if (triggerAt > nowMillis) {
        return OverdueTriggerInfo(
          triggerMillis = triggerAt,
          doseAmount = dose,
          scheduledDateIso = candidateIso,
          overdueTimeLabel = overdueTime,
        )
      }
    }
    return null
  }

  fun summarizeMedicationSchedules(
    schedules: List<MedicationScheduleEntity>,
    unit: String,
    todayIso: String = DateUtils.todayIso(),
  ): String {
    val active = schedules.filter { it.enabled && !it.isDeleted }.sortedBy { it.timeOfDay }
    if (active.isEmpty()) return "未设置定时计划"
    val first = active.first()
    val timesText = active.joinToString("、") { it.timeOfDay }
    val coursePrefix =
      if (first.courseType == CourseType.SHORT_TERM && first.endDate.isNotBlank()) {
        val ended = todayIso > first.endDate
        val shortEnd = first.endDate.substring(5)
        if (ended) "【疗程已结束 · 止于$shortEnd】" else "【短期至$shortEnd】"
      } else {
        ""
      }
    val core =
      if (first.scheduleMode == ScheduleMode.CYCLE_VARIABLE) {
        val specialCount = resolveSpecialOffsets(first).size
        val unitName =
          when (first.cycleUnit) {
            CycleUnit.MONTH -> "每30天"
            CycleUnit.YEAR -> "每365天"
            else -> "每周"
          }
        val sp = QuantityFormatter.formatWithUnit(first.specialDoseAmount, unit)
        val reg =
          if (first.regularDoseAmount > 0.0) "其余${QuantityFormatter.formatWithUnit(first.regularDoseAmount, unit)}"
          else "其余停药"
        "$timesText · ${unitName}${specialCount}天服$sp，$reg"
      } else {
        val doseText = QuantityFormatter.formatWithUnit(first.doseAmount, unit)
        "$timesText · 每日固定 $doseText/次"
      }
    val overdueSuffix =
      if (first.overdueAlarmEnabled) {
        if (active.size == 1 && first.overdueMode == OverdueMode.CUSTOM_TIME && first.overdueCustomTime.isNotBlank()) {
          " · ${first.overdueCustomTime}未服响铃"
        } else {
          " · 逾${first.overdueGraceMinutes}分响铃"
        }
      } else {
        ""
      }
    return "$coursePrefix$core$overdueSuffix"
  }

  fun weekdayToOffsetFromStart(startIso: String, calendarDayOfWeek: Int): Int {
    val cal = Calendar.getInstance().apply { timeInMillis = DateUtils.parseIsoToEpoch(startIso) }
    val startDow = cal.get(Calendar.DAY_OF_WEEK)
    return (calendarDayOfWeek - startDow + 7) % 7
  }

  fun offsetToWeekdayFromStart(startIso: String, offset: Int): Int {
    val cal = Calendar.getInstance().apply {
      timeInMillis = DateUtils.parseIsoToEpoch(startIso)
      add(Calendar.DAY_OF_YEAR, offset)
    }
    return cal.get(Calendar.DAY_OF_WEEK)
  }

  private fun parseIsoUtcDayNumber(iso: String): Long? {
    val parts = iso.split("-")
    if (parts.size != 3) return null
    val y = parts[0].toIntOrNull() ?: return null
    val m = parts[1].toIntOrNull() ?: return null
    val d = parts[2].toIntOrNull() ?: return null
    val cal =
      Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
        clear()
        set(y, m - 1, d, 0, 0, 0)
      }
    return cal.timeInMillis / 86_400_000L
  }
}
