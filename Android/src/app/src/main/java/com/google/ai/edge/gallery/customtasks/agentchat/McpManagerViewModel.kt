package com.google.ai.edge.gallery.customtasks.agentchat

import androidx.datastore.core.DataStore
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.ai.edge.gallery.data.DataStoreRepository
import com.google.ai.edge.gallery.proto.McpAuth
import com.google.ai.edge.gallery.proto.McpServer
import com.google.ai.edge.gallery.proto.McpServers
import com.google.ai.edge.gallery.proto.McpTool
import com.google.ai.edge.gallery.security.McpSettings
import dagger.hilt.android.lifecycle.HiltViewModel
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.serialization.kotlinx.json.json
import io.modelcontextprotocol.kotlin.sdk.client.Client
import io.modelcontextprotocol.kotlin.sdk.client.SseClientTransport
import io.modelcontextprotocol.kotlin.sdk.types.Implementation
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

data class McpServerUiModel(
  val server: McpServer,
  val auth: McpAuth = McpAuth.getDefaultInstance(),
)

data class McpManagerUiState(
  val mcpServers: List<McpServerUiModel> = emptyList(),
  val loadingMcpServer: Boolean = false,
  val error: String? = null,
)

@HiltViewModel
class McpManagerViewModel @Inject constructor(
  private val mcpServersDataStore: DataStore<McpServers>,
  private val dataStoreRepository: DataStoreRepository,
) : ViewModel() {

  private val _uiState = MutableStateFlow(McpManagerUiState())
  val uiState: StateFlow<McpManagerUiState> = _uiState.asStateFlow()

  init {
    loadServers()
  }

  private fun loadServers() {
    viewModelScope.launch(Dispatchers.IO) {
      val servers = mcpServersDataStore.data.first().mcpServerList
      val uiModels = servers.map { server ->
        val auth = dataStoreRepository.readMcpAuth(server.url) ?: McpAuth.getDefaultInstance()
        McpServerUiModel(server = server, auth = auth)
      }
      _uiState.update { it.copy(mcpServers = uiModels) }
    }
  }

  fun addServer(
    url: String,
    authCase: McpAuth.AuthMethodCase = McpAuth.AuthMethodCase.NONE,
    headerName: String = "",
    headerValue: String = "",
  ) {
    if (!McpSettings.isEnabled.value) {
      _uiState.update {
        it.copy(error = "MCP is disabled. Enable it in Settings to add a server.")
      }
      return
    }
    _uiState.update { it.copy(loadingMcpServer = true, error = null) }
    viewModelScope.launch(Dispatchers.IO) {
      try {
        val authBuilder = McpAuth.newBuilder()
        when (authCase) {
          McpAuth.AuthMethodCase.REQUEST_HEADER -> {
            authBuilder.requestHeader =
              com.google.ai.edge.gallery.proto.McpRequestHeaderAuth.newBuilder()
                .setHeaderName(headerName)
                .setHeaderValue(headerValue)
                .build()
          }
          else -> authBuilder.none = true
        }
        val auth = authBuilder.build()

        val httpClient = HttpClient(OkHttp) {
          install(ContentNegotiation) {
            json(Json { ignoreUnknownKeys = true })
          }
        }
        val client = Client(Implementation(name = "Box", version = "3.5.8"))
        val transport = SseClientTransport(client = httpClient, urlString = url)
        client.connect(transport)
        val toolsResult = client.listTools()
        val protoTools = toolsResult?.tools?.map { tool ->
          McpTool.newBuilder()
            .setName(tool.name)
            .setDescription(tool.description ?: "")
            .setInputSchema(tool.inputSchema.toString())
            .setEnabled(true)
            .setAlwaysAllow(false)
            .build()
        } ?: emptyList()
        client.close()
        httpClient.close()

        val newServer = McpServer.newBuilder()
          .setUrl(url)
          .setName(url)
          .setEnabled(true)
          .addAllTools(protoTools)
          .build()

        dataStoreRepository.saveMcpAuth(url, auth)
        mcpServersDataStore.updateData { current ->
          val filtered = current.mcpServerList.filterNot { it.url == url }
          McpServers.newBuilder().addAllMcpServer(filtered + newServer).build()
        }
        loadServers()
        _uiState.update { it.copy(loadingMcpServer = false) }
      } catch (e: Exception) {
        _uiState.update {
          it.copy(loadingMcpServer = false, error = e.message ?: "Failed to connect to MCP server")
        }
      }
    }
  }

  fun clearError() {
    _uiState.update { it.copy(loadingMcpServer = false, error = null) }
  }

  fun setServerEnabled(url: String, enabled: Boolean) {
    viewModelScope.launch(Dispatchers.IO) {
      mcpServersDataStore.updateData { current ->
        val updated = current.mcpServerList.map { s ->
          if (s.url == url) s.toBuilder().setEnabled(enabled).build() else s
        }
        McpServers.newBuilder().addAllMcpServer(updated).build()
      }
      loadServers()
    }
  }

  fun removeServer(url: String) {
    viewModelScope.launch(Dispatchers.IO) {
      dataStoreRepository.deleteMcpAuth(url)
      mcpServersDataStore.updateData { current ->
        val updated = current.mcpServerList.filterNot { it.url == url }
        McpServers.newBuilder().addAllMcpServer(updated).build()
      }
      loadServers()
    }
  }

  suspend fun callTool(toolName: String, inputJson: String): Map<String, String> {
    if (!McpSettings.isEnabled.value) {
      return mapOf("error" to "MCP is disabled")
    }
    val target = _uiState.value.mcpServers
      .filter { it.server.enabled }
      .firstNotNullOfOrNull { model ->
        val tool = model.server.toolsList.find { it.enabled && it.name == toolName }
        if (tool != null) model to tool else null
      } ?: return mapOf("error" to "MCP tool '$toolName' not found or disabled")

    return try {
      val httpClient = HttpClient(OkHttp) {
        install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true }) }
      }
      val client = Client(Implementation(name = "Box", version = "3.5.8"))
      val transport = SseClientTransport(client = httpClient, urlString = target.first.server.url)
      client.connect(transport)
      val args = try {
        Json.parseToJsonElement(inputJson).jsonObject
      } catch (_: Exception) {
        JsonObject(emptyMap())
      }
      val res = client.callTool(name = toolName, arguments = args)
      client.close()
      httpClient.close()
      mapOf("result" to (res?.content?.joinToString("\n") { it.toString() } ?: ""))
    } catch (e: Exception) {
      mapOf("error" to (e.message ?: "MCP tool call failed"))
    }
  }
}
