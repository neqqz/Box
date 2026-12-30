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

class MlKitVisionHelper : AutoCloseable {

  private val facesClient = lazy {
    val options =
      FaceDetectorOptions.Builder()
        .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
        .setClassificationMode(FaceDetectorOptions.CLASSIFICATION_MODE_ALL)
        .build()
    FaceDetection.getClient(options)
  }

  fun prepareFaces() {
    facesClient.value
  }

  private val poseClient = lazy {
    val options =
      PoseDetectorOptions.Builder().setDetectorMode(PoseDetectorOptions.SINGLE_IMAGE_MODE).build()
    PoseDetection.getClient(options)
  }

  fun preparePose() {
    poseClient.value
  }

  private val meshClient = lazy {
    val options =
      FaceMeshDetectorOptions.Builder().setUseCase(FaceMeshDetectorOptions.FACE_MESH).build()
    FaceMeshDetection.getClient(options)
  }

  fun prepareMesh() {
    meshClient.value
  }

  private val textClient = lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }

  fun prepareText() {
    textClient.value
  }

  private val barcodeClient = lazy { BarcodeScanning.getClient() }

  fun prepareBarcode() {
    barcodeClient.value
  }

  private val labelsClient = lazy { ImageLabeling.getClient(ImageLabelerOptions.DEFAULT_OPTIONS) }

  fun prepareLabels() {
    labelsClient.value
  }

  override fun close() {
    if (facesClient.isInitialized()) facesClient.value.close()
    if (poseClient.isInitialized()) poseClient.value.close()
    if (meshClient.isInitialized()) meshClient.value.close()
    if (textClient.isInitialized()) textClient.value.close()
    if (barcodeClient.isInitialized()) barcodeClient.value.close()
    if (labelsClient.isInitialized()) labelsClient.value.close()
  }

  suspend fun detectFaces(bitmap: Bitmap): List<String> {
    val detector = facesClient.value
    val image = InputImage.fromBitmap(bitmap, 0)
    return suspendCancellableCoroutine { cont ->
      detector
        .process(image)
        .addOnSuccessListener { faces ->
          val descriptions =
            faces.mapIndexed { idx, face ->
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
  }

  suspend fun detectPoseLandmarksCount(bitmap: Bitmap): Int {
    val detector = poseClient.value
    val image = InputImage.fromBitmap(bitmap, 0)
    return suspendCancellableCoroutine { cont ->
      detector
        .process(image)
        .addOnSuccessListener { pose -> cont.resume(pose.allPoseLandmarks.size) }
        .addOnFailureListener { cont.resumeWithException(it) }
    }
  }

  suspend fun detectFaceMeshCount(bitmap: Bitmap): List<String> {
    val detector = meshClient.value
    val image = InputImage.fromBitmap(bitmap, 0)
    return suspendCancellableCoroutine { cont ->
      detector
        .process(image)
        .addOnSuccessListener { meshes ->
          val results =
            meshes.mapIndexed { idx, mesh ->
              "Face #${idx + 1}: ${mesh.allPoints.size} mesh points, ${mesh.allTriangles.size} triangles"
            }
          cont.resume(results)
        }
        .addOnFailureListener { cont.resumeWithException(it) }
    }
  }

  suspend fun recognizeText(bitmap: Bitmap): String {
    val recognizer = textClient.value
    val image = InputImage.fromBitmap(bitmap, 0)
    return suspendCancellableCoroutine { cont ->
      recognizer
        .process(image)
        .addOnSuccessListener { cont.resume(it.text) }
        .addOnFailureListener { cont.resumeWithException(it) }
    }
  }

  suspend fun scanBarcodes(bitmap: Bitmap): List<String> {
    val scanner = barcodeClient.value
    val image = InputImage.fromBitmap(bitmap, 0)
    return suspendCancellableCoroutine { cont ->
      scanner
        .process(image)
        .addOnSuccessListener { list -> cont.resume(list.mapNotNull { it.rawValue }) }
        .addOnFailureListener { cont.resumeWithException(it) }
    }
  }

  suspend fun labelImage(bitmap: Bitmap): List<ClassificationPrediction> {
    val labeler = labelsClient.value
    val image = InputImage.fromBitmap(bitmap, 0)
    return suspendCancellableCoroutine { cont ->
      labeler
        .process(image)
        .addOnSuccessListener { labels ->
          cont.resume(labels.map { ClassificationPrediction(it.text, it.confidence) })
        }
        .addOnFailureListener { cont.resumeWithException(it) }
    }
  }
}
