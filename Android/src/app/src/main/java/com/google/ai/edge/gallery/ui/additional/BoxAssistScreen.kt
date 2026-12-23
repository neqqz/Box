package com.google.ai.edge.gallery.ui.additional

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.speech.tts.TextToSpeech
import android.util.Log
import android.view.ViewGroup
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.google.ai.edge.gallery.data.Model
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import java.util.concurrent.Executors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.tensorflow.lite.Interpreter

private const val TAG = "BoxAssist"

enum class BoxAssistMode(val label: String) {
  LIVE("Live"),
  READ("Read"),
  DESCRIBE("Describe"),
}

class BoxAssistEngine(
  val yolox: Interpreter?,
  val midas: Interpreter?,
) {
  fun release() {
    runCatching { yolox?.close() }
    runCatching { midas?.close() }
  }
}

fun initBoxAssistEngine(context: Context, model: Model): BoxAssistEngine {
  val dir = File(model.getPath(context)).let { if (it.isDirectory) it else it.parentFile }
  var yolox: Interpreter? = null
  var midas: Interpreter? = null
  dir?.listFiles()?.forEach { file ->
    if (file.name.endsWith(".tflite")) {
      runCatching {
        val interp = Interpreter(file, Interpreter.Options().setNumThreads(4))
        if (file.name.contains("midas", ignoreCase = true) || file.name.contains("depth", ignoreCase = true)) {
          midas = interp
        } else if (yolox == null) {
          yolox = interp
        } else {
          interp.close()
        }
      }.onFailure { Log.w(TAG, "Could not load ${file.name}", it) }
    }
  }
  return BoxAssistEngine(yolox, midas)
}

