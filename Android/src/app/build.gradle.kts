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

import java.util.Properties

plugins {
  alias(libs.plugins.android.application)
  // Note: set apply to true to enable google-services (requires google-services.json).
  alias(libs.plugins.google.services) apply false
  alias(libs.plugins.kotlin.android)
  alias(libs.plugins.kotlin.compose)
  alias(libs.plugins.kotlin.serialization)
  alias(libs.plugins.protobuf)
  alias(libs.plugins.hilt.application)
  alias(libs.plugins.oss.licenses)
  alias(libs.plugins.ksp)
  kotlin("kapt")
}

android {
  // libadrenotools reopens its hooks by filename in a separate linker namespace.
  packaging.jniLibs.useLegacyPackaging = true
  namespace = "com.google.ai.edge.gallery"
  ndkVersion = "27.2.12479018"
  compileSdk {
    version = release(37) { minorApiLevel = 2 }
  }

  defaultConfig {
    applicationId = "com.box.gallery"
    minSdk = 33
    targetSdk = 37
    versionCode = 52
    versionName = "3.5.8"

    buildConfigField("String", "BUILD_VARIANT", "\"custom-rom-support\"")
    buildConfigField("String", "PUBLIC_VERSION", "\"3.5.8\"")

    // Needed for HuggingFace auth workflows.
    // Use the scheme of the "Redirect URLs" in HuggingFace app.
    manifestPlaceholders["appAuthRedirectScheme"] =
        "REPLACE_WITH_YOUR_REDIRECT_SCHEME_IN_HUGGINGFACE_APP"
    // No applicationName placeholder needed - AndroidManifest.xml directly references the class

    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    ndk {
      abiFilters += listOf("arm64-v8a")
    }
  }

  val releaseKeystoreFile = file("release.keystore")
  val localProps = Properties().apply {
    val lpFile = rootProject.file("local.properties")
    if (lpFile.exists()) {
      lpFile.inputStream().use { load(it) }
    }
  }
  val hasReleaseSigning =
    releaseKeystoreFile.exists() &&
      localProps.getProperty("KEYSTORE_PASS") != null &&
      localProps.getProperty("ALIAS_NAME") != null &&
      localProps.getProperty("ALIAS_PASS") != null

  signingConfigs {
    if (hasReleaseSigning) {
      create("release") {
        storeFile = releaseKeystoreFile
        storePassword = localProps.getProperty("KEYSTORE_PASS")
        keyAlias = localProps.getProperty("ALIAS_NAME")
        keyPassword = localProps.getProperty("ALIAS_PASS")
      }
    }
  }

  buildTypes {
    release {
      isMinifyEnabled = true
      isShrinkResources = true
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
      signingConfig =
        if (hasReleaseSigning) signingConfigs.getByName("release")
        else signingConfigs.getByName("debug")
    }
  }
  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_11
    targetCompatibility = JavaVersion.VERSION_11
  }
  buildFeatures {
    compose = true
    buildConfig = true
  }
}

kotlin {
  compilerOptions {
    jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_11)
  }
}

dependencies {
  implementation("org.jsoup:jsoup:1.18.3")
  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.activity.compose)
  implementation(platform(libs.androidx.compose.bom))
  implementation(libs.androidx.ui)
  implementation(libs.androidx.ui.graphics)
  implementation(libs.androidx.ui.tooling.preview)
  implementation(libs.androidx.material3)
  implementation(libs.androidx.compose.navigation)
  implementation(libs.kotlinx.serialization.json)
  implementation(libs.kotlin.reflect)
  implementation(libs.material.icon.extended)
  implementation(libs.androidx.work.runtime)
  implementation(libs.androidx.datastore)
  implementation(libs.com.google.code.gson)
  implementation(libs.androidx.lifecycle.process)
  implementation(libs.androidx.security.crypto)
  implementation(libs.androidx.webkit)
  implementation(libs.litertlm)
  implementation(libs.commonmark)
  implementation(libs.richtext)
  implementation(libs.tflite)
  implementation(libs.tensorflowGpu)
  implementation(libs.tensorflowGpuApi)
  implementation(libs.camerax.core)
  implementation(libs.camerax.camera2)
  implementation(libs.camerax.lifecycle)
  implementation(libs.camerax.view)
  implementation(libs.openid.appauth)
  implementation(libs.androidx.splashscreen)
  implementation(libs.protobuf.javalite)
  implementation(libs.hilt.android)
  implementation(libs.hilt.navigation.compose)
  implementation(libs.androidx.exifinterface)
  implementation(libs.moshi.kotlin)
  implementation(libs.androidx.documentfile)
  implementation(libs.commons.compress)
  implementation(libs.pdfbox.android)
  implementation(libs.katex.core)
  implementation(libs.mcp.kotlin.sdk)
  implementation(libs.ktor.client.okhttp)
  implementation(libs.ktor.client.content.negotiation)
  implementation(libs.ktor.serialization.kotlinx.json)
  implementation(libs.mlkit.barcode.scanning)
  implementation(libs.mlkit.face.detection)
  implementation(libs.mlkit.face.mesh.detection)
  implementation(libs.mlkit.pose.detection)
  implementation(libs.mlkit.text.recognition)
  implementation(libs.mlkit.image.labeling)
  implementation(libs.sherpa.onnx)

  // Box: Biometric authentication (StrongBox)
  implementation(libs.androidx.biometric)

  // Box: Encrypted Room database for chat persistence
  implementation(libs.androidx.room.runtime)
  implementation(libs.androidx.room.ktx)
  ksp(libs.androidx.room.compiler)
  implementation(libs.sqlcipher.android)
  implementation(libs.sqlite)

  // Box: llama.cpp native inference module for GGUF models
  implementation(project(":smollm"))

  // Box: stable-diffusion.cpp native inference for image generation
  implementation(project(":stablediffusion"))
  implementation(project(":whisper"))

  // Box: Material 3 adaptive navigation
  implementation(libs.androidx.material3.adaptive.navigation.suite)
  implementation(libs.androidx.material3.window.size)

  kapt(libs.hilt.android.compiler)
  testImplementation(libs.junit)
  testImplementation("org.json:json:20240303")
  androidTestImplementation(libs.androidx.junit)
  androidTestImplementation(libs.androidx.espresso.core)
  androidTestImplementation(platform(libs.androidx.compose.bom))
  androidTestImplementation(libs.androidx.ui.test.junit4)
  androidTestImplementation(libs.hilt.android.testing)
  debugImplementation(libs.androidx.ui.tooling)
  debugImplementation(libs.androidx.ui.test.manifest)
  ksp(libs.moshi.kotlin.codegen)
  implementation(libs.mlkit.genai.prompt)
  implementation(libs.mlkit.genai.summarization)
  implementation(libs.mlkit.genai.rewriting)
  implementation(libs.mlkit.genai.proofreading)
  implementation(libs.mlkit.genai.image.description)
}

protobuf {
  protoc { artifact = "com.google.protobuf:protoc:4.37.1" }
  generateProtoTasks { all().forEach { it.plugins { create("java") { option("lite") } } } }
}

// OSS Licenses plugin uses groovy.util.XmlSlurper which was moved to groovy-xml in Groovy 4.x
// (Gradle 9+). The plugin (0.10.6) hasn't been updated for this. Disable the broken task;
// the OssLicensesMenuActivity still compiles — it just won't have license data at runtime.
tasks.configureEach {
  if (name.endsWith("OssLicensesTask")) enabled = false
}
