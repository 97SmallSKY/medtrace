package com.example.ui.screens

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.ui.CalendarDayStatus
import com.example.ui.DayStripItem
import com.example.ui.theme.MedAmber
import com.example.ui.theme.MedDivider
import com.example.ui.theme.MedGreen
import com.example.ui.theme.MedRed
import com.example.ui.theme.MedRedSoft
import com.example.ui.theme.MedSurface
import com.example.ui.theme.MedSurfaceMuted
import com.example.ui.theme.MedTextPrimary
import com.example.ui.theme.MedTextSecondary
import com.example.ui.theme.MedTextTertiary
import java.util.Calendar
import kotlinx.coroutines.launch

private const val MONTH_PAGER_CENTER = 60
private const val MONTH_PAGER_COUNT = 121 // ±60 months (~5 years back and forward)

@Composable
fun TodayCalendarCard(
  weekStrip: List<DayStripItem>,
  selectedDateIso: String,
  todayIso: String,
  dayStatusByIso: Map<String, CalendarDayStatus>,
  onSelectDate: (String) -> Unit,
  onGoToToday: () -> Unit,
  modifier: Modifier = Modifier,
) {
  var expanded by remember { mutableStateOf(false) }
  var dragAccumulator by remember { mutableFloatStateOf(0f) }

  val todayYm = remember(todayIso) { parseYearMonth(todayIso) }
  val selectedYm = remember(selectedDateIso) { parseYearMonth(selectedDateIso) }
  val initialPage =
    remember(todayYm, selectedYm) {
      (MONTH_PAGER_CENTER + monthsBetween(todayYm, selectedYm)).coerceIn(0, MONTH_PAGER_COUNT - 1)
    }
  val pagerState = rememberPagerState(initialPage = initialPage, pageCount = { MONTH_PAGER_COUNT })
  val coroutineScope = rememberCoroutineScope()

  // Sync pager when user picks a date outside current visible month (e.g. via DatePickerDialog or 回到今天)
  LaunchedEffect(selectedDateIso, expanded) {
    if (expanded) {
      val target =
        (MONTH_PAGER_CENTER + monthsBetween(todayYm, parseYearMonth(selectedDateIso)))
          .coerceIn(0, MONTH_PAGER_COUNT - 1)
      if (pagerState.currentPage != target) {
        pagerState.animateScrollToPage(target)
      }
    }
  }

  Surface(
    modifier =
      modifier
        .fillMaxWidth()
        .animateContentSize(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)),
    shape = RoundedCornerShape(24.dp),
    color = MedSurface,
    shadowElevation = 2.dp,
  ) {
    Column(
      modifier =
        Modifier.fillMaxWidth().pointerInput(expanded) {
          detectVerticalDragGestures(
            onDragStart = { dragAccumulator = 0f },
            onDragEnd = { dragAccumulator = 0f },
            onDragCancel = { dragAccumulator = 0f },
            onVerticalDrag = { _, dragAmount ->
              dragAccumulator += dragAmount
              if (!expanded && dragAccumulator > 36f) {
                expanded = true
                dragAccumulator = 0f
              } else if (expanded && dragAccumulator < -36f) {
                expanded = false
                dragAccumulator = 0f
              }
            },
          )
        }
    ) {
      if (!expanded) {
        // Default collapsed 7-day progress strip
        Row(
          modifier = Modifier.fillMaxWidth().padding(start = 10.dp, end = 10.dp, top = 10.dp, bottom = 2.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          weekStrip.forEach { day ->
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
                val status = dayStatusByIso[day.dateIso] ?: CalendarDayStatus.NONE
                val circleColor =
                  when {
                    status == CalendarDayStatus.HAS_MISSED -> MedRed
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
      } else {
        // Expanded full natural month grid with HorizontalPager
        val displayedYm = offsetYearMonth(todayYm, pagerState.currentPage - MONTH_PAGER_CENTER)

        Row(
          modifier = Modifier.fillMaxWidth().padding(start = 8.dp, end = 12.dp, top = 8.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(
              onClick = {
                if (pagerState.currentPage > 0) {
                  coroutineScope.launch { pagerState.animateScrollToPage(pagerState.currentPage - 1) }
                }
              },
              modifier = Modifier.testTag("calendar_prev_month"),
            ) {
              Icon(Icons.Rounded.ChevronLeft, contentDescription = "上个月", tint = MedTextPrimary)
            }
            Text(
              text = "${displayedYm.first}年${displayedYm.second}月",
              style =
                MaterialTheme.typography.titleMedium.copy(
                  fontWeight = FontWeight.Bold,
                  fontFeatureSettings = "tnum",
                ),
              color = MedTextPrimary,
            )
            IconButton(
              onClick = {
                if (pagerState.currentPage < MONTH_PAGER_COUNT - 1) {
                  coroutineScope.launch { pagerState.animateScrollToPage(pagerState.currentPage + 1) }
                }
              },
              modifier = Modifier.testTag("calendar_next_month"),
            ) {
              Icon(Icons.Rounded.ChevronRight, contentDescription = "下个月", tint = MedTextPrimary)
            }
          }

          Surface(
            onClick = {
              coroutineScope.launch { pagerState.animateScrollToPage(MONTH_PAGER_CENTER) }
              onGoToToday()
            },
            shape = RoundedCornerShape(14.dp),
            color = MedRedSoft,
            modifier = Modifier.testTag("calendar_return_today"),
          ) {
            Text(
              text = "回到今天",
              maxLines = 1,
              softWrap = false,
              style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
              color = MedRed,
              modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            )
          }
        }

        // Weekday header
        Row(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp),
        ) {
          listOf("日", "一", "二", "三", "四", "五", "六").forEach { label ->
            Text(
              text = label,
              style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
              color = MedTextSecondary,
              textAlign = TextAlign.Center,
              modifier = Modifier.weight(1f),
            )
          }
        }

        HorizontalPager(
          state = pagerState,
          modifier = Modifier.fillMaxWidth().testTag("calendar_month_pager"),
        ) { page ->
          val (year, month) = offsetYearMonth(todayYm, page - MONTH_PAGER_CENTER)
          MonthGridPage(
            year = year,
            month = month,
            selectedDateIso = selectedDateIso,
            todayIso = todayIso,
            dayStatusByIso = dayStatusByIso,
            onSelectDate = onSelectDate,
          )
        }

        // Compact legend row
        Row(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
          horizontalArrangement = Arrangement.Center,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          LegendDot("全部已服", MedGreen)
          Spacer(modifier = Modifier.width(12.dp))
          LegendDot("部分/推迟", MedAmber)
          Spacer(modifier = Modifier.width(12.dp))
          LegendDot("存在漏服", MedRed)
        }
      }

      // Centered bottom handle bar (48dp touch target for accessibility & drag/click toggle)
      Box(
        modifier =
          Modifier.fillMaxWidth()
            .minimumInteractiveComponentSize()
            .height(32.dp)
            .clickable { expanded = !expanded }
            .semantics {
              contentDescription = if (expanded) "收起月历为 7 天进度条" else "展开自然月日历"
            }
            .testTag("calendar_expand_handle"),
        contentAlignment = Alignment.Center,
      ) {
        Box(
          modifier =
            Modifier.width(40.dp)
              .height(4.dp)
              .clip(RoundedCornerShape(2.dp))
              .background(MedDivider)
        )
      }
    }
  }
}

@Composable
private fun MonthGridPage(
  year: Int,
  month: Int,
  selectedDateIso: String,
  todayIso: String,
  dayStatusByIso: Map<String, CalendarDayStatus>,
  onSelectDate: (String) -> Unit,
) {
  val cells = remember(year, month) { buildMonthCells(year, month) }
  val weeks = remember(cells) { cells.chunked(7) }

  Column(
    modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp),
    verticalArrangement = Arrangement.spacedBy(2.dp),
  ) {
    weeks.forEach { row ->
      Row(modifier = Modifier.fillMaxWidth()) {
        row.forEach { cell ->
          if (cell == null) {
            Spacer(modifier = Modifier.weight(1f).height(48.dp))
          } else {
            val isSelected = cell.iso == selectedDateIso
            val isToday = cell.iso == todayIso
            val status = dayStatusByIso[cell.iso] ?: CalendarDayStatus.NONE
            val dotColor =
              when (status) {
                CalendarDayStatus.ALL_DONE -> MedGreen
                CalendarDayStatus.PARTIAL_OR_DELAYED -> MedAmber
                CalendarDayStatus.HAS_MISSED -> MedRed
                CalendarDayStatus.NONE -> null
              }

            Box(
              modifier =
                Modifier.weight(1f)
                  .height(48.dp)
                  .clip(RoundedCornerShape(12.dp))
                  .clickable { onSelectDate(cell.iso) }
                  .testTag("month_day_${cell.iso}"),
              contentAlignment = Alignment.Center,
            ) {
              Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(3.dp),
              ) {
                Box(
                  modifier =
                    Modifier.size(30.dp)
                      .clip(CircleShape)
                      .background(if (isSelected) MedRed else Color.Transparent)
                      .then(
                        if (!isSelected && isToday) Modifier.border(1.5.dp, MedRed, CircleShape)
                        else Modifier
                      ),
                  contentAlignment = Alignment.Center,
                ) {
                  Text(
                    text = cell.day.toString(),
                    style =
                      MaterialTheme.typography.bodySmall.copy(
                        fontWeight = if (isSelected || isToday) FontWeight.Bold else FontWeight.Medium,
                        fontFeatureSettings = "tnum",
                      ),
                    color =
                      when {
                        isSelected -> MedSurface
                        isToday -> MedRed
                        else -> MedTextPrimary
                      },
                  )
                }
                Box(
                  modifier =
                    Modifier.size(5.dp)
                      .clip(CircleShape)
                      .background(
                        when {
                          dotColor == null -> Color.Transparent
                          isSelected -> dotColor.copy(alpha = 0.85f)
                          else -> dotColor
                        }
                      )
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
private fun LegendDot(label: String, color: Color) {
  Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
    Box(modifier = Modifier.size(6.dp).clip(CircleShape).background(color))
    Text(label, style = MaterialTheme.typography.labelSmall, color = MedTextSecondary)
  }
}

private data class MonthCell(val day: Int, val iso: String)

private fun buildMonthCells(year: Int, month: Int): List<MonthCell?> {
  val cal = Calendar.getInstance().apply {
    clear()
    set(year, month - 1, 1)
  }
  val firstDayOfWeek = cal.get(Calendar.DAY_OF_WEEK) // 1=Sun .. 7=Sat
  val leadingBlanks = firstDayOfWeek - 1
  val daysInMonth = cal.getActualMaximum(Calendar.DAY_OF_MONTH)

  val list = ArrayList<MonthCell?>(42)
  repeat(leadingBlanks) { list.add(null) }
  for (d in 1..daysInMonth) {
    list.add(MonthCell(d, "%04d-%02d-%02d".format(year, month, d)))
  }
  while (list.size % 7 != 0) {
    list.add(null)
  }
  return list
}

private fun parseYearMonth(iso: String): Pair<Int, Int> {
  val parts = iso.split("-")
  val y = parts.getOrNull(0)?.toIntOrNull() ?: Calendar.getInstance().get(Calendar.YEAR)
  val m = parts.getOrNull(1)?.toIntOrNull() ?: (Calendar.getInstance().get(Calendar.MONTH) + 1)
  return y to m
}

private fun monthsBetween(from: Pair<Int, Int>, to: Pair<Int, Int>): Int =
  (to.first - from.first) * 12 + (to.second - from.second)

private fun offsetYearMonth(base: Pair<Int, Int>, deltaMonths: Int): Pair<Int, Int> {
  val total = base.first * 12 + (base.second - 1) + deltaMonths
  val year = Math.floorDiv(total, 12)
  val month = Math.floorMod(total, 12) + 1
  return year to month
}
