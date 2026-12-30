package com.google.ai.edge.gallery.engine

import android.content.Context
import android.graphics.Bitmap
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.imagedescription.ImageDescriber
import com.google.mlkit.genai.imagedescription.ImageDescriberOptions
import com.google.mlkit.genai.imagedescription.ImageDescription
import com.google.mlkit.genai.imagedescription.ImageDescriptionRequest
import com.google.mlkit.genai.prompt.Generation
import com.google.mlkit.genai.prompt.ImagePart
import com.google.mlkit.genai.prompt.TextPart
import com.google.mlkit.genai.prompt.generateContentRequest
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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** One session per Nano Hub screen. Serialize warmup, inference and release. */
class NanoGenAi(private val context: Context) {
  private val gate = Mutex()
  private var closed = false
  private val prompt = lazy { Generation.getClient() }
  private var summarizer: Summarizer? = null
  private var proofreader: Proofreader? = null
  private var describer: ImageDescriber? = null
  private var rewriter: Rewriter? = null
  private var rewriteType: Int? = null

  suspend fun close() =
    withContext(NonCancellable + Dispatchers.IO) {
      gate.withLock {
        if (!closed) {
          closed = true
          if (prompt.isInitialized()) prompt.value.close()
          summarizer?.close()
          proofreader?.close()
          describer?.close()
          rewriter?.close()
        }
      }
    }

  private suspend fun guarded(block: suspend () -> String): String =
    withContext(Dispatchers.IO) {
      gate.withLock {
        check(!closed)
        try {
          block()
        } catch (e: CancellationException) {
          throw e
        } catch (e: Exception) {
          "Unavailable: ${e.message ?: e::class.simpleName}"
        }
      }
    }

  suspend fun warmup(): String = guarded {
    val model = prompt.value
    when (model.checkStatus()) {
      FeatureStatus.AVAILABLE -> {
        model.warmup()
        "Available (Gemini Nano ready)"
      }
      FeatureStatus.DOWNLOADABLE -> "Downloadable (requires Wi-Fi & charging)"
      FeatureStatus.DOWNLOADING -> "Downloading via AICore…"
      else -> "Unavailable on this device (requires AICore / Gemini Nano)"
    }
  }

  suspend fun generate(text: String, bitmap: Bitmap? = null): String = guarded {
    val model = prompt.value
    statusMessage(model.checkStatus())?.let {
      return@guarded it
    }
    val request =
      if (bitmap == null) generateContentRequest(TextPart(text)) {}
      else generateContentRequest(ImagePart(bitmap), TextPart(text)) {}
    model.generateContent(request).candidates.firstOrNull()?.text?.trim()?.ifEmpty {
      "(empty response)"
    } ?: "(no response)"
  }

  /** Maps a feature status to a message, or null when the feature can run. */
  private fun statusMessage(status: Int): String? =
    when (status) {
      FeatureStatus.AVAILABLE -> null
      FeatureStatus.DOWNLOADABLE -> "Model is downloadable via AICore (Wi-Fi + charging required)."
      FeatureStatus.DOWNLOADING -> "AICore is currently downloading the model…"
      else -> "Gemini Nano is unavailable on this device (requires AICore support)."
    }

  private fun obtainSummarizer(): Summarizer {
    val client =
      summarizer
        ?: Summarization.getClient(
            SummarizerOptions.builder(context)
              .setInputType(SummarizerOptions.InputType.ARTICLE)
              .setOutputType(SummarizerOptions.OutputType.THREE_BULLETS)
              .setLanguage(SummarizerOptions.Language.ENGLISH)
              .build()
          )
          .also { summarizer = it }
    return client
  }

  suspend fun prepareSummarizer(): String = guarded {
    val client = obtainSummarizer()
    statusMessage(client.checkFeatureStatus().get())?.let {
      return@guarded it
    }
    client.prepareInferenceEngine().get()
    ""
  }

  suspend fun summarize(text: String): String = guarded {
    val client = obtainSummarizer()
    statusMessage(client.checkFeatureStatus().get())
      ?: client.runInference(SummarizationRequest.builder(text).build()).get().summary
  }

  private fun obtainProofreader(): Proofreader {
    val client =
      proofreader
        ?: Proofreading.getClient(
            ProofreaderOptions.builder(context)
              .setInputType(ProofreaderOptions.InputType.KEYBOARD)
              .setLanguage(ProofreaderOptions.Language.ENGLISH)
              .build()
          )
          .also { proofreader = it }
    return client
  }

  suspend fun prepareProofreader(): String = guarded {
    val client = obtainProofreader()
    statusMessage(client.checkFeatureStatus().get())?.let {
      return@guarded it
    }
    client.prepareInferenceEngine().get()
    ""
  }

  suspend fun proofread(text: String): String = guarded {
    val client = obtainProofreader()
    statusMessage(client.checkFeatureStatus().get())
      ?: (client
        .runInference(ProofreadingRequest.builder(text).build())
        .get()
        .results
        .firstOrNull()
        ?.text ?: "(no suggestions)")
  }

  private fun obtainRewriter(tone: String): Rewriter {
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
    if (rewriteType != outputType) {
      rewriter?.close()
      rewriter = null
      rewriteType = outputType
    }
    val client =
      rewriter
        ?: Rewriting.getClient(
            RewriterOptions.builder(context)
              .setOutputType(outputType)
              .setLanguage(RewriterOptions.Language.ENGLISH)
              .build()
          )
          .also { rewriter = it }
    return client
  }

  suspend fun prepareRewriter(tone: String): String = guarded {
    val client = obtainRewriter(tone)
    statusMessage(client.checkFeatureStatus().get())?.let {
      return@guarded it
    }
    client.prepareInferenceEngine().get()
    ""
  }

  suspend fun rewrite(text: String, tone: String): String = guarded {
    val client = obtainRewriter(tone)
    statusMessage(client.checkFeatureStatus().get())
      ?: (client
        .runInference(RewritingRequest.builder(text).build())
        .get()
        .results
        .firstOrNull()
        ?.text ?: "(no result)")
  }

  private fun obtainImageDescriber(): ImageDescriber {
    val client =
      describer
        ?: ImageDescription.getClient(ImageDescriberOptions.builder(context).build()).also {
          describer = it
        }
    return client
  }

  suspend fun prepareImageDescriber(): String = guarded {
    val client = obtainImageDescriber()
    statusMessage(client.checkFeatureStatus().get())?.let {
      return@guarded it
    }
    client.prepareInferenceEngine().get()
    ""
  }

  suspend fun describeImage(bitmap: Bitmap): String = guarded {
    val client = obtainImageDescriber()
    statusMessage(client.checkFeatureStatus().get())
      ?: client.runInference(ImageDescriptionRequest.builder(bitmap).build()).get().description
  }
}
