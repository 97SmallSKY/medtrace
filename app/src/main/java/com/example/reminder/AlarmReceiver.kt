package com.example.reminder

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R

class AlarmReceiver : BroadcastReceiver() {
  override fun onReceive(context: Context, intent: Intent) {
    val type = intent.getStringExtra(ReminderScheduler.EXTRA_TYPE) ?: ReminderScheduler.TYPE_MEDICATION
    val id = intent.getLongExtra(ReminderScheduler.EXTRA_ID, 0L)
    val title = intent.getStringExtra(ReminderScheduler.EXTRA_TITLE) ?: "用药提醒"
    val body = intent.getStringExtra(ReminderScheduler.EXTRA_BODY) ?: "请打开私人医生查看今日待办"
    val timeOfDay = intent.getStringExtra(ReminderScheduler.EXTRA_TIME_OF_DAY) ?: "08:00"

    ReminderScheduler.createNotificationChannel(context)

    if (ReminderScheduler.hasNotificationPermission(context)) {
      val openIntent =
        Intent(context, MainActivity::class.java).apply {
          flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
      val contentPending =
        PendingIntent.getActivity(
          context,
          (id.toInt() and 0x7FFF),
          openIntent,
          PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

      val notification =
        NotificationCompat.Builder(context, ReminderScheduler.CHANNEL_ID)
          .setSmallIcon(R.drawable.ic_notification_medtrace)
          .setContentTitle(title)
          .setContentText(body)
          .setStyle(NotificationCompat.BigTextStyle().bigText(body))
          .setPriority(NotificationCompat.PRIORITY_HIGH)
          .setCategory(NotificationCompat.CATEGORY_REMINDER)
          .setAutoCancel(true)
          .setContentIntent(contentPending)
          .build()

      val nm = context.getSystemService(NotificationManager::class.java)
      nm?.notify((type.hashCode() xor id.toInt()) and 0x7FFFFFFF, notification)
    }

    // 每日服药计划触发后顺延注册次日闹钟
    if (type == ReminderScheduler.TYPE_MEDICATION && id > 0L) {
      ReminderScheduler.scheduleNextDayMedicationAlarm(context, id, title, body, timeOfDay)
    }
  }
}
