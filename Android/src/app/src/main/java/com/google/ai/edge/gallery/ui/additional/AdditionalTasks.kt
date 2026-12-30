package com.google.ai.edge.gallery.ui.additional

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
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
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.tensorflow.lite.Interpreter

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
    description = "Camera assistance for blind and low-vision users — spoken, on-device, offline, one download. Live mode calls out people and obstacles; Reading mode reads mail, labels and menus aloud; Describe mode answers questions about what the camera sees, and voice questions let you ask by speaking instead of tapping.",
    shortDescription = "Spoken camera assistance",
    models = mutableListOf(
      Model(
        name = "Box Assist",
        info = "Spoken camera assistance for blind and low-vision users, fully on-device. One download includes everything: object detection and proximity sensing for Live mode, the vision model for Describe mode, and the speech model for voice questions. Reading mode needs no extra download. The size below is the real total for what's missing.",
        learnMoreUrl = "https://huggingface.co/litert-community/yolox-m-litert",
        url = "https://huggingface.co/litert-community/yolox-m-litert/resolve/main/yolox_m.tflite?download=true",
        sizeInBytes = 51_042_192L,
        downloadFileName = "yolox_m.tflite",
        version = "main",
        extraDataFiles = listOf(
          ModelDataFile(
            name = "midas",
            url = "https://huggingface.co/litert-community/MiDaS-small/resolve/main/midas_small_256_fp16.tflite?download=true",
            downloadFileName = "midas_small_256_fp16.tflite",
            sizeInBytes = 33_507_904L,
          )
        ),
        showBenchmarkButton = false,
        showRunAgainButton = false,
      )
    ),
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
    description = "Text-to-image with Bonsai Image 4B, a ternary-weight build of FLUX.2 [klein] running on the CPU via three LiteRT graphs. 512×512, 4 steps — double klein's resolution from a smaller download. ~4.3GB one-time download; nothing leaves your device.",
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
    description = "Text-to-image with Black Forest Labs' FLUX.2 [klein] 4B diffusion transformer, running fully on the phone GPU via chunked LiteRT graphs — a modern 4B model, well beyond classic Stable Diffusion. 256×256, 4 steps, a few minutes per image. ~7.4GB one-time download; nothing leaves your device.",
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
    description = "Text-to-image with Speridlabs' iris-3b Turbo, a 3B pixel-space diffusion transformer with a Qwen3-VL-4B text encoder, running fully on the phone GPU via 20 LiteRT graphs. 768×768, 4 steps, a few minutes per image, ~5GB of memory while it works. ~13.7GB one-time download; nothing leaves your device.",
    shortDescription = "iris-3b on-device text-to-image",
    models = mutableListOf(
      Model(
        name = "iris-3b Turbo",
        info = "Creates 768×768 images from a description, entirely on your phone — the highest resolution of Box's image generators. Speridlabs' iris-3b Turbo draws pixels directly in 4 steps. It is a serious commitment: a 13.7 GB download, a few minutes per picture, and around 5 GB of memory while it works, so it is meant for phones with 12 GB of RAM or more. Close other apps first.",
        learnMoreUrl = "https://huggingface.co/litert-community/iris-3b-Turbo-LiteRT",
        url = "https://huggingface.co/litert-community/iris-3b-Turbo-LiteRT/resolve/907ef7cdfbd476cfd37118fe3fc26741a00ea881/model/iris3b_config.json?download=true",
        sizeInBytes = 19_020L,
        downloadFileName = "iris3b_config.json",
        version = "907ef7c",
        extraDataFiles = listOf(
          irisDataFile("iris_dit_adapter_f16w_dit.tflite", 500_935_504L),
          irisDataFile("iris_dit_dual0_f16w_dit.tflite", 908_769_344L),
          irisDataFile("iris_dit_dual1_f16w_dit.tflite", 904_826_192L),
          irisDataFile("iris_dit_dual2_f16w_dit.tflite", 603_218_928L),
          irisDataFile("iris_dit_pixel_f16w_dit.tflite", 472_337_056L),
          irisDataFile("iris_dit_single0_f16w_dit.tflite", 904_848_944L),
          irisDataFile("iris_dit_single1_f16w_dit.tflite", 904_848_944L),
          irisDataFile("iris_dit_single2_f16w_dit.tflite", 603_233_696L),
          irisDataFile("iris_embed_bf16.f32", 777_912_320L),
          irisDataFile("iris_host.f32", 58_658_832L),
          irisDataFile("iris_te_c00_f16w.tflite", 403_776_672L),
          irisDataFile("iris_te_c01_f16w.tflite", 605_663_872L),
          irisDataFile("iris_te_c02_f16w.tflite", 605_663_872L),
          irisDataFile("iris_te_c03_f16w.tflite", 605_663_872L),
          irisDataFile("iris_te_c04_f16w.tflite", 605_663_872L),
          irisDataFile("iris_te_c05_f16w.tflite", 605_663_872L),
          irisDataFile("iris_te_c06_f16w.tflite", 605_663_872L),
          irisDataFile("iris_te_c07_f16w.tflite", 605_663_872L),
          irisDataFile("iris_te_c08_f16w.tflite", 605_663_872L),
          irisDataFile("iris_te_c09_f16w.tflite", 605_663_872L),
          irisDataFile("iris_te_c10_f16w.tflite", 605_663_872L),
          irisDataFile("iris_te_c11_f16w.tflite", 605_663_872L),
          irisDataFile("iris_tokenizer.json", 6_649_288L),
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

private fun irisDataFile(name: String, sizeInBytes: Long) = ModelDataFile(
  name = name,
  url = "https://huggingface.co/litert-community/iris-3b-Turbo-LiteRT/resolve/907ef7cdfbd476cfd37118fe3fc26741a00ea881/model/$name?download=true",
  downloadFileName = name,
  sizeInBytes = sizeInBytes,
)

private fun zImageDataFile(sizeInBytes: Long, name: String, baseUrl: String, remotePath: String) = ModelDataFile(
  name = name,
  url = "$baseUrl/$remotePath?download=true",
  downloadFileName = name,
  sizeInBytes = sizeInBytes,
)

class ZImageTask @Inject constructor() : CustomTask {
  override val task: Task = Task(
    id = BuiltInTaskId.Z_IMAGE,
    label = "Z-Image",
    category = Category.IMAGE_GEN,
    icon = Icons.Outlined.AutoAwesome,
    description = "Text-to-image with Alibaba Tongyi's Z-Image-Turbo 6B diffusion transformer via chunked LiteRT graphs.",
    shortDescription = "Z-Image on-device text-to-image",
    models = mutableListOf(
      Model(
        name = "Z-Image Turbo 6B",
        info = "Creates images from a description, entirely on your phone. Alibaba's Z-Image Turbo, a big 6B model, so quality is high — but it is a serious commitment: a 10.6 GB download and several minutes per picture, with the first one slower still while it warms up. Produces 256×256 images. If FLUX.2 klein is already installed, 0.8 GB of this is shared with it.",
        learnMoreUrl = "https://huggingface.co/litert-community/Z-Image-Turbo-LiteRT",
        url = "https://huggingface.co/litert-community/Z-Image-Turbo-LiteRT/resolve/main/qwen_enc.tflite?download=true",
        sizeInBytes = 3_547_652_208L,
        downloadFileName = "qwen_enc.tflite",
        version = "main",
        extraDataFiles = listOf(
          zImageDataFile(308_272L, "z_embx.tflite", "https://huggingface.co/litert-community/Z-Image-Turbo-LiteRT/resolve/main", "z_embx.tflite"),
          zImageDataFile(363_386_160L, "z_refx.tflite", "https://huggingface.co/litert-community/Z-Image-Turbo-LiteRT/resolve/main", "z_refx.tflite"),
          zImageDataFile(9_906_096L, "z_embc.tflite", "https://huggingface.co/litert-community/Z-Image-Turbo-LiteRT/resolve/main", "z_embc.tflite"),
          zImageDataFile(355_025_040L, "z_refc.tflite", "https://huggingface.co/litert-community/Z-Image-Turbo-LiteRT/resolve/main", "z_refc.tflite"),
          zImageDataFile(908_480_960L, "zc_main0.tflite", "https://huggingface.co/litert-community/Z-Image-Turbo-LiteRT/resolve/main", "zc_main0.tflite"),
          zImageDataFile(908_480_960L, "zc_main1.tflite", "https://huggingface.co/litert-community/Z-Image-Turbo-LiteRT/resolve/main", "zc_main1.tflite"),
          zImageDataFile(908_480_960L, "zc_main2.tflite", "https://huggingface.co/litert-community/Z-Image-Turbo-LiteRT/resolve/main", "zc_main2.tflite"),
          zImageDataFile(908_480_960L, "zc_main3.tflite", "https://huggingface.co/litert-community/Z-Image-Turbo-LiteRT/resolve/main", "zc_main3.tflite"),
          zImageDataFile(908_480_960L, "zc_main4.tflite", "https://huggingface.co/litert-community/Z-Image-Turbo-LiteRT/resolve/main", "zc_main4.tflite"),
          zImageDataFile(908_480_960L, "zc_main5.tflite", "https://huggingface.co/litert-community/Z-Image-Turbo-LiteRT/resolve/main", "zc_main5.tflite"),
          zImageDataFile(1_295_936L, "zc_final.tflite", "https://huggingface.co/litert-community/Z-Image-Turbo-LiteRT/resolve/main", "zc_final.tflite"),
          zImageDataFile(50_139_872L, "zvae.tflite", "https://huggingface.co/litert-community/Z-Image-Turbo-LiteRT/resolve/main", "zvae.tflite"),
          zImageDataFile(777_912_320L, "qwen_embed_fp16.bin", "https://huggingface.co/litert-community/FLUX.2-klein-4B-LiteRT/resolve/main", "tokenizer/qwen_embed_fp16.bin"),
          zImageDataFile(1_521_491L, "qwen_vocab.txt", "https://huggingface.co/litert-community/FLUX.2-klein-4B-LiteRT/resolve/main", "tokenizer/qwen_vocab.txt"),
          zImageDataFile(1_671_838L, "qwen_merges.txt", "https://huggingface.co/litert-community/FLUX.2-klein-4B-LiteRT/resolve/main", "tokenizer/qwen_merges.txt"),
          zImageDataFile(547L, "qwen_special.txt", "https://huggingface.co/litert-community/FLUX.2-klein-4B-LiteRT/resolve/main", "tokenizer/qwen_special.txt"),
        ),
        showBenchmarkButton = false,
        showRunAgainButton = false,
      )
    ),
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
    description = "Straighten a photo of a curved or crumpled page so the text lies flat again — handy for receipts, book pages and forms shot at an angle. Runs on-device, fully offline.",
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
  override fun initializeModelFn(context: Context, coroutineScope: CoroutineScope, model: Model, onDone: (String) -> Unit) {
    coroutineScope.launch(Dispatchers.Default) {
      try {
        val file = File(model.getPath(context))
        if (!file.exists()) {
          onDone("DewarpNet model file not found: ${file.absolutePath}")
          return@launch
        }
        val interp = Interpreter(file, Interpreter.Options().apply { numThreads = 4 })
        model.instance = interp
        onDone("")
      } catch (t: Throwable) {
        onDone(t.message ?: "Failed to load DewarpNet model")
      }
    }
  }
  override fun cleanUpModelFn(context: Context, coroutineScope: CoroutineScope, model: Model, onDone: () -> Unit) {
    (model.instance as? Interpreter)?.close()
    model.instance = null
    onDone()
  }
  @Composable override fun MainScreen(data: Any) {
    val selectedModel = (data as CustomTaskData).modelManagerViewModel.uiState.value.selectedModel
    ImageProcessingScreen("Flatten Document", "Flattened") { ctx, bmp ->
      val out = runDewarpNet(selectedModel.instance as? Interpreter, ctx, selectedModel, bmp)
      out to "Document flattened (${out.width}×${out.height})."
    }
  }
}

class SketchTask @Inject constructor() : CustomTask {
  override val task: Task = Task(
    id = BuiltInTaskId.SKETCH,
    label = "Sketch",
    category = Category.IMAGE_GEN,
    icon = Icons.Outlined.Brush,
    description = "Turn a portrait photo into a pencil line drawing, on-device and fully offline. Works best on a single, well-lit face looking at the camera.",
    shortDescription = "Portrait photo to pencil sketch",
    models = mutableListOf(
      Model(
        name = "Portrait Sketch",
        info = "Redraws a portrait photo as a pencil line drawing. Works best on a single face looking at the camera and reasonably well lit — group shots and full-body photos give muddier results. 168 MB · Apache-2.0.",
        url = "https://huggingface.co/litert-community/U2Net-Portrait-Sketch-LiteRT/resolve/2a684be57bc7cc104806868f89ff561f81a2e172/portrait.tflite?download=true",
        sizeInBytes = 176_124_376L,
        downloadFileName = "portrait.tflite",
        version = "2a684be57bc7cc104806868f89ff561f81a2e172",
        showBenchmarkButton = false,
        showRunAgainButton = false,
      )
    ),
  )
  override fun initializeModelFn(context: Context, coroutineScope: CoroutineScope, model: Model, onDone: (String) -> Unit) {
    // The local sketch filter has no external inference runtime.
    model.instance = Unit
    onDone("")
  }
  override fun cleanUpModelFn(context: Context, coroutineScope: CoroutineScope, model: Model, onDone: () -> Unit) = onDone()
  @Composable override fun MainScreen(data: Any) {
    ImageProcessingScreen(
      actionLabel = "Sketch",
      saveFolder = "Sketches",
      chooseEmptyLabel = "Choose portrait",
      chooseDifferentLabel = "Choose a different portrait",
    ) { _, bmp ->
      val out = withContext(Dispatchers.Default) { applyPencilSketch(bmp) }
      out to "Converted to pencil sketch (${out.width}×${out.height})."
    }
  }
}

class SenseVoiceTask @Inject constructor() : CustomTask {
  override val task: Task = Task(
    id = BuiltInTaskId.SENSE_VOICE,
    label = "SenseVoice",
    category = Category.VOICE,
    icon = Icons.Outlined.GraphicEq,
    description = "Fast multilingual speech-to-text using SenseVoice (Chinese, English, Japanese, Korean, Cantonese). Roughly 5× faster than Whisper and fully offline — audio never leaves your device.",
    shortDescription = "Fast multilingual speech-to-text (~5× Whisper)",
    models = mutableListOf(
      Model(
        name = "SenseVoice (multilingual)",
        info = "Turns speech into text, in Chinese, English, Japanese, Korean and Cantonese. Around five times faster than Whisper and runs on the processor rather than the graphics chip, so it is a good everyday choice for these languages. About 234 MB.",
        url = "https://huggingface.co/csukuangfj/sherpa-onnx-sense-voice-zh-en-ja-ko-yue-2024-07-17/resolve/main/model.int8.onnx?download=true",
        sizeInBytes = 234_000_000L,
        downloadFileName = "model.int8.onnx",
        version = "2024-07-17",
        extraDataFiles = listOf(
          ModelDataFile(
            name = "tokens",
            url = "https://huggingface.co/csukuangfj/sherpa-onnx-sense-voice-zh-en-ja-ko-yue-2024-07-17/resolve/main/tokens.txt?download=true",
            downloadFileName = "tokens.txt",
            sizeInBytes = 309_000L,
          )
        ),
        showBenchmarkButton = false,
        showRunAgainButton = false,
      )
    ),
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
    description = "Describe a sound or piece of music and generate it on-device — fully offline. Choose a length, then play, export or share the result.",
    shortDescription = "On-device text-to-audio",
    models = mutableListOf(
      Model(
        name = "SoundGen",
        info = "On-device text-to-audio — describe a sound or piece of music and generate it offline. Downloads ~1.1GB on first use.",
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
    description = "Describe a sound or piece of music and generate it on-device in higher quality (up to ~24s), fully offline. Choose a length, then play, export or share. Generation takes about a minute.",
    shortDescription = "On-device text-to-audio (HD)",
    models = mutableListOf(
      Model(
        name = "SoundGen HD",
        info = "Higher-quality on-device text-to-audio — describe a sound or piece of music and generate it offline (up to ~24s). Downloads ~2.1GB on first use; generation takes ~1 minute.",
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
    description = "Same high quality as SoundGen HD, but for much longer clips — up to ~3 minutes, fully offline. Generation is slow (~10-15 minutes per clip); best for long-form pieces.",
    shortDescription = "On-device text-to-audio (long)",
    models = mutableListOf(
      Model(
        name = "SoundGen HD Long",
        info = "Same high quality, much longer clips — up to ~3 minutes, fully offline. Downloads ~2.1GB on first use. Generation is slow (~10-15 minutes per clip) — best for long-form pieces.",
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
    description = "Lightning-fast on-device text-to-speech using Supertonic (English, Korean, Spanish, Portuguese, French). Multiple built-in voices, ~66M params, fully offline — text never leaves your device.",
    shortDescription = "Fast multilingual text-to-speech",
    models = mutableListOf(
      Model(
        name = "Supertonic (multilingual)",
        info = "Reads text aloud, very quickly. A small, fast voice engine with several built-in voices in English, Korean, Spanish, Portuguese and French. Works completely offline. About 96 MB in total.",
        url = "https://huggingface.co/csukuangfj2/sherpa-onnx-supertonic-tts-int8-2026-03-06/resolve/main/vector_estimator.int8.onnx?download=true",
        sizeInBytes = 40_686_657L,
        downloadFileName = "vector_estimator.int8.onnx",
        version = "2026-03-06",
        extraDataFiles = listOf(
          ModelDataFile(name = "text_encoder", url = "https://huggingface.co/csukuangfj2/sherpa-onnx-supertonic-tts-int8-2026-03-06/resolve/main/text_encoder.int8.onnx?download=true", downloadFileName = "text_encoder.int8.onnx", sizeInBytes = 27_431_318L),
          ModelDataFile(name = "vocoder", url = "https://huggingface.co/csukuangfj2/sherpa-onnx-supertonic-tts-int8-2026-03-06/resolve/main/vocoder.int8.onnx?download=true", downloadFileName = "vocoder.int8.onnx", sizeInBytes = 25_977_132L),
          ModelDataFile(name = "duration_predictor", url = "https://huggingface.co/csukuangfj2/sherpa-onnx-supertonic-tts-int8-2026-03-06/resolve/main/duration_predictor.int8.onnx?download=true", downloadFileName = "duration_predictor.int8.onnx", sizeInBytes = 1_521_526L),
          ModelDataFile(name = "voice", url = "https://huggingface.co/csukuangfj2/sherpa-onnx-supertonic-tts-int8-2026-03-06/resolve/main/voice.bin?download=true", downloadFileName = "voice.bin", sizeInBytes = 517_168L),
          ModelDataFile(name = "unicode_indexer", url = "https://huggingface.co/csukuangfj2/sherpa-onnx-supertonic-tts-int8-2026-03-06/resolve/main/unicode_indexer.bin?download=true", downloadFileName = "unicode_indexer.bin", sizeInBytes = 262_144L),
          ModelDataFile(name = "tts_json", url = "https://huggingface.co/csukuangfj2/sherpa-onnx-supertonic-tts-int8-2026-03-06/resolve/main/tts.json?download=true", downloadFileName = "tts.json", sizeInBytes = 8_699L),
        ),
        showBenchmarkButton = false,
        showRunAgainButton = false,
      )
    ),
  )
  override fun initializeModelFn(context: Context, coroutineScope: CoroutineScope, model: Model, onDone: (String) -> Unit) {
    coroutineScope.launch(Dispatchers.Default) {
      val engine = com.google.ai.edge.gallery.engine.SupertonicEngine()
      val modelDir = File(model.getPath(context)).parentFile
      val ok = modelDir != null && engine.loadModel(modelDir)
      if (ok) {
        model.instance = engine
        onDone("")
      } else {
        onDone("Failed to load Supertonic model")
      }
    }
  }
  override fun cleanUpModelFn(context: Context, coroutineScope: CoroutineScope, model: Model, onDone: () -> Unit) {
    (model.instance as? com.google.ai.edge.gallery.engine.SupertonicEngine)?.release()
    model.instance = null
    onDone()
  }
  @Composable override fun MainScreen(data: Any) {
    val selectedModel = (data as CustomTaskData).modelManagerViewModel.uiState.value.selectedModel
    com.google.ai.edge.gallery.ui.tts.SupertonicScreen(selectedModel)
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

private suspend fun runDewarpNet(
  cachedInterp: Interpreter?,
  context: Context,
  model: Model,
  bitmap: Bitmap,
): Bitmap = withContext(Dispatchers.Default) {
  var ownedInterp: Interpreter? = null
  val interp = cachedInterp ?: run {
    val file = File(model.getPath(context))
    require(file.exists()) { "DewarpNet model not found. Download it first." }
    Interpreter(file, Interpreter.Options().apply { numThreads = 4 }).also { ownedInterp = it }
  }
  try {
    val inShape = interp.getInputTensor(0).shape()
    val inIsNchw = inShape.size == 4 && inShape[1] == 3 && inShape[3] != 3
    val inH = if (inIsNchw) inShape[2].coerceAtLeast(1) else inShape.getOrElse(1) { 128 }.coerceAtLeast(1)
    val inW = if (inIsNchw) inShape[3].coerceAtLeast(1) else inShape.getOrElse(2) { 128 }.coerceAtLeast(1)

    val scaled = if (bitmap.width != inW || bitmap.height != inH) {
      Bitmap.createScaledBitmap(bitmap, inW, inH, true)
    } else {
      bitmap
    }
    val pixels = IntArray(inW * inH)
    scaled.getPixels(pixels, 0, inW, 0, 0, inW, inH)

    val inputBuffer = ByteBuffer.allocateDirect(4 * 3 * inH * inW).order(ByteOrder.nativeOrder())
    if (inIsNchw) {
      for (c in 0 until 3) {
        val shift = (2 - c) * 8
        for (i in pixels.indices) {
          inputBuffer.putFloat(((pixels[i] shr shift) and 0xFF) / 255f)
        }
      }
    } else {
      for (p in pixels) {
        inputBuffer.putFloat(((p shr 16) and 0xFF) / 255f)
        inputBuffer.putFloat(((p shr 8) and 0xFF) / 255f)
        inputBuffer.putFloat((p and 0xFF) / 255f)
      }
    }
    inputBuffer.rewind()

    val outShape = interp.getOutputTensor(0).shape()
    val outIsNchw = outShape.size == 4 && (outShape[1] == 2 || outShape[1] == 3) && outShape[3] > 3
    val outC = if (outIsNchw) outShape[1] else outShape.lastOrNull() ?: 3
    val outH = if (outIsNchw) outShape[2] else outShape.getOrElse(1) { inH }
    val outW = if (outIsNchw) outShape[3] else outShape.getOrElse(2) { inW }

    val outCount = outC * outH * outW
    val outputBuffer = ByteBuffer.allocateDirect(4 * outCount).order(ByteOrder.nativeOrder())
    interp.run(inputBuffer, outputBuffer)
    outputBuffer.rewind()

    val outFloats = FloatArray(outCount)
    outputBuffer.asFloatBuffer().get(outFloats)

    val planeSize = outH * outW
    fun readVal(y: Int, x: Int, c: Int): Float =
      if (outIsNchw) outFloats[c * planeSize + y * outW + x]
      else outFloats[(y * outW + x) * outC + c]

    val result = if (outC == 2) {
      // Backward-mapping flow grid: sample from the original full-resolution bitmap.
      var minCoord = Float.MAX_VALUE
      for (v in outFloats) if (v < minCoord) minCoord = v
      val isNegOneToOne = minCoord < -0.1f

      val srcW = bitmap.width
      val srcH = bitmap.height
      val srcPixels = IntArray(srcW * srcH)
      bitmap.getPixels(srcPixels, 0, srcW, 0, 0, srcW, srcH)

      val outPixels = IntArray(planeSize)
      for (y in 0 until outH) {
        for (x in 0 until outW) {
          var gx = readVal(y, x, 0)
          var gy = readVal(y, x, 1)
          if (isNegOneToOne) {
            gx = (gx + 1f) * 0.5f
            gy = (gy + 1f) * 0.5f
          }
          outPixels[y * outW + x] = sampleBilinear(srcPixels, srcW, srcH, gx * (srcW - 1), gy * (srcH - 1))
        }
      }
      Bitmap.createBitmap(outPixels, outW, outH, Bitmap.Config.ARGB_8888)
    } else {
      // Direct RGB output.
      var minVal = Float.MAX_VALUE
      var maxVal = -Float.MAX_VALUE
      for (v in outFloats) {
        if (v < minVal) minVal = v
        if (v > maxVal) maxVal = v
      }
      val isNegOneToOne = minVal < -0.1f
      val isNormalized = maxVal <= 1.5f

      val outPixels = IntArray(planeSize)
      for (y in 0 until outH) {
        for (x in 0 until outW) {
          fun toByte(v: Float): Int {
            val scaledVal = when {
              isNegOneToOne -> (v + 1f) * 127.5f
              isNormalized -> v * 255f
              else -> v
            }
            return scaledVal.toInt().coerceIn(0, 255)
          }
          val r = toByte(readVal(y, x, 0))
          val g = toByte(readVal(y, x, 1))
          val b = toByte(readVal(y, x, 2))
          outPixels[y * outW + x] = Color.rgb(r, g, b)
        }
      }
      Bitmap.createBitmap(outPixels, outW, outH, Bitmap.Config.ARGB_8888)
    }

    if (result.width != bitmap.width || result.height != bitmap.height) {
      Bitmap.createScaledBitmap(result, bitmap.width, bitmap.height, true)
    } else {
      result
    }
  } finally {
    ownedInterp?.close()
  }
}

private fun sampleBilinear(pixels: IntArray, w: Int, h: Int, fx: Float, fy: Float): Int {
  val x0 = fx.toInt().coerceIn(0, w - 1)
  val y0 = fy.toInt().coerceIn(0, h - 1)
  val x1 = (x0 + 1).coerceAtMost(w - 1)
  val y1 = (y0 + 1).coerceAtMost(h - 1)
  val dx = (fx - x0).coerceIn(0f, 1f)
  val dy = (fy - y0).coerceIn(0f, 1f)

  val p00 = pixels[y0 * w + x0]
  val p10 = pixels[y0 * w + x1]
  val p01 = pixels[y1 * w + x0]
  val p11 = pixels[y1 * w + x1]

  fun interpChannel(shift: Int): Int {
    val c00 = (p00 shr shift) and 0xFF
    val c10 = (p10 shr shift) and 0xFF
    val c01 = (p01 shr shift) and 0xFF
    val c11 = (p11 shr shift) and 0xFF
    val top = c00 + (c10 - c00) * dx
    val bot = c01 + (c11 - c01) * dx
    return (top + (bot - top) * dy).toInt().coerceIn(0, 255)
  }
  return Color.rgb(interpChannel(16), interpChannel(8), interpChannel(0))
}

private fun applyPencilSketch(bitmap: Bitmap): Bitmap {
  val w = bitmap.width
  val h = bitmap.height
  val n = w * h
  val pixels = IntArray(n)
  bitmap.getPixels(pixels, 0, w, 0, 0, w, h)

  val gray = IntArray(n)
  val inv = IntArray(n)
  for (i in 0 until n) {
    val p = pixels[i]
    val r = (p shr 16) and 0xFF
    val g = (p shr 8) and 0xFF
    val b = p and 0xFF
    val l = ((77 * r + 150 * g + 29 * b) shr 8).coerceIn(0, 255)
    gray[i] = l
    inv[i] = 255 - l
  }

  val radius = (minOf(w, h) / 45).coerceIn(4, 24)
  val blurred = separableBoxBlur(inv, w, h, radius)

  val outPixels = IntArray(n)
  for (i in 0 until n) {
    val denom = 255 - blurred[i]
    val dodged = if (denom <= 0) 255 else ((gray[i] shl 8) / denom).coerceIn(0, 255)
    // Gentle contrast curve so pencil strokes pop cleanly against white paper.
    val v = ((dodged * dodged) / 255).coerceIn(0, 255)
    outPixels[i] = Color.rgb(v, v, v)
  }
  return Bitmap.createBitmap(outPixels, w, h, Bitmap.Config.ARGB_8888)
}

private fun separableBoxBlur(src: IntArray, w: Int, h: Int, radius: Int): IntArray {
  val tmp = IntArray(w * h)
  val dst = IntArray(w * h)
  val win = radius * 2 + 1

  // Horizontal pass.
  for (y in 0 until h) {
    val rowOffset = y * w
    var sum = src[rowOffset] * (radius + 1)
    for (k in 1..radius) {
      sum += src[rowOffset + k.coerceAtMost(w - 1)]
    }
    for (x in 0 until w) {
      tmp[rowOffset + x] = sum / win
      val addX = (x + radius + 1).coerceAtMost(w - 1)
      val subX = (x - radius).coerceAtLeast(0)
      sum += src[rowOffset + addX] - src[rowOffset + subX]
    }
  }

  // Vertical pass.
  for (x in 0 until w) {
    var sum = tmp[x] * (radius + 1)
    for (k in 1..radius) {
      sum += tmp[k.coerceAtMost(h - 1) * w + x]
    }
    for (y in 0 until h) {
      dst[y * w + x] = sum / win
      val addY = (y + radius + 1).coerceAtMost(h - 1)
      val subY = (y - radius).coerceAtLeast(0)
      sum += tmp[addY * w + x] - tmp[subY * w + x]
    }
  }
  return dst
}
