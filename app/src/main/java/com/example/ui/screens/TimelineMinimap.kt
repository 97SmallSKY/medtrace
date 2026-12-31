package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.local.DateUtils
import com.example.ui.theme.MedDivider
import com.example.ui.theme.MedRed
import com.example.ui.theme.MedRedSoft
import com.example.ui.theme.MedSurface
import com.example.ui.theme.MedSurfaceMuted
import com.example.ui.theme.MedTextPrimary
import com.example.ui.theme.MedTextSecondary
import java.util.Calendar

data class MinimapPoint(
  val eventKey: String,
  val timestamp: Long,
  val dotColor: Color,
)

private data class TimelineLocatorCapsule(
  val key: String,
  val label: String,
  val year: Int,
  val count: Int,
  val colors: List<Color>,
  val targetEventKey: String,
)

/**
 * 极简紧凑的时间线定位胶囊条（支持一键收起/展开）：
 * - 跨度 > 45 天（或「全部」）：年份切换芯片（仅跨年时显示）+ 月份定位胶囊（如 2026年12月、11月）
 * - 跨度 ≤ 45 天：按有记录的日期展示紧凑日期胶囊（如 12/31、12/20、12/16）
 * 点击任意胶囊立即平滑滚动定位到对应时间段。
 */
@Composable
fun TimelineOverviewMinimap(
  points: List<MinimapPoint>,
  selectedLocatorKey: String?,
  forceYearMonthMode: Boolean,
  rangeLabel: String,
  onLocatorClick: (locatorKey: String, targetEventKey: String) -> Unit,
  modifier: Modifier = Modifier,
) {
  var expanded by remember { mutableStateOf(true) }

  val spanDays =
    remember(points) {
      if (points.size < 2) 0L
      else {
        val minTs = points.minOf { it.timestamp }
        val maxTs = points.maxOf { it.timestamp }
        ((maxTs - minTs) / (24L * 60L * 60L * 1000L)).coerceAtLeast(0L)
      }
    }

  val useYearMonthMode = forceYearMonthMode || spanDays > 45L

  val capsules =
    remember(points, useYearMonthMode) {
      if (points.isEmpty()) emptyList()
      else {
        val cal = Calendar.getInstance()
        if (useYearMonthMode) {
          val distinctYears =
            points.map {
              cal.timeInMillis = it.timestamp
              cal.get(Calendar.YEAR)
            }.distinct()
          val showYearInLabel = distinctYears.size > 1
          points
            .groupBy { pt ->
              cal.timeInMillis = pt.timestamp
              cal.get(Calendar.YEAR) to (cal.get(Calendar.MONTH) + 1)
            }
            .map { (ym, list) ->
              val (year, month) = ym
              val newest = list.maxBy { it.timestamp }
              TimelineLocatorCapsule(
                key = String.format("%04d-%02d", year, month),
                label = if (showYearInLabel || month == 12 || month == 1) "${year}年${month}月" else "${month}月",
                year = year,
                count = list.size,
                colors = list.map { it.dotColor }.distinct(),
                targetEventKey = newest.eventKey,
              )
            }
            .sortedByDescending { it.key }
        } else {
          points
            .groupBy { pt -> DateUtils.formatIsoDate(pt.timestamp) }
            .map { (iso, list) ->
              cal.timeInMillis = list.first().timestamp
              val newest = list.maxBy { it.timestamp }
              TimelineLocatorCapsule(
                key = iso,
                label = DateUtils.formatShortMonthDay(newest.timestamp),
                year = cal.get(Calendar.YEAR),
                count = list.size,
                colors = list.map { it.dotColor }.distinct(),
                targetEventKey = newest.eventKey,
              )
            }
            .sortedByDescending { it.key }
        }
      }
    }

  val years = remember(capsules) { capsules.map { it.year }.distinct().sortedDescending() }
  var selectedYear by remember(years) { mutableStateOf(years.firstOrNull()) }
  val visibleCapsules =
    remember(capsules, years, selectedYear, useYearMonthMode) {
      if (useYearMonthMode && years.size > 1) {
        val target = selectedYear ?: years.first()
        capsules.filter { it.year == target }
      } else capsules
    }

  Surface(
    modifier = modifier.fillMaxWidth().testTag("timeline_overview_minimap"),
    shape = RoundedCornerShape(18.dp),
    color = MedSurface,
    shadowElevation = 1.dp,
  ) {
    Column(
      modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          Text(
            text = if (useYearMonthMode) "时间定位 · 年月" else "时间定位 · 日期",
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
            color = MedTextPrimary,
          )
          Text(
            text = rangeLabel,
            style = MaterialTheme.typography.labelSmall,
            color = MedTextSecondary,
          )
        }
        Surface(
          onClick = { expanded = !expanded },
          shape = CircleShape,
          color = MedSurfaceMuted,
          modifier = Modifier.testTag("timeline_locator_toggle"),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
          ) {
            Text(
              text = if (expanded) "收起" else "展开",
              style = MaterialTheme.typography.labelSmall,
              color = MedTextSecondary,
            )
            Icon(
              imageVector = if (expanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
              contentDescription = if (expanded) "收起时间定位条" else "展开时间定位条",
              tint = MedTextSecondary,
              modifier = Modifier.size(14.dp),
            )
          }
        }
      }

      AnimatedVisibility(visible = expanded) {
        if (visibleCapsules.isEmpty()) {
          Text(
            text = "当前范围暂无事件",
            style = MaterialTheme.typography.labelSmall,
            color = MedTextSecondary,
            modifier = Modifier.padding(vertical = 2.dp),
          )
        } else {
          Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (useYearMonthMode && years.size > 1) {
              LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(items = years, key = { it }) { year ->
                  val sel = year == selectedYear
                  Surface(
                    onClick = { selectedYear = year },
                    shape = CircleShape,
                    color = if (sel) MedRed else MedSurfaceMuted,
                    border = if (sel) null else BorderStroke(1.dp, MedDivider),
                    modifier = Modifier.testTag("timeline_year_chip_$year"),
                  ) {
                    Text(
                      text = "${year}年",
                      style = MaterialTheme.typography.labelSmall.copy(fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium),
                      color = if (sel) MedSurface else MedTextPrimary,
                      modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                  }
                }
              }
            }

            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
              items(items = visibleCapsules, key = { it.key }) { cap ->
                val isSelected = selectedLocatorKey == cap.key
                Surface(
                  onClick = { onLocatorClick(cap.key, cap.targetEventKey) },
                  shape = CircleShape,
                  color = if (isSelected) MedRedSoft else MedSurfaceMuted,
                  border = BorderStroke(1.dp, if (isSelected) MedRed else MedDivider),
                  modifier = Modifier.testTag("timeline_locator_${cap.key}"),
                ) {
                  Row(
                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                  ) {
                    Text(
                      text = cap.label,
                      style = MaterialTheme.typography.labelMedium.copy(fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold),
                      color = if (isSelected) MedRed else MedTextPrimary,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                      cap.colors.take(5).forEach { color ->
                        Box(modifier = Modifier.size(5.dp).clip(CircleShape).background(color))
                      }
                    }
                    Text(
                      text = "${cap.count}",
                      style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                      color = if (isSelected) MedRed else MedTextSecondary,
                    )
                  }
                }
              }
            }
          }
        }
      }
    }
  }
}
