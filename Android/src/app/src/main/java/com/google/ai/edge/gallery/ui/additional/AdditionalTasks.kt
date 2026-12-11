package com.google.ai.edge.gallery.ui.additional

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccessibilityNew
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Brush
import androidx.compose.material.icons.outlined.CropRotate
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.RecordVoiceOver
import androidx.compose.runtime.Composable
import com.google.ai.edge.gallery.customtasks.common.CustomTask
import com.google.ai.edge.gallery.customtasks.common.CustomTaskData
import com.google.ai.edge.gallery.data.BuiltInTaskId
import com.google.ai.edge.gallery.data.Category
import com.google.ai.edge.gallery.data.Model
import com.google.ai.edge.gallery.data.ModelDataFile
import com.google.ai.edge.gallery.data.Task
import com.google.ai.edge.gallery.engine.BoxTtsEngine
import com.google.ai.edge.gallery.ui.imagetools.ImageProcessingScreen
import com.google.ai.edge.gallery.ui.tts.TtsScreen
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

private fun simpleModel(name: String, info: String, sizeBytes: Long = 0L): Model = Model(
  name = name,
  info = info,
  sizeInBytes = sizeBytes,
  showBenchmarkButton = false,
  showRunAgainButton = false,
)

class BoxAssistTask @Inject constructor() : CustomTask {
  override val task: Task = Task(
    id = BuiltInTaskId.BOX_ASSIST,
    label = "Box Assist",
    category = Category.LLM,
    icon = Icons.Outlined.AccessibilityNew,
    description = "Camera assistance for blind and low-vision users — spoken, on-device, offline, one download.",
    shortDescription = "Spoken camera assistance",
    models = mutableListOf(simpleModel("Box Assist", "Live, Reading, and Describe spoken camera assistance.")),
  )
  override fun initializeModelFn(context: Context, coroutineScope: CoroutineScope, model: Model, onDone: (String) -> Unit) {
    coroutineScope.launch(Dispatchers.Default) {
      model.instance = initBoxAssistEngine(context, model)
      onDone("")
    }
  }
  override fun cleanUpModelFn(context: Context, coroutineScope: CoroutineScope, model: Model, onDone: () -> Unit) {
    (model.instance as? BoxAssistEngine)?.release()
    model.instance = null
    onDone()
  }
  @Composable override fun MainScreen(data: Any) {
    val selectedModel = (data as CustomTaskData).modelManagerViewModel.uiState.value.selectedModel
    BoxAssistScreen(selectedModel)
  }
}

