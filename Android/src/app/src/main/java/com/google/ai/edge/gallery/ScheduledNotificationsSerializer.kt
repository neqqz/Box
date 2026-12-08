package com.google.ai.edge.gallery

import androidx.datastore.core.CorruptionException
import androidx.datastore.core.Serializer
import com.google.ai.edge.gallery.proto.ScheduledNotifications
import com.google.protobuf.InvalidProtocolBufferException
import java.io.InputStream
import java.io.OutputStream

object ScheduledNotificationsSerializer : Serializer<ScheduledNotifications> {
  override val defaultValue: ScheduledNotifications = ScheduledNotifications.getDefaultInstance()

  override suspend fun readFrom(input: InputStream): ScheduledNotifications {
    try {
      return ScheduledNotifications.parseFrom(input)
    } catch (exception: InvalidProtocolBufferException) {
      throw CorruptionException("Cannot read proto.", exception)
    }
  }

  override suspend fun writeTo(t: ScheduledNotifications, output: OutputStream) = t.writeTo(output)
}
