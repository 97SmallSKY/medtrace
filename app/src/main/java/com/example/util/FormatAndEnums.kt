package com.example.data.local

import java.math.BigDecimal
import java.math.RoundingMode

object QuantityFormatter {
  /**
   * 智能格式化数量：整数不显示 ".0"（如 6.0 -> "6"），小数保留有效位（如 5.50 -> "5.5"，0.25 -> "0.25"）。
   */
  fun format(value: Double): String {
    if (value.isNaN() || value.isInfinite()) return "0"
    val normalized = if (kotlin.math.abs(value) < 0.0001) 0.0 else value
    val bd = BigDecimal.valueOf(normalized).setScale(2, RoundingMode.HALF_UP).stripTrailingZeros()
    return bd.toPlainString()
  }

  fun formatWithUnit(value: Double, unit: String): String = "${format(value)} $unit"

  private val fraction = Regex("""(?:(\d+)\s+)?(\d+)\s*/\s*(\d+)(?:\s*[^\d\s()/]*\s*\(\d+(?:\.\d+)?\))?""")

  fun parsePositive(text: String): Double? = parseNonNegative(text)?.takeIf { it > 0 }

  fun parseNonNegative(text: String): Double? {
    val input = text.trim()
    val number = input.toDoubleOrNull() ?: run {
      val (whole, numerator, denominator) = fraction.matchEntire(input)?.destructured ?: return null
      (whole.toDoubleOrNull() ?: 0.0) + numerator.toDouble() / denominator.toDouble()
    }
    return number.takeIf { it.isFinite() && it >= 0 }
  }
}

object MedicalDepartments {
  const val CUSTOM = "其他/自定义"
  val ALL: List<String> =
    listOf(
      "心血管内科",
      "内分泌科",
      "呼吸内科",
      "消化内科",
      "神经内科",
      "普内科",
      "外科",
      "骨科",
      "皮肤科",
      "眼科",
      "耳鼻喉科",
      "口腔科",
      "妇产科",
      "儿科",
      "中医科",
      "体检中心",
      "急诊科",
      CUSTOM,
    )
}

data class FormChoice(
  val label: String,
  val storedType: String,
  val allowedUnits: List<String>,
  val specPlaceholder: String,
)

object CourseType {
  const val ONE_TIME = "ONE_TIME"
  const val SHORT_TERM = "SHORT_TERM"
  const val LONG_TERM = "LONG_TERM"

  fun labelOf(type: String): String =
    when (type) {
      ONE_TIME -> "一次性"
      SHORT_TERM -> "短期疗程"
      else -> "长期用药"
    }
}

object OverdueMode {
  const val GRACE_MINUTES = "GRACE_MINUTES"
  const val CUSTOM_TIME = "CUSTOM_TIME"
}

data class DrugSpecOption(
  val spec: String,
  val packSize: Int,
) {
  fun displayLabel(unit: String): String = "$spec（$packSize$unit/盒）"
}

object DrugSpecCodec {
  /**
   * 序列化/反序列化多规格列表，格式如 "25 μg|50;50 μg|50;100 μg|50"。
   */
  fun parse(raw: String, fallbackSpec: String = "", fallbackPackSize: Int = 14): List<DrugSpecOption> {
    val parsed =
      raw
        .split(";")
        .mapNotNull { entry ->
          val trimmed = entry.trim()
          if (trimmed.isBlank()) return@mapNotNull null
          val parts = trimmed.split("|")
          val spec = parts.getOrNull(0)?.trim().orEmpty()
          if (spec.isBlank()) return@mapNotNull null
          val pack = parts.getOrNull(1)?.trim()?.toIntOrNull()?.coerceAtLeast(1) ?: fallbackPackSize.coerceAtLeast(1)
          DrugSpecOption(spec = spec, packSize = pack)
        }
        .distinctBy { it.spec to it.packSize }
    if (parsed.isNotEmpty()) return parsed
    return if (fallbackSpec.isNotBlank()) {
      listOf(DrugSpecOption(fallbackSpec.trim(), fallbackPackSize.coerceAtLeast(1)))
    } else {
      emptyList()
    }
  }

  fun encode(options: List<DrugSpecOption>): String =
    options
      .filter { it.spec.isNotBlank() }
      .joinToString(";") { "${it.spec.trim()}|${it.packSize.coerceAtLeast(1)}" }
}

