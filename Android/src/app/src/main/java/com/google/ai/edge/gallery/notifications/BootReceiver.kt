package com.google.ai.edge.gallery.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent

class BootReceiver : BroadcastReceiver() {

  @EntryPoint
  @InstallIn(SingletonComponent::class)
  interface BootReceiverEntryPoint {
    fun notificationScheduleManager(): NotificationScheduleManager
  }

  override fun onReceive(context: Context, intent: Intent) {
    if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
      try {
        val entryPoint = EntryPointAccessors.fromApplication(
          context.applicationContext,
          BootReceiverEntryPoint::class.java,
        )
        entryPoint.notificationScheduleManager().rescheduleAll()
      } catch (e: Exception) {
        Log.e("BootReceiver", "Failed to reschedule notifications on boot", e)
      }
    }
  }
}
