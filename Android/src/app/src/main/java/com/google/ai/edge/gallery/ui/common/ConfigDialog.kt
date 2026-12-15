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

package com.google.ai.edge.gallery.ui.common

// import androidx.compose.ui.tooling.preview.Preview
// import com.google.ai.edge.gallery.ui.preview.MODEL_TEST1
// import com.google.ai.edge.gallery.ui.theme.GalleryTheme
import android.content.Context
import android.util.Log
import androidx.annotation.StringRes
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.MultiChoiceSegmentedButtonRow
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.google.ai.edge.gallery.R
import com.google.ai.edge.gallery.data.Accelerator
import com.google.ai.edge.gallery.data.BooleanSwitchConfig
import com.google.ai.edge.gallery.data.BottomSheetSelectorConfig
import com.google.ai.edge.gallery.data.BottomSheetSelectorItem
import com.google.ai.edge.gallery.data.Config
import com.google.ai.edge.gallery.data.ConfigKeys
import com.google.ai.edge.gallery.data.LabelConfig
import com.google.ai.edge.gallery.data.Model
import com.google.ai.edge.gallery.data.NumberSliderConfig
import com.google.ai.edge.gallery.data.SegmentedButtonConfig
import com.google.ai.edge.gallery.data.ValueType
import com.google.ai.edge.gallery.data.convertValueToTargetType
import com.google.ai.edge.gallery.ui.theme.labelSmallNarrow
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val TAG = "AGConfigDialog"

private data class Tab(@StringRes val labelResId: Int)

private val TABS =
  listOf(
    Tab(labelResId = R.string.config_dialog_tab_model_configs),
    Tab(labelResId = R.string.config_dialog_tab_system_prompt),
  )

/**
 * Displays a configuration dialog allowing users to modify settings through various input controls.
 */
