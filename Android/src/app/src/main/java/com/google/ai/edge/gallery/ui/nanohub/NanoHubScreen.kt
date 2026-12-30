package com.google.ai.edge.gallery.ui.nanohub

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.outlined.AccessibilityNew
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.Chat
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DocumentScanner
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.Face
import androidx.compose.material.icons.outlined.FaceRetouchingNatural
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.Grain
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.Label
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material.icons.outlined.Spellcheck
import androidx.compose.material.icons.outlined.Summarize
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.FilledTonalButton
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.fillMaxHeight
import com.google.ai.edge.gallery.rag.DocumentParser
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.animation.Crossfade
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.CancellationException
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.google.ai.edge.gallery.engine.MlKitVisionHelper
import com.google.ai.edge.gallery.engine.NanoGenAi
import kotlinx.coroutines.launch

enum class NanoHubTool(
  val title: String,
  val description: String,
  val icon: ImageVector,
  val requiresNano: Boolean,
) {
  SUMMARIZE(
    "Summarize",
    "Condense articles & conversations into bullet points",
    Icons.Outlined.Summarize,
    true,
  ),
  PROOFREAD(
    "Proofread",
    "Fix grammar and spelling errors",
    Icons.Outlined.Spellcheck,
    true,
  ),
  REWRITE(
    "Rewrite",
    "Rephrase text in different tones or styles",
    Icons.Outlined.AutoFixHigh,
    true,
  ),
  DESCRIBE(
    "Describe Image",
    "Generate a description of a photo",
    Icons.Outlined.Image,
    true,
  ),
  PROMPT(
    "Custom Prompt",
    "Send a custom prompt to Gemini Nano",
    Icons.Outlined.Tune,
    true,
  ),
  CHAT(
    "Nano Chat",
    "Multi-turn conversation with Gemini Nano, accelerated on-device via NPU/TPU",
    Icons.Outlined.Forum,
    true,
  ),
  SPEECH(
    "Speech → Text",
    "Transcribe speech using on-device model",
    Icons.Outlined.Mic,
    true,
  ),
  SCAN_TEXT(
    "Scan Text",
    "Extract text from an image (OCR)",
    Icons.Outlined.DocumentScanner,
    false,
  ),
  SCAN_BARCODE(
    "Scan Barcode",
    "Decode QR codes and barcodes",
    Icons.Outlined.QrCodeScanner,
    false,
  ),
  LABEL_IMAGE(
    "Label Image",
    "Identify objects and scenes in a photo",
    Icons.Outlined.Label,
    false,
  ),
  DETECT_FACE(
    "Detect Faces",
    "Find and analyse faces in an image",
    Icons.Outlined.Face,
    false,
  ),
  POSE(
    "Pose Detection",
    "Track body pose landmarks",
    Icons.Outlined.AccessibilityNew,
    false,
  ),
  FACE_MESH(
    "Face Mesh",
    "468-point face mesh overlay",
    Icons.Outlined.Grain,
    false,
  ),
}

private data class NanoChatMessage(val isUser: Boolean, val text: String)

