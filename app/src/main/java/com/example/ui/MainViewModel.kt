package com.example.ui

import android.app.Application
import android.content.Context
import android.widget.Toast
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.MedTraceApp
import com.example.data.config.AppConfig
import com.example.data.local.AiAdviceEntity
import com.example.data.local.AppointmentType
import com.example.data.local.CheckupRecordEntity
import com.example.data.local.CheckupStatus
import com.example.data.local.CheckInUndo
import com.example.data.local.isPendingDose
import com.example.data.local.DateUtils
import com.example.data.local.DoctorOrderEntity
import com.example.data.local.DrugCatalogEntity
import com.example.data.local.HospitalHistoryEntity
import com.example.data.local.MedFormType
import com.example.data.local.MedStatus
import com.example.data.local.MedicalImageEntity
import com.example.data.local.MedicalVisitEntity
import com.example.data.local.MedicationEntity
import com.example.data.local.MedicationLogEntity
import com.example.data.local.MedicationScheduleEntity
import com.example.data.local.MedicationSchedulePlan
import com.example.data.local.QuantityFormatter
import com.example.data.local.ScheduleDoseResolver
import com.example.data.local.VitalRecordEntity
import com.example.data.local.VitalType
import com.example.data.remote.AudioTranscriptionClient
import com.example.reminder.ReminderHealthStatus
import com.example.reminder.ReminderScheduler
import com.example.reminder.findMissedOverdueTasks
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

internal suspend fun cancelRemovedTaskAlarm(context: Context, id: Long, isCheckup: Boolean) {
  if (isCheckup) ReminderScheduler.cancelCheckupAlarm(context, id)
  else ReminderScheduler.cancelScheduleAlarms(context, id)
}

// 日历和任务列表都先按完整日志排除已覆盖的计划，再计算当天的虚拟剂量。
internal fun unrecordedDosesForDate(
  dateIso: String,
  dateLogs: List<MedicationLogEntity>,
  schedules: List<MedicationScheduleEntity>,
): Sequence<Pair<MedicationScheduleEntity, Double>> {
  val coveredScheduleIds = dateLogs.mapNotNull { it.scheduleId }.toSet()
  return schedules.asSequence()
    .filter { it.id !in coveredScheduleIds }
    .mapNotNull { schedule ->
      ScheduleDoseResolver.resolveDoseForDate(schedule, dateIso)?.let { schedule to it }
    }
}

enum class CalendarDayStatus {
  NONE,
  ALL_DONE,
  PARTIAL_OR_DELAYED,
  HAS_MISSED,
}

data class DayStripItem(
  val dateIso: String,
  val weekdayLabel: String,
  val dayNumber: Int,
  val isToday: Boolean,
  val isSelected: Boolean,
  val allCompleted: Boolean,
  val hasMissedOrSkipped: Boolean,
  val hasLogs: Boolean,
  val status: CalendarDayStatus = CalendarDayStatus.NONE,
)

sealed interface TodayItem {
  val key: String
  val timeOfDay: String
  val title: String
  val subtitle: String

  data class MedItem(
    val log: MedicationLogEntity,
    val remainingCount: Double?,
    val lowStockThreshold: Double,
    val unit: String,
    val isVirtualUnrecorded: Boolean = false,
    val groupId: String = "",
    val groupName: String = "",
  ) : TodayItem {
    override val key: String =
      if (isVirtualUnrecorded) "vmed_${log.scheduleId}_${log.scheduledDate}" else "med_${log.id}"
    override val timeOfDay: String = log.scheduledTimeOfDay
    override val title: String = log.medicationNameSnapshot
    override val subtitle: String =
      "${log.specSnapshot} · ${QuantityFormatter.format(log.doseAmount)} $unit · ${log.doseNoteSnapshot}"
    val isLowStock: Boolean = remainingCount != null && remainingCount <= lowStockThreshold
  }

  data class CheckupItem(val checkup: CheckupRecordEntity) : TodayItem {
    override val key: String = "checkup_${checkup.id}"
    override val timeOfDay: String = checkup.scheduledTime
    override val title: String = checkup.title
    override val subtitle: String = "${checkup.hospital} · ${checkup.location}"
  }
}

