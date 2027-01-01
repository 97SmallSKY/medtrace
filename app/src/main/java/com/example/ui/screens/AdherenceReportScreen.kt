package com.example.ui.screens

import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.local.DateUtils
import com.example.data.local.MedStatus
import com.example.data.local.VitalRecordEntity
import com.example.ui.AdherenceSummary
import com.example.ui.MedMatrixRow
import com.example.ui.ReportRange
import com.example.ui.ReportStatsHelper
import com.example.ui.TodayUiState
import com.example.ui.theme.MedAmber
import com.example.ui.theme.MedBg
import com.example.ui.theme.MedBlue
import com.example.ui.theme.MedDivider
import com.example.ui.theme.MedEmptySlot
import com.example.ui.theme.MedGreen
import com.example.ui.theme.MedRed
import com.example.ui.theme.MedSurface
import com.example.ui.theme.MedSurfaceMuted
import com.example.ui.theme.MedTextPrimary
import com.example.ui.theme.MedTextSecondary
import com.example.util.PdfReportExporter
import kotlinx.coroutines.launch

@Composable
fun AdherenceReportScreen(
  uiState: TodayUiState,
  onBack: () -> Unit,
  onAskAiWithReport: (AdherenceSummary) -> Unit,
  onAddVital: (type: String, primary: Float, secondary: Float?, heartRate: Int?, scene: String, note: String) -> Unit,
  onShowMessage: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()

  var selectedRange by remember { mutableStateOf(ReportRange.LAST_30) }
  var showBloodPressure by remember { mutableStateOf(true) }
  var isExporting by remember { mutableStateOf(false) }
  var showAddVitalDialog by remember { mutableStateOf(false) }

  val summary by
    remember(uiState.allLogs, selectedRange, uiState.todayIso) {
      derivedStateOf {
        ReportStatsHelper.compute(uiState.allLogs, selectedRange, uiState.todayIso)
      }
    }

  val vitals by
    remember(showBloodPressure, uiState.bpVitals, uiState.glucoseVitals) {
      derivedStateOf { if (showBloodPressure) uiState.bpVitals else uiState.glucoseVitals }
    }

  Column(modifier = modifier.fillMaxSize().background(MedBg).statusBarsPadding()) {
    // Top bar matching Screenshot 06
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      IconButton(onClick = onBack, modifier = Modifier.testTag("report_back_button")) {
        Icon(
          imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
          contentDescription = stringResource(R.string.cd_back),
          tint = MedTextPrimary,
        )
      }
      Text(
        text = "服药依从性报告",
        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
        color = MedTextPrimary,
      )
    }

    LazyColumn(
      modifier = Modifier.weight(1f),
      contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 20.dp),
      verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
      // Segmented range switch
      item(key = "range_tabs", contentType = "range_tabs") {
        Row(
          modifier =
            Modifier.fillMaxWidth()
              .clip(RoundedCornerShape(22.dp))
              .background(MedDivider.copy(alpha = 0.55f))
              .padding(4.dp),
          horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          ReportRange.entries.forEach { range ->
            val selected = range == selectedRange
            Surface(
              onClick = { selectedRange = range },
              shape = RoundedCornerShape(18.dp),
              color = if (selected) MedSurface else Color.Transparent,
              shadowElevation = if (selected) 2.dp else 0.dp,
              modifier = Modifier.weight(1f).testTag("report_range_${range.name.lowercase()}"),
            ) {
              Box(modifier = Modifier.padding(vertical = 10.dp), contentAlignment = Alignment.Center) {
                Text(
                  text = range.label,
                  style =
                    MaterialTheme.typography.labelLarge.copy(
                      fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                    ),
                  color = if (selected) MedRed else MedTextSecondary,
                )
              }
            }
          }
        }
      }

      // KPI Summary Card
      item(key = "kpi", contentType = "kpi_card") {
        Surface(
          modifier = Modifier.fillMaxWidth(),
          shape = RoundedCornerShape(24.dp),
          color = MedSurface,
          shadowElevation = 2.dp,
        ) {
          Column(
            modifier = Modifier.fillMaxWidth().padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.Bottom,
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                  text = summary.formattedRate,
                  style =
                    MaterialTheme.typography.displaySmall.copy(
                      fontSize = 36.sp,
                      fontWeight = FontWeight.ExtraBold,
                    ),
                  color = MedTextPrimary,
                )
                Text(
                  text = "服药完成率",
                  style = MaterialTheme.typography.bodyMedium,
                  color = MedTextPrimary,
                  modifier = Modifier.padding(bottom = 5.dp),
                )
              }
              Text(
                text = summary.rangeLabel,
                style = MaterialTheme.typography.bodySmall,
                color = MedTextSecondary,
                modifier = Modifier.padding(bottom = 5.dp),
              )
            }

            Text(
              text = if (summary.hasRecords) "按时 ${summary.takenCount} 次 · 推迟已服 ${summary.delayedCount} 次"
                else "当前范围暂无已结算记录",
              style = MaterialTheme.typography.bodySmall,
              color = MedTextSecondary,
            )
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
              KpiStatCol("按时", summary.takenCount, MedGreen, Modifier.weight(1f))
              Box(modifier = Modifier.width(1.dp).height(34.dp).background(MedDivider))
              KpiStatCol("推迟已服", summary.delayedCount, MedAmber, Modifier.weight(1f))
              Box(modifier = Modifier.width(1.dp).height(34.dp).background(MedDivider))
              KpiStatCol("跳过", summary.skippedCount, MedTextSecondary, Modifier.weight(1f))
              Box(modifier = Modifier.width(1.dp).height(34.dp).background(MedDivider))
              KpiStatCol("漏服", summary.missedCount, MedRed, Modifier.weight(1f))
            }
          }
        }
      }

      // Split two-half daily medication dot matrix card matching Screenshot 06
      item(key = "matrix", contentType = "matrix_card") {
        DotMatrixCard(summary = summary)
      }

      // Vital trend chart card (BP / Glucose toggle)
      item(key = "vitals", contentType = "vitals_chart") {
        VitalTrendChartCard(
          vitals = vitals,
          isBloodPressure = showBloodPressure,
          onToggleType = { showBloodPressure = it },
          onAddVitalClick = { showAddVitalDialog = true },
        )
      }
    }

    if (showAddVitalDialog) {
      AddVitalDialog(
        initialBloodPressure = showBloodPressure,
        onDismiss = { showAddVitalDialog = false },
        onSave = onAddVital,
      )
    }

    // Bottom dual action bar matching Screenshot 06
    Surface(
      color = MedSurface,
      shadowElevation = 6.dp,
      modifier = Modifier.fillMaxWidth(),
    ) {
      Column {
        HorizontalDivider(color = MedDivider.copy(alpha = 0.6f))
        Row(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
          horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          Surface(
            onClick = {
              if (isExporting) return@Surface
              isExporting = true
              scope.launch {
                val res =
                  PdfReportExporter.exportAndBuildShareIntent(
                    context = context,
                    summary = summary,
                    medications = uiState.medications,
                    visits = uiState.allVisits,
                    orders = uiState.doctorOrders,
                    bpVitals = uiState.bpVitals,
                    glucoseVitals = uiState.glucoseVitals,
                  )
                isExporting = false
                res
                  .onSuccess { chooser: Intent -> context.startActivity(chooser) }
                  .onFailure { onShowMessage("导出 PDF 失败：${it.localizedMessage ?: "未知错误"}") }
              }
            },
            shape = RoundedCornerShape(18.dp),
            color = MedSurface,
            border = BorderStroke(1.2.dp, MedRed.copy(alpha = 0.45f)),
            modifier = Modifier.weight(1f).height(50.dp).testTag("report_export_pdf_button"),
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.Center,
            ) {
              Icon(Icons.Rounded.FileDownload, contentDescription = null, tint = MedRed, modifier = Modifier.size(19.dp))
              Spacer(modifier = Modifier.width(6.dp))
              Text(
                if (isExporting) "生成中..." else "导出复诊 PDF",
                style = MaterialTheme.typography.labelLarge,
                color = MedRed,
              )
            }
          }

          Button(
            onClick = { onAskAiWithReport(summary) },
            shape = RoundedCornerShape(18.dp),
            colors = ButtonDefaults.buttonColors(containerColor = MedRed, contentColor = MedSurface),
            modifier = Modifier.weight(1f).height(50.dp).testTag("report_ask_ai_button"),
          ) {
            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("带此报告问 AI", style = MaterialTheme.typography.labelLarge)
          }
        }
      }
    }
  }
}