@Composable
fun NanoHubScreen() {
  val context = LocalContext.current
  var activeTool by remember { mutableStateOf<NanoHubTool?>(null) }
  var nanoStatus by remember { mutableStateOf("Checking AICore / Gemini Nano status...") }
  var showInfoDialog by remember { mutableStateOf(false) }
  var cameraMode by remember { mutableStateOf(false) }
  var chatResetKey by remember { mutableIntStateOf(0) }
  var chatStarted by remember { mutableStateOf(false) }
  var warming by remember { mutableStateOf(true) }
  var warmupAttempt by remember { mutableIntStateOf(0) }
  val promptReady = !warming && nanoStatus.startsWith("Available")
  val nanoUnavailable = nanoStatus.startsWith("Unavailable")

  val nano = remember { NanoGenAi(context.applicationContext) }
  LaunchedEffect(nano, warmupAttempt) {
    nanoStatus = nano.warmup()
    warming = false
  }
  LaunchedEffect(nano) {
    try {
      awaitCancellation()
    } finally {
      nano.close()
    }
  }

  BackHandler(enabled = activeTool != null) {
    activeTool = null
    chatStarted = false
  }

  Crossfade(targetState = activeTool, animationSpec = tween(220), label = "Nano tool") { currentTool ->
    Column(modifier = Modifier.fillMaxSize()) {
      if (currentTool == null) {
        NanoHubHome(
          onShowInfo = { showInfoDialog = true },
          onSelectTool = { activeTool = it },
        )
      } else {
        val isVision = !currentTool.requiresNano
        Surface(
          tonalElevation = 2.dp,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(4.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            TextButton(onClick = { activeTool = null; chatStarted = false }) {
              Text("← Back")
            }
            Text(
              text = currentTool.title,
              style = MaterialTheme.typography.titleMedium,
              modifier = Modifier.weight(1f).padding(start = 4.dp),
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            if (isVision) {
              FilterChip(
                selected = !cameraMode,
                onClick = { cameraMode = false },
                label = {
                  Text(
                    "Image",
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                  )
                },
              )
              Spacer(modifier = Modifier.width(6.dp))
              FilterChip(
                selected = cameraMode,
                onClick = { cameraMode = true },
                label = {
                  Text(
                    "Camera",
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                  )
                },
              )
            } else if (currentTool == NanoHubTool.CHAT) {
              TextButton(onClick = { chatResetKey++; chatStarted = true }) { Text("New Chat") }
            }
          }
        }

        if (currentTool.requiresNano && nanoUnavailable) {
          NanoBanner(
            when (currentTool) {
              NanoHubTool.PROMPT ->
                "Not available. Requires a Pixel 9+/10/11 or recent Samsung, Xiaomi, OnePlus, OPPO or vivo flagship with AICore and a locked bootloader."
              NanoHubTool.SPEECH -> "Not available on this device. Advanced mode requires Pixel 10 with AICore."
              else ->
                "Not available on this device. Requires a Pixel 9+/10/11 or recent Samsung, Xiaomi, OnePlus, OPPO or vivo flagship with AICore and a locked bootloader."
            }
          )
        }
        if ((currentTool == NanoHubTool.CHAT || currentTool == NanoHubTool.PROMPT) && !promptReady) {
          if (!nanoUnavailable) NanoBanner(nanoStatus)
          if (!warming) {
            TextButton(onClick = {
              warming = true
              nanoStatus = "Initializing model…"
              warmupAttempt++
            }) { Text("Retry") }
          }
        } else when (currentTool) {
          NanoHubTool.SUMMARIZE,
          NanoHubTool.PROOFREAD,
          NanoHubTool.REWRITE,
          NanoHubTool.PROMPT -> NanoTextToolView(nano, tool = currentTool, context = context)
          NanoHubTool.CHAT ->
            Crossfade(chatStarted, label = "Nano chat") { started ->
              if (!started) {
                NanoChatEmpty(onStart = { chatStarted = true })
              } else {
                key(chatResetKey) { NanoChatView(nano) }
              }
            }
          NanoHubTool.SPEECH -> if (!nanoUnavailable) NanoSpeechView(context = context)
          NanoHubTool.DESCRIBE -> {
            TabRow(selectedTabIndex = if (cameraMode) 1 else 0) {
              Tab(selected = !cameraMode, onClick = { cameraMode = false }, text = { Text("Gallery") })
              Tab(selected = cameraMode, onClick = { cameraMode = true }, text = { Text("Live Camera") })
            }
            NanoVisionToolView(nano, tool = currentTool, context = context, cameraMode = cameraMode)
          }
          NanoHubTool.SCAN_TEXT,
          NanoHubTool.SCAN_BARCODE,
          NanoHubTool.LABEL_IMAGE,
          NanoHubTool.DETECT_FACE,
          NanoHubTool.POSE,
          NanoHubTool.FACE_MESH -> NanoVisionToolView(nano, tool = currentTool, context = context, cameraMode = cameraMode)
        }
      }
    }
  }

  if (showInfoDialog) {
    AlertDialog(
      onDismissRequest = { showInfoDialog = false },
      title = { Text("Device requirements") },
      text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
          Text("These features run Gemini Nano entirely on your device via AICore — nothing leaves your phone.")
          Text("Requires a Pixel 9+/10/11, or a recent Samsung, Xiaomi, OnePlus, OPPO or vivo flagship with AICore — and a locked bootloader.")
          Text("First use: AICore downloads the Gemini Nano model in the background (~1–2 GB), once. Requires Wi-Fi and charging — it won't download on mobile data.")
          Text("Model capabilities:\n• Pixel 11 (Nano v4) / Pixel 10 (Nano v3) — up to ~8,000 tokens of input context\n• Pixel 9 (Nano v2) — up to ~4,000 tokens of input context")
          Text("Each response is up to 4,096 tokens. The large input context enables multi-turn chat and long document summarisation.")
          Text("ML Kit Vision tools work offline on all devices.")
          Text("Status: $nanoStatus")
          com.google.ai.edge.gallery.engine.NanoVersion.label()?.let { Text("Device: $it") }
        }
      },
      confirmButton = {
        TextButton(onClick = { showInfoDialog = false }) {
          Text("OK")
        }
      },
    )
  }
}

