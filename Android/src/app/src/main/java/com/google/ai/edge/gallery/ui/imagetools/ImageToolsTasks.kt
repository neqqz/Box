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
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.material.icons.outlined.CleaningServices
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
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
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
import com.google.ai.edge.gallery.engine.TfliteImageHelper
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
    resolver.openOutputStream(uri)?.use { out ->
      bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
    }
    values.clear()
    values.put(MediaStore.Images.Media.IS_PENDING, 0)
    resolver.update(uri, values, null, null)
    true
  } catch (_: Exception) {
    false
  }
}

@Composable
fun ImageProcessingScreen(
  actionLabel: String,
  saveFolder: String,
  chooseEmptyLabel: String = "Choose image",
  chooseDifferentLabel: String = "Choose a different image",
  onProcess: suspend (Context, Bitmap) -> Pair<Bitmap?, String>,
) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  var inputBitmap by remember { mutableStateOf<Bitmap?>(null) }
  var outputBitmap by remember { mutableStateOf<Bitmap?>(null) }
  var showOriginal by remember { mutableStateOf(false) }
  var resultText by remember { mutableStateOf("") }
  var isProcessing by remember { mutableStateOf(false) }
  var saved by remember(outputBitmap) { mutableStateOf(false) }

  val picker = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.GetContent()
  ) { uri ->
    if (uri != null) {
      val src = ImageDecoder.createSource(context.contentResolver, uri)
      inputBitmap = ImageDecoder.decodeBitmap(src).copy(Bitmap.Config.ARGB_8888, false)
      outputBitmap = null
      showOriginal = false
      resultText = ""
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
              val (outBmp, text) = onProcess(context, bmp)
              outputBitmap = outBmp
              showOriginal = false
              resultText = text
            } catch (e: Exception) {
              resultText = "Error: ${e.message}"
            } finally {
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
      CircularProgressIndicator()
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
          saved = saveBitmapToGallery(context, outBmp, "box_edit", saveFolder)
          if (!saved) Toast.makeText(context, "Save failed", Toast.LENGTH_SHORT).show()
        },
        enabled = !saved,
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
private fun MiganInpaintScreen() {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  var inputBitmap by remember { mutableStateOf<Bitmap?>(null) }
  var originalBitmap by remember { mutableStateOf<Bitmap?>(null) }
  var outputBitmap by remember { mutableStateOf<Bitmap?>(null) }
  var brushSize by remember { mutableFloatStateOf(40f) }
  var isProcessing by remember { mutableStateOf(false) }
  var statusText by remember { mutableStateOf("") }
  val strokes = remember { mutableStateListOf<Pair<List<Offset>, Float>>() }
  var currentStroke by remember { mutableStateOf<List<Offset>>(emptyList()) }
  var canvasWidthPx by remember { mutableIntStateOf(1) }
  var canvasHeightPx by remember { mutableIntStateOf(1) }

  val picker = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.GetContent()
  ) { uri ->
    if (uri != null) {
      val src = ImageDecoder.createSource(context.contentResolver, uri)
      inputBitmap = ImageDecoder.decodeBitmap(src).copy(Bitmap.Config.ARGB_8888, false)
      originalBitmap = inputBitmap
      outputBitmap = null
      strokes.clear()
      statusText = ""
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
      Text(if (inputBitmap == null) "Choose image" else "Choose a different image")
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
            val saved = saveBitmapToGallery(context, outBmp, "box_inpaint")
            Toast.makeText(
              context,
              if (saved) "Saved to Pictures/Box" else "Save failed",
              Toast.LENGTH_SHORT,
            ).show()
          }
        ) {
          Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(modifier = Modifier.width(4.dp))
          Text("Save", maxLines = 1)
        }
        OutlinedButton(
          onClick = {
            inputBitmap = outBmp
            outputBitmap = null
            strokes.clear()
            statusText = ""
          }
        ) {
          Text("Erase more", maxLines = 1)
        }
        OutlinedButton(
          onClick = {
            inputBitmap = originalBitmap
            outputBitmap = null
            strokes.clear()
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
      BoxWithConstraints(
        modifier = Modifier
          .fillMaxWidth()
          .aspectRatio(inBmp.width.toFloat() / inBmp.height.coerceAtLeast(1).toFloat())
          .clip(RoundedCornerShape(8.dp))
      ) {
        canvasWidthPx = constraints.maxWidth
        canvasHeightPx = constraints.maxHeight
        Image(
          bitmap = inBmp.asImageBitmap(),
          contentDescription = "Source image",
          modifier = Modifier.fillMaxSize(),
          contentScale = ContentScale.FillBounds,
        )
        Canvas(
          modifier = Modifier
            .fillMaxSize()
            .pointerInput(brushSize) {
              detectDragGestures(
                onDragStart = { offset -> currentStroke = listOf(offset) },
                onDrag = { change, _ ->
                  change.consume()
                  currentStroke = currentStroke + change.position
                },
                onDragEnd = {
                  if (currentStroke.isNotEmpty()) {
                    strokes.add(currentStroke to brushSize)
                    currentStroke = emptyList()
                  }
                },
                onDragCancel = { currentStroke = emptyList() },
              )
            }
        ) {
          val drawStroke: (List<Offset>, Float) -> Unit = { pts, width ->
            if (pts.size == 1) {
              drawCircle(Color(0x88FF3B30), radius = width / 2f, center = pts[0])
            } else {
              for (i in 0 until pts.size - 1) {
                drawLine(
                  color = Color(0x88FF3B30),
                  start = pts[i],
                  end = pts[i + 1],
                  strokeWidth = width,
                  cap = StrokeCap.Round,
                )
              }
            }
          }
          strokes.forEach { (pts, width) -> drawStroke(pts, width) }
          if (currentStroke.isNotEmpty()) drawStroke(currentStroke, brushSize)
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
            if (strokes.isEmpty()) {
              Toast.makeText(context, "Draw over the object to erase first", Toast.LENGTH_SHORT).show()
              return@Button
            }
            scope.launch {
              isProcessing = true
              try {
                val mask = Bitmap.createBitmap(bmp.width, bmp.height, Bitmap.Config.ARGB_8888)
                val canvas = android.graphics.Canvas(mask)
                val sx = bmp.width.toFloat() / canvasWidthPx.coerceAtLeast(1)
                val sy = bmp.height.toFloat() / canvasHeightPx.coerceAtLeast(1)
                val scale = maxOf(sx, sy)
                val paint = Paint().apply {
                  color = android.graphics.Color.WHITE
                  style = Paint.Style.STROKE
                  strokeCap = Paint.Cap.ROUND
                  strokeJoin = Paint.Join.ROUND
                  isAntiAlias = true
                }
                strokes.forEach { (pts, width) ->
                  paint.strokeWidth = width * scale
                  if (pts.size == 1) {
                    canvas.drawPoint(pts[0].x * sx, pts[0].y * sy, paint)
                  } else {
                    for (i in 0 until pts.size - 1) {
                      canvas.drawLine(
                        pts[i].x * sx,
                        pts[i].y * sy,
                        pts[i + 1].x * sx,
                        pts[i + 1].y * sy,
                        paint,
                      )
                    }
                  }
                }
                val out = TfliteImageToImageHelper.inpaintMigan(context, bmp, mask)
                outputBitmap = out
                statusText = "Erased selected region (${out.width}×${out.height})."
              } catch (e: Exception) {
                statusText = "Error: ${e.message}"
              } finally {
                isProcessing = false
              }
            }
          },
          enabled = strokes.isNotEmpty() && !isProcessing,
        ) {
          Text("Erase")
        }
        OutlinedButton(
          onClick = {
            strokes.clear()
            outputBitmap = null
          },
          enabled = strokes.isNotEmpty() && !isProcessing,
        ) {
          Text("Clear mask")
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

class BackgroundRemovalTask @Inject constructor() : CustomTask {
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

  override fun initializeModelFn(context: Context, coroutineScope: CoroutineScope, model: Model, onDone: (String) -> Unit) {
    coroutineScope.launch {
      try {
        TfliteImageHelper.preload(context, "bgremoval_models/u2net_fp16.tflite")
        model.instance = "bundled"
        onDone("")
      } catch (e: Exception) {
        onDone(e.message ?: "Failed to load background removal model")
      }
    }
  }

  override fun cleanUpModelFn(context: Context, coroutineScope: CoroutineScope, model: Model, onDone: () -> Unit) {
    TfliteImageHelper.release("bgremoval_models/u2net_fp16.tflite")
    onDone()
  }

  @Composable
  override fun MainScreen(data: Any) {
    BackgroundRemovalScreen()
  }
}

class RestoreTask @Inject constructor() : CustomTask {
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

  override fun initializeModelFn(context: Context, coroutineScope: CoroutineScope, model: Model, onDone: (String) -> Unit) {
    val asset = model.localModelFilePathOverride.ifEmpty { "restore_models/nafnet_gopro_fp16.tflite" }
    coroutineScope.launch {
      try {
        TfliteImageToImageHelper.preload(context, asset)
        model.instance = asset
        onDone("")
      } catch (e: Exception) {
        onDone(e.message ?: "Failed to load restore model")
      }
    }
  }

  override fun cleanUpModelFn(context: Context, coroutineScope: CoroutineScope, model: Model, onDone: () -> Unit) {
    val asset = model.localModelFilePathOverride.ifEmpty { "restore_models/nafnet_gopro_fp16.tflite" }
    TfliteImageToImageHelper.release(asset)
    onDone()
  }

  @Composable
  override fun MainScreen(data: Any) {
    val selected = (data as CustomTaskData).modelManagerViewModel.uiState.value.selectedModel
    val asset = selected.localModelFilePathOverride.ifEmpty { "restore_models/nafnet_gopro_fp16.tflite" }
    ImageProcessingScreen("Restore Image", "Restored") { ctx, bmp ->
      val out = TfliteImageToImageHelper.processImageToImage(ctx, asset, bmp)
      out to "Restored with ${selected.name} (${out.width}×${out.height})."
    }
  }
}

class UpscaleTask @Inject constructor() : CustomTask {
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

  override fun initializeModelFn(context: Context, coroutineScope: CoroutineScope, model: Model, onDone: (String) -> Unit) {
    val asset = model.localModelFilePathOverride.ifEmpty { "upscale_models/xlsr.tflite" }
    coroutineScope.launch {
      try {
        TfliteImageToImageHelper.preload(context, asset)
        model.instance = asset
        onDone("")
      } catch (e: Exception) {
        onDone(e.message ?: "Failed to load upscale model")
      }
    }
  }

  override fun cleanUpModelFn(context: Context, coroutineScope: CoroutineScope, model: Model, onDone: () -> Unit) {
    val asset = model.localModelFilePathOverride.ifEmpty { "upscale_models/xlsr.tflite" }
    TfliteImageToImageHelper.release(asset)
    onDone()
  }

  @Composable
  override fun MainScreen(data: Any) {
    val selected = (data as CustomTaskData).modelManagerViewModel.uiState.value.selectedModel
    val asset = selected.localModelFilePathOverride.ifEmpty { "upscale_models/xlsr.tflite" }
    ImageProcessingScreen("Upscale 4×", "Upscaled") { ctx, bmp ->
      val out = TfliteImageToImageHelper.processImageToImage(ctx, asset, bmp)
      out to "Upscaled to ${out.width}×${out.height} using ${selected.name}."
    }
  }
}

class MobileNetTask @Inject constructor() : CustomTask {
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

  override fun initializeModelFn(context: Context, coroutineScope: CoroutineScope, model: Model, onDone: (String) -> Unit) {
    val asset = model.localModelFilePathOverride.ifEmpty { "mobilenet_models/mobilenet_v2_int8.tflite" }
    coroutineScope.launch {
      try {
        TfliteImageHelper.preload(context, asset)
        model.instance = asset
        onDone("")
      } catch (e: Exception) {
        onDone(e.message ?: "Failed to load model")
      }
    }
  }

  override fun cleanUpModelFn(context: Context, coroutineScope: CoroutineScope, model: Model, onDone: () -> Unit) {
    val asset = model.localModelFilePathOverride.ifEmpty { "mobilenet_models/mobilenet_v2_int8.tflite" }
    TfliteImageHelper.release(asset)
    onDone()
  }

  @Composable
  override fun MainScreen(data: Any) {
    val selected = (data as CustomTaskData).modelManagerViewModel.uiState.value.selectedModel
    val asset = selected.localModelFilePathOverride.ifEmpty { "mobilenet_models/mobilenet_v2_int8.tflite" }
    IdentifyScreen(asset)
  }
}

class MiganTask @Inject constructor() : CustomTask {
  override val task: Task = Task(
    id = BuiltInTaskId.MIGAN,
    label = "Erase",
    category = Category.IMAGE_GEN,
    icon = Icons.Outlined.CleaningServices,
    description = "Remove unwanted objects from photos on-device with MI-GAN (Places2).",
    shortDescription = "On-device object removal",
    models = mutableListOf(
      bundledModel("MI-GAN 512 (Places2)", "On-device inpainting model.", "migan_fp16.tflite", "migan_models/migan_fp16.tflite", 16_312_640L)
    ),
  )

  override fun initializeModelFn(context: Context, coroutineScope: CoroutineScope, model: Model, onDone: (String) -> Unit) {
    coroutineScope.launch {
      try {
        TfliteImageToImageHelper.preload(context, "migan_models/migan_fp16.tflite")
        model.instance = "bundled"
        onDone("")
      } catch (e: Exception) {
        onDone(e.message ?: "Failed to load inpainting model")
      }
    }
  }

  override fun cleanUpModelFn(context: Context, coroutineScope: CoroutineScope, model: Model, onDone: () -> Unit) {
    TfliteImageToImageHelper.release("migan_models/migan_fp16.tflite")
    onDone()
  }

  @Composable
  override fun MainScreen(data: Any) {
    MiganInpaintScreen()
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
