package com.example.reminder

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioManager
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
import com.example.data.logging.DiagnosticLogger
import com.example.data.logging.LogTag
import java.io.IOException

/**
 * 最晚时间未服连续响铃前台服务：
 * 使用系统默认闹钟铃声循环播放（AudioAttributes.USAGE_ALARM）+ 持续规律震动，
 * 并通过 Full-Screen Intent 拉起锁屏可见的 MedicationAlarmActivity，
 * 仅在用户明确点击「已服 / 推迟 15 分钟 / 关闭」后发送 ACTION_STOP_ALARM 停止。
 */
class MedicationAlarmService : Service() {
  private data class RingingAlarm(val scheduleId: Long, val isTest: Boolean)

  private var activeAlarm: RingingAlarm? = null
  private var mediaPlayer: MediaPlayer? = null
  private var vibrator: Vibrator? = null

  override fun onBind(intent: Intent?): IBinder? = null

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    val scheduleId = intent?.getLongExtra(ReminderScheduler.EXTRA_ID, 0L) ?: 0L
    val isTestAlarm = intent?.getBooleanExtra(ReminderScheduler.EXTRA_IS_TEST_ALARM, false) == true
    val request = RingingAlarm(scheduleId, isTestAlarm)
    val current = activeAlarm
    if (intent?.action == ACTION_STOP_ALARM) {
      when (current) {
        null -> stopSelf(startId)
        request -> stopRingingAndSelf()
        else -> DiagnosticLogger.info(LogTag.NOTIFY, "service stop request=$request active=$current result=SKIPPED")
      }
      return START_NOT_STICKY
    }
    if (isTestAlarm && current?.isTest == false) {
      DiagnosticLogger.info(LogTag.NOTIFY, "service test result=SKIPPED reason=REAL_ALARM_ACTIVE scheduleId=${current.scheduleId}")
      return START_NOT_STICKY
    }

    val health = ReminderScheduler.getReminderHealth(this)
    val audio = getSystemService(AudioManager::class.java)!!
    val volume = audio.getStreamVolume(AudioManager.STREAM_ALARM)
    val maxVolume = audio.getStreamMaxVolume(AudioManager.STREAM_ALARM)
    val detail = "scheduleId=$scheduleId isTestAlarm=$isTestAlarm"
    DiagnosticLogger.info(LogTag.NOTIFY, "service start $detail STREAM_ALARM=$volume/$maxVolume health=$health")

    val fullScreenIntent = Intent(this, MedicationAlarmActivity::class.java).apply {
      addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
      if (intent != null) putExtras(intent)
    }
    val fullScreenPending =
      PendingIntent.getActivity(
        this,
        NOTIFICATION_ID,
        fullScreenIntent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
      )

    val medName = intent?.getStringExtra(ReminderScheduler.EXTRA_MED_NAME).orEmpty()
    val doseText = intent?.getStringExtra(ReminderScheduler.EXTRA_DOSE_TEXT).orEmpty()
    val timeOfDay = intent?.getStringExtra(ReminderScheduler.EXTRA_TIME_OF_DAY).orEmpty()
    val isSnooze = intent?.getBooleanExtra(ReminderScheduler.EXTRA_IS_SNOOZE, false) == true
    val notification = buildAlarmNotification(medName, doseText, timeOfDay, isSnooze, isTestAlarm, fullScreenPending)
    try {
      ServiceCompat.startForeground(
        this, NOTIFICATION_ID, notification,
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK else 0,
      )
    } catch (e: RuntimeException) {
      DiagnosticLogger.error(LogTag.NOTIFY, "startForeground $detail result=FAILED", errorDetail = e.reminderErrorDetail())
      ReminderScheduler.postAlarmFallback(this, scheduleId, isTestAlarm)
      stopRingingAndSelf()
      return START_NOT_STICKY
    }

    activeAlarm = request
    stopAudioAndVibration()
    playAlarm(scheduleId, isTestAlarm)
    startVibration()
    try {
      startActivity(fullScreenIntent)
    } catch (e: RuntimeException) {
      DiagnosticLogger.warn(LogTag.NOTIFY, "openAlarm $detail result=FAILED", errorDetail = e.reminderErrorDetail())
    }