@Composable
fun ConfigDialog(
  title: String,
  configs: List<Config>,
  initialValues: Map<String, Any>,
  onDismissed: () -> Unit,
  onOk: (values: Map<String, Any>, oldSystemPrompt: String, newSystemPrompt: String) -> Unit,
  okBtnLabel: String = "OK",
  subtitle: String = "",
  showCancel: Boolean = true,
  showSystemPromptEditorTab: Boolean = false,
  defaultSystemPrompt: String = "",
  curSystemPrompt: String = "",
  modelName: String? = null,
  showModelMetadataEditor: Boolean = false,
  initialDisplayName: String = "",
  initialAccelerators: List<Accelerator> = emptyList(),
  onMetadataUpdated: ((displayName: String, accelerators: List<Accelerator>) -> Unit)? = null,
) {
  val editedAccelerators = remember {
    initialAccelerators.ifEmpty { listOf(Accelerator.CPU) }.sortedBy { it.ordinal }
  }
  val prevActiveAccelerator = remember {
    initialValues[ConfigKeys.ACCELERATOR.label]?.toString() ?: editedAccelerators.first().label
  }
  val values: SnapshotStateMap<String, Any> = remember {
    mutableStateMapOf<String, Any>().apply {
      putAll(initialValues)
      if (showModelMetadataEditor) {
        this[ConfigKeys.ACCELERATOR.label] = editedAccelerators.joinToString(",") { it.label }
      }
    }
  }
  val effectiveConfigs = remember(configs, showModelMetadataEditor, editedAccelerators) {
    if (!showModelMetadataEditor) {
      configs
    } else {
      configs.map { cfg ->
        if (cfg is SegmentedButtonConfig && cfg.key == ConfigKeys.ACCELERATOR) {
          SegmentedButtonConfig(
            key = ConfigKeys.ACCELERATOR,
            defaultValue = editedAccelerators.joinToString(",") { it.label },
            options = listOf(Accelerator.CPU.label, Accelerator.GPU.label, Accelerator.NPU.label),
            allowMultiple = true,
          )
        } else {
          cfg
        }
      }
    }
  }
  val interactionSource = remember { MutableInteractionSource() }
  var selectedTabIndex by remember { mutableIntStateOf(0) }
  val savedSystemPrompt = remember { curSystemPrompt }
  var systemPrompt by remember { mutableStateOf(curSystemPrompt) }
  var editedDisplayName by remember { mutableStateOf(initialDisplayName) }

  Dialog(onDismissRequest = onDismissed) {
    val focusManager = LocalFocusManager.current
    Card(
      modifier =
        Modifier.fillMaxWidth()
          .clickable(
            interactionSource = interactionSource,
            indication = null, // Disable the ripple effect
          ) {
            focusManager.clearFocus()
          }
          .imePadding(),
      shape = RoundedCornerShape(16.dp),
    ) {
      Column(
        modifier = Modifier.padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
      ) {
        // Dialog title and subtitle.
        Column {
          if (showModelMetadataEditor) {
            // The model's display name is edited right in the title.
            BasicTextField(
              value = editedDisplayName,
              onValueChange = { editedDisplayName = it },
              textStyle =
                MaterialTheme.typography.titleLarge.copy(color = MaterialTheme.colorScheme.onSurface),
              cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
              modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
            )
          } else {
            Text(
              title,
              style = MaterialTheme.typography.titleLarge,
              modifier = Modifier.padding(bottom = 8.dp),
            )
          }
          // Subtitle.
          if (subtitle.isNotEmpty()) {
            Text(
              subtitle,
              style = labelSmallNarrow,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.offset(y = (-6).dp),
            )
          }
        }

        // Tab.
        if (showSystemPromptEditorTab) {
          PrimaryTabRow(selectedTabIndex = selectedTabIndex, containerColor = Color.Transparent) {
            TABS.forEachIndexed { index, tab ->
              Tab(
                selected = selectedTabIndex == index,
                onClick = { selectedTabIndex = index },
                text = {
                  Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                  ) {
                    val titleColor =
                      if (selectedTabIndex == index) MaterialTheme.colorScheme.primary
                      else MaterialTheme.colorScheme.onSurfaceVariant
                    Text(stringResource(tab.labelResId), color = titleColor)
                  }
                },
              )
            }
          }
        }

        if (selectedTabIndex == 0) {
          // List of config rows.
          Column(
            modifier = Modifier.verticalScroll(rememberScrollState()).weight(1f, fill = false),
            verticalArrangement = Arrangement.spacedBy(16.dp),
          ) {
            ConfigEditorsPanel(
              configs = effectiveConfigs,
              values = values,
              labelOverrides =
                if (showModelMetadataEditor) {
                  mapOf(
                    ConfigKeys.ENABLE_THINKING.label to "Support thinking",
                    ConfigKeys.ENABLE_SPECULATIVE_DECODING.label to "Support speculative decoding",
                  )
                } else {
                  emptyMap()
                },
            )
            if (!showModelMetadataEditor) {
              val ctx = LocalContext.current
              val webSearch by com.google.ai.edge.gallery.runtime.WebSearchHelper.isEnabled
                .collectAsState()
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Text("Web search", style = MaterialTheme.typography.titleSmall)
                Switch(
                  checked = webSearch,
                  onCheckedChange = {
                    com.google.ai.edge.gallery.runtime.WebSearchHelper.setEnabled(ctx, it)
                  },
                )
              }
            }
          }
        } else if (selectedTabIndex == 1) {
          val context = LocalContext.current
          var savedPrompts by remember { mutableStateOf(loadSavedSystemPrompts(context)) }
          var showSavePromptDialog by remember { mutableStateOf(false) }
          var newPromptTitle by remember { mutableStateOf("") }

          if (showSavePromptDialog) {
            AlertDialog(
              onDismissRequest = { showSavePromptDialog = false },
              title = { Text("Save System Prompt") },
              text = {
                OutlinedTextField(
                  value = newPromptTitle,
                  onValueChange = { newPromptTitle = it },
                  label = { Text("Title") },
                  singleLine = true,
                  modifier = Modifier.fillMaxWidth(),
                )
              },
              confirmButton = {
                Button(
                  enabled = newPromptTitle.isNotBlank() && systemPrompt.isNotBlank(),
                  onClick = {
                    val updated = savedPrompts + SavedSystemPrompt(
                      title = newPromptTitle.trim(),
                      prompt = systemPrompt,
                    )
                    savedPrompts = updated
                    saveSavedSystemPrompts(context, updated)
                    newPromptTitle = ""
                    showSavePromptDialog = false
                  },
                ) {
                  Text("Save")
                }
              },
              dismissButton = {
                TextButton(onClick = { showSavePromptDialog = false }) { Text("Cancel") }
              },
            )
          }

          if (savedPrompts.isNotEmpty()) {
            Row(
              modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              for (saved in savedPrompts) {
                FilterChip(
                  selected = systemPrompt == saved.prompt,
                  onClick = { systemPrompt = saved.prompt },
                  label = { Text(saved.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                  trailingIcon = {
                    Icon(
                      imageVector = Icons.Rounded.Close,
                      contentDescription = "Remove",
                      modifier = Modifier.size(16.dp).clickable {
                        val updated = savedPrompts.filterNot { it.id == saved.id }
                        savedPrompts = updated
                        saveSavedSystemPrompts(context, updated)
                      },
                    )
                  },
                )
              }
            }
          }

          OutlinedTextField(
            value = systemPrompt,
            modifier = Modifier.weight(1f, fill = false),
            textStyle = MaterialTheme.typography.bodySmall,
            onValueChange = { systemPrompt = it },
          )

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Start,
          ) {
            OutlinedButton(
              enabled = systemPrompt.isNotBlank(),
              onClick = {
                newPromptTitle = ""
                showSavePromptDialog = true
              },
              contentPadding = SMALL_BUTTON_CONTENT_PADDING,
            ) {
              Text("Save Prompt")
            }
          }
        }

        // Button row.
        Row(
          horizontalArrangement =
            if (showSystemPromptEditorTab && selectedTabIndex == 1) {
              Arrangement.SpaceBetween
            } else {
              Arrangement.End
            },
          verticalAlignment = Alignment.CenterVertically,
          modifier = Modifier.padding(top = 8.dp),
        ) {
          // Restore default button to restore system prompt.
          if (showSystemPromptEditorTab && selectedTabIndex == 1) {
            OutlinedButton(
              onClick = { systemPrompt = defaultSystemPrompt },
              contentPadding = SMALL_BUTTON_CONTENT_PADDING,
            ) {
              Text(stringResource(R.string.restore_default))
            }
          }

          val dialogContext = LocalContext.current
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = if (modelName != null) Arrangement.SpaceBetween else Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            if (modelName != null) {
              TextButton(
                onClick = {
                  val outValues = values.toMutableMap()
                  if (showModelMetadataEditor) {
                    val trimmedName = editedDisplayName.trim()
                    if (trimmedName.isNotEmpty()) outValues["__display_name"] = trimmedName
                    val parsedAccs =
                      (outValues[ConfigKeys.ACCELERATOR.label]?.toString() ?: "")
                        .split(",")
                        .mapNotNull { label ->
                          Accelerator.entries.find { it.label.equals(label.trim(), ignoreCase = true) }
                        }
                        .sortedBy { it.ordinal }
                        .ifEmpty { listOf(Accelerator.CPU) }
                    outValues["__accelerators"] = parsedAccs.joinToString(",") { it.label }
                    outValues[ConfigKeys.ACCELERATOR.label] =
                      if (parsedAccs.any { it.label == prevActiveAccelerator }) prevActiveAccelerator
                      else parsedAccs.first().label
                    onMetadataUpdated?.invoke(trimmedName, parsedAccs)
                  }
                  saveModelDefaults(dialogContext, modelName, outValues)
                  onOk(outValues, savedSystemPrompt, systemPrompt)
                }
              ) {
                Text("Save default")
              }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
              // Cancel button.
              if (showCancel) {
                TextButton(onClick = { onDismissed() }) { Text("Cancel") }
              }

              // Ok button
              Button(
                onClick = {
                  val outValues = values.toMutableMap()
                  if (showModelMetadataEditor) {
                    val trimmedName = editedDisplayName.trim()
                    if (trimmedName.isNotEmpty()) outValues["__display_name"] = trimmedName
                    val parsedAccs =
                      (outValues[ConfigKeys.ACCELERATOR.label]?.toString() ?: "")
                        .split(",")
                        .mapNotNull { label ->
                          Accelerator.entries.find { it.label.equals(label.trim(), ignoreCase = true) }
                        }
                        .sortedBy { it.ordinal }
                        .ifEmpty { listOf(Accelerator.CPU) }
                    outValues["__accelerators"] = parsedAccs.joinToString(",") { it.label }
                    outValues[ConfigKeys.ACCELERATOR.label] =
                      if (parsedAccs.any { it.label == prevActiveAccelerator }) prevActiveAccelerator
                      else parsedAccs.first().label
                    onMetadataUpdated?.invoke(trimmedName, parsedAccs)
                  }
                  Log.d(TAG, "Values from dialog: $outValues")
                  onOk(outValues, savedSystemPrompt, systemPrompt)
                }
              ) {
                Text(okBtnLabel)
              }
            }
          }
        }
      }
    }
  }
}

