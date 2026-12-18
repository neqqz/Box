/*
 * Copyright 2025 Google LLC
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

package com.google.ai.edge.gallery.worker

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ForegroundInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.google.ai.edge.gallery.data.KEY_MODEL_COMMIT_HASH
import com.google.ai.edge.gallery.data.KEY_MODEL_DOWNLOAD_ACCESS_TOKEN
import com.google.ai.edge.gallery.data.KEY_MODEL_DOWNLOAD_ERROR_MESSAGE
import com.google.ai.edge.gallery.data.KEY_MODEL_DOWNLOAD_FILE_NAME
import com.google.ai.edge.gallery.data.KEY_MODEL_DOWNLOAD_MODEL_DIR
import com.google.ai.edge.gallery.data.KEY_MODEL_DOWNLOAD_RATE
import com.google.ai.edge.gallery.data.KEY_MODEL_DOWNLOAD_RECEIVED_BYTES
import com.google.ai.edge.gallery.data.KEY_MODEL_DOWNLOAD_REMAINING_MS
import com.google.ai.edge.gallery.data.KEY_MODEL_EXTRA_DATA_DOWNLOAD_FILE_NAMES
import com.google.ai.edge.gallery.data.KEY_MODEL_EXTRA_DATA_URLS
import com.google.ai.edge.gallery.data.KEY_MODEL_IS_ZIP
import com.google.ai.edge.gallery.data.KEY_MODEL_NAME
import com.google.ai.edge.gallery.data.KEY_MODEL_START_UNZIPPING
import com.google.ai.edge.gallery.data.KEY_MODEL_TOTAL_BYTES
import com.google.ai.edge.gallery.data.KEY_MODEL_UNZIPPED_DIR
import com.google.ai.edge.gallery.data.KEY_MODEL_URL
import com.google.ai.edge.gallery.data.TMP_FILE_EXT
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InterruptedIOException
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.SocketException
import java.net.URL
import java.net.UnknownHostException
import java.util.concurrent.ConcurrentHashMap
import javax.net.ssl.SSLException
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

private const val TAG = "AGDownloadWorker"

data class UrlAndFileName(val url: String, val fileName: String)

private const val FOREGROUND_NOTIFICATION_CHANNEL_ID = "model_download_channel_foreground"
private var channelCreated = false
private val fileLocks = ConcurrentHashMap<String, Mutex>()

/**
 * Opens [url] following redirects by hand: HTTPS only, at most 10 hops, and the access token is
 * only sent to the original host (never leaked to a CDN on another domain).
 */
private fun openConnection(url: URL, accessToken: String?, offset: Long): HttpURLConnection {
  var current = url
  var hops = 0
  while (true) {
    if (!current.protocol.equals("https", ignoreCase = true)) {
      throw IOException("Refusing non-https download URL: $current")
    }
    val conn = current.openConnection() as HttpURLConnection
    conn.instanceFollowRedirects = false
    conn.connectTimeout = 30_000
    conn.readTimeout = 60_000
    if (accessToken != null && current.host == url.host) {
      conn.setRequestProperty("Authorization", "Bearer $accessToken")
    }
    if (offset > 0) {
      conn.setRequestProperty("Range", "bytes=$offset-")
      // Force the server to send non-compressed data to make download resuming work.
      conn.setRequestProperty("Accept-Encoding", "identity")
    }
    conn.connect()
    val code = conn.responseCode
    if (code !in listOf(301, 302, 303, 307, 308)) return conn
    val location = conn.getHeaderField("Location")
      ?: throw IOException("Redirect (HTTP $code) without Location header")
    conn.disconnect()
    current = URL(current, location)
    if (++hops > 10) throw IOException("Too many redirects for $url")
  }
}

