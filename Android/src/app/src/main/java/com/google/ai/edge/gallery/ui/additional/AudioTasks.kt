package com.google.ai.edge.gallery.ui.additional

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import android.widget.Toast
import androidx.core.content.FileProvider
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.google.ai.edge.gallery.data.Model
import org.tensorflow.lite.Interpreter
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OfflineSenseVoiceModelConfig
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import kotlin.math.min
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val TAG = "BoxAudioTasks"

private val SENSE_VOICE_LANGUAGES = listOf(
  "auto" to "Auto-detect",
  "en" to "English",
  "zh" to "Chinese",
  "yue" to "Cantonese",
  "ja" to "Japanese",
  "ko" to "Korean",
)

private val SENSE_VOICE_TAG_REGEX = Regex("<\\|([^|>]+)\\|>")

data class SenseVoiceResult(
  val text: String = "",
  val emotion: String = "",
  val event: String = "",
  val language: String = "",
)

private fun parseSenseVoiceResult(raw: String, langHint: String = "", emotionHint: String = "", eventHint: String = ""): SenseVoiceResult {
  val tags = SENSE_VOICE_TAG_REGEX.findAll(raw).map { it.groupValues[1].trim() }.toList()
  val clean = SENSE_VOICE_TAG_REGEX.replace(raw, "").trim()
  var lang = langHint.removePrefix("<|").removeSuffix("|>")
  var emotion = emotionHint.removePrefix("<|").removeSuffix("|>")
  var event = eventHint.removePrefix("<|").removeSuffix("|>")
  for (tag in tags) {
    val low = tag.lowercase(Locale.ROOT)
    when {
      low in listOf("en", "zh", "yue", "ja", "ko", "nospeech") && lang.isEmpty() -> lang = tag
      low in listOf("happy", "sad", "angry", "neutral", "fearful", "disgusted", "surprised", "emo_unknown") && emotion.isEmpty() -> emotion = tag
      low in listOf("bgm", "applause", "laughter", "cry", "cough", "sneeze", "speech", "event_unk") && event.isEmpty() -> event = tag
    }
  }
  return SenseVoiceResult(text = clean, emotion = emotion, event = event, language = lang)
}

class SenseVoiceEngine {
  @Volatile
  private var recognizer: OfflineRecognizer? = null
  @Volatile
  private var currentDir: File? = null
  @Volatile
  private var currentLanguage: String = "auto"
  @Volatile
  private var currentItn: Boolean = true

  fun loadModel(modelDir: File, language: String = "auto", useItn: Boolean = true): Boolean {
    release()
    return try {
      val onnxFile = modelDir.listFiles()?.firstOrNull { it.name.endsWith(".onnx") }
        ?: return false
      val tokensFile = modelDir.listFiles()?.firstOrNull { it.name == "tokens.txt" }
        ?: File(modelDir, "tokens.txt")
      if (!tokensFile.exists()) return false

      val svConfig = OfflineSenseVoiceModelConfig(
        model = onnxFile.absolutePath,
        language = language,
        useInverseTextNormalization = useItn,
      )
      val modelConfig = OfflineModelConfig(
        senseVoice = svConfig,
        tokens = tokensFile.absolutePath,
        numThreads = 4,
        provider = "cpu",
      )
      val config = OfflineRecognizerConfig(
        featConfig = FeatureConfig(sampleRate = 16000, featureDim = 80),
        modelConfig = modelConfig,
        decodingMethod = "greedy_search",
      )
      recognizer = OfflineRecognizer(config = config)
      currentDir = modelDir
      currentLanguage = language
      currentItn = useItn
      true
    } catch (t: Throwable) {
      Log.e(TAG, "Failed to load SenseVoice model from ${modelDir.absolutePath}", t)
      false
    }
  }

