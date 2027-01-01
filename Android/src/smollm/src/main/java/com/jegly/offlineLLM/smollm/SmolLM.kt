package com.jegly.offlineLLM.smollm

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withContext

class SmolLM {
    companion object {
        private const val TAG = "SmolLM"

        init {
            System.loadLibrary("smollm")
        }
    }

    private var nativePtr = 0L

    data class InferenceParams(
        val minP: Float = 0.1f,
        val temperature: Float = 0.7f,
        val topP: Float = 0.9f,
        val topK: Int = 40,
        val repeatPenalty: Float = 1.1f,
        val storeChats: Boolean = true,
        val contextSize: Long? = null,
        val chatTemplate: String? = null,
        val numThreads: Int = 4,
        val nThreadsBatch: Int = 4,
        val useMmap: Boolean = false,
        val useMlock: Boolean = false,
        val nGpuLayers: Int = 0,
        val kvCacheQ8: Boolean = false,
        val enableSpeculativeDecoding: Boolean = false,
    )

    object DefaultParams {
        const val CONTEXT_SIZE: Long = 2048L
        const val MAX_AUTO_CONTEXT_SIZE: Long = 4096L
        const val CHAT_TEMPLATE: String =
            "{% for message in messages %}{% if loop.first and messages[0]['role'] != 'system' %}{{ '<|im_start|>system You are a helpful AI assistant.<|im_end|> ' }}{% endif %}{{'<|im_start|>' + message['role'] + ' ' + message['content'] + '<|im_end|>' + ' '}}{% endfor %}{% if add_generation_prompt %}{{ '<|im_start|>assistant ' }}{% endif %}"
    }

    suspend fun load(modelPath: String, params: InferenceParams = InferenceParams()) =
        withContext(Dispatchers.IO) {
            val ggufReader = GGUFReader()
            ggufReader.load(modelPath)
            val modelContextSize = ggufReader.getContextSize() ?: DefaultParams.CONTEXT_SIZE
            val autoContextSize = modelContextSize.coerceAtMost(DefaultParams.MAX_AUTO_CONTEXT_SIZE)
            val modelChatTemplate = ggufReader.getChatTemplate() ?: DefaultParams.CHAT_TEMPLATE
            nativePtr = loadModel(
                modelPath,
                params.minP,
                params.temperature,
                params.topP,
                params.topK,
                params.repeatPenalty,
                params.storeChats,
                params.contextSize ?: autoContextSize,
                params.chatTemplate ?: modelChatTemplate,
                params.numThreads,
                params.useMmap,
                params.useMlock,
                params.nGpuLayers,
                params.nThreadsBatch,
                params.kvCacheQ8,
                params.enableSpeculativeDecoding,
            )
        }

    /** Returns "" on success, otherwise why the custom driver could not be loaded. */
    fun useCustomVulkanDriver(hookLibDir: String, driverDir: String, driverName: String): String =
        try {
            setupCustomVulkanDriver(hookLibDir, driverDir, driverName)
        } catch (t: Throwable) {
            "setupCustomVulkanDriver failed: $t"
        }

    fun loadBackends(nativeLibDir: String, cpuOnly: Boolean) {
        initBackends(nativeLibDir, cpuOnly)
    }

    fun getGpuDeviceInfo(): String =
        try {
            getGpuDeviceName()
        } catch (_: Throwable) {
            ""
        }

    @Synchronized
    fun prewarmHistory() {
        verifyHandle()
        prewarmHistory(nativePtr)
    }

    /**
     * Generic method to add a message with a specific role.
     * Essential for models like Gemma that use "model" instead of "assistant".
     */
    @Synchronized
    fun addChatMessage(role: String, message: String) {
        verifyHandle()
        addChatMessage(nativePtr, message, role)
    }

    fun addUserMessage(message: String) {
        addChatMessage("user", message)
    }

    fun addSystemPrompt(prompt: String) {
        addChatMessage("system", prompt)
    }

    fun addAssistantMessage(message: String) {
        addChatMessage("assistant", message)
    }

    @Synchronized
    fun getResponseGenerationSpeed(): Float {
        verifyHandle()
        return getResponseGenerationSpeed(nativePtr)
    }

    @Synchronized
    fun getContextLengthUsed(): Int {
        verifyHandle()
        return getContextSizeUsed(nativePtr)
    }

    fun getResponseAsFlow(query: String, thinking: Boolean? = null): Flow<String> = flow {
        val handle = synchronized(this@SmolLM) {
            verifyHandle()
            startCompletion(nativePtr, query, when (thinking) {
                true -> 1
                false -> 0
                null -> -1
            })
            nativePtr
        }
        try {
            if (thinking == true) emit("<think>")
            while (true) {
                val piece = synchronized(this@SmolLM) {
                    check(nativePtr == handle) { "Model was released" }
                    completionLoop(handle)
                }
                if (piece == "[EOG]") break
                emit(piece)
            }
        } finally {
            synchronized(this@SmolLM) {
                if (nativePtr == handle) stopCompletion(handle)
            }
        }
    }

    @Synchronized
    fun getResponse(query: String): String {
        verifyHandle()
        startCompletion(nativePtr, query, -1)
        var piece = completionLoop(nativePtr)
        var response = ""
        while (piece != "[EOG]") {
            response += piece
            piece = completionLoop(nativePtr)
        }
        stopCompletion(nativePtr)
        return response
    }

    @Synchronized
    fun benchModel(pp: Int, tg: Int, pl: Int, nr: Int): String {
        verifyHandle()
        return benchModel(nativePtr, pp, tg, pl, nr)
    }

    @Synchronized
    fun close() {
        if (nativePtr != 0L) {
            close(nativePtr)
            nativePtr = 0L
        }
    }

    @Synchronized
    fun resetConversation() {
        verifyHandle()
        resetConversation(nativePtr)
    }

    fun isLoaded(): Boolean = nativePtr != 0L

    private fun verifyHandle() {
        check(nativePtr != 0L) { "Model is not loaded. Call SmolLM.load() first." }
    }

    private external fun initBackends(nativeLibDir: String, cpuOnly: Boolean)
    private external fun setupCustomVulkanDriver(hookLibDir: String, driverDir: String, driverName: String): String
    private external fun getGpuDeviceName(): String
    private external fun loadModel(
        modelPath: String, minP: Float, temperature: Float, topP: Float, topK: Int,
        repeatPenalty: Float, storeChats: Boolean, contextSize: Long, chatTemplate: String,
        nThreads: Int, useMmap: Boolean, useMlock: Boolean, nGpuLayers: Int, nThreadsBatch: Int,
        kvCacheQ8: Boolean, enableSpeculativeDecoding: Boolean
    ): Long

    private external fun addChatMessage(modelPtr: Long, message: String, role: String)
    private external fun prewarmHistory(modelPtr: Long)
    private external fun getResponseGenerationSpeed(modelPtr: Long): Float
    private external fun getContextSizeUsed(modelPtr: Long): Int
    private external fun close(modelPtr: Long)
    private external fun startCompletion(modelPtr: Long, prompt: String, thinking: Int)
    private external fun completionLoop(modelPtr: Long): String
    private external fun stopCompletion(modelPtr: Long)
    private external fun resetConversation(modelPtr: Long)
    private external fun benchModel(modelPtr: Long, pp: Int, tg: Int, pl: Int, nr: Int): String
}