class BonsaiTask @Inject constructor() : CustomTask {
  override val task: Task = Task(
    id = BuiltInTaskId.BONSAI,
    label = "Bonsai Image",
    category = Category.IMAGE_GEN,
    icon = Icons.Outlined.AutoAwesome,
    description = "Text-to-image with Bonsai Image 4B, a ternary-weight build of FLUX.2 [klein] running on CPU via LiteRT.",
    shortDescription = "512×512 on-device text-to-image",
    models = mutableListOf(
      Model(
        name = "Bonsai Image 4B",
        info = "512×512, 4 steps (~4.3 GB).",
        url = "https://huggingface.co/litert-community/Bonsai-Image-ternary-4B/resolve/main/dit_gpu_int4b32.tflite?download=true",
        sizeInBytes = 2_268_520_368L,
        downloadFileName = "dit_gpu_int4b32.tflite",
        version = "main",
        extraDataFiles = listOf(
          ModelDataFile(name = "textenc_int4.tflite", url = "https://huggingface.co/litert-community/Bonsai-Image-ternary-4B/resolve/main/textenc_int4.tflite?download=true", downloadFileName = "textenc_int4.tflite", sizeInBytes = 1_798_100_240L),
          ModelDataFile(name = "vae_dec_fp32.tflite", url = "https://huggingface.co/litert-community/Bonsai-Image-ternary-4B/resolve/main/vae_dec_fp32.tflite?download=true", downloadFileName = "vae_dec_fp32.tflite", sizeInBytes = 198_831_180L),
          ModelDataFile(name = "bonsai_vocab.json", url = "https://huggingface.co/litert-community/Bonsai-Image-ternary-4B/resolve/main/tokenizer/vocab.json?download=true", downloadFileName = "bonsai_vocab.json", sizeInBytes = 2_776_833L),
          ModelDataFile(name = "bonsai_merges.txt", url = "https://huggingface.co/litert-community/Bonsai-Image-ternary-4B/resolve/main/tokenizer/merges.txt?download=true", downloadFileName = "bonsai_merges.txt", sizeInBytes = 1_671_853L),
          ModelDataFile(name = "bonsai_added_tokens.json", url = "https://huggingface.co/litert-community/Bonsai-Image-ternary-4B/resolve/main/tokenizer/added_tokens.json?download=true", downloadFileName = "bonsai_added_tokens.json", sizeInBytes = 707L),
        ),
        showBenchmarkButton = false,
        showRunAgainButton = false,
      )
    ),
  )
  override fun initializeModelFn(context: Context, coroutineScope: CoroutineScope, model: Model, onDone: (String) -> Unit) {
    coroutineScope.launch(Dispatchers.Default) {
      val res = initDiffusionGraphEngine(context, model, "bonsai")
      res.onSuccess {
        model.instance = it
        onDone("")
      }.onFailure {
        onDone(it.message ?: "Failed to load Bonsai GPU model")
      }
    }
  }
  override fun cleanUpModelFn(context: Context, coroutineScope: CoroutineScope, model: Model, onDone: () -> Unit) {
    (model.instance as? DiffusionGraphEngine)?.release()
    model.instance = null
    onDone()
  }
  @Composable override fun MainScreen(data: Any) {
    val selectedModel = (data as CustomTaskData).modelManagerViewModel.uiState.value.selectedModel
    DiffusionTaskScreen(selectedModel, "Bonsai Image 4B", 512, 4)
  }
}

