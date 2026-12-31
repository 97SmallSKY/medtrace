package com.example.reminder

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.Build
import android.os.IBinder
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.example.R

/**
 * 最晚时间未服连续响铃前台服务：
 * 使用系统默认闹钟铃声循环播放（AudioAttributes.USAGE_ALARM）+ 持续规律震动，
 * 并通过 Full-Screen Intent 拉起锁屏可见的 MedicationAlarmActivity，
 * 仅在用户明确点击「已服 / 推迟 15 分钟 / 关闭」后发送 ACTION_STOP_ALARM 停止。
 */
class MedicationAlarmService : Service() {
  private var mediaPlayer: MediaPlayer? = null
  private var vibrator: Vibrator? = null

  override fun onBind(intent: Intent?): IBinder? = null

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    if (intent?.action == ACTION_STOP_ALARM) {
      stopRingingAndSelf()
      return START_NOT_STICKY
    }

    ReminderScheduler.createNotificationChannel(this)

    val scheduleId = intent?.getLongExtra(ReminderScheduler.EXTRA_ID, 0L) ?: 0L
    val medName = intent?.getStringExtra(ReminderScheduler.EXTRA_MED_NAME).orEmpty().ifBlank { "未服药品" }
    val spec = intent?.getStringExtra(ReminderScheduler.EXTRA_SPEC).orEmpty()
    val doseText = intent?.getStringExtra(ReminderScheduler.EXTRA_DOSE_TEXT).orEmpty()
    val doseAmount = intent?.getDoubleExtra(ReminderScheduler.EXTRA_DOSE_AMOUNT, 1.0) ?: 1.0
    val mealNote = intent?.getStringExtra(ReminderScheduler.EXTRA_MEAL_NOTE).orEmpty()
    val timeOfDay = intent?.getStringExtra(ReminderScheduler.EXTRA_TIME_OF_DAY).orEmpty().ifBlank { "08:00" }
    val overdueTime = intent?.getStringExtra(ReminderScheduler.EXTRA_OVERDUE_TIME).orEmpty()
    val scheduledDate = intent?.getStringExtra(ReminderScheduler.EXTRA_SCHEDULED_DATE).orEmpty()
    val isSnooze = intent?.getBooleanExtra(ReminderScheduler.EXTRA_IS_SNOOZE, false) ?: false

    val fullScreenIntent =
      Intent(this, MedicationAlarmActivity::class.java).apply {
        addFlags(
          Intent.FLAG_ACTIVITY_NEW_TASK or
            Intent.FLAG_ACTIVITY_CLEAR_TOP or
            Intent.FLAG_ACTIVITY_SINGLE_TOP
        )
        putExtra(ReminderScheduler.EXTRA_ID, scheduleId)
        putExtra(ReminderScheduler.EXTRA_MED_NAME, medName)
        putExtra(ReminderScheduler.EXTRA_SPEC, spec)
        putExtra(ReminderScheduler.EXTRA_DOSE_TEXT, doseText)
        putExtra(ReminderScheduler.EXTRA_DOSE_AMOUNT, doseAmount)
        putExtra(ReminderScheduler.EXTRA_MEAL_NOTE, mealNote)
        putExtra(ReminderScheduler.EXTRA_TIME_OF_DAY, timeOfDay)
        putExtra(ReminderScheduler.EXTRA_OVERDUE_TIME, overdueTime)
        putExtra(ReminderScheduler.EXTRA_SCHEDULED_DATE, scheduledDate)
        putExtra(ReminderScheduler.EXTRA_IS_SNOOZE, isSnooze)
      }

    val fullScreenPending =
      PendingIntent.getActivity(
        this,
        NOTIFICATION_ID,
        fullScreenIntent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
      )

    val notification = buildAlarmNotification(medName, doseText, timeOfDay, isSnooze, fullScreenPending)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
      ServiceCompat.startForeground(
        this,
        NOTIFICATION_ID,
        notification,
        ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK,
      )
    } else {
      startForeground(NOTIFICATION_ID, notification)
    }

    startAlarmAudioAndVibration()

    // 同步尝试直接拉起全屏响铃界面（锁屏或亮屏均可立即看到操作按钮）
    try {
      startActivity(fullScreenIntent)
    } catch (_: Exception) {
      // 某些后台限制下由 Notification fullScreenIntent 负责兜底拉起
    }

    return START_NOT_STICKY
  }

  private fun buildAlarmNotification(
    medName: String,
    doseText: String,
    timeOfDay: String,
    isSnooze: Boolean,
    fullScreenPending: PendingIntent,
  ): Notification {
    val title = if (isSnooze) "推迟续响 · 请尽快服药：$medName" else "已到最晚服药时间：$medName"
    val content = "原定 $timeOfDay · $doseText（点此处理以关闭响铃）"
    return NotificationCompat.Builder(this, ReminderScheduler.CHANNEL_ID_OVERDUE_ALARM)
      .setSmallIcon(R.drawable.ic_notification_medtrace)
      .setContentTitle(title)
      .setContentText(content)
      .setPriority(NotificationCompat.PRIORITY_MAX)
      .setCategory(NotificationCompat.CATEGORY_ALARM)
      .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
      .setOngoing(true)
      .setAutoCancel(false)
      .setContentIntent(fullScreenPending)
      .setFullScreenIntent(fullScreenPending, true)
      .build()
  }

  private fun startAlarmAudioAndVibration() {
    stopAudioAndVibration()
    try {
      val alarmUri =
        RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
          ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
          ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
      if (alarmUri != null) {
        val player = MediaPlayer()
        player.setAudioAttributes(
          AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        )
        player.setDataSource(this, alarmUri)
        player.isLooping = true
        player.prepare()
        player.start()
        mediaPlayer = player
      }
    } catch (_: Exception) {
      // 忽略静音或无默认铃声的极端设备异常，保留持续震动兜底
    }

    try {
      val vib =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
          getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
          @Suppress("DEPRECATION")
          getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
      vibrator = vib
      val pattern = longArrayOf(0, 700, 350, 700, 600)
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        vib?.vibrate(VibrationEffect.createWaveform(pattern, 0))
      } else {
        @Suppress("DEPRECATION")
        vib?.vibrate(pattern, 0)
      }
    } catch (_: Exception) {
      // 无震动马达设备安全降级
    }
  }

  private fun stopAudioAndVibration() {
    try {
      mediaPlayer?.apply {
        if (isPlaying) stop()
        release()
      }
    } catch (_: Exception) {
    } finally {
      mediaPlayer = null
    }
    try {
      vibrator?.cancel()
    } catch (_: Exception) {
    } finally {
      vibrator = null
    }
  }

  private fun stopRingingAndSelf() {
    stopAudioAndVibration()
    ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
    stopSelf()
  }

  override fun onDestroy() {
    stopAudioAndVibration()
    super.onDestroy()
  }

  companion object {
    const val ACTION_START_ALARM = "com.example.reminder.ACTION_START_ALARM"
    const val ACTION_STOP_ALARM = "com.example.reminder.ACTION_STOP_ALARM"
    private const val NOTIFICATION_ID = 90_991

    fun stopAlarm(context: Context) {
      val intent =
        Intent(context, MedicationAlarmService::class.java).apply {
          action = ACTION_STOP_ALARM
        }
      try {
        context.startService(intent)
      } catch (_: Exception) {
        context.stopService(Intent(context, MedicationAlarmService::class.java))
      }
    }
  }
}
