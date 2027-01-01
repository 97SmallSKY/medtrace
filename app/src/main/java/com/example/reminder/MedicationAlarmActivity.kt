package com.example.reminder

import android.app.KeyguardManager
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Snooze
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.withResumed
import com.example.MedTraceApp
import com.example.data.logging.DiagnosticLogger
import com.example.data.logging.LogTag
import com.example.data.local.DateUtils
import com.example.ui.theme.MedAmber
import com.example.ui.theme.MedGreen
import com.example.ui.theme.MedRed
import com.example.ui.theme.MedTraceTheme
import kotlinx.coroutines.launch

/**
 * 锁屏可见的全屏服药防漏响铃界面：
 * 展示药品名称、剂量、原定时间与超时状态；必须点击「已服 / 推迟 15 分钟 / 关闭」才会停铃。
 */
class MedicationAlarmActivity : ComponentActivity() {
  private var scheduleId: Long = 0L
  private var medName: String = ""
  private var spec: String = ""
  private var doseText: String = ""
  private var doseAmount: Double = 1.0
  private var mealNote: String = ""
  private var timeOfDay: String = "08:00"
  private var overdueTime: String = ""
  private var scheduledDate: String = DateUtils.todayIso()
  private var isTestAlarm = false
  private var isSnooze: Boolean = false

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    configureLockScreenWindow()
    enableEdgeToEdge()
    extractExtras(intent)
    relayStartService(intent)
    DiagnosticLogger.info(LogTag.NOTIFY, "alarmActivity created scheduleId=$scheduleId isTestAlarm=$isTestAlarm")
    renderAlarmUi()
  }

  override fun onResume() {
    super.onResume()
    DiagnosticLogger.info(LogTag.NOTIFY, "alarmActivity visible scheduleId=$scheduleId isTestAlarm=$isTestAlarm")
  }

  override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    setIntent(intent)
    extractExtras(intent)
    relayStartService(intent)
    renderAlarmUi()
  }

  private fun relayStartService(intent: Intent) {
    if (!intent.getBooleanExtra(ReminderScheduler.EXTRA_START_SERVICE_ON_OPEN, false)) return
    intent.removeExtra(ReminderScheduler.EXTRA_START_SERVICE_ON_OPEN)
    val serviceIntent = Intent(this, MedicationAlarmService::class.java)
      .setAction(MedicationAlarmService.ACTION_START_ALARM)
      .putExtras(intent)
    val detail = "alarmActivity relayStartService scheduleId=$scheduleId isTestAlarm=$isTestAlarm"
    lifecycleScope.launch {
      lifecycle.withResumed {
        try {
          checkNotNull(ContextCompat.startForegroundService(this@MedicationAlarmActivity, serviceIntent))
          DiagnosticLogger.info(LogTag.NOTIFY, "$detail result=REQUESTED")
        } catch (e: RuntimeException) {
          DiagnosticLogger.error(LogTag.NOTIFY, "$detail result=FAILED", errorDetail = e.reminderErrorDetail())
        }
      }
    }
  }

  private fun stopAlarm() {
    ReminderScheduler.cancelAlarmFallbackNotification(this)
    MedicationAlarmService.stopAlarm(this, scheduleId, isTestAlarm)
  }

  private fun configureLockScreenWindow() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
      setShowWhenLocked(true)
      setTurnScreenOn(true)
      val km = getSystemService(KeyguardManager::class.java)
      km?.requestDismissKeyguard(this, null)
    } else {
      @Suppress("DEPRECATION")
      window.addFlags(
        WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
          WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON or
          WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD
      )
    }
    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
  }

  private fun extractExtras(intent: Intent?) {
    scheduleId = intent?.getLongExtra(ReminderScheduler.EXTRA_ID, 0L) ?: 0L
    medName = intent?.getStringExtra(ReminderScheduler.EXTRA_MED_NAME).orEmpty().ifBlank { "未服药品" }
    spec = intent?.getStringExtra(ReminderScheduler.EXTRA_SPEC).orEmpty()
    doseText = intent?.getStringExtra(ReminderScheduler.EXTRA_DOSE_TEXT).orEmpty().ifBlank { "按计划服用" }
    doseAmount = intent?.getDoubleExtra(ReminderScheduler.EXTRA_DOSE_AMOUNT, 1.0) ?: 1.0
    mealNote = intent?.getStringExtra(ReminderScheduler.EXTRA_MEAL_NOTE).orEmpty()
    timeOfDay = intent?.getStringExtra(ReminderScheduler.EXTRA_TIME_OF_DAY).orEmpty().ifBlank { "08:00" }
    overdueTime = intent?.getStringExtra(ReminderScheduler.EXTRA_OVERDUE_TIME).orEmpty()
    scheduledDate = intent?.getStringExtra(ReminderScheduler.EXTRA_SCHEDULED_DATE).orEmpty().ifBlank { DateUtils.todayIso() }
    isTestAlarm = intent?.getBooleanExtra(ReminderScheduler.EXTRA_IS_TEST_ALARM, false) == true
    isSnooze = intent?.getBooleanExtra(ReminderScheduler.EXTRA_IS_SNOOZE, false) ?: false
  }

  private fun renderAlarmUi() {
    setContent {
      MedTraceTheme {
        var processing by remember { mutableStateOf(false) }

        // 拦截系统返回手势，避免误触退出但闹钟仍在后台持续响铃
        BackHandler(enabled = true) {}

        if (isTestAlarm) {
          Column(
            Modifier.fillMaxSize().background(Color(0xFF1A0D10)).systemBarsPadding().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
          ) {
            Text("测试超时响铃正常", color = Color.White, style = MaterialTheme.typography.headlineMedium)
            Spacer(Modifier.height(32.dp))
            Button(onClick = {
              stopAlarm()
              finish()
            }) { Text("关闭测试响铃") }
          }
          return@MedTraceTheme
        }

        MedicationAlarmScreen(
          medName = medName,
          spec = spec,
          doseText = doseText,
          mealNote = mealNote,
          timeOfDay = timeOfDay,
          overdueTime = overdueTime,
          isSnooze = isSnooze,
          processing = processing,
          onTaken = {
            if (processing) return@MedicationAlarmScreen
            processing = true
            stopAlarm()
            lifecycleScope.launch {
              try {
                val app = application as MedTraceApp
                if (scheduleId > 0L) {
                  app.container.repository.markAlarmDoseTaken(scheduleId, scheduledDate, doseAmount)
                  ReminderScheduler.cancelOverdueAndSnoozeAlarm(this@MedicationAlarmActivity, scheduleId)
                  ReminderScheduler.scheduleAllActiveReminders(this@MedicationAlarmActivity, app.container.database)
                }
              } finally {
                finish()
              }
            }
          },
          onSnooze15 = {
            if (processing) return@MedicationAlarmScreen
            processing = true
            stopAlarm()
            lifecycleScope.launch {
              try {
                val app = application as MedTraceApp
                if (scheduleId > 0L) {
                  val snoozeAt = System.currentTimeMillis() + 15 * 60_000L
                  app.container.repository.markAlarmDoseSnoozed(scheduleId, scheduledDate, doseAmount, snoozeAt)
                  ReminderScheduler.scheduleSnoozeAlarm(
                    context = this@MedicationAlarmActivity,
                    scheduleId = scheduleId,
                    medName = medName,
                    spec = spec,
                    doseText = doseText,
                    doseAmount = doseAmount,
                    mealNote = mealNote,
                    timeOfDay = timeOfDay,
                    scheduledDate = scheduledDate,
                    triggerAt = snoozeAt,
                  )
                }
              } finally {
                finish()
              }
            }
          },
          onDismissOnly = {
            if (processing) return@MedicationAlarmScreen
            processing = true
            stopAlarm()
            finish()
          },
        )
      }
    }
  }
}