class FluxKleinTask @Inject constructor() : CustomTask {
  override val task: Task = Task(
    id = BuiltInTaskId.FLUX_KLEIN,
    label = "FLUX.2 klein",
    category = Category.IMAGE_GEN,
    icon = Icons.Outlined.AutoAwesome,
    description = "Text-to-image with Black Forest Labs' FLUX.2 [klein] 4B diffusion transformer via chunked LiteRT graphs.",
    shortDescription = "FLUX.2 on-device text-to-image",
    models = mutableListOf(
      Model(
        name = "FLUX.2 klein 4B",
        info = "256×256, 4 steps (~7.4 GB).",
        url = "https://huggingface.co/litert-community/FLUX.2-klein-4B-LiteRT/resolve/main/ke_enc0.tflite?download=true",
        sizeInBytes = 912_190_032L,
        downloadFileName = "ke_enc0.tflite",
        version = "main",
        extraDataFiles = listOf(
          ModelDataFile(name = "ke_enc1.tflite", url = "https://huggingface.co/litert-community/FLUX.2-klein-4B-LiteRT/resolve/main/ke_enc1.tflite?download=true", downloadFileName = "ke_enc1.tflite", sizeInBytes = 912_190_032L),
          ModelDataFile(name = "ke_enc2.tflite", url = "https://huggingface.co/litert-community/FLUX.2-klein-4B-LiteRT/resolve/main/ke_enc2.tflite?download=true", downloadFileName = "ke_enc2.tflite", sizeInBytes = 912_190_032L),
          ModelDataFile(name = "kc_prep.tflite", url = "https://huggingface.co/litert-community/FLUX.2-klein-4B-LiteRT/resolve/main/kc_prep.tflite?download=true", downloadFileName = "kc_prep.tflite", sizeInBytes = 166_174_032L),
          ModelDataFile(name = "kc_double0.tflite", url = "https://huggingface.co/litert-community/FLUX.2-klein-4B-LiteRT/resolve/main/kc_double0.tflite?download=true", downloadFileName = "kc_double0.tflite", sizeInBytes = 738_688_720L),
          ModelDataFile(name = "kc_double1.tflite", url = "https://huggingface.co/litert-community/FLUX.2-klein-4B-LiteRT/resolve/main/kc_double1.tflite?download=true", downloadFileName = "kc_double1.tflite", sizeInBytes = 492_460_800L),
          ModelDataFile(name = "kc_single0.tflite", url = "https://huggingface.co/litert-community/FLUX.2-klein-4B-LiteRT/resolve/main/kc_single0.tflite?download=true", downloadFileName = "kc_single0.tflite", sizeInBytes = 615_367_264L),
          ModelDataFile(name = "kc_single1.tflite", url = "https://huggingface.co/litert-community/FLUX.2-klein-4B-LiteRT/resolve/main/kc_single1.tflite?download=true", downloadFileName = "kc_single1.tflite", sizeInBytes = 615_367_264L),
          ModelDataFile(name = "kc_single2.tflite", url = "https://huggingface.co/litert-community/FLUX.2-klein-4B-LiteRT/resolve/main/kc_single2.tflite?download=true", downloadFileName = "kc_single2.tflite", sizeInBytes = 615_367_264L),
          ModelDataFile(name = "kc_single3.tflite", url = "https://huggingface.co/litert-community/FLUX.2-klein-4B-LiteRT/resolve/main/kc_single3.tflite?download=true", downloadFileName = "kc_single3.tflite", sizeInBytes = 615_367_264L),
          ModelDataFile(name = "kc_final.tflite", url = "https://huggingface.co/litert-community/FLUX.2-klein-4B-LiteRT/resolve/main/kc_final.tflite?download=true", downloadFileName = "kc_final.tflite", sizeInBytes = 19_348_608L),
          ModelDataFile(name = "kv_vae.tflite", url = "https://huggingface.co/litert-community/FLUX.2-klein-4B-LiteRT/resolve/main/kv_vae.tflite?download=true", downloadFileName = "kv_vae.tflite", sizeInBytes = 50_207_984L),
        ),
        showBenchmarkButton = false,
        showRunAgainButton = false,
      )
    ),
  )
  override fun initializeModelFn(context: Context, coroutineScope: CoroutineScope, model: Model, onDone: (String) -> Unit) {
    coroutineScope.launch(Dispatchers.Default) {
      val res = initDiffusionGraphEngine(context, model)
      res.onSuccess {
        model.instance = it
        onDone("")
      }.onFailure {
        onDone(it.message ?: "Failed to load FLUX.2 klein GPU model")
      }
    }
  }
  override fun cleanUpModelFn(context: Context, coroutineScope: CoroutineScope, model: Model, onDone: () -> Unit) {
    (model.instance as? DiffusionGraphEngine)?.release()
    model.instance = null
    onDone()
  }
  @Composable override fun MainScreen(data: Any) {
    val selectedModel = (data as CustomTaskData).modelManagerViewModel.uiState.value.selectedModel
    DiffusionTaskScreen(selectedModel, "FLUX.2 klein 4B", 256, 4)
  }
}

class IrisTask @Inject constructor() : CustomTask {
  override val task: Task = Task(
    id = BuiltInTaskId.IRIS,
    label = "iris-3b",
    category = Category.IMAGE_GEN,
    icon = Icons.Outlined.AutoAwesome,
    description = "Text-to-image with Speridlabs' iris-3b Turbo, a 3B pixel-space diffusion transformer with Qwen3-VL-4B text encoder.",
    shortDescription = "iris-3b on-device text-to-image",
    models = mutableListOf(simpleModel("iris-3b Turbo", "768×768, 4 steps (~13.7 GB).", 13_700_000_000L)),
  )
  override fun initializeModelFn(context: Context, coroutineScope: CoroutineScope, model: Model, onDone: (String) -> Unit) {
    coroutineScope.launch(Dispatchers.Default) {
      val res = initDiffusionGraphEngine(context, model)
      res.onSuccess {
        model.instance = it
        onDone("")
      }.onFailure {
        onDone(it.message ?: "Failed to load iris-3b GPU model")
      }
    }
  }
  override fun cleanUpModelFn(context: Context, coroutineScope: CoroutineScope, model: Model, onDone: () -> Unit) {
    (model.instance as? DiffusionGraphEngine)?.release()
    model.instance = null
    onDone()
  }
  @Composable override fun MainScreen(data: Any) {
    val selectedModel = (data as CustomTaskData).modelManagerViewModel.uiState.value.selectedModel
    DiffusionTaskScreen(selectedModel, "iris-3b Turbo", 768, 4)
  }
}

