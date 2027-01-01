package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.local.*
import com.example.reminder.ReminderHealthStatus
import com.example.reminder.ReminderScheduler
import com.example.ui.components.*
import com.example.ui.theme.*

@Composable
fun MedicationWizardScreen(
  drugCatalog: List<DrugCatalogEntity>,
  existingMedications: List<MedicationEntity>,
  medication: MedicationEntity?,
  schedules: List<MedicationScheduleEntity>,
  startAtPlan: Boolean,
  onDismiss: () -> Unit,
  onSave: (MedicationEntity, MedicationSchedulePlan) -> Unit,
  onSaveOneTime: (String, String, String, String, Double, String, String, Long?, Boolean) -> Unit,
) {
  var planStep by remember { mutableStateOf(startAtPlan) }
  var name by remember { mutableStateOf(medication?.name.orEmpty()) }
  var spec by remember { mutableStateOf(medication?.specification.orEmpty()) }
  var form by remember { mutableStateOf(medication?.formType ?: MedFormType.TABLET) }
  var unit by remember { mutableStateOf(medication?.unit ?: MedicationEnums.defaultUnitFor(form)) }
  var pack by remember { mutableStateOf((medication?.packSize ?: 14).toString()) }
  var stock by remember { mutableStateOf(QuantityFormatter.format(medication?.remainingCount ?: 14.0)) }
  var threshold by remember { mutableStateOf(QuantityFormatter.format(medication?.lowStockThreshold ?: 7.0)) }
  var plan by remember {
    mutableStateOf(
      if (medication == null) MedicationSchedulePlan(mealNote = "饭后")
      else MedicationSchedulePlan.fromExistingSchedules(
        schedules.filter { it.medicationId == medication.id }, medication.dailyDosage, medication.dosageNote,
      )
    )
  }
  var dose by remember { mutableStateOf("1") }
  var time by remember { mutableStateOf(DateUtils.formatTime(System.currentTimeMillis())) }
  var note by remember { mutableStateOf("") }
  var deduct by remember { mutableStateOf(true) }
  var pickingTime by remember { mutableStateOf(false) }
  val oneTime = plan.courseType == CourseType.ONE_TIME
  val courseTypes = if (medication == null) listOf(CourseType.ONE_TIME, CourseType.SHORT_TERM, CourseType.LONG_TERM)
    else listOf(CourseType.SHORT_TERM, CourseType.LONG_TERM)
  val specs = remember(name, form, drugCatalog) {
    drugCatalog.filter { it.genericName == name.trim() && it.formType == form }
      .flatMap { DrugSpecCodec.parse(it.specsSpecPackList, it.specification, it.packSize) }.distinct()
  }
  val match = existingMedications.singleOrNull {
    it.name.trim() == name.trim() && (spec.isBlank() || it.specification.trim() == spec.trim()) && it.unit == unit
  }
  val packSize = pack.toIntOrNull()?.takeIf { it > 0 }
  val remaining = QuantityFormatter.parseNonNegative(stock)
  val daily = remember(plan) { ScheduleDoseResolver.computeAverageDailyDose(plan.toEntities(0)) }
  val low = when (threshold) {
    "3 天用量" -> daily * 3
    "7 天用量" -> daily * 7
    else -> QuantityFormatter.parsePositive(threshold)
  }
  val amount = QuantityFormatter.parsePositive(dose)
  val basicValid = name.isNotBlank() && remaining != null && packSize != null && low != null && low > 0
  val canContinue = if (oneTime) name.isNotBlank() && amount != null
    else basicValid && (!planStep || validateSchedulePlan(plan))
  fun back() {
    if (planStep) planStep = false else onDismiss()
  }
  BackHandler { back() }

  Column(Modifier.fillMaxSize().background(MedBg).systemBarsPadding().imePadding()) {
    Row(verticalAlignment = Alignment.CenterVertically) {
      IconButton(onClick = ::back) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "返回") }
      Text(if (medication == null) "新增药品" else "编辑药品", style = MaterialTheme.typography.titleLarge)
    }
    if (!oneTime) {
      Row(Modifier.padding(horizontal = 16.dp).background(MedSurfaceMuted, RoundedCornerShape(14.dp)).padding(4.dp)) {
        listOf("1. 药品与库存", "2. 服药计划").forEachIndexed { index, label ->
          val active = planStep == (index == 1)
          Surface(
            onClick = { planStep = index == 1 },
            enabled = index == 0 || basicValid,
            color = if (active) MedSurface else MedSurfaceMuted,
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier.weight(1f),
          ) {
            Box(Modifier.padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
              Text(label, color = if (active) MedRed else MedTextSecondary, fontWeight = FontWeight.SemiBold)
            }
          }
        }
      }
    }
    key(planStep) {
      Column(
        Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        if (planStep) {
          Surface(color = MedRedSoft, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
            Text("$name  $spec · 余量 $stock $unit", modifier = Modifier.padding(12.dp), color = MedRed)
          }
          MedicationScheduleEditorSection(plan, unit, { plan = it })
        } else {
          CompactDropdownField("用药疗程", CourseType.labelOf(plan.courseType), courseTypes.map(CourseType::labelOf), { index, _ ->
            val type = courseTypes[index]
            plan = plan.copy(
              courseType = type,
              scheduleMode = if (type == CourseType.SHORT_TERM) ScheduleMode.DAILY_FIXED else plan.scheduleMode,
              endDate = if (type == CourseType.SHORT_TERM) plan.endDate.ifBlank {
                ScheduleDoseResolver.addDaysIso(plan.startDate, 6)
              } else "",
            )
          })
          DrugCatalogSearchField(name, { name = it }, drugCatalog, { drug ->
            name = drug.genericName
            form = MedicationEnums.findForm(drug.formType).storedType
            unit = MedicationEnums.normalizeUnitForForm(form, drug.unit)
            val first = DrugSpecCodec.parse(drug.specsSpecPackList, drug.specification, drug.packSize).firstOrNull()
            spec = first?.spec ?: drug.specification
            pack = (first?.packSize ?: drug.packSize).toString()
            if (medication == null) {
              stock = pack
              dose = QuantityFormatter.format(drug.defaultDailyDosage)
              plan = plan.copy(fixedDoseAmount = drug.defaultDailyDosage, mealNote = MedicationEnums.normalizeMealNote(drug.defaultMealNote))
            }
          })
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CompactDropdownField("药品剂型", MedicationEnums.labelFor(form), MedicationEnums.FORMS.map { it.label }, { i, _ ->
              if (form != MedicationEnums.FORMS[i].storedType) {
                form = MedicationEnums.FORMS[i].storedType
                unit = MedicationEnums.defaultUnitFor(form)
                spec = ""
              }
            }, Modifier.weight(0.42f))
            if (specs.size > 1) {
              CompactDropdownField("规格", spec, specs.map { it.displayLabel(unit) }, { index, _ ->
                spec = specs[index].spec
                pack = specs[index].packSize.toString()
                if (medication == null) stock = pack
              }, Modifier.weight(0.58f))
            } else {
              EditableDropdownField("规格", spec, FormPresets.specifications(form).asOptions(), { spec = it }, Modifier.weight(0.58f))
            }
          }
          if (oneTime) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              EditableDropdownField("单次剂量", dose, FormPresets.doses(unit).asLabeledOptions(), { dose = it },
                Modifier.weight(1f), unit, isError = amount == null)
              DatePickerTriggerField("服药时间", time, { pickingTime = true }, Modifier.weight(1f))
            }
            EditableDropdownField("备注", note, FormPresets.logNotes.asOptions(), { note = it })
            if (match != null) Row(verticalAlignment = Alignment.CenterVertically) {
              Checkbox(deduct, { deduct = it })
              Text("同步扣减库存（剩余 ${QuantityFormatter.format(match.remainingCount)} $unit）")
            }
          } else {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              EditableDropdownField("每盒数量", pack, FormPresets.packSizes.asOptions(), { pack = it },
                Modifier.weight(1f), unit, isError = packSize == null)
              val quantities = packSize?.let { FormPresets.remaining(it).asLabeledOptions() } ?: FormPresets.packSizes.asOptions()
              EditableDropdownField("当前余量", stock, quantities,
                { stock = it }, Modifier.weight(1f), unit, isError = remaining == null)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
              Text("低库存预警", Modifier.weight(0.42f), fontWeight = FontWeight.SemiBold)
              val options = FormPresets.thresholds(daily, keepDays = true).asLabeledOptions()
              EditableDropdownField("提醒阈值", threshold, options, { threshold = it },
                Modifier.weight(0.58f), unit.takeUnless { "天用量" in threshold }, isError = low == null)
            }
          }
        }
      }
    }
    Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
      if (planStep) OutlinedButton(onClick = ::back, modifier = Modifier.weight(1f)) { Text("上一步") }
      Button(
        enabled = canContinue,
        modifier = Modifier.weight(1.6f),
        colors = ButtonDefaults.buttonColors(containerColor = MedRed),
        onClick = {
          when {
            oneTime -> onSaveOneTime(name.trim(), spec.trim().ifBlank { match?.specification.orEmpty() },
              unit, form, amount!!, time, note, match?.id, match != null && deduct)
            !planStep -> planStep = true
            else -> {
              val clean = name.trim()
              val short = if (clean == medication?.name) medication.shortName else if (clean.length > 5) clean.take(4) else clean
              val base = medication ?: MedicationEntity(name = clean, shortName = short, specification = spec, remainingCount = remaining!!)
              onSave(base.copy(name = clean, shortName = short, specification = spec.trim(), formType = form,
                unit = unit, packSize = packSize!!, remainingCount = remaining!!, lowStockThreshold = low!!), plan)
            }
          }
        },
      ) {
        Text(when { oneTime -> "确认记录已服"; planStep -> "保存"; else -> "下一步：设置服药计划 →" })
      }
    }
  }
  if (pickingTime) WheelTimePickerDialog("服药时间", time, { pickingTime = false }, { time = it; pickingTime = false })
}