object MedicationEnums {
  val FORMS: List<FormChoice> =
    listOf(
      FormChoice("片剂", MedFormType.TABLET, listOf("片"), "如 5 mg/片"),
      FormChoice("胶囊", MedFormType.CAPSULE, listOf("粒"), "如 0.3 g/粒"),
      FormChoice("颗粒", MedFormType.GRANULE, listOf("袋", "g"), "如 10 g/袋"),
      FormChoice("口服液", MedFormType.ORAL_LIQUID, listOf("ml", "支"), "如 10 ml/支"),
      FormChoice("滴眼液", MedFormType.EYE_DROPS, listOf("滴", "ml"), "如 5 ml/瓶"),
      FormChoice("贴剂", MedFormType.PATCH, listOf("贴"), "如 40 mg/贴"),
      FormChoice("注射剂", MedFormType.INJECTION, listOf("支", "ml", "IU"), "如 1.5 ml/支"),
    )

  fun findForm(storedType: String): FormChoice =
    FORMS.firstOrNull { it.storedType == storedType }
      ?: when (storedType) {
        MedFormType.PILL -> FORMS[2] // 兼容旧版 PILL 映射到颗粒
        else -> FORMS.first()
      }

  fun labelFor(storedType: String): String = findForm(storedType).label

  fun specPlaceholderFor(storedType: String): String = findForm(storedType).specPlaceholder

  fun allowedUnitsFor(storedType: String): List<String> = findForm(storedType).allowedUnits

  fun defaultUnitFor(storedType: String): String = allowedUnitsFor(storedType).first()

  fun normalizeUnitForForm(storedType: String, currentUnit: String): String {
    val allowed = allowedUnitsFor(storedType)
    return if (currentUnit in allowed) currentUnit else allowed.first()
  }

  val UNITS: List<String> = listOf("片", "粒", "袋", "g", "ml", "支", "滴", "贴", "IU")

  val MEAL_NOTES: List<String> = listOf("不限", "饭前", "饭后", "随餐", "空腹", "睡前")

  fun normalizeMealNote(raw: String): String {
    val trimmed = raw.trim()
    return MEAL_NOTES.firstOrNull { it == trimmed }
      ?: when {
        trimmed.contains("饭前") || trimmed.contains("餐前") -> "饭前"
        trimmed.contains("饭后") || trimmed.contains("餐后") -> "饭后"
        trimmed.contains("空腹") -> "空腹"
        trimmed.contains("随餐") -> "随餐"
        trimmed.contains("睡前") -> "睡前"
        else -> "饭后"
      }
  }

  val TIME_PRESETS: List<String> = listOf("07:30", "08:00", "12:00", "18:00", "20:00", "22:00")

  val SHORT_TERM_DAY_PRESETS: List<Int> = listOf(3, 5, 7, 10, 14, 21, 30)

  val OVERDUE_GRACE_PRESETS: List<Int> = listOf(30, 60, 90, 120)
}

object AppointmentType {
  const val CONSULTATION = "CONSULTATION"
  const val FOLLOW_UP = "FOLLOW_UP"
  const val CHECKUP = "CHECKUP"
  const val PHYSICAL_EXAM = "PHYSICAL_EXAM"
  val labels = mapOf(
    CONSULTATION to "问诊（初诊）", FOLLOW_UP to "复查（复诊）",
    CHECKUP to "检查", PHYSICAL_EXAM to "体检",
  )

  fun shortLabel(type: String) = labels[type]?.substringBefore('（') ?: "检查"
}

data class ParsedRegistrationSms(
  val appointmentType: String,
  val hospital: String,
  val department: String,
  val title: String,
  val date: String,
  val time: String,
  val note: String,
)

object RegistrationSmsParser {
  private val datePattern = Regex("""(\d{4})[-年](\d{1,2})[-月](\d{1,2})日?""")
  private val timePattern = Regex("""(上午|下午|晚上)?\s*(\d{1,2})[:：]([0-5]\d)(?:\s*[~～至-]\s*\d{1,2}[:：]\d{2})?""")
  private val hospitalPattern = Regex("""[\p{IsHan}A-Za-z0-9·]+?(?:医院|卫生服务中心|妇幼保健院)(?:（[^）]+）|\([^)]+\))?""")
  private val departmentPattern = Regex("""(?:科室|地点|门诊)[:：]\s*([^，,。；;\s|]+)|[\p{IsHan}]+?(?:科门诊|科|体检中心)(?=[，,。；;\s|]|$)""")

