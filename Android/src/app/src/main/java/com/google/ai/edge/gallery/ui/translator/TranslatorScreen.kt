package com.google.ai.edge.gallery.ui.translator

import android.content.Context
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.text.font.FontStyle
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
private fun TranslatorLanguagePicker(
  label: String,
  selected: TranslatorLanguage,
  enabled: Boolean,
  modifier: Modifier = Modifier,
  onSelect: (TranslatorLanguage) -> Unit,
) {
  var expanded by remember { mutableStateOf(false) }
  Box(modifier = modifier) {
    OutlinedButton(
      onClick = { expanded = true },
      modifier = Modifier.fillMaxWidth(),
      enabled = enabled,
    ) {
      Text(
        text = "$label · ${selected.name}",
        maxLines = 1,
        style = MaterialTheme.typography.labelMedium,
      )
    }
    DropdownMenu(
      expanded = expanded,
      onDismissRequest = { if (enabled) expanded = false },
    ) {
      SUPPORTED_TRANSLATOR_LANGUAGES.forEach { lang ->
        DropdownMenuItem(
          text = { Text(lang.name) },
          onClick = {
            onSelect(lang)
            expanded = false
          },
        )
      }
    }
  }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TranslatorTurnCard(
  turn: TranslatorTurn,
  sourceLang: String,
  targetLang: String,
  onCopy: () -> Unit,
  onSpeak: () -> Unit,
) {
  val isSideA = turn.side == TranslatorTurnSide.A
  val canSpeak = !turn.isStreaming && turn.translatedText.isNotBlank()
  Card(
    modifier = Modifier
      .fillMaxWidth()
      .combinedClickable(enabled = canSpeak, onClick = {}, onLongClick = onCopy),
    colors = CardDefaults.cardColors(
      containerColor = if (isSideA) {
        MaterialTheme.colorScheme.primaryContainer
      } else {
        MaterialTheme.colorScheme.secondaryContainer
      }
    ),
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(start = 12.dp, top = 12.dp, end = 0.dp, bottom = 12.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Column(
        modifier = Modifier.weight(1f),
        verticalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        Text(
          text = "${if (isSideA) "A" else "B"} · $sourceLang → $targetLang",
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (turn.translatedText.isEmpty() && !turn.isStreaming) {
          Text(
            text = "Translating…",
            style = MaterialTheme.typography.bodyMedium,
            fontStyle = FontStyle.Italic,
          )
        } else {
          Text(
            text = turn.translatedText.ifEmpty { turn.sourceText },
            style = MaterialTheme.typography.bodyLarge,
          )
        }
      }
      if (canSpeak) {
        IconButton(onClick = onSpeak) {
          Icon(Icons.Rounded.VolumeUp, contentDescription = "Speak")
        }
      }
    }
  }
}

@Composable
private fun TranslatorMicButton(
  label: String,
  isRecording: Boolean,
  enabled: Boolean,
  modifier: Modifier = Modifier,
  onClick: () -> Unit,
) {
  Button(
    onClick = onClick,
    modifier = modifier.height(56.dp),
    enabled = enabled || isRecording,
    colors = if (isRecording) {
      ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
    } else {
      ButtonDefaults.buttonColors()
    },
  ) {
    Icon(
      imageVector = if (isRecording) Icons.Rounded.Stop else Icons.Rounded.Mic,
      contentDescription = null,
      modifier = Modifier.size(20.dp),
    )
    Spacer(Modifier.width(8.dp))
    Text(label, maxLines = 1)
  }
}

@Composable
fun TranslatorScreen(viewModel: TranslatorViewModel = hiltViewModel()) {
  val context = LocalContext.current
  val uiState by viewModel.uiState.collectAsState()
  val listState = rememberLazyListState()
  val isIdle = !uiState.isTranslating && uiState.activeSide == null

  LaunchedEffect(Unit) {
    viewModel.initPreferences(context)
  }

  LaunchedEffect(uiState.turns.size, uiState.turns.lastOrNull()?.translatedText) {
    if (uiState.turns.isNotEmpty()) {
      listState.animateScrollToItem(uiState.turns.lastIndex)
    }
  }

  Column(
    modifier = Modifier
      .fillMaxSize()
      .padding(16.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      TranslatorLanguagePicker(
        label = "Person A",
        selected = uiState.langA,
        enabled = isIdle,
        modifier = Modifier.weight(1f),
        onSelect = { viewModel.setLanguage(context, TranslatorTurnSide.A, it) },
      )
      IconButton(
        onClick = { viewModel.swapLanguages(context) },
        enabled = isIdle,
      ) {
        Icon(Icons.Rounded.SwapHoriz, contentDescription = "Swap languages")
      }
      TranslatorLanguagePicker(
        label = "Person B",
        selected = uiState.langB,
        enabled = isIdle,
        modifier = Modifier.weight(1f),
        onSelect = { viewModel.setLanguage(context, TranslatorTurnSide.B, it) },
      )
    }

    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(16.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Switch(
          checked = uiState.autoMode,
          onCheckedChange = { viewModel.setAutoMode(context, it) },
        )
        Text("Auto conversation", style = MaterialTheme.typography.labelMedium)
      }
      Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Switch(
          checked = uiState.autoSpeak,
          onCheckedChange = { viewModel.setAutoSpeak(it, context) },
        )
        Text("Speak", style = MaterialTheme.typography.labelMedium)
      }
    }

    LazyColumn(
      state = listState,
      modifier = Modifier
        .weight(1f)
        .fillMaxWidth(),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      items(uiState.turns, key = { it.id }) { turn ->
        val src = if (turn.side == TranslatorTurnSide.A) uiState.langA else uiState.langB
        val dst = if (turn.side == TranslatorTurnSide.A) uiState.langB else uiState.langA
        TranslatorTurnCard(
          turn = turn,
          sourceLang = src.name,
          targetLang = dst.name,
          onCopy = {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
            cm.setPrimaryClip(android.content.ClipData.newPlainText("Translation", turn.translatedText))
          },
          onSpeak = { viewModel.speak(context, turn.translatedText, dst.code) },
        )
      }
    }

    if (uiState.statusMessage.isNotEmpty()) {
      Text(
        text = uiState.statusMessage,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.primary,
      )
    }

    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(10.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      TranslatorMicButton(
        label = uiState.langA.name,
        isRecording = uiState.activeSide == TranslatorTurnSide.A,
        enabled = isIdle,
        modifier = Modifier.weight(1f),
        onClick = { viewModel.speak(context, uiState.turns.lastOrNull()?.translatedText ?: "", uiState.langA.code) },
      )
      TranslatorMicButton(
        label = uiState.langB.name,
        isRecording = uiState.activeSide == TranslatorTurnSide.B,
        enabled = isIdle,
        modifier = Modifier.weight(1f),
        onClick = { viewModel.speak(context, uiState.turns.lastOrNull()?.translatedText ?: "", uiState.langB.code) },
      )
      IconButton(
        onClick = { viewModel.clearTurns() },
        enabled = uiState.turns.isNotEmpty() && isIdle,
      ) {
        Icon(Icons.Rounded.Delete, contentDescription = "Clear conversation")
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
