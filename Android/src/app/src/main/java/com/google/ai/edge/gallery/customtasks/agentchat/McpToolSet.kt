package com.google.ai.edge.gallery.customtasks.agentchat

import android.content.Context
import com.google.ai.edge.gallery.common.AgentAction
import com.google.ai.edge.litertlm.Tool
import com.google.ai.edge.litertlm.ToolParam
import com.google.ai.edge.litertlm.ToolSet
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.runBlocking

class McpToolSet : ToolSet {
  lateinit var context: Context
  lateinit var mcpManagerViewModel: McpManagerViewModel
  lateinit var taskId: String

  private val _actionChannel = Channel<AgentAction>(Channel.UNLIMITED)
  val actionChannel: ReceiveChannel<AgentAction> = _actionChannel

  fun sendAgentAction(action: AgentAction) {
    runBlocking { _actionChannel.send(action) }
  }

  @Tool(description = "Run a MCP tool")
  fun runMcpTool(
    @ToolParam(description = "The name of the tool to run.") toolName: String,
    @ToolParam(description = "The parameters passed to tool as input") input: String,
  ): Map<String, String> {
    return runBlocking(Dispatchers.IO) {
      mcpManagerViewModel.callTool(toolName, input)
    }
  }
}