@Composable
private fun KpiStatCol(label: String, count: Int, color: Color, modifier: Modifier = Modifier) {
  Column(
    modifier = modifier,
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(2.dp),
  ) {
    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
      Text(
        text = count.toString(),
        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold, fontFeatureSettings = "tnum"),
        color = color,
      )
      Text(
        text = "次",
        style = MaterialTheme.typography.labelSmall,
        color = MedTextSecondary,
        modifier = Modifier.padding(bottom = 3.dp),
      )
    }
    Text(label, style = MaterialTheme.typography.bodySmall, color = MedTextSecondary)
  }
}

@Composable
private fun DotMatrixCard(summary: AdherenceSummary) {
  val halves =
    remember(summary.dayIsos) {
      if (summary.dayIsos.size <= 15) listOf(summary.dayIsos)
      else {
        val mid = (summary.dayIsos.size + 1) / 2
        listOf(summary.dayIsos.subList(0, mid), summary.dayIsos.subList(mid, summary.dayIsos.size))
      }
    }

  Surface(
    modifier = Modifier.fillMaxWidth(),
    shape = RoundedCornerShape(24.dp),
    color = MedSurface,
    shadowElevation = 2.dp,
  ) {
    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Text(
          "每日服药记录",
          style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
          color = MedTextPrimary,
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
          Text("${summary.totalPlanned} 次计划 · ", style = MaterialTheme.typography.bodySmall, color = MedTextSecondary)
          Text(
            "漏服 ${summary.missedCount} 次",
            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
            color = if (summary.missedCount > 0) MedRed else MedGreen,
          )
        }
      }

      if (summary.medRows.isEmpty()) {
        Text("所选周期暂无服药打卡日志", style = MaterialTheme.typography.bodySmall, color = MedTextSecondary)
      } else {
        halves.forEach { halfDays ->
          MatrixHalfSection(days = halfDays, rows = summary.medRows)
        }
      }

      HorizontalDivider(color = MedDivider.copy(alpha = 0.6f))

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        LegendDot("已服", MedGreen, hollow = false)
        LegendDot("推迟已服", MedAmber, hollow = false)
        LegendDot("跳过", MedEmptySlot, hollow = false)
        LegendDot("漏服", MedRed, hollow = true)
      }
    }
  }
}