data class TodayTimeGroup(
  val timeOfDay: String,
  val items: List<TodayItem>,
) {
  val allDone: Boolean
    get() =
      items.all { item ->
        when (item) {
          is TodayItem.MedItem ->
            !item.isVirtualUnrecorded &&
              (item.log.status == MedStatus.TAKEN ||
                (item.log.status == MedStatus.DELAYED && item.log.actualTakenAt != null) ||
                item.log.status == MedStatus.SKIPPED)
          is TodayItem.CheckupItem -> item.checkup.status != CheckupStatus.UPCOMING
        }
      }
}

data class TodayUiState(
  val todayIso: String = DateUtils.todayIso(),
  val selectedDateIso: String = DateUtils.todayIso(),
  val headerDateLabel: String = DateUtils.formatHeaderDate(),
  val weekStrip: List<DayStripItem> = emptyList(),
  val dayStatusByIso: Map<String, CalendarDayStatus> = emptyMap(),
  val groups: List<TodayTimeGroup> = emptyList(),
  val missedOverdueItems: List<TodayItem.MedItem> = emptyList(),
  val medications: List<MedicationEntity> = emptyList(),
  val allMedications: List<MedicationEntity> = emptyList(),
  val schedules: List<MedicationScheduleEntity> = emptyList(),
  val lowStockCount: Int = 0,
  val selectedMedicationId: Long? = null,
  val stoppedMedications: List<MedicationEntity> = emptyList(),
  val allLogs: List<MedicationLogEntity> = emptyList(),
  val allVisits: List<MedicalVisitEntity> = emptyList(),
  val allImages: List<MedicalImageEntity> = emptyList(),
  val doctorOrders: List<DoctorOrderEntity> = emptyList(),
  val allCheckups: List<CheckupRecordEntity> = emptyList(),
  val aiAdvice: List<AiAdviceEntity> = emptyList(),
  val bpVitals: List<VitalRecordEntity> = emptyList(),
  val glucoseVitals: List<VitalRecordEntity> = emptyList(),
  val hospitalHistory: List<HospitalHistoryEntity> = emptyList(),
  val drugCatalog: List<DrugCatalogEntity> = emptyList(),
) {
  val isViewingToday: Boolean
    get() = selectedDateIso == todayIso

  val isViewingFuture: Boolean
    get() = selectedDateIso > todayIso
}

class MainViewModel(application: Application) : AndroidViewModel(application) {
  private val app = application as MedTraceApp
  private val repository = app.container.repository
  private val database = app.container.database

  private val _resumeTime = MutableStateFlow(System.currentTimeMillis())
  private val todayIso get() = DateUtils.formatIsoDate(_resumeTime.value)
  private val _reminderPrompt = MutableStateFlow<ReminderHealthStatus?>(null)
  val reminderPrompt = _reminderPrompt.asStateFlow()
  private val _selectedDateIso = MutableStateFlow(todayIso)
  private val _selectedMedId = MutableStateFlow<Long?>(null)
  private val _checkInUndo = MutableStateFlow<List<CheckInUndo>?>(null)
  val checkInUndo = _checkInUndo.asStateFlow()
  private val _snackbarMessage = MutableStateFlow<String?>(null)
  val snackbarMessage: StateFlow<String?> = _snackbarMessage.asStateFlow()
  private val _transcribingOrderId = MutableStateFlow<Long?>(null)
  val transcribingOrderId: StateFlow<Long?> = _transcribingOrderId.asStateFlow()

  private val archiveFlow =
    combine(
      repository.allVisits,
      repository.allImages,
      repository.allDoctorOrders,
      repository.allCheckups,
    ) { visits, images, orders, checkups ->
      ArchiveBundle(visits, images, orders, checkups)
    }

  private val vitalsAndDictFlow =
    combine(
      repository.observeVitals(VitalType.BLOOD_PRESSURE),
      repository.observeVitals(VitalType.BLOOD_GLUCOSE),
      repository.recentHospitals,
      repository.drugCatalog,
      repository.allAiAdvice,
    ) { bp, glucose, hospitals, catalog, advice ->
      VitalsAndDict(bp, glucose, hospitals, catalog, advice)
    }

  private val coreFlow =
    combine(
      repository.allMedicationsIncludingDeleted,
      repository.activeSchedules,
      repository.allLogs,
      _selectedDateIso,
      _selectedMedId,
    ) { allMeds, schedules, allLogs, selectedDate, selectedMedId ->
      CoreBundle(allMeds, schedules, allLogs, selectedDate, selectedMedId)
    }

