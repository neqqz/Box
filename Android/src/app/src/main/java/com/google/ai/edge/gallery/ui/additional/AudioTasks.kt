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
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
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
import kotlin.math.min
import kotlin.random.Random
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val TAG = "BoxAudioTasks"

class SenseVoiceEngine {
  @Volatile
  private var recognizer: OfflineRecognizer? = null

  fun loadModel(modelDir: File): Boolean {
    release()
    return try {
      val onnxFile = modelDir.listFiles()?.firstOrNull { it.name.endsWith(".onnx") }
        ?: return false
      val tokensFile = modelDir.listFiles()?.firstOrNull { it.name == "tokens.txt" }
        ?: File(modelDir, "tokens.txt")
      if (!tokensFile.exists()) return false

      val svConfig = OfflineSenseVoiceModelConfig(
        model = onnxFile.absolutePath,
        language = "auto",
        useInverseTextNormalization = true,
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
      true
    } catch (t: Throwable) {
      Log.e(TAG, "Failed to load SenseVoice model from ${modelDir.absolutePath}", t)
      false
    }
  }

  fun transcribe(samples: FloatArray, sampleRate: Int = 16000): String {
    val rec = recognizer ?: return ""
    if (samples.isEmpty()) return ""
    val stream = rec.createStream()
    return try {
      stream.acceptWaveform(samples, sampleRate)
      rec.decode(stream)
      rec.getResult(stream).text.trim()
    } finally {
      stream.release()
    }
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
fun SenseVoiceScreen(model: Model) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  var isRecording by remember { mutableStateOf(false) }
  var isTranscribing by remember { mutableStateOf(false) }
  var transcript by remember { mutableStateOf("") }
  var status by remember { mutableStateOf("Tap Start Recording to speak.") }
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

  Column(
    modifier = Modifier.fillMaxSize().padding(16.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    Text("SenseVoice Multilingual ASR", style = MaterialTheme.typography.titleMedium)
    Text(status, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Row(
      modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
      horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      FilterChip(
        selected = showPunctuation,
        onClick = { showPunctuation = !showPunctuation },
        label = { Text("Punctuation & numbers") },
      )
      FilterChip(
        selected = showEmotion,
        onClick = { showEmotion = !showEmotion },
        label = { Text("Show emotion") },
      )
      FilterChip(
        selected = showAudioEvents,
        onClick = { showAudioEvents = !showAudioEvents },
        label = { Text("Show audio events") },
      )
    }

    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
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
            status = "Transcribing..."
            scope.launch(Dispatchers.Default) {
              val samplesCopy = synchronized(recordedSamples) { recordedSamples.toFloatArray() }
              val text = engine.transcribe(samplesCopy, 16000)
              withContext(Dispatchers.Main) {
                isTranscribing = false
                if (text.isNotEmpty()) {
                  transcript = if (transcript.isBlank()) text else "$transcript\n$text"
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
        Spacer(Modifier.padding(4.dp))
        Text(if (isRecording) "Stop Recording" else "Start Recording")
      }

      if (isTranscribing) CircularProgressIndicator()
    }

    Card(modifier = Modifier.fillMaxWidth().weight(1f)) {
      Column(modifier = Modifier.fillMaxSize().padding(12.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text("Transcript", style = MaterialTheme.typography.labelLarge)
          if (transcript.isNotEmpty()) {
            IconButton(onClick = {
              val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
              cm.setPrimaryClip(ClipData.newPlainText("SenseVoice Transcript", transcript))
              status = "Copied to clipboard."
            }) {
              Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy")
            }
          }
        }
        Text(
          text = transcript.ifBlank { "Transcribed text will appear here." },
          modifier = Modifier.verticalScroll(rememberScrollState()),
          style = MaterialTheme.typography.bodyMedium,
        )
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
  maxDurationSec: Float = 15f,
) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  var prompt by remember { mutableStateOf("") }
  var durationSec by remember { mutableFloatStateOf(min(8f, maxDurationSec)) }
  var steps by remember { mutableIntStateOf(25) }
  var isGenerating by remember { mutableStateOf(false) }
  var progress by remember { mutableFloatStateOf(0f) }
  var status by remember { mutableStateOf("") }
  var lastSamples by remember { mutableStateOf<FloatArray?>(null) }
  var job by remember { mutableStateOf<Job?>(null) }

  DisposableEffect(Unit) {
    onDispose { job?.cancel() }
  }

  Column(
    modifier = Modifier.fillMaxSize().padding(16.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    Text(title, style = MaterialTheme.typography.titleMedium)
    OutlinedTextField(
      value = prompt,
      onValueChange = { prompt = it },
      modifier = Modifier.fillMaxWidth(),
      label = { Text("Describe the sound") },
      placeholder = { Text("warm lo-fi piano with rain, 80bpm") },
      minLines = 2,
    )

    Text("Length: ${durationSec.toInt()}s", style = MaterialTheme.typography.labelMedium)
    Slider(value = durationSec, onValueChange = { durationSec = it }, valueRange = 2f..maxDurationSec)

    Text("Diffusion steps: $steps", style = MaterialTheme.typography.labelMedium)
    Slider(value = steps.toFloat(), onValueChange = { steps = it.toInt() }, valueRange = 10f..50f)

    if (isGenerating) {
      LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
    }

    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
      Button(
        onClick = {
          if (isGenerating) {
            job?.cancel()
            isGenerating = false
            status = "Cancelled."
            return@Button
          }
          val engine = model.instance as? SoundGenEngine
          if (engine == null) {
            status = "Model not loaded on GPU."
            return@Button
          }
          isGenerating = true
          progress = 0f
          status = "Generating… 0%"
          job = scope.launch(Dispatchers.Default) {
            try {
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
                withContext(Dispatchers.Main) {
                  progress = p
                  status = "Generating… ${(p * 100).toInt()}%"
                }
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
                status = "Generated ${finalAudio.size / sampleRate}s audio."
              }
            } catch (t: Throwable) {
              withContext(Dispatchers.Main) {
                isGenerating = false
                status = "Generation failed: ${t.message}"
              }
            }
          }
        },
        enabled = prompt.isNotBlank() || isGenerating,
      ) {
        Text(if (isGenerating) "Cancel" else "Generate Audio")
      }

      val samples = lastSamples
      if (samples != null && samples.isNotEmpty() && !isGenerating) {
        OutlinedButton(onClick = {
          scope.launch(Dispatchers.IO) { playFloatPcm(samples, 44100) }
        }) {
          Icon(Icons.Rounded.PlayArrow, contentDescription = null)
          Text("Play")
        }
        OutlinedButton(onClick = {
          scope.launch(Dispatchers.IO) {
            val savedErr = saveWavToDownloads(context, samples, 44100, "SoundGenHD_${System.currentTimeMillis()}.wav")
            withContext(Dispatchers.Main) {
              if (savedErr == null) {
                status = "Saved to Music/SoundGen"
                Toast.makeText(context, "Saved to Music/SoundGen", Toast.LENGTH_SHORT).show()
              } else {
                status = "Export failed: $savedErr"
                Toast.makeText(context, "Export failed: $savedErr", Toast.LENGTH_SHORT).show()
              }
            }
          }
        }) {
          Icon(Icons.Rounded.Save, contentDescription = null)
          Text("Save")
        }
        OutlinedButton(onClick = {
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
        }) {
          Icon(Icons.Rounded.Share, contentDescription = null)
          Text("Share")
        }
      }
    }

    if (status.isNotEmpty()) {
      Text(status, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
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