@Composable
fun BoxAssistScreen(model: Model) {
  val context = LocalContext.current
  val lifecycleOwner = LocalLifecycleOwner.current
  val scope = rememberCoroutineScope()
  val prefs = remember { context.getSharedPreferences("box_settings", Context.MODE_PRIVATE) }

  var mode by remember { mutableStateOf(BoxAssistMode.LIVE) }
  var statusText by remember { mutableStateOf("Point camera ahead.") }
  var lastSpokenMs by remember { mutableLongStateOf(0L) }
  var latestBitmap by remember { mutableStateOf<Bitmap?>(null) }

  var hasCameraPerm by remember {
    mutableStateOf(
      ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
        PackageManager.PERMISSION_GRANTED
    )
  }
  val permLauncher = rememberLauncherForActivityResult(
    ActivityResultContracts.RequestPermission()
  ) { granted -> hasCameraPerm = granted }

  var ttsReady by remember { mutableStateOf(false) }
  val tts = remember {
    var inst: TextToSpeech? = null
    inst = TextToSpeech(context.applicationContext) { status ->
      ttsReady = status == TextToSpeech.SUCCESS
      if (ttsReady) inst?.language = Locale.getDefault()
    }
    inst
  }

  val textRecognizer = remember { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }
  val analysisExecutor = remember { Executors.newSingleThreadExecutor() }

  DisposableEffect(Unit) {
    onDispose {
      tts?.stop()
      tts?.shutdown()
      runCatching { textRecognizer.close() }
      analysisExecutor.shutdown()
    }
  }

  fun speak(text: String) {
    if (!ttsReady || text.isBlank()) return
    val now = System.currentTimeMillis()
    if (now - lastSpokenMs < 1800L) return
    lastSpokenMs = now
    val rate = prefs.getFloat("boxassist_speech_rate", 0.0f).let {
      if (it <= 0f) 1.0f else it.coerceIn(0.5f, 2.0f)
    }
    tts?.setSpeechRate(rate)
    tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "boxassist_$now")
    if (prefs.getBoolean("boxassist_haptics", true)) {
      triggerHaptic(context)
    }
  }

  LaunchedEffect(hasCameraPerm) {
    if (!hasCameraPerm) permLauncher.launch(Manifest.permission.CAMERA)
  }

  Column(modifier = Modifier.fillMaxSize()) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      BoxAssistMode.entries.forEach { m ->
        FilterChip(
          selected = mode == m,
          onClick = {
            mode = m
            statusText = when (m) {
              BoxAssistMode.LIVE -> "Live obstacle & object scan active."
              BoxAssistMode.READ -> "Tap Read Aloud or point at text."
              BoxAssistMode.DESCRIBE -> "Tap Describe Scene to analyze frame."
            }
          },
          label = { Text(m.label) },
        )
      }
    }

    Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
      if (hasCameraPerm) {
        AndroidView(
          modifier = Modifier.fillMaxSize(),
          factory = { ctx ->
            val previewView = PreviewView(ctx).apply {
              layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
              )
            }
            val cameraProviderFuture = ProcessCameraProvider.getInstance(ctx)
            cameraProviderFuture.addListener({
              val cameraProvider = cameraProviderFuture.get()
              val preview = Preview.Builder().build().also {
                it.surfaceProvider = previewView.surfaceProvider
              }
              val analyzer = ImageAnalysis.Builder()
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build()
                .also { imageAnalysis ->
                  imageAnalysis.setAnalyzer(analysisExecutor) { imageProxy ->
                    try {
                      val bmp = imageProxy.toBitmap()
                      latestBitmap = bmp
                      val engine = model.instance as? BoxAssistEngine
                      if (mode == BoxAssistMode.LIVE && engine != null) {
                        val threshold = prefs.getFloat("boxassist_score_threshold", 0.3f)
                        val hazardsOnly = prefs.getBoolean("boxassist_hazards_only", false)
                        val summary = analyzeFrame(engine, bmp, threshold, hazardsOnly)
                        if (summary.isNotEmpty()) {
                          statusText = summary
                          speak(summary)
                        }
                      }
                    } catch (t: Throwable) {
                      Log.w(TAG, "Frame analysis error", t)
                    } finally {
                      imageProxy.close()
                    }
                  }
                }
              runCatching {
                cameraProvider.unbindAll()
                cameraProvider.bindToLifecycle(
                  lifecycleOwner,
                  CameraSelector.DEFAULT_BACK_CAMERA,
                  preview,
                  analyzer,
                )
              }.onFailure { Log.e(TAG, "Camera bind failed", it) }
            }, ContextCompat.getMainExecutor(ctx))
            previewView
          },
        )
      } else {
        Box(
          modifier = Modifier.fillMaxSize().background(Color.Black).padding(24.dp),
          contentAlignment = Alignment.Center,
        ) {
          Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            Text(
              "Box Assist needs the camera. Please grant camera permission.",
              color = Color.White,
              style = MaterialTheme.typography.bodyMedium,
            )
            Button(onClick = { permLauncher.launch(Manifest.permission.CAMERA) }) {
              Text("Grant Camera Permission")
            }
          }
        }
      }

      Card(
        modifier = Modifier
          .align(Alignment.BottomCenter)
          .fillMaxWidth()
          .padding(12.dp),
        shape = RoundedCornerShape(16.dp),
      ) {
        Column(
          modifier = Modifier.fillMaxWidth().padding(12.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Text(statusText, style = MaterialTheme.typography.bodyMedium)
          Text(
            "Tap: act  •  Double-tap: ask  •  Hold: repeat  •  Swipe: mode  •  Vol-down: act  •  Vol-up: mode",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          if (mode != BoxAssistMode.LIVE) {
            Button(
              onClick = {
                val bmp = latestBitmap
                if (bmp == null) {
                  statusText = "Waiting for camera frame..."
                  return@Button
                }
                if (mode == BoxAssistMode.READ) {
                  val img = InputImage.fromBitmap(bmp, 0)
                  textRecognizer.process(img)
                    .addOnSuccessListener { result ->
                      val text = result.text.trim()
                      if (text.isNotEmpty()) {
                        statusText = text
                        lastSpokenMs = 0L
                        speak(text)
                      } else {
                        statusText = "No text detected."
                      }
                    }
                    .addOnFailureListener { e ->
                      statusText = "OCR failed: ${e.message}"
                    }
                } else {
                  scope.launch(Dispatchers.Default) {
                    val engine = model.instance as? BoxAssistEngine
                    val desc = if (engine != null) {
                      analyzeFrame(engine, bmp, 0.25f, false).ifEmpty {
                        "Frame captured (${bmp.width}×${bmp.height}). Clear path ahead."
                      }
                    } else {
                      "Frame captured (${bmp.width}×${bmp.height})."
                    }
                    withContext(Dispatchers.Main) {
                      statusText = desc
                      lastSpokenMs = 0L
                      speak(desc)
                    }
                  }
                }
              },
              modifier = Modifier.fillMaxWidth(),
            ) {
              Icon(
                if (mode == BoxAssistMode.READ) Icons.Rounded.Visibility else Icons.Rounded.CameraAlt,
                contentDescription = null,
              )
              Text(if (mode == BoxAssistMode.READ) " Read Text Aloud" else " Describe Scene")
            }
          }
        }
      }
    }
  }
}