  fun parse(text: String): ParsedRegistrationSms? {
    val type = when {
      "复查" in text || "复诊" in text -> AppointmentType.FOLLOW_UP
      "体检" in text -> AppointmentType.PHYSICAL_EXAM
      else -> AppointmentType.CONSULTATION
    }
    val input = text.replace('｜', '|')
    val appointmentLabel = Regex("(?:候诊|就诊|复诊|体检|预约)(?:日期|时间)").find(input)
    val dateMatch = appointmentLabel?.let { datePattern.find(input, it.range.last + 1) }
      ?: datePattern.find(input) ?: return null
    val (year, month, day) = dateMatch.destructured
    val date = "$year-${month.padStart(2, '0')}-${day.padStart(2, '0')}"
    val format = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.CHINA)
    format.isLenient = false
    format.parse(date, java.text.ParsePosition(0)) ?: return null
    val timeMatch = timePattern.find(input, dateMatch.range.last + 1) ?: return null
    val (period, hour, minute) = timeMatch.destructured
    var hours = hour.toInt()
    if (hours > 23) return null
    if (period in listOf("下午", "晚上") && hours < 12) hours += 12
    val time = "${hours.toString().padStart(2, '0')}:$minute"
    val hospitalText = input.replace(datePattern, " ")
      .replace(Regex("预约了?|挂号成功|请于|前往|就诊于|您已成功|您已|成功|在"), " ")
    val hospital = hospitalPattern.find(hospitalText)?.value.orEmpty()
    val parts = input.split('|')
    val department = parts.getOrNull(1)?.substringBefore('，')?.trim() ?: run {
      val match = departmentPattern.find(input.replace(hospitalPattern, " "))
      match?.groups?.get(1)?.value ?: match?.value.orEmpty()
    }
    if (hospital.isEmpty() && department.isEmpty()) return null
    val note = listOfNotNull(
      Regex("特需号|专家号|普通号|专科号|知名专家").find(input)?.value,
      timeMatch.value.trim().takeIf { it.count { ch -> ch == ':' || ch == '：' } > 1 }?.let { "候诊 $it" },
      Regex("""[^，,。；;\n|]*取号[^，,。；;\n|]*""").find(input)?.value?.take(60),
    ).joinToString(" · ")
    return ParsedRegistrationSms(type, hospital, department, department + AppointmentType.shortLabel(type), date, time, note)
  }
}

object CheckupEnums {
  fun presetItemsFor(appointmentType: String) = when (appointmentType) {
    AppointmentType.CONSULTATION -> listOf("初诊问诊", "普通门诊", "专家门诊")
    AppointmentType.FOLLOW_UP -> listOf("门诊复诊", "术后复查", "复诊开药", "复查报告")
    AppointmentType.PHYSICAL_EXAM -> listOf("年度体检", "入职体检", "专项体检")
    else -> PRESET_ITEMS
  }

  fun locationsFor(appointmentType: String) = when (appointmentType) {
    AppointmentType.CONSULTATION, AppointmentType.FOLLOW_UP -> listOf("门诊部", "专家门诊") + MedicalDepartments.ALL.dropLast(1)
    AppointmentType.PHYSICAL_EXAM -> listOf("体检中心", "健康管理中心")
    else -> FormPresets.locations
  }

  val PRESET_ITEMS: List<String> =
    listOf("血常规", "肝肾功能", "血脂四项", "糖化血红蛋白", "心电图", "胸部CT", "腹部B超")

  val TIME_PRESETS: List<String> = listOf("08:00", "08:30", "09:30", "12:30", "14:00", "16:00")

  val LEAD_TIME_OPTIONS: List<Pair<String, Int>> =
    listOf(
      "准时" to 0,
      "提前15分钟" to 15,
      "提前1小时" to 60,
      "提前1天" to 1440,
    )

  fun leadLabel(minutes: Int): String =
    LEAD_TIME_OPTIONS.firstOrNull { it.second == minutes }?.first
      ?: if (minutes <= 0) "准时" else "提前${minutes}分钟"
}

object VitalEnums {
  val SCENES: List<String> = listOf("晨起空腹", "餐后2小时", "睡前", "服药前", "运动后")
}

data class AiProviderPreset(
  val id: String,
  val label: String,
  val baseUrl: String,
  val defaultModel: String,
  val models: List<String>,
)