    return START_NOT_STICKY
  }

  private fun buildAlarmNotification(
    medName: String,
    doseText: String,
    timeOfDay: String,
    isSnooze: Boolean,
    isTestAlarm: Boolean,
    fullScreenPending: PendingIntent,
  ): Notification {
    val title = when {
      isTestAlarm -> "测试超时响铃"
      isSnooze -> "推迟续响 · 请尽快服药：$medName"
      else -> "已到最晚服药时间：$medName"
    }
    val content = if (isTestAlarm) "点此关闭测试响铃" else "原定 $timeOfDay · $doseText（点此处理以关闭响铃）"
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

  private fun playAlarm(scheduleId: Long, isTestAlarm: Boolean, startIndex: Int = 0) {
    val types = listOf(RingtoneManager.TYPE_ALARM, RingtoneManager.TYPE_RINGTONE, RingtoneManager.TYPE_NOTIFICATION)
    for (index in startIndex until types.size) {
      val type = types[index]
      var player: MediaPlayer? = null
      try {
        player = MediaPlayer()
        player.setAudioAttributes(
          AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        )
        player.setDataSource(this, RingtoneManager.getDefaultUri(type))
        player.isLooping = true
        player.setOnErrorListener { failed, what, extra ->
          DiagnosticLogger.error(LogTag.NOTIFY, "audio type=$type what=$what extra=$extra")
          failed.release()
          mediaPlayer = null
          playAlarm(scheduleId, isTestAlarm, index + 1)
          true
        }
        player.prepare()
        player.start()
        mediaPlayer = player
        DiagnosticLogger.info(LogTag.NOTIFY, "audio type=$type result=STARTED")
        return
      } catch (e: IOException) {
        DiagnosticLogger.error(LogTag.NOTIFY, "audio type=$type result=FAILED", errorDetail = e.reminderErrorDetail())
      } catch (e: RuntimeException) {
        DiagnosticLogger.error(LogTag.NOTIFY, "audio type=$type result=FAILED", errorDetail = e.reminderErrorDetail())
      }
      player?.release()
    }
    DiagnosticLogger.error(LogTag.NOTIFY, "audio scheduleId=$scheduleId isTestAlarm=$isTestAlarm result=ALL_FAILED")
    ReminderScheduler.postAlarmFallback(this, scheduleId, isTestAlarm)
  }

  private fun startVibration() {
    try {
      val vib =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
          getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
          @Suppress("DEPRECATION")
          getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
      if (vib == null || !vib.hasVibrator()) {
        DiagnosticLogger.warn(LogTag.NOTIFY, "vibration result=UNAVAILABLE")
        return
      }
      vibrator = vib
      val pattern = longArrayOf(0, 700, 350, 700, 600)
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        vib.vibrate(VibrationEffect.createWaveform(pattern, 0))
      } else {
        @Suppress("DEPRECATION")
        vib.vibrate(pattern, 0)
      }
      DiagnosticLogger.info(LogTag.NOTIFY, "vibration result=STARTED")
    } catch (e: RuntimeException) {
      DiagnosticLogger.error(LogTag.NOTIFY, "vibration result=FAILED", errorDetail = e.reminderErrorDetail())
    }
  }

  private fun stopAudioAndVibration() {
    mediaPlayer?.release()
    mediaPlayer = null
    try {
      vibrator?.cancel()
    } catch (e: SecurityException) {
      DiagnosticLogger.warn(LogTag.NOTIFY, "vibration cancel failed", errorDetail = e.reminderErrorDetail())
    }
    vibrator = null
  }

  private fun stopRingingAndSelf() {
    activeAlarm = null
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

    fun stopAlarm(context: Context, scheduleId: Long, isTestAlarm: Boolean = false) {
      val intent =
        Intent(context, MedicationAlarmService::class.java).apply {
          action = ACTION_STOP_ALARM
          putExtra(ReminderScheduler.EXTRA_ID, scheduleId)
          putExtra(ReminderScheduler.EXTRA_IS_TEST_ALARM, isTestAlarm)
        }
      try {
        context.startService(intent)
      } catch (e: RuntimeException) {
        DiagnosticLogger.warn(LogTag.NOTIFY, "stopAlarm result=FAILED", errorDetail = e.reminderErrorDetail())
      }
    }
  }
}