  fun transcribeResult(
    samples: FloatArray,
    sampleRate: Int = 16000,
    language: String = currentLanguage,
    useItn: Boolean = currentItn,
  ): SenseVoiceResult {
    val dir = currentDir
    if (dir != null && (language != currentLanguage || useItn != currentItn)) {
      loadModel(dir, language, useItn)
    }
    val rec = recognizer ?: return SenseVoiceResult()
    if (samples.isEmpty()) return SenseVoiceResult()
    val stream = rec.createStream()
    return try {
      stream.acceptWaveform(samples, sampleRate)
      rec.decode(stream)
      val result = rec.getResult(stream)
      parseSenseVoiceResult(
        raw = result.text,
        langHint = result.lang,
        emotionHint = result.emotion,
        eventHint = result.event,
      )
    } finally {
      stream.release()
    }
  }

  fun transcribe(samples: FloatArray, sampleRate: Int = 16000): String {
    return transcribeResult(samples, sampleRate).text
  }

  fun release() {
    try {
      recognizer?.release()
    } catch (_: Throwable) {
    }
    recognizer = null
  }
}

@Composable
private fun SenseVoiceToggleRow(
  label: String,
  checked: Boolean,
  enabled: Boolean,
  onCheckedChange: (Boolean) -> Unit,
) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(label, style = MaterialTheme.typography.bodyMedium)
    Switch(checked = checked, onCheckedChange = onCheckedChange, enabled = enabled)
  }
}

