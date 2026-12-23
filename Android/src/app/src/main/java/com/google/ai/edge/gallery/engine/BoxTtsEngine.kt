package com.google.ai.edge.gallery.engine

import android.content.Context
import android.util.Log
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.getOfflineTtsConfig
import java.io.File
import java.io.FileOutputStream

private const val TAG = "BoxTtsEngine"

class BoxTtsEngine {
  @Volatile
  var tts: OfflineTts? = null
    private set

  var sampleRate: Int = 24000
    private set

  fun loadModel(
    context: Context,
    modelDir: String,
    modelName: String,
    lexicon: String = "",
  ): Boolean {
    release()
    return try {
      val espeakDir = File(context.getExternalFilesDir(null), "espeak-ng-data")
      if (!espeakDir.exists() || espeakDir.listFiles().isNullOrEmpty()) {
        espeakDir.mkdirs()
        copyAssetDir(context, "espeak-ng-data", espeakDir)
      }
      val baseConfig = getOfflineTtsConfig(
        modelDir = modelDir,
        modelName = modelName,
        acousticModelName = "",
        vocoder = "",
        voices = lexicon,
        lexicon = "",
        dataDir = espeakDir.absolutePath,
        dictDir = "",
        ruleFsts = "",
        ruleFars = "",
      )
      val kokoroConfig = if (lexicon.isNotEmpty()) {
        baseConfig.model.kokoro.copy(lang = "en-us")
      } else {
        baseConfig.model.kokoro
      }
      val config = baseConfig.copy(
        model = baseConfig.model.copy(kokoro = kokoroConfig)
      )
      val instance = OfflineTts(config = config)
      tts = instance
      sampleRate = instance.sampleRate()
      true
    } catch (t: Throwable) {
      Log.e(TAG, "Failed to load TTS model from $modelDir", t)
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
      Log.e(TAG, "Synthesize failed", t)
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

  private fun copyAssetDir(context: Context, assetPath: String, destDir: File) {
    val items = context.assets.list(assetPath) ?: return
    if (items.isEmpty()) {
      copyAssetFile(context, assetPath, File(destDir.parentFile, assetPath))
      return
    }
    destDir.mkdirs()
    for (item in items) {
      val childAsset = "$assetPath/$item"
      val subItems = context.assets.list(childAsset)
      if (subItems.isNullOrEmpty()) {
        copyAssetFile(context, childAsset, File(destDir, item))
      } else {
        copyAssetDir(context, childAsset, File(destDir, item))
      }
    }
  }

  private fun copyAssetFile(context: Context, assetPath: String, destFile: File) {
    if (destFile.exists()) return
    destFile.parentFile?.mkdirs()
    context.assets.open(assetPath).use { input ->
      FileOutputStream(destFile).use { output ->
        input.copyTo(output)
      }
    }
  }
}
