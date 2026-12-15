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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
    Icons.Outlined.EditNote,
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
    Icons.Outlined.AutoAwesome,
    true,
  ),
  CHAT(
    "Nano Chat",
    "Multi-turn conversation with Gemini Nano, accelerated on-device via NPU/TPU",
    Icons.Outlined.Chat,
    true,
  ),
  SPEECH(
    "Speech -> Text",
    "Transcribe speech using on-device recognizer",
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
    "468-point face mesh detection",
    Icons.Outlined.FaceRetouchingNatural,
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

  LaunchedEffect(Unit) {
    nanoStatus = MlKitVisionHelper.checkGeminiNanoStatus()
  }

  BackHandler(enabled = activeTool != null) {
    activeTool = null
  }

  Column(modifier = Modifier.fillMaxSize()) {
    val currentTool = activeTool
    if (currentTool == null) {
      NanoHubHome(
        nanoStatus = nanoStatus,
        onShowInfo = { showInfoDialog = true },
        onSelectTool = { activeTool = it },
      )
    } else {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        IconButton(onClick = { activeTool = null }) {
          Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back to Nano Hub")
        }
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = currentTool.title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
          )
          Text(
            text = currentTool.description,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }

      when (currentTool) {
        NanoHubTool.SUMMARIZE,
        NanoHubTool.PROOFREAD,
        NanoHubTool.REWRITE,
        NanoHubTool.PROMPT -> NanoTextToolView(tool = currentTool, context = context)
        NanoHubTool.CHAT -> NanoChatView()
        NanoHubTool.SPEECH -> NanoSpeechView(context = context)
        NanoHubTool.DESCRIBE,
        NanoHubTool.SCAN_TEXT,
        NanoHubTool.SCAN_BARCODE,
        NanoHubTool.LABEL_IMAGE,
        NanoHubTool.DETECT_FACE,
        NanoHubTool.POSE,
        NanoHubTool.FACE_MESH -> NanoVisionToolView(tool = currentTool, context = context)
      }
    }
  }

  if (showInfoDialog) {
    AlertDialog(
      onDismissRequest = { showInfoDialog = false },
      title = { Text("About Gemini Nano & ML Kit") },
      text = {
        Text(
          "GenAI features (Summarize, Proofread, Rewrite, Describe Image, Custom Prompt, Nano Chat) " +
            "run Gemini Nano on-device via AICore.\n\n" +
            "Requires a supported flagship device with AICore (Pixel 9+/10/11 or recent Samsung/Xiaomi/OnePlus/OPPO/vivo).\n\n" +
            "ML Kit Vision tools (Scan Text, Scan Barcode, Label Image, Detect Faces, Pose, Face Mesh) " +
            "work offline on all devices."
        )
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
  nanoStatus: String,
  onShowInfo: () -> Unit,
  onSelectTool: (NanoHubTool) -> Unit,
) {
  val genAiTools = remember { NanoHubTool.entries.filter { it.requiresNano } }
  val visionTools = remember { NanoHubTool.entries.filter { !it.requiresNano } }

  LazyColumn(
    modifier = Modifier.fillMaxSize(),
    contentPadding = PaddingValues(16.dp),
    verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    item {
      Card(
        colors = CardDefaults.cardColors(
          containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
        shape = RoundedCornerShape(16.dp),
      ) {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(14.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Icon(
            Icons.Outlined.AutoFixHigh,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
          )
          Spacer(modifier = Modifier.width(12.dp))
          Column(modifier = Modifier.weight(1f)) {
            Text(
              "Gemini Nano Status",
              style = MaterialTheme.typography.labelLarge,
              fontWeight = FontWeight.SemiBold,
            )
            Text(
              nanoStatus,
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          IconButton(onClick = onShowInfo) {
            Icon(Icons.Outlined.Info, contentDescription = "Info")
          }
        }
      }
    }

    item {
      Text(
        "Gemini Nano (GenAI)",
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 4.dp),
      )
    }

    items(genAiTools, key = { it.name }) { tool ->
      NanoToolCard(tool = tool, onClick = { onSelectTool(tool) })
    }

    item {
      Text(
        "ML Kit Vision (On-Device)",
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 8.dp),
      )
    }

    items(visionTools, key = { it.name }) { tool ->
      NanoToolCard(tool = tool, onClick = { onSelectTool(tool) })
    }
  }
}

@Composable
private fun NanoToolCard(tool: NanoHubTool, onClick: () -> Unit) {
  Card(
    modifier = Modifier
      .fillMaxWidth()
      .clickable(onClick = onClick),
    shape = RoundedCornerShape(14.dp),
    colors = CardDefaults.cardColors(
      containerColor = MaterialTheme.colorScheme.surfaceContainer,
    ),
  ) {
    Row(
      modifier = Modifier.padding(14.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
        modifier = Modifier.size(42.dp),
      ) {
        Box(contentAlignment = Alignment.Center) {
          Icon(
            tool.icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onPrimaryContainer,
          )
        }
      }
      Spacer(modifier = Modifier.width(12.dp))
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = tool.title,
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.Medium,
        )
        Text(
          text = tool.description,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NanoTextToolView(tool: NanoHubTool, context: Context) {
  val scope = rememberCoroutineScope()
  var inputText by remember(tool) { mutableStateOf("") }
  var outputText by remember(tool) { mutableStateOf("") }
  var isRunning by remember(tool) { mutableStateOf(false) }
  val tones = remember { listOf("Professional", "Casual", "Concise", "Friendly") }
  var selectedTone by remember(tool) { mutableStateOf(tones.first()) }

  Column(
    modifier = Modifier
      .fillMaxSize()
      .padding(horizontal = 16.dp)
      .verticalScroll(rememberScrollState()),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    if (tool == NanoHubTool.REWRITE) {
      FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        tones.forEach { tone ->
          FilterChip(
            selected = selectedTone == tone,
            onClick = { selectedTone = tone },
            label = { Text(tone) },
          )
        }
      }
    }

    OutlinedTextField(
      value = inputText,
      onValueChange = { inputText = it },
      label = {
        Text(
          when (tool) {
            NanoHubTool.SUMMARIZE -> "Text to summarize"
            NanoHubTool.PROOFREAD -> "Text to proofread"
            NanoHubTool.REWRITE -> "Text to rewrite"
            else -> "Prompt for Gemini Nano"
          }
        )
      },
      modifier = Modifier
        .fillMaxWidth()
        .heightIn(min = 140.dp),
      maxLines = 10,
    )

    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      Button(
        onClick = {
          val trimmed = inputText.trim()
          if (trimmed.isEmpty()) return@Button
          val fullPrompt = when (tool) {
            NanoHubTool.SUMMARIZE ->
              "Summarize the following text into clear bullet points:\n\n$trimmed"
            NanoHubTool.PROOFREAD ->
              "Proofread and fix grammar and spelling errors in the following text, returning the corrected version:\n\n$trimmed"
            NanoHubTool.REWRITE ->
              "Rewrite the following text in a $selectedTone tone:\n\n$trimmed"
            else -> trimmed
          }
          scope.launch {
            isRunning = true
            outputText = MlKitVisionHelper.runGeminiNanoPrompt(fullPrompt)
            isRunning = false
          }
        },
        enabled = inputText.isNotBlank() && !isRunning,
      ) {
        Text("Run ${tool.title}")
      }
      OutlinedButton(
        onClick = {
          inputText = ""
          outputText = ""
        },
        enabled = !isRunning && (inputText.isNotEmpty() || outputText.isNotEmpty()),
      ) {
        Text("Clear")
      }
    }

    if (isRunning) {
      CircularProgressIndicator()
    }

    if (outputText.isNotEmpty()) {
      NanoResultCard(text = outputText, context = context)
    }

    Spacer(modifier = Modifier.height(16.dp))
  }
}

@Composable
private fun NanoChatView() {
  val scope = rememberCoroutineScope()
  val messages = remember { mutableStateListOf<NanoChatMessage>() }
  var input by remember { mutableStateOf("") }
  var isSending by remember { mutableStateOf(false) }

  Column(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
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
              "Start a multi-turn conversation with Gemini Nano",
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
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth(0.85f),
          ) {
            Text(
              text = msg.text,
              modifier = Modifier.padding(12.dp),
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
        placeholder = { Text("Message Gemini Nano...") },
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
            val reply = MlKitVisionHelper.runGeminiNanoPrompt(conversationPrompt)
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
      .padding(16.dp)
      .verticalScroll(rememberScrollState()),
    verticalArrangement = Arrangement.spacedBy(12.dp),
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
private fun NanoVisionToolView(tool: NanoHubTool, context: Context) {
  val scope = rememberCoroutineScope()
  var bitmap by remember(tool) { mutableStateOf<Bitmap?>(null) }
  var resultText by remember(tool) { mutableStateOf("") }
  var isProcessing by remember(tool) { mutableStateOf(false) }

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
      .padding(16.dp)
      .verticalScroll(rememberScrollState()),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      OutlinedButton(onClick = { galleryLauncher.launch("image/*") }, enabled = !isProcessing) {
        Icon(Icons.Outlined.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(6.dp))
        Text("Gallery")
      }
      OutlinedButton(onClick = { cameraLauncher.launch(null) }, enabled = !isProcessing) {
        Icon(Icons.Outlined.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(6.dp))
        Text("Camera")
      }
      Button(
        onClick = {
          val bmp = bitmap ?: return@Button
          scope.launch {
            isProcessing = true
            resultText = try {
              when (tool) {
                NanoHubTool.DESCRIBE -> MlKitVisionHelper.describeWithGeminiNano(bmp)
                NanoHubTool.SCAN_TEXT ->
                  MlKitVisionHelper.recognizeText(bmp).ifBlank { "(no text found)" }
                NanoHubTool.SCAN_BARCODE -> {
                  val codes = MlKitVisionHelper.scanBarcodes(bmp)
                  if (codes.isEmpty()) "(no barcodes or QR codes found)"
                  else codes.joinToString("\n")
                }
                NanoHubTool.LABEL_IMAGE -> {
                  val labels = MlKitVisionHelper.labelImage(bmp)
                  if (labels.isEmpty()) "(no labels detected)"
                  else labels.joinToString("\n") {
                    "${it.label} (${(it.confidence * 100).toInt()}%)"
                  }
                }
                NanoHubTool.DETECT_FACE -> {
                  val faces = MlKitVisionHelper.detectFaces(bmp)
                  if (faces.isEmpty()) "(no faces detected)"
                  else faces.joinToString("\n")
                }
                NanoHubTool.POSE -> {
                  val count = MlKitVisionHelper.detectPoseLandmarksCount(bmp)
                  if (count == 0) "(no body pose detected)"
                  else "Detected $count body pose landmarks"
                }
                NanoHubTool.FACE_MESH -> {
                  val meshes = MlKitVisionHelper.detectFaceMeshCount(bmp)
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
        enabled = bitmap != null && !isProcessing,
      ) {
        Text("Run")
      }
    }

    bitmap?.let { bmp ->
      Image(
        bitmap = bmp.asImageBitmap(),
        contentDescription = null,
        modifier = Modifier
          .fillMaxWidth()
          .heightIn(max = 280.dp)
          .clip(RoundedCornerShape(14.dp))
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
  Card(
    colors = CardDefaults.cardColors(
      containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ),
    shape = RoundedCornerShape(14.dp),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(modifier = Modifier.padding(14.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          "Result",
          style = MaterialTheme.typography.labelLarge,
          color = MaterialTheme.colorScheme.primary,
        )
        IconButton(
          onClick = {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("Nano Result", text))
            Toast.makeText(context, "Copied", Toast.LENGTH_SHORT).show()
          },
          modifier = Modifier.size(28.dp),
        ) {
          Icon(
            Icons.Outlined.ContentCopy,
            contentDescription = "Copy",
            modifier = Modifier.size(16.dp),
          )
        }
      }
      Spacer(modifier = Modifier.height(6.dp))
      Text(text = text, style = MaterialTheme.typography.bodyMedium)
    }
  }
}