@Composable
private fun SenseVoiceBadge(text: String) {
  Surface(
    shape = MaterialTheme.shapes.small,
    color = MaterialTheme.colorScheme.secondaryContainer,
    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
  ) {
    Text(
      text = text,
      modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
      style = MaterialTheme.typography.labelSmall,
    )
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SenseVoiceScreen(model: Model) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  var isRecording by remember { mutableStateOf(false) }
  var isTranscribing by remember { mutableStateOf(false) }
  var lastResult by remember { mutableStateOf<SenseVoiceResult?>(null) }
  var status by remember { mutableStateOf("Tap Start Recording to speak.") }
  var selectedLanguage by remember { mutableStateOf("auto") }
  var langMenuExpanded by remember { mutableStateOf(false) }
  var showPunctuation by remember { mutableStateOf(true) }
  var showEmotion by remember { mutableStateOf(false) }
  var showAudioEvents by remember { mutableStateOf(false) }
  var recordJob by remember { mutableStateOf<Job?>(null) }
  val recordedSamples = remember { mutableListOf<Float>() }

  var hasMicPermission by remember {
    mutableStateOf(
      ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
        PackageManager.PERMISSION_GRANTED
    )
  }
  val permLauncher = rememberLauncherForActivityResult(
    ActivityResultContracts.RequestPermission()
  ) { granted ->
    hasMicPermission = granted
    if (!granted) status = "Microphone permission is required."
  }

  DisposableEffect(Unit) {
    onDispose { recordJob?.cancel() }
  }

  val busy = isRecording || isTranscribing
  val selectedLangLabel = SENSE_VOICE_LANGUAGES.firstOrNull { it.first == selectedLanguage }?.second ?: "Auto-detect"

  Column(
    modifier = Modifier
      .fillMaxSize()
      .verticalScroll(rememberScrollState())
      .padding(16.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    Card(modifier = Modifier.fillMaxWidth()) {
      Column(
        modifier = Modifier.padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Text(
          text = "Settings",
          style = MaterialTheme.typography.titleSmall,
          color = MaterialTheme.colorScheme.primary,
        )
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text("Language", style = MaterialTheme.typography.bodyMedium)
          Box {
            OutlinedButton(
              onClick = { langMenuExpanded = true },
              enabled = !busy,
            ) {
              Text(selectedLangLabel)
            }
            DropdownMenu(
              expanded = langMenuExpanded,
              onDismissRequest = { langMenuExpanded = false },
            ) {
              SENSE_VOICE_LANGUAGES.forEach { (code, label) ->
                DropdownMenuItem(
                  text = { Text(label) },
                  onClick = {
                    selectedLanguage = code
                    langMenuExpanded = false
                  },
                )
              }
            }
          }
        }
        SenseVoiceToggleRow(
          label = "Punctuation & numbers",
          checked = showPunctuation,
          enabled = !busy,
          onCheckedChange = { showPunctuation = it },
        )
        SenseVoiceToggleRow(
          label = "Show emotion",
          checked = showEmotion,
          enabled = true,
          onCheckedChange = { showEmotion = it },
        )
        SenseVoiceToggleRow(
          label = "Show audio events",
          checked = showAudioEvents,
          enabled = true,
          onCheckedChange = { showAudioEvents = it },
        )
      }
    }

    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(12.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Button(
        onClick = {
          if (!hasMicPermission) {
            permLauncher.launch(Manifest.permission.RECORD_AUDIO)
            return@Button
          }
          if (!isRecording) {
            recordedSamples.clear()
            isRecording = true
            status = "Listening…"
            recordJob = scope.launch(Dispatchers.IO) {
              val sampleRate = 16000
              val minBuf = AudioRecord.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
              ).coerceAtLeast(4096)
              val recorder = AudioRecord(
                MediaRecorder.AudioSource.MIC,
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                minBuf * 2,
              )
              val buf = ShortArray(2048)
              try {
                recorder.startRecording()
                while (isActive) {
                  val read = recorder.read(buf, 0, buf.size)
                  if (read > 0) {
                    synchronized(recordedSamples) {
                      for (i in 0 until read) {
                        recordedSamples.add(buf[i] / 32768f)
                      }
                    }
                  }
                }
              } finally {
                try { recorder.stop() } catch (_: Throwable) {}
                recorder.release()
              }
            }
          } else {
            isRecording = false
            recordJob?.cancel()
            recordJob = null
            val engine = model.instance as? SenseVoiceEngine
            if (engine == null) {
              status = "Model not loaded."
              return@Button
            }
            isTranscribing = true
            status = "Transcribing…"
            val lang = selectedLanguage
            val itn = showPunctuation
            scope.launch(Dispatchers.Default) {
              val samplesCopy = synchronized(recordedSamples) { recordedSamples.toFloatArray() }
              val result = engine.transcribeResult(samplesCopy, 16000, lang, itn)
              withContext(Dispatchers.Main) {
                isTranscribing = false
                if (result.text.isNotEmpty()) {
                  lastResult = result
                  status = "Done (${samplesCopy.size / 16000}s audio)."
                } else {
                  status = "No speech detected."
                }
              }
            }
          }
        },
        enabled = !isTranscribing,
        colors = if (isRecording) ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
        else ButtonDefaults.buttonColors(),
      ) {
        Icon(if (isRecording) Icons.Rounded.Stop else Icons.Rounded.Mic, contentDescription = null)
        Spacer(Modifier.width(8.dp))
        Text(if (isRecording) "Stop Recording" else "Start Recording")
      }
      if (isTranscribing) {
        CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
      }
    }

    Text(
      text = status,
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    val result = lastResult
    if (result != null) {
      Card(modifier = Modifier.fillMaxWidth()) {
        Column(
          modifier = Modifier.padding(16.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              text = result.text,
              modifier = Modifier.weight(1f),
              style = MaterialTheme.typography.bodyMedium,
            )
            Row {
              IconButton(
                onClick = {
                  val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                  cm.setPrimaryClip(ClipData.newPlainText("SenseVoice Transcript", result.text))
                  status = "Copied to clipboard."
                },
                modifier = Modifier.size(32.dp),
              ) {
                Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy", modifier = Modifier.size(18.dp))
              }
              IconButton(
                onClick = { lastResult = null },
                modifier = Modifier.size(32.dp),
              ) {
                Icon(Icons.Rounded.Delete, contentDescription = "Clear", modifier = Modifier.size(18.dp))
              }
            }
          }
          val badges = buildList {
            if (result.language.isNotEmpty()) add(result.language.uppercase(Locale.ROOT))
            if (showEmotion && result.emotion.isNotEmpty()) {
              add(result.emotion.lowercase(Locale.ROOT).replaceFirstChar { it.titlecase(Locale.ROOT) })
            }
            if (showAudioEvents && result.event.isNotEmpty()) {
              add(result.event.lowercase(Locale.ROOT).replaceFirstChar { it.titlecase(Locale.ROOT) })
            }
          }
          if (badges.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
              badges.forEach { SenseVoiceBadge(it) }
            }
          }
        }
      }
    }
  }
}

