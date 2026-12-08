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

package com.google.ai.edge.gallery.ui.home

import android.app.UiModeManager
import android.content.Context
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MultiChoiceSegmentedButtonRow
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.fragment.app.FragmentActivity
import com.google.ai.edge.gallery.BuildConfig
import com.google.ai.edge.gallery.R
import com.google.ai.edge.gallery.proto.Theme
import com.google.ai.edge.gallery.security.BiometricEncryptionManager
import com.google.ai.edge.gallery.security.McpSettings
import com.google.ai.edge.gallery.security.PassphraseHolder
import com.google.ai.edge.gallery.security.SecurityUtils
import com.google.ai.edge.gallery.ui.common.ClickableLink
import com.google.ai.edge.gallery.ui.common.tos.AppTosDialog
import com.google.ai.edge.gallery.ui.modelmanager.ModelManagerViewModel
import com.google.ai.edge.gallery.ui.theme.AppFont
import com.google.ai.edge.gallery.ui.theme.CatppuccinAccent
import com.google.ai.edge.gallery.ui.theme.CatppuccinFlavor
import com.google.ai.edge.gallery.ui.theme.CustomTheme
import com.google.ai.edge.gallery.ui.theme.DraculaAccent
import com.google.ai.edge.gallery.ui.theme.PtyxisExtendedPalette
import com.google.ai.edge.gallery.ui.theme.PtyxisPalette
import com.google.ai.edge.gallery.ui.theme.ThemeSettings
import com.google.ai.edge.gallery.ui.theme.labelSmallNarrow
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.min

