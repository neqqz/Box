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

package com.google.ai.edge.gallery.ui.llmchat

import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.system.Os
import android.util.Log
import com.google.ai.edge.gallery.common.cleanUpMediapipeTaskErrorMessage
import com.google.ai.edge.gallery.data.Accelerator
import com.google.ai.edge.gallery.data.ConfigKeys
import com.google.ai.edge.gallery.data.DEFAULT_MAX_TOKEN
import com.google.ai.edge.gallery.data.DEFAULT_TEMPERATURE
import com.google.ai.edge.gallery.data.DEFAULT_TOPK
import com.google.ai.edge.gallery.data.DEFAULT_TOPP
import com.google.ai.edge.gallery.data.DEFAULT_VISION_ACCELERATOR
import com.google.ai.edge.gallery.data.Model
import com.google.ai.edge.gallery.runtime.CleanUpListener
import com.google.ai.edge.gallery.runtime.LlmModelHelper
import com.google.ai.edge.gallery.runtime.ResultListener
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Capabilities
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.ExperimentalApi
import com.google.ai.edge.litertlm.ExperimentalFlags
import com.google.ai.edge.litertlm.Message
import com.google.ai.edge.litertlm.MessageCallback
import com.google.ai.edge.litertlm.SamplerConfig
import com.google.ai.edge.litertlm.ToolProvider
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.concurrent.CancellationException
import kotlin.concurrent.thread
import kotlinx.coroutines.CoroutineScope

private const val TAG = "AGLlmChatModelHelper"

data class LlmModelInstance(
  val engine: Engine,
  var conversation: Conversation,
  val systemInstruction: Contents? = null,
  val tools: List<ToolProvider> = emptyList(),
  val samplerConfig: SamplerConfig? = null,
)

private class PlaceholderTokenFilter {
  companion object {
    private val PLACEHOLDERS = listOf(
      "<image|>",
      "<image_soft_token>",
      "<start_of_image>",
      "<end_of_image>",
      "<audio|>",
      "<audio_soft_token>",
      "<start_of_audio>",
      "<end_of_audio>",
    )
    private val MAX_LEN = PLACEHOLDERS.maxOf { it.length }
  }

  val pending = StringBuilder()
  var strippedCount = 0

  fun feed(chunk: String): String {
    if (chunk.isEmpty()) return ""
    pending.append(chunk)
    val out = StringBuilder(pending.length)
    var idx = 0
    while (idx < pending.length) {
      val matched = PLACEHOLDERS.firstOrNull { token ->
        pending.length - idx >= token.length &&
          pending.regionMatches(idx, token, 0, token.length)
      }
      if (matched != null) {
        strippedCount++
        idx += matched.length
      } else {
        // Keep trailing partial prefix if it could match a placeholder token.
        val remaining = pending.length - idx
        if (remaining < MAX_LEN && PLACEHOLDERS.any { it.startsWith(pending.substring(idx)) }) {
          break
        }
        out.append(pending[idx])
        idx++
      }
    }
    pending.delete(0, idx)
    return out.toString()
  }

  fun flush(): String {
    val rest = pending.toString()
    pending.setLength(0)
    return rest
  }
}

object LlmChatModelHelper : LlmModelHelper {
  // Indexed by model name.
  private val cleanUpListeners: MutableMap<String, CleanUpListener> = mutableMapOf()

  private fun getNpuDispatchDir(context: Context): String {
    val nativeLibDir = context.applicationInfo.nativeLibraryDir
    val hw = Build.HARDWARE.lowercase()
    if (hw.contains("tensor")) return nativeLibDir
    return try {
      val keepLib = if (hw.contains("mt")) "libLiteRtDispatch_MediaTek.so" else "libLiteRtDispatch_Qualcomm.so"
      val dir = File(context.noBackupFilesDir, "npu_dispatch")
      dir.deleteRecursively()
      if (!dir.mkdirs()) throw IOException("could not create $dir")
      File(nativeLibDir).listFiles()?.forEach { f ->
        val name = f.name
        if (!name.startsWith("libLiteRtDispatch_") || !name.endsWith(".so") || name == keepLib) {
          Os.symlink(f.absolutePath, File(dir, name).absolutePath)
        }
      }
      dir.absolutePath
    } catch (e: Exception) {
      Log.w(TAG, "Failed to build filtered NPU dispatch dir; using $nativeLibDir", e)
      nativeLibDir
    }
  }