@Composable
private fun MatrixHalfSection(days: List<String>, rows: List<MedMatrixRow>) {
  Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    // Day numbers header
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
      Spacer(modifier = Modifier.width(64.dp))
      Row(modifier = Modifier.weight(1f), horizontalArrangement = Arrangement.SpaceBetween) {
        days.forEach { iso ->
          Text(
            text = DateUtils.dayNumberFromIso(iso).toString(),
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontFeatureSettings = "tnum"),
            color = MedTextSecondary,
          )
        }
      }
    }

    rows.forEach { row ->
      Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
          text = row.shortName,
          style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
          color = MedTextPrimary,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.width(64.dp),
        )
        Row(modifier = Modifier.weight(1f), horizontalArrangement = Arrangement.SpaceBetween) {
          days.forEach { iso ->
            val st = row.statusByDate[iso]
            val dotSize = 9.dp
            when (st) {
              MedStatus.TAKEN -> Box(modifier = Modifier.size(dotSize).clip(CircleShape).background(MedGreen))
              MedStatus.DELAYED -> Box(modifier = Modifier.size(dotSize).clip(CircleShape).background(MedAmber))
              MedStatus.SKIPPED -> Box(modifier = Modifier.size(dotSize).clip(CircleShape).background(MedEmptySlot))
              MedStatus.MISSED ->
                Box(
                  modifier = Modifier.size(dotSize).clip(CircleShape).border(1.8.dp, MedRed, CircleShape)
                )
              else -> Box(modifier = Modifier.size(dotSize).clip(CircleShape).background(MedSurfaceMuted))
            }
          }
        }
      }
    }
  }
}

@Composable
private fun LegendDot(label: String, color: Color, hollow: Boolean) {
  Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
    Box(
      modifier =
        Modifier.size(9.dp)
          .clip(CircleShape)
          .then(
            if (hollow) Modifier.border(1.8.dp, color, CircleShape)
            else Modifier.background(color)
          )
    )
    Text(label, style = MaterialTheme.typography.labelSmall, color = MedTextSecondary)
  }
}