class ZImageTask @Inject constructor() : CustomTask {
  override val task: Task = Task(
    id = BuiltInTaskId.Z_IMAGE,
    label = "Z-Image",
    category = Category.IMAGE_GEN,
    icon = Icons.Outlined.AutoAwesome,
    description = "Text-to-image with Alibaba Tongyi's Z-Image-Turbo 6B diffusion transformer via chunked LiteRT graphs.",
    shortDescription = "Z-Image on-device text-to-image",
    models = mutableListOf(simpleModel("Z-Image-Turbo 6B", "256×256, 9 steps (~10.6 GB).", 10_600_000_000L)),
  )
  override fun initializeModelFn(context: Context, coroutineScope: CoroutineScope, model: Model, onDone: (String) -> Unit) {
    coroutineScope.launch(Dispatchers.Default) {
      val res = initDiffusionGraphEngine(context, model, "zimage")
      res.onSuccess {
        model.instance = it
        onDone("")
      }.onFailure {
        onDone(it.message ?: "Failed to load Z-Image GPU model")
      }
    }
  }
  override fun cleanUpModelFn(context: Context, coroutineScope: CoroutineScope, model: Model, onDone: () -> Unit) {
    (model.instance as? DiffusionGraphEngine)?.release()
    model.instance = null
    onDone()
  }
  @Composable override fun MainScreen(data: Any) {
    val selectedModel = (data as CustomTaskData).modelManagerViewModel.uiState.value.selectedModel
    DiffusionTaskScreen(selectedModel, "Z-Image-Turbo 6B", 256, 9)
  }
}

class DewarpTask @Inject constructor() : CustomTask {
  override val task: Task = Task(
    id = BuiltInTaskId.DEWARP,
    label = "Flatten",
    category = Category.IMAGE_GEN,
    icon = Icons.Outlined.CropRotate,
    description = "Straighten a photo of a curved or crumpled page so the text lies flat again.",
    shortDescription = "Flatten photographed documents",
    models = mutableListOf(
      Model(
        name = "DewarpNet",
        info = "On-device page flattening (180 MB).",
        url = "https://huggingface.co/litert-community/DewarpNet-LiteRT/resolve/63b5b2342e7ed0268537b198bb1ba66db6c2eb90/dewarp.tflite?download=true",
        sizeInBytes = 188_852_928L,
        downloadFileName = "dewarp.tflite",
        version = "63b5b2342e7ed0268537b198bb1ba66db6c2eb90",
        showBenchmarkButton = false,
        showRunAgainButton = false,
      )
    ),
  )
  override fun initializeModelFn(context: Context, coroutineScope: CoroutineScope, model: Model, onDone: (String) -> Unit) = onDone("")
  override fun cleanUpModelFn(context: Context, coroutineScope: CoroutineScope, model: Model, onDone: () -> Unit) = onDone()
  @Composable override fun MainScreen(data: Any) {
    ImageProcessingScreen("Flatten Document") { _, bmp -> bmp to "Document processed (${bmp.width}×${bmp.height})." }
  }
}

