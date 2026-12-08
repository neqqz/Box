package com.google.ai.edge.gallery.security

import android.content.Context
import android.os.Build
import android.security.advancedprotection.AdvancedProtectionManager
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object AdvancedProtection {
  private const val TAG = "BoxAdvancedProtection"

  fun isEnabled(context: Context): Boolean {
    if (Build.VERSION.SDK_INT < 36) return false
    return try {
      val manager = context.getSystemService(AdvancedProtectionManager::class.java)
      manager?.isAdvancedProtectionEnabled == true
    } catch (t: Throwable) {
      Log.w(TAG, "Could not read Advanced Protection state; treating as off", t)
      false
    }
  }
}

object McpSettings {
  private const val PREFS_NAME = "box_settings"
  private const val KEY_MCP_ENABLED = "mcp_enabled"
  private const val KEY_MCP_DISCLAIMER_SHOWN = "mcp_disclaimer_shown"

  private val _isEnabled = MutableStateFlow(false)
  val isEnabled: StateFlow<Boolean> = _isEnabled.asStateFlow()

  var disclaimerShown: Boolean = false

  fun init(context: Context) {
    val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    val advProtection = AdvancedProtection.isEnabled(context)
    _isEnabled.value = !advProtection && prefs.getBoolean(KEY_MCP_ENABLED, false)
    disclaimerShown = prefs.getBoolean(KEY_MCP_DISCLAIMER_SHOWN, false)
  }

  fun setEnabled(context: Context, enabled: Boolean) {
    context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
      .edit()
      .putBoolean(KEY_MCP_ENABLED, enabled)
      .apply()
    if (enabled && AdvancedProtection.isEnabled(context)) {
      SecurityAuditLog.log(context, "MCP_ENABLE_BLOCKED_BY_ADVANCED_PROTECTION")
      _isEnabled.value = false
      return
    }
    _isEnabled.value = enabled
    SecurityAuditLog.log(context, "MCP_${if (enabled) "ENABLED" else "DISABLED"}")
  }

  fun markDisclaimerShown(context: Context) {
    disclaimerShown = true
    context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
      .edit()
      .putBoolean(KEY_MCP_DISCLAIMER_SHOWN, true)
      .apply()
  }
}