  private fun hasRunawayRepetition(sb: StringBuilder): Boolean {
    if (sb.length < 30) return false
    val window = sb.substring(maxOf(0, sb.length - 600))
    val maxPeriod = window.length / 5
    for (period in 6..maxPeriod) {
      val tailStart = window.length - period
      var repeats = 1
      var pos = tailStart - period
      while (pos >= 0 && window.regionMatches(pos, window, tailStart, period, ignoreCase = false)) {
        repeats++
        if (repeats >= 5) return true
        pos -= period
      }
    }
    return false
  }

  @OptIn(ExperimentalApi::class) // opt-in experimental flags
  override fun initialize(
    context: Context,
    model: Model,
    supportImage: Boolean,
    supportAudio: Boolean,
    onDone: (String) -> Unit,
    systemInstruction: Contents?,
    tools: List<ToolProvider>,
    enableConversationConstrainedDecoding: Boolean,
    coroutineScope: CoroutineScope?,
  ) {
    // Prepare options.
    val maxTokens =
      model.getIntConfigValue(key = ConfigKeys.MAX_TOKENS, defaultValue = DEFAULT_MAX_TOKEN)
    val topK = model.getIntConfigValue(key = ConfigKeys.TOPK, defaultValue = DEFAULT_TOPK)
    val topP = model.getFloatConfigValue(key = ConfigKeys.TOPP, defaultValue = DEFAULT_TOPP)
    val temperature =
      model.getFloatConfigValue(key = ConfigKeys.TEMPERATURE, defaultValue = DEFAULT_TEMPERATURE)
    val accelerator =
      model.getStringConfigValue(key = ConfigKeys.ACCELERATOR, defaultValue = Accelerator.GPU.label)
    val visionAccelerator =
      model.getStringConfigValue(
        key = ConfigKeys.VISION_ACCELERATOR,
        defaultValue = DEFAULT_VISION_ACCELERATOR.label,
      )
    val npuDispatchDir = lazy { getNpuDispatchDir(context) }
    val visionBackend =
      when (visionAccelerator) {
        Accelerator.CPU.label -> Backend.CPU()
        Accelerator.GPU.label -> Backend.GPU()
        Accelerator.NPU.label, Accelerator.TPU.label ->
          Backend.NPU(nativeLibraryDir = npuDispatchDir.value)
        else -> Backend.GPU()
      }
    val preferredBackend =
      when (accelerator) {
        Accelerator.CPU.label -> Backend.CPU()
        Accelerator.GPU.label -> Backend.GPU()
        Accelerator.NPU.label, Accelerator.TPU.label ->
          Backend.NPU(nativeLibraryDir = npuDispatchDir.value)
        else -> Backend.CPU()
      }
    val npuOnly =
      model.accelerators.contains(Accelerator.NPU) &&
        !model.accelerators.contains(Accelerator.GPU) &&
        preferredBackend !is Backend.NPU
    val shouldEnableImage = supportImage && !npuOnly
    val shouldEnableAudio = supportAudio && !npuOnly
    if ((supportImage || supportAudio) && npuOnly) {
      Log.w(TAG, "NPU-only model '${model.name}' on $preferredBackend: loading text-only")
    }
    Log.d(TAG, "Preferred backend: $preferredBackend")

    val modelPath = model.getPath(context = context)
    val effectiveVisionBackend =
      if (shouldEnableImage) {
        if (preferredBackend is Backend.NPU) preferredBackend else visionBackend
      } else null
    val effectiveAudioBackend =
      if (shouldEnableAudio) {
        if (preferredBackend is Backend.NPU && Build.HARDWARE.contains("tensor", ignoreCase = true)) {
          preferredBackend
        } else {
          Backend.CPU()
        }
      } else null
    val engineConfig =
      EngineConfig(
        modelPath = modelPath,
        backend = preferredBackend,
        visionBackend = effectiveVisionBackend,
        audioBackend = effectiveAudioBackend,
        maxNumTokens = maxTokens,
        cacheDir =
          if (modelPath.startsWith("/data/local/tmp"))
            context.getExternalFilesDir(null)?.absolutePath
          else null,
      )

    // Create an instance of LiteRT LM engine and conversation.
    val capabilitiesSupported =
      try {
        Capabilities(modelPath).use { it.hasSpeculativeDecodingSupport() }
      } catch (_: Exception) {
        model.llmSupportSpeculativeDecoding
      }
    val enableSpeculativeDecoding =
      capabilitiesSupported &&
        preferredBackend !is Backend.NPU &&
        model.getBooleanConfigValue(
          key = ConfigKeys.ENABLE_SPECULATIVE_DECODING,
          defaultValue = false,
        )
    try {
      ExperimentalFlags.enableSpeculativeDecoding = enableSpeculativeDecoding
      val engine = Engine(engineConfig)
      engine.initialize()
      ExperimentalFlags.enableSpeculativeDecoding = false

      ExperimentalFlags.enableConversationConstrainedDecoding =
        enableConversationConstrainedDecoding
      val samplerConfig =
        if (preferredBackend is Backend.NPU) {
          null
        } else {
          SamplerConfig(
            topK = topK,
            topP = topP.toDouble(),
            temperature = temperature.toDouble(),
            seed = System.currentTimeMillis().toInt(),
          )
        }
      val conversation =
        engine.createConversation(
          ConversationConfig(
            samplerConfig = samplerConfig,
            systemInstruction = systemInstruction,
            tools = tools,
          )
        )
      ExperimentalFlags.enableConversationConstrainedDecoding = false
      model.instance =
        LlmModelInstance(
          engine = engine,
          conversation = conversation,
          systemInstruction = systemInstruction,
          tools = tools,
          samplerConfig = samplerConfig,
        )
    } catch (e: Exception) {
      ExperimentalFlags.enableSpeculativeDecoding = false
      onDone(cleanUpMediapipeTaskErrorMessage(e.message ?: "Unknown error"))
      return
    }
    onDone("")
  }

