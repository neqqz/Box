package com.google.ai.edge.gallery.engine

import com.jegly.offlineLLM.smollm.SmolLM
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock
import kotlin.time.measureTime

/**
 * Box: llama.cpp inference engine wrapper.
 * Provides the same lifecycle (load → generate → unload) as LiteRT
 * but backed by llama.cpp via the smollm JNI module.
 */
class LlamaCppEngine {

    private var instance = SmolLM()
    private val stateLock = ReentrantLock()

    // Track load params for resetConversation
    var lastLoadParams: SmolLM.InferenceParams? = null
        private set
    var lastModelPath: String? = null
        private set
    var lastSystemPrompt: String = ""
        private set

    @Volatile
    private var generationJob: Job? = null

    @Volatile
    private var loadJob: Job? = null

    @Volatile
    private var resetJob: Job? = null

    val isModelLoaded = AtomicBoolean(false)

    @Volatile
    var isGenerating = false
        private set

    @Volatile
    var lastTokensPerSecond: Float = -1f
        private set

    data class GenerationResult(
        val response: String,
        val tokensPerSecond: Float,
        val durationSeconds: Int,
        val contextLengthUsed: Int,
    )

    fun loadBackends(nativeLibDir: String) {
        instance.loadBackends(nativeLibDir)
    }

    fun useCustomVulkanDriver(hookLibDir: String, driverDir: String, driverName: String): String =
        instance.useCustomVulkanDriver(hookLibDir, driverDir, driverName)

    fun getGpuDeviceInfo(): String = instance.getGpuDeviceInfo()

    fun loadModel(
        modelPath: String,
        params: SmolLM.InferenceParams = SmolLM.InferenceParams(),
        systemPrompt: String = "",
        conversationHistory: List<Pair<String, String>> = emptyList(),
        prewarm: Boolean = true,
        onSuccess: () -> Unit,
        onError: (Exception) -> Unit,
    ) {
        // Track for resetConversation
        lastLoadParams = params
        lastModelPath = modelPath
        lastSystemPrompt = systemPrompt

        stateLock.withLock {
            loadJob?.cancel()

            loadJob = CoroutineScope(Dispatchers.Default).launch {
                try {
                    instance.load(modelPath, params)

                    if (systemPrompt.isNotBlank()) {
                        instance.addSystemPrompt(systemPrompt)
                    }

                    for ((role, content) in conversationHistory) {
                        instance.addChatMessage(role, content)
                    }

                    if (systemPrompt.isNotBlank() || (prewarm && conversationHistory.isNotEmpty())) {
                        instance.prewarmHistory()
                    }

                    withContext(Dispatchers.Main) {
                        isModelLoaded.set(true)
                        onSuccess()
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    withContext(Dispatchers.Main) {
                        onError(e)
                    }
                }
            }
        }
    }

    fun unloadModel() {
        stateLock.withLock {
            generationJob?.cancel()
            resetJob?.cancel()
            loadJob?.cancel()
            isModelLoaded.set(false)
            isGenerating = false
            try {
                instance.close()
            } catch (_: Exception) {}
        }
    }

    /**
     * Box: Reset conversation while keeping the model loaded.
     * Closes the current llama.cpp context and re-opens with the same params.
     * This clears the KV cache and chat history without reloading weights from disk.
     */
    fun resetConversation(
        modelPath: String,
        params: SmolLM.InferenceParams = lastLoadParams ?: SmolLM.InferenceParams(),
        systemPrompt: String = "",
        onSuccess: () -> Unit = {},
        onError: (Exception) -> Unit = {},
    ) {
        stateLock.withLock {
            val previousGeneration = generationJob
            val previousReset = resetJob
            previousGeneration?.cancel()
            isGenerating = false

            resetJob = CoroutineScope(Dispatchers.Default).launch {
                try {
                    previousGeneration?.join()
                    previousReset?.join()
                    if (instance.isLoaded()) {
                        instance.resetConversation()
                    } else {
                        instance = SmolLM()
                        instance.load(modelPath, params)
                    }

                    if (systemPrompt.isNotBlank()) {
                        instance.addSystemPrompt(systemPrompt)
                        instance.prewarmHistory()
                    }

                    isModelLoaded.set(true)
                    withContext(Dispatchers.Main) { onSuccess() }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    isModelLoaded.set(false)
                    withContext(Dispatchers.Main) { onError(e) }
                }
            }
        }
    }

    fun generateResponse(
        query: String,
        onToken: (String) -> Unit,
        onComplete: (GenerationResult) -> Unit,
        onCancelled: () -> Unit,
        onError: (Exception) -> Unit,
    ) {
        stateLock.withLock {
            if (!isModelLoaded.get()) {
                onError(IllegalStateException("Model not loaded"))
                return
            }

            val previousGeneration = generationJob
            val pendingReset = resetJob
            previousGeneration?.cancel()
            generationJob = CoroutineScope(Dispatchers.Default).launch {
                try {
                    previousGeneration?.join()
                    pendingReset?.join()
                    isGenerating = true
                    lastTokensPerSecond = -1f
                    val output = LlamaOutput()
                    var lastUpdate = 0L
                    val started = System.nanoTime()
                    suspend fun publish() {
                        val delta = output.delta()
                        if (delta.isEmpty()) return
                        if (lastUpdate == 0L) {
                            android.util.Log.d("LlamaCppEngine", "First visible text: ${(System.nanoTime() - started) / 1_000_000} ms")
                        }
                        lastUpdate = System.nanoTime()
                        withContext(Dispatchers.Main) { onToken(delta) }
                    }
                    val duration = measureTime {
                        instance.getResponseAsFlow(query)
                            .takeWhile { piece ->
                                output.append(piece)
                                !output.stopped
                            }
                            .collect {
                                // Deliver the first visible text immediately. Coalesce only fast bursts.
                                if (lastUpdate == 0L || System.nanoTime() - lastUpdate >= 32_000_000L) publish()
                            }
                        output.finish()
                        publish()
                    }
                    val finalResponse = output.response().ifBlank { "(No visible content produced)" }

                    val tps = instance.getResponseGenerationSpeed()
                    lastTokensPerSecond = tps

                    withContext(Dispatchers.Main) {
                        isGenerating = false
                        onComplete(
                            GenerationResult(
                                response = finalResponse,
                                tokensPerSecond = tps,
                                durationSeconds = duration.inWholeSeconds.toInt(),
                                contextLengthUsed = instance.getContextLengthUsed(),
                            )
                        )
                    }
                } catch (e: CancellationException) {
                    isGenerating = false
                    withContext(Dispatchers.Main) { onCancelled() }
                } catch (e: Exception) {
                    isGenerating = false
                    withContext(Dispatchers.Main) { onError(e) }
                }
            }
        }
    }

    fun stopGeneration() {
        stateLock.withLock {
            generationJob?.cancel()
            isGenerating = false
        }
    }

    fun benchModel(pp: Int = 512, tg: Int = 128, pl: Int = 1, nr: Int = 3): String {
        return if (isModelLoaded.get()) {
            instance.benchModel(pp, tg, pl, nr)
        } else {
            "Model not loaded"
        }
    }

    fun isReady(): Boolean = isModelLoaded.get() && !isGenerating
}
