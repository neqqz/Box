package com.google.ai.edge.gallery.ui.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

enum class OssLicenseType(
  val title: String,
  val assetPath: String?,
  val url: String?,
) {
  APACHE_2("Apache License 2.0", "licenses/Apache-2.0.txt", null),
  MIT("MIT License", "licenses/MIT.txt", null),
  BSD_3("BSD 3-Clause License", "licenses/BSD-3-Clause.txt", null),
  OFL_1_1("SIL Open Font License 1.1", "licenses/OFL-1.1.txt", null),
  GPL_3("GNU GPL v3.0 or later", "licenses/GPL-3.0-or-later.txt", null),
  MLKIT_TOS("ML Kit Terms of Service", null, "https://developers.google.com/ml-kit/terms"),
  ANDROID_SDK("Android Software Development Kit License", null, "https://developer.android.com/studio/terms"),
}

data class OssLibraryEntry(
  val name: String,
  val license: OssLicenseType,
  val copyright: String,
)

val ossLibraries: List<OssLibraryEntry> = listOf(
  OssLibraryEntry("llama.cpp", OssLicenseType.MIT, "Copyright (c) 2023-2026 The ggml authors"),
  OssLibraryEntry("whisper.cpp", OssLicenseType.MIT, "Copyright (c) 2023-2026 The ggml authors"),
  OssLibraryEntry("ggml", OssLicenseType.MIT, "Copyright (c) 2023-2026 The ggml authors"),
  OssLibraryEntry("stable-diffusion.cpp", OssLicenseType.MIT, "Copyright (c) 2023 leejet"),
  OssLibraryEntry("Vulkan-Headers", OssLicenseType.APACHE_2, "Copyright 2015-2023 The Khronos Group Inc."),
  OssLibraryEntry("SPIRV-Headers", OssLicenseType.MIT, "Copyright (c) 2015-2024 The Khronos Group Inc."),
  OssLibraryEntry("LiteRT", OssLicenseType.APACHE_2, "Copyright Google LLC"),
  OssLibraryEntry("LiteRT-LM", OssLicenseType.APACHE_2, "Copyright Google LLC"),
  OssLibraryEntry("iris-3b Turbo engine (vendored in ui/iris)", OssLicenseType.APACHE_2, "Copyright 2026 Speridlabs and the iris-3b-Turbo-LiteRT authors"),
  OssLibraryEntry("U²-Net background-removal model", OssLicenseType.APACHE_2, "Copyright (c) 2020 Xuebin Qin"),
  OssLibraryEntry("sherpa-onnx", OssLicenseType.APACHE_2, "Copyright The k2-fsa / sherpa-onnx authors"),
  OssLibraryEntry("eSpeak NG (espeak-ng-data)", OssLicenseType.GPL_3, "Copyright (C) 2005-2014 Jonathan Duddington; (C) 2015-2017 Reece H. Dunn and contributors"),
  OssLibraryEntry("ML Kit (GenAI, vision and text APIs)", OssLicenseType.MLKIT_TOS, "Copyright Google LLC"),
  OssLibraryEntry("Google Play services client libraries", OssLicenseType.ANDROID_SDK, "Copyright Google LLC"),
  OssLibraryEntry("AndroidX Core, Activity, Lifecycle, Splashscreen", OssLicenseType.APACHE_2, "Copyright The Android Open Source Project"),
  OssLibraryEntry("Jetpack Compose (UI, Material 3, Material Icons, Adaptive)", OssLicenseType.APACHE_2, "Copyright The Android Open Source Project"),
  OssLibraryEntry("Navigation Compose", OssLicenseType.APACHE_2, "Copyright The Android Open Source Project"),
  OssLibraryEntry("Room", OssLicenseType.APACHE_2, "Copyright The Android Open Source Project"),
  OssLibraryEntry("SQLite (androidx.sqlite)", OssLicenseType.APACHE_2, "Copyright The Android Open Source Project"),
  OssLibraryEntry("WorkManager", OssLicenseType.APACHE_2, "Copyright The Android Open Source Project"),
  OssLibraryEntry("DataStore", OssLicenseType.APACHE_2, "Copyright The Android Open Source Project"),
  OssLibraryEntry("CameraX", OssLicenseType.APACHE_2, "Copyright The Android Open Source Project"),
  OssLibraryEntry("Biometric", OssLicenseType.APACHE_2, "Copyright The Android Open Source Project"),
  OssLibraryEntry("Security Crypto", OssLicenseType.APACHE_2, "Copyright The Android Open Source Project"),
  OssLibraryEntry("WebKit", OssLicenseType.APACHE_2, "Copyright The Android Open Source Project"),
  OssLibraryEntry("ExifInterface", OssLicenseType.APACHE_2, "Copyright The Android Open Source Project"),
  OssLibraryEntry("DocumentFile", OssLicenseType.APACHE_2, "Copyright The Android Open Source Project"),
  OssLibraryEntry("Hilt Navigation Compose", OssLicenseType.APACHE_2, "Copyright The Android Open Source Project"),
  OssLibraryEntry("Kotlin Standard Library and Reflection", OssLicenseType.APACHE_2, "Copyright JetBrains s.r.o. and contributors"),
  OssLibraryEntry("kotlinx.coroutines", OssLicenseType.APACHE_2, "Copyright JetBrains s.r.o. and contributors"),
  OssLibraryEntry("kotlinx.serialization", OssLicenseType.APACHE_2, "Copyright JetBrains s.r.o. and contributors"),
  OssLibraryEntry("Ktor", OssLicenseType.APACHE_2, "Copyright JetBrains s.r.o. and contributors"),
  OssLibraryEntry("Dagger / Hilt", OssLicenseType.APACHE_2, "Copyright The Dagger Authors"),
  OssLibraryEntry("Guava", OssLicenseType.APACHE_2, "Copyright The Guava Authors"),
  OssLibraryEntry("Gson", OssLicenseType.APACHE_2, "Copyright Google Inc."),
  OssLibraryEntry("Protocol Buffers (protobuf-javalite)", OssLicenseType.BSD_3, "Copyright Google LLC"),
  OssLibraryEntry("Moshi", OssLicenseType.APACHE_2, "Copyright Square, Inc."),
  OssLibraryEntry("SQLCipher for Android", OssLicenseType.BSD_3, "Copyright (c) Zetetic LLC"),
  OssLibraryEntry("Apache Commons Compress", OssLicenseType.APACHE_2, "Copyright The Apache Software Foundation"),
  OssLibraryEntry("PdfBox-Android", OssLicenseType.APACHE_2, "Copyright The Apache Software Foundation and Tom Roush"),
  OssLibraryEntry("AppAuth for Android", OssLicenseType.APACHE_2, "Copyright The AppAuth for Android Authors"),
  OssLibraryEntry("Compose Richtext", OssLicenseType.APACHE_2, "Copyright Halil Ozercan and contributors"),
  OssLibraryEntry("KotlinTeX (katex-core)", OssLicenseType.MIT, "Copyright The KotlinTeX authors"),
  OssLibraryEntry("Model Context Protocol Kotlin SDK", OssLicenseType.MIT, "Copyright The MCP Kotlin SDK authors"),
  OssLibraryEntry("Nunito", OssLicenseType.OFL_1_1, "Copyright 2014 The Nunito Project Authors"),
  OssLibraryEntry("Press Start 2P", OssLicenseType.OFL_1_1, "Copyright 2012 The Press Start 2P Project Authors"),
  OssLibraryEntry("DotGothic16", OssLicenseType.OFL_1_1, "Copyright 2020 The DotGothic16 Project Authors"),
  OssLibraryEntry("IBM Plex Mono / IBM Plex Serif", OssLicenseType.OFL_1_1, "Copyright 2017 IBM Corp."),
  OssLibraryEntry("Alice", OssLicenseType.OFL_1_1, "Copyright 2011 The Alice Project Authors"),
  OssLibraryEntry("Cormorant Garamond", OssLicenseType.OFL_1_1, "Copyright 2015 The Cormorant Project Authors"),
  OssLibraryEntry("Instrument Serif", OssLicenseType.OFL_1_1, "Copyright 2022 The Instrument Serif Project Authors"),
  OssLibraryEntry("Playfair Display", OssLicenseType.OFL_1_1, "Copyright 2017 The Playfair Display Project Authors"),
  OssLibraryEntry("Quicksand", OssLicenseType.OFL_1_1, "Copyright 2019 The Quicksand Project Authors"),
  OssLibraryEntry("Space Grotesk", OssLicenseType.OFL_1_1, "Copyright 2020 The Space Grotesk Project Authors"),
  OssLibraryEntry("Turret Road", OssLicenseType.OFL_1_1, "Copyright 2018 The Turret Road Project Authors"),
  OssLibraryEntry("Viaoda Libre", OssLicenseType.OFL_1_1, "Copyright 2020 The Viaodalibre Project Authors"),
)

