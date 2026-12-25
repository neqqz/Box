package com.google.ai.edge.gallery.engine

import android.content.Context
import android.graphics.Bitmap
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.imagedescription.ImageDescriber
import com.google.mlkit.genai.imagedescription.ImageDescriberOptions
import com.google.mlkit.genai.imagedescription.ImageDescription
import com.google.mlkit.genai.imagedescription.ImageDescriptionRequest
import com.google.mlkit.genai.proofreading.Proofreader
import com.google.mlkit.genai.proofreading.ProofreaderOptions
import com.google.mlkit.genai.proofreading.Proofreading
import com.google.mlkit.genai.proofreading.ProofreadingRequest
import com.google.mlkit.genai.rewriting.Rewriter
import com.google.mlkit.genai.rewriting.RewriterOptions
import com.google.mlkit.genai.rewriting.Rewriting
import com.google.mlkit.genai.rewriting.RewritingRequest
import com.google.mlkit.genai.summarization.Summarization
import com.google.mlkit.genai.summarization.SummarizationRequest
import com.google.mlkit.genai.summarization.Summarizer
import com.google.mlkit.genai.summarization.SummarizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Dedicated ML Kit GenAI clients (as in APK 3.5.8). All calls return user-facing text. */
object NanoGenAi {
  private const val UNAVAILABLE = "Gemini Nano is unavailable on this device (requires AICore support)."

  private suspend fun guarded(block: () -> String): String =
    withContext(Dispatchers.IO) {
      try {
        block()
      } catch (t: Throwable) {
        "Unavailable: ${t.message ?: t::class.simpleName}"
      }
    }

  /** Maps a feature status to a message, or null when the feature can run. */
  private fun statusMessage(status: Int): String? =
    when (status) {
      FeatureStatus.AVAILABLE -> null
      FeatureStatus.DOWNLOADABLE -> "Model is downloadable via AICore (Wi-Fi + charging required)."
      FeatureStatus.DOWNLOADING -> "AICore is currently downloading the model…"
      else -> UNAVAILABLE
    }

  suspend fun summarize(context: Context, text: String): String = guarded {
    val client: Summarizer =
      Summarization.getClient(
        SummarizerOptions.builder(context)
          .setInputType(SummarizerOptions.InputType.ARTICLE)
          .setOutputType(SummarizerOptions.OutputType.THREE_BULLETS)
          .setLanguage(SummarizerOptions.Language.ENGLISH)
          .build()
      )
    try {
      statusMessage(client.checkFeatureStatus().get())
        ?: client.runInference(SummarizationRequest.builder(text).build()).get().summary
    } finally {
      client.close()
    }
  }

  suspend fun proofread(context: Context, text: String): String = guarded {
    val client: Proofreader =
      Proofreading.getClient(
        ProofreaderOptions.builder(context)
          .setInputType(ProofreaderOptions.InputType.KEYBOARD)
          .setLanguage(ProofreaderOptions.Language.ENGLISH)
          .build()
      )
    try {
      statusMessage(client.checkFeatureStatus().get())
        ?: (client.runInference(ProofreadingRequest.builder(text).build()).get().results
          .firstOrNull()?.text ?: "(no suggestions)")
    } finally {
      client.close()
    }
  }

  suspend fun rewrite(context: Context, text: String, tone: String): String = guarded {
    val outputType =
      when (tone) {
        "Elaborate" -> RewriterOptions.OutputType.ELABORATE
        "Shorten" -> RewriterOptions.OutputType.SHORTEN
        "Professional" -> RewriterOptions.OutputType.PROFESSIONAL
        "Friendly" -> RewriterOptions.OutputType.FRIENDLY
        "Emojify" -> RewriterOptions.OutputType.EMOJIFY
        "Concise" -> RewriterOptions.OutputType.SHORTEN
        else -> RewriterOptions.OutputType.REPHRASE
      }
    val client: Rewriter =
      Rewriting.getClient(
        RewriterOptions.builder(context)
          .setOutputType(outputType)
          .setLanguage(RewriterOptions.Language.ENGLISH)
          .build()
      )
    try {
      statusMessage(client.checkFeatureStatus().get())
        ?: (client.runInference(RewritingRequest.builder(text).build()).get().results
          .firstOrNull()?.text ?: "(no result)")
    } finally {
      client.close()
    }
  }

  suspend fun describeImage(context: Context, bitmap: Bitmap): String = guarded {
    val client: ImageDescriber =
      ImageDescription.getClient(ImageDescriberOptions.builder(context).build())
    try {
      statusMessage(client.checkFeatureStatus().get())
        ?: client.runInference(ImageDescriptionRequest.builder(bitmap).build()).get().description
    } finally {
      client.close()
    }
  }
}
