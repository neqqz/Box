package com.google.ai.edge.gallery.ui.translator

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.google.ai.edge.gallery.customtasks.common.CustomTask
import com.google.ai.edge.gallery.data.BuiltInTaskId
import com.google.ai.edge.gallery.data.Category
import com.google.ai.edge.gallery.data.Model
import com.google.ai.edge.gallery.data.Task
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope

@Composable
fun TranslatorScreen(viewModel: TranslatorViewModel = hiltViewModel()) {
  val context = LocalContext.current
  val uiState by viewModel.uiState.collectAsState()
  var inputA by remember { mutableStateOf("") }
  var menuA by remember { mutableStateOf(false) }
  var menuB by remember { mutableStateOf(false) }

  LaunchedEffect(Unit) {
    viewModel.initPreferences(context)
  }

  Column(
    modifier = Modifier.fillMaxSize().padding(16.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Box {
        OutlinedButton(onClick = { menuA = true }) { Text(uiState.langA.name) }
        DropdownMenu(expanded = menuA, onDismissRequest = { menuA = false }) {
          SUPPORTED_TRANSLATOR_LANGUAGES.forEach { lang ->
            DropdownMenuItem(
              text = { Text(lang.name) },
              onClick = {
                viewModel.setLanguage(context, TranslatorTurnSide.A, lang)
                menuA = false
              },
            )
          }
        }
      }
      IconButton(onClick = { viewModel.swapLanguages(context) }) {
        Icon(Icons.Rounded.SwapHoriz, contentDescription = "Swap languages")
      }
      Box {
        OutlinedButton(onClick = { menuB = true }) { Text(uiState.langB.name) }
        DropdownMenu(expanded = menuB, onDismissRequest = { menuB = false }) {
          SUPPORTED_TRANSLATOR_LANGUAGES.forEach { lang ->
            DropdownMenuItem(
              text = { Text(lang.name) },
              onClick = {
                viewModel.setLanguage(context, TranslatorTurnSide.B, lang)
                menuB = false
              },
            )
          }
        }
      }
    }

    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Text("Auto-speak translations", style = MaterialTheme.typography.bodyMedium)
      Switch(checked = uiState.autoSpeak, onCheckedChange = { viewModel.setAutoSpeak(it, context) })
    }

    OutlinedTextField(
      value = inputA,
      onValueChange = { inputA = it },
      modifier = Modifier.fillMaxWidth(),
      label = { Text("Text in ${uiState.langA.name}") },
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      Button(
        onClick = {
          if (inputA.isNotBlank()) {
            viewModel.speak(context, inputA, uiState.langA.code)
          }
        },
      ) {
        Icon(Icons.Rounded.VolumeUp, contentDescription = null)
        Text(" Speak (${uiState.langA.code})")
      }
      OutlinedButton(onClick = { viewModel.clearTurns() }) {
        Text("Clear")
      }
    }

    LazyColumn(
      modifier = Modifier.weight(1f),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      items(uiState.turns, key = { it.id }) { turn ->
        Card(modifier = Modifier.fillMaxWidth()) {
          Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(turn.sourceText, fontWeight = FontWeight.Medium)
            Text(turn.translatedText, color = MaterialTheme.colorScheme.primary)
          }
        }
      }
    }
  }
}

class TranslatorTask @Inject constructor() : CustomTask {
  override val task: Task = Task(
    id = BuiltInTaskId.TRANSLATOR,
    label = "Live Translator",
    category = Category.VOICE,
    icon = Icons.Outlined.Translate,
    description = "Two people, two languages — Box interprets both ways offline.",
    shortDescription = "Speak across languages",
    models = mutableListOf(
      Model(
        name = "On-Device Translator",
        info = "Offline two-way speech & text translator.",
        sizeInBytes = 0L,
        showBenchmarkButton = false,
        showRunAgainButton = false,
      )
    ),
  )

  override fun initializeModelFn(
    context: Context,
    coroutineScope: CoroutineScope,
    model: Model,
    onDone: (String) -> Unit,
  ) {
    model.instance = "translator_ready"
    onDone("")
  }

  override fun cleanUpModelFn(
    context: Context,
    coroutineScope: CoroutineScope,
    model: Model,
    onDone: () -> Unit,
  ) {
    onDone()
  }

  @Composable
  override fun MainScreen(data: Any) {
    TranslatorScreen()
  }
}

@Module
@InstallIn(SingletonComponent::class)
internal object TranslatorTaskModule {
  @Provides
  @IntoSet
  fun provideTask(): CustomTask = TranslatorTask()
}