@Composable
private fun NanoHubHome(
  onShowInfo: () -> Unit,
  onSelectTool: (NanoHubTool) -> Unit,
) {
  val genAiTools = remember { NanoHubTool.entries.filter { it.requiresNano } }
  val visionTools = remember { NanoHubTool.entries.filter { !it.requiresNano } }
  val bottomBarPadding = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

  LazyColumn(
    modifier = Modifier.fillMaxSize(),
    contentPadding = PaddingValues(
      start = 12.dp,
      top = 12.dp,
      end = 12.dp,
      bottom = bottomBarPadding + 12.dp,
    ),
    verticalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    item {
      Column {
        Row(
          modifier = Modifier.padding(4.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            "AI Generation",
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.SemiBold,
            style = MaterialTheme.typography.titleSmall,
          )
          IconButton(
            onClick = onShowInfo,
            modifier = Modifier.size(28.dp),
          ) {
            Icon(
              Icons.Outlined.Info,
              contentDescription = "Device requirements",
              modifier = Modifier.size(14.dp),
              tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
        Spacer(modifier = Modifier.height(8.dp))
      }
    }
    items(genAiTools.chunked(2)) { row -> NanoToolRow(row, onSelectTool) }
    item {
      Column {
        Spacer(modifier = Modifier.height(8.dp))
        Row(
          modifier = Modifier.fillMaxWidth().padding(4.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            "Vision",
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.SemiBold,
            style = MaterialTheme.typography.titleSmall,
          )
          Spacer(modifier = Modifier.weight(1f))
          IconButton(
            onClick = onShowInfo,
            modifier = Modifier.size(28.dp),
          ) {
            Icon(
              Icons.Outlined.Tune,
              contentDescription = "Live vision settings",
              modifier = Modifier.size(16.dp),
              tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
        Text(
          "Works on all Android devices",
          modifier = Modifier.padding(horizontal = 4.dp),
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
    items(visionTools.chunked(2)) { row -> NanoToolRow(row, onSelectTool) }
  }
}

@Composable
private fun NanoToolRow(tools: List<NanoHubTool>, onSelect: (NanoHubTool) -> Unit) {
  Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
    tools.forEach { NanoToolCard(it, { onSelect(it) }, Modifier.weight(1f)) }
    if (tools.size == 1) Spacer(modifier = Modifier.weight(1f))
  }
}

@Composable
private fun NanoToolCard(tool: NanoHubTool, onClick: () -> Unit, modifier: Modifier = Modifier) {
  Card(
    onClick = onClick,
    modifier = modifier,
    shape = RoundedCornerShape(12.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
  ) {
    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
      Icon(
        tool.icon,
        contentDescription = null,
        modifier = Modifier.size(24.dp),
        tint = MaterialTheme.colorScheme.primary,
      )
      Text(
        tool.title,
        fontWeight = FontWeight.Medium,
        style = MaterialTheme.typography.labelLarge,
      )
      Text(
        tool.description,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}

@Composable
private fun NanoBanner(text: String) {
  Surface(color = MaterialTheme.colorScheme.errorContainer, modifier = Modifier.fillMaxWidth()) {
    Text(
      text,
      color = MaterialTheme.colorScheme.onErrorContainer,
      style = MaterialTheme.typography.bodySmall,
      modifier = Modifier.padding(12.dp),
    )
  }
}

@Composable
private fun NanoChatEmpty(onStart: () -> Unit) {
  Column(
    modifier = Modifier.fillMaxSize(),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.Center,
  ) {
    Icon(
      Icons.Outlined.Forum,
      contentDescription = null,
      modifier = Modifier.size(64.dp),
      tint = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(modifier = Modifier.height(16.dp))
    Text(
      "No conversations yet",
      style = MaterialTheme.typography.titleMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(modifier = Modifier.height(16.dp))
    FilledTonalButton(onClick = onStart) { Text("Start a conversation") }
  }
}

@Composable
private fun NanoTextToolView(nano: NanoGenAi, tool: NanoHubTool, context: Context) {
  val scope = rememberCoroutineScope()
  var inputText by remember(tool) { mutableStateOf("") }
  var outputText by remember(tool) { mutableStateOf("") }
  var isRunning by remember(tool) { mutableStateOf(false) }
  var pickedImage by remember(tool) { mutableStateOf<Bitmap?>(null) }
  val tones = remember { listOf("Elaborate", "Shorten", "Friendly", "Professional", "Rephrase", "Emojify") }
  var selectedTone by remember(tool) { mutableStateOf(tones.first()) }

  val prepared = toolReady(tool, selectedTone) {
    when (tool) {
      NanoHubTool.SUMMARIZE -> nano.prepareSummarizer()
      NanoHubTool.PROOFREAD -> nano.prepareProofreader()
      NanoHubTool.REWRITE -> nano.prepareRewriter(selectedTone)
      else -> ""
    }
  }

  val docLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
    if (uri != null) {
      scope.launch {
        val text = try {
          DocumentParser(context.applicationContext).extractText(uri)
        } catch (e: Exception) {
          Toast.makeText(context, "Couldn't read document: ${e.message}", Toast.LENGTH_SHORT).show()
          ""
        }
        if (text.isNotBlank()) inputText = if (inputText.isBlank()) text else inputText + "\n\n" + text
      }
    }
  }
  val imageLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
    if (uri != null) {
      val src = ImageDecoder.createSource(context.contentResolver, uri)
      pickedImage = ImageDecoder.decodeBitmap(src).copy(Bitmap.Config.ARGB_8888, false)
    }
  }

  Column(
    modifier = Modifier
      .fillMaxSize()
      .verticalScroll(rememberScrollState())
      .padding(12.dp),
    verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    if (tool == NanoHubTool.PROMPT) {
      Button(
        onClick = { imageLauncher.launch("image/*") },
        modifier = Modifier.fillMaxWidth(),
      ) { Text("Pick Image") }
      pickedImage?.let {
        Image(
          bitmap = it.asImageBitmap(),
          contentDescription = null,
          modifier = Modifier.fillMaxWidth().heightIn(max = 200.dp).clip(RoundedCornerShape(8.dp)),
          contentScale = ContentScale.Fit,
        )
      }
    }
    if (tool == NanoHubTool.REWRITE) {
      Row(
        modifier = Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        tones.forEach { tone ->
          FilterChip(
            selected = selectedTone == tone,
            enabled = !isRunning,
            onClick = { selectedTone = tone },
            label = { Text(tone, maxLines = 1, softWrap = false) },
          )
        }
      }
    }
    TextButton(
      onClick = { docLauncher.launch(arrayOf("application/pdf", "text/plain", "text/markdown", "text/*")) },
      modifier = Modifier.align(Alignment.CenterHorizontally),
    ) {
      Icon(Icons.Outlined.AttachFile, contentDescription = null, modifier = Modifier.size(16.dp))
      Text("  Attach Document (PDF / TXT / MD)", style = MaterialTheme.typography.labelMedium)
    }

    OutlinedTextField(
      value = inputText,
      onValueChange = { inputText = it },
      placeholder = {
        Text(
          when (tool) {
            NanoHubTool.SUMMARIZE -> "Paste text to summarize…"
            NanoHubTool.PROOFREAD -> "Paste text to proofread…"
            NanoHubTool.REWRITE -> "Paste text to rewrite…"
            else -> "Enter your prompt…"
          }
        )
      },
      modifier = Modifier.fillMaxWidth().heightIn(min = 140.dp),
      maxLines = 10,
    )

    AnimatedVisibility(visible = outputText.isNotEmpty()) {
      NanoResultCard(text = outputText, context = context)
    }

    Button(
      onClick = {
        val trimmed = inputText.trim()
        if (trimmed.isEmpty()) return@Button
        scope.launch {
          isRunning = true
          outputText = when (tool) {
            NanoHubTool.SUMMARIZE -> nano.summarize(trimmed)
            NanoHubTool.PROOFREAD -> nano.proofread(trimmed)
            NanoHubTool.REWRITE -> nano.rewrite(trimmed, selectedTone)
            else -> nano.generate(trimmed, pickedImage)
          }
          isRunning = false
        }
      },
      enabled = prepared && inputText.isNotBlank() && !isRunning,
      modifier = Modifier.fillMaxWidth(),
    ) {
      if (isRunning) {
        CircularProgressIndicator(
          modifier = Modifier.size(16.dp),
          color = MaterialTheme.colorScheme.primary,
          strokeWidth = 2.dp,
        )
      } else {
        Text(if (tool == NanoHubTool.PROMPT) "Run Prompt" else "Run")
      }
    }

    Spacer(modifier = Modifier.height(12.dp))
  }
}

@Composable
private fun NanoChatView(nano: NanoGenAi) {
  val scope = rememberCoroutineScope()
  val messages = remember { mutableStateListOf<NanoChatMessage>() }
  var input by remember { mutableStateOf("") }
  var isSending by remember { mutableStateOf(false) }

  Column(modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.End,
    ) {
      if (messages.isNotEmpty()) {
        TextButton(onClick = { messages.clear() }, enabled = !isSending) {
          Text("Clear chat")
        }
      }
    }

    LazyColumn(
      modifier = Modifier.weight(1f).fillMaxWidth(),
      verticalArrangement = Arrangement.spacedBy(8.dp),
      contentPadding = PaddingValues(vertical = 8.dp),
    ) {
      if (messages.isEmpty()) {
        item {
          Box(
            modifier = Modifier.fillParentMaxWidth().padding(vertical = 32.dp),
            contentAlignment = Alignment.Center,
          ) {
            Text(
              "Start a conversation",
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }
      items(messages) { msg ->
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = if (msg.isUser) Arrangement.End else Arrangement.Start,
        ) {
          Surface(
            color = if (msg.isUser) MaterialTheme.colorScheme.primaryContainer
            else MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth(0.85f),
          ) {
            Text(
              text = msg.text,
              modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
              style = MaterialTheme.typography.bodyMedium,
            )
          }
        }
      }
    }

    Row(
      modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      OutlinedTextField(
        value = input,
        onValueChange = { input = it },
        placeholder = { Text("Message") },
        modifier = Modifier.weight(1f),
        maxLines = 4,
      )
      IconButton(
        onClick = {
          val text = input.trim()
          if (text.isEmpty() || isSending) return@IconButton
          input = ""
          messages.add(NanoChatMessage(isUser = true, text = text))
          val conversationPrompt = buildString {
            messages.takeLast(12).forEach { m ->
              append(if (m.isUser) "User: " else "Assistant: ")
              appendLine(m.text)
            }
            append("Assistant:")
          }
          scope.launch {
            isSending = true
            val reply = nano.generate(conversationPrompt)
            messages.add(NanoChatMessage(isUser = false, text = reply))
            isSending = false
          }
        },
        enabled = input.isNotBlank() && !isSending,
      ) {
        if (isSending) {
          CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
        } else {
          Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Send")
        }
      }
    }
  }
}

@Composable
private fun NanoSpeechView(context: Context) {
  var transcript by remember { mutableStateOf("") }
  val speechLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.StartActivityForResult()
  ) { result ->
    val matches = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
    val text = matches?.firstOrNull().orEmpty()
    if (text.isNotEmpty()) {
      transcript = if (transcript.isEmpty()) text else "$transcript\n$text"
    }
  }

  Column(
    modifier = Modifier
      .fillMaxSize()
      .verticalScroll(rememberScrollState())
      .padding(12.dp),
    verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    Button(
      onClick = {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
          putExtra(
            RecognizerIntent.EXTRA_LANGUAGE_MODEL,
            RecognizerIntent.LANGUAGE_MODEL_FREE_FORM,
          )
          putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak to transcribe")
        }
        if (intent.resolveActivity(context.packageManager) != null) {
          speechLauncher.launch(intent)
        } else {
          Toast.makeText(context, "Speech recognizer unavailable", Toast.LENGTH_SHORT).show()
        }
      }
    ) {
      Icon(Icons.Outlined.Mic, contentDescription = null, modifier = Modifier.size(18.dp))
      Spacer(modifier = Modifier.width(8.dp))
      Text("Start Speech Recognition")
    }

    if (transcript.isNotEmpty()) {
      NanoResultCard(text = transcript, context = context)
    }
  }
}

@Composable
private fun toolReady(tool: NanoHubTool, variant: String = "", prepare: suspend () -> String): Boolean {
  var attempt by remember(tool, variant) { mutableIntStateOf(0) }
  var result by remember(tool, variant, attempt) { mutableStateOf<String?>(null) }
  LaunchedEffect(tool, variant, attempt) {
    result = try {
      prepare()
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      e.message ?: "Model initialization failed"
    }
  }
  when (val message = result) {
    null -> NanoBanner("Initializing model…")
    "" -> return true
    else -> {
      NanoBanner(message)
      TextButton(onClick = { attempt++ }) { Text("Retry") }
    }
  }
  return false
}

@Composable
private fun NanoVisionToolView(nano: NanoGenAi, tool: NanoHubTool, context: Context, cameraMode: Boolean) {
  val scope = rememberCoroutineScope()
  var bitmap by remember(tool) { mutableStateOf<Bitmap?>(null) }
  var resultText by remember(tool) { mutableStateOf("") }
  var isProcessing by remember(tool) { mutableStateOf(false) }

  val vision = remember(tool) { MlKitVisionHelper() }
  androidx.compose.runtime.DisposableEffect(vision) { onDispose { vision.close() } }
  val prepared = toolReady(tool) {
    if (tool == NanoHubTool.DESCRIBE) nano.prepareImageDescriber()
    else {
      when (tool) {
        NanoHubTool.SCAN_TEXT -> vision.prepareText()
        NanoHubTool.SCAN_BARCODE -> vision.prepareBarcode()
        NanoHubTool.LABEL_IMAGE -> vision.prepareLabels()
        NanoHubTool.DETECT_FACE -> vision.prepareFaces()
        NanoHubTool.POSE -> vision.preparePose()
        NanoHubTool.FACE_MESH -> vision.prepareMesh()
        else -> Unit
      }
      ""
    }
  }

  val galleryLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.GetContent()
  ) { uri ->
    if (uri != null) {
      val src = ImageDecoder.createSource(context.contentResolver, uri)
      bitmap = ImageDecoder.decodeBitmap(src).copy(Bitmap.Config.ARGB_8888, false)
      resultText = ""
    }
  }

  val cameraLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.TakePicturePreview()
  ) { bmp ->
    if (bmp != null) {
      bitmap = bmp.copy(Bitmap.Config.ARGB_8888, false)
      resultText = ""
    }
  }

  Column(
    modifier = Modifier
      .fillMaxSize()
      .verticalScroll(rememberScrollState())
      .padding(12.dp),
    verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    Button(
      onClick = { if (cameraMode) cameraLauncher.launch(null) else galleryLauncher.launch("image/*") },
      enabled = !isProcessing,
      modifier = Modifier.fillMaxWidth(),
    ) { Text(if (cameraMode) "Take Photo" else "Pick Image") }
    Button(
        onClick = {
          val bmp = bitmap ?: return@Button
          scope.launch {
            isProcessing = true
            resultText = try {
              when (tool) {
                NanoHubTool.DESCRIBE -> nano.describeImage(bmp)
                NanoHubTool.SCAN_TEXT ->
                  vision.recognizeText(bmp).ifBlank { "(no text found)" }
                NanoHubTool.SCAN_BARCODE -> {
                  val codes = vision.scanBarcodes(bmp)
                  if (codes.isEmpty()) "(no barcodes or QR codes found)"
                  else codes.joinToString("\n")
                }
                NanoHubTool.LABEL_IMAGE -> {
                  val labels = vision.labelImage(bmp)
                  if (labels.isEmpty()) "(no labels detected)"
                  else labels.joinToString("\n") {
                    "${it.label} (${(it.score * 100).toInt()}%)"
                  }
                }
                NanoHubTool.DETECT_FACE -> {
                  val faces = vision.detectFaces(bmp)
                  if (faces.isEmpty()) "(no faces detected)"
                  else faces.joinToString("\n")
                }
                NanoHubTool.POSE -> {
                  val count = vision.detectPoseLandmarksCount(bmp)
                  if (count == 0) "(no body pose detected)"
                  else "Detected $count body pose landmarks"
                }
                NanoHubTool.FACE_MESH -> {
                  val meshes = vision.detectFaceMeshCount(bmp)
                  if (meshes.isEmpty()) "(no face mesh detected)"
                  else meshes.joinToString("\n")
                }
                else -> ""
              }
            } catch (e: Exception) {
              "Error: ${e.message ?: e::class.simpleName}"
            }
            isProcessing = false
          }
        },
        enabled = prepared && bitmap != null && !isProcessing,
        modifier = Modifier.fillMaxWidth(),
      ) {
        Text(if (tool == NanoHubTool.DESCRIBE) "Describe" else "Analyse")
      }

    bitmap?.let { bmp ->
      Image(
        bitmap = bmp.asImageBitmap(),
        contentDescription = null,
        modifier = Modifier
          .fillMaxWidth()
          .heightIn(max = 280.dp)
          .clip(RoundedCornerShape(8.dp))
          .background(MaterialTheme.colorScheme.surfaceContainer),
        contentScale = ContentScale.Fit,
      )
    }

    if (isProcessing) {
      CircularProgressIndicator()
    }

    if (resultText.isNotEmpty()) {
      NanoResultCard(text = resultText, context = context)
    }
  }
}

@Composable
private fun NanoResultCard(text: String, context: Context) {
  Surface(
    color = MaterialTheme.colorScheme.surfaceContainerLow,
    shape = RoundedCornerShape(8.dp),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(start = 12.dp, top = 4.dp, end = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          "Result",
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        IconButton(
          onClick = {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("Nano Result", text))
            Toast.makeText(context, "Copied", Toast.LENGTH_SHORT).show()
          },
          modifier = Modifier.size(32.dp),
        ) {
          Icon(
            Icons.Outlined.ContentCopy,
            contentDescription = "Copy",
            modifier = Modifier.size(16.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
      Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
      )
    }
  }
}
