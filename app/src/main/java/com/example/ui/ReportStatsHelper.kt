package com.example.ui

import com.example.data.local.DateUtils
import com.example.data.local.MedStatus
import com.example.data.local.MedicationLogEntity
import com.example.data.local.QuantityFormatter
import java.util.Locale

enum class ReportRange(val label: String) {
  LAST_7("近 7 天"),
  LAST_30("近 30 天"),
  THIS_MONTH("本月"),
}

data class AdherenceSummary(
  val startIso: String,
  val endIso: String,
  val rangeLabel: String,
  val totalPlanned: Int,
  val takenCount: Int,
  val delayedCount: Int,
  val skippedCount: Int,
  val missedCount: Int,
  val adherenceRatePercent: Float,
  val dayIsos: List<String>,
  val medRows: List<MedMatrixRow>,
) {
  val hasRecords: Boolean get() = totalPlanned > 0
  val formattedRate: String
    get() = if (hasRecords) String.format(Locale.US, "%.1f%%", adherenceRatePercent) else "--"

  val roundedRateInt: Int
    get() = adherenceRatePercent.toInt().coerceIn(0, 100)
}

data class MedMatrixRow(
  val key: String,
  val shortName: String,
  val statusByDate: Map<String, String>,
)

object ReportStatsHelper {
  fun resolveRangeDates(range: ReportRange, todayIso: String = DateUtils.todayIso()): Pair<String, String> =
    when (range) {
      ReportRange.LAST_7 -> DateUtils.offsetDaysIso(-6) to todayIso
      ReportRange.LAST_30 -> DateUtils.offsetDaysIso(-29) to todayIso
      ReportRange.THIS_MONTH -> DateUtils.startOfCurrentMonthIso() to todayIso
    }

  fun compute(
    logs: List<MedicationLogEntity>,
    range: ReportRange,
    todayIso: String = DateUtils.todayIso(),
  ): AdherenceSummary {
    val (startIso, endIso) = resolveRangeDates(range, todayIso)
    val dayIsos = DateUtils.daysBetweenInclusive(startIso, endIso)
    val filtered = logs.filter { it.status != MedStatus.DELETED && it.scheduledDate in startIso..endIso }

    val taken = filtered.count { it.status == MedStatus.TAKEN }
    val delayedTaken = filtered.count { it.status == MedStatus.DELAYED && it.actualTakenAt != null }
    val skipped = filtered.count { it.status == MedStatus.SKIPPED }
    val missed = filtered.count { it.status == MedStatus.MISSED }
    // 已完成的计划分母包含已服/推迟/跳过/漏服（不含今天尚未到点的 PENDING）
    val settledTotal = taken + delayedTaken + skipped + missed
    val rate =
      if (settledTotal > 0) ((taken + delayedTaken).toFloat() / settledTotal.toFloat()) * 100f
      else 0f

    val medRows =
      filtered
        .groupBy { it.shortNameSnapshot }
        .entries
        .sortedBy { it.key }
        .map { (name, medLogs) ->
          val map =
            medLogs
              .groupBy { it.scheduledDate }
              .mapValues { (_, dayItems) ->
                when {
                  dayItems.any { it.status == MedStatus.MISSED } -> MedStatus.MISSED
                  dayItems.any { it.status == MedStatus.SKIPPED } -> MedStatus.SKIPPED
                  dayItems.any { it.status == MedStatus.DELAYED && it.actualTakenAt != null } -> MedStatus.DELAYED
                  dayItems.all { it.status == MedStatus.TAKEN } -> MedStatus.TAKEN
                  else -> MedStatus.PENDING
                }
              }
          MedMatrixRow(key = name, shortName = name, statusByDate = map)
        }

    return AdherenceSummary(
      startIso = startIso,
      endIso = endIso,
      rangeLabel = DateUtils.formatRangeLabel(startIso, endIso),
      totalPlanned = settledTotal,
      takenCount = taken,
      delayedCount = delayedTaken,
      skippedCount = skipped,
      missedCount = missed,
      adherenceRatePercent = rate,
      dayIsos = dayIsos,
      medRows = medRows,
    )
  }

  fun formatSummaryLine(summary: AdherenceSummary): String =
    if (!summary.hasRecords) "时间范围：${summary.rangeLabel}｜暂无有效服药记录"
    else "时间范围：${summary.rangeLabel}｜服药完成率 ${summary.formattedRate}（按时 ${summary.takenCount} / 推迟已服 ${summary.delayedCount} / 跳过 ${summary.skippedCount} / 漏服 ${summary.missedCount}）"

  fun formatActiveMedsLine(meds: List<com.example.data.local.MedicationEntity>): String =
    if (meds.isEmpty()) "无在服药品"
    else
      meds.joinToString("、") {
        "${it.name} ${it.specification}（余 ${QuantityFormatter.formatWithUnit(it.remainingCount, it.unit)}）"
      }
}