/** Composable function to display a list of config editor rows. */
@Composable
fun ConfigEditorsPanel(
  configs: List<Config>,
  values: SnapshotStateMap<String, Any>,
  labelOverrides: Map<String, String> = emptyMap(),
) {
  for (config in configs) {
    when (config) {
      // Label.
      is LabelConfig -> {
        LabelRow(config = config, values = values)
      }

      // Number slider.
      is NumberSliderConfig -> {
        NumberSliderRow(config = config, values = values)
      }

      // Boolean switch.
      is BooleanSwitchConfig -> {
        BooleanSwitchRow(
          config = config,
          values = values,
          displayLabel = labelOverrides[config.key.label] ?: config.key.label,
        )
      }

      // Segmented button.
      is SegmentedButtonConfig -> {
        SegmentedButtonRow(config = config, values = values)
      }

      // Bottom sheet selector.
      is BottomSheetSelectorConfig -> {
        BottomSheetSelectorRow(config = config, values = values)
      }

      else -> {}
    }
  }
}

@Composable
fun LabelRow(config: LabelConfig, values: SnapshotStateMap<String, Any>) {
  Column(modifier = Modifier.fillMaxWidth()) {
    // Field label.
    Text(config.key.label, style = MaterialTheme.typography.titleSmall)
    // Content label.
    val label =
      try {
        values[config.key.label] as String
      } catch (e: Exception) {
        ""
      }
    Text(label, style = MaterialTheme.typography.bodyMedium)
  }
}