private val THEME_OPTIONS = listOf(Theme.THEME_AUTO, Theme.THEME_LIGHT, Theme.THEME_DARK)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsDialog(
  curThemeOverride: Theme,
  modelManagerViewModel: ModelManagerViewModel,
  onDismissed: () -> Unit,
) {
  var selectedTheme by remember { mutableStateOf(curThemeOverride) }
  var hfToken by remember { mutableStateOf(modelManagerViewModel.getTokenStatusAndData().data) }
  val dateFormatter = remember {
    DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
      .withZone(ZoneId.systemDefault())
      .withLocale(Locale.getDefault())
  }
  var customHfToken by remember { mutableStateOf("") }
  var isFocused by remember { mutableStateOf(false) }
  val focusRequester = remember { FocusRequester() }
  val interactionSource = remember { MutableInteractionSource() }
  var showTos by remember { mutableStateOf(false) }

  Dialog(onDismissRequest = onDismissed) {
    val focusManager = LocalFocusManager.current
    Card(
      modifier =
        Modifier.fillMaxWidth().clickable(
          interactionSource = interactionSource,
          indication = null, // Disable the ripple effect
        ) {
          focusManager.clearFocus()
        },
      shape = RoundedCornerShape(16.dp),
    ) {
      Column(
        modifier = Modifier.padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
      ) {
        // Dialog title and subtitle.
        Column {
          Text(
            "Settings",
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.padding(bottom = 8.dp),
          )
          // Subtitle.
          Text(
            "App version: ${BuildConfig.VERSION_NAME}",
            style = labelSmallNarrow,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.offset(y = (-6).dp),
          )
        }

        Column(
          modifier = Modifier.verticalScroll(rememberScrollState()).weight(1f, fill = false),
          verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
          val context = LocalContext.current
          // Theme switcher.
          Column(modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}) {
            Text(
              "Theme",
              style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Medium),
            )
            MultiChoiceSegmentedButtonRow {
              THEME_OPTIONS.forEachIndexed { index, theme ->
                SegmentedButton(
                  shape =
                    SegmentedButtonDefaults.itemShape(index = index, count = THEME_OPTIONS.size),
                  onCheckedChange = {
                    selectedTheme = theme

                    // Update theme settings.
                    // This will update app's theme.
                    ThemeSettings.themeOverride.value = theme

                    // Save to data store.
                    modelManagerViewModel.saveThemeOverride(theme)

                    // Update ui mode.
                    //
                    // This is necessary to make other Activities launched from MainActivity to have
                    // the correct theme.
                    val uiModeManager =
                      context.applicationContext.getSystemService(Context.UI_MODE_SERVICE)
                        as UiModeManager
                    if (theme == Theme.THEME_AUTO) {
                      uiModeManager.setApplicationNightMode(UiModeManager.MODE_NIGHT_AUTO)
                    } else if (theme == Theme.THEME_LIGHT) {
                      uiModeManager.setApplicationNightMode(UiModeManager.MODE_NIGHT_NO)
                    } else {
                      uiModeManager.setApplicationNightMode(UiModeManager.MODE_NIGHT_YES)
                    }
                  },
                  checked = theme == selectedTheme,
                  label = { Text(themeLabel(theme)) },
                )
              }
            }
          }

          // Custom theme palette & font settings.
          Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Text(
              "Palette",
              style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Medium),
            )
            val customTheme by ThemeSettings.customTheme
            val prefs = remember { context.getSharedPreferences("box_settings", Context.MODE_PRIVATE) }
            androidx.compose.foundation.layout.FlowRow(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              listOf(
                CustomTheme.SYSTEM to "System",
                CustomTheme.LIGHT to "Light",
                CustomTheme.CATPPUCCIN to "Catppuccin",
                CustomTheme.DRACULA to "Dracula",
                CustomTheme.PTYXIS to "Ptyxis",
                CustomTheme.PTYXIS_EXTENDED to "Ptyxis+",
              ).forEach { (themeOpt, label) ->
                androidx.compose.material3.FilterChip(
                  selected = customTheme == themeOpt,
                  onClick = {
                    ThemeSettings.customTheme.value = themeOpt
                    prefs.edit().putString("custom_theme", themeOpt.key).apply()
                  },
                  label = { Text(label, style = labelSmallNarrow) },
                )
              }
            }
            when (customTheme) {
              CustomTheme.CATPPUCCIN -> {
                val flavor by ThemeSettings.catppuccinFlavor
                val accent by ThemeSettings.catppuccinAccent
                androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                  CatppuccinFlavor.entries.forEach { f ->
                    androidx.compose.material3.FilterChip(
                      selected = flavor == f,
                      onClick = {
                        ThemeSettings.catppuccinFlavor.value = f
                        prefs.edit().putString("catppuccin_flavor", f.key).apply()
                      },
                      label = { Text(f.displayName, style = labelSmallNarrow) },
                    )
                  }
                }
                androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                  CatppuccinAccent.entries.forEach { a ->
                    androidx.compose.material3.FilterChip(
                      selected = accent == a,
                      onClick = {
                        ThemeSettings.catppuccinAccent.value = a
                        prefs.edit().putString("catppuccin_accent", a.key).apply()
                      },
                      label = { Text(a.displayName, style = labelSmallNarrow) },
                    )
                  }
                }
              }
              CustomTheme.DRACULA -> {
                val accent by ThemeSettings.draculaAccent
                androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                  DraculaAccent.entries.forEach { a ->
                    androidx.compose.material3.FilterChip(
                      selected = accent == a,
                      onClick = {
                        ThemeSettings.draculaAccent.value = a
                        prefs.edit().putString("dracula_accent", a.key).apply()
                      },
                      label = { Text(a.displayName, style = labelSmallNarrow) },
                    )
                  }
                }
              }
              CustomTheme.PTYXIS -> {
                val palette by ThemeSettings.ptyxisPalette
                androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                  PtyxisPalette.entries.forEach { p ->
                    androidx.compose.material3.FilterChip(
                      selected = palette == p,
                      onClick = {
                        ThemeSettings.ptyxisPalette.value = p
                        prefs.edit().putString("ptyxis_palette", p.key).apply()
                      },
                      label = { Text(p.displayName, style = labelSmallNarrow) },
                    )
                  }
                }
              }
              CustomTheme.PTYXIS_EXTENDED -> {
                val palette by ThemeSettings.ptyxisExtendedPalette
                androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                  PtyxisExtendedPalette.entries.forEach { p ->
                    androidx.compose.material3.FilterChip(
                      selected = palette == p,
                      onClick = {
                        ThemeSettings.ptyxisExtendedPalette.value = p
                        prefs.edit().putString("ptyxis_palette_extended", p.key).apply()
                      },
                      label = { Text(p.displayName, style = labelSmallNarrow) },
                    )
                  }
                }
              }
              else -> {}
            }
            val fontScale by ThemeSettings.fontScale
            Text(
              "Font scale: ${"%.2f".format(fontScale)}×",
              style = labelSmallNarrow,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            androidx.compose.material3.Slider(
              value = fontScale,
              onValueChange = {
                ThemeSettings.fontScale.floatValue = it
                prefs.edit().putFloat("font_scale", it).apply()
              },
              valueRange = 0.8f..1.4f,
            )
            val monochrome by ThemeSettings.monochromeAccents
            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Text("Monochrome accents", style = MaterialTheme.typography.bodySmall)
              androidx.compose.material3.Switch(
                checked = monochrome,
                onCheckedChange = {
                  ThemeSettings.monochromeAccents.value = it
                  prefs.edit().putBoolean("monochrome_accents", it).apply()
                },
              )
            }
            val appFont by ThemeSettings.appFont
            var fontMenuExpanded by remember { mutableStateOf(false) }
            Box {
              OutlinedButton(onClick = { fontMenuExpanded = true }) {
                Text("Font: ${appFont.displayName}")
              }
              androidx.compose.material3.DropdownMenu(
                expanded = fontMenuExpanded,
                onDismissRequest = { fontMenuExpanded = false },
              ) {
                AppFont.entries.forEach { font ->
                  androidx.compose.material3.DropdownMenuItem(
                    text = { Text(font.displayName) },
                    onClick = {
                      ThemeSettings.appFont.value = font
                      prefs.edit().putString("app_font", font.key).apply()
                      fontMenuExpanded = false
                    },
                  )
                }
              }
            }
          }

          // HF Token management.
          Column(
            modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
            verticalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            Text(
              "HuggingFace access token",
              style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Medium),
            )
            // Show the start of the token.
            val curHfToken = hfToken
            if (curHfToken != null && curHfToken.accessToken.isNotEmpty()) {
              Text(
                curHfToken.accessToken.substring(0, min(16, curHfToken.accessToken.length)) + "...",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              Text(
                "Expires at: ${dateFormatter.format(Instant.ofEpochMilli(curHfToken.expiresAtMs))}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            } else {
              Text(
                "Not available",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              Text(
                "The token will be automatically retrieved when a gated model is downloaded",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
              OutlinedButton(
                onClick = {
                  modelManagerViewModel.clearAccessToken()
                  hfToken = null
                },
                enabled = curHfToken != null,
              ) {
                Text("Clear")
              }
              val handleSaveToken = {
                modelManagerViewModel.saveAccessToken(
                  accessToken = customHfToken,
                  refreshToken = "",
                  expiresAt = System.currentTimeMillis() + 1000L * 60 * 60 * 24 * 365 * 10,
                )
                hfToken = modelManagerViewModel.getTokenStatusAndData().data
                focusManager.clearFocus()
              }
              BasicTextField(
                value = customHfToken,
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { handleSaveToken() }),
                modifier =
                  Modifier.fillMaxWidth()
                    .padding(top = 4.dp)
                    .focusRequester(focusRequester)
                    .onFocusChanged { isFocused = it.isFocused },
                onValueChange = { customHfToken = it },
                textStyle = TextStyle(color = MaterialTheme.colorScheme.onSurface),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.onSurface),
              ) { innerTextField ->
                Box(
                  modifier =
                    Modifier.border(
                        width = if (isFocused) 2.dp else 1.dp,
                        color =
                          if (isFocused) MaterialTheme.colorScheme.primary
                          else MaterialTheme.colorScheme.outline,
                        shape = CircleShape,
                      )
                      .height(40.dp),
                  contentAlignment = Alignment.CenterStart,
                ) {
                  Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(modifier = Modifier.padding(start = 16.dp).weight(1f)) {
                      if (customHfToken.isEmpty()) {
                        Text(
                          "Enter token manually",
                          color = MaterialTheme.colorScheme.onSurfaceVariant,
                          style = MaterialTheme.typography.bodySmall,
                        )
                      }
                      innerTextField()
                    }
                    if (customHfToken.isNotEmpty()) {
                      IconButton(modifier = Modifier.offset(x = 1.dp), onClick = handleSaveToken) {
                        Icon(
                          Icons.Rounded.CheckCircle,
                          contentDescription = stringResource(R.string.cd_done_icon),
                        )
                      }
                    }
                  }
                }
              }
            }
          }

          // Box: Biometric lock toggle
          val dbEncEnabled by BiometricEncryptionManager.isEnabledFlow.collectAsState()
          Column(modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}) {
            Text(
              "Biometric lock",
              style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Medium),
            )
            Text(
              if (dbEncEnabled) "Covered by database encryption — disable that first to use this."
              else "Require biometric authentication to access the app.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            val biometricLockEnabled = remember { mutableStateOf(com.google.ai.edge.gallery.security.AppLockManager.isBiometricLockEnabled()) }
            Row(
              modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(
                if (biometricLockEnabled.value) "Enabled" else "Disabled",
                style = MaterialTheme.typography.bodyMedium,
                color = if (dbEncEnabled) MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                        else MaterialTheme.colorScheme.onSurface,
              )
              androidx.compose.material3.Switch(
                checked = biometricLockEnabled.value,
                enabled = !dbEncEnabled,
                onCheckedChange = {
                  com.google.ai.edge.gallery.security.AppLockManager.setBiometricLockEnabled(context, it)
                  biometricLockEnabled.value = it
                },
              )
            }
          }

          // Box: Allow screenshots toggle
          Column(modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}) {
            Text(
              "Allow screenshots",
              style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Medium),
            )
            Text(
              "Allow the app to appear in screenshots and screen recordings. Off by default for privacy.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            val screenshotsEnabled = remember {
              mutableStateOf(com.google.ai.edge.gallery.security.AppLockManager.isScreenshotsEnabled())
            }
            Row(
              modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(
                if (screenshotsEnabled.value) "Enabled" else "Disabled",
                style = MaterialTheme.typography.bodyMedium,
              )
              androidx.compose.material3.Switch(
                checked = screenshotsEnabled.value,
                onCheckedChange = {
                  com.google.ai.edge.gallery.security.AppLockManager.setScreenshotsEnabled(context, it)
                  screenshotsEnabled.value = it
                },
              )
            }
          }

          // Box: Biometric database encryption toggle
          BiometricEncryptionSection(context)

          // Box: Offline mode toggle
          Column(modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}) {
            Text(
              "Offline mode",
              style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Medium),
            )
            Text(
              "Block all network requests. Models must be pre-downloaded.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            val offlineEnabled = com.google.ai.edge.gallery.security.OfflineMode.isEnabled.collectAsState()
            Row(
              modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(
                if (offlineEnabled.value) "Enabled" else "Disabled",
                style = MaterialTheme.typography.bodyMedium,
              )
              androidx.compose.material3.Switch(
                checked = offlineEnabled.value,
                onCheckedChange = {
                  com.google.ai.edge.gallery.security.OfflineMode.setEnabled(context, it)
                },
              )
            }
          }

          // Box: Privacy notice
          Column(modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}) {
            Text(
              "Privacy",
              style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Medium),
            )
            Text(
              "Box is a privacy-focused fork of Google AI Edge Gallery. " +
                "Chat history is encrypted with SQLCipher. " +
                "Biometric authentication protects app access. " +
                "Not affiliated with Google.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }

          // Third party licenses.
          var showOssLicensesDialog by remember { mutableStateOf(false) }
          Column(modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}) {
            Text(
              "Third-party libraries",
              style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Medium),
            )
            OutlinedButton(
              onClick = { showOssLicensesDialog = true }
            ) {
              Text("View licenses")
            }
          }
          if (showOssLicensesDialog) {
            OssLicensesDialog(onDismiss = { showOssLicensesDialog = false })
          }

          // MCP toggle
          val mcpEnabled by McpSettings.isEnabled.collectAsState()
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text(
                "MCP (Model Context Protocol)",
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Medium),
              )
              Text(
                "Allow connecting external MCP tool servers",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            androidx.compose.material3.Switch(
              checked = mcpEnabled,
              onCheckedChange = { McpSettings.setEnabled(context, it) },
            )
          }

          // Chat & Voice behavior toggles (v3.5.8)
          val chatPrefs = remember { context.getSharedPreferences("box_settings", Context.MODE_PRIVATE) }
          var realTimeVoiceReply by remember {
            mutableStateOf(chatPrefs.getBoolean("real_time_voice_reply", false))
          }
          var inAppTtsOnly by remember {
            mutableStateOf(chatPrefs.getBoolean("in_app_tts_only", false))
          }
          var keepScreenOnInChat by remember {
            mutableStateOf(chatPrefs.getBoolean("keep_screen_on_in_chat", true))
          }
          listOf(
            Triple(
              "Real-time voice reply",
              "Speak each sentence of the AI's reply as it is generated rather than waiting for the full response. Works best with shorter answers.",
              realTimeVoiceReply to { v: Boolean ->
                realTimeVoiceReply = v
                chatPrefs.edit().putBoolean("real_time_voice_reply", v).apply()
              },
            ),
            Triple(
              "In-app TTS only",
              "Never use the system TTS engine for voice replies. Prevents issues with third-party TTS apps (SherpaTTS, offline Translator). Requires a model loaded in the Voice tab.",
              inAppTtsOnly to { v: Boolean ->
                inAppTtsOnly = v
                chatPrefs.edit().putBoolean("in_app_tts_only", v).apply()
              },
            ),
            Triple(
              "Keep screen on in chat",
              "Prevent the screen from sleeping while AI Chat is open.",
              keepScreenOnInChat to { v: Boolean ->
                keepScreenOnInChat = v
                chatPrefs.edit().putBoolean("keep_screen_on_in_chat", v).apply()
              },
            ),
          ).forEach { (title, desc, statePair) ->
            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                Text(title, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Medium))
                Text(desc, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
              }
              androidx.compose.material3.Switch(
                checked = statePair.first,
                onCheckedChange = statePair.second,
              )
            }
          }

          // About
          Column(
            modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
            verticalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            Text(
              "About",
              style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Medium),
            )
            Text(
              "Developed by Jegly",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
              "Box version: v${BuildConfig.PUBLIC_VERSION} (${BuildConfig.BUILD_VARIANT})",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            ClickableLink(
              url = "https://github.com/jegly",
              linkText = "github.com/jegly",
              modifier = Modifier.padding(top = 2.dp),
            )
            ClickableLink(
              url = "https://www.jegly.xyz",
              linkText = "www.jegly.xyz",
              modifier = Modifier.padding(top = 2.dp),
            )
          }

          // Privacy & Legal
          Column(modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}) {
            Text(
              "Privacy & Legal",
              style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Medium),
            )
            // Removed "View App Terms of Service" button
            ClickableLink(
              url = "https://ai.google.dev/gemma/terms",
              linkText = stringResource(R.string.tos_dialog_title_gemma),
              modifier = Modifier.padding(top = 4.dp),
            )
            ClickableLink(
              url = "https://ai.google.dev/gemma/prohibited_use_policy",
              linkText = stringResource(R.string.settings_dialog_gemma_prohibited_use_policy),
              modifier = Modifier.padding(top = 8.dp),
            )
          }
        }

        // Button row.
        Row(
          modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
          horizontalArrangement = Arrangement.End,
        ) {
          // Close button
          Button(onClick = { onDismissed() }) { Text("Close") }
        }
      }
    }
  }

  if (showTos) {
    AppTosDialog(onTosAccepted = { showTos = false }, viewingMode = true)
  }
}

