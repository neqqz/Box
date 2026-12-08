package com.google.ai.edge.gallery

import android.os.Bundle

object NoOpAnalytics {
  fun logEvent(@Suppress("UNUSED_PARAMETER") name: String, @Suppress("UNUSED_PARAMETER") params: Bundle?) {}
}

val firebaseAnalytics: NoOpAnalytics? = null

enum class GalleryEvent(val id: String) {
  CAPABILITY_SELECT("capability_select"),
  MODEL_DOWNLOAD("model_download"),
  GENERATE_ACTION("generate_action"),
  BUTTON_CLICKED("button_clicked"),
  GENERATE_BUTTON_CLICKED("generate_button_clicked"),
  GENERATE_STOP_BUTTON_CLICKED("generate_stop_button_clicked"),
  CAPABILITY_CLICKED("capability_clicked"),
  DEEP_LINK_OPENED("deep_link_opened"),
  MODEL_DOWNLOAD_STARTED("model_download_started"),
  MODEL_DOWNLOAD_SUCCEEDED("model_download_succeeded"),
  MODEL_DOWNLOAD_FAILED("model_download_failed"),
  SKILL_ADDED("skill_added"),
  BENCHMARK_STARTED("benchmark_started"),
  BENCHMARK_COMPLETED("benchmark_completed"),
  LINK_CLICKED("link_clicked"),
}
