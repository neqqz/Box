package com.google.ai.edge.gallery.ui.imagetools

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.os.Environment
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CancellationException
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.CenterFocusStrong
import androidx.compose.material.icons.outlined.Healing
import androidx.compose.material.icons.outlined.ContentCut
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Hd
import androidx.compose.material.icons.outlined.ImageSearch
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.google.ai.edge.gallery.customtasks.common.CustomTask
import com.google.ai.edge.gallery.customtasks.common.CustomTaskData
import com.google.ai.edge.gallery.data.BuiltInTaskId
import com.google.ai.edge.gallery.data.Category
import com.google.ai.edge.gallery.data.Model
import com.google.ai.edge.gallery.data.Task
import com.google.ai.edge.gallery.engine.ImageModel
import com.google.ai.edge.gallery.engine.TfliteImageToImageHelper
import com.google.ai.edge.gallery.ui.nanohub.NanoHubScreen
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

internal suspend fun decodeToolImage(
  context: Context,
  uri: android.net.Uri,
  erase: Boolean = false,
  maxSide: Int = Int.MAX_VALUE,
): Bitmap =
  withContext(Dispatchers.IO) {
    val source = ImageDecoder.createSource(context.contentResolver, uri)
    val decoded = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
      val w = info.size.width
      val h = info.size.height
      if (erase) {
        // Decode close to the 512px editor size, preserving the center crop.
        val sample = minOf(w, h) / 1024
        if (sample > 1) decoder.setTargetSampleSize(sample)
      } else if (maxOf(w, h) > maxSide) {
        val scale = maxSide.toFloat() / maxOf(w, h)
        decoder.setTargetSize((w * scale).toInt().coerceAtLeast(1), (h * scale).toInt().coerceAtLeast(1))
      }
      decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
      decoder.setTargetColorSpace(android.graphics.ColorSpace.get(android.graphics.ColorSpace.Named.SRGB))
    }
    if (erase) eraseCanvas(decoded) else decoded
  }

internal fun eraseCanvas(source: Bitmap): Bitmap {
  val side = minOf(source.width, source.height)
  val square = Bitmap.createBitmap(source, (source.width - side) / 2, (source.height - side) / 2, side, side)
  return Bitmap.createScaledBitmap(square, 512, 512, true)
}

internal fun saveBitmapToGallery(context: Context, bitmap: Bitmap, prefix: String = "box", folder: String = "Box"): Boolean {
  return try {
    val fileName = "${prefix}_${System.currentTimeMillis()}.png"
    val values = ContentValues().apply {
      put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
      put(MediaStore.Images.Media.MIME_TYPE, "image/png")
      put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/$folder")
      put(MediaStore.Images.Media.IS_PENDING, 1)
    }
    val resolver = context.contentResolver
    val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return false
    try {
      check(resolver.openOutputStream(uri)?.use { out ->
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
      } == true)
      values.clear()
      values.put(MediaStore.Images.Media.IS_PENDING, 0)
      check(resolver.update(uri, values, null, null) > 0)
      true
    } catch (e: Exception) {
      resolver.delete(uri, null, null)
      throw e
    }
  } catch (_: Exception) {
    false
  }
}