class DownloadWorker(context: Context, params: WorkerParameters) :
  CoroutineWorker(context, params) {
  private val externalFilesDir = context.getExternalFilesDir(null)

  private val notificationManager =
    context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

  // Unique notification id.
  private val notificationId: Int = params.id.hashCode()

  init {
    if (!channelCreated) {
      // Create a notification channel for showing notifications for model downloading progress.
      val channel =
        NotificationChannel(
            FOREGROUND_NOTIFICATION_CHANNEL_ID,
            "Model Downloading",
            // Make it silent.
            NotificationManager.IMPORTANCE_LOW,
          )
          .apply { description = "Notifications for model downloading" }
      notificationManager.createNotificationChannel(channel)
      channelCreated = true
    }
  }

  override suspend fun doWork(): Result {
    // Box: Block downloads when offline mode is enabled
    try {
      com.google.ai.edge.gallery.security.OfflineMode.assertOnlineOrThrow()
    } catch (e: com.google.ai.edge.gallery.security.OfflineMode.OfflineModeException) {
      return Result.failure(
        Data.Builder()
          .putString(KEY_MODEL_DOWNLOAD_ERROR_MESSAGE, e.message)
          .build()
      )
    }

    val fileUrl = inputData.getString(KEY_MODEL_URL)
    val modelName = inputData.getString(KEY_MODEL_NAME) ?: "Model"
    val version = inputData.getString(KEY_MODEL_COMMIT_HASH)!!
    val fileName = inputData.getString(KEY_MODEL_DOWNLOAD_FILE_NAME)
    val modelDir = inputData.getString(KEY_MODEL_DOWNLOAD_MODEL_DIR)!!
    val isZip = inputData.getBoolean(KEY_MODEL_IS_ZIP, false)
    val unzippedDir = inputData.getString(KEY_MODEL_UNZIPPED_DIR)
    val extraDataFileUrls = inputData.getString(KEY_MODEL_EXTRA_DATA_URLS)?.split(",") ?: listOf()
    val extraDataFileNames =
      inputData.getString(KEY_MODEL_EXTRA_DATA_DOWNLOAD_FILE_NAMES)?.split(",") ?: listOf()
    val totalBytes = inputData.getLong(KEY_MODEL_TOTAL_BYTES, 0L)
    val accessToken = inputData.getString(KEY_MODEL_DOWNLOAD_ACCESS_TOKEN)

    return withContext(Dispatchers.IO) {
      if (fileUrl == null || fileName == null) {
        Result.failure()
      } else {
        return@withContext try {
          // Set the worker as a foreground service immediately.
          try {
            setForeground(createForegroundInfo(progress = 0, modelName = modelName))
          } catch (e: Exception) {
            if (e is CancellationException) throw e
            Log.w(TAG, "setForeground failed (ignored): ${e.message}")
          }

          // Collect data for all files.
          val allFiles: MutableList<UrlAndFileName> = mutableListOf()
          allFiles.add(UrlAndFileName(url = fileUrl, fileName = fileName))
          for (index in extraDataFileUrls.indices) {
            allFiles.add(
              UrlAndFileName(url = extraDataFileUrls[index], fileName = extraDataFileNames[index])
            )
          }
          Log.d(TAG, "About to download: $allFiles")

          // Download them in sequence.
          // TODO: maybe consider downloading them in parallel.
          var downloadedBytes = 0L
          val bytesReadSizeBuffer: MutableList<Long> = mutableListOf()
          val bytesReadLatencyBuffer: MutableList<Long> = mutableListOf()
          for (file in allFiles) {
            if (file.url.isBlank()) {
              return@withContext Result.failure(
                Data.Builder()
                  .putString(KEY_MODEL_DOWNLOAD_ERROR_MESSAGE, "Download URL is not configured for ${file.fileName}")
                  .build()
              )
            }
            // Prepare output file's dir.
            val outputDir =
              File(
                applicationContext.getExternalFilesDir(null),
                listOf(modelDir, version).joinToString(separator = File.separator),
              )
            if (!outputDir.exists()) {
              outputDir.mkdirs()
            }
            val originalFile = File(outputDir, file.fileName)
            // Already fully downloaded by an earlier attempt: count it and move on.
            if (originalFile.exists() && originalFile.length() > 0) {
              downloadedBytes += originalFile.length()
              setProgress(Data.Builder().putLong(KEY_MODEL_DOWNLOAD_RECEIVED_BYTES, downloadedBytes).build())
              continue
            }
            val outputTmpFile = File(outputDir, "${file.fileName}.$TMP_FILE_EXT")

            // One writer per tmp file: a re-enqueued worker must not append to the same file concurrently.
            val fileLock = fileLocks.computeIfAbsent(outputTmpFile.absolutePath) { Mutex() }
            val locked = withTimeoutOrNull(60_000L) { fileLock.lock(); true } ?: false
            try {
              downloadedBytes =
                downloadFile(file.url, accessToken, outputTmpFile, downloadedBytes, totalBytes, modelName,
                  bytesReadSizeBuffer, bytesReadLatencyBuffer)
                  ?: return@withContext Result.failure()
            } finally {
              if (locked) fileLock.unlock()
            }

            // Rename the tmp file to the original file name by removing the tmp file ext.
            if (originalFile.exists()) {
              originalFile.delete()
            }
            outputTmpFile.renameTo(originalFile)
            Log.d(TAG, "Download done")

            // Unzip if the downloaded file is a zip.
            if (isZip && unzippedDir != null) {
              setProgress(Data.Builder().putBoolean(KEY_MODEL_START_UNZIPPING, true).build())

              // Prepare target dir.
              val destDir =
                File(
                  externalFilesDir,
                  listOf(modelDir, version, unzippedDir).joinToString(File.separator),
                )
              if (!destDir.exists()) {
                destDir.mkdirs()
              }

              // Unzip.
              val unzipBuffer = ByteArray(4096)
              val zipFilePath =
                "${externalFilesDir}${File.separator}$modelDir${File.separator}$version${File.separator}${fileName}"
              val zipIn = ZipInputStream(BufferedInputStream(FileInputStream(zipFilePath)))
              var zipEntry: ZipEntry? = zipIn.nextEntry

              while (zipEntry != null) {
                val filePath = destDir.absolutePath + File.separator + zipEntry.name

                // Extract files.
                if (!zipEntry.isDirectory) {
                  // extract file
                  val bos = FileOutputStream(filePath)
                  bos.use { curBos ->
                    var len: Int
                    while (zipIn.read(unzipBuffer).also { len = it } > 0) {
                      curBos.write(unzipBuffer, 0, len)
                    }
                  }
                }
                // Create dir.
                else {
                  val dir = File(filePath)
                  dir.mkdirs()
                }

                zipIn.closeEntry()
                zipEntry = zipIn.nextEntry
              }
              zipIn.close()

              // Delete the original file.
              val zipFile = File(zipFilePath)
              zipFile.delete()
            }
          }
          Result.success()
        } catch (e: Exception) {
          if (e is CancellationException) throw e
          val message = e.message ?: ""
          val transient =
            e is InterruptedIOException || e is SocketException || e is UnknownHostException ||
              e is SSLException ||
              (e is IOException &&
                (message.contains("HTTP error code: 5") || message.contains("HTTP error code: 408") ||
                  message.contains("HTTP error code: 429")))
          if (transient) {
            Log.w(TAG, "Transient download error ($message) — retrying")
            Result.retry()
          } else {
            Log.e(TAG, "Download failed: $message", e)
            Result.failure(
              Data.Builder()
                .putString(KEY_MODEL_DOWNLOAD_ERROR_MESSAGE, message.ifEmpty { e.javaClass.simpleName })
                .build()
            )
          }
        }
      }
    }
  }

  /**
   * Downloads [urlString] into [tmpFile], resuming from its current length when the server honours
   * Range. Returns the new running byte total, or null if the worker was stopped.
   */
  private suspend fun downloadFile(
    urlString: String,
    accessToken: String?,
    tmpFile: File,
    bytesBefore: Long,
    totalBytes: Long,
    modelName: String,
    sizeBuffer: MutableList<Long>,
    latencyBuffer: MutableList<Long>,
  ): Long? {
    var downloadedBytes = bytesBefore
    var offset = tmpFile.length()
    if (offset > 0) Log.d(TAG, "File '${tmpFile.name}' partial size: $offset. Trying to resume download")
    var connection = openConnection(URL(urlString), accessToken, offset)
    if (connection.responseCode == 416) {
      Log.w(TAG, "416 resuming '${tmpFile.name}' at $offset bytes — restarting file")
      connection.disconnect()
      tmpFile.delete()
      offset = 0L
      connection = openConnection(URL(urlString), accessToken, 0L)
    }
    val code = connection.responseCode
    if (code != HttpURLConnection.HTTP_OK && code != HttpURLConnection.HTTP_PARTIAL) {
      connection.disconnect()
      throw IOException("HTTP error code: $code")
    }
    val contentRange = connection.getHeaderField("Content-Range")
    var append = false
    if (contentRange != null) {
      val byteRange = contentRange.substringAfter("bytes ").split("/")[0].split("-")
      val startByte = byteRange[0].toLong()
      Log.d(TAG, "Content-Range: $contentRange. Start bytes: $startByte, end bytes: ${byteRange[1]}")
      // Server resumed from a different point than our partial file ends at: cut the file to match.
      if (tmpFile.length() != startByte) {
        RandomAccessFile(tmpFile, "rw").use { it.setLength(startByte) }
      }
      downloadedBytes += startByte
      append = true
    } else if (offset > 0) {
      Log.w(TAG, "Server ignored Range request for '${tmpFile.name}'. Restarting file.")
      tmpFile.delete()
    } else {
      Log.d(TAG, "Download starts from beginning.")
    }

    val inputStream = connection.inputStream
    val outputStream = FileOutputStream(tmpFile, append)
    try {
      val buffer = ByteArray(8192)
      var bytesRead: Int
      var lastSetProgressTs = 0L
      var deltaBytes = 0L
      while (inputStream.read(buffer).also { bytesRead = it } != -1) {
        if (isStopped) return null
        outputStream.write(buffer, 0, bytesRead)
        downloadedBytes += bytesRead
        deltaBytes += bytesRead

        // Report progress every 200 ms.
        val curTs = System.currentTimeMillis()
        if (curTs - lastSetProgressTs > 200) {
          var bytesPerMs = 0f
          if (lastSetProgressTs != 0L) {
            if (sizeBuffer.size == 5) sizeBuffer.removeAt(0)
            sizeBuffer.add(deltaBytes)
            if (latencyBuffer.size == 5) latencyBuffer.removeAt(0)
            latencyBuffer.add(curTs - lastSetProgressTs)
            deltaBytes = 0L
            bytesPerMs = sizeBuffer.sum().toFloat() / latencyBuffer.sum()
          }
          var remainingMs = 0f
          if (bytesPerMs > 0f && totalBytes > 0L) {
            remainingMs = (totalBytes - downloadedBytes) / bytesPerMs
          }
          setProgress(
            Data.Builder()
              .putLong(KEY_MODEL_DOWNLOAD_RECEIVED_BYTES, downloadedBytes)
              .putLong(KEY_MODEL_DOWNLOAD_RATE, (bytesPerMs * 1000).toLong())
              .putLong(KEY_MODEL_DOWNLOAD_REMAINING_MS, remainingMs.toLong())
              .build()
          )
          val progress = if (totalBytes > 0) (downloadedBytes * 100 / totalBytes).toInt().coerceIn(0, 100) else 0
          try {
            setForeground(
              createForegroundInfo(
                bytesPerSecond = (bytesPerMs * 1000).toLong(),
                remainingMs = remainingMs.toLong(),
                progress = progress,
                modelName = modelName,
              )
            )
          } catch (e: Exception) {
            if (e is CancellationException) throw e
            Log.w(TAG, "setForeground failed mid-download (ignored): ${e.message}")
          }
          lastSetProgressTs = curTs
        }
      }
    } finally {
      outputStream.close()
      inputStream.close()
      connection.disconnect()
    }
    return downloadedBytes
  }

  override suspend fun getForegroundInfo(): ForegroundInfo {
    // Initial progress is 0
    return createForegroundInfo(progress = 0)
  }

  /**
   * Creates a [ForegroundInfo] object for the download worker's ongoing notification. This
   * notification is used to keep the worker running in the foreground, indicating to the user that
   * an active download is in progress.
   */
  private fun createForegroundInfo(
    bytesPerSecond: Long = 0L,
    remainingMs: Long = 0L,
    progress: Int,
    modelName: String? = null,
  ): ForegroundInfo {
    // Create a notification for the foreground service
    val title = if (modelName != null) "Downloading \"$modelName\"" else "Downloading model"
    val content = buildString {
      append("$progress%")
      if (bytesPerSecond > 0) append(String.format(" · %.1f MB/s", bytesPerSecond / 1_000_000f))
      if (remainingMs > 60_000) append(" · ~${remainingMs / 60_000} min left")
      else if (remainingMs in 1..60_000) append(" · under a minute left")
    }

    val intent =
      Intent(applicationContext, Class.forName("com.box.gallery.MainActivity")).apply {
        flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
      }
    val pendingIntent =
      PendingIntent.getActivity(
        applicationContext,
        0,
        intent,
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
      )

    val notification =
      NotificationCompat.Builder(applicationContext, FOREGROUND_NOTIFICATION_CHANNEL_ID)
        .setContentTitle(title)
        .setContentText(content)
        .setSmallIcon(android.R.drawable.stat_sys_download)
        .setOngoing(true) // Makes the notification non-dismissable
        .setProgress(100, progress, false) // Show progress
        .setContentIntent(pendingIntent)
        .addAction(
          android.R.drawable.ic_media_pause,
          "Pause",
          WorkManager.getInstance(applicationContext).createCancelPendingIntent(id),
        )
        .build()

    return ForegroundInfo(
      notificationId,
      notification,
      ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
    )
  }
}
