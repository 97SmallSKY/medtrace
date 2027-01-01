package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.local.*
import com.example.reminder.ReminderHealthStatus
import com.example.reminder.ReminderScheduler
import com.example.ui.components.*
import com.example.ui.theme.*

private class DrugDraft(medication: MedicationEntity? = null) {
  var name by mutableStateOf(medication?.name.orEmpty())
  var spec by mutableStateOf(medication?.specification.orEmpty())
  var form by mutableStateOf(medication?.formType ?: MedFormType.TABLET)
  var unit by mutableStateOf(medication?.unit ?: MedicationEnums.defaultUnitFor(form))
  var pack by mutableStateOf((medication?.packSize ?: 14).toString())
  var stock by mutableStateOf(QuantityFormatter.format(medication?.remainingCount ?: 14.0))
  var threshold by mutableStateOf(QuantityFormatter.format(medication?.lowStockThreshold ?: 7.0))
  var dose by mutableStateOf("1")
  var regular by mutableStateOf("0")
  var restock by mutableStateOf(medication?.restockReminderEnabled ?: false)
  val amount by derivedStateOf { QuantityFormatter.parsePositive(dose) }
  val packSize by derivedStateOf { pack.toIntOrNull()?.takeIf { it > 0 } }
  val remaining by derivedStateOf { QuantityFormatter.parseNonNegative(stock) }
}