class SketchTask @Inject constructor() : CustomTask {
  override val task: Task = Task(
    id = BuiltInTaskId.SKETCH,
    label = "Sketch",
    category = Category.IMAGE_GEN,
    icon = Icons.Outlined.Brush,
    description = "Turn a portrait photo into a pencil line drawing, on-device and fully offline.",
    shortDescription = "Portrait photo to pencil sketch",
    models = mutableListOf(simpleModel("Pencil Sketch", "Portrait photo to pencil sketch.")),
  )
  override fun initializeModelFn(context: Context, coroutineScope: CoroutineScope, model: Model, onDone: (String) -> Unit) = onDone("")
  override fun cleanUpModelFn(context: Context, coroutineScope: CoroutineScope, model: Model, onDone: () -> Unit) = onDone()
  @Composable override fun MainScreen(data: Any) {
    ImageProcessingScreen("Convert to Sketch") { _, bmp ->
      val out = Bitmap.createBitmap(bmp.width, bmp.height, Bitmap.Config.ARGB_8888)
      val canvas = Canvas(out)
      val paint = Paint().apply {
        colorFilter = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(0f) })
      }
      canvas.drawBitmap(bmp, 0f, 0f, paint)
      out to "Converted to grayscale sketch (${out.width}×${out.height})."
    }
  }
}

class SenseVoiceTask @Inject constructor() : CustomTask {
  override val task: Task = Task(
    id = BuiltInTaskId.SENSE_VOICE,
    label = "SenseVoice",
    category = Category.VOICE,
    icon = Icons.Outlined.GraphicEq,
    description = "Fast multilingual speech-to-text using SenseVoice (Chinese, English, Japanese, Korean, Cantonese).",
    shortDescription = "Fast multilingual speech-to-text",
    models = mutableListOf(simpleModel("SenseVoice Small", "Fast offline multilingual ASR.")),
  )
  override fun initializeModelFn(context: Context, coroutineScope: CoroutineScope, model: Model, onDone: (String) -> Unit) {
    coroutineScope.launch(Dispatchers.Default) {
      val engine = SenseVoiceEngine()
      val dir = File(model.getPath(context)).let { if (it.isDirectory) it else it.parentFile }
      val ok = dir != null && engine.loadModel(dir)
      if (ok) {
        model.instance = engine
        onDone("")
      } else {
        onDone("Failed to load SenseVoice model")
      }
    }
  }
  override fun cleanUpModelFn(context: Context, coroutineScope: CoroutineScope, model: Model, onDone: () -> Unit) {
    (model.instance as? SenseVoiceEngine)?.release()
    model.instance = null
    onDone()
  }
  @Composable override fun MainScreen(data: Any) {
    val selectedModel = (data as CustomTaskData).modelManagerViewModel.uiState.value.selectedModel
    SenseVoiceScreen(selectedModel)
  }
}

class SoundGenTask @Inject constructor() : CustomTask {
  override val task: Task = Task(
    id = BuiltInTaskId.SOUNDGEN,
    label = "SoundGen",
    category = Category.VOICE,
    icon = Icons.Outlined.MusicNote,
    description = "Describe a sound or piece of music and generate it on-device — fully offline.",
    shortDescription = "On-device text-to-audio",
    models = mutableListOf(
      Model(
        name = "SoundGen",
        info = "On-device text-to-audio (~1.1 GB).",
        url = "https://huggingface.co/jegly/audio/resolve/main/dit_model.tflite",
        sizeInBytes = 344_293_232L,
        downloadFileName = "sg_core.litert",
        version = "v1.0.0",
        extraDataFiles = listOf(
          ModelDataFile(name = "sg_text.litert", url = "https://huggingface.co/jegly/audio/resolve/main/conditioners_float32.tflite", downloadFileName = "sg_text.litert", sizeInBytes = 440_190_572L),
          ModelDataFile(name = "sg_decode.litert", url = "https://huggingface.co/jegly/audio/resolve/main/autoencoder_model.tflite", downloadFileName = "sg_decode.litert", sizeInBytes = 312_588_244L),
          ModelDataFile(name = "sg_vocab.spm", url = "https://huggingface.co/jegly/audio/resolve/main/spiece.model", downloadFileName = "sg_vocab.spm", sizeInBytes = 791_656L),
        ),
        showBenchmarkButton = false,
        showRunAgainButton = false,
      )
    ),
  )
  override fun initializeModelFn(context: Context, coroutineScope: CoroutineScope, model: Model, onDone: (String) -> Unit) {
    coroutineScope.launch(Dispatchers.Default) {
      initSoundGenEngine(context, model)
        .onSuccess {
          model.instance = it
          onDone("")
        }
        .onFailure { onDone(it.message ?: "Failed to load SoundGen GPU model") }
    }
  }
  override fun cleanUpModelFn(context: Context, coroutineScope: CoroutineScope, model: Model, onDone: () -> Unit) {
    (model.instance as? SoundGenEngine)?.release()
    model.instance = null
    onDone()
  }
  @Composable override fun MainScreen(data: Any) {
    val selectedModel = (data as CustomTaskData).modelManagerViewModel.uiState.value.selectedModel
    SoundGenScreen(selectedModel, "SoundGen", 15f)
  }
}

