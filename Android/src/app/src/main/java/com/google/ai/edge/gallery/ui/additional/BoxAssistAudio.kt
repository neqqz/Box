package com.google.ai.edge.gallery.ui.additional

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.util.Log
import androidx.core.content.ContextCompat
import com.google.ai.edge.gallery.whisper.WhisperEngine
import kotlin.math.min
import kotlin.math.sqrt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val VAD_TAG = "BoxAssistAudio"

/**
 * Adaptive-threshold microphone recorder ported from Box v3.5.8 APK (`II100ii.java`, #218).
 * Tracks the quietest 100ms RMS frame as noiseFloor and uses clamp(noiseFloor * 4.0, 0.003, 0.012)
 * so quieter microphones (e.g. Pixel 9a on GrapheneOS) still detect normal speech.
 * Stopping manually after speaking returns the captured audio even if VAD did not trip.
 */
class BoxAssistAudioRecorder {
  @Volatile private var cancelled = false
  @Volatile private var stopped = false

  fun stop() {
    stopped = true
  }

  fun cancel() {
    cancelled = true
  }

  suspend fun record(
    context: Context,
    maxDurationMs: Int = 15_000,
    silenceMs: Int = 1_500,
  ): FloatArray? = withContext(Dispatchers.IO) {
    if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) !=
      PackageManager.PERMISSION_GRANTED
    ) {
      Log.w(VAD_TAG, "RECORD_AUDIO not granted")
      return@withContext null
    }
    val sampleRate = WhisperEngine.SAMPLE_RATE
    val minBufferSize = AudioRecord.getMinBufferSize(
      sampleRate,
      AudioFormat.CHANNEL_IN_MONO,
      AudioFormat.ENCODING_PCM_16BIT,
    )
    if (minBufferSize <= 0) return@withContext null
    val bufSize = maxOf(minBufferSize, 8000)

    val audioRecord = try {
      AudioRecord(
        MediaRecorder.AudioSource.VOICE_RECOGNITION,
        sampleRate,
        AudioFormat.CHANNEL_IN_MONO,
        AudioFormat.ENCODING_PCM_16BIT,
        bufSize,
      )
    } catch (t: Throwable) {
      Log.e(VAD_TAG, "AudioRecord create failed", t)
      return@withContext null
    }
    if (audioRecord.state != AudioRecord.STATE_INITIALIZED) {
      audioRecord.release()
      return@withContext null
    }

    stopped = false
    cancelled = false
    val samples = ArrayList<Float>(64_000)
    val shortBuf = ShortArray(bufSize)
    val maxSamples = (maxDurationMs.toLong() * sampleRate / 1000L).toInt()
    val silenceSamples = (silenceMs.toLong() * sampleRate / 1000L).toInt()
    var speechDetected = false

    try {
      audioRecord.startRecording()
      var noiseFloor = Double.MAX_VALUE
      var trailingSilence = 0
      while (samples.size < maxSamples && !stopped && !cancelled) {
        val read = audioRecord.read(shortBuf, 0, bufSize)
        if (read <= 0) break
        for (i in 0 until read) {
          samples.add(shortBuf[i] / 32768f)
        }
        var offset = 0
        var endOnSilence = false
        while (offset < read && !endOnSilence) {
          val end = min(offset + 1600, read)
          var sumSq = 0.0
          for (i in offset until end) {
            val f = shortBuf[i] / 32768f
            sumSq += (f * f).toDouble()
          }
          val count = end - offset
          val rms = sqrt(sumSq / count)
          if (rms < noiseFloor) {
            noiseFloor = rms
          }
          val threshold = (noiseFloor * 4.0).coerceIn(0.003, 0.012)
          if (rms >= threshold) {
            speechDetected = true
            trailingSilence = 0
          } else if (speechDetected) {
            trailingSilence += count
            if (trailingSilence >= silenceSamples) {
              endOnSilence = true
            }
          }
          offset = end
        }
        if (endOnSilence) break
      }
    } catch (t: Throwable) {
      Log.e(VAD_TAG, "record failed", t)
    } finally {
      try {
        audioRecord.stop()
      } catch (_: Throwable) {
      }
      audioRecord.release()
    }

    if (cancelled || samples.isEmpty() || (!speechDetected && !stopped)) {
      null
    } else {
      FloatArray(samples.size) { samples[it] }
    }
  }
}
