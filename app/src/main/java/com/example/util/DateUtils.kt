package com.example.data.local

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

object DateUtils {
  private val isoDateFormat: ThreadLocal<SimpleDateFormat> =
    object : ThreadLocal<SimpleDateFormat>() {
      override fun initialValue(): SimpleDateFormat =
        SimpleDateFormat("yyyy-MM-dd", Locale.US)
    }

  private val displayDateFormat: ThreadLocal<SimpleDateFormat> =
    object : ThreadLocal<SimpleDateFormat>() {
      override fun initialValue(): SimpleDateFormat =
        SimpleDateFormat("M月d日", Locale.CHINA)
    }

  private val timeFormat: ThreadLocal<SimpleDateFormat> =
    object : ThreadLocal<SimpleDateFormat>() {
      override fun initialValue(): SimpleDateFormat =
        SimpleDateFormat("HH:mm", Locale.US)
    }

  private val shortMonthDayFormat: ThreadLocal<SimpleDateFormat> =
    object : ThreadLocal<SimpleDateFormat>() {
      override fun initialValue(): SimpleDateFormat =
        SimpleDateFormat("MM/dd", Locale.US)
    }

  private val fullDateTimeFormat: ThreadLocal<SimpleDateFormat> =
    object : ThreadLocal<SimpleDateFormat>() {
      override fun initialValue(): SimpleDateFormat =
        SimpleDateFormat("yyyy年M月d日 HH:mm", Locale.CHINA)
    }

  private val weekdayShortNames = arrayOf("日", "一", "二", "三", "四", "五", "六")
  private val weekdayFullNames = arrayOf("周日", "周一", "周二", "周三", "周四", "周五", "周六")

  fun todayIso(): String = formatIsoDate(System.currentTimeMillis())

  fun formatIsoDate(epochMillis: Long): String =
    isoDateFormat.get()!!.format(Date(epochMillis))

  fun parseIsoToEpoch(iso: String): Long =
    runCatching { isoDateFormat.get()!!.parse(iso)?.time }.getOrNull() ?: System.currentTimeMillis()

  fun parseIsoUtcToLocalIso(utcMillis: Long): String {
    val utcCal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { timeInMillis = utcMillis }
    val localCal =
      Calendar.getInstance().apply {
        set(
          utcCal.get(Calendar.YEAR),
          utcCal.get(Calendar.MONTH),
          utcCal.get(Calendar.DAY_OF_MONTH),
          12,
          0,
          0,
        )
      }
    return formatIsoDate(localCal.timeInMillis)
  }

  fun formatHeaderDate(epochMillis: Long = System.currentTimeMillis()): String {
    val cal = Calendar.getInstance().apply { timeInMillis = epochMillis }
    val monthDay = displayDateFormat.get()!!.format(cal.time)
    val weekday = weekdayFullNames[cal.get(Calendar.DAY_OF_WEEK) - 1]
    return "$monthDay · $weekday"
  }

  fun formatHeaderDateFromIso(iso: String): String =
    formatHeaderDate(parseIsoToEpoch(iso))

  fun formatTime(epochMillis: Long): String =
    timeFormat.get()!!.format(Date(epochMillis))

  fun formatShortMonthDay(epochMillis: Long): String =
    shortMonthDayFormat.get()!!.format(Date(epochMillis))

  fun formatFullDateTime(epochMillis: Long): String =
    fullDateTimeFormat.get()!!.format(Date(epochMillis))

  fun formatMonthDayWeekday(epochMillis: Long): String {
    val cal = Calendar.getInstance().apply { timeInMillis = epochMillis }
    val md = displayDateFormat.get()!!.format(cal.time)
    val wd = weekdayFullNames[cal.get(Calendar.DAY_OF_WEEK) - 1]
    val hm = timeFormat.get()!!.format(cal.time)
    return "$md  $wd · $hm"
  }

  fun dayNumberFromIso(iso: String): Int {
    val cal = Calendar.getInstance().apply { timeInMillis = parseIsoToEpoch(iso) }
    return cal.get(Calendar.DAY_OF_MONTH)
  }

  fun weekdayShortFromIso(iso: String): String {
    val cal = Calendar.getInstance().apply { timeInMillis = parseIsoToEpoch(iso) }
    return weekdayShortNames[cal.get(Calendar.DAY_OF_WEEK) - 1]
  }

  fun offsetDaysIso(daysOffset: Int): String {
    val cal = Calendar.getInstance()
    cal.add(Calendar.DAY_OF_YEAR, daysOffset)
    return formatIsoDate(cal.timeInMillis)
  }

  fun startOfCurrentMonthIso(): String {
    val cal = Calendar.getInstance()
    cal.set(Calendar.DAY_OF_MONTH, 1)
    return formatIsoDate(cal.timeInMillis)
  }

  fun daysBetweenInclusive(startIso: String, endIso: String): List<String> {
    val result = mutableListOf<String>()
    val cur = Calendar.getInstance().apply { timeInMillis = parseIsoToEpoch(startIso) }
    val end = Calendar.getInstance().apply { timeInMillis = parseIsoToEpoch(endIso) }
    var guard = 0
    while (!cur.after(end) && guard < 120) {
      result.add(formatIsoDate(cur.timeInMillis))
      cur.add(Calendar.DAY_OF_YEAR, 1)
      guard++
    }
    return result
  }

  fun epochForIsoAndTime(iso: String, timeOfDay: String): Long {
    val base = parseIsoToEpoch(iso)
    val parts = timeOfDay.split(":")
    val hour = parts.getOrNull(0)?.toIntOrNull()?.coerceIn(0, 23) ?: 8
    val minute = parts.getOrNull(1)?.toIntOrNull()?.coerceIn(0, 59) ?: 0
    return Calendar.getInstance()
      .apply {
        timeInMillis = base
        set(Calendar.HOUR_OF_DAY, hour)
        set(Calendar.MINUTE, minute)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
      }
      .timeInMillis
  }

  fun epochForDateAndTime(daysOffset: Int, timeOfDay: String): Long =
    epochForIsoAndTime(offsetDaysIso(daysOffset), timeOfDay)

  fun weekdayShortLabel(daysOffset: Int): String {
    val cal = Calendar.getInstance()
    cal.add(Calendar.DAY_OF_YEAR, daysOffset)
    return weekdayShortNames[cal.get(Calendar.DAY_OF_WEEK) - 1]
  }

  fun dayOfMonthNumber(daysOffset: Int): Int {
    val cal = Calendar.getInstance()
    cal.add(Calendar.DAY_OF_YEAR, daysOffset)
    return cal.get(Calendar.DAY_OF_MONTH)
  }

  fun formatRangeLabel(startIso: String, endIso: String): String {
    val s = displayDateFormat.get()!!.format(Date(parseIsoToEpoch(startIso)))
    val e = displayDateFormat.get()!!.format(Date(parseIsoToEpoch(endIso)))
    return "$s — $e"
  }
}