@Composable
fun SavedPlanReminderDialog(health: ReminderHealthStatus, onDismiss: () -> Unit) {
  val context = LocalContext.current
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("计划已保存，提醒还需要设置") },
    text = {
      val missing = health.missingSavePromptItems.joinToString("」、「")
      val reason = if (!health.ignoringBatteryOptimizations) {
        "后台运行受限时，锁屏后提醒可能延迟，持续响铃也可能被系统拦截。"
      } else "否则提醒可能延迟或看不到。"
      Text("请开启「$missing」。$reason")
    },
    confirmButton = {
      Column {
        if (!health.isNotificationReady) {
          TextButton(onClick = {
            onDismiss()
            ReminderScheduler.openNotificationSettings(context)
          }) { Text("打开通知设置") }
        }
        if (!health.canScheduleExactAlarms) {
          TextButton(onClick = {
            onDismiss()
            ReminderScheduler.openExactAlarmSettings(context)
          }) { Text("开启精确闹钟") }
        }
        if (!health.ignoringBatteryOptimizations) {
          TextButton(onClick = {
            onDismiss()
            ReminderScheduler.openBatteryOptimizationSettings(context)
          }) { Text("开启后台不受限制") }
        }
      }
    },
    dismissButton = { TextButton(onClick = onDismiss) { Text("稍后处理") } },
  )
}
