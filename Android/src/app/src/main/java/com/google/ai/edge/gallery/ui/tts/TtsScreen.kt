package com.google.ai.edge.gallery.ui.tts

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.RecordVoiceOver
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import android.util.Log
import com.google.ai.edge.gallery.customtasks.common.CustomTask
import com.google.ai.edge.gallery.customtasks.common.CustomTaskData
import com.google.ai.edge.gallery.data.BuiltInTaskId
import com.google.ai.edge.gallery.data.Category
import com.google.ai.edge.gallery.data.Model
import com.google.ai.edge.gallery.data.Task
import com.google.ai.edge.gallery.engine.BoxTtsEngine
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

@Composable
fun SupertonicScreen(model: Model) {
  val scope = rememberCoroutineScope()
  val engine = model.instance as? com.google.ai.edge.gallery.engine.SupertonicEngine
  var text by remember { mutableStateOf("") }
  var voiceId by remember { mutableIntStateOf(0) }
  var speed by remember { mutableFloatStateOf(1.05f) }
  var isSpeaking by remember { mutableStateOf(false) }
  var errorMessage by remember { mutableStateOf<String?>(null) }
  var voiceMenuExpanded by remember { mutableStateOf(false) }
  var speakJob by remember { mutableStateOf<Job?>(null) }

  if (engine == null) {
    androidx.compose.foundation.layout.Box(
      modifier = Modifier.fillMaxSize().padding(24.dp),
      contentAlignment = Alignment.Center,
    ) {
      Text(
        "Download and initialize the Supertonic model to get started",
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        style = MaterialTheme.typography.bodyMedium,
      )
    }
    return
  }

  Column(
    modifier = Modifier
      .fillMaxSize()
      .verticalScroll(rememberScrollState())
      .padding(24.dp),
    verticalArrangement = Arrangement.spacedBy(16.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    OutlinedTextField(
      value = text,
      onValueChange = { text = it },
      modifier = Modifier.fillMaxWidth().height(160.dp),
      enabled = !isSpeaking,
      label = { Text("Text to speak") },
      placeholder = { Text("Enter text to synthesize with Supertonic…") },
    )

    Card(modifier = Modifier.fillMaxWidth()) {
      Column(
        modifier = Modifier.fillMaxWidth().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text("Voice", style = MaterialTheme.typography.bodyMedium)
          androidx.compose.foundation.layout.Box {
            OutlinedButton(onClick = { voiceMenuExpanded = true }, enabled = !isSpeaking) {
              Text("Voice ${voiceId + 1}")
            }
            DropdownMenu(
              expanded = voiceMenuExpanded,
              onDismissRequest = { voiceMenuExpanded = false },
            ) {
              for (id in 0 until 10) {
                DropdownMenuItem(
                  text = { Text("Voice ${id + 1}") },
                  onClick = {
                    voiceId = id
                    voiceMenuExpanded = false
                  },
                )
              }
            }
          }
        }
        Column(modifier = Modifier.fillMaxWidth()) {
          Text("Speed: ${"%.2f".format(speed)}×", style = MaterialTheme.typography.bodyMedium)
          Slider(
            value = speed,
            onValueChange = { speed = it },
            valueRange = 0.7f..1.5f,
            enabled = !isSpeaking,
          )
        }
      }
    }

    if (isSpeaking) {
      Button(
        onClick = {
          speakJob?.cancel()
          speakJob = null
          isSpeaking = false
        },
        modifier = Modifier.size(80.dp),
        shape = CircleShape,
        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
      ) {
        Icon(Icons.Rounded.Stop, contentDescription = "Stop", modifier = Modifier.size(32.dp))
      }
      Text(
        "Speaking… tap to stop",
        color = MaterialTheme.colorScheme.error,
        style = MaterialTheme.typography.bodyMedium,
      )
    } else {
      Button(
        onClick = {
          if (text.isBlank()) return@Button
          errorMessage = null
          isSpeaking = true
          speakJob = scope.launch {
            val samples = withContext(Dispatchers.Default) {
              engine.synthesize(text, sid = voiceId, speed = speed)
            }
            if (samples != null && samples.isNotEmpty()) {
              withContext(Dispatchers.IO) { playPcm(samples, engine.sampleRate) }
            } else {
              errorMessage = "Synthesis failed — check logcat for details"
            }
            isSpeaking = false
          }
        },
        modifier = Modifier.size(80.dp),
        shape = CircleShape,
        enabled = text.isNotBlank(),
        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
      ) {
        Icon(Icons.Rounded.PlayArrow, contentDescription = "Speak", modifier = Modifier.size(32.dp))
      }
      Text(
        "Tap to speak",
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.bodyMedium,
      )
    }

    errorMessage?.let {
      Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
    }
    Spacer(Modifier.height(8.dp))
  }
}

