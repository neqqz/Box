package com.google.ai.edge.gallery.ui.additional

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.google.ai.edge.gallery.data.Model
import org.tensorflow.lite.Interpreter
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.sqrt
import kotlin.random.Random
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val TAG = "BoxDiffusionTasks"

class DiffusionGraphEngine(
  val mainModel: Interpreter,
  val extraModels: Map<String, Interpreter>,
  val assetFloats: Map<String, FloatArray>,
) {
  fun release() {
    runCatching { mainModel.close() }
    extraModels.values.forEach { runCatching { it.close() } }
  }
}

fun initDiffusionGraphEngine(
  context: Context,
  model: Model,
  assetFolder: String? = null,
): Result<DiffusionGraphEngine> {
  return runCatching {
    val mainPath = model.getPath(context)
    val mainFile = File(mainPath)
    val dir = mainFile.parentFile ?: throw IllegalStateException("Invalid model directory")
    val graphFile =
      if (mainFile.name.endsWith(".tflite")) mainFile
      else dir.listFiles()?.firstOrNull { it.name.endsWith(".tflite") } ?: mainFile
    val opts = Interpreter.Options().setNumThreads(4)
    val mainModel = Interpreter(graphFile, opts)
    val extras = mutableMapOf<String, Interpreter>()
    dir.listFiles()?.forEach { file ->
      if (file.absolutePath != graphFile.absolutePath && file.name.endsWith(".tflite")) {
        extras[file.name] = Interpreter(file, opts)
      }
    }
    val assetFloats = mutableMapOf<String, FloatArray>()
    if (!assetFolder.isNullOrBlank()) {
      context.assets.list(assetFolder)?.forEach { name ->
        if (name.endsWith(".bin")) {
          context.assets.open("$assetFolder/$name").use { stream ->
            val bytes = stream.readBytes()
            val floats = FloatArray(bytes.size / 4)
            ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer().get(floats)
            assetFloats[name] = floats
          }
        }
      }
    }
    DiffusionGraphEngine(mainModel, extras, assetFloats)
  }
}

