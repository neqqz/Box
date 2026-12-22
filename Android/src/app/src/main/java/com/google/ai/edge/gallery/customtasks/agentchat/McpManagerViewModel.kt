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
import io.modelcontextprotocol.kotlin.sdk.Implementation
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

  fun setToolEnabled(serverUrl: String, toolName: String, enabled: Boolean) {
    viewModelScope.launch(Dispatchers.IO) {
      mcpServersDataStore.updateData { current ->
        val updated = current.mcpServerList.map { s ->
          if (s.url == serverUrl) {
            val tools = s.toolsList.map { t ->
              if (t.name == toolName) t.toBuilder().setEnabled(enabled).build() else t
            }
            s.toBuilder().clearTools().addAllTools(tools).build()
          } else s
        }
        McpServers.newBuilder().addAllMcpServer(updated).build()
      }
      loadServers()
    }
  }

  fun setToolAlwaysAllow(serverUrl: String, toolName: String, alwaysAllow: Boolean) {
    viewModelScope.launch(Dispatchers.IO) {
      mcpServersDataStore.updateData { current ->
        val updated = current.mcpServerList.map { s ->
          if (s.url == serverUrl) {
            val tools = s.toolsList.map { t ->
              if (t.name == toolName) t.toBuilder().setAlwaysAllow(alwaysAllow).build() else t
            }
            s.toBuilder().clearTools().addAllTools(tools).build()
          } else s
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

  /**
   * Returns all enabled tools from enabled servers. When multiple servers expose a tool with the
   * same name, disambiguates each as `name@xxxxxxxx` using the first 4 bytes of SHA-256(serverUrl)
   * so the raw URL is never exposed to the model (APK 3.5.8 #213).
   */
  fun getExposedTools(): List<Pair<String, Pair<McpServerUiModel, McpTool>>> {
    val enabledPairs = _uiState.value.mcpServers
      .filter { it.server.enabled }
      .flatMap { model ->
        model.server.toolsList
          .filter { it.enabled }
          .map { tool -> model to tool }
      }
    val counts = enabledPairs.groupingBy { it.second.name }.eachCount()
    val md = java.security.MessageDigest.getInstance("SHA-256")
    return enabledPairs.map { pair ->
      val name = pair.second.name
      val exposed = if ((counts[name] ?: 0) > 1) {
        val hashPrefix = md.digest(pair.first.server.url.toByteArray(Charsets.UTF_8))
          .take(4)
          .joinToString("") { String.format("%02x", it) }
        "$name@$hashPrefix"
      } else {
        name
      }
      exposed to pair
    }
  }

  fun findTool(exposedName: String): Pair<McpServerUiModel, McpTool>? {
    val matches = getExposedTools().filter { it.first == exposedName }
    return if (matches.size == 1) matches[0].second else null
  }

  suspend fun callTool(toolName: String, inputJson: String): Map<String, String> {
    if (!McpSettings.isEnabled.value) {
      return mapOf("error" to "MCP is disabled")
    }
    val target = findTool(toolName)
      ?: return mapOf("error" to "MCP tool '$toolName' not found or disabled")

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
      val res = client.callTool(name = target.second.name, arguments = args)
      client.close()
      httpClient.close()
      mapOf("result" to (res?.content?.joinToString("\n") { it.toString() } ?: ""))
    } catch (e: Exception) {
      mapOf("error" to (e.message ?: "MCP tool call failed"))
    }
  }
}