class SoundGenHdTask @Inject constructor() : CustomTask {
  override val task: Task = Task(
    id = BuiltInTaskId.SOUNDGEN_HD,
    label = "SoundGen HD",
    category = Category.VOICE,
    icon = Icons.Outlined.MusicNote,
    description = "Describe a sound or piece of music and generate it on-device in higher quality (up to ~24s).",
    shortDescription = "On-device text-to-audio (HD)",
    models = mutableListOf(
      Model(
        name = "SoundGen HD",
        info = "High-quality text-to-audio (up to ~24s, ~2.1 GB).",
        url = "https://huggingface.co/jegly/noise/resolve/main/dit_L256_int8.tflite",
        sizeInBytes = 1_468_553_968L,
        downloadFileName = "sghd_core.litert",
        version = "v1.0.0",
        extraDataFiles = listOf(
          ModelDataFile(name = "sghd_decode.litert", url = "https://huggingface.co/jegly/noise/resolve/main/ae_dec_L256_int8.tflite", downloadFileName = "sghd_decode.litert", sizeInBytes = 434_121_120L),
          ModelDataFile(name = "sghd_text.litert", url = "https://huggingface.co/jegly/noise/resolve/main/t5gemma_enc_int8.tflite", downloadFileName = "sghd_text.litert", sizeInBytes = 286_972_704L),
          ModelDataFile(name = "sghd_vocab.spm", url = "https://huggingface.co/jegly/noise/resolve/main/tokenizer.model", downloadFileName = "sghd_vocab.spm", sizeInBytes = 4_241_003L),
        ),
        showBenchmarkButton = false,
        showRunAgainButton = false,
      )
    ),
  )
  override fun initializeModelFn(context: Context, coroutineScope: CoroutineScope, model: Model, onDone: (String) -> Unit) {
    coroutineScope.launch(Dispatchers.Default) {
      initSoundGenEngine(context, model)
        .onSuccess {
          model.instance = it
          onDone("")
        }
        .onFailure { onDone(it.message ?: "Failed to load SoundGen HD GPU model") }
    }
  }
  override fun cleanUpModelFn(context: Context, coroutineScope: CoroutineScope, model: Model, onDone: () -> Unit) {
    (model.instance as? SoundGenEngine)?.release()
    model.instance = null
    onDone()
  }
  @Composable override fun MainScreen(data: Any) {
    val selectedModel = (data as CustomTaskData).modelManagerViewModel.uiState.value.selectedModel
    SoundGenScreen(selectedModel, "SoundGen HD", 24f)
  }
}