@Composable
fun TtsScreen(model: Model) {
  val scope = rememberCoroutineScope()
  var text by remember { mutableStateOf("Hello! Welcome to Box on-device text to speech.") }
  var speed by remember { mutableFloatStateOf(1.0f) }
  var speakerId by remember { mutableIntStateOf(0) }
  var isGenerating by remember { mutableStateOf(false) }
  var status by remember { mutableStateOf("") }

  Column(
    modifier = Modifier
      .fillMaxSize()
      .verticalScroll(rememberScrollState())
      .padding(24.dp),
    verticalArrangement = Arrangement.spacedBy(16.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    OutlinedTextField(
      value = text,
      onValueChange = { text = it },
      modifier = Modifier.fillMaxWidth().height(160.dp),
      label = { Text("Text to speak") },
    )

    Card(modifier = Modifier.fillMaxWidth()) {
      Column(
        modifier = Modifier.fillMaxWidth().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Text("Speed: ${"%.2f".format(speed)}×", style = MaterialTheme.typography.bodyMedium)
        Slider(value = speed, onValueChange = { speed = it }, valueRange = 0.5f..2.0f)

        Text("Speaker ID: $speakerId", style = MaterialTheme.typography.bodyMedium)
        Slider(
          value = speakerId.toFloat(),
          onValueChange = { speakerId = it.toInt() },
          valueRange = 0f..10f,
        )
      }
    }

    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.Center,
    ) {
      Button(
        onClick = {
          val ttsEngine = model.instance as? BoxTtsEngine
          val supertonicEngine = model.instance as? com.google.ai.edge.gallery.engine.SupertonicEngine
          if (ttsEngine == null && supertonicEngine == null) {
            status = "TTS model not initialized."
            return@Button
          }
          scope.launch {
            isGenerating = true
            status = "Synthesizing…"
            val samples = withContext(Dispatchers.Default) {
              ttsEngine?.synthesize(text, sid = speakerId, speed = speed)
                ?: supertonicEngine?.synthesize(text, sid = speakerId, speed = speed)
            }
            val sr = ttsEngine?.sampleRate ?: supertonicEngine?.sampleRate ?: 24000
            if (samples != null && samples.isNotEmpty()) {
              status = "Playing (${samples.size / sr}s)"
              withContext(Dispatchers.IO) { playPcm(samples, sr) }
              status = "Done"
            } else {
              status = "Synthesis failed."
            }
            isGenerating = false
          }
        },
        enabled = !isGenerating && text.isNotBlank(),
        modifier = Modifier.size(80.dp),
        shape = CircleShape,
      ) {
        if (isGenerating) {
          CircularProgressIndicator(
            modifier = Modifier.size(28.dp),
            color = MaterialTheme.colorScheme.onPrimary,
            strokeWidth = 2.dp,
          )
        } else {
          Icon(Icons.Rounded.PlayArrow, contentDescription = "Speak", modifier = Modifier.size(32.dp))
        }
      }
    }
    Text(
      if (status.isNotEmpty()) status else "Tap to speak",
      style = MaterialTheme.typography.bodyMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
  }
}

private fun playPcm(samples: FloatArray, sampleRate: Int) {
  val pcm16 = ShortArray(samples.size) { i ->
    (samples[i].coerceIn(-1f, 1f) * 32767f).toInt().toShort()
  }
  val minBuf = AudioTrack.getMinBufferSize(
    sampleRate,
    AudioFormat.CHANNEL_OUT_MONO,
    AudioFormat.ENCODING_PCM_16BIT,
  )
  val track = AudioTrack.Builder()
    .setAudioAttributes(
      AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()
    )
    .setAudioFormat(
      AudioFormat.Builder()
        .setSampleRate(sampleRate)
        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
        .build()
    )
    .setBufferSizeInBytes(maxOf(minBuf, pcm16.size * 2))
    .setTransferMode(AudioTrack.MODE_STATIC)
    .build()
  track.write(pcm16, 0, pcm16.size)
  track.play()
  Thread.sleep(((pcm16.size.toDouble() / sampleRate) * 1000).toLong() + 100)
  track.stop()
  track.release()
}

private fun piperModel(
  name: String,
  dir: String,
  file: String,
  info: String,
  sizeInBytes: Long,
): Model = Model(
  name = name,
  info = info,
  url = "https://huggingface.co/csukuangfj/vits-piper-$dir/resolve/main/$file?download=true",
  sizeInBytes = sizeInBytes,
  downloadFileName = file,
  version = "main",
  showBenchmarkButton = false,
  showRunAgainButton = false,
)

class TtsTask @Inject constructor() : CustomTask {
  override val task: Task = Task(
    id = BuiltInTaskId.TTS,
    label = "Text to Speech",
    category = Category.VOICE,
    icon = Icons.Outlined.RecordVoiceOver,
    description = "On-device text-to-speech via Sherpa-ONNX. Pick a voice and the model downloads in one tap. Audio is synthesised fully offline.",
    shortDescription = "On-device TTS",
    models = mutableListOf(
      piperModel("Amy (US English)", "en_US-amy-medium", "en_US-amy-medium.onnx", "Warm female US English voice (~63 MB). Improved medium-quality Piper synthesis.", 66_322_432L),
      piperModel("Ryan (US English)", "en_US-ryan-high", "en_US-ryan-high.onnx", "Clear male US English voice (~121 MB). High-quality Piper synthesis.", 126_877_696L),
      piperModel("Lessac (US English)", "en_US-lessac-medium", "en_US-lessac-medium.onnx", "Clear neutral US English voice (~63 MB). Medium quality Piper model.", 63_201_425L),
      piperModel("Cori (British English)", "en_GB-cori-high", "en_GB-cori-high.onnx", "Female British English voice (~114 MB). High-quality Piper synthesis.", 119_537_664L),
      piperModel("Alan (British English)", "en_GB-alan-low", "en_GB-alan-low.onnx", "Male British English voice (~63 MB). Fast Piper synthesis.", 63_104_662L),
      piperModel("LibriTTS-R (US English)", "en_US-libritts_r-medium", "en_US-libritts_r-medium.onnx", "116-speaker US English voice (~111 MB). Medium-quality Piper synthesis from LibriTTS-R.", 116_000_000L),
      piperModel("HFC Female (US English)", "en_US-hfc_female-medium", "en_US-hfc_female-medium.onnx", "Female US English voice (~65 MB). Medium-quality Piper synthesis.", 65_000_000L),
      piperModel("HFC Male (US English)", "en_US-hfc_male-medium", "en_US-hfc_male-medium.onnx", "Male US English voice (~65 MB). Medium-quality Piper synthesis.", 65_000_000L),
      piperModel("Arctic (US English)", "en_US-arctic-medium", "en_US-arctic-medium.onnx", "18-speaker US English voice (~68 MB). Medium-quality Piper synthesis from ARCTIC corpus.", 68_000_000L),
      piperModel("Thorsten (German)", "de_DE-thorsten-high", "de_DE-thorsten-high.onnx", "Male German voice (~121 MB). High-quality Piper synthesis.", 121_000_000L),
      piperModel("UPMC (French)", "fr_FR-upmc-medium", "fr_FR-upmc-medium.onnx", "2-speaker French voice (~65 MB). Medium-quality Piper synthesis.", 65_000_000L),
      piperModel("MLS 10246 (Spanish)", "es_ES-mls_10246-low", "es_ES-mls_10246-low.onnx", "Spanish voice (~28 MB). Fast low-quality Piper synthesis.", 28_000_000L),
      piperModel("Huayan (Chinese)", "zh_CN-huayan-medium", "zh_CN-huayan-medium.onnx", "Mandarin Chinese voice (~63 MB). Medium-quality Piper synthesis.", 63_000_000L),
      Model(
        name = "Kokoro (English)",
        info = "American & British voices via Kokoro 82M (~326 MB model + ~28 MB voices). Select voice by speaker ID in settings.",
        url = "https://huggingface.co/csukuangfj/kokoro-multi-lang-v1_0/resolve/main/model.onnx",
        sizeInBytes = 325_560_556L,
        downloadFileName = "model.onnx",
        version = "v1_0",
        showBenchmarkButton = false,
        showRunAgainButton = false,
      ),
    ),
  )

  override fun initializeModelFn(
    context: Context,
    coroutineScope: CoroutineScope,
    model: Model,
    onDone: (String) -> Unit,
  ) {
    coroutineScope.launch(Dispatchers.Default) {
      val modelPath = model.getPath(context)
      val modelFile = File(modelPath)
      val modelDir = modelFile.parentFile
      if (modelDir == null || !modelFile.exists()) {
        onDone("TTS model file not found at $modelPath")
        return@launch
      }

      if (model.name.startsWith("Kokoro")) {
        val voicesFile = File(modelDir, "voices.bin")
        if (!voicesFile.exists() &&
          !downloadCompanionFile(
            voicesFile,
            "https://huggingface.co/csukuangfj/kokoro-multi-lang-v1_0/resolve/main/voices.bin",
          )
        ) {
          onDone("Failed to download Kokoro voices.bin")
          return@launch
        }
        val tokensFile = File(modelDir, "tokens.txt")
        if (!tokensFile.exists() &&
          !downloadCompanionFile(
            tokensFile,
            "https://huggingface.co/csukuangfj/kokoro-multi-lang-v1_0/resolve/main/tokens.txt",
          )
        ) {
          onDone("Failed to download Kokoro tokens.txt")
          return@launch
        }
        if (!hasOnnxMetadata(modelFile, "sample_rate")) appendOnnxMetadataEntry(modelFile, "sample_rate", "24000")
        if (!hasOnnxMetadata(modelFile, "n_speakers")) appendOnnxMetadataEntry(modelFile, "n_speakers", "1")
        if (!hasOnnxMetadata(modelFile, "has_espeak")) appendOnnxMetadataEntry(modelFile, "has_espeak", "1")
        if (!hasOnnxMetadata(modelFile, "style_dim")) appendOnnxMetadataEntry(modelFile, "style_dim", "256")
        val engine = BoxTtsEngine()
        if (engine.loadModel(context, modelDir.absolutePath, "model.onnx", "voices.bin")) {
          model.instance = engine
          onDone("")
        } else {
          onDone("Failed to load Kokoro model")
        }
        return@launch
      }

      val configFile = File(modelDir, "${modelFile.name}.json")
      if (!configFile.exists() && model.url.isNotEmpty()) {
        downloadCompanionFile(configFile, "${model.url}.json")
      }
      val tokensFile = File(modelDir, "tokens.txt")
      if (!tokensFile.exists()) {
        val slash = model.url.lastIndexOf('/')
        val tokensUrl = if (slash > 0) "${model.url.substring(0, slash + 1)}tokens.txt" else null
        val ok = (tokensUrl != null && downloadCompanionFile(tokensFile, tokensUrl)) ||
          downloadCompanionFile(
            tokensFile,
            "https://huggingface.co/csukuangfj/vits-piper-en_US-amy-medium/resolve/main/tokens.txt",
          )
        if (!ok) {
          if (model.imported) {
            onDone("Failed to download tokens.txt. Place it next to ${modelFile.name}.")
            return@launch
          }
          Log.w("TtsTask", "tokens.txt unavailable for ${model.name} — continuing anyway")
        }
      }
      if (!hasOnnxMetadata(modelFile, "sample_rate")) {
        if (model.imported) {
          onDone("Not a supported Piper VITS model. Import a .onnx file from a Piper voice (e.g. from huggingface.co/csukuangfj/vits-piper-*).")
          return@launch
        }
        if (!configFile.exists()) {
          onDone("Model file appears incompatible (missing sample_rate metadata). Please re-download.")
          return@launch
        }
        if (!appendOnnxMetadataEntry(modelFile, "sample_rate", "22050")) {
          onDone("Failed to prepare model (metadata patch failed)")
          return@launch
        }
      }
      if (!hasOnnxMetadata(modelFile, "n_speakers")) {
        if (model.imported) {
          onDone("Not a supported Piper VITS model. Import a .onnx file from a Piper voice (e.g. from huggingface.co/csukuangfj/vits-piper-*).")
          return@launch
        }
        val numSpeakers = if (configFile.exists()) {
          runCatching { JSONObject(configFile.readText()).optInt("num_speakers", 1).coerceAtLeast(1) }
            .getOrDefault(1)
        } else 1
        appendOnnxMetadataEntry(modelFile, "n_speakers", numSpeakers.toString())
      }
      if (!hasOnnxMetadata(modelFile, "language")) {
        appendOnnxMetadataEntry(modelFile, "language", "en")
      }
      val voicesFile = File(modelDir, "voices.bin")
      val engine = BoxTtsEngine()
      val ok = engine.loadModel(
        context = context,
        modelDir = modelDir.absolutePath,
        modelName = modelFile.name,
        lexicon = if (voicesFile.exists()) voicesFile.name else "",
      )
      if (ok) {
        model.instance = engine
        onDone("")
      } else {
        onDone("Failed to load TTS model from $modelPath")
      }
    }
  }

  override fun cleanUpModelFn(
    context: Context,
    coroutineScope: CoroutineScope,
    model: Model,
    onDone: () -> Unit,
  ) {
    (model.instance as? BoxTtsEngine)?.release()
    onDone()
  }

  @Composable
  override fun MainScreen(data: Any) {
    val customData = data as CustomTaskData
    val selectedModel = customData.modelManagerViewModel.uiState.value.selectedModel
    TtsScreen(model = selectedModel)
  }
}

@Module
@InstallIn(SingletonComponent::class)
internal object TtsTaskModule {
  @Provides
  @IntoSet
  fun provideTask(): CustomTask = TtsTask()
}

private fun downloadCompanionFile(destFile: File, url: String): Boolean {
  return try {
    destFile.parentFile?.mkdirs()
    val tmp = File(destFile.parentFile, "${destFile.name}.tmp")
    val conn = (URL(url).openConnection() as HttpURLConnection).apply {
      instanceFollowRedirects = true
      connectTimeout = 15_000
      readTimeout = 60_000
    }
    try {
      if (conn.responseCode !in 200..299) return false
      conn.inputStream.use { input ->
        FileOutputStream(tmp).use { output -> input.copyTo(output) }
      }
      if (tmp.exists() && tmp.length() > 0L) {
        if (destFile.exists()) destFile.delete()
        tmp.renameTo(destFile)
      } else {
        false
      }
    } finally {
      conn.disconnect()
    }
  } catch (t: Throwable) {
    Log.w("TtsTask", "downloadCompanionFile failed for $url", t)
    false
  }
}

private fun hasOnnxMetadata(file: File, key: String): Boolean {
  val needle = key.toByteArray(Charsets.UTF_8)
  return try {
    RandomAccessFile(file, "r").use { raf ->
      val len = raf.length()
      val headSize = minOf(131_072L, len).toInt()
      val head = ByteArray(headSize)
      raf.seek(0L)
      val headRead = raf.read(head)
      if (headRead > 0 && bytesContain(head, headRead, needle)) return true
      if (len > 131_072L) {
        val tail = ByteArray(131_072)
        raf.seek(len - 131_072L)
        val tailRead = raf.read(tail)
        if (tailRead > 0 && bytesContain(tail, tailRead, needle)) return true
      }
      false
    }
  } catch (_: Throwable) {
    false
  }
}

private fun bytesContain(haystack: ByteArray, length: Int, needle: ByteArray): Boolean {
  if (needle.isEmpty() || length < needle.size) return false
  for (i in 0..(length - needle.size)) {
    var match = true
    for (j in needle.indices) {
      if (haystack[i + j] != needle[j]) {
        match = false
        break
      }
    }
    if (match) return true
  }
  return false
}

private fun appendOnnxMetadataEntry(file: File, key: String, value: String): Boolean {
  return try {
    val keyBytes = key.toByteArray(Charsets.UTF_8)
    val valBytes = value.toByteArray(Charsets.UTF_8)
    val entry = ByteArrayOutputStream().apply {
      write(10) // field 1 (key), wire type 2
      writeVarint(keyBytes.size)
      write(keyBytes)
      write(18) // field 2 (value), wire type 2
      writeVarint(valBytes.size)
      write(valBytes)
    }.toByteArray()
    FileOutputStream(file, true).use { out ->
      out.write(114) // field 14 (metadata_props), wire type 2
      out.writeVarint(entry.size)
      out.write(entry)
    }
    true
  } catch (t: Throwable) {
    Log.e("TtsTask", "appendOnnxMetadataEntry failed for ${file.name}", t)
    false
  }
}

private fun OutputStream.writeVarint(value: Int) {
  var v = value
  while (v > 127) {
    write((v and 127) or 128)
    v = v ushr 7
  }
  write(v)
}