@Composable
fun MedicationWizardScreen(
  drugCatalog: List<DrugCatalogEntity>,
  existingMedications: List<MedicationEntity>,
  medication: MedicationEntity?,
  schedules: List<MedicationScheduleEntity>,
  startAtPlan: Boolean,
  onDismiss: () -> Unit,
  onSave: (List<Pair<MedicationEntity, MedicationSchedulePlan>>, String) -> Unit,
  onSaveOneTime: (String, String, String, String, Double, String, String, Long?, Boolean) -> Unit,
  initialOneTime: Boolean = false,
) {
  var plan by remember {
    mutableStateOf(
      if (medication == null) MedicationSchedulePlan(mealNote = "饭后")
      else MedicationSchedulePlan.fromExistingSchedules(
        schedules.filter { it.medicationId == medication.id }, medication.dailyDosage, medication.dosageNote,
      )
    )
  }
  var time by remember { mutableStateOf(DateUtils.formatTime(System.currentTimeMillis())) }
  var note by remember { mutableStateOf("") }
  var deduct by remember { mutableStateOf(true) }
  var pickingTime by remember { mutableStateOf(false) }
  val oneTime = initialOneTime && medication == null
  val drafts = remember { mutableStateListOf(DrugDraft(medication)) }
  val first = drafts.first()
  val multiple = drafts.size > 1
  val cycle = plan.scheduleMode == ScheduleMode.CYCLE_VARIABLE
  var customName by remember { mutableStateOf<String?>(null) }
  val suggestedName = when (plan.timesOfDay.minOrNull()?.substringBefore(":")?.toIntOrNull()) {
    in 5..10 -> "早间同服"
    in 11..14 -> "午间同服"
    in 17..22 -> "晚间同服"
    else -> "同服药组"
  }
  var showStock by remember { mutableStateOf(false) }
  val match = if (!oneTime) null else existingMedications.singleOrNull {
    it.isActive && !it.isDeleted && it.name.trim() == first.name.trim() &&
      (first.spec.isBlank() || it.specification.trim() == first.spec.trim()) && it.unit == first.unit
  }
  val plans = if (oneTime) emptyList() else drafts.map { draft ->
    val amount = draft.amount ?: 0.0
    when {
      medication != null -> plan
      cycle -> plan.copy(specialDoseAmount = amount, regularDoseAmount = QuantityFormatter.parseNonNegative(draft.regular) ?: -1.0)
      else -> plan.copy(fixedDoseAmount = amount)
    }
  }
  val dailyAmounts = remember(plans) {
    plans.map { ScheduleDoseResolver.computeAverageDailyDose(it.toEntities(0)) }
  }
  val thresholds = plans.mapIndexed { index, _ ->
    when (val threshold = drafts[index].threshold) {
      "3 天用量" -> dailyAmounts[index] * 3
      "7 天用量" -> dailyAmounts[index] * 7
      else -> QuantityFormatter.parsePositive(threshold)
    }
  }
  val entries = plans.mapIndexedNotNull { index, schedule ->
    val draft = drafts[index]
    val clean = draft.name.trim()
    val packSize = draft.packSize ?: return@mapIndexedNotNull null
    val remaining = draft.remaining ?: return@mapIndexedNotNull null
    val low = thresholds[index] ?: return@mapIndexedNotNull null
    if (clean.isBlank() || !validateSchedulePlan(schedule)) return@mapIndexedNotNull null
    val short = if (clean == medication?.name) medication.shortName else if (clean.length > 5) clean.take(4) else clean
    val base = medication ?: MedicationEntity(name = clean, shortName = short, specification = draft.spec, remainingCount = remaining)
    base.copy(name = clean, shortName = short, specification = draft.spec.trim(), formType = draft.form,
      unit = draft.unit, packSize = packSize, remainingCount = remaining, lowStockThreshold = low,
      restockReminderEnabled = draft.restock) to schedule
  }
  val scroll = rememberScrollState()
  var jumpToPlan by remember { mutableStateOf(startAtPlan) }
  var planTop by remember { mutableIntStateOf(0) }
  LaunchedEffect(planTop) {
    if (jumpToPlan && planTop > 0) {
      scroll.scrollTo(planTop)
      jumpToPlan = false
    }
  }
  BackHandler(onBack = onDismiss)
  Column(Modifier.fillMaxSize().background(MedBg).systemBarsPadding().imePadding()) {
    Row(verticalAlignment = Alignment.CenterVertically) {
      IconButton(onClick = onDismiss) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "返回") }
      Text(when { oneTime -> "记一次服药"; medication == null -> "设置服药计划"; else -> "编辑药品" },
        style = MaterialTheme.typography.titleLarge)
    }
    Column(
      Modifier.weight(1f).verticalScroll(scroll).padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      drafts.forEachIndexed { index, draft ->
        key(draft) {
          with(draft) {
            if (multiple) Row(verticalAlignment = Alignment.CenterVertically) {
              Text("药品 ${index + 1}", Modifier.weight(1f), fontWeight = FontWeight.Bold)
              IconButton(onClick = { drafts.remove(draft) }) {
                Icon(Icons.Rounded.Close, "移除药品 ${index + 1}")
              }
            }
            val specs = remember(name, form, drugCatalog) {
              drugCatalog.filter { it.genericName == name.trim() && it.formType == form }
                .flatMap { DrugSpecCodec.parse(it.specsSpecPackList, it.specification, it.packSize) }.distinct()
            }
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
                if (index == 0) plan = plan.copy(mealNote = MedicationEnums.normalizeMealNote(drug.defaultMealNote))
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
            if (medication == null) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              val doses = FormPresets.doses(unit).asLabeledOptions()
              EditableDropdownField(if (cycle) "特殊日剂量" else "单次剂量", dose, doses, { dose = it },
                Modifier.weight(1f), unit, isError = amount == null)
              if (cycle) EditableDropdownField("常规日剂量", regular, listOf(DropdownOption("0 停药", "0")) + doses,
                { regular = it }, Modifier.weight(1f), unit, isError = plans[index].regularDoseAmount < 0)
              if (oneTime) DatePickerTriggerField("服药时间", time, { pickingTime = true }, Modifier.weight(1f))
            }
          }
        }
      }
      if (oneTime) {
        EditableDropdownField("备注", note, FormPresets.logNotes.asOptions(), { note = it })
        if (match != null) Row(verticalAlignment = Alignment.CenterVertically) {
          Checkbox(deduct, { deduct = it })
          Text("同步扣减库存（剩余 ${QuantityFormatter.format(match.remainingCount)} ${first.unit}）")
        }
      } else {
        if (medication == null) {
          OutlinedButton(onClick = { drafts.add(DrugDraft()) }, modifier = Modifier.fillMaxWidth().testTag("wizard_add_group_med")) {
            Text("+ 再加一种同服药品")
          }
          if (multiple) {
            OutlinedTextField(customName ?: suggestedName, { customName = it }, label = { Text("服药组名称") },
              singleLine = true, modifier = Modifier.fillMaxWidth().testTag("wizard_group_name_input"))
            Text("多种同服药品已自动建组，首页可一键确认", color = MedTextSecondary, style = MaterialTheme.typography.bodySmall)
          }
        }
        Text("服药时间与疗程", fontWeight = FontWeight.Bold,
          modifier = Modifier.onGloballyPositioned { if (jumpToPlan) planTop = it.positionInParent().y.toInt() })
        val courseTypes = listOf(CourseType.SHORT_TERM, CourseType.LONG_TERM)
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
        MedicationScheduleEditorSection(plan, first.unit, { plan = it }, showDoseFields = medication != null)
        Surface(onClick = { showStock = !showStock }, modifier = Modifier.fillMaxWidth().testTag("wizard_stock_toggle"),
          shape = RoundedCornerShape(14.dp), color = MedSurface) {
          Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
              Text("库存与低库存通知（选填）", fontWeight = FontWeight.SemiBold)
              val enabled = drafts.count { it.restock }
              val summary = if (multiple) "共 ${drafts.size} 种药" else "余量 ${first.stock} ${first.unit}"
              Text("$summary · " + if (enabled == 0) "低库存通知关闭" else "${enabled} 种已开启通知",
                color = MedTextSecondary, style = MaterialTheme.typography.bodySmall)
            }
            Icon(if (showStock) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null)
          }
        }
        if (showStock) drafts.forEachIndexed { index, draft ->
          with(draft) {
            if (multiple) Text(name.ifBlank { "药品 ${index + 1}" }, fontWeight = FontWeight.Bold)
            val daily = dailyAmounts[index]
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
                Modifier.weight(0.58f), unit.takeUnless { "天用量" in threshold }, isError = thresholds[index] == null)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
              Text("开启低库存通知", Modifier.weight(1f))
              Switch(restock, { restock = it })
            }
          }
        }
      }
    }
    Button(
      enabled = if (oneTime) first.name.isNotBlank() && first.amount != null else entries.size == drafts.size,
      modifier = Modifier.padding(16.dp).fillMaxWidth(),
      colors = ButtonDefaults.buttonColors(containerColor = MedRed),
      onClick = {
        if (oneTime) onSaveOneTime(first.name.trim(), first.spec.trim().ifBlank { match?.specification.orEmpty() },
          first.unit, first.form, first.amount!!, time, note, match?.id, match != null && deduct)
        else onSave(entries, if (multiple) customName.orEmpty().trim().ifBlank { suggestedName } else "")
      },
    ) {
      Text(when { oneTime -> "确认记录已服"; medication == null -> "保存服药计划"; else -> "保存" })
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
