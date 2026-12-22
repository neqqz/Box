package com.google.ai.edge.gallery.ui.facerec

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Face
import androidx.compose.material.icons.rounded.AddAPhoto
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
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
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.google.ai.edge.gallery.customtasks.common.CustomTask
import com.google.ai.edge.gallery.data.BuiltInTaskId
import com.google.ai.edge.gallery.data.Category
import com.google.ai.edge.gallery.data.Model
import com.google.ai.edge.gallery.data.Task
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

@Composable
fun FaceRecScreen(viewModel: FaceRecViewModel = hiltViewModel()) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val uiState by viewModel.uiState.collectAsState()
  var faceToSave by remember { mutableStateOf<RecognizedFace?>(null) }
  var nameInput by remember { mutableStateOf("") }
  var confirmClear by remember { mutableStateOf(false) }
  var idToDelete by remember { mutableStateOf<(() -> Unit)?>(null) }

  val imagePicker = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.GetContent()
  ) { uri ->
    if (uri != null) {
      scope.launch {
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
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Button(onClick = { imagePicker.launch("image/*") }, enabled = !uiState.isProcessing) {
        Icon(Icons.Rounded.AddAPhoto, contentDescription = null)
        Text(" Choose photo")
      }
      if (uiState.savedFaces.isNotEmpty()) {
        OutlinedButton(onClick = { confirmClear = true }) {
          Text("Clear all (${uiState.savedFaces.size})")
        }
      }
    }

    if (uiState.isProcessing) {
      CircularProgressIndicator()
    }
    uiState.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }

    LazyColumn(
      modifier = Modifier.weight(1f),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      if (uiState.recognizedFaces.isNotEmpty()) {
        item {
          Text("Detected Faces", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        }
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
                Text(rec.name ?: "Unknown", fontWeight = FontWeight.SemiBold)
                Text("Similarity: ${"%.2f".format(rec.similarity)}", style = MaterialTheme.typography.bodySmall)
              }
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

      if (uiState.savedFaces.isEmpty()) {
        item { Text("No saved faces yet.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
      } else {
        item {
          Text("Saved Faces", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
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
      title = { Text("Save Face") },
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
          onClick = {
            if (nameInput.isNotBlank()) {
              viewModel.saveFace(nameInput, target.alignedBitmap, target.embedding)
              faceToSave = null
            }
          }
        ) { Text("Save") }
      },
      dismissButton = {
        TextButton(onClick = { faceToSave = null }) { Text("Cancel") }
      },
    )
  }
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
  override val task: Task = Task(
    id = BuiltInTaskId.FACE_REC,
    label = "Face Recognition",
    category = Category.IMAGE_GEN,
    icon = Icons.Outlined.Face,
    description = "Save, name, and recognize faces — fully on-device and encrypted in Room.",
    shortDescription = "On-device face recognition",
    models = mutableListOf(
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
  @Provides
  @IntoSet
  fun provideTask(): CustomTask = FaceRecTask()
}
