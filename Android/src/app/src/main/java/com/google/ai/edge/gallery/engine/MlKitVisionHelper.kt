package com.google.ai.edge.gallery.engine

import android.graphics.Bitmap
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions
import com.google.mlkit.vision.facemesh.FaceMeshDetection
import com.google.mlkit.vision.facemesh.FaceMeshDetectorOptions
import com.google.mlkit.vision.label.ImageLabeling
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions
import com.google.mlkit.vision.pose.PoseDetection
import com.google.mlkit.vision.pose.defaults.PoseDetectorOptions
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine

object MlKitVisionHelper {

  suspend fun detectFaces(bitmap: Bitmap): List<String> {
    val options = FaceDetectorOptions.Builder()
      .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
      .setClassificationMode(FaceDetectorOptions.CLASSIFICATION_MODE_ALL)
      .build()
    val detector = FaceDetection.getClient(options)
    val image = InputImage.fromBitmap(bitmap, 0)
    return try {
      suspendCancellableCoroutine { cont ->
        detector.process(image)
          .addOnSuccessListener { faces ->
            val descriptions = faces.mapIndexed { idx, face ->
              val smile = face.smilingProbability?.let { "smile ${(it * 100).toInt()}%" }
              val leftEye = face.leftEyeOpenProbability?.let { "L-eye ${(it * 100).toInt()}%" }
              val rightEye = face.rightEyeOpenProbability?.let { "R-eye ${(it * 100).toInt()}%" }
              val attrs = listOfNotNull(smile, leftEye, rightEye).joinToString(", ")
              if (attrs.isNotEmpty()) "Face #${idx + 1} ($attrs)" else "Face #${idx + 1}"
            }
            cont.resume(descriptions)
          }
          .addOnFailureListener { cont.resumeWithException(it) }
      }
    } finally {
      detector.close()
    }
  }

  suspend fun detectPoseLandmarksCount(bitmap: Bitmap): Int {
    val options = PoseDetectorOptions.Builder()
      .setDetectorMode(PoseDetectorOptions.SINGLE_IMAGE_MODE)
      .build()
    val detector = PoseDetection.getClient(options)
    val image = InputImage.fromBitmap(bitmap, 0)
    return try {
      suspendCancellableCoroutine { cont ->
        detector.process(image)
          .addOnSuccessListener { pose -> cont.resume(pose.allPoseLandmarks.size) }
          .addOnFailureListener { cont.resumeWithException(it) }
      }
    } finally {
      detector.close()
    }
  }

  suspend fun detectFaceMeshCount(bitmap: Bitmap): List<String> {
    val options = FaceMeshDetectorOptions.Builder()
      .setUseCase(FaceMeshDetectorOptions.FACE_MESH)
      .build()
    val detector = FaceMeshDetection.getClient(options)
    val image = InputImage.fromBitmap(bitmap, 0)
    return try {
      suspendCancellableCoroutine { cont ->
        detector.process(image)
          .addOnSuccessListener { meshes ->
            val results = meshes.mapIndexed { idx, mesh ->
              "Face #${idx + 1}: ${mesh.allPoints.size} mesh points, ${mesh.allTriangles.size} triangles"
            }
            cont.resume(results)
          }
          .addOnFailureListener { cont.resumeWithException(it) }
      }
    } finally {
      detector.close()
    }
  }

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
