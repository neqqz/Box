package com.google.ai.edge.gallery.engine

import android.graphics.Bitmap
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.label.ImageLabeling
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine

object MlKitVisionHelper {

  suspend fun recognizeText(bitmap: Bitmap): String {
    val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    val image = InputImage.fromBitmap(bitmap, 0)
    return try {
      suspendCancellableCoroutine { cont ->
        recognizer.process(image)
          .addOnSuccessListener { cont.resume(it.text) }
          .addOnFailureListener { cont.resumeWithException(it) }
      }
    } finally {
      recognizer.close()
    }
  }

  suspend fun scanBarcodes(bitmap: Bitmap): List<String> {
    val scanner = BarcodeScanning.getClient()
    val image = InputImage.fromBitmap(bitmap, 0)
    return try {
      suspendCancellableCoroutine { cont ->
        scanner.process(image)
          .addOnSuccessListener { list -> cont.resume(list.mapNotNull { it.rawValue }) }
          .addOnFailureListener { cont.resumeWithException(it) }
      }
    } finally {
      scanner.close()
    }
  }

  suspend fun labelImage(bitmap: Bitmap): List<ClassificationPrediction> {
    val labeler = ImageLabeling.getClient(ImageLabelerOptions.DEFAULT_OPTIONS)
    val image = InputImage.fromBitmap(bitmap, 0)
    return try {
      suspendCancellableCoroutine { cont ->
        labeler.process(image)
          .addOnSuccessListener { labels ->
            cont.resume(labels.map { ClassificationPrediction(it.text, it.confidence) })
          }
          .addOnFailureListener { cont.resumeWithException(it) }
      }
    } finally {
      labeler.close()
    }
  }
}