@Composable
private fun MedicationAlarmScreen(
  medName: String,
  spec: String,
  doseText: String,
  mealNote: String,
  timeOfDay: String,
  overdueTime: String,
  isSnooze: Boolean,
  processing: Boolean,
  onTaken: () -> Unit,
  onSnooze15: () -> Unit,
  onDismissOnly: () -> Unit,
) {
  val infinite = rememberInfiniteTransition(label = "alarm_pulse")
  val pulse by infinite.animateFloat(
    initialValue = 0.94f,
    targetValue = 1.08f,
    animationSpec =
      infiniteRepeatable(
        animation = tween(durationMillis = 650, easing = FastOutSlowInEasing),
        repeatMode = RepeatMode.Reverse,
      ),
    label = "pulse_scale",
  )

  val bgBrush =
    Brush.verticalGradient(
      colors = listOf(Color(0xFF2B1014), Color(0xFF1A0D10), Color(0xFF121216))
    )

  Box(
    modifier =
      Modifier
        .fillMaxSize()
        .background(bgBrush)
        .systemBarsPadding()
        .padding(horizontal = 24.dp, vertical = 28.dp),
    contentAlignment = Alignment.Center,
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().widthIn(max = 460.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.SpaceBetween,
    ) {
      // Top status badge
      Surface(
        shape = RoundedCornerShape(999.dp),
        color = MedRed.copy(alpha = 0.22f),
        border = BorderStroke(1.dp, MedRed.copy(alpha = 0.55f)),
      ) {
        Text(
          text = if (isSnooze) "推迟 15 分钟续响提醒" else "最晚服药时间已到 · 防漏服响铃",
          color = Color(0xFFFFB4B9),
          style = MaterialTheme.typography.labelLarge,
          fontWeight = FontWeight.SemiBold,
          modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
      }

      Spacer(Modifier.height(28.dp))

      // Pulsing alarm icon
      Box(contentAlignment = Alignment.Center) {
        Box(
          modifier =
            Modifier
              .size(124.dp)
              .scale(pulse)
              .background(MedRed.copy(alpha = 0.16f), CircleShape)
        )
        Surface(
          modifier = Modifier.size(88.dp),
          shape = CircleShape,
          color = MedRed,
          shadowElevation = 10.dp,
        ) {
          Box(contentAlignment = Alignment.Center) {
            Icon(
              imageVector = Icons.Filled.Alarm,
              contentDescription = "服药响铃提醒",
              tint = Color.White,
              modifier = Modifier.size(44.dp),
            )
          }
        }
      }

      Spacer(Modifier.height(24.dp))

      // Drug name & dosage
      Text(
        text = medName,
        color = Color.White,
        fontSize = 30.sp,
        lineHeight = 36.sp,
        fontWeight = FontWeight.Bold,
        textAlign = TextAlign.Center,
      )
      Spacer(Modifier.height(10.dp))

      Surface(
        shape = RoundedCornerShape(16.dp),
        color = Color.White.copy(alpha = 0.10f),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
      ) {
        Column(
          modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          Text(
            text = listOf(spec, doseText, mealNote).filter { it.isNotBlank() }.joinToString(" · "),
            color = Color(0xFFFFE5B4),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
          )
          Text(
            text =
              if (overdueTime.isNotBlank()) "原定 $timeOfDay 服药 · 最晚提醒 $overdueTime"
              else "原定 $timeOfDay 服药 · 尚未完成打卡",
            color = Color.White.copy(alpha = 0.72f),
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
          )
        }
      }

      Spacer(Modifier.height(36.dp))

      // 3 explicit action buttons
      Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Button(
          onClick = onTaken,
          enabled = !processing,
          modifier = Modifier.fillMaxWidth().height(58.dp).testTag("alarm_btn_taken"),
          shape = RoundedCornerShape(18.dp),
          colors = ButtonDefaults.buttonColors(containerColor = MedGreen, contentColor = Color.White),
        ) {
          Icon(Icons.Filled.CheckCircle, contentDescription = null, modifier = Modifier.size(22.dp))
          Spacer(Modifier.width(8.dp))
          Text("我已服药", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        }

        Button(
          onClick = onSnooze15,
          enabled = !processing,
          modifier = Modifier.fillMaxWidth().height(54.dp).testTag("alarm_btn_snooze"),
          shape = RoundedCornerShape(18.dp),
          colors = ButtonDefaults.buttonColors(containerColor = MedAmber, contentColor = Color(0xFF2B1C00)),
        ) {
          Icon(Icons.Filled.Snooze, contentDescription = null, modifier = Modifier.size(20.dp))
          Spacer(Modifier.width(8.dp))
          Text("推迟 15 分钟后再响", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        }

        OutlinedButton(
          onClick = onDismissOnly,
          enabled = !processing,
          modifier = Modifier.fillMaxWidth().height(52.dp).testTag("alarm_btn_dismiss"),
          shape = RoundedCornerShape(18.dp),
          border = BorderStroke(1.dp, Color.White.copy(alpha = 0.35f)),
          colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White.copy(alpha = 0.86f)),
        ) {
          Icon(Icons.Filled.Close, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(Modifier.width(6.dp))
          Text("仅关闭响铃（保持待服状态）", style = MaterialTheme.typography.bodyMedium)
        }
      }
    }
  }
}