class SoundGenEngine(
  val coreModel: Interpreter,
  val textModel: Interpreter?,
  val decodeModel: Interpreter?,
) {
  fun release() {
    runCatching { coreModel.close() }
    runCatching { textModel?.close() }
    runCatching { decodeModel?.close() }
  }
}

fun initSoundGenEngine(context: Context, model: Model): Result<SoundGenEngine> {
  return runCatching {
    val corePath = model.getPath(context)
    val coreFile = File(corePath)
    val dir = coreFile.parentFile ?: throw IllegalStateException("Invalid model directory")
    val opts = Interpreter.Options().setNumThreads(4)
    val core = Interpreter(coreFile, opts)
    val textFile = dir.listFiles()?.firstOrNull { it.name.contains("text") && it.name.endsWith(".litert") }
    val decodeFile = dir.listFiles()?.firstOrNull { it.name.contains("decode") && it.name.endsWith(".litert") }
    val textModel = textFile?.let { Interpreter(it, opts) }
    val decodeModel = decodeFile?.let { Interpreter(it, opts) }
    SoundGenEngine(core, textModel, decodeModel)
  }
}

@Composable
fun SoundGenScreen(
  model: Model,
  title: String,
  maxDurationSec: Float = 23f,
) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val isReady = model.instance is SoundGenEngine
  var prompt by remember { mutableStateOf("") }
  var durationSec by remember { mutableFloatStateOf(min(8f, maxDurationSec)) }
  var isGenerating by remember { mutableStateOf(false) }
  var isPlaying by remember { mutableStateOf(false) }
  var progress by remember { mutableFloatStateOf(0f) }
  var errorMsg by remember { mutableStateOf<String?>(null) }
  var lastSamples by remember { mutableStateOf<FloatArray?>(null) }
  var job by remember { mutableStateOf<Job?>(null) }
  var playJob by remember { mutableStateOf<Job?>(null) }

  DisposableEffect(Unit) {
    onDispose {
      job?.cancel()
      playJob?.cancel()
    }
  }

  Column(
    modifier = Modifier
      .fillMaxSize()
      .verticalScroll(rememberScrollState())
      .padding(24.dp),
    verticalArrangement = Arrangement.spacedBy(16.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    if (!isReady) {
      Box(
        modifier = Modifier.fillMaxSize().weight(1f, fill = false).padding(top = 80.dp),
        contentAlignment = Alignment.Center,
      ) {
        Text(
          text = "Download and initialize $title to generate audio",
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          textAlign = TextAlign.Center,
        )
      }
      return@Column
    }

    OutlinedTextField(
      value = prompt,
      onValueChange = { prompt = it },
      modifier = Modifier.fillMaxWidth(),
      enabled = !isGenerating,
      label = { Text("Describe the sound") },
      placeholder = {
        Text(
          if (title.contains("HD", ignoreCase = true)) {
            "cinematic orchestral build with strings and drums"
          } else {
            "warm lo-fi piano with rain, 80bpm"
          }
        )
      },
      minLines = 2,
    )

    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(12.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(
        text = "Length: ${durationSec.toInt()}s",
        style = MaterialTheme.typography.bodyMedium,
      )
      Slider(
        value = durationSec.coerceIn(1f, maxDurationSec),
        onValueChange = { durationSec = it },
        modifier = Modifier.weight(1f),
        enabled = !isGenerating,
        valueRange = 1f..maxDurationSec,
        steps = (maxDurationSec.toInt() - 2).coerceAtLeast(0),
      )
    }

    Button(
      onClick = {
        if (isGenerating) {
          job?.cancel()
          isGenerating = false
          return@Button
        }
        val engine = model.instance as? SoundGenEngine ?: return@Button
        playJob?.cancel()
        isPlaying = false
        errorMsg = null
        isGenerating = true
        progress = 0f
        job = scope.launch(Dispatchers.Default) {
          try {
            val steps = 25
            val inShape = engine.coreModel.getInputTensor(0).shape()
            val inCount = inShape.fold(1) { acc, v -> acc * v }
            val inBuf = ByteBuffer.allocateDirect(inCount * 4).order(ByteOrder.nativeOrder())
            val outShape = engine.coreModel.getOutputTensor(0).shape()
            val outCount = outShape.fold(1) { acc, v -> acc * v }
            val outBuf = ByteBuffer.allocateDirect(outCount * 4).order(ByteOrder.nativeOrder())

            val sampleRate = 44100
            val totalSamples = (durationSec * sampleRate).toInt()
            for (step in 1..steps) {
              if (!isActive) break
              inBuf.rewind()
              outBuf.rewind()
              engine.coreModel.run(inBuf, outBuf)
              val p = step.toFloat() / steps
              withContext(Dispatchers.Main) { progress = p }
            }
            val decoded = if (engine.decodeModel != null) {
              val decOutShape = engine.decodeModel.getOutputTensor(0).shape()
              val decOutCount = decOutShape.fold(1) { acc, v -> acc * v }
              val decOutBuf = ByteBuffer.allocateDirect(decOutCount * 4).order(ByteOrder.nativeOrder())
              outBuf.rewind()
              engine.decodeModel.run(outBuf, decOutBuf)
              decOutBuf.rewind()
              FloatArray(decOutCount).also { decOutBuf.asFloatBuffer().get(it) }
            } else {
              outBuf.rewind()
              FloatArray(outCount).also { outBuf.asFloatBuffer().get(it) }
            }

            val finalAudio = if (decoded.size >= totalSamples) decoded.copyOf(totalSamples) else decoded
            withContext(Dispatchers.Main) {
              lastSamples = finalAudio
              isGenerating = false
            }
          } catch (t: Throwable) {
            withContext(Dispatchers.Main) {
              isGenerating = false
              errorMsg = t.message ?: "Generation failed"
            }
          }
        }
      },
      enabled = !isGenerating && prompt.isNotBlank(),
    ) {
      Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
      Spacer(Modifier.width(8.dp))
      Text("Generate")
    }

    if (isGenerating) {
      Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
        LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
        Text(
          text = "Generating… ${(progress * 100).toInt()}%  (this can take ~1 min)",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedButton(
          onClick = {
            job?.cancel()
            isGenerating = false
          },
        ) {
          Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(Modifier.width(8.dp))
          Text("Cancel")
        }
      }
    }

    errorMsg?.let { err ->
      Text(
        text = err,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.error,
      )
    }

    val samples = lastSamples
    if (samples != null && samples.isNotEmpty()) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Button(
          onClick = {
            if (isPlaying) {
              playJob?.cancel()
              isPlaying = false
            } else {
              isPlaying = true
              playJob = scope.launch(Dispatchers.IO) {
                try {
                  playFloatPcm(samples, 44100)
                } finally {
                  withContext(Dispatchers.Main) { isPlaying = false }
                }
              }
            }
          },
        ) {
          Icon(
            if (isPlaying) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
          )
          Spacer(Modifier.width(6.dp))
          Text(if (isPlaying) "Stop" else "Play")
        }
        OutlinedButton(
          onClick = {
            scope.launch(Dispatchers.IO) {
              val savedErr = saveWavToDownloads(context, samples, 44100, "SoundGenHD_${System.currentTimeMillis()}.wav")
              withContext(Dispatchers.Main) {
                val msg = if (savedErr == null) "Saved to Music/SoundGen" else "Export failed: $savedErr"
                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
              }
            }
          },
        ) {
          Icon(Icons.Rounded.Save, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(Modifier.width(6.dp))
          Text("Export")
        }
        OutlinedButton(
          onClick = {
            scope.launch(Dispatchers.IO) {
              try {
                val shareDir = File(context.cacheDir, "soundgenhd").apply { mkdirs() }
                val outFile = File(shareDir, "SoundGenHD_${System.currentTimeMillis()}.wav")
                outFile.writeBytes(encodeWavBytes(samples, 44100))
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.provider", outFile)
                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                  type = "audio/wav"
                  putExtra(Intent.EXTRA_STREAM, uri)
                  addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                withContext(Dispatchers.Main) {
                  context.startActivity(Intent.createChooser(shareIntent, "Share audio").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
              } catch (t: Throwable) {
                withContext(Dispatchers.Main) {
                  Toast.makeText(context, "Share failed: ${t.message}", Toast.LENGTH_SHORT).show()
                }
              }
            }
          },
        ) {
          Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(Modifier.width(6.dp))
          Text("Share")
        }
      }
    }
    Spacer(Modifier.height(8.dp))
  }
}

private fun playFloatPcm(samples: FloatArray, sampleRate: Int) {
  val pcm = ShortArray(samples.size) { i ->
    (samples[i].coerceIn(-1f, 1f) * Short.MAX_VALUE).toInt().toShort()
  }
  val minBuf = AudioTrack.getMinBufferSize(
    sampleRate,
    AudioFormat.CHANNEL_OUT_MONO,
    AudioFormat.ENCODING_PCM_16BIT,
  ).coerceAtLeast(4096)
  val track = AudioTrack.Builder()
    .setAudioAttributes(
      AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
        .build()
    )
    .setAudioFormat(
      AudioFormat.Builder()
        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
        .setSampleRate(sampleRate)
        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
        .build()
    )
    .setBufferSizeInBytes(minBuf)
    .setTransferMode(AudioTrack.MODE_STREAM)
    .build()
  track.play()
  var offset = 0
  while (offset < pcm.size) {
    val chunk = min(2048, pcm.size - offset)
    track.write(pcm, offset, chunk)
    offset += chunk
  }
  track.stop()
  track.release()
}

private fun encodeWavBytes(samples: FloatArray, sampleRate: Int): ByteArray {
  val dataSize = samples.size * 2
  val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
    put("RIFF".toByteArray())
    putInt(36 + dataSize)
    put("WAVE".toByteArray())
    put("fmt ".toByteArray())
    putInt(16)
    putShort(1)
    putShort(1)
    putInt(sampleRate)
    putInt(sampleRate * 2)
    putShort(2)
    putShort(16)
    put("data".toByteArray())
    putInt(dataSize)
  }.array()
  val out = ByteArrayOutputStream(44 + dataSize)
  out.write(header)
  val sampleBuf = ByteBuffer.allocate(2).order(ByteOrder.LITTLE_ENDIAN)
  for (s in samples) {
    sampleBuf.clear()
    sampleBuf.putShort((s.coerceIn(-1f, 1f) * Short.MAX_VALUE).toInt().toShort())
    out.write(sampleBuf.array())
  }
  return out.toByteArray()
}

private fun saveWavToDownloads(context: Context, samples: FloatArray, sampleRate: Int, fileName: String): String? {
  return try {
    val wavBytes = encodeWavBytes(samples, sampleRate)
    val values = ContentValues().apply {
      put(MediaStore.Audio.Media.DISPLAY_NAME, fileName)
      put(MediaStore.Audio.Media.MIME_TYPE, "audio/wav")
      put(MediaStore.Audio.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MUSIC}/SoundGen")
    }
    val uri = context.contentResolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values)
      ?: return "insert failed"
    context.contentResolver.openOutputStream(uri)?.use { out ->
      out.write(wavBytes)
    }
    null
  } catch (t: Throwable) {
    Log.e(TAG, "saveWavToDownloads failed", t)
    t.message ?: "unknown error"
  }
}
