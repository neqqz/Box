package com.google.ai.edge.gallery.customtasks.agentchat

import androidx.compose.material3.TextButton
import androidx.compose.material3.AlertDialog
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.google.ai.edge.gallery.proto.McpAuth
import com.google.ai.edge.gallery.security.McpSettings

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun McpManagerBottomSheet(
  mcpManagerViewModel: McpManagerViewModel,
  onDismiss: () -> Unit,
) {
  val context = LocalContext.current
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  val uiState by mcpManagerViewModel.uiState.collectAsState()
  val mcpEnabled by McpSettings.isEnabled.collectAsState()
  var pendingMcp by remember { mutableStateOf<Boolean?>(null) }
  pendingMcp?.let { target ->
    McpConfirmDialog(
      enable = target,
      onDismiss = { pendingMcp = null },
      onConfirm = {
        McpSettings.setEnabled(context, target)
        pendingMcp = null
      },
    )
  }

  var serverUrl by remember { mutableStateOf("") }
  var bearerToken by remember { mutableStateOf("") }

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text(
            "MCP Servers",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
          )
          Text(
            if (mcpEnabled) "Model Context Protocol tools enabled"
            else "Enable MCP below to connect external tool servers",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        Switch(
          checked = mcpEnabled,
          onCheckedChange = { pendingMcp = it },
        )
      }

      OutlinedTextField(
        value = serverUrl,
        onValueChange = {
          serverUrl = it
          if (uiState.error != null) mcpManagerViewModel.clearError()
        },
        modifier = Modifier.fillMaxWidth(),
        label = { Text("Server SSE URL") },
        placeholder = { Text("https://example.com/sse") },
        singleLine = true,
      )

      OutlinedTextField(
        value = bearerToken,
        onValueChange = { bearerToken = it },
        modifier = Modifier.fillMaxWidth(),
        label = { Text("Authorization header (optional)") },
        placeholder = { Text("Bearer <token>") },
        singleLine = true,
      )

      if (uiState.error != null) {
        Text(
          uiState.error!!,
          color = MaterialTheme.colorScheme.error,
          style = MaterialTheme.typography.bodySmall,
        )
      }

      Button(
        onClick = {
          val trimmedUrl = serverUrl.trim()
          if (trimmedUrl.isNotEmpty()) {
            val trimmedAuth = bearerToken.trim()
            if (trimmedAuth.isNotEmpty()) {
              mcpManagerViewModel.addServer(
                url = trimmedUrl,
                authCase = McpAuth.AuthMethodCase.REQUEST_HEADER,
                headerName = "Authorization",
                headerValue = trimmedAuth,
              )
            } else {
              mcpManagerViewModel.addServer(url = trimmedUrl)
            }
            serverUrl = ""
            bearerToken = ""
          }
        },
        enabled = serverUrl.isNotBlank() && !uiState.loadingMcpServer,
        modifier = Modifier.fillMaxWidth(),
      ) {
        if (uiState.loadingMcpServer) {
          CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
        } else {
          Text("Add MCP Server")
        }
      }

      if (uiState.mcpServers.isNotEmpty()) {
        LazyColumn(
          modifier = Modifier.fillMaxWidth().height(220.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          items(uiState.mcpServers, key = { it.server.url }) { item ->
            Card(modifier = Modifier.fillMaxWidth()) {
              Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                  Column(modifier = Modifier.weight(1f)) {
                    Text(
                      item.server.name.ifEmpty { item.server.url },
                      style = MaterialTheme.typography.bodyMedium,
                      fontWeight = FontWeight.Medium,
                    )
                    Text(
                      "${item.server.toolsCount} tools",
                      style = MaterialTheme.typography.labelSmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                  }
                  Switch(
                    checked = item.server.enabled,
                    onCheckedChange = { enabled ->
                      mcpManagerViewModel.setServerEnabled(item.server.url, enabled)
                    },
                  )
                  IconButton(
                    onClick = { mcpManagerViewModel.removeServer(item.server.url) },
                  ) {
                    Icon(
                      Icons.Rounded.Delete,
                      contentDescription = "Remove MCP server",
                    )
                  }
                }
                item.server.toolsList.forEach { tool ->
                  Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp, start = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                  ) {
                    Column(modifier = Modifier.weight(1f)) {
                      Text(tool.name, style = MaterialTheme.typography.bodySmall)
                      if (tool.alwaysAllow) {
                        Text(
                          "Always allowed",
                          style = MaterialTheme.typography.labelSmall,
                          color = MaterialTheme.colorScheme.primary,
                        )
                      }
                    }
                    if (tool.alwaysAllow) {
                      TextButton(
                        onClick = {
                          mcpManagerViewModel.setToolAlwaysAllow(item.server.url, tool.name, false)
                        }
                      ) {
                        Text("Revoke")
                      }
                    }
                    Switch(
                      checked = tool.enabled,
                      onCheckedChange = { enabled ->
                        mcpManagerViewModel.setToolEnabled(item.server.url, tool.name, enabled)
                      },
                    )
                  }
                }
              }
            }
          }
        }
      }

      Spacer(modifier = Modifier.height(12.dp))
    }
  }
}

@Composable
internal fun McpConfirmDialog(enable: Boolean, onDismiss: () -> Unit, onConfirm: () -> Unit) {
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(if (enable) "Enable MCP?" else "Disable MCP?") },
    text =
      if (enable) {
        {
          Text(
            "MCP lets the model use external tools provided by servers you configure. Box will make network calls to those servers when the model invokes a tool. Only add MCP servers you trust. You can disable this at any time."
          )
        }
      } else null,
    confirmButton = { TextButton(onClick = onConfirm) { Text(if (enable) "Enable" else "Disable") } },
    dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
  )
}