  @OptIn(ExperimentalApi::class) // opt-in experimental flags
  override fun resetConversation(
    model: Model,
    supportImage: Boolean,
    supportAudio: Boolean,
    systemInstruction: Contents?,
    tools: List<ToolProvider>,
    enableConversationConstrainedDecoding: Boolean,
  ) {
    try {
      Log.d(TAG, "Resetting conversation for model '${model.name}'")

      val instance = model.instance as LlmModelInstance? ?: return
      instance.conversation.close()

      val engine = instance.engine
      val topK = model.getIntConfigValue(key = ConfigKeys.TOPK, defaultValue = DEFAULT_TOPK)
      val topP = model.getFloatConfigValue(key = ConfigKeys.TOPP, defaultValue = DEFAULT_TOPP)
      val temperature =
        model.getFloatConfigValue(key = ConfigKeys.TEMPERATURE, defaultValue = DEFAULT_TEMPERATURE)
      val shouldEnableImage = supportImage
      val shouldEnableAudio = supportAudio
      Log.d(TAG, "Enable image: $shouldEnableImage, enable audio: $shouldEnableAudio")

      val accelerator =
        model.getStringConfigValue(
          key = ConfigKeys.ACCELERATOR,
          defaultValue = Accelerator.GPU.label,
        )
      ExperimentalFlags.enableConversationConstrainedDecoding =
        enableConversationConstrainedDecoding
      val newConversation =
        engine.createConversation(
          ConversationConfig(
            samplerConfig =
              if (accelerator == Accelerator.NPU.label) {
                null
              } else {
                SamplerConfig(
                  topK = topK,
                  topP = topP.toDouble(),
                  temperature = temperature.toDouble(),
                )
              },
            systemInstruction = systemInstruction,
            tools = tools,
          )
        )
      ExperimentalFlags.enableConversationConstrainedDecoding = false
      instance.conversation = newConversation

      Log.d(TAG, "Resetting done")
    } catch (e: Exception) {
      Log.d(TAG, "Failed to reset conversation", e)
    }
  }

  override fun cleanUp(model: Model, onDone: () -> Unit) {
    if (model.instance == null) {
      return
    }

    val instance = model.instance as LlmModelInstance

    try {
      instance.conversation.close()
    } catch (e: Exception) {
      Log.e(TAG, "Failed to close the conversation: ${e.message}")
    }

    try {
      instance.engine.close()
    } catch (e: Exception) {
      Log.e(TAG, "Failed to close the engine: ${e.message}")
    }

    val onCleanUp = cleanUpListeners.remove(model.name)
    if (onCleanUp != null) {
      onCleanUp()
    }
    model.instance = null

    onDone()
    Log.d(TAG, "Clean up done.")
  }