@Composable
fun ImageProcessingScreen(
  actionLabel: String,
  progressLabel: String,
  saveFolder: String,
  chooseEmptyLabel: String = "Choose image",
  chooseDifferentLabel: String = "Choose a different image",
  maxSide: Int = Int.MAX_VALUE,
  onProcess: suspend (Bitmap, (Float) -> Unit) -> Bitmap,
) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  var inputBitmap by remember { mutableStateOf<Bitmap?>(null) }
  var outputBitmap by remember { mutableStateOf<Bitmap?>(null) }
  var showOriginal by remember { mutableStateOf(false) }
  var resultText by remember { mutableStateOf("") }
  var progress by remember { mutableFloatStateOf(-1f) }
  var isProcessing by remember { mutableStateOf(false) }
  var saved by remember(outputBitmap) { mutableStateOf(false) }

  val picker = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.GetContent()
  ) { uri ->
    if (uri != null) {
      scope.launch {
        isProcessing = true
        try {
          inputBitmap = decodeToolImage(context, uri, maxSide = maxSide)
          outputBitmap = null
          showOriginal = false
          resultText = ""
        } catch (e: CancellationException) {
          throw e
        } catch (e: Exception) {
          Toast.makeText(context, "Failed to load image", Toast.LENGTH_SHORT).show()
        } finally {
          isProcessing = false
        }
      }
    }
  }

  val cameraLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.TakePicturePreview()
  ) { bmp ->
    if (bmp != null) {
      inputBitmap = bmp.copy(Bitmap.Config.ARGB_8888, false)
      outputBitmap = null
      showOriginal = false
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
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
      OutlinedButton(
        onClick = { picker.launch("image/*") },
        enabled = !isProcessing,
        modifier = Modifier.weight(1f),
      ) {
        Icon(Icons.Outlined.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(8.dp))
        Text(if (inputBitmap == null) chooseEmptyLabel else chooseDifferentLabel)
      }
      IconButton(onClick = { cameraLauncher.launch(null) }, enabled = !isProcessing) {
        Icon(Icons.Outlined.CameraAlt, contentDescription = "Camera")
      }
    }

      Button(
        onClick = {
          val bmp = inputBitmap ?: return@Button
          scope.launch {
            isProcessing = true
            try {
              resultText = ""
              progress = 0f
              outputBitmap = onProcess(bmp) { progress = it }
              showOriginal = false
            } catch (e: CancellationException) {
              throw e
            } catch (e: Exception) {
              resultText = "Error: ${e.message}"
            } finally {
              progress = -1f
              isProcessing = false
            }
          }
        },
        enabled = inputBitmap != null && !isProcessing,
        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
      ) {
        Text(actionLabel)
      }

    if (isProcessing) {
      if (progress >= 0f) {
        androidx.compose.material3.LinearProgressIndicator(
          progress = { progress.coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth()
        )
        Text("$progressLabel… ${(progress * 100).toInt()}%", style = MaterialTheme.typography.bodyMedium)
      } else {
        CircularProgressIndicator()
      }
    }

    if (resultText.isNotEmpty()) {
      Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        shape = RoundedCornerShape(14.dp),
      ) {
        Text(
          text = resultText,
          modifier = Modifier.padding(14.dp),
          style = MaterialTheme.typography.bodyMedium,
        )
      }
    }

    val outBmp = outputBitmap
    val inBmp = inputBitmap
    if (outBmp != null && inBmp != null) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          FilterChip(
            selected = !showOriginal,
            onClick = { showOriginal = false },
            label = { Text("Result") },
          )
          FilterChip(
            selected = showOriginal,
            onClick = { showOriginal = true },
            label = { Text("Original") },
          )
        }
      }
      OutlinedButton(
        onClick = {
          scope.launch {
            isProcessing = true
            try {
              saved = withContext(Dispatchers.IO) {
                saveBitmapToGallery(context, outBmp, "box_edit", saveFolder)
              }
              if (!saved) Toast.makeText(context, "Save failed", Toast.LENGTH_SHORT).show()
            } finally {
              isProcessing = false
            }
          }
        },
        enabled = !saved && !isProcessing,
        modifier = Modifier.fillMaxWidth(),
      ) {
        Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(6.dp))
        Text(if (saved) "Saved to Pictures/$saveFolder" else "Save to gallery")
      }
      val displayBmp = if (showOriginal) inBmp else outBmp
      Image(
        bitmap = displayBmp.asImageBitmap(),
        contentDescription = if (showOriginal) "Original image" else "Result image",
        modifier = Modifier
          .fillMaxWidth()
          .heightIn(max = 380.dp)
          .clip(RoundedCornerShape(14.dp))
          .background(MaterialTheme.colorScheme.surfaceContainer),
        contentScale = ContentScale.Fit,
      )
    } else if (inBmp != null) {
      Text("Input (${inBmp.width}×${inBmp.height})", fontWeight = FontWeight.SemiBold)
      Image(
        bitmap = inBmp.asImageBitmap(),
        contentDescription = "Input image",
        modifier = Modifier
          .fillMaxWidth()
          .heightIn(max = 380.dp)
          .clip(RoundedCornerShape(14.dp))
          .background(MaterialTheme.colorScheme.surfaceContainer),
        contentScale = ContentScale.Fit,
      )
    }
  }
}

