package com.google.ai.edge.gallery.ui.facerec

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Face
import androidx.compose.material.icons.rounded.AddAPhoto
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.google.ai.edge.gallery.customtasks.common.CustomTask
import com.google.ai.edge.gallery.data.BuiltInTaskId
import com.google.ai.edge.gallery.data.Category
import com.google.ai.edge.gallery.data.Model
import com.google.ai.edge.gallery.data.Task
import com.google.ai.edge.gallery.ui.common.LiveCameraView
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.facemesh.FaceMeshDetection
import com.google.mlkit.vision.facemesh.FaceMeshDetector
import com.google.mlkit.vision.facemesh.FaceMeshDetectorOptions
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class FaceTab {
  Photo,
  Live,
  Saved,
  Add,
}

@Composable
fun FaceRecScreen(viewModel: FaceRecViewModel = hiltViewModel()) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val uiState by viewModel.uiState.collectAsState()
  var ready by remember(viewModel) { mutableStateOf(false) }
  var failure by remember(viewModel) { mutableStateOf<String?>(null) }
  LaunchedEffect(viewModel) {
    try {
      viewModel.prepare(context.applicationContext)
      ready = true
    } catch (e: kotlinx.coroutines.CancellationException) {
      throw e
    } catch (e: Exception) {
      failure = e.message ?: "Could not load face recognition"
    }
  }
  if (!ready) {
    Text(failure ?: "Initializing the face model…", modifier = Modifier.padding(16.dp))
    return
  }
  val prefs = remember { context.getSharedPreferences("box_settings", Context.MODE_PRIVATE) }
  var showSettings by remember { mutableStateOf(false) }
  var strictness by remember { mutableFloatStateOf(prefs.getFloat("facerec_strictness", 0.55f)) }
  var frontCam by remember { mutableStateOf(prefs.getBoolean("facerec_front_camera", false)) }
  var showMatchPct by remember { mutableStateOf(prefs.getBoolean("facerec_show_match_pct", true)) }
  var showFaceMesh by remember { mutableStateOf(prefs.getBoolean("facerec_show_mesh", false)) }
  var faceToSave by remember { mutableStateOf<RecognizedFace?>(null) }
  var nameInput by remember { mutableStateOf("") }
  var confirmClear by remember { mutableStateOf(false) }
  var confirmClearInSettings by remember { mutableStateOf(false) }
  var idToDelete by remember { mutableStateOf<(() -> Unit)?>(null) }

  var tab by remember { mutableStateOf(FaceTab.Photo) }
  var resultTab by remember { mutableStateOf<FaceTab?>(null) }
  LaunchedEffect(strictness) { viewModel.setThreshold(strictness) }

  val imagePicker =
    rememberLauncherForActivityResult(contract = ActivityResultContracts.GetContent()) { uri ->
      if (uri != null) {
        scope.launch {
          resultTab = tab
          val src = ImageDecoder.createSource(context.contentResolver, uri)
          val bmp = ImageDecoder.decodeBitmap(src).copy(Bitmap.Config.ARGB_8888, false)
          viewModel.detectAndRecognize(context, bmp)
        }
      }
    }

  Column(
    modifier = Modifier.fillMaxSize().padding(16.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    Row(verticalAlignment = Alignment.CenterVertically) {
      TabRow(selectedTabIndex = tab.ordinal, modifier = Modifier.weight(1f)) {
        FaceTab.entries.forEach { page ->
          Tab(
            selected = page == tab,
            onClick = { tab = page },
            text = { Text(page.name, maxLines = 1) },
          )
        }
      }
      IconButton(onClick = { showSettings = true }) {
        Icon(Icons.Rounded.Settings, contentDescription = "Settings")
      }
    }

    when (tab) {
      FaceTab.Photo,
      FaceTab.Add -> {
        Button(onClick = { imagePicker.launch("image/*") }, enabled = !uiState.isProcessing) {
          Icon(Icons.Rounded.AddAPhoto, contentDescription = null)
          Text(
            if (resultTab == tab) "Choose a different photo" else "Choose photo",
            modifier = Modifier.padding(start = 8.dp),
          )
        }
      }
      FaceTab.Saved ->
        if (uiState.savedFaces.isNotEmpty()) {
          OutlinedButton(onClick = { confirmClear = true }) {
            Text("Clear all (${uiState.savedFaces.size})")
          }
        }
      FaceTab.Live ->
        if (!showSettings && (resultTab == FaceTab.Live || !uiState.isProcessing)) {
          LiveFacePreview(frontCam, showFaceMesh, viewModel) { resultTab = FaceTab.Live }
        }
    }

    if (showSettings) {
      AlertDialog(
        onDismissRequest = {
          confirmClearInSettings = false
          showSettings = false
        },
        title = { Text("Settings") },
        text = {
          Column(
            Modifier.verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            Text(
              "Match strictness: ${(strictness * 100).toInt()}%",
              style = MaterialTheme.typography.bodyMedium,
            )
            Slider(
              value = strictness.coerceIn(0.3f, 0.9f),
              onValueChange = {
                strictness = it
                prefs.edit().putFloat("facerec_strictness", it).apply()
              },
              valueRange = 0.3f..0.9f,
            )
            Text(
              "Higher = stricter (fewer false matches). 55% is the calibrated default.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text("Default to front camera", modifier = Modifier.weight(1f))
              Switch(
                checked = frontCam,
                onCheckedChange = {
                  frontCam = it
                  prefs.edit().putBoolean("facerec_front_camera", it).apply()
                },
              )
            }
            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text("Show match %", modifier = Modifier.weight(1f))
              Switch(
                checked = showMatchPct,
                onCheckedChange = {
                  showMatchPct = it
                  prefs.edit().putBoolean("facerec_show_match_pct", it).apply()
                },
              )
            }
            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
              ) {
                Text("Show face mesh (live)")
                Text(
                  "Overlays the 468-point mesh — slower per frame.",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
              Switch(
                checked = showFaceMesh,
                onCheckedChange = {
                  showFaceMesh = it
                  prefs.edit().putBoolean("facerec_show_mesh", it).apply()
                },
              )
            }
            HorizontalDivider()
            if (confirmClearInSettings) {
              Text(
                "Delete ALL saved faces? This can't be undone.",
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
              )
              Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(
                  onClick = {
                    viewModel.deleteAllFaces()
                    confirmClearInSettings = false
                  }
                ) {
                  Text("Delete all")
                }
                TextButton(onClick = { confirmClearInSettings = false }) { Text("Cancel") }
              }
            } else {
              TextButton(onClick = { confirmClearInSettings = true }) {
                Text("Delete all saved faces")
              }
            }
          }
        },
        confirmButton = {
          TextButton(
            onClick = {
              confirmClearInSettings = false
              showSettings = false
            }
          ) {
            Text("Done")
          }
        },
      )
    }

    if (uiState.isProcessing && tab != FaceTab.Live) {
      Text("Detecting faces…")
    }
    uiState.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }

    LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
      if (
        resultTab == tab && uiState.error == null && (tab == FaceTab.Live || !uiState.isProcessing)
      ) {
        items(uiState.recognizedFaces) { rec ->
          Card(modifier = Modifier.fillMaxWidth()) {
            Row(
              modifier = Modifier.fillMaxWidth().padding(12.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
              Image(
                bitmap = rec.alignedBitmap.asImageBitmap(),
                contentDescription = null,
                modifier = Modifier.size(56.dp),
              )
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  rec.name?.let { "Looks like $it" } ?: "New face",
                  fontWeight = FontWeight.SemiBold,
                )
                if (showMatchPct && uiState.savedFaces.isNotEmpty()) {
                  val percent = "%.0f%%".format(rec.similarity * 100)
                  Text(
                    if (rec.name == null) "closest $percent" else "$percent match",
                    style = MaterialTheme.typography.bodySmall,
                  )
                }
              }
              if (tab == FaceTab.Add)
                OutlinedButton(
                  onClick = {
                    nameInput = rec.name ?: ""
                    faceToSave = rec
                  }
                ) {
                  Text("Save")
                }
            }
          }
        }
      }

      if (
        tab == FaceTab.Photo && resultTab == tab && !uiState.isProcessing && uiState.error == null
      ) {
        item {
          Text(
            "${uiState.recognizedFaces.size} face(s)",
            style = MaterialTheme.typography.bodySmall,
          )
        }
      }
      if (tab != FaceTab.Saved) return@LazyColumn
      if (uiState.savedFaces.isEmpty()) {
        item {
          Text(
            "No saved faces yet.\nUse the Add tab to enroll someone.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      } else {
        item {
          Text(
            "Saved Faces",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
          )
        }
        items(uiState.savedFaces, key = { it.id }) { saved ->
          Card(modifier = Modifier.fillMaxWidth()) {
            Row(
              modifier = Modifier.fillMaxWidth().padding(12.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Text(saved.name, fontWeight = FontWeight.Medium)
              IconButton(onClick = { idToDelete = { viewModel.deleteFace(saved.id) } }) {
                Icon(Icons.Rounded.Delete, contentDescription = "Delete")
              }
            }
          }
        }
      }
    }
  }

  if (confirmClear) {
    ConfirmDelete("Delete ALL saved faces? This can't be undone.", { confirmClear = false }) {
      viewModel.deleteAllFaces()
    }
  }
  idToDelete?.let { delete ->
    ConfirmDelete("This removes all saved samples for this person.", { idToDelete = null }, delete)
  }

  faceToSave?.let { target ->
    AlertDialog(
      onDismissRequest = { faceToSave = null },
      title = { Text(target.name?.let { "Looks like $it" } ?: "New face") },
      text = {
        OutlinedTextField(
          value = nameInput,
          onValueChange = { nameInput = it },
          label = { Text("Enter a name") },
          singleLine = true,
        )
      },
      confirmButton = {
        Button(
          enabled = nameInput.isNotBlank(),
          onClick = {
            if (nameInput.isNotBlank()) {
              viewModel.saveFace(nameInput, target.alignedBitmap, target.embedding)
              faceToSave = null
            }
          },
        ) {
          Text("Save")
        }
      },
      dismissButton = { TextButton(onClick = { faceToSave = null }) { Text("Cancel") } },
    )
  }
}

