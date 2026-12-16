#include <cstdlib>
#include <cstring>
#include <string>
#include "LLMInference.h"
#include <jni.h>
#include <android/log.h>
#include <pthread.h>
#include <unistd.h>
#include <dlfcn.h>
#include <adrenotools/driver.h>

// ggml-vulkan reports pipeline failures only via stderr (std::cerr), which Android drops.
// Pipe fd 2 into logcat (tag "ggml") so driver errors are visible.
static void* stderrToLogcat(void* arg) {
    int fd = (int)(intptr_t)arg;
    char buf[1024];
    ssize_t n;
    while ((n = read(fd, buf, sizeof(buf) - 1)) > 0) {
        buf[n] = 0;
        __android_log_write(ANDROID_LOG_WARN, "ggml", buf);
    }
    return nullptr;
}

static void redirectStderrOnce() {
    static bool done = false;
    if (done) return;
    done = true;
    int fds[2];
    if (pipe(fds) != 0) return;
    setvbuf(stderr, nullptr, _IONBF, 0);
    dup2(fds[1], STDERR_FILENO);
    close(fds[1]);
    pthread_t t;
    if (pthread_create(&t, nullptr, stderrToLogcat, (void*)(intptr_t)fds[0]) == 0) pthread_detach(t);
}

// Loads a custom Vulkan driver (e.g. Turnip) and hands its vkGetInstanceProcAddr to ggml-vulkan.
// Returns "" on success, otherwise a short error description. Must run before initBackends.
extern "C" JNIEXPORT jstring JNICALL
Java_com_jegly_offlineLLM_smollm_SmolLM_setupCustomVulkanDriver(JNIEnv* env, jobject thiz, jstring hookDir,
                                                                jstring driverDir, jstring driverName) {
    const char* hook = env->GetStringUTFChars(hookDir, nullptr);
    const char* dir = env->GetStringUTFChars(driverDir, nullptr);
    const char* name = env->GetStringUTFChars(driverName, nullptr);
    std::string err;
    void* handle = adrenotools_open_libvulkan(RTLD_NOW, ADRENOTOOLS_DRIVER_CUSTOM, nullptr, hook, dir, name,
                                              nullptr, nullptr);
    if (handle == nullptr) {
        err = "adrenotools_open_libvulkan returned null";
    } else {
        void* gipa = dlsym(handle, "vkGetInstanceProcAddr");
        if (gipa == nullptr) {
            err = "vkGetInstanceProcAddr not found in custom libvulkan";
        } else {
            char buf[32];
            snprintf(buf, sizeof(buf), "%llx", (unsigned long long)(uintptr_t)gipa);
            setenv("GGML_VK_PROC_ADDR", buf, 1);
        }
    }
    env->ReleaseStringUTFChars(hookDir, hook);
    env->ReleaseStringUTFChars(driverDir, dir);
    env->ReleaseStringUTFChars(driverName, name);
    return env->NewStringUTF(err.c_str());
}