  override fun stopResponse(model: Model) {
    val instance = model.instance as? LlmModelInstance ?: return
    instance.conversation.cancelProcess()
  }

  override fun runInference(
    model: Model,
    input: String,
    resultListener: ResultListener,
    cleanUpListener: CleanUpListener,
    onError: (message: String) -> Unit,
    images: List<Bitmap>,
    audioClips: List<ByteArray>,
    coroutineScope: CoroutineScope?,
    extraContext: Map<String, String>?,
  ) {
    val instance = model.instance as? LlmModelInstance
    if (instance == null) {
      onError("LlmModelInstance is not initialized.")
      return
    }

    // Set listener.
    if (!cleanUpListeners.containsKey(model.name)) {
      cleanUpListeners[model.name] = cleanUpListener
    }

    val conversation = instance.conversation

    val contents = mutableListOf<Content>()
    for (image in images) {
      contents.add(Content.ImageBytes(image.toPngByteArray()))
    }
    for (audioClip in audioClips) {
      contents.add(Content.AudioBytes(audioClip))
    }
    // add the text after image and audio for the accurate last token
    if (input.trim().isNotEmpty()) {
      contents.add(Content.Text(input))
    }

    val accelerator =
      model.getStringConfigValue(key = ConfigKeys.ACCELERATOR, defaultValue = Accelerator.GPU.label)
    val isNpu = accelerator == Accelerator.NPU.label || accelerator == Accelerator.TPU.label
    val tokenFilter = PlaceholderTokenFilter()
    val thoughtFilter = PlaceholderTokenFilter()
    val npuTextAcc = if (isNpu) StringBuilder() else null
    var finished = false
    var producedNonEmpty = false

    conversation.sendMessageAsync(
      Contents.of(contents),
      object : MessageCallback {
        override fun onMessage(message: Message) {
          if (finished) return
          val raw = message.toString()
          if (raw.isNotEmpty()) producedNonEmpty = true
          val filtered = tokenFilter.feed(raw)
          val thought = message.channels["thought"]?.let { thoughtFilter.feed(it) }
          if (npuTextAcc != null) {
            npuTextAcc.append(filtered)
            if (hasRunawayRepetition(npuTextAcc)) {
              resultListener(filtered, false, thought)
              finished = true
              resultListener(tokenFilter.flush(), true, null)
              Log.i(TAG, "NPU loop guard: stopped runaway repetition at ${npuTextAcc.length} chars")
              thread { runCatching { conversation.cancelProcess() } }
              return
            }
          }
          resultListener(filtered, false, thought)
        }

        override fun onDone() {
          if (finished) return
          finished = true
          val remaining = tokenFilter.flush()
          resultListener(remaining, true, null)
          if (tokenFilter.strippedCount > 0) {
            Log.w(
              TAG,
              "Stripped ${tokenFilter.strippedCount} multimodal placeholder token(s) from ${model.name}'s reply — the bundle's vocab still contains them and the runtime cannot mask them at sampling time.",
            )
          }
          if (isNpu && !producedNonEmpty) {
            try {
              val newConv =
                instance.engine.createConversation(
                  ConversationConfig(
                    samplerConfig = instance.samplerConfig,
                    systemInstruction = instance.systemInstruction,
                    tools = instance.tools,
                  )
                )
              instance.conversation.close()
              instance.conversation = newConv
              Log.w(TAG, "NPU empty completion — rebuilt a fresh session so retries aren't wedged")
            } catch (e: Exception) {
              Log.w(TAG, "empty-recovery rebuild failed; continuing", e)
            }
          }
        }

        override fun onError(throwable: Throwable) {
          if (finished) return
          finished = true
          if (throwable is CancellationException) {
            Log.i(TAG, "The inference is cancelled.")
            resultListener(tokenFilter.flush(), true, null)
          } else {
            Log.e(TAG, "onError", throwable)
            onError("Error: ${throwable.message}")
          }
        }
      },
      extraContext ?: emptyMap(),
    )
  }

  private fun Bitmap.toPngByteArray(): ByteArray {
    val stream = ByteArrayOutputStream()
    this.compress(Bitmap.CompressFormat.PNG, 100, stream)
    return stream.toByteArray()
  }
}