@Composable
private fun LiveFacePreview(
  front: Boolean,
  showMesh: Boolean,
  viewModel: FaceRecViewModel,
  onFrame: () -> Unit,
) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  var granted by remember {
    mutableStateOf(
      ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
        PackageManager.PERMISSION_GRANTED
    )
  }
  val requestCamera =
    rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
  if (!granted) {
    Button(onClick = { requestCamera.launch(Manifest.permission.CAMERA) }) {
      Text("Grant Camera Permission")
    }
    return
  }
  var preview by remember { mutableStateOf<Bitmap?>(null) }
  val detector =
    remember(showMesh) {
      if (showMesh)
        FaceMeshDetection.getClient(
          FaceMeshDetectorOptions.Builder().setUseCase(FaceMeshDetectorOptions.FACE_MESH).build()
        )
      else null
    }
  DisposableEffect(detector) { onDispose { detector?.close() } }
  preview?.let { frame ->
    Image(
      bitmap = frame.asImageBitmap(),
      contentDescription = "Live Camera",
      modifier = Modifier.fillMaxWidth().height(220.dp),
      contentScale = ContentScale.Fit,
    )
  } ?: Text("Scanning…")
  LiveCameraView(
    renderPreview = false,
    cameraSelector =
      if (front) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA,
    onBitmap = { bitmap, proxy ->
      // Keep at most one frame in flight, including when leaving the tab.
      scope
        .launch {
          preview = if (detector == null) bitmap else drawMesh(bitmap, detector)
          onFrame()
          viewModel.detectAndRecognize(context, bitmap)
        }
        .invokeOnCompletion { proxy.close() }
    },
  )
}

