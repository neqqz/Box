package com.google.ai.edge.gallery.runtime

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import com.google.ai.edge.gallery.data.Accelerator
import com.google.ai.edge.gallery.data.ConfigKeys
import com.google.ai.edge.gallery.data.DEFAULT_TEMPERATURE
import com.google.ai.edge.gallery.data.DEFAULT_TOPK
import com.google.ai.edge.gallery.data.DEFAULT_TOPP
import com.google.ai.edge.gallery.data.Model
import com.google.ai.edge.gallery.engine.LlamaCppEngine
import com.google.ai.edge.gallery.ui.common.loadModelSystemPrompt
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.ToolProvider
import com.jegly.offlineLLM.smollm.SmolLM
import kotlinx.coroutines.CoroutineScope

private const val TAG = "BoxLlamaCppModelHelper"

/**
 * Box: LlmModelHelper implementation backed by llama.cpp for GGUF models.
 * Routes through the smollm JNI bridge.
 */
object LlamaCppModelHelper : LlmModelHelper {

    // Indexed by model name
    private val engines: MutableMap<String, LlamaCppEngine> = mutableMapOf()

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
        val topK = model.getIntConfigValue(key = ConfigKeys.TOPK, defaultValue = DEFAULT_TOPK)
        val topP = model.getFloatConfigValue(key = ConfigKeys.TOPP, defaultValue = DEFAULT_TOPP)
        val temperature = model.getFloatConfigValue(
            key = ConfigKeys.TEMPERATURE, defaultValue = DEFAULT_TEMPERATURE
        )
        val enableSpeculativeDecoding = model.getBooleanConfigValue(
            key = ConfigKeys.ENABLE_SPECULATIVE_DECODING, defaultValue = false
        )

        val prefs = context.getSharedPreferences("box_settings", Context.MODE_PRIVATE)
        val availableProcessors = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
        val configuredThreads = prefs.getInt("llama_num_threads", 0)
        val numThreads = if (configuredThreads <= 0) {
            (availableProcessors / 2).coerceIn(4, 8).coerceAtMost(availableProcessors)
        } else {
            configuredThreads.coerceAtMost(availableProcessors)
        }
        val configuredContextSize = prefs.getInt("llama_context_size", 0)
        val modelMaxTokens = model.getIntConfigValue(key = ConfigKeys.MAX_TOKENS, defaultValue = 0)
        val contextSize = when {
            modelMaxTokens > 0 && modelMaxTokens != model.llmMaxToken -> modelMaxTokens.toLong()
            configuredContextSize > 0 -> configuredContextSize.toLong()
            else -> null
        }
        val useMmap = prefs.getBoolean("llama_use_mmap", false)
        val useMlock = prefs.getBoolean("llama_use_mlock", false)
        val kvCacheQ8 = prefs.getBoolean("llama_kv_cache_q8", false)
        val restoreMemory = prefs.getBoolean("chat_restore_memory", true)
        val accelerator = model.getStringConfigValue(
            key = ConfigKeys.ACCELERATOR, defaultValue = Accelerator.CPU.label
        )
        val useNpu = accelerator == Accelerator.NPU.label
        val useGpu = accelerator == Accelerator.GPU.label
        val nGpuLayers = if (useGpu || useNpu) {
            prefs.getInt("llama_gpu_layers", 99)
        } else {
            0
        }

        val modelPath = model.getPath(context = context)
        val engine = LlamaCppEngine()
        engines[model.name] = engine
        applyVulkanEnvOverrides(context)
        if (useNpu) {
            val nativeDir = context.applicationInfo.nativeLibraryDir
            android.system.Os.setenv(
                "ADSP_LIBRARY_PATH",
                "$nativeDir;/vendor/dsp/cdsp;/system/lib/rfsa/adsp;/system/vendor/lib/rfsa/adsp;/dsp",
                true,
            )
            android.system.Os.setenv("GGML_HEXAGON_NDEV", "1", true)
        } else {
            android.system.Os.setenv("GGML_HEXAGON_NDEV", "0", true)
        }
        // Turnip is the default Vulkan driver for GPU runs; BOX_VK_DRIVER=system (vk_env.txt) switches back to Qualcomm's.
        if (useGpu && nGpuLayers > 0 && System.getenv("BOX_VK_DRIVER") != "system") {
            val driverError = setupTurnipDriver(context, engine)
            if (driverError != null) {
                engines.remove(model.name)
                onDone(driverError)
                return
            }
        }
        engine.loadBackends(context.applicationInfo.nativeLibraryDir, cpuOnly = nGpuLayers == 0)
        val gpuDevice = if (useGpu && nGpuLayers > 0) engine.getGpuDeviceInfo() else ""
        if (useGpu && nGpuLayers > 0 && gpuDevice.isBlank()) {
            engines.remove(model.name)
            onDone("Vulkan reported no GPU after driver initialization. Check the ggml and Turnip entries in logcat.")
            return
        }
        Log.d(
            TAG,
            "Initializing llama.cpp engine for: $modelPath " +
                "(threads=$numThreads/$availableProcessors, contextSize=${contextSize ?: "auto<=4096"}, " +
                "nGpuLayers=$nGpuLayers, gpuDevice='${gpuDevice.ifEmpty { "none" }}', mmap=$useMmap, mlock=$useMlock, q8kv=$kvCacheQ8)"
        )