@Composable
private fun VitalTrendChartCard(
  vitals: List<VitalRecordEntity>,
  isBloodPressure: Boolean,
  onToggleType: (Boolean) -> Unit,
  onAddVitalClick: () -> Unit,
) {
  Surface(
    modifier = Modifier.fillMaxWidth(),
    shape = RoundedCornerShape(24.dp),
    color = MedSurface,
    shadowElevation = 2.dp,
  ) {
    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Text(
          text = if (isBloodPressure) "血压趋势" else "血糖趋势",
          style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
          color = MedTextPrimary,
        )
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Surface(
            onClick = onAddVitalClick,
            shape = RoundedCornerShape(8.dp),
            color = com.example.ui.theme.MedRedSoft,
          ) {
            Text(
              "+ 记录",
              style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
              color = MedRed,
              modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
            )
          }
          Row(
            modifier =
              Modifier.clip(RoundedCornerShape(10.dp))
                .background(MedSurfaceMuted)
                .padding(2.dp),
          ) {
            listOf(true to "血压", false to "血糖").forEach { (bp, label) ->
              val sel = isBloodPressure == bp
              Surface(
                onClick = { onToggleType(bp) },
                shape = RoundedCornerShape(8.dp),
                color = if (sel) MedSurface else Color.Transparent,
                shadowElevation = if (sel) 1.dp else 0.dp,
              ) {
                Text(
                  label,
                  style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                  color = if (sel) MedBlue else MedTextSecondary,
                  modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                )
              }
            }
          }
        }
      }

      Text(
        text = if (isBloodPressure) "收缩压 · mmHg" else "空腹血糖 · mmol/L",
        style = MaterialTheme.typography.labelSmall,
        color = MedTextSecondary,
      )

      if (vitals.size < 2) {
        Box(
          modifier = Modifier.fillMaxWidth().height(120.dp),
          contentAlignment = Alignment.Center,
        ) {
          Text("体征记录不足，无法绘制趋势图", style = MaterialTheme.typography.bodySmall, color = MedTextSecondary)
        }
      } else {
        val values = vitals.map { it.primaryValue }
        val minVal = (values.minOrNull() ?: 0f) - (if (isBloodPressure) 4f else 0.4f)
        val maxVal = (values.maxOrNull() ?: 1f) + (if (isBloodPressure) 4f else 0.4f)
        val midVal = (minVal + maxVal) / 2f
        val lineColor = if (isBloodPressure) MedBlue else MedGreen

        Row(
          modifier = Modifier.fillMaxWidth().height(130.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Column(
            modifier = Modifier.width(34.dp).fillMaxSize().padding(vertical = 4.dp),
            verticalArrangement = Arrangement.SpaceBetween,
          ) {
            Text(
              if (isBloodPressure) maxVal.toInt().toString() else "%.1f".format(maxVal),
              style = MaterialTheme.typography.labelSmall,
              color = MedTextSecondary,
            )
            Text(
              if (isBloodPressure) midVal.toInt().toString() else "%.1f".format(midVal),
              style = MaterialTheme.typography.labelSmall,
              color = MedTextSecondary,
            )
            Text(
              if (isBloodPressure) minVal.toInt().toString() else "%.1f".format(minVal),
              style = MaterialTheme.typography.labelSmall,
              color = MedTextSecondary,
            )
          }

          Canvas(modifier = Modifier.weight(1f).fillMaxSize().padding(vertical = 8.dp)) {
            val w = size.width
            val h = size.height
            val range = (maxVal - minVal).coerceAtLeast(0.1f)
            val stepX = w / (values.size - 1).coerceAtLeast(1)

            // subtle horizontal grid lines
            listOf(0f, 0.5f, 1f).forEach { frac ->
              val y = h * frac
              drawLine(
                color = MedDivider.copy(alpha = 0.5f),
                start = Offset(0f, y),
                end = Offset(w, y),
                strokeWidth = 1.dp.toPx(),
              )
            }

            val linePath = Path()
            val fillPath = Path()
            values.forEachIndexed { idx, v ->
              val x = idx * stepX
              val y = h - ((v - minVal) / range) * h
              if (idx == 0) {
                linePath.moveTo(x, y)
                fillPath.moveTo(x, h)
                fillPath.lineTo(x, y)
              } else {
                linePath.lineTo(x, y)
                fillPath.lineTo(x, y)
              }
              if (idx == values.lastIndex) {
                fillPath.lineTo(x, h)
                fillPath.close()
              }
            }

            drawPath(
              path = fillPath,
              brush =
                Brush.verticalGradient(
                  colors = listOf(lineColor.copy(alpha = 0.25f), lineColor.copy(alpha = 0.02f))
                ),
            )
            drawPath(
              path = linePath,
              color = lineColor,
              style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
            val lastY = h - ((values.last() - minVal) / range) * h
            drawCircle(color = Color.White, radius = 6.dp.toPx(), center = Offset(w, lastY))
            drawCircle(color = lineColor, radius = 4.dp.toPx(), center = Offset(w, lastY))
          }
        }

        Row(
          modifier = Modifier.fillMaxWidth().padding(start = 34.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Text(DateUtils.formatShortMonthDay(vitals.first().measuredAt), style = MaterialTheme.typography.labelSmall, color = MedTextSecondary)
          Text(DateUtils.formatShortMonthDay(vitals[vitals.size / 2].measuredAt), style = MaterialTheme.typography.labelSmall, color = MedTextSecondary)
          Text(DateUtils.formatShortMonthDay(vitals.last().measuredAt), style = MaterialTheme.typography.labelSmall, color = MedTextSecondary)
        }
      }
    }
  }
}