// Keep the recognition input untouched and draw the mesh on the matching preview frame.
private suspend fun drawMesh(bitmap: Bitmap, detector: FaceMeshDetector): Bitmap =
  withContext(Dispatchers.IO) {
    val meshes =
      try {
        Tasks.await(detector.process(InputImage.fromBitmap(bitmap, 0)))
      } catch (_: java.util.concurrent.ExecutionException) {
        return@withContext bitmap
      }
    if (meshes.isEmpty()) return@withContext bitmap
    val output = bitmap.copy(Bitmap.Config.ARGB_8888, true)
    val canvas = android.graphics.Canvas(output)
    val paint =
      android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.CYAN
      }
    for (mesh in meshes) {
      for (point in mesh.allPoints) {
        canvas.drawCircle(point.position.x, point.position.y, 1.5f, paint)
      }
    }
    output
  }

@Composable
private fun ConfirmDelete(message: String, onDismiss: () -> Unit, onConfirm: () -> Unit) {
  AlertDialog(
    onDismissRequest = onDismiss,
    text = { Text(message) },
    confirmButton = {
      TextButton(
        onClick = {
          onConfirm()
          onDismiss()
        }
      ) {
        Text("Delete")
      }
    },
    dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
  )
}

class FaceRecTask @Inject constructor() : CustomTask {
  override val task: Task =
    Task(
      id = BuiltInTaskId.FACE_REC,
      label = "Face Recognition",
      category = Category.IMAGE_GEN,
      icon = Icons.Outlined.Face,
      description = "Save, name, and recognize faces — fully on-device and encrypted in Room.",
      shortDescription = "On-device face recognition",
      models =
        mutableListOf(
          Model(
            name = "MobileFaceNet (Bundled)",
            info = "Built-in 112×112 face embedding model.",
            sizeInBytes = 5_233_552L,
            downloadFileName = "mobilefacenet.tflite",
            localModelFilePathOverride = "facerec_models/mobilefacenet.tflite",
            showBenchmarkButton = false,
            showRunAgainButton = false,
          )
        ),
    )

  override fun initializeModelFn(
    context: Context,
    coroutineScope: CoroutineScope,
    model: Model,
    onDone: (String) -> Unit,
  ) {
    model.instance = "bundled"
    onDone("")
  }

  override fun cleanUpModelFn(
    context: Context,
    coroutineScope: CoroutineScope,
    model: Model,
    onDone: () -> Unit,
  ) {
    onDone()
  }

  @Composable
  override fun MainScreen(data: Any) {
    FaceRecScreen()
  }
}

@Module
@InstallIn(SingletonComponent::class)
internal object FaceRecTaskModule {
  @Provides @IntoSet fun provideTask(): CustomTask = FaceRecTask()
}
