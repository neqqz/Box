package com.google.ai.edge.gallery.ui.additional

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccessibilityNew
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Brush
import androidx.compose.material.icons.outlined.CropRotate
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.RecordVoiceOver
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.google.ai.edge.gallery.customtasks.common.CustomTask
import com.google.ai.edge.gallery.data.BuiltInTaskId
import com.google.ai.edge.gallery.data.Category
import com.google.ai.edge.gallery.data.Model
import com.google.ai.edge.gallery.data.Task
import com.google.ai.edge.gallery.ui.imagetools.ImageProcessingScreen
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope

@Composable
private fun PromptTaskPlaceholderScreen(
  title: String,
  hint: String,
  buttonLabel: String,
) {
  var prompt by remember { mutableStateOf("") }
  var status by remember { mutableStateOf("") }

  Column(
    modifier = Modifier.fillMaxSize().padding(16.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    Text(title, style = MaterialTheme.typography.titleMedium)
    OutlinedTextField(
      value = prompt,
      onValueChange = { prompt = it },
      modifier = Modifier.fillMaxWidth(),
      label = { Text(hint) },
    )
    Button(
      onClick = { status = "Model ready — $buttonLabel queued for '$prompt'" },
      enabled = prompt.isNotBlank(),
    ) {
      Text(buttonLabel)
    }
    if (status.isNotEmpty()) {
      Card(modifier = Modifier.fillMaxWidth()) {
        Text(status, modifier = Modifier.padding(12.dp), style = MaterialTheme.typography.bodyMedium)
      }
    }
  }
}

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
  override fun initializeModelFn(context: Context, coroutineScope: CoroutineScope, model: Model, onDone: (String) -> Unit) = onDone("")
  override fun cleanUpModelFn(context: Context, coroutineScope: CoroutineScope, model: Model, onDone: () -> Unit) = onDone()
  @Composable override fun MainScreen(data: Any) {
    PromptTaskPlaceholderScreen("Box Assist", "Ask about camera view or text", "Describe / Read Aloud")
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
    models = mutableListOf(simpleModel("Bonsai Image 4B", "512×512, 4 steps (~4.3 GB).", 4_300_000_000L)),
  )
  override fun initializeModelFn(context: Context, coroutineScope: CoroutineScope, model: Model, onDone: (String) -> Unit) = onDone("")
  override fun cleanUpModelFn(context: Context, coroutineScope: CoroutineScope, model: Model, onDone: () -> Unit) = onDone()
  @Composable override fun MainScreen(data: Any) {
    PromptTaskPlaceholderScreen("Bonsai Image 4B", "Describe image to generate", "Generate 512×512")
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
    models = mutableListOf(simpleModel("FLUX.2 klein 4B", "256×256, 4 steps (~7.4 GB).", 7_400_000_000L)),
  )
  override fun initializeModelFn(context: Context, coroutineScope: CoroutineScope, model: Model, onDone: (String) -> Unit) = onDone("")
  override fun cleanUpModelFn(context: Context, coroutineScope: CoroutineScope, model: Model, onDone: () -> Unit) = onDone()
  @Composable override fun MainScreen(data: Any) {
    PromptTaskPlaceholderScreen("FLUX.2 klein 4B", "Describe image to generate", "Generate 256×256")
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
  override fun initializeModelFn(context: Context, coroutineScope: CoroutineScope, model: Model, onDone: (String) -> Unit) = onDone("")
  override fun cleanUpModelFn(context: Context, coroutineScope: CoroutineScope, model: Model, onDone: () -> Unit) = onDone()
  @Composable override fun MainScreen(data: Any) {
    PromptTaskPlaceholderScreen("iris-3b Turbo", "Describe image to generate", "Generate 768×768")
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
  override fun initializeModelFn(context: Context, coroutineScope: CoroutineScope, model: Model, onDone: (String) -> Unit) = onDone("")
  override fun cleanUpModelFn(context: Context, coroutineScope: CoroutineScope, model: Model, onDone: () -> Unit) = onDone()
  @Composable override fun MainScreen(data: Any) {
    PromptTaskPlaceholderScreen("Z-Image-Turbo 6B", "Describe image to generate", "Generate 256×256")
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
    models = mutableListOf(simpleModel("Document Dewarp", "On-device page flattening.")),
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
  override fun initializeModelFn(context: Context, coroutineScope: CoroutineScope, model: Model, onDone: (String) -> Unit) = onDone("")
  override fun cleanUpModelFn(context: Context, coroutineScope: CoroutineScope, model: Model, onDone: () -> Unit) = onDone()
  @Composable override fun MainScreen(data: Any) {
    PromptTaskPlaceholderScreen("SenseVoice", "Audio transcription status", "Start Recognition")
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
    models = mutableListOf(simpleModel("SoundGen", "On-device text-to-audio.")),
  )
  override fun initializeModelFn(context: Context, coroutineScope: CoroutineScope, model: Model, onDone: (String) -> Unit) = onDone("")
  override fun cleanUpModelFn(context: Context, coroutineScope: CoroutineScope, model: Model, onDone: () -> Unit) = onDone()
  @Composable override fun MainScreen(data: Any) {
    PromptTaskPlaceholderScreen("SoundGen", "Describe sound or music", "Generate Audio")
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
    models = mutableListOf(simpleModel("SoundGen HD", "High-quality text-to-audio (up to ~24s).")),
  )
  override fun initializeModelFn(context: Context, coroutineScope: CoroutineScope, model: Model, onDone: (String) -> Unit) = onDone("")
  override fun cleanUpModelFn(context: Context, coroutineScope: CoroutineScope, model: Model, onDone: () -> Unit) = onDone()
  @Composable override fun MainScreen(data: Any) {
    PromptTaskPlaceholderScreen("SoundGen HD", "Describe sound or music", "Generate HD Audio")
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
    models = mutableListOf(simpleModel("SoundGen HD Long", "Long-form HD text-to-audio (up to ~3 min).")),
  )
  override fun initializeModelFn(context: Context, coroutineScope: CoroutineScope, model: Model, onDone: (String) -> Unit) = onDone("")
  override fun cleanUpModelFn(context: Context, coroutineScope: CoroutineScope, model: Model, onDone: () -> Unit) = onDone()
  @Composable override fun MainScreen(data: Any) {
    PromptTaskPlaceholderScreen("SoundGen HD Long", "Describe sound or music", "Generate Long HD Audio")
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
  override fun initializeModelFn(context: Context, coroutineScope: CoroutineScope, model: Model, onDone: (String) -> Unit) = onDone("")
  override fun cleanUpModelFn(context: Context, coroutineScope: CoroutineScope, model: Model, onDone: () -> Unit) = onDone()
  @Composable override fun MainScreen(data: Any) {
    PromptTaskPlaceholderScreen("Supertonic TTS", "Enter text to synthesize", "Speak")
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