fun getTextFieldDisplayValue(valueType: ValueType, value: Float): String {
  return try {
    when (valueType) {
      ValueType.FLOAT -> {
        "%.2f".format(value)
      }

      ValueType.INT -> {
        "${value.toInt()}"
      }

      else -> {
        ""
      }
    }
  } catch (e: Exception) {
    ""
  }
}

private fun getSliderFloatValue(
  config: NumberSliderConfig,
  values: SnapshotStateMap<String, Any>,
): Float {
  return when (val raw = values[config.key.label]) {
    is Number -> raw.toFloat()
    is String -> raw.toFloatOrNull() ?: config.defaultValue
    else -> config.defaultValue
  }
}

/**
 * Composable function to display a number slider with an associated text input field.
 *
 * This function renders a row containing a slider and a text field, both used to modify a numeric
 * value. The slider allows users to visually adjust the value within a specified range, while the
 * text field provides precise numeric input.
 */
@Composable
fun NumberSliderRow(config: NumberSliderConfig, values: SnapshotStateMap<String, Any>) {
  val focusManager = LocalFocusManager.current

  Column(modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}) {
    // Field label.
    Text(config.key.label, style = MaterialTheme.typography.titleSmall)

    // Controls row.
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
      var isFocused by remember { mutableStateOf(false) }
      val focusRequester = remember { FocusRequester() }

      // The displaying value for the Text field. It allows hold invalid values that is not a proper
      // value or out of the slider range, temporary while user is still editing the text.
      var textFieldDisplayValue by remember {
        mutableStateOf(
          getTextFieldDisplayValue(config.valueType, getSliderFloatValue(config, values))
        )
      }

      // Number slider.
      val sliderValue = getSliderFloatValue(config, values)

      Text(
        text = getTextFieldDisplayValue(config.valueType, config.sliderMin),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )

      Slider(
        modifier = Modifier.height(24.dp).weight(1f).padding(horizontal = 8.dp),
        value = sliderValue,
        valueRange = config.sliderMin..config.sliderMax,
        onValueChange = {
          values[config.key.label] = it
          textFieldDisplayValue = getTextFieldDisplayValue(config.valueType, it)
        },
      )

      Spacer(modifier = Modifier.width(8.dp))

      // A smaller text field.
      BasicTextField(
        value = textFieldDisplayValue,
        modifier =
          Modifier.width(80.dp).focusRequester(focusRequester).onFocusChanged {
            isFocused = it.isFocused

            // When leaving focus, display the internal value so that any invalid value is cleared.
            if (!isFocused) {
              textFieldDisplayValue =
                getTextFieldDisplayValue(config.valueType, getSliderFloatValue(config, values))
            }
          },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
        singleLine = true,
        onValueChange = {
          // Always update the display value to reflect the update on the UI.
          textFieldDisplayValue = it

          // Only if the new value could be converted to a float, then update the internal value,
          // bounded by the slider range. It prevents invalid values like NaN from crashing the app.
          it.toFloatOrNull()?.let { floatValue ->
            values[config.key.label] = minOf(maxOf(floatValue, config.sliderMin), config.sliderMax)
          }
        },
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
              shape = RoundedCornerShape(4.dp),
            )
        ) {
          Box(modifier = Modifier.padding(8.dp)) { innerTextField() }
        }
      }
    }

    if (config.key == ConfigKeys.MAX_TOKENS) {
      val sliderValue = getSliderFloatValue(config, values)
      if (sliderValue >= 10000f) {
        Text(
          text = stringResource(R.string.max_tokens_warning_message),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.error,
          modifier = Modifier.padding(top = 8.dp),
        )
      }
    }
  }
}