  val uiState: StateFlow<TodayUiState> =
    combine(coreFlow, archiveFlow, vitalsAndDictFlow, repository.stoppedMedications, _resumeTime) {
      core, archive, vd, stopped, now ->
      val todayIso = DateUtils.formatIsoDate(now)
      val activeMeds =
        core.allMeds
          .filter { !it.isDeleted }
          .sortedWith(compareBy<MedicationEntity> { it.remainingCount - it.lowStockThreshold }.thenBy { it.id })
      val medMap = core.allMeds.associateBy { it.id }
      val activeSchedules = core.schedules.filter { medMap[it.medicationId]?.isDeleted == false }

      // 删除标记仍占用当天计划，日历和任务列表只统计可见记录。
      val logsByDate = core.allLogs.filterNot {
        it.isPendingDose && it.scheduledDate >= todayIso && medMap[it.medicationId]?.isDeleted != false
      }.groupBy { it.scheduledDate }
      val dayStatusByIso =
        logsByDate.mapValues { (dateIso, records) ->
          val dayLogs = records.filter { it.status != MedStatus.DELETED }
          val isPast = dateIso < todayIso
          val hasVirtualDose = unrecordedDosesForDate(dateIso, records, activeSchedules).any()
          when {
            isPast && hasVirtualDose -> CalendarDayStatus.HAS_MISSED
            dayLogs.isEmpty() -> CalendarDayStatus.NONE
            dayLogs.any { it.status == MedStatus.MISSED || (it.isPendingDose && isPast) } ->
              CalendarDayStatus.HAS_MISSED
            !hasVirtualDose && dayLogs.all { it.status == MedStatus.TAKEN } ->
              CalendarDayStatus.ALL_DONE
            dayLogs.any { (it.status == MedStatus.DELAYED && it.actualTakenAt != null) || it.status == MedStatus.SKIPPED || it.status == MedStatus.TAKEN } ->
              CalendarDayStatus.PARTIAL_OR_DELAYED
            else -> CalendarDayStatus.NONE
          }
        }

      // Top 7-day capsule strip (past 6 days + today), dynamically recomputed when any log changes
      val weekStrip =
        (-6..0).map { offset ->
          val iso = DateUtils.offsetDaysIso(offset)
          val dayLogs = logsByDate[iso].orEmpty()
          val status = dayStatusByIso[iso] ?: CalendarDayStatus.NONE
          val hasLogs = status != CalendarDayStatus.NONE || dayLogs.any { it.status != MedStatus.DELETED }
          DayStripItem(
            dateIso = iso,
            weekdayLabel = DateUtils.weekdayShortLabel(offset),
            dayNumber = DateUtils.dayOfMonthNumber(offset),
            isToday = offset == 0,
            isSelected = iso == core.selectedDate,
            allCompleted = status == CalendarDayStatus.ALL_DONE,
            hasMissedOrSkipped = status == CalendarDayStatus.HAS_MISSED || status == CalendarDayStatus.PARTIAL_OR_DELAYED,
            hasLogs = hasLogs,
            status = status,
          )
        }

      // Logs for currently selected date + dynamic backfill/preview via unified ScheduleDoseResolver
      val dateLogs = logsByDate[core.selectedDate].orEmpty()
      val isPastDate = core.selectedDate < todayIso

      val schedulesById = activeSchedules.associateBy { it.id }
      val medItems = buildList {
        dateLogs.filter { it.status != MedStatus.DELETED }.forEach { log ->
          val med = log.medicationId?.let { medMap[it] }
          add(
            TodayItem.MedItem(
              log = log,
              remainingCount = med?.remainingCount,
              lowStockThreshold = med?.lowStockThreshold ?: 10.0,
              unit = med?.unit ?: "片",
              isVirtualUnrecorded = false,
              groupId = schedulesById[log.scheduleId]?.groupId.orEmpty(),
              groupName = schedulesById[log.scheduleId]?.groupName.orEmpty(),
            )
          )
        }

        unrecordedDosesForDate(core.selectedDate, dateLogs, activeSchedules)
          .forEach { (schedule, resolvedDose) ->
            val med = medMap.getValue(schedule.medicationId)
            val virtualLog =
              MedicationLogEntity(
                id = 0L,
                scheduleId = schedule.id,
                medicationId = med.id,
                medicationNameSnapshot = med.name,
                shortNameSnapshot = med.shortName,
                specSnapshot = med.specification,
                doseNoteSnapshot = schedule.mealNote,
                doseAmount = resolvedDose,
                scheduledDate = core.selectedDate,
                scheduledTimeOfDay = schedule.timeOfDay,
                scheduledAt = DateUtils.epochForIsoAndTime(core.selectedDate, schedule.timeOfDay),
                status = if (isPastDate) MedStatus.MISSED else MedStatus.PENDING,
              )
            add(
              TodayItem.MedItem(
                log = virtualLog,
                remainingCount = med.remainingCount,
                lowStockThreshold = med.lowStockThreshold,
                unit = med.unit,
                isVirtualUnrecorded = true,
                groupId = schedule.groupId,
                groupName = schedule.groupName,
              )
            )
          }
      }

      val missedIds = if (core.selectedDate == todayIso) {
        findMissedOverdueTasks(now, todayIso, activeMeds, activeSchedules, dateLogs).map { it.id }.toSet()
      } else emptySet()

      val dateCheckups =
        archive.checkups
          .filter { it.scheduledDate == core.selectedDate }
          .map { TodayItem.CheckupItem(it) }

      val groups =
        (medItems + dateCheckups)
          .groupBy { it.timeOfDay }
          .toSortedMap()
          .map { (time, items) -> TodayTimeGroup(time, items) }

      val lowStockCount = activeMeds.count { it.remainingCount <= it.lowStockThreshold }
      val effectiveSelectedId =
        core.selectedMedId?.takeIf { id -> activeMeds.any { it.id == id } }
          ?: activeMeds.firstOrNull()?.id

      TodayUiState(
        todayIso = todayIso,
        selectedDateIso = core.selectedDate,
        headerDateLabel = DateUtils.formatHeaderDateFromIso(core.selectedDate),
        weekStrip = weekStrip,
        dayStatusByIso = dayStatusByIso,
        groups = groups,
        missedOverdueItems = medItems.filter { it.log.scheduleId in missedIds }.sortedBy { it.timeOfDay },
        medications = activeMeds,
        allMedications = core.allMeds,
        schedules = core.schedules,
        lowStockCount = lowStockCount,
        selectedMedicationId = effectiveSelectedId,
        stoppedMedications = stopped,
        allLogs = core.allLogs.filter { it.status != MedStatus.DELETED },
        allVisits = archive.visits,
        allImages = archive.images,
        doctorOrders = archive.orders,
        allCheckups = archive.checkups,
        aiAdvice = vd.aiAdvice,
        bpVitals = vd.bp,
        glucoseVitals = vd.glucose,
        hospitalHistory = vd.hospitals,
        drugCatalog = vd.catalog,
      )
    }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = TodayUiState(),
      )

  fun refreshMissedOverdueTasks() {
    val followToday = _selectedDateIso.value == todayIso
    val now = System.currentTimeMillis()
    _resumeTime.value = now
    val date = todayIso
    if (followToday) _selectedDateIso.value = date
    viewModelScope.launch {
      val missed = findMissedOverdueTasks(
        now, date, repository.activeMedications.first(), repository.activeSchedules.first(),
        repository.observeLogsBetween(date, date).first(),
      )
      ReminderScheduler.notifyMissedOnce(app, date, missed)
    }
  }

  fun dismissReminderPrompt() {
    _reminderPrompt.value = null
  }

  private suspend fun syncSavedPlan(reminderEnabled: Boolean) {
    if (reminderEnabled) {
      val health = ReminderScheduler.getReminderHealth(app)
      _reminderPrompt.value = health.takeIf { it.missingSavePromptItems.isNotEmpty() }
    }
    ReminderScheduler.scheduleAllActiveReminders(app, database)
  }

  fun clearSnackbar() {
    _snackbarMessage.value = null
  }

  fun showMessage(msg: String) {
    _snackbarMessage.value = msg
  }

  fun selectDate(iso: String) {
    _selectedDateIso.value = iso
  }

  fun goToToday() {
    _selectedDateIso.value = todayIso
  }

  fun selectMedication(id: Long) {
    _selectedMedId.value = id
  }

  fun toggleMedicationItem(item: TodayItem.MedItem, syncStock: Boolean = true) {
    val nextStatus =
      if (!item.isVirtualUnrecorded && item.log.status == MedStatus.TAKEN) MedStatus.PENDING
      else MedStatus.TAKEN
    saveMedicationLogStatus(
      item = item,
      newStatus = nextStatus,
      actualTimeOfDay = DateUtils.formatTime(System.currentTimeMillis()),
      offerUndo = true,
      note = item.log.note,
      syncStock = syncStock,
    )
  }

  fun dismissCheckInUndo() {
    _checkInUndo.value = null
  }

  fun confirmMedicationGroup(pendingItems: List<TodayItem.MedItem>) {
    dismissCheckInUndo()
    viewModelScope.launch {
      val medPairs = pendingItems.map { it.log to it.isVirtualUnrecorded }
      val changes = repository.confirmAllForDate(medPairs, checkupIds = emptyList(), syncStock = true)
      if (changes.isEmpty()) return@launch
      pendingItems.filter { it.log.scheduledDate == todayIso && (it.isVirtualUnrecorded || it.log.isPendingDose) }
        .forEach { item -> item.log.scheduleId?.let { ReminderScheduler.cancelOverdueAndSnoozeAlarm(app, it) } }
      ReminderScheduler.scheduleAllActiveReminders(app, database)
      _checkInUndo.value = changes
    }
  }

  fun undoCheckIn(change: List<CheckInUndo>) {
    dismissCheckInUndo()
    viewModelScope.launch {
      repository.undoCheckIn(change)
      ReminderScheduler.scheduleAllActiveReminders(app, database)
    }
  }

  fun saveMedicationLogStatus(
    item: TodayItem.MedItem,
    newStatus: String,
    actualTimeOfDay: String?,
    note: String,
    syncStock: Boolean,
    offerUndo: Boolean = false,
  ) {
    dismissCheckInUndo()
    viewModelScope.launch {
      val change = repository.upsertMedicationLogStatus(
        existingLogId = if (item.isVirtualUnrecorded) null else item.log.id,
        scheduleId = item.log.scheduleId,
        medicationId = item.log.medicationId,
        medicationName = item.log.medicationNameSnapshot,
        shortName = item.log.shortNameSnapshot,
        spec = item.log.specSnapshot,
        doseNote = item.log.doseNoteSnapshot,
        doseAmount = item.log.doseAmount,
        scheduledDate = item.log.scheduledDate,
        scheduledTimeOfDay = item.log.scheduledTimeOfDay,
        newStatus = newStatus,
        actualTimeOfDay = actualTimeOfDay,
        note = note,
        syncStock = syncStock,
      )
      if (item.log.scheduledDate == todayIso &&
        (newStatus == MedStatus.TAKEN || newStatus == MedStatus.SKIPPED || newStatus == MedStatus.DELAYED)
      ) {
        item.log.scheduleId?.let { ReminderScheduler.cancelOverdueAndSnoozeAlarm(app, it) }
        ReminderScheduler.scheduleAllActiveReminders(app, database)
      } else if (item.log.scheduledDate == todayIso && newStatus == MedStatus.PENDING) {
        ReminderScheduler.scheduleAllActiveReminders(app, database)
      }
      if (offerUndo) {
        _checkInUndo.value = listOf(change)
        return@launch
      }
      val stockSuffix = if (syncStock) "（已同步更新库存）" else "（未改动当前库存）"
      _snackbarMessage.value =
        when (newStatus) {
          MedStatus.TAKEN -> "已标记为已服$stockSuffix"
          MedStatus.DELAYED -> "已标记为推迟服用$stockSuffix"
          MedStatus.SKIPPED -> "已标记为跳过$stockSuffix"
          MedStatus.MISSED -> "已标记为漏服$stockSuffix"
          else -> "已更新记录状态$stockSuffix"
        }
    }
  }

  fun toggleCheckup(checkup: CheckupRecordEntity) {
    val next =
      if (checkup.status == CheckupStatus.DONE) CheckupStatus.UPCOMING else CheckupStatus.DONE
    viewModelScope.launch {
      repository.setCheckupStatus(checkup.id, next)
      ReminderScheduler.scheduleAllActiveReminders(app, database)
    }
  }

  fun restockMedication(med: MedicationEntity, addAmount: Double, label: String? = null) {
    if (addAmount <= 0.0) return
    viewModelScope.launch {
      repository.adjustMedicationStock(med.id, addAmount)
      val formatted = QuantityFormatter.formatWithUnit(addAmount, med.unit)
      _snackbarMessage.value = label ?: "${med.shortName} 已补货 +$formatted"
    }
  }

  fun setRestockReminder(id: Long, enabled: Boolean, hint: String) {
    viewModelScope.launch {
      repository.setRestockReminder(id, enabled)
      showMessage(hint)
    }
  }

  fun updateMedicationField(updated: MedicationEntity, hint: String) {
    viewModelScope.launch {
      repository.updateMedication(updated)
      ReminderScheduler.scheduleAllActiveReminders(app, database)
      _snackbarMessage.value = hint
    }
  }

  fun deleteSingleDayMedicationDose(item: TodayItem.MedItem, restoreStock: Boolean) {
    dismissCheckInUndo()
    viewModelScope.launch {
      val log = item.log
      repository.deleteSingleDayMedicationDose(
        existingLogId = if (item.isVirtualUnrecorded) null else log.id,
        scheduleId = log.scheduleId,
        medicationId = log.medicationId,
        medicationName = log.medicationNameSnapshot,
        shortName = log.shortNameSnapshot,
        spec = log.specSnapshot,
        doseNote = log.doseNoteSnapshot,
        doseAmount = log.doseAmount,
        scheduledDate = log.scheduledDate,
        scheduledTimeOfDay = log.scheduledTimeOfDay,
        restoreStock = restoreStock,
      )
      ReminderScheduler.syncAll(app)
      val message = if (restoreStock) "已删除本次服药记录并退回库存" else "已删除本次服药记录"
      Toast.makeText(app, message, Toast.LENGTH_SHORT).show()
    }
  }

  fun stopMedicationPlan(medId: Long) {
    viewModelScope.launch {
      val schedules = database.scheduleDao().getSchedulesByMedication(medId)
      repository.stopMedicationPlan(medId)
      schedules.forEach { cancelRemovedTaskAlarm(app, it.id, isCheckup = false) }
      ReminderScheduler.syncAll(app)
      Toast.makeText(app, "已停用服药计划，历史打卡记录已保留", Toast.LENGTH_SHORT).show()
    }
  }

  fun reactivateMedicationPlan(medId: Long) {
    viewModelScope.launch {
      repository.reactivateMedicationPlan(medId)
      ReminderScheduler.syncAll(app)
      Toast.makeText(app, "已重新启用服药计划和提醒", Toast.LENGTH_SHORT).show()
    }
  }

  fun hardDeleteMedication(medId: Long, deleteHistoryLogs: Boolean) {
    viewModelScope.launch {
      val schedules = database.scheduleDao().getSchedulesByMedication(medId)
      repository.hardDeleteMedication(medId, deleteHistoryLogs)
      schedules.forEach { cancelRemovedTaskAlarm(app, it.id, isCheckup = false) }
      ReminderScheduler.syncAll(app)
      val message = if (deleteHistoryLogs) "已删除药品、计划和历史打卡记录" else "已删除药品和计划，历史打卡记录已保留"
      Toast.makeText(app, message, Toast.LENGTH_SHORT).show()
    }
  }

  fun addMedicationsWithPlan(entries: List<Pair<MedicationEntity, MedicationSchedulePlan>>, groupName: String) {
    viewModelScope.launch {
      val ids = repository.addMedicationsWithPlan(entries, groupName)
      syncSavedPlan(reminderEnabled = true)
      _selectedMedId.value = ids.first()
      _snackbarMessage.value = "已保存 ${ids.size} 种药品的服药计划"
    }
  }

  fun recordOneTimeMedication(
    name: String,
    spec: String,
    unit: String,
    formType: String,
    doseAmount: Double,
    takenTimeOfDay: String,
    note: String,
    linkedMedicationId: Long?,
    syncStock: Boolean,
  ) {
    viewModelScope.launch {
      repository.recordOneTimeMedicationLog(
        name = name,
        spec = spec,
        unit = unit,
        formType = formType,
        doseAmount = doseAmount,
        takenTimeOfDay = takenTimeOfDay,
        note = note,
        linkedMedicationId = linkedMedicationId,
        syncStock = syncStock,
      )
      val stockHint = if (syncStock && linkedMedicationId != null) "并同步扣减库存" else ""
      _snackbarMessage.value = "已记录临时服药「$name」$stockHint"
    }
  }

  fun updateMedicationWithPlan(medication: MedicationEntity, plan: MedicationSchedulePlan) {
    viewModelScope.launch {
      val oldScheduleIds = repository.updateMedicationWithPlan(medication, plan)
      oldScheduleIds.forEach { oldScheduleId -> ReminderScheduler.cancelScheduleAlarms(app, oldScheduleId) }
      syncSavedPlan(medication.reminderEnabled && medication.isActive && !medication.isDeleted)
      _snackbarMessage.value = "已更新「${medication.shortName}」及服药计划"
    }
  }

  fun addDoctorOrderNote(
    title: String,
    detail: String,
    hospital: String,
    department: String,
    audioLocalPath: String?,
    audioDurationSec: Int,
    linkedMedicationIds: String = "",
  ) {
    viewModelScope.launch {
      repository.addDoctorOrderNote(
        title = title,
        detail = detail,
        hospital = hospital,
        department = department,
        audioLocalPath = audioLocalPath,
        audioDurationSec = audioDurationSec,
        linkedMedicationIds = linkedMedicationIds,
      )
      _snackbarMessage.value =
        if (audioLocalPath != null) "已保存医嘱与本地录音「$title」"
        else "已保存医嘱与问诊记录「$title」"
    }
  }

  fun addCheckup(plan: CheckupRecordEntity) {
    viewModelScope.launch {
      repository.addCheckup(
        title = plan.title.trim(), hospital = plan.hospital, location = plan.location,
        scheduledDate = plan.scheduledDate, scheduledTime = plan.scheduledTime,
        reminderEnabled = plan.reminderEnabled, reminderLeadMinutes = plan.reminderLeadMinutes,
        appointmentType = plan.appointmentType, hospitalAddress = plan.hospitalAddress,
        hospitalLat = plan.hospitalLat, hospitalLon = plan.hospitalLon, resultSummary = plan.resultSummary.trim(),
      )
      ReminderScheduler.scheduleAllActiveReminders(app, database)
      _snackbarMessage.value = "已创建${AppointmentType.shortLabel(plan.appointmentType)}计划「${plan.title}」"
    }
  }

  fun updateCheckup(checkup: CheckupRecordEntity) {
    viewModelScope.launch {
      repository.updateCheckup(checkup)
      ReminderScheduler.scheduleAllActiveReminders(app, database)
      _snackbarMessage.value = "已更新就医计划「${checkup.title}」"
    }
  }

  fun deleteCheckup(id: Long) {
    viewModelScope.launch {
      repository.deleteCheckup(id)
      cancelRemovedTaskAlarm(app, id, isCheckup = true)
      _snackbarMessage.value = "已删除就医计划"
    }
  }

  fun updateDoctorOrder(order: DoctorOrderEntity) {
    viewModelScope.launch {
      repository.updateDoctorOrder(order)
      _snackbarMessage.value = "已更新医嘱记录「${order.title}」"
    }
  }

  fun deleteDoctorOrder(id: Long) {
    viewModelScope.launch {
      repository.deleteDoctorOrder(id)
      _snackbarMessage.value = "已删除该医嘱记录"
    }
  }

  fun addManualVisit(hospital: String, department: String, diagnosis: String, advice: String) {
    viewModelScope.launch {
      repository.addManualVisit(hospital, department, diagnosis, advice)
      _snackbarMessage.value = "已补录就诊记录并写入时间线"
    }
  }

  fun updateVisit(visit: MedicalVisitEntity) {
    viewModelScope.launch {
      repository.updateVisit(visit)
      _snackbarMessage.value = "已更新就诊记录"
    }
  }

  fun deleteVisit(id: Long) {
    viewModelScope.launch {
      repository.deleteVisit(id)
      _snackbarMessage.value = "已删除该就诊记录"
    }
  }

  fun updateAiAdvice(advice: AiAdviceEntity) {
    viewModelScope.launch {
      repository.updateAiAdvice(advice)
      _snackbarMessage.value = "已更新 AI 建议记录"
    }
  }

  fun deleteAiAdvice(id: Long) {
    viewModelScope.launch {
      repository.deleteAiAdvice(id)
      _snackbarMessage.value = "已删除该 AI 建议记录"
    }
  }

  fun saveOcrVisit(
    visit: MedicalVisitEntity,
    images: List<MedicalImageEntity>,
    linkedCheckup: CheckupRecordEntity?,
    onDone: () -> Unit = {},
  ) {
    viewModelScope.launch {
      repository.saveOcrVisitArchive(visit, images, linkedCheckup)
      if (linkedCheckup != null) {
        ReminderScheduler.scheduleAllActiveReminders(app, database)
      }
      _snackbarMessage.value =
        if (linkedCheckup != null) "已归档病历并创建关联复查提醒"
        else "已归档病历到时间线"
      onDone()
    }
  }

  fun updateDoctorOrderTranscript(orderId: Long, transcript: String) {
    viewModelScope.launch {
      repository.updateDoctorOrderTranscript(orderId, transcript)
      _snackbarMessage.value = "已更新录音转写文字"
    }
  }

  fun transcribeDoctorOrder(
    order: DoctorOrderEntity,
    config: AppConfig,
    onUnconfigured: () -> Unit,
  ) {
    val path = order.audioLocalPath
    if (path.isNullOrBlank()) {
      _snackbarMessage.value = "该医嘱暂无本地录音文件"
      return
    }
    if (!config.isAiConfigured) {
      onUnconfigured()
      return
    }
    if (_transcribingOrderId.value != null) {
      _snackbarMessage.value = "正在转写另一条录音，请稍候"
      return
    }
    _transcribingOrderId.value = order.id
    viewModelScope.launch {
      try {
        val result = AudioTranscriptionClient.transcribeAudio(config, path)
        result
          .onSuccess { transcript ->
            repository.updateDoctorOrderTranscript(order.id, transcript)
            _snackbarMessage.value = "录音转写完成，已保存至医嘱详情"
          }
          .onFailure { err ->
            _snackbarMessage.value = err.message ?: "录音转写失败，请检查自建 AI 接口"
          }
      } finally {
        _transcribingOrderId.value = null
      }
    }
  }

  fun saveAiAdviceFromChat(
    questionSummary: String,
    adviceBody: String,
    sourceLabel: String = "AI 助手",
  ) {
    viewModelScope.launch {
      repository.addAiAdvice(
        questionSummary = questionSummary,
        adviceBody = adviceBody,
        sourceLabel = sourceLabel,
      )
      _snackbarMessage.value = "已保存为时间线 AI 建议"
    }
  }

  fun addVitalRecord(
    type: String,
    primaryValue: Float,
    secondaryValue: Float?,
    heartRate: Int?,
    scene: String,
    extraNote: String,
  ) {
    val combinedNote =
      listOf(scene.trim(), extraNote.trim()).filter { it.isNotEmpty() }.joinToString(" · ")
    viewModelScope.launch {
      repository.addVitalRecord(type, primaryValue, secondaryValue, heartRate, combinedNote)
      _snackbarMessage.value =
        if (type == VitalType.BLOOD_PRESSURE) "已记录血压（$scene）" else "已记录血糖（$scene）"
    }
  }

  fun saveExistingLogStatus(
    log: MedicationLogEntity,
    newStatus: String,
    actualTimeOfDay: String?,
    note: String,
    syncStock: Boolean,
  ) {
    viewModelScope.launch {
      repository.upsertMedicationLogStatus(
        existingLogId = log.id,
        scheduleId = log.scheduleId,
        medicationId = log.medicationId,
        medicationName = log.medicationNameSnapshot,
        shortName = log.shortNameSnapshot,
        spec = log.specSnapshot,
        doseNote = log.doseNoteSnapshot,
        doseAmount = log.doseAmount,
        scheduledDate = log.scheduledDate,
        scheduledTimeOfDay = log.scheduledTimeOfDay,
        newStatus = newStatus,
        actualTimeOfDay = actualTimeOfDay,
        note = note,
        syncStock = syncStock,
      )
      if (log.scheduledDate == todayIso) {
        if (newStatus == MedStatus.TAKEN || newStatus == MedStatus.SKIPPED || newStatus == MedStatus.DELAYED) {
          log.scheduleId?.let { ReminderScheduler.cancelOverdueAndSnoozeAlarm(app, it) }
        }
        ReminderScheduler.scheduleAllActiveReminders(app, database)
      }
      val stockSuffix = if (syncStock) "（已同步库存）" else "（未改库存）"
      _snackbarMessage.value = "已更新 ${log.shortNameSnapshot} 打卡记录$stockSuffix"
    }
  }

  private data class CoreBundle(
    val allMeds: List<MedicationEntity>,
    val schedules: List<MedicationScheduleEntity>,
    val allLogs: List<MedicationLogEntity>,
    val selectedDate: String,
    val selectedMedId: Long?,
  )

  private data class ArchiveBundle(
    val visits: List<MedicalVisitEntity>,
    val images: List<MedicalImageEntity>,
    val orders: List<DoctorOrderEntity>,
    val checkups: List<CheckupRecordEntity>,
  )

  private data class VitalsAndDict(
    val bp: List<VitalRecordEntity>,
    val glucose: List<VitalRecordEntity>,
    val hospitals: List<HospitalHistoryEntity>,
    val catalog: List<DrugCatalogEntity>,
    val aiAdvice: List<AiAdviceEntity>,
  )
}
