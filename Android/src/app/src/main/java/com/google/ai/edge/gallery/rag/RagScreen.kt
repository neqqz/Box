package com.google.ai.edge.gallery.rag

import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.ai.edge.gallery.customtasks.common.CustomTask
import com.google.ai.edge.gallery.customtasks.common.CustomTaskData
import com.google.ai.edge.gallery.data.BuiltInTaskId
import com.google.ai.edge.gallery.data.Category
import com.google.ai.edge.gallery.data.Model
import com.google.ai.edge.gallery.data.Task
import com.google.ai.edge.gallery.data.local.entities.RagDocumentEntity
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class RagUiState(
  val isIndexing: Boolean = false,
  val indexProgress: String = "",
  val isSearching: Boolean = false,
  val results: List<RagSearchResult> = emptyList(),
  val error: String? = null,
)

@dagger.hilt.android.lifecycle.HiltViewModel
class RagViewModel @Inject constructor(
  private val ragRepository: RagRepository,
) : ViewModel() {
  val documents: StateFlow<List<RagDocumentEntity>> =
    ragRepository.observeDocuments().stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

  private val _uiState = MutableStateFlow(RagUiState())
  val uiState: StateFlow<RagUiState> = _uiState.asStateFlow()

  fun importDocument(uri: android.net.Uri) {
    viewModelScope.launch {
      _uiState.update { it.copy(isIndexing = true, indexProgress = "Reading PDF…", error = null) }
      try {
        ragRepository.indexDocument(uri) { msg ->
          _uiState.update { it.copy(indexProgress = msg) }
        }
        _uiState.update { it.copy(isIndexing = false, indexProgress = "Done") }
      } catch (e: Exception) {
        _uiState.update {
          it.copy(isIndexing = false, indexProgress = "", error = "Import failed: ${e.message}")
        }
      }
    }
  }

  fun deleteDocument(id: String) {
    viewModelScope.launch { ragRepository.deleteDocument(id) }
  }

  fun search(query: String) {
    if (query.isBlank()) return
    viewModelScope.launch {
      _uiState.update { it.copy(isSearching = true, error = null) }
      try {
        val hits = ragRepository.retrieveContext(query)
        _uiState.update { it.copy(isSearching = false, results = hits) }
      } catch (e: Exception) {
        _uiState.update { it.copy(isSearching = false, error = e.message) }
      }
    }
  }
}

@Composable
fun RagScreen(viewModel: RagViewModel = hiltViewModel()) {
  val docs by viewModel.documents.collectAsState()
  val uiState by viewModel.uiState.collectAsState()
  val dateFormat = remember(java.util.Locale.getDefault()) {
    java.text.SimpleDateFormat("MMM d, yyyy", java.util.Locale.getDefault())
  }
  var query by remember { mutableStateOf("") }

  val pickerLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.OpenDocument()
  ) { uri ->
    if (uri != null) viewModel.importDocument(uri)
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
      Text("All Documents", style = MaterialTheme.typography.titleMedium)
      if (!uiState.isIndexing) {
        FloatingActionButton(
          onClick = { pickerLauncher.launch(arrayOf("application/pdf", "text/*")) },
        ) {
          Icon(Icons.Rounded.Add, contentDescription = "Add PDF")
        }
      }
    }

    if (uiState.isIndexing) {
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        CircularProgressIndicator(modifier = Modifier.padding(2.dp), strokeWidth = 2.dp)
        Text(uiState.indexProgress.ifBlank { "Reading PDF…" }, style = MaterialTheme.typography.bodySmall)
      }
    }

    uiState.error?.let { err ->
      Text(err, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
    }

    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      OutlinedTextField(
        value = query,
        onValueChange = { query = it },
        modifier = Modifier.weight(1f),
        placeholder = { Text("Ask a question…") },
        singleLine = true,
      )
      IconButton(onClick = { viewModel.search(query) }, enabled = !uiState.isSearching && query.isNotBlank() && docs.isNotEmpty()) {
        Icon(Icons.Rounded.Search, contentDescription = "Search")
      }
    }

    var pendingDelete by remember { mutableStateOf<Pair<String, String>?>(null) }
    pendingDelete?.let { (id, title) ->
      androidx.compose.material3.AlertDialog(
        onDismissRequest = { pendingDelete = null },
        title = { Text("Delete document?") },
        text = { Text("\"$title\" and all its indexed chunks will be removed.") },
        confirmButton = {
          androidx.compose.material3.TextButton(
            onClick = {
              viewModel.deleteDocument(id)
              pendingDelete = null
            }
          ) {
            Text("Delete")
          }
        },
        dismissButton = {
          androidx.compose.material3.TextButton(onClick = { pendingDelete = null }) { Text("Cancel") }
        },
      )
    }

    LazyColumn(
      modifier = Modifier.weight(1f),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      if (docs.isEmpty() && uiState.results.isEmpty()) {
        item {
          Column(
            modifier = Modifier.fillParentMaxWidth().padding(vertical = 48.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
          ) {
            Text(
              "No documents yet",
              style = MaterialTheme.typography.titleMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            Text(
              "Tap + to import a PDF and ask questions about it",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
              textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
          }
        }
      }
      if (uiState.results.isNotEmpty()) {
        item {
          Text("Top Matching Context Chunks", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        }
        items(uiState.results) { hit ->
          Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(12.dp)) {
              Text(
                String.format(java.util.Locale.US, "%.0f%%", hit.score * 100f),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
              )
              Spacer(Modifier.height(4.dp))
              Text(hit.chunk.text, style = MaterialTheme.typography.bodyMedium)
            }
          }
        }
      }

      items(docs, key = { it.id }) { doc ->
        Card(modifier = Modifier.fillMaxWidth()) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text(doc.title, fontWeight = FontWeight.SemiBold)
              Text(
                "${dateFormat.format(java.util.Date(doc.createdAt))} · ${doc.chunkCount} chunks",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            IconButton(onClick = { pendingDelete = doc.id to doc.title }) {
              Icon(Icons.Rounded.Delete, contentDescription = "Delete")
            }
          }
        }
      }
    }
  }
}

class RagTask @Inject constructor(private val embeddings: EmbeddingModel) : CustomTask {
  override val task: Task = Task(
    id = BuiltInTaskId.RAG,
    label = "Document Q&A",
    category = Category.LLM,
    icon = Icons.Outlined.Description,
    description = "Import PDFs and ask questions about them. Documents are embedded locally using MiniLM.",
    shortDescription = "Ask questions about PDFs",
    models = mutableListOf(
      Model(
        name = "all-MiniLM-L6-v2 (Bundled)",
        info = "Built-in on-device sentence embedding model for PDF & text Q&A.",
        sizeInBytes = 22_794_752L,
        downloadFileName = "all-MiniLM-L6-v2.tflite",
        localModelFilePathOverride = "embedding/all-MiniLM-L6-v2.tflite",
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
    try {
      embeddings.prepare()
      model.instance = embeddings
    } catch (e: Exception) {
      onDone(e.message ?: "Could not load the embedding model")
      return
    }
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
    RagScreen()
  }
}

@Module
@InstallIn(SingletonComponent::class)
internal object RagTaskModule {
  @Provides
  @IntoSet
  fun provideTask(task: RagTask): CustomTask = task
}