@Composable
private fun MiganInpaintScreen(model: ImageModel) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  var inputBitmap by remember { mutableStateOf<Bitmap?>(null) }
  var originalBitmap by remember { mutableStateOf<Bitmap?>(null) }
  var outputBitmap by remember { mutableStateOf<Bitmap?>(null) }
  var brushSize by remember { mutableFloatStateOf(36f) }
  var isProcessing by remember { mutableStateOf(false) }
  var statusText by remember { mutableStateOf("") }
  val mask = remember { Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888) }
  val maskCanvas = remember { android.graphics.Canvas(mask) }
  val brush = remember {
    Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = android.graphics.Color.RED
      strokeCap = Paint.Cap.ROUND
    }
  }
  var maskVersion by remember { mutableIntStateOf(0) }
  fun clearMask() {
    mask.eraseColor(android.graphics.Color.TRANSPARENT)
    maskVersion = 0
  }
  var imageSaved by remember(outputBitmap) { mutableStateOf(false) }

  val picker = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.GetContent()
  ) { uri ->
    if (uri != null) {
      scope.launch {
        isProcessing = true
        try {
          inputBitmap = decodeToolImage(context, uri, erase = true)
          originalBitmap = inputBitmap
          outputBitmap = null
          clearMask()
          statusText = ""
        } catch (e: CancellationException) {
          throw e
        } catch (e: Exception) {
          Toast.makeText(context, "Failed to load image", Toast.LENGTH_SHORT).show()
        } finally {
          isProcessing = false
        }
      }
    }
  }

  Column(
    modifier = Modifier
      .fillMaxSize()
      .verticalScroll(rememberScrollState())
      .animateContentSize(animationSpec = tween(240))
      .padding(16.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    OutlinedButton(
      onClick = { picker.launch("image/*") },
      enabled = !isProcessing,
    ) {
      Icon(Icons.Outlined.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
      Spacer(modifier = Modifier.width(6.dp))
      Text("Pick image")
    }

    val outBmp = outputBitmap
    val inBmp = inputBitmap
    val stage = when {
      outBmp != null -> "result"
      inBmp != null -> "canvas"
      else -> "empty"
    }
    AnimatedContent(
      targetState = stage,
      transitionSpec = {
        fadeIn(animationSpec = tween(220)) togetherWith fadeOut(animationSpec = tween(180))
      },
      label = "inpaint_stage",
    ) { currentStage ->
      Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
      ) {
    if (currentStage == "result" && outBmp != null) {
      Image(
        bitmap = outBmp.asImageBitmap(),
        contentDescription = "Inpainted image",
        modifier = Modifier
          .fillMaxWidth()
          .heightIn(max = 420.dp)
          .clip(RoundedCornerShape(8.dp)),
        contentScale = ContentScale.Fit,
      )
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        OutlinedButton(
          onClick = {
            scope.launch {
              isProcessing = true
              try {
                imageSaved = withContext(Dispatchers.IO) {
                  saveBitmapToGallery(context, outBmp, "migan_erase", "LocalDiffusion")
                }
                if (!imageSaved) Toast.makeText(context, "Save failed", Toast.LENGTH_SHORT).show()
              } finally {
                isProcessing = false
              }
            }
          },
          enabled = !isProcessing && !imageSaved,
        ) {
          Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(modifier = Modifier.width(4.dp))
          Text(if (imageSaved) "Saved" else "Save", maxLines = 1)
        }
        OutlinedButton(
          enabled = !isProcessing,
          onClick = {
            inputBitmap = outBmp
            outputBitmap = null
            clearMask()
            statusText = ""
          }
        ) {
          Text("Erase more", maxLines = 1)
        }
        OutlinedButton(
          enabled = !isProcessing,
          onClick = {
            inputBitmap = originalBitmap
            outputBitmap = null
            clearMask()
            statusText = ""
          }
        ) {
          Text("Reset", maxLines = 1)
        }
      }
    } else if (currentStage == "canvas" && inBmp != null) {
      Text(
        "Paint over what you want to remove",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Box(
        modifier = Modifier
          .fillMaxWidth()
          .aspectRatio(inBmp.width.toFloat() / inBmp.height.coerceAtLeast(1).toFloat())
          .clip(RoundedCornerShape(8.dp))
      ) {
        Image(
          bitmap = inBmp.asImageBitmap(),
          contentDescription = "Source image",
          modifier = Modifier.fillMaxSize(),
          contentScale = ContentScale.FillBounds,
        )
        Canvas(
          modifier = Modifier
            .fillMaxSize()
            .pointerInput(brushSize, isProcessing, inBmp) {
              if (isProcessing) return@pointerInput
              awaitEachGesture {
                val down = awaitFirstDown()
                down.consume()
                val scale = mask.width.toFloat() / size.width
                brush.strokeWidth = brushSize
                var last = down.position * scale
                maskCanvas.drawPoint(last.x, last.y, brush)
                maskVersion++
                while (true) {
                  val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                  if (change.isConsumed) break
                  change.consume()
                  val next = change.position * scale
                  maskCanvas.drawLine(last.x, last.y, next.x, next.y, brush)
                  maskVersion++
                  if (!change.pressed) break
                  last = next
                }
              }
            }
        ) {
          if (maskVersion > 0) {
            drawImage(mask.asImageBitmap(), dstSize = IntSize(size.width.toInt(), size.height.toInt()), alpha = 0.55f)
          }
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text("Brush", style = MaterialTheme.typography.bodySmall)
        Slider(
          value = brushSize,
          onValueChange = { brushSize = it },
          enabled = !isProcessing,
          valueRange = 12f..96f,
          modifier = Modifier.weight(1f),
        )
      }

      Row(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Button(
          onClick = {
            val bmp = inputBitmap ?: return@Button
            if (maskVersion == 0) {
              Toast.makeText(context, "Draw over the object to erase first", Toast.LENGTH_SHORT).show()
              return@Button
            }
            scope.launch {
              isProcessing = true
              try {
                val out = TfliteImageToImageHelper.inpaint(model, bmp, mask)
                outputBitmap = out
                statusText = ""
              } catch (e: Exception) {
                statusText = "Error: ${e.message}"
              } finally {
                isProcessing = false
              }
            }
          },
          enabled = maskVersion > 0 && !isProcessing,
        ) {
          Text("Erase")
        }
        OutlinedButton(
          onClick = {
            clearMask()
            outputBitmap = null
          },
          enabled = maskVersion > 0 && !isProcessing,
        ) {
          Text("Clear")
        }
      }
      }
    }
    }

    AnimatedVisibility(
      visible = isProcessing,
      enter = fadeIn(tween(180)) + expandVertically(),
      exit = fadeOut(tween(150)) + shrinkVertically(),
    ) {
      CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
    }

    AnimatedVisibility(
      visible = statusText.isNotEmpty(),
      enter = fadeIn(tween(200)) + expandVertically(),
      exit = fadeOut(tween(150)) + shrinkVertically(),
    ) {
      Text(
        statusText,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}

private fun bundledModel(name: String, info: String, file: String, assetPath: String, size: Long): Model =
  Model(
    name = name,
    info = info,
    sizeInBytes = size,
    downloadFileName = file,
    localModelFilePathOverride = assetPath,
    showBenchmarkButton = false,
    showRunAgainButton = false,
  )

abstract class TfliteImageTask : CustomTask {
  final override fun initializeModelFn(context: Context, coroutineScope: CoroutineScope, model: Model, onDone: (String) -> Unit) {
    val image = try {
      if (model.localModelFilePathOverride.isNotEmpty()) {
        ImageModel(context, model.localModelFilePathOverride)
      } else {
        ImageModel(context, java.io.File(model.getPath(context)))
      }
    } catch (e: Exception) {
      onDone(e.message?.takeIf { it.isNotBlank() } ?: "Could not initialize ${model.name}")
      return
    }
    model.instance = image
    onDone("")
  }

  final override fun cleanUpModelFn(context: Context, coroutineScope: CoroutineScope, model: Model, onDone: () -> Unit) {
    (model.instance as? ImageModel)?.close()
    onDone()
  }

  @Composable
  final override fun MainScreen(data: Any) {
    val selected = (data as CustomTaskData).modelManagerViewModel.uiState.value.selectedModel
    val image = selected.instance as? ImageModel ?: return
    ImageScreen(selected, image)
  }

  @Composable
  abstract fun ImageScreen(selected: Model, image: ImageModel)
}

class BackgroundRemovalTask @Inject constructor() : TfliteImageTask() {
  override val task: Task = Task(
    id = BuiltInTaskId.BACKGROUND_REMOVAL,
    label = "Background Removal",
    category = Category.IMAGE_GEN,
    icon = Icons.Outlined.ContentCut,
    description = "Remove image backgrounds on-device with the U²-Net model built into the app. Works fully offline, no Google Play services needed.",
    shortDescription = "Remove image backgrounds",
    showModelCount = false,
    useThemeColor = true,
    models = mutableListOf(
      bundledModel("U²-Net (Bundled)", "Built-in U²-Net FP16 segmentation model.", "u2net_fp16.tflite", "bgremoval_models/u2net_fp16.tflite", 88_230_272L)
    ),
  )

  @Composable
  override fun ImageScreen(selected: Model, image: ImageModel) {
    BackgroundRemovalScreen(image)
  }
}

class RestoreTask @Inject constructor() : TfliteImageTask() {
  override val task: Task = Task(
    id = BuiltInTaskId.RESTORE,
    label = "Restore",
    category = Category.IMAGE_GEN,
    icon = Icons.Outlined.AutoFixHigh,
    description = "Repair a photo on-device — remove motion blur or clean low-light noise.",
    shortDescription = "Deblur and denoise photos",
    models = mutableListOf(
      bundledModel("Deblur (motion blur)", "NAFNet GoPro FP16 deblurring model.", "nafnet_gopro_fp16.tflite", "restore_models/nafnet_gopro_fp16.tflite", 38_314_240L),
      bundledModel("Denoise (low light)", "NAFNet SIDD FP16 denoising model.", "nafnet_sidd_fp16.tflite", "restore_models/nafnet_sidd_fp16.tflite", 62_454_048L),
    ),
  )

  @Composable
  override fun ImageScreen(selected: Model, image: ImageModel) {
    ImageProcessingScreen("Restore", "Restoring", "Restored", maxSide = 2048) { bmp, progress ->
      TfliteImageToImageHelper.processImageToImage(image, bmp, progress)
    }
  }
}

class UpscaleTask @Inject constructor() : TfliteImageTask() {
  override val task: Task = Task(
    id = BuiltInTaskId.UPSCALE,
    label = "Upscale",
    category = Category.IMAGE_GEN,
    icon = Icons.Outlined.Hd,
    description = "Enhance and enlarge photos on-device with AI super-resolution (4×).",
    shortDescription = "AI image upscaling (4×)",
    models = mutableListOf(
      bundledModel("XLSR (fast, 4×)", "Fastest 4× super-resolution.", "xlsr.tflite", "upscale_models/xlsr.tflite", 118_352L),
      bundledModel("Real-ESRGAN General (4×)", "Balanced quality and speed.", "real_esrgan_general_x4v3.tflite", "upscale_models/real_esrgan_general_x4v3.tflite", 4_878_684L),
      bundledModel("Real-ESRGAN x4plus (4×)", "Maximum quality 4× upscaling.", "real_esrgan_x4plus.tflite", "upscale_models/real_esrgan_x4plus.tflite", 67_031_032L),
      bundledModel("EDSR x4", "EDSR 4× super-resolution.", "edsr.tflite", "upscale_models/edsr.tflite", 7_714_836L),
    ),
  )

  @Composable
  override fun ImageScreen(selected: Model, image: ImageModel) {
    ImageProcessingScreen("Upscale", "Upscaling", "Upscaled", maxSide = 1024) { bmp, progress ->
      TfliteImageToImageHelper.processImageToImage(image, bmp, progress)
    }
  }
}

class MobileNetTask @Inject constructor() : TfliteImageTask() {
  override val task: Task = Task(
    id = BuiltInTaskId.MOBILENET,
    label = "Identify",
    category = Category.IMAGE_GEN,
    icon = Icons.Outlined.ImageSearch,
    description = "Identify objects (MobileNet), plant species (PlantNet-300K), or crowd count (DM-Count) offline.",
    shortDescription = "On-device image classification",
    models = mutableListOf(
      bundledModel("MobileNet V2 (fast)", "1,000 ImageNet classes.", "mobilenet_v2_int8.tflite", "mobilenet_models/mobilenet_v2_int8.tflite", 3_887_792L),
      bundledModel("MobileNet V3 Large", "Higher accuracy ImageNet classification.", "mobilenet_v3_large_dynamic_wi8_afp32.tflite", "mobilenet_models/mobilenet_v3_large_dynamic_wi8_afp32.tflite", 5_808_416L),
      bundledModel("PlantNet-300K ResNet18", "Recognises 1,081 plant species.", "plantnet.tflite", "plantrecognise_models/plantnet.tflite", 46_942_600L),
      bundledModel("DM-Count Crowd", "Estimates crowd headcount in photos.", "dmcount.tflite", "dmcount_models/dmcount.tflite", 86_027_724L),
    ),
  )

  @Composable
  override fun ImageScreen(selected: Model, image: ImageModel) {
    IdentifyScreen(image)
  }
}

class MiganTask @Inject constructor() : TfliteImageTask() {
  override val task: Task = Task(
    id = BuiltInTaskId.MIGAN,
    label = "Erase",
    category = Category.IMAGE_GEN,
    icon = Icons.Outlined.Healing,
    description = "Remove unwanted objects from photos on-device with MI-GAN (Places2).",
    shortDescription = "On-device object removal",
    models = mutableListOf(
      bundledModel("MI-GAN 512 (Places2)", "On-device inpainting model.", "migan_fp16.tflite", "migan_models/migan_fp16.tflite", 16_312_640L)
    ),
  )

  @Composable
  override fun ImageScreen(selected: Model, image: ImageModel) {
    MiganInpaintScreen(image)
  }
}

class MlKitVisionTask @Inject constructor() : CustomTask {
  override val task: Task = Task(
    id = BuiltInTaskId.GEMINI_NANO,
    label = "Nano",
    category = Category.LLM,
    icon = Icons.Outlined.CenterFocusStrong,
    description = "On-device AI powered by ML Kit, running on the device's NPU/TPU — no internet required. GenAI features (Summarize, Proofread, Rewrite, Chat, Describe, Prompt, Speech) use Gemini Nano via AICore — needs Pixel 9+/10/11 or a recent Samsung, Xiaomi, OnePlus, OPPO or vivo flagship. Vision tools (Text, Barcode, Labels, Face) work on all devices.",
    shortDescription = "ML Kit · NPU-accelerated on-device AI",
    showModelCount = false,
    models = mutableListOf(
      bundledModel("Nano & ML Kit (Bundled)", "Gemini Nano GenAI + ML Kit Vision tools.", "mlkit", "mlkit", 0L)
    ),
  )

  override fun initializeModelFn(context: Context, coroutineScope: CoroutineScope, model: Model, onDone: (String) -> Unit) {
    model.instance = "bundled"
    onDone("")
  }

  override fun cleanUpModelFn(context: Context, coroutineScope: CoroutineScope, model: Model, onDone: () -> Unit) = onDone()

  @Composable
  override fun MainScreen(data: Any) {
    NanoHubScreen()
  }
}

@Module
@InstallIn(SingletonComponent::class)
internal object ImageToolsTaskModule {
  @Provides @IntoSet fun provideBgRemoval(): CustomTask = BackgroundRemovalTask()
  @Provides @IntoSet fun provideRestore(): CustomTask = RestoreTask()
  @Provides @IntoSet fun provideUpscale(): CustomTask = UpscaleTask()
  @Provides @IntoSet fun provideMobileNet(): CustomTask = MobileNetTask()
  @Provides @IntoSet fun provideMigan(): CustomTask = MiganTask()
  @Provides @IntoSet fun provideMlKitVision(): CustomTask = MlKitVisionTask()
}
