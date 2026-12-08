package com.google.ai.edge.gallery.ui.whisper

import android.content.Context
import android.util.Log
import com.k2fsa.sherpa.onnx.FastClusteringConfig
import com.k2fsa.sherpa.onnx.OfflineSpeakerDiarization
import com.k2fsa.sherpa.onnx.OfflineSpeakerDiarizationConfig
import com.k2fsa.sherpa.onnx.OfflineSpeakerSegmentationModelConfig
import com.k2fsa.sherpa.onnx.OfflineSpeakerSegmentationPyannoteModelConfig
import com.k2fsa.sherpa.onnx.SpeakerEmbeddingExtractorConfig
import java.io.File

private const val TAG = "SpeakerDiarizer"

data class DiarizedSegment(
  val startMs: Long,
  val endMs: Long,
  val speaker: Int,
  val text: String,
)

class SpeakerDiarizer {
  private var diarizer: OfflineSpeakerDiarization? = null

  fun isReady(context: Context): Boolean {
    val dir = File(context.getExternalFilesDir(null), "__diar_models")
    return File(dir, "seg.onnx").exists() && File(dir, "emb.onnx").exists()
  }

  fun init(context: Context, numClusters: Int = -1, threshold: Float = 0.5f): Boolean {
    val dir = File(context.getExternalFilesDir(null), "__diar_models")
    val seg = File(dir, "seg.onnx")
    val emb = File(dir, "emb.onnx")
    if (!seg.exists() || !emb.exists()) return false
    return try {
      release()
      val config = OfflineSpeakerDiarizationConfig(
        segmentation = OfflineSpeakerSegmentationModelConfig(
          pyannote = OfflineSpeakerSegmentationPyannoteModelConfig(model = seg.absolutePath),
          numThreads = 2,
        ),
        embedding = SpeakerEmbeddingExtractorConfig(
          model = emb.absolutePath,
          numThreads = 2,
        ),
        clustering = FastClusteringConfig(
          numClusters = numClusters,
          threshold = threshold,
        ),
      )
      diarizer = OfflineSpeakerDiarization(config = config)
      true
    } catch (t: Throwable) {
      Log.e(TAG, "Failed to initialize speaker diarizer", t)
      false
    }
  }

  fun diarize(samples: FloatArray): List<DiarizedSegment> {
    val instance = diarizer ?: return emptyList()
    return try {
      instance.process(samples).map { seg ->
        DiarizedSegment(
          startMs = (seg.start * 1000f).toLong(),
          endMs = (seg.end * 1000f).toLong(),
          speaker = seg.speaker,
          text = "",
        )
      }
    } catch (t: Throwable) {
      Log.e(TAG, "Diarization failed", t)
      emptyList()
    }
  }

  fun release() {
    try {
      diarizer?.release()
    } catch (_: Throwable) {
    }
    diarizer = null
  }
}