/**
 * Composable function to display a row with a boolean switch.
 *
 * This function renders a row containing a label and a switch, allowing users to toggle a boolean
 * value.
 */
@Composable
fun BooleanSwitchRow(
  config: BooleanSwitchConfig,
  values: SnapshotStateMap<String, Any>,
  displayLabel: String = config.key.label,
) {
  val switchValue =
    try {
      values[config.key.label] as Boolean
    } catch (e: Exception) {
      false
    }
  Column(modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}) {
    Text(displayLabel, style = MaterialTheme.typography.titleSmall)
    Switch(checked = switchValue, onCheckedChange = { values[config.key.label] = it })
  }
}

/**
 * Composable function to display a row with a segmented button.
 *
 * This function renders a row containing a label and a segmented button, allowing users to select
 * one or more options from a list.
 */
@Composable
fun SegmentedButtonRow(config: SegmentedButtonConfig, values: SnapshotStateMap<String, Any>) {
  val selectedOptions: List<String> = remember { (values[config.key.label] as String).split(",") }
  var selectionStates: List<Boolean> by remember {
    mutableStateOf(
      List(config.options.size) { index -> selectedOptions.contains(config.options[index]) }
    )
  }

  Column(modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}) {
    val labelText =
      if (config.key == ConfigKeys.ACCELERATOR && config.allowMultiple) {
        "Supported accelerators"
      } else {
        config.key.label
      }
    Text(labelText, style = MaterialTheme.typography.titleSmall)
    MultiChoiceSegmentedButtonRow {
      config.options.forEachIndexed { index, label ->
        SegmentedButton(
          shape = SegmentedButtonDefaults.itemShape(index = index, count = config.options.size),
          onCheckedChange = {
            var newSelectionStates = selectionStates.toMutableList()
            val selectedCount = newSelectionStates.count { it }

            // Single select.
            if (!config.allowMultiple) {
              if (!newSelectionStates[index]) {
                newSelectionStates = MutableList(config.options.size) { it == index }
              }
            }
            // Multiple select.
            else {
              if (!(selectedCount == 1 && newSelectionStates[index])) {
                newSelectionStates[index] = !newSelectionStates[index]
              }
            }
            selectionStates = newSelectionStates

            values[config.key.label] =
              config.options
                .filterIndexed { index, option -> selectionStates[index] }
                .joinToString(",")
          },
          checked = selectionStates[index],
          label = { Text(label) },
        )
      }
    }
    val selectedLabel = config.options.filterIndexed { i, _ -> selectionStates[i] }.firstOrNull() ?: ""
    if (selectedLabel.equals("NPU", ignoreCase = true)) {
      Text(
        "Experimental: requires NPU-capable hardware on this device",
        color = MaterialTheme.colorScheme.error,
        style = MaterialTheme.typography.bodySmall,
        modifier = Modifier.padding(top = 4.dp),
      )
    }
  }
}