@Composable
fun OssLicensesDialog(onDismiss: () -> Unit) {
  var selectedEntry by remember { mutableStateOf<OssLibraryEntry?>(null) }
  val uriHandler = LocalUriHandler.current

  if (selectedEntry != null) {
    val entry = selectedEntry!!
    val context = LocalContext.current
    var licenseText by remember(entry) { mutableStateOf("") }
    LaunchedEffect(entry) {
      val assetPath = entry.license.assetPath
      if (assetPath != null) {
        licenseText = runCatching {
          context.assets.open(assetPath).bufferedReader().use { it.readText() }
        }.getOrDefault(entry.license.title)
      }
    }
    AlertDialog(
      onDismissRequest = { selectedEntry = null },
      title = { Text(entry.name) },
      text = {
        Column(modifier = Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState())) {
          Text(entry.copyright, style = MaterialTheme.typography.bodySmall)
          Text(
            entry.license.title,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(vertical = 8.dp),
          )
          if (licenseText.isNotEmpty()) {
            Text(
              text = licenseText,
              style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
            )
          }
        }
      },
      confirmButton = {
        TextButton(onClick = { selectedEntry = null }) { Text("Close") }
      },
    )
  } else {
    AlertDialog(
      onDismissRequest = onDismiss,
      title = { Text("Open-source licenses") },
      text = {
        LazyColumn(
          modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          items(ossLibraries) { entry ->
            Column(
              modifier = Modifier
                .fillMaxWidth()
                .clickable {
                  val url = entry.license.url
                  if (url != null && entry.license.assetPath == null) {
                    uriHandler.openUri(url)
                  } else {
                    selectedEntry = entry
                  }
                }
                .padding(vertical = 4.dp),
            ) {
              Text(entry.name, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
              Text(entry.license.title, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
              Text(entry.copyright, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            HorizontalDivider()
          }
        }
      },
      confirmButton = {
        TextButton(onClick = onDismiss) { Text("Close") }
      },
    )
  }
}