extern "C" JNIEXPORT void JNICALL
Java_com_jegly_offlineLLM_smollm_SmolLM_initBackends(JNIEnv* env, jobject thiz, jstring nativeLibDir) {
    // RMS_NORM_MUL_ROPE fusion gives NaN/garbage on Adreno 710 (test-backend-ops); the other shader bugs are patched in ggml.
    // Anything else can be switched via files/vk_env.txt (KEY=VALUE per line).
    // Only for the Qualcomm driver: with Turnip loaded (GGML_VK_PROC_ADDR set) fusion stays on.
    if (getenv("GGML_VK_PROC_ADDR") == nullptr) setenv("GGML_VK_DISABLE_FUSION", "1", 0);
    redirectStderrOnce();
    if (nativeLibDir == nullptr) {
        ggml_backend_load_all();
        return;
    }
    const char* dirCstr = env->GetStringUTFChars(nativeLibDir, nullptr);
    if (dirCstr != nullptr) {
        std::string dir(dirCstr);
        env->ReleaseStringUTFChars(nativeLibDir, dirCstr);

        static bool baseBackendsLoaded = false;
        if (!baseBackendsLoaded) {
            baseBackendsLoaded = true;
            ggml_backend_load((dir + "/libggml-cpu.so").c_str());
            ggml_backend_load((dir + "/libggml-vulkan.so").c_str());
        }

        const char* preferBackend = getenv("BOX_PREFER_BACKEND");
        static bool hexagonBackendLoaded = false;
        if (preferBackend != nullptr && strcmp(preferBackend, "HTP") == 0 && !hexagonBackendLoaded) {
            hexagonBackendLoaded = true;
            ggml_backend_load((dir + "/libggml-hexagon.so").c_str());
        }
    }
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_jegly_offlineLLM_smollm_SmolLM_getGpuDeviceName(JNIEnv* env, jobject thiz) {
    ggml_backend_dev_t dev = nullptr;
    for (size_t i = 0; i < ggml_backend_dev_count(); ++i) {
        ggml_backend_dev_t candidate = ggml_backend_dev_get(i);
        if (candidate == nullptr) continue;
        auto type = ggml_backend_dev_type(candidate);
        if (type == GGML_BACKEND_DEVICE_TYPE_GPU) {
            dev = candidate;
            break;
        }
        if (type == GGML_BACKEND_DEVICE_TYPE_IGPU && dev == nullptr) {
            dev = candidate;
        }
    }
    if (dev != nullptr) {
        const char* desc = ggml_backend_dev_description(dev);
        if (desc != nullptr && desc[0] != '\0') {
            return env->NewStringUTF(desc);
        }
        const char* name = ggml_backend_dev_name(dev);
        if (name != nullptr) {
            return env->NewStringUTF(name);
        }
    }
    return env->NewStringUTF("");
}

extern "C" JNIEXPORT jlong JNICALL
Java_com_jegly_offlineLLM_smollm_SmolLM_loadModel(JNIEnv* env, jobject thiz, jstring modelPath, jfloat minP,
                                            jfloat temperature, jfloat topP, jint topK, jfloat repeatPenalty,
                                            jboolean storeChats, jlong contextSize,
                                            jstring chatTemplate, jint nThreads, jboolean useMmap, jboolean useMlock,
                                            jint nGpuLayers, jint nThreadsBatch, jboolean kvCacheQ8,
                                            jboolean enableSpeculativeDecoding) {
    jboolean    isCopy           = true;
    const char* modelPathCstr    = env->GetStringUTFChars(modelPath, &isCopy);
    auto*       llmInference     = new LLMInference();
    const char* chatTemplateCstr = env->GetStringUTFChars(chatTemplate, &isCopy);

    try {
        llmInference->loadModel(modelPathCstr, minP, temperature, topP, topK, repeatPenalty,
                                storeChats, contextSize, chatTemplateCstr, nThreads, useMmap, useMlock,
                                nGpuLayers, nThreadsBatch, kvCacheQ8, enableSpeculativeDecoding);
    } catch (std::exception& error) {
        env->ReleaseStringUTFChars(modelPath, modelPathCstr);
        env->ReleaseStringUTFChars(chatTemplate, chatTemplateCstr);
        delete llmInference;
        env->ThrowNew(env->FindClass("java/lang/IllegalStateException"), error.what());
        return 0;
    }

    env->ReleaseStringUTFChars(modelPath, modelPathCstr);
    env->ReleaseStringUTFChars(chatTemplate, chatTemplateCstr);
    return reinterpret_cast<jlong>(llmInference);
}

extern "C" JNIEXPORT void JNICALL
Java_com_jegly_offlineLLM_smollm_SmolLM_addChatMessage(JNIEnv* env, jobject thiz, jlong modelPtr, jstring message,
                                                 jstring role) {
    jboolean    isCopy       = true;
    const char* messageCstr  = env->GetStringUTFChars(message, &isCopy);
    const char* roleCstr     = env->GetStringUTFChars(role, &isCopy);
    auto*       llmInference = reinterpret_cast<LLMInference*>(modelPtr);
    llmInference->addChatMessage(messageCstr, roleCstr);
    env->ReleaseStringUTFChars(message, messageCstr);
    env->ReleaseStringUTFChars(role, roleCstr);
}

extern "C" JNIEXPORT jfloat JNICALL
Java_com_jegly_offlineLLM_smollm_SmolLM_getResponseGenerationSpeed(JNIEnv* env, jobject thiz, jlong modelPtr) {
    auto* llmInference = reinterpret_cast<LLMInference*>(modelPtr);
    return llmInference->getResponseGenerationTime();
}

extern "C" JNIEXPORT jint JNICALL
Java_com_jegly_offlineLLM_smollm_SmolLM_getContextSizeUsed(JNIEnv* env, jobject thiz, jlong modelPtr) {
    auto* llmInference = reinterpret_cast<LLMInference*>(modelPtr);
    return llmInference->getContextSizeUsed();
}

extern "C" JNIEXPORT void JNICALL
Java_com_jegly_offlineLLM_smollm_SmolLM_close(JNIEnv* env, jobject thiz, jlong modelPtr) {
    auto* llmInference = reinterpret_cast<LLMInference*>(modelPtr);
    delete llmInference;
}

extern "C" JNIEXPORT void JNICALL
Java_com_jegly_offlineLLM_smollm_SmolLM_startCompletion(JNIEnv* env, jobject thiz, jlong modelPtr, jstring prompt) {
    jboolean    isCopy       = true;
    const char* promptCstr   = env->GetStringUTFChars(prompt, &isCopy);
    auto*       llmInference = reinterpret_cast<LLMInference*>(modelPtr);
    try {
        llmInference->startCompletion(promptCstr);
    } catch (std::exception& error) {
        env->ReleaseStringUTFChars(prompt, promptCstr);
        env->ThrowNew(env->FindClass("java/lang/IllegalStateException"), error.what());
        return;
    }
    env->ReleaseStringUTFChars(prompt, promptCstr);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_jegly_offlineLLM_smollm_SmolLM_completionLoop(JNIEnv* env, jobject thiz, jlong modelPtr) {
    auto* llmInference = reinterpret_cast<LLMInference*>(modelPtr);
    try {
        std::string response = llmInference->completionLoop();
        return env->NewStringUTF(response.c_str());
    } catch (std::exception& error) {
        env->ThrowNew(env->FindClass("java/lang/IllegalStateException"), error.what());
        return nullptr;
    }
}

extern "C" JNIEXPORT void JNICALL
Java_com_jegly_offlineLLM_smollm_SmolLM_stopCompletion(JNIEnv* env, jobject thiz, jlong modelPtr) {
    auto* llmInference = reinterpret_cast<LLMInference*>(modelPtr);
    llmInference->stopCompletion();
}

extern "C" JNIEXPORT void JNICALL
Java_com_jegly_offlineLLM_smollm_SmolLM_prewarmHistory(JNIEnv* env, jobject thiz, jlong modelPtr) {
    auto* llmInference = reinterpret_cast<LLMInference*>(modelPtr);
    if (llmInference != nullptr) {
        llmInference->prewarmHistory();
    }
}

extern "C" JNIEXPORT void JNICALL
Java_com_jegly_offlineLLM_smollm_SmolLM_resetConversation(JNIEnv* env, jobject thiz, jlong modelPtr) {
    auto* llmInference = reinterpret_cast<LLMInference*>(modelPtr);
    if (llmInference != nullptr) {
        llmInference->resetConversation();
    }
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_jegly_offlineLLM_smollm_SmolLM_benchModel(JNIEnv* env, jobject /*unused*/, jlong modelPtr, jint pp, jint tg, jint pl,
                                             jint nr) {
    auto*       llmInference = reinterpret_cast<LLMInference*>(modelPtr);
    std::string result       = llmInference->benchModel(pp, tg, pl, nr);
    return env->NewStringUTF(result.c_str());
}