@Composable
private fun BiometricEncryptionSection(context: Context) {
    // LocalContext inside a Compose Dialog is a ContextThemeWrapper, not FragmentActivity directly.
    // Unwrap the chain to find the real activity.
    val activity = remember(context) {
        var ctx: android.content.Context = context
        while (ctx is android.content.ContextWrapper && ctx !is FragmentActivity) {
            ctx = ctx.baseContext
        }
        ctx as? FragmentActivity
    }
    var isEnabled by remember { mutableStateOf(BiometricEncryptionManager.isEnabled(context)) }
    var hardwareLevel by remember {
        mutableStateOf(if (isEnabled) BiometricEncryptionManager.getHardwareLevel() else "")
    }
    var showEnableDialog by remember { mutableStateOf(false) }
    var showDisableDialog by remember { mutableStateOf(false) }
    var statusText by remember { mutableStateOf("") }

    Column(modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}) {
        Text(
            "Biometric database encryption",
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Medium),
        )
        Text(
            "Protect the database key with biometrics. If your biometrics change, you may lose access to chat history.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (isEnabled && hardwareLevel.isNotEmpty()) {
            Spacer(modifier = Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    if (hardwareLevel == "StrongBox") Icons.Rounded.Security else Icons.Rounded.Shield,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(end = 4.dp),
                )
                Text(
                    "Protected by $hardwareLevel",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
        if (statusText.isNotEmpty()) {
            Text(
                statusText,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                if (isEnabled) "Enabled" else "Disabled",
                style = MaterialTheme.typography.bodyMedium,
            )
            androidx.compose.material3.Switch(
                checked = isEnabled,
                onCheckedChange = {
                    statusText = ""
                    if (it) showEnableDialog = true else showDisableDialog = true
                },
            )
        }
    }

    if (showEnableDialog) {
        AlertDialog(
            onDismissRequest = { showEnableDialog = false },
            title = { Text("Enable biometric encryption?") },
            text = {
                Text(
                    "Your database key will be encrypted with your biometrics. " +
                    "If you change or remove your biometrics, you will lose access to your chat history.\n\n" +
                    "Biometric lock will be disabled automatically (database encryption already protects app access).\n\n" +
                    "Export important chats before enabling."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showEnableDialog = false
                    if (activity == null) return@TextButton
                    BiometricEncryptionManager.promptEncrypt(
                        activity = activity,
                        onSuccess = { cipher ->
                            val plain = SecurityUtils.getOrCreatePlainPassphrase(context)
                            BiometricEncryptionManager.storeEncryptedPassphrase(context, cipher, plain)
                            SecurityUtils.clearPlainPassphrase(context)
                            PassphraseHolder.set(plain)
                            isEnabled = true
                            hardwareLevel = BiometricEncryptionManager.getHardwareLevel()
                            // Biometric lock is redundant when DB encryption is active — disable it.
                            com.google.ai.edge.gallery.security.AppLockManager.setBiometricLockEnabled(context, false)
                        },
                        onFailure = { _, _ -> statusText = "Authentication failed" },
                        onError = { _, msg -> statusText = msg.toString() },
                    )
                }) {
                    Text("Enable")
                }
            },
            dismissButton = {
                TextButton(onClick = { showEnableDialog = false }) { Text("Cancel") }
            },
        )
    }

    if (showDisableDialog) {
        AlertDialog(
            onDismissRequest = { showDisableDialog = false },
            title = { Text("Disable biometric encryption?") },
            text = { Text("Authenticate to confirm. The database key will be stored without biometric protection.") },
            confirmButton = {
                TextButton(onClick = {
                    showDisableDialog = false
                    if (activity == null) return@TextButton
                    BiometricEncryptionManager.promptDecrypt(
                        activity = activity,
                        context = context,
                        onSuccess = { cipher ->
                            val plain = BiometricEncryptionManager.decryptPassphrase(context, cipher)
                            SecurityUtils.storePlainPassphrase(context, plain)
                            BiometricEncryptionManager.disable(context)
                            PassphraseHolder.clear()
                            isEnabled = false
                            hardwareLevel = ""
                        },
                        onFailure = { _, _ -> statusText = "Authentication failed" },
                        onError = { _, msg -> statusText = msg.toString() },
                    )
                }) {
                    Text("Disable")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDisableDialog = false }) { Text("Cancel") }
            },
        )
    }
}

private fun themeLabel(theme: Theme): String {
  return when (theme) {
    Theme.THEME_AUTO -> "Auto"
    Theme.THEME_LIGHT -> "Light"
    Theme.THEME_DARK -> "Dark"
    else -> "Unknown"
  }
}
