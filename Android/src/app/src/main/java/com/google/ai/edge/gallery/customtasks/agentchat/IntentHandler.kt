/*
 * Copyright 2026 Google LLC
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.google.ai.edge.gallery.customtasks.agentchat

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.CalendarContract
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import com.google.ai.edge.gallery.notifications.NotificationScheduleManager
import com.google.ai.edge.gallery.proto.ScheduledNotification
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.UUID
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import java.lang.Exception

@JsonClass(generateAdapter = true)
data class SendEmailParams(
  val extra_email: String,
  val extra_subject: String,
  val extra_text: String,
)

@JsonClass(generateAdapter = true)
data class SendSmsParams(val phone_number: String, val sms_body: String)

@JsonClass(generateAdapter = true)
data class CreateCalendarEventParams(
  val title: String,
  val description: String,
  val begin_time: String,
  val end_time: String,
)

@JsonClass(generateAdapter = true) data class ReadCalendarEventsParams(val date: String)

@JsonClass(generateAdapter = true)
data class CalendarEventDto(
  val title: String,
  val description: String,
  val begin_time: String,
  val end_time: String,
)

@JsonClass(generateAdapter = true) data class ReadCalendarEventsResponse(val events: List<CalendarEventDto>)

@JsonClass(generateAdapter = true)
data class ScheduleNotificationParams(
  val title: String,
  val message: String,
  val hour: Int,
  val minute: Int,
)

object IntentHandler {
  private const val TAG = "IntentHandler"

  private const val DATE_TIME = "yyyy-MM-dd'T'HH:mm:ss"

  @EntryPoint
  @InstallIn(SingletonComponent::class)
  interface ScheduleEntryPoint {
    fun notificationScheduleManager(): NotificationScheduleManager
  }

  /** Runs [action]; returns "succeeded", a JSON/text result for read-style actions, or "failed...". */
  fun runAction(context: Context, action: String, parameters: String): String {
    val moshi = Moshi.Builder().build()
    return try {
      when (action) {
        "get_current_date_and_time" ->
          SimpleDateFormat("$DATE_TIME EEEE", Locale.getDefault()).format(Date())
        "create_calendar_event" -> {
          val p = moshi.adapter(CreateCalendarEventParams::class.java).fromJson(parameters)
          if (p == null) {
            Log.e(TAG, "Failed to parse create_calendar_event parameters: $parameters")
            return "failed"
          }
          val fmt = SimpleDateFormat(DATE_TIME, Locale.getDefault())
          val intent =
            Intent(Intent.ACTION_INSERT).apply {
              data = CalendarContract.Events.CONTENT_URI
              putExtra("title", p.title)
              putExtra("description", p.description)
              putExtra("beginTime", fmt.parse(p.begin_time)!!.time)
              putExtra("endTime", fmt.parse(p.end_time)!!.time)
              addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
          context.startActivity(intent)
          "succeeded"
        }
        "read_calendar_events" -> readCalendarEvents(context, moshi, parameters)
        "schedule_notification" -> {
          val p = moshi.adapter(ScheduleNotificationParams::class.java).fromJson(parameters)
          if (p == null) {
            Log.e(TAG, "Failed to parse schedule_notification parameters: $parameters")
            return "failed"
          }
          val manager =
            EntryPointAccessors.fromApplication(context.applicationContext, ScheduleEntryPoint::class.java)
              .notificationScheduleManager()
          manager.scheduleNotification(
            ScheduledNotification.newBuilder()
              .setId(UUID.randomUUID().toString())
              .setTitle(p.title)
              .setMessage(p.message)
              .setChannelId("ai_edge_gallery_notification_channel")
              .setChannelName("AI Edge Gallery Notifications")
              .setHour(p.hour)
              .setMinute(p.minute)
              .build()
          )
          "succeeded"
        }
        else -> if (handleAction(context, action, parameters)) "succeeded" else "failed"
      }
    } catch (e: Exception) {
      Log.e(TAG, "Action $action failed", e)
      "failed: ${e.message}"
    }
  }

  private fun readCalendarEvents(context: Context, moshi: Moshi, parameters: String): String {
    val p = moshi.adapter(ReadCalendarEventsParams::class.java).fromJson(parameters)
      ?: return "failed"
    if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) !=
      PackageManager.PERMISSION_GRANTED
    ) {
      return "failed: READ_CALENDAR permission denied by user"
    }
    val day = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).parse(p.date)!!
    val start = Calendar.getInstance().apply { time = day }
    val end = (start.clone() as Calendar).apply { add(Calendar.DAY_OF_MONTH, 1) }
    val fmt = SimpleDateFormat(DATE_TIME, Locale.getDefault())
    val events = mutableListOf<CalendarEventDto>()
    context.contentResolver
      .query(
        CalendarContract.Instances.CONTENT_URI.buildUpon()
          .appendPath(start.timeInMillis.toString())
          .appendPath(end.timeInMillis.toString())
          .build(),
        arrayOf(
          CalendarContract.Instances.TITLE,
          CalendarContract.Instances.DESCRIPTION,
          CalendarContract.Instances.BEGIN,
          CalendarContract.Instances.END,
        ),
        null,
        null,
        "begin ASC",
      )
      ?.use { c ->
        while (c.moveToNext()) {
          events.add(
            CalendarEventDto(
              c.getString(0) ?: "",
              c.getString(1) ?: "",
              fmt.format(Date(c.getLong(2))),
              fmt.format(Date(c.getLong(3))),
            )
          )
        }
      }
    return moshi.adapter(ReadCalendarEventsResponse::class.java).toJson(ReadCalendarEventsResponse(events))
  }

  fun handleAction(context: Context, action: String, parameters: String): Boolean {
    if (action == "send_email") {
      try {
        val moshi = Moshi.Builder().build()
        val jsonAdapter = moshi.adapter(SendEmailParams::class.java)
        val params = jsonAdapter.fromJson(parameters)
        if (params != null) {
          val intent =
            Intent(Intent.ACTION_SEND).apply {
              data = "mailto:".toUri()
              type = "text/plain"
              putExtra(Intent.EXTRA_EMAIL, arrayOf(params.extra_email))
              putExtra(Intent.EXTRA_SUBJECT, params.extra_subject)
              putExtra(Intent.EXTRA_TEXT, params.extra_text)
            }
          context.startActivity(intent)
          return true
        } else {
          Log.e(TAG, "Failed to parse send_email parameters: $parameters")
          return false
        }
      } catch (e: Exception) {
        Log.e(TAG, "Failed to parse send_email parameters: $parameters", e)
        return false
      }
    } else if (action == "send_sms") {
      try {
        val moshi = Moshi.Builder().build()
        val jsonAdapter = moshi.adapter(SendSmsParams::class.java)
        val params = jsonAdapter.fromJson(parameters)
        if (params != null) {
          val uri = "smsto:${params.phone_number}".toUri()
          val intent = Intent(Intent.ACTION_SENDTO, uri)
          intent.putExtra("sms_body", params.sms_body)
          context.startActivity(intent)
          return true
        } else {
          Log.e(TAG, "Failed to parse send_sms parameters: $parameters")
          return false
        }
      } catch (e: Exception) {
        Log.e(TAG, "Failed to parse send_sms parameters: $parameters", e)
        return false
      }
    }
    return false
  }
}
