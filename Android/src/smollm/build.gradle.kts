plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.google.ai.edge.gallery.smollm"
    compileSdk = 36
    ndkVersion = "27.2.12479018"

    defaultConfig {
        minSdk = 33
        ndk {
            abiFilters += listOf("arm64-v8a")
        }
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        consumerProguardFiles("consumer-rules.pro")
        externalNativeBuild {
            cmake {
                cppFlags += listOf()
                arguments += listOf("-DANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES=ON")
                arguments += "-DCMAKE_BUILD_TYPE=Release"
                arguments += "-DBUILD_SHARED_LIBS=ON"
                arguments += "-DLLAMA_BUILD_COMMON=ON"
                arguments += "-DLLAMA_OPENSSL=OFF"
                arguments += "-DGGML_LLAMAFILE=OFF"
                val vulkanHeadersDir = System.getenv("VULKAN_HEADERS_DIR")
                val spirvHeadersDir = System.getenv("SPIRV_HEADERS_DIR")
                if (!spirvHeadersDir.isNullOrBlank()) {
                    cppFlags += "-isystem$spirvHeadersDir/include"
                }
                if (!vulkanHeadersDir.isNullOrBlank()) {
                    arguments += "-DGGML_VULKAN=ON"
                    arguments += "-DVulkan_INCLUDE_DIR=$vulkanHeadersDir/include"
                    // Match APK 3.5.8: these shader variants were stripped at build time.
                    arguments += "-DGGML_VULKAN_COOPMAT_GLSLC_SUPPORT=OFF"
                    arguments += "-DGGML_VULKAN_COOPMAT2_GLSLC_SUPPORT=OFF"
                    arguments += "-DGGML_VULKAN_INTEGER_DOT_GLSLC_SUPPORT=OFF"
                    val hostTag = when {
                        System.getProperty("os.name").lowercase().contains("mac") -> "darwin-x86_64"
                        System.getProperty("os.name").lowercase().contains("win") -> "windows-x86_64"
                        else -> "linux-x86_64"
                    }
                    val glslcName = if (hostTag.startsWith("win")) "glslc.exe" else "glslc"
                    val androidHome = System.getenv("ANDROID_HOME") ?: System.getenv("ANDROID_SDK_ROOT")
                    if (!androidHome.isNullOrBlank()) {
                        val ndkGlslc = file("$androidHome/ndk/27.2.12479018/shader-tools/$hostTag/$glslcName")
                        if (ndkGlslc.exists()) {
                            arguments += "-DVulkan_GLSLC_EXECUTABLE=${ndkGlslc.absolutePath}"
                        }
                    }
                } else {
                    arguments += "-DGGML_VULKAN=OFF"
                }
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_11)
    }
}

dependencies {
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.11.0")
}
