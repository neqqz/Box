package com.google.ai.edge.gallery.ui.imagetools

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.CenterFocusStrong
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.ContentCut
import androidx.compose.material.icons.outlined.Hd
import androidx.compose.material.icons.outlined.ImageSearch
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.google.ai.edge.gallery.customtasks.common.CustomTask
import com.google.ai.edge.gallery.customtasks.common.CustomTaskData
import com.google.ai.edge.gallery.data.BuiltInTaskId
import com.google.ai.edge.gallery.data.Category
import com.google.ai.edge.gallery.data.Model
import com.google.ai.edge.gallery.data.Task
import com.google.ai.edge.gallery.engine.MlKitVisionHelper
import com.google.ai.edge.gallery.engine.TfliteImageHelper
import com.google.ai.edge.gallery.engine.TfliteImageToImageHelper
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

@Composable
fun ImageProcessingScreen(
  actionLabel: String,
  onProcess: suspend (Context, Bitmap) -> Pair<Bitmap?, String>,
) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  var inputBitmap by remember { mutableStateOf<Bitmap?>(null) }
  var outputBitmap by remember { mutableStateOf<Bitmap?>(null) }
  var resultText by remember { mutableStateOf("") }
  var isProcessing by remember { mutableStateOf(false) }

  val picker = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.GetContent()
  ) { uri ->
    if (uri != null) {
      val src = ImageDecoder.createSource(context.contentResolver, uri)
      inputBitmap = ImageDecoder.decodeBitmap(src).copy(Bitmap.Config.ARGB_8888, false)
      outputBitmap = null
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
      OutlinedButton(onClick = { picker.launch("image/*") }, enabled = !isProcessing) {
        Text("Pick Image")
      }
      Button(
        onClick = {
          val bmp = inputBitmap ?: return@Button
          scope.launch {
            isProcessing = true
            try {
              val (outBmp, text) = onProcess(context, bmp)
              outputBitmap = outBmp
              resultText = text
            } catch (e: Exception) {
              resultText = "Error: ${e.message}"
            } finally {
              isProcessing = false
            }
          }
        },
        enabled = inputBitmap != null && !isProcessing,
      ) {
        Text(actionLabel)
      }
    }

    if (isProcessing) {
      CircularProgressIndicator()
    }

    if (resultText.isNotEmpty()) {
      Card(modifier = Modifier.fillMaxWidth()) {
        Text(
          text = resultText,
          modifier = Modifier.padding(12.dp),
          style = MaterialTheme.typography.bodyMedium,
        )
      }
    }

    outputBitmap?.let { bmp ->
      Text("Result", fontWeight = FontWeight.SemiBold)
      Image(
        bitmap = bmp.asImageBitmap(),
        contentDescription = "Output image",
        modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp),
      )
    } ?: inputBitmap?.let { bmp ->
      Text("Input", fontWeight = FontWeight.SemiBold)
      Image(
        bitmap = bmp.asImageBitmap(),
        contentDescription = "Input image",
        modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp),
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
    description = "Remove image backgrounds on-device with the U²-Net model built into the app.",
    shortDescription = "Remove image backgrounds",
    models = mutableListOf(
      bundledModel("U²-Net (Bundled)", "Built-in U²-Net FP16 segmentation model.", "u2net_fp16.tflite", "bgremoval_models/u2net_fp16.tflite", 88_230_272L)
    ),
  )

  override fun initializeModelFn(context: Context, coroutineScope: CoroutineScope, model: Model, onDone: (String) -> Unit) {
    model.instance = "bundled"
    onDone("")
  }

  override fun cleanUpModelFn(context: Context, coroutineScope: CoroutineScope, model: Model, onDone: () -> Unit) = onDone()

  @Composable
  override fun MainScreen(data: Any) {
    ImageProcessingScreen("Remove Background") { ctx, bmp ->
      val out = TfliteImageHelper.removeBackground(ctx, bmp)
      out to "Background removed (${out.width}×${out.height})."
    }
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
    model.instance = model.localModelFilePathOverride
    onDone("")
  }

  override fun cleanUpModelFn(context: Context, coroutineScope: CoroutineScope, model: Model, onDone: () -> Unit) = onDone()

  @Composable
  override fun MainScreen(data: Any) {
    val selected = (data as CustomTaskData).modelManagerViewModel.uiState.value.selectedModel
    val asset = selected.localModelFilePathOverride.ifEmpty { "restore_models/nafnet_gopro_fp16.tflite" }
    ImageProcessingScreen("Restore Image") { ctx, bmp ->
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
    model.instance = model.localModelFilePathOverride
    onDone("")
  }

  override fun cleanUpModelFn(context: Context, coroutineScope: CoroutineScope, model: Model, onDone: () -> Unit) = onDone()

  @Composable
  override fun MainScreen(data: Any) {
    val selected = (data as CustomTaskData).modelManagerViewModel.uiState.value.selectedModel
    val asset = selected.localModelFilePathOverride.ifEmpty { "upscale_models/xlsr.tflite" }
    ImageProcessingScreen("Upscale 4×") { ctx, bmp ->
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
    model.instance = model.localModelFilePathOverride
    onDone("")
  }

  override fun cleanUpModelFn(context: Context, coroutineScope: CoroutineScope, model: Model, onDone: () -> Unit) = onDone()

  @Composable
  override fun MainScreen(data: Any) {
    val selected = (data as CustomTaskData).modelManagerViewModel.uiState.value.selectedModel
    val asset = selected.localModelFilePathOverride.ifEmpty { "mobilenet_models/mobilenet_v2_int8.tflite" }
    ImageProcessingScreen("Analyze Photo") { ctx, bmp ->
      when {
        asset.contains("dmcount") -> {
          val count = TfliteImageHelper.estimateCrowdCount(ctx, bmp)
          null to "Estimated crowd count: ${"%.1f".format(count)}"
        }
        asset.contains("plantnet") -> {
          val preds = TfliteImageHelper.classifyImage(ctx, asset, "plantrecognise_models/plant_labels.txt", bmp)
          null to preds.joinToString("\n") { "${it.label}: ${"%.1f".format(it.score * 100)}%" }
        }
        else -> {
          val preds = TfliteImageHelper.classifyImage(ctx, asset, "mobilenet_models/imagenet_labels.txt", bmp)
          null to preds.joinToString("\n") { "${it.label}: ${"%.1f".format(it.score * 100)}%" }
        }
      }
    }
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
    model.instance = "bundled"
    onDone("")
  }

  override fun cleanUpModelFn(context: Context, coroutineScope: CoroutineScope, model: Model, onDone: () -> Unit) = onDone()

  @Composable
  override fun MainScreen(data: Any) {
    ImageProcessingScreen("Inpaint Center Region") { ctx, bmp ->
      val mask = Bitmap.createBitmap(bmp.width, bmp.height, Bitmap.Config.ARGB_8888)
      val cx = bmp.width / 2
      val cy = bmp.height / 2
      val r = minOf(bmp.width, bmp.height) / 6
      for (y in (cy - r).coerceAtLeast(0) until (cy + r).coerceAtMost(bmp.height)) {
        for (x in (cx - r).coerceAtLeast(0) until (cx + r).coerceAtMost(bmp.width)) {
          mask.setPixel(x, y, android.graphics.Color.WHITE)
        }
      }
      val out = TfliteImageToImageHelper.inpaintMigan(ctx, bmp, mask)
      out to "Inpainted (${out.width}×${out.height})."
    }
  }
}

class MlKitVisionTask @Inject constructor() : CustomTask {
  override val task: Task = Task(
    id = BuiltInTaskId.GEMINI_NANO,
    label = "Nano & ML Kit Vision",
    category = Category.LLM,
    icon = Icons.Outlined.CenterFocusStrong,
    description = "On-device Gemini Nano image description plus ML Kit OCR, barcodes, labels, faces, and pose detection.",
    shortDescription = "Gemini Nano & ML Kit Vision",
    models = mutableListOf(
      bundledModel("Nano & ML Kit Vision (Bundled)", "Gemini Nano + ML Kit OCR, Barcodes, Labels, Faces, Pose.", "mlkit", "mlkit", 0L)
    ),
  )

  override fun initializeModelFn(context: Context, coroutineScope: CoroutineScope, model: Model, onDone: (String) -> Unit) {
    model.instance = "bundled"
    onDone("")
  }

  override fun cleanUpModelFn(context: Context, coroutineScope: CoroutineScope, model: Model, onDone: () -> Unit) = onDone()

  @Composable
  override fun MainScreen(data: Any) {
    ImageProcessingScreen("Analyze with Nano & ML Kit") { _, bmp ->
      val nano = MlKitVisionHelper.describeWithGeminiNano(bmp)
      val text = MlKitVisionHelper.recognizeText(bmp)
      val barcodes = MlKitVisionHelper.scanBarcodes(bmp)
      val labels = MlKitVisionHelper.labelImage(bmp)
      val faces = MlKitVisionHelper.detectFaces(bmp)
      val poseLandmarks = MlKitVisionHelper.detectPoseLandmarksCount(bmp)
      val summary = buildString {
        appendLine("=== Gemini Nano ===")
        appendLine(nano)
        if (labels.isNotEmpty()) {
          appendLine("\n=== Labels ===")
          labels.forEach { appendLine("• ${it.label} (${"%.0f".format(it.score * 100)}%)") }
        }
        if (faces.isNotEmpty()) {
          appendLine("\n=== Faces (${faces.size}) ===")
          faces.forEach { appendLine("• $it") }
        }
        if (poseLandmarks > 0) {
          appendLine("\n=== Pose ===")
          appendLine("• Detected $poseLandmarks body landmarks")
        }
        if (barcodes.isNotEmpty()) {
          appendLine("\n=== Barcodes ===")
          barcodes.forEach { appendLine("• $it") }
        }
        if (text.isNotBlank()) {
          appendLine("\n=== OCR Text ===")
          appendLine(text)
        }
      }
      null to summary.trim()
    }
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
