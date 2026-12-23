package com.google.ai.edge.gallery.engine

import android.util.Log
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsSupertonicModelConfig
import java.io.File

private const val SUPERTONIC_TAG = "SupertonicEngine"

/**
 * Supertonic on-device TTS engine ported from Box v3.5.8 APK (`I1i00i1OoOli.java` & `Ol0l1OoIlo0.java`).
 */
class SupertonicEngine {
  @Volatile
  var tts: OfflineTts? = null
    private set

  var sampleRate: Int = 24000
    private set

  fun loadModel(modelDir: File): Boolean {
    release()
    return try {
      val durationPredictor = File(modelDir, "duration_predictor.int8.onnx").absolutePath
      val textEncoder = File(modelDir, "text_encoder.int8.onnx").absolutePath
      val vectorEstimator = File(modelDir, "vector_estimator.int8.onnx").absolutePath
      val vocoder = File(modelDir, "vocoder.int8.onnx").absolutePath
      val ttsJson = File(modelDir, "tts.json").absolutePath
      val unicodeIndexer = File(modelDir, "unicode_indexer.bin").absolutePath
      val voiceStyle = File(modelDir, "voice.bin").absolutePath

      val supertonicConfig = OfflineTtsSupertonicModelConfig(
        durationPredictor = durationPredictor,
        textEncoder = textEncoder,
        vectorEstimator = vectorEstimator,
        vocoder = vocoder,
        ttsJson = ttsJson,
        unicodeIndexer = unicodeIndexer,
        voiceStyle = voiceStyle,
      )
      val modelConfig = OfflineTtsModelConfig(
        supertonic = supertonicConfig,
        numThreads = 2,
        debug = false,
        provider = "cpu",
      )
      val instance = OfflineTts(config = OfflineTtsConfig(model = modelConfig))
      tts = instance
      sampleRate = instance.sampleRate()
      true
    } catch (t: Throwable) {
      Log.e(SUPERTONIC_TAG, "loadModel failed", t)
      false
    }
  }

  fun synthesize(text: String, sid: Int = 0, speed: Float = 1.0f): FloatArray? {
    val engine = tts ?: return null
    val trimmed = text.trim()
    if (trimmed.isEmpty()) return FloatArray(0)
    return try {
      engine.generate(text = trimmed, sid = sid, speed = speed).samples
    } catch (t: Throwable) {
      Log.e(SUPERTONIC_TAG, "synthesize failed", t)
      null
    }
  }

  fun release() {
    try {
      tts?.release()
    } catch (_: Throwable) {
    }
    tts = null
  }
}
