package com.google.ai.edge.gallery.notifications

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.datastore.core.DataStore
import androidx.datastore.core.DataStoreFactory
import androidx.datastore.dataStoreFile
import com.google.ai.edge.gallery.ScheduledNotificationsSerializer
import com.google.ai.edge.gallery.proto.ScheduledNotification
import com.google.ai.edge.gallery.proto.ScheduledNotifications
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.Calendar
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@Singleton
class NotificationScheduleManager @Inject constructor(
  @ApplicationContext private val context: Context,
) {
  private val dataStore: DataStore<ScheduledNotifications> = DataStoreFactory.create(
    serializer = ScheduledNotificationsSerializer,
    produceFile = { context.dataStoreFile("scheduled_notifications.pb") },
  )
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private val _notifications = MutableStateFlow<List<ScheduledNotification>>(emptyList())
  val notifications: StateFlow<List<ScheduledNotification>> = _notifications.asStateFlow()

  init {
    scope.launch {
      _notifications.value = dataStore.data.first().notificationList
    }
  }

  fun rescheduleAll() {
    scope.launch {
      val list = dataStore.data.first().notificationList
      _notifications.value = list
      list.forEach { scheduleAlarm(it) }
    }
  }

  fun scheduleNotification(notification: ScheduledNotification) {
    scheduleAlarm(notification)
    _notifications.update { current ->
      current.filterNot { it.id == notification.id } + notification
    }
    persist()
  }

  fun cancelNotification(id: String) {
    val existing = _notifications.value.find { it.id == id }
    if (existing != null) {
      val intent = buildIntent(existing)
      val pendingIntent = PendingIntent.getBroadcast(
        context,
        existing.id.hashCode(),
        intent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
      )
      (context.getSystemService(Context.ALARM_SERVICE) as AlarmManager).cancel(pendingIntent)
    }
    _notifications.update { list -> list.filterNot { it.id == id } }
    persist()
  }

  private fun persist() {
    scope.launch {
      dataStore.updateData {
        ScheduledNotifications.newBuilder().addAllNotification(_notifications.value).build()
      }
    }
  }

  private fun buildIntent(n: ScheduledNotification): Intent =
    Intent(context, NotificationReceiver::class.java).apply {
      putExtra("id", n.id)
      putExtra("title", n.title)
      putExtra("message", n.message)
      putExtra("deeplink", n.deeplink)
      putExtra("repeat_daily", n.repeatDaily)
      putExtra("hour", n.hour)
      putExtra("minute", n.minute)
      putExtra("channel_id", n.channelId)
      putExtra("channel_name", n.channelName)
    }

  private fun scheduleAlarm(n: ScheduledNotification) {
    val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
    val pendingIntent = PendingIntent.getBroadcast(
      context,
      n.id.hashCode(),
      buildIntent(n),
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
    val calendar = Calendar.getInstance().apply {
      timeInMillis = System.currentTimeMillis()
      if (n.year > 0 && n.month > 0 && n.day > 0) {
        set(Calendar.YEAR, n.year)
        set(Calendar.MONTH, n.month - 1)
        set(Calendar.DAY_OF_MONTH, n.day)
      }
      set(Calendar.HOUR_OF_DAY, n.hour)
      set(Calendar.MINUTE, n.minute)
      set(Calendar.SECOND, 0)
      if (before(Calendar.getInstance()) && (n.repeatDaily || (n.year <= 0 && n.month <= 0 && n.day <= 0))) {
        add(Calendar.DAY_OF_MONTH, 1)
      }
    }
    if (n.repeatDaily) {
      alarmManager.setRepeating(
        AlarmManager.RTC_WAKEUP,
        calendar.timeInMillis,
        AlarmManager.INTERVAL_DAY,
        pendingIntent,
      )
    } else {
      alarmManager.setAndAllowWhileIdle(
        AlarmManager.RTC_WAKEUP,
        calendar.timeInMillis,
        pendingIntent,
      )
    }
  }
}