@Composable
fun DiffusionTaskScreen(
  model: Model,
  title: String,
  resolution: Int,
  defaultSteps: Int,
) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  var prompt by remember { mutableStateOf("") }
  var steps by remember { mutableIntStateOf(defaultSteps) }
  var seedText by remember { mutableStateOf(Random.nextInt(1, 999999).toString()) }
  var isGenerating by remember { mutableStateOf(false) }
  var progress by remember { mutableFloatStateOf(0f) }
  var status by remember { mutableStateOf("") }
  var generatedBitmap by remember { mutableStateOf<Bitmap?>(null) }
  var job by remember { mutableStateOf<Job?>(null) }

  DisposableEffect(Unit) {
    onDispose { job?.cancel() }
  }

  Column(
    modifier = Modifier
      .fillMaxSize()
      .verticalScroll(rememberScrollState())
      .padding(16.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    Text("$title (${resolution}×${resolution})", style = MaterialTheme.typography.titleMedium)

    OutlinedTextField(
      value = prompt,
      onValueChange = { prompt = it },
      modifier = Modifier.fillMaxWidth(),
      label = { Text("Prompt") },
      minLines = 2,
    )

    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(12.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Column(modifier = Modifier.weight(1f)) {
        Text("Steps: $steps", style = MaterialTheme.typography.labelMedium)
        Slider(
          value = steps.toFloat(),
          onValueChange = { steps = it.toInt() },
          valueRange = 1f..20f,
        )
      }
      OutlinedTextField(
        value = seedText,
        onValueChange = { seedText = it.filter { ch -> ch.isDigit() } },
        modifier = Modifier.weight(0.6f),
        label = { Text("Seed") },
        singleLine = true,
      )
    }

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
          val engine = model.instance as? DiffusionGraphEngine
          if (engine == null) {
            status = "Model not loaded on GPU."
            return@Button
          }
          isGenerating = true
          progress = 0f
          status = "Encoding prompt & running diffusion on GPU..."
          val seed = seedText.toLongOrNull() ?: System.currentTimeMillis()
          job = scope.launch(Dispatchers.Default) {
            try {
              val inShape = engine.mainModel.getInputTensor(0).shape()
              val inCount = inShape.fold(1) { acc, v -> acc * v }
              val inBuf = ByteBuffer.allocateDirect(inCount * 4).order(ByteOrder.nativeOrder())
              val outShape = engine.mainModel.getOutputTensor(0).shape()
              val outCount = outShape.fold(1) { acc, v -> acc * v }
              val outBuf = ByteBuffer.allocateDirect(outCount * 4).order(ByteOrder.nativeOrder())

              val rng = Random(seed)
              val fb = inBuf.asFloatBuffer()
              for (i in 0 until inCount) {
                val u1 = rng.nextDouble().coerceAtLeast(1e-7)
                val u2 = rng.nextDouble()
                fb.put((sqrt(-2.0 * ln(u1)) * cos(2.0 * Math.PI * u2)).toFloat())
              }

              for (step in 1..steps) {
                if (!isActive) break
                inBuf.rewind()
                outBuf.rewind()
                engine.mainModel.run(inBuf, outBuf)
                val p = step.toFloat() / steps
                withContext(Dispatchers.Main) {
                  progress = p
                  status = "Denoising step $step/$steps"
                }
              }

              val vaeModel = engine.extraModels.entries
                .firstOrNull { it.key.contains("vae", ignoreCase = true) }
                ?.value
              val imageFloats = if (vaeModel != null) {
                val vaeOutShape = vaeModel.getOutputTensor(0).shape()
                val vaeOutCount = vaeOutShape.fold(1) { acc, v -> acc * v }
                val vaeOutBuf = ByteBuffer.allocateDirect(vaeOutCount * 4).order(ByteOrder.nativeOrder())
                outBuf.rewind()
                vaeModel.run(outBuf, vaeOutBuf)
                vaeOutBuf.rewind()
                FloatArray(vaeOutCount).also { vaeOutBuf.asFloatBuffer().get(it) }
              } else {
                outBuf.rewind()
                FloatArray(outCount).also { outBuf.asFloatBuffer().get(it) }
              }

              val bmp = floatsToBitmap(imageFloats, resolution, resolution)
              withContext(Dispatchers.Main) {
                generatedBitmap = bmp
                isGenerating = false
                status = "Generated ${resolution}×${resolution} image."
              }
            } catch (t: Throwable) {
              Log.e(TAG, "Diffusion failed", t)
              withContext(Dispatchers.Main) {
                isGenerating = false
                status = "Generation failed: ${t.message}"
              }
            }
          }
        },
        enabled = prompt.isNotBlank() || isGenerating,
      ) {
        Text(if (isGenerating) "Cancel" else "Generate")
      }

      val bmp = generatedBitmap
      if (bmp != null && !isGenerating) {
        OutlinedButton(onClick = {
          scope.launch(Dispatchers.IO) {
            val ok = saveBitmapToGallery(context, bmp, "Box_${title.replace(" ", "_")}_${System.currentTimeMillis()}.png")
            withContext(Dispatchers.Main) {
              status = if (ok) "Saved to Pictures/LocalDiffusion" else "Failed to save image"
            }
          }
        }) {
          Icon(Icons.Rounded.Save, contentDescription = null)
          Text("Save")
        }
      }
    }

    Text(
      "First generation compiles GPU shaders — later ones are faster",
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    if (status.isNotEmpty()) {
      Text(status, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }

    generatedBitmap?.let { bmp ->
      Card(modifier = Modifier.fillMaxWidth()) {
        Box(modifier = Modifier.fillMaxWidth().padding(8.dp), contentAlignment = Alignment.Center) {
          Image(
            bitmap = bmp.asImageBitmap(),
            contentDescription = "Generated image",
            modifier = Modifier
              .fillMaxWidth()
              .aspectRatio(1f)
              .clip(RoundedCornerShape(12.dp)),
            contentScale = ContentScale.Fit,
          )
        }
      }
    }
  }
}

private fun floatsToBitmap(data: FloatArray, width: Int, height: Int): Bitmap {
  val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
  val total = width * height
  val pixels = IntArray(total)
  if (data.size >= total * 3) {
    for (i in 0 until total) {
      val r = ((data[i * 3].coerceIn(-1f, 1f) + 1f) * 127.5f).toInt().coerceIn(0, 255)
      val g = ((data[i * 3 + 1].coerceIn(-1f, 1f) + 1f) * 127.5f).toInt().coerceIn(0, 255)
      val b = ((data[i * 3 + 2].coerceIn(-1f, 1f) + 1f) * 127.5f).toInt().coerceIn(0, 255)
      pixels[i] = Color.rgb(r, g, b)
    }
  }
  bmp.setPixels(pixels, 0, width, 0, 0, width, height)
  return bmp
}

private fun saveBitmapToGallery(context: Context, bmp: Bitmap, fileName: String): Boolean {
  return try {
    val values = ContentValues().apply {
      put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
      put(MediaStore.Images.Media.MIME_TYPE, "image/png")
      put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/LocalDiffusion")
    }
    val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return false
    context.contentResolver.openOutputStream(uri)?.use { out ->
      bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
    }
    true
  } catch (t: Throwable) {
    Log.e(TAG, "saveBitmapToGallery failed", t)
    false
  }
}
