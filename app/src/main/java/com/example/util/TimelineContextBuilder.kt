package com.example.util

import com.example.data.local.CheckupStatus
import com.example.data.local.DateUtils
import com.example.data.local.MedStatus
import com.example.data.local.QuantityFormatter
import com.example.data.local.VitalType
import com.example.ui.AdherenceSummary
import com.example.ui.ReportRange
import com.example.ui.ReportStatsHelper
import com.example.ui.TodayUiState

data class AssembledContext(
  val title: String,
  val rangeLabel: String,
  val eventCount: Int,
  val markdown: String,
)

/**
 * 时间线上下文拼装器：
 * 严格按时间从早到晚（正序）拼装用户选定范围内的就诊、医嘱、检查、服药依从性、体征与 AI 建议，
 * 供自建服务器 AI 问诊及「网页 AI 快捷复制」使用。
 */
object TimelineContextBuilder {

  fun buildForRange(
    uiState: TodayUiState,
    daysLimit: Int?, // null = 全部
    rangeLabel: String,
    reportSummary: AdherenceSummary? = null,
  ): AssembledContext {
    val startIso =
      if (daysLimit != null && daysLimit > 0) DateUtils.offsetDaysIso(-(daysLimit - 1))
      else null

    data class TimedLine(val timestamp: Long, val text: String)
    val lines = mutableListOf<TimedLine>()

    val medUnitMap = uiState.medications.associate { it.id to it.unit }

    // 1. Visits
    uiState.allVisits
      .filter { startIso == null || DateUtils.formatIsoDate(it.visitTime) >= startIso }
      .forEach { v ->
        val dt = DateUtils.formatFullDateTime(v.visitTime)
        val advicePart = if (v.doctorAdvice.isNotBlank()) "｜医嘱：${v.doctorAdvice}" else ""
        lines.add(TimedLine(v.visitTime, "- [$dt] 【就诊】${v.hospital}·${v.department}｜诊断：${v.diagnosis}$advicePart"))
      }

    // 2. Doctor order notes
    uiState.doctorOrders
      .filter { startIso == null || DateUtils.formatIsoDate(it.recordedAt) >= startIso }
      .forEach { o ->
        val dt = DateUtils.formatFullDateTime(o.recordedAt)
        val loc = listOf(o.hospital, o.department).filter { it.isNotBlank() }.joinToString("·")
        val locPart = if (loc.isNotBlank()) "（$loc）" else ""
        val transcriptPart = if (o.transcriptText.isNotBlank()) "｜录音转写：${o.transcriptText}" else ""
        lines.add(TimedLine(o.recordedAt, "- [$dt] 【医嘱记录】${o.title}$locPart：${o.detail}$transcriptPart"))
      }

    // 3. Checkups
    uiState.allCheckups
      .filter { startIso == null || it.scheduledDate >= startIso }
      .forEach { c ->
        val st =
          when (c.status) {
            CheckupStatus.DONE -> "已完成"
            CheckupStatus.MISSED -> "未完成"
            else -> "待完成"
          }
        val resPart = if (c.resultSummary.isNotBlank()) "｜结果：${c.resultSummary}" else ""
        lines.add(
          TimedLine(c.scheduledAt, "- [${c.scheduledDate} ${c.scheduledTime}] 【检查·$st】${c.title}（${c.hospital} ${c.location}）$resPart")
        )
      }

    // 4. Completed medication logs (exclude PENDING) aggregated by (date, med)
    uiState.allLogs
      .filter { it.status != MedStatus.PENDING && (startIso == null || it.scheduledDate >= startIso) }
      .groupBy { it.scheduledDate to (it.medicationId?.toString() ?: it.medicationNameSnapshot) }
      .forEach { (pair, logs) ->
        val (dateIso, _) = pair
        val first = logs.first()
        val unit = first.medicationId?.let { medUnitMap[it] } ?: "片"
        val taken = logs.count { it.status == MedStatus.TAKEN }
        val delayed = logs.count { it.status == MedStatus.DELAYED }
        val skipped = logs.count { it.status == MedStatus.SKIPPED }
        val missed = logs.count { it.status == MedStatus.MISSED }
        val parts = buildList {
          if (taken > 0) add("已服 $taken")
          if (delayed > 0) add("推迟 $delayed")
          if (skipped > 0) add("跳过 $skipped")
          if (missed > 0) add("漏服 $missed")
        }
        val dose = QuantityFormatter.formatWithUnit(first.doseAmount, unit)
        val ts = logs.minOf { it.scheduledAt }
        lines.add(TimedLine(ts, "- [$dateIso] 【服药】${first.medicationNameSnapshot}（$dose/次）：${parts.joinToString("，")}"))
      }

    // 5. Vitals
    (uiState.bpVitals + uiState.glucoseVitals)
      .filter { startIso == null || DateUtils.formatIsoDate(it.measuredAt) >= startIso }
      .forEach { vital ->
        val dt = DateUtils.formatFullDateTime(vital.measuredAt)
        val text =
          if (vital.type == VitalType.BLOOD_PRESSURE) {
            val sys = vital.primaryValue.toInt()
            val dia = vital.secondaryValue?.toInt() ?: 0
            val hr = vital.heartRate?.let { " 心率 ${it}bpm" }.orEmpty()
            "- [$dt] 【血压】$sys/$dia mmHg$hr ${vital.note}".trim()
          } else {
            "- [$dt] 【血糖】${String.format("%.1f", vital.primaryValue)} mmol/L ${vital.note}".trim()
          }
        lines.add(TimedLine(vital.measuredAt, text))
      }

    // 6. Previous AI advice
    uiState.aiAdvice
      .filter { startIso == null || DateUtils.formatIsoDate(it.createdAt) >= startIso }
      .forEach { advice ->
        val dt = DateUtils.formatFullDateTime(advice.createdAt)
        lines.add(TimedLine(advice.createdAt, "- [$dt] 【历史AI建议】${advice.questionSummary}：${advice.adviceBody.take(180)}"))
      }

    // Sort strictly oldest -> newest
    val sorted = lines.sortedBy { it.timestamp }
    val summary =
      reportSummary
        ?: ReportStatsHelper.compute(
          uiState.allLogs,
          if (daysLimit != null && daysLimit <= 7) ReportRange.LAST_7 else ReportRange.LAST_30,
          uiState.todayIso,
        )

    val activeMedsSection =
      if (uiState.medications.isEmpty()) "暂无在服药品"
      else {
        uiState.medications.joinToString("\n") { med ->
          "- ${med.name} ${med.specification}｜每日 ${QuantityFormatter.formatWithUnit(med.dailyDosage, med.unit)}｜当前余量 ${QuantityFormatter.formatWithUnit(med.remainingCount, med.unit)}｜用法：${med.dosageNote}"
        }
      }

    val md = buildString {
      appendLine("### 患者个人健康档案上下文（范围：$rangeLabel · 共 ${sorted.size} 条，按时间从早到晚正序）")
      appendLine()
      appendLine("#### 当前在服药品与余量")
      appendLine(activeMedsSection)
      appendLine()
      appendLine("#### 依从性摘要（${summary.rangeLabel}）")
      appendLine("- 服药依从率：${summary.formattedRate}（已服 ${summary.takenCount} / 推迟 ${summary.delayedCount} / 跳过 ${summary.skippedCount} / 漏服 ${summary.missedCount}）")
      appendLine()
      appendLine("#### 时间线事件（从早到晚）")
      if (sorted.isEmpty()) {
        appendLine("- 当前范围暂无历史记录")
      } else {
        sorted.forEach { appendLine(it.text) }
      }
    }.trim()

    return AssembledContext(
      title = "时间线问诊 · $rangeLabel",
      rangeLabel = rangeLabel,
      eventCount = sorted.size,
      markdown = md,
    )
  }

  fun buildWebAiPrompt(context: AssembledContext, userQuestion: String): String =
    buildString {
      appendLine("你是一位严谨、温和的家庭医生助手。请基于以下按时间从早到晚排列的个人健康记录，结合我的问题给出条理清晰、可执行的建议（如有红旗警示症状请明确提醒及时就医）。")
      appendLine()
      appendLine(context.markdown)
      appendLine()
      appendLine("#### 我的问题")
      appendLine(userQuestion.trim().ifBlank { "请综合分析我近期的病情趋势、用药依从性与复查注意事项。" })
    }.trim()
}