/**
 * Composable function to display a row with a bottom sheet selector.
 *
 * This function renders a row containing a label and a button, allowing users to select an option
 * from a bottom sheet.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BottomSheetSelectorRow(
  config: BottomSheetSelectorConfig,
  values: SnapshotStateMap<String, Any>,
  showLabel: Boolean = true,
  onSelected: (BottomSheetSelectorItem) -> Unit = {},
) {
  var selectedOption by remember {
    mutableStateOf(
      if (config.options.isEmpty()) {
        null
      } else {
        config.options.find { it.label == config.defaultValue }
      }
    )
  }
  var showBottomSheet by remember { mutableStateOf(false) }
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  val scope = rememberCoroutineScope()

  Column(
    modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
    verticalArrangement = Arrangement.spacedBy(4.dp),
  ) {
    if (showLabel) {
      Text(config.key.label, style = MaterialTheme.typography.titleSmall)
    }
    Row(
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
      modifier =
        Modifier.height(40.dp)
          .clip(CircleShape)
          .clickable { showBottomSheet = true }
          .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
          .padding(start = 12.dp, end = 8.dp),
    ) {
      Text(
        selectedOption?.label ?: "-",
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.weight(1f),
        maxLines = 1,
        overflow = TextOverflow.MiddleEllipsis,
      )
      Icon(
        Icons.Rounded.ArrowDropDown,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurface,
      )
    }
  }

  if (showBottomSheet) {
    ModalBottomSheet(
      onDismissRequest = { showBottomSheet = false },
      sheetState = sheetState,
      containerColor = MaterialTheme.colorScheme.surface,
    ) {
      Column(modifier = Modifier.fillMaxWidth()) {
        val titleResId = config.bottomSheetTitleResId
        if (titleResId != null) {
          Text(
            stringResource(titleResId),
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(16.dp),
          )
        }
        LazyColumn {
          items(config.options) { option ->
            Row(
              modifier =
                Modifier.clickable {
                    selectedOption = option
                    values[config.key.label] = option.label
                    onSelected(option)
                    scope.launch {
                      delay(200)
                      sheetState.hide()
                      showBottomSheet = false
                    }
                  }
                  .padding(horizontal = 16.dp, vertical = 12.dp)
                  .fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
              Icon(
                Icons.Rounded.CheckCircle,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.alpha(if (option == selectedOption) 1f else 0f),
              )
              Text(
                option.label,
                color = MaterialTheme.colorScheme.onSurface,
                style = MaterialTheme.typography.labelLarge,
              )
            }
          }
        }
      }
    }
  }
}

data class SavedSystemPrompt(
  val id: String = java.util.UUID.randomUUID().toString(),
  val title: String,
  val prompt: String,
)

private fun loadSavedSystemPrompts(context: Context): List<SavedSystemPrompt> {
  val raw = context.getSharedPreferences("box_settings", Context.MODE_PRIVATE)
    .getString("saved_system_prompts", null) ?: return emptyList()
  return try {
    val arr = org.json.JSONArray(raw)
    buildList {
      for (i in 0 until arr.length()) {
        val obj = arr.optJSONObject(i) ?: continue
        val title = obj.optString("title", "")
        val prompt = obj.optString("prompt", "")
        if (title.isNotEmpty() || prompt.isNotEmpty()) {
          add(
            SavedSystemPrompt(
              id = obj.optString("id", java.util.UUID.randomUUID().toString()),
              title = title,
              prompt = prompt,
            )
          )
        }
      }
    }
  } catch (_: Exception) {
    emptyList()
  }
}

private fun saveSavedSystemPrompts(context: Context, prompts: List<SavedSystemPrompt>) {
  val arr = org.json.JSONArray()
  for (p in prompts) {
    arr.put(
      org.json.JSONObject().apply {
        put("id", p.id)
        put("title", p.title)
        put("prompt", p.prompt)
      }
    )
  }
  context.getSharedPreferences("box_settings", Context.MODE_PRIVATE)
    .edit()
    .putString("saved_system_prompts", arr.toString())
    .apply()
}

fun saveModelDefaults(context: Context, modelName: String, values: Map<String, Any>) {
  val obj = org.json.JSONObject()
  for ((k, v) in values) {
    obj.put(k, v)
  }
  context.getSharedPreferences("box_settings", Context.MODE_PRIVATE)
    .edit()
    .putString("model_defaults_$modelName", obj.toString())
    .apply()
}

fun saveModelAcceleratorDefault(context: Context, modelName: String, acceleratorLabel: String) {
  val prefs = context.getSharedPreferences("box_settings", Context.MODE_PRIVATE)
  val raw = prefs.getString("model_defaults_$modelName", null)
  val obj = try {
    if (raw != null) org.json.JSONObject(raw) else org.json.JSONObject()
  } catch (_: Exception) {
    org.json.JSONObject()
  }
  obj.put(ConfigKeys.ACCELERATOR.label, acceleratorLabel)
  prefs.edit().putString("model_defaults_$modelName", obj.toString()).apply()
}

fun applySavedModelDefaults(context: Context, model: Model) {
  val raw = context.getSharedPreferences("box_settings", Context.MODE_PRIVATE)
    .getString("model_defaults_${model.name}", null) ?: return
  try {
    val obj = org.json.JSONObject(raw)
    obj.optString("__display_name", "").takeIf { it.isNotEmpty() }?.let {
      model.displayName = it
    }
    obj.optString("__accelerators", "").takeIf { it.isNotEmpty() }?.let { rawAcc ->
      val parsed = rawAcc.split(",").mapNotNull { label ->
        Accelerator.entries.find { it.label.equals(label.trim(), ignoreCase = true) }
      }
      if (parsed.isNotEmpty()) {
        applyModelAccelerators(model, parsed)
      }
    }
    val updated = model.configValues.toMutableMap()
    for (config in model.configs) {
      val key = config.key.label
      if (obj.has(key)) {
        val rawVal = obj.get(key)
        val targetType = if (config is NumberSliderConfig) ValueType.FLOAT else config.valueType
        val converted = convertValueToTargetType(value = rawVal, valueType = targetType)
        if (targetType == ValueType.STRING || converted !is String) {
          updated[key] = converted
        }
      }
    }
    model.configValues = updated
  } catch (e: Exception) {
    Log.w(TAG, "Failed to apply saved defaults for ${model.name}", e)
  }
}

fun saveModelSystemPrompt(context: Context, modelName: String, systemPrompt: String) {
  context.getSharedPreferences("box_settings", Context.MODE_PRIVATE)
    .edit()
    .putString("model_system_prompt_$modelName", systemPrompt)
    .apply()
}

fun loadModelSystemPrompt(context: Context, modelName: String): String {
  return context.getSharedPreferences("box_settings", Context.MODE_PRIVATE)
    .getString("model_system_prompt_$modelName", "") ?: ""
}

fun applyModelAccelerators(model: Model, newAccelerators: List<Accelerator>) {
  if (newAccelerators.isEmpty()) return
  val sorted = newAccelerators.sortedBy { it.ordinal }
  model.accelerators = sorted
  val labels = sorted.map { it.label }
  model.configs = model.configs.map { cfg ->
    if (cfg is SegmentedButtonConfig && cfg.key == ConfigKeys.ACCELERATOR) {
      val current = model.configValues[cfg.key.label]?.toString()
      val defaultOpt = if (current != null && labels.contains(current)) current else labels.first()
      SegmentedButtonConfig(
        key = cfg.key,
        defaultValue = defaultOpt,
        options = labels,
        allowMultiple = cfg.allowMultiple,
      )
    } else {
      cfg
    }
  }
  val curAcc = model.configValues[ConfigKeys.ACCELERATOR.label]?.toString()
  if (curAcc == null || !labels.contains(curAcc)) {
    val updated = model.configValues.toMutableMap()
    updated[ConfigKeys.ACCELERATOR.label] = labels.first()
    model.configValues = updated
  }
}