        val params = SmolLM.InferenceParams(
            temperature = temperature,
            topP = topP,
            topK = topK,
            contextSize = contextSize,
            numThreads = numThreads,
            nThreadsBatch = availableProcessors,
            useMmap = useMmap,
            useMlock = useMlock,
            nGpuLayers = nGpuLayers,
            kvCacheQ8 = kvCacheQ8,
            enableSpeculativeDecoding = enableSpeculativeDecoding,
        )

        val savedSystemPrompt = loadModelSystemPrompt(context, model.name)
        engine.loadModel(
            modelPath = modelPath,
            params = params,
            systemPrompt = savedSystemPrompt,
            prewarm = restoreMemory,
            onSuccess = {
                // Store a marker so the ViewModel knows the model is ready
                model.instance = engine
                onDone("")
            },
            onError = { e ->
                Log.e(TAG, "Failed to load GGUF model", e)
                onDone(e.message ?: "Failed to load GGUF model")
            }
        )
    }

    override fun resetConversation(
        model: Model,
        supportImage: Boolean,
        supportAudio: Boolean,
        systemInstruction: Contents?,
        tools: List<ToolProvider>,
        enableConversationConstrainedDecoding: Boolean,
    ) {
        val engine = engines[model.name] ?: return
        val modelPath = engine.lastModelPath ?: return

        Log.d(TAG, "Resetting conversation for ${model.name} (keeping model loaded)")

        engine.resetConversation(
            modelPath = modelPath,
            params = engine.lastLoadParams ?: SmolLM.InferenceParams(),
            systemPrompt = engine.lastSystemPrompt,
            onSuccess = {
                // Update model instance reference
                model.instance = engine
                Log.d(TAG, "Conversation reset complete for ${model.name}")
            },
            onError = { e ->
                Log.e(TAG, "Failed to reset conversation for ${model.name}", e)
            },
        )
    }

    override fun cleanUp(model: Model, onDone: () -> Unit) {
        val engine = engines.remove(model.name)
        engine?.unloadModel()
        model.instance = null
        onDone()
        Log.d(TAG, "Clean up done for ${model.name}")
    }

    override fun stopResponse(model: Model) {
        val engine = engines[model.name]
        engine?.stopGeneration()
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
        val engine = engines[model.name]
        if (engine == null || !engine.isModelLoaded.get()) {
            onError("llama.cpp engine not initialized for ${model.name}")
            return
        }

        // Note: llama.cpp text-only — images/audio not supported in this path
        if (images.isNotEmpty()) {
            Log.w(TAG, "Image input not supported with llama.cpp engine, ignoring ${images.size} images")
        }

        engine.generateResponse(
            query = input,
            thinking = if (com.google.ai.edge.gallery.data.supportsQwenThinking(model.downloadFileName))
                extraContext?.get("enable_thinking") == "true" else null,
            onThinking = { resultListener("", false, it) },
            onToken = { partialResponse ->
                resultListener(partialResponse, false, null)
            },
            onComplete = { result ->
                // Send the final delta (empty string) with done=true
                resultListener("", true, null)
            },
            onCancelled = {
                resultListener("", true, null)
            },
            onError = { e ->
                Log.e(TAG, "Inference error", e)
                onError(e.message ?: "Inference error")
            }
        )
    }
}

// Debug aid: KEY=VALUE lines in <external files dir>/vk_env.txt (e.g. GGML_VK_DISABLE_MMVQ=1) are set before
// ggml-vulkan initialises; they override the native defaults. Takes effect after an app restart.
private fun applyVulkanEnvOverrides(context: Context) {
    try {
        val f = java.io.File(context.getExternalFilesDir(null), "vk_env.txt")
        Log.w("VkEnv", "looking for ${f.absolutePath} exists=${f.exists()}")
        if (!f.exists()) return
        f.readLines().map { it.trim() }.filter { it.contains('=') && !it.startsWith("#") }.forEach {
            val (k, v) = it.split('=', limit = 2)
            android.system.Os.setenv(k.trim(), v.trim(), true)
            Log.w("VkEnv", "set ${k.trim()}=${v.trim()}")
        }
    } catch (e: Exception) {
        Log.w("VkEnv", "vk_env.txt ignored: $e")
    }
}

private const val TURNIP_SO = "libvulkan_freedreno.so"

// The native Vulkan dispatcher persists across model switches in this process.
private var turnipReady = false

// Copies the bundled Turnip build into the app's private files dir and loads it through libadrenotools.
// Report driver setup failures before probing Vulkan.
@Synchronized
private fun setupTurnipDriver(context: Context, engine: LlamaCppEngine): String? {
    if (turnipReady) return null
    return try {
        val dir = java.io.File(context.filesDir, "turnip").apply { mkdirs() }
        val out = java.io.File(dir, TURNIP_SO)
        context.assets.open("turnip/$TURNIP_SO").use { input ->
            val tmp = java.io.File.createTempFile("turnip-", ".so", dir)
            try {
                tmp.outputStream().use { input.copyTo(it) }
                check(tmp.setReadOnly()) { "Cannot mark Turnip library read-only" }
                android.system.Os.rename(tmp.absolutePath, out.absolutePath)
            } finally {
                tmp.delete()
            }
        }
        val error = engine.useCustomVulkanDriver(context.applicationInfo.nativeLibraryDir, dir.absolutePath + "/", TURNIP_SO)
        if (error.isEmpty()) {
            turnipReady = true
            Log.i("Turnip", "Loader ready for ${out.absolutePath}. See ggml_vulkan for the active driver.")
            null
        } else "Turnip initialization failed: $error"
    } catch (e: Exception) {
        Log.e("Turnip", "Driver setup failed", e)
        "Turnip setup failed: ${e.message ?: e.javaClass.simpleName}"
    }
}