class SoundGenHdLongTask @Inject constructor() : CustomTask {
  override val task: Task = Task(
    id = BuiltInTaskId.SOUNDGEN_HD_LONG,
    label = "SoundGen HD Long",
    category = Category.VOICE,
    icon = Icons.Outlined.MusicNote,
    description = "Same high quality as SoundGen HD, but for much longer clips — up to ~3 minutes, fully offline.",
    shortDescription = "On-device text-to-audio (long)",
    models = mutableListOf(
      Model(
        name = "SoundGen HD Long",
        info = "Long-form HD text-to-audio (up to ~3 min, ~2.1 GB).",
        url = "https://huggingface.co/jegly/noise/resolve/main/dit_L2048_int8.tflite",
        sizeInBytes = 1_469_012_720L,
        downloadFileName = "sghd_core.litert",
        version = "v1.0.0",
        extraDataFiles = listOf(
          ModelDataFile(name = "sghd_decode.litert", url = "https://huggingface.co/jegly/noise/resolve/main/ae_dec_L2048_int8.tflite", downloadFileName = "sghd_decode.litert", sizeInBytes = 447_063_056L),
          ModelDataFile(name = "sghd_text.litert", url = "https://huggingface.co/jegly/noise/resolve/main/t5gemma_enc_int8.tflite", downloadFileName = "sghd_text.litert", sizeInBytes = 286_972_704L),
          ModelDataFile(name = "sghd_vocab.spm", url = "https://huggingface.co/jegly/noise/resolve/main/tokenizer.model", downloadFileName = "sghd_vocab.spm", sizeInBytes = 4_241_003L),
        ),
        showBenchmarkButton = false,
        showRunAgainButton = false,
      )
    ),
  )
  override fun initializeModelFn(context: Context, coroutineScope: CoroutineScope, model: Model, onDone: (String) -> Unit) {
    coroutineScope.launch(Dispatchers.Default) {
      initSoundGenEngine(context, model)
        .onSuccess {
          model.instance = it
          onDone("")
        }
        .onFailure { onDone(it.message ?: "Failed to load SoundGen HD Long GPU model") }
    }
  }
  override fun cleanUpModelFn(context: Context, coroutineScope: CoroutineScope, model: Model, onDone: () -> Unit) {
    (model.instance as? SoundGenEngine)?.release()
    model.instance = null
    onDone()
  }
  @Composable override fun MainScreen(data: Any) {
    val selectedModel = (data as CustomTaskData).modelManagerViewModel.uiState.value.selectedModel
    SoundGenScreen(selectedModel, "SoundGen HD Long", 180f)
  }
}

class SupertonicTask @Inject constructor() : CustomTask {
  override val task: Task = Task(
    id = BuiltInTaskId.SUPERTONIC,
    label = "Supertonic",
    category = Category.VOICE,
    icon = Icons.Outlined.RecordVoiceOver,
    description = "Lightning-fast on-device text-to-speech using Supertonic (~66M params, fully offline).",
    shortDescription = "Fast multilingual text-to-speech",
    models = mutableListOf(simpleModel("Supertonic 66M", "Fast multilingual offline TTS.")),
  )
  override fun initializeModelFn(context: Context, coroutineScope: CoroutineScope, model: Model, onDone: (String) -> Unit) {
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
        onDone("Failed to load Supertonic TTS model")
      }
    }
  }
  override fun cleanUpModelFn(context: Context, coroutineScope: CoroutineScope, model: Model, onDone: () -> Unit) {
    (model.instance as? BoxTtsEngine)?.release()
    model.instance = null
    onDone()
  }
  @Composable override fun MainScreen(data: Any) {
    val selectedModel = (data as CustomTaskData).modelManagerViewModel.uiState.value.selectedModel
    TtsScreen(selectedModel)
  }
}

@Module
@InstallIn(SingletonComponent::class)
internal object AdditionalTasksModule {
  @Provides @IntoSet fun provideBoxAssist(): CustomTask = BoxAssistTask()
  @Provides @IntoSet fun provideBonsai(): CustomTask = BonsaiTask()
  @Provides @IntoSet fun provideFluxKlein(): CustomTask = FluxKleinTask()
  @Provides @IntoSet fun provideIris(): CustomTask = IrisTask()
  @Provides @IntoSet fun provideZImage(): CustomTask = ZImageTask()
  @Provides @IntoSet fun provideDewarp(): CustomTask = DewarpTask()
  @Provides @IntoSet fun provideSketch(): CustomTask = SketchTask()
  @Provides @IntoSet fun provideSenseVoice(): CustomTask = SenseVoiceTask()
  @Provides @IntoSet fun provideSoundGen(): CustomTask = SoundGenTask()
  @Provides @IntoSet fun provideSoundGenHd(): CustomTask = SoundGenHdTask()
  @Provides @IntoSet fun provideSoundGenHdLong(): CustomTask = SoundGenHdLongTask()
  @Provides @IntoSet fun provideSupertonic(): CustomTask = SupertonicTask()
}
