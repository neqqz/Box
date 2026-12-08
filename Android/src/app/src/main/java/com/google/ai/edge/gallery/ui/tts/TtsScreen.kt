package com.google.ai.edge.gallery.ui.tts

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.RecordVoiceOver
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.unit.dp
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
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun TtsScreen(model: Model) {
  val scope = rememberCoroutineScope()
  var text by remember { mutableStateOf("Hello! Welcome to Box on-device text to speech.") }
  var speed by remember { mutableFloatStateOf(1.0f) }
  var speakerId by remember { mutableIntStateOf(0) }
  var isGenerating by remember { mutableStateOf(false) }
  var status by remember { mutableStateOf("") }

  Column(
    modifier = Modifier.fillMaxSize().padding(16.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    OutlinedTextField(
      value = text,
      onValueChange = { text = it },
      modifier = Modifier.fillMaxWidth().weight(1f),
      label = { Text("Text to speak") },
    )

    Text("Speed: ${"%.2f".format(speed)}×", style = MaterialTheme.typography.labelMedium)
    Slider(value = speed, onValueChange = { speed = it }, valueRange = 0.5f..2.0f)

    Text("Speaker ID: $speakerId", style = MaterialTheme.typography.labelMedium)
    Slider(
      value = speakerId.toFloat(),
      onValueChange = { speakerId = it.toInt() },
      valueRange = 0f..10f,
    )

    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Button(
        onClick = {
          val engine = model.instance as? BoxTtsEngine
          if (engine == null) {
            status = "TTS model not initialized."
            return@Button
          }
          scope.launch {
            isGenerating = true
            status = "Synthesizing…"
            val samples = withContext(Dispatchers.Default) {
              engine.synthesize(text, sid = speakerId, speed = speed)
            }
            if (samples != null && samples.isNotEmpty()) {
              status = "Playing (${samples.size / engine.sampleRate}s)"
              withContext(Dispatchers.IO) { playPcm(samples, engine.sampleRate) }
              status = "Done"
            } else {
              status = "Synthesis failed."
            }
            isGenerating = false
          }
        },
        enabled = !isGenerating && text.isNotBlank(),
      ) {
        if (isGenerating) {
          CircularProgressIndicator()
        } else {
          Icon(Icons.Rounded.PlayArrow, contentDescription = null)
        }
        Text(" Speak")
      }
      if (status.isNotEmpty()) {
        Text(status, style = MaterialTheme.typography.bodySmall)
      }
    }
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
    description = "On-device text-to-speech via Sherpa-ONNX. Audio is synthesised fully offline.",
    shortDescription = "On-device TTS",
    models = mutableListOf(
      piperModel("Amy (US English)", "en_US-amy-medium", "en_US-amy-medium.onnx", "Warm female US English voice (~63 MB).", 66_322_432L),
      piperModel("Ryan (US English)", "en_US-ryan-high", "en_US-ryan-high.onnx", "Clear male US English voice (~121 MB).", 126_877_696L),
      piperModel("Cori (British English)", "en_GB-cori-high", "en_GB-cori-high.onnx", "Female British English voice (~114 MB).", 119_537_664L),
      piperModel("Thorsten (German)", "de_DE-thorsten-high", "de_DE-thorsten-high.onnx", "Male German voice (~121 MB).", 121_000_000L),
    ),
  )

  override fun initializeModelFn(
    context: Context,
    coroutineScope: CoroutineScope,
    model: Model,
    onDone: (String) -> Unit,
  ) {
    coroutineScope.launch(Dispatchers.Default) {
      val engine = BoxTtsEngine()
      val modelFile = File(model.getPath(context))
      val ok = engine.loadModel(
        context = context,
        modelDir = modelFile.parent ?: "",
        modelName = modelFile.name,
      )
      if (ok) {
        model.instance = engine
        onDone("")
      } else {
        onDone("Failed to load TTS model")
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