object AiProviderPresets {
  val ALL: List<AiProviderPreset> =
    listOf(
      AiProviderPreset(
        id = "openai",
        label = "OpenAI / ChatGPT",
        baseUrl = "https://api.openai.com/v1",
        defaultModel = "gpt-6.3-astra",
        models = listOf("gpt-6.3-astra", "gpt-6.2-sol", "gpt-6.1-terra", "gpt-6-luna"),
      ),
      AiProviderPreset(
        id = "gemini",
        label = "Gemini（OpenAI 兼容）",
        baseUrl = "https://generativelanguage.googleapis.com/v1beta/openai",
        defaultModel = "gemini-4-carbon",
        models = listOf("gemini-4-carbon", "gemini-4-neon", "gemini-helium", "gemini-3.5-flash-lite"),
      ),
      AiProviderPreset(
        id = "deepseek",
        label = "DeepSeek",
        baseUrl = "https://api.deepseek.com/v1",
        defaultModel = "deepseek-flash",
        models = listOf("deepseek-flash", "deepseek-v4-pro"),
      ),
      AiProviderPreset(
        id = "custom",
        label = "自建服务器 / 代理",
        baseUrl = "",
        defaultModel = "",
        models = emptyList(),
      ),
    )

  val COMMON_MODELS: List<String> =
    ALL.flatMap { it.models }.distinct()
}

object FormPresets {
  val statuses = mapOf(
    MedStatus.TAKEN to "已服", MedStatus.DELAYED to "推迟", MedStatus.SKIPPED to "跳过", MedStatus.MISSED to "漏服",
  )
  val packSizes = listOf("6", "7", "10", "12", "14", "20", "21", "24", "28", "30", "50", "60", "100")
  val locations = listOf("门诊楼", "检验科", "采血室", "影像科", "超声科", "体检中心")
  val orderTitles = listOf("调整用药", "继续用药", "定期复查", "饮食建议", "运动建议", "复诊安排")
  val logNotes = listOf("按时服用", "忘记服药", "外出未带药", "临时加服", "遵医嘱停药", "身体不适")
  val uploadFields = listOf("file", "image", "photo", "upload", "smfile")

  fun specifications(form: String) = when (form) {
    MedFormType.GRANULE, MedFormType.PILL -> listOf("1 g/袋", "3 g/袋", "5 g/袋", "10 g/袋")
    MedFormType.ORAL_LIQUID -> listOf("5 ml/支", "10 ml/支", "20 ml/支", "100 ml/瓶")
    MedFormType.EYE_DROPS -> listOf("0.4 ml/支", "5 ml/瓶", "10 ml/瓶")
    MedFormType.PATCH -> listOf("20 mg/贴", "40 mg/贴", "50 mg/贴")
    MedFormType.INJECTION -> listOf("1 ml/支", "1.5 ml/支", "3 ml/支", "5 ml/支")
    MedFormType.CAPSULE -> listOf("0.1 g/粒", "0.25 g/粒", "0.3 g/粒", "0.5 g/粒")
    else -> listOf("2.5 mg", "5 mg", "10 mg", "20 mg", "25 mg", "50 mg", "100 mg", "0.5 g")
  }

  fun doses(unit: String): List<Pair<String, String>> {
    val values = when (unit) {
      "ml" -> listOf("0.5", "1", "2.5", "5", "10", "15", "20")
      "滴" -> listOf("1", "2", "3", "4", "5")
      "袋" -> listOf("0.5", "1", "1.5", "2", "3")
      else -> listOf("1", "1.5", "2", "3", "4")
    }
    val fractions = if (unit == "片" || unit == "粒") listOf(
      "1/4 (0.25)" to "0.25", "1/2 (0.5)" to "0.5", "3/4 (0.75)" to "0.75",
    ) else emptyList()
    return fractions + values.map { it to it }
  }

  fun remaining(pack: Int): List<Pair<String, String>> = listOf(
    "半盒" to QuantityFormatter.format(pack / 2.0), "1 盒" to pack.toString(),
    "2 盒" to (pack * 2L).toString(), "3 盒" to (pack * 3L).toString(),
  ).map { (label, count) -> "$label ($count)" to count } + (listOf("0") + packSizes).map { it to it }

  fun thresholds(daily: Double, keepDays: Boolean = false) = listOf(3, 7).map {
    val count = QuantityFormatter.format(daily * it)
    "$it 天用量 ($count)" to if (keepDays) "$it 天用量" else count
  } + listOf("3", "5", "7", "10", "14", "20").map { it to it }
}