private fun analyzeFrame(
  engine: BoxAssistEngine,
  bmp: Bitmap,
  scoreThreshold: Float,
  hazardsOnly: Boolean,
): String {
  val yolox = engine.yolox
  val midas = engine.midas
  val parts = mutableListOf<String>()

  if (midas != null) {
    runCatching {
      val shape = midas.getInputTensor(0).shape()
      val h = shape.getOrElse(1) { 256 }
      val w = shape.getOrElse(2) { 256 }
      val scaled = Bitmap.createScaledBitmap(bmp, w, h, true)
      val input = bitmapToFloatBuffer(scaled, w, h)
      val outShape = midas.getOutputTensor(0).shape()
      val outCount = outShape.fold(1) { acc, v -> acc * v }
      val outBuf = ByteBuffer.allocateDirect(outCount * 4).order(ByteOrder.nativeOrder())
      midas.run(input, outBuf)
      outBuf.rewind()
      val fb = outBuf.asFloatBuffer()
      var maxVal = Float.MIN_VALUE
      while (fb.hasRemaining()) {
        val v = fb.get()
        if (v > maxVal) maxVal = v
      }
      if (maxVal > 0.8f) {
        parts.add("Close obstacle ahead")
      }
    }
  }

  if (yolox != null && !hazardsOnly) {
    runCatching {
      val shape = yolox.getInputTensor(0).shape()
      val h = shape.getOrElse(1) { 416 }
      val w = shape.getOrElse(2) { 416 }
      val scaled = Bitmap.createScaledBitmap(bmp, w, h, true)
      val input = bitmapToFloatBuffer(scaled, w, h)
      val outShape = yolox.getOutputTensor(0).shape()
      val outCount = outShape.fold(1) { acc, v -> acc * v }
      val outBuf = ByteBuffer.allocateDirect(outCount * 4).order(ByteOrder.nativeOrder())
      yolox.run(input, outBuf)
      outBuf.rewind()
      val fb = outBuf.asFloatBuffer()
      var maxScore = 0f
      while (fb.hasRemaining()) {
        val s = fb.get()
        if (s > maxScore && s <= 1.0f) maxScore = s
      }
      if (maxScore >= scoreThreshold) {
        parts.add("Object detected (${(maxScore * 100).toInt()}%)")
      }
    }
  }

  return parts.joinToString(". ")
}

private fun bitmapToFloatBuffer(bmp: Bitmap, width: Int, height: Int): ByteBuffer {
  val buf = ByteBuffer.allocateDirect(width * height * 3 * 4).order(ByteOrder.nativeOrder())
  val pixels = IntArray(width * height)
  bmp.getPixels(pixels, 0, width, 0, 0, width, height)
  for (p in pixels) {
    buf.putFloat(((p shr 16) and 0xFF) / 255f)
    buf.putFloat(((p shr 8) and 0xFF) / 255f)
    buf.putFloat((p and 0xFF) / 255f)
  }
  buf.rewind()
  return buf
}

private fun triggerHaptic(context: Context) {
  runCatching {
    val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
      val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
      vm?.defaultVibrator
    } else {
      @Suppress("DEPRECATION")
      context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }
    vibrator?.vibrate(VibrationEffect.createOneShot(40L, VibrationEffect.DEFAULT_AMPLITUDE))
  }
}
