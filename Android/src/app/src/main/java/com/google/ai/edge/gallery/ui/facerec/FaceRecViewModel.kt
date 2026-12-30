package com.google.ai.edge.gallery.ui.facerec

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.ai.edge.gallery.data.local.dao.FaceDao
import com.google.ai.edge.gallery.data.local.entities.FaceRecord
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.Face
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions
import com.google.mlkit.vision.face.FaceLandmark
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.inject.Inject
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.sqrt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.tensorflow.lite.Interpreter

data class RecognizedFace(
  val face: Face,
  val name: String?,
  val similarity: Float,
  val alignedBitmap: Bitmap,
  val embedding: FloatArray,
)

data class FaceRecUiState(
  val savedFaces: List<FaceRecord> = emptyList(),
  val recognizedFaces: List<RecognizedFace> = emptyList(),
  val similarityThreshold: Float = 0.55f,
  val isProcessing: Boolean = false,
  val frontCamera: Boolean = true,
  val error: String? = null,
)

@HiltViewModel
class FaceRecViewModel @Inject constructor(
  private val faceDao: FaceDao,
) : ViewModel() {

  private val _uiState = MutableStateFlow(FaceRecUiState())
  val uiState: StateFlow<FaceRecUiState> = _uiState.asStateFlow()

  private var interpreter: Interpreter? = null

  private val faceDetector by lazy {
    val opts = FaceDetectorOptions.Builder()
      .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_ACCURATE)
      .setLandmarkMode(FaceDetectorOptions.LANDMARK_MODE_ALL)
      .build()
    FaceDetection.getClient(opts)
  }

  init {
    refreshFaces()
  }

  fun refreshFaces() {
    viewModelScope.launch(Dispatchers.IO) {
      val list = faceDao.getAll()
      _uiState.update { it.copy(savedFaces = list) }
    }
  }

  fun setThreshold(threshold: Float) {
    _uiState.update { it.copy(similarityThreshold = threshold) }
  }

  fun setFrontCamera(front: Boolean) {
    _uiState.update { it.copy(frontCamera = front) }
  }

  suspend fun detectAndRecognize(context: Context, bitmap: Bitmap) {
    _uiState.update { it.copy(isProcessing = true, error = null) }
    try {
      ensureInterpreter(context)
      val inputImage = InputImage.fromBitmap(bitmap, 0)
      val faces = suspendCancellableCoroutine<List<Face>> { cont ->
        faceDetector.process(inputImage)
          .addOnSuccessListener { cont.resume(it) }
          .addOnFailureListener { cont.resumeWithException(it) }
      }
      val saved = withContext(Dispatchers.IO) { faceDao.getAll() }
      val threshold = _uiState.value.similarityThreshold

      val results = withContext(Dispatchers.Default) {
        faces.map { face ->
          val aligned = alignFace(bitmap, face)
          val emb = computeEmbedding(aligned)
          var bestName: String? = null
          var bestSim = -1f
          for (rec in saved) {
            val sim = cosineSimilarity(emb, bytesToFloatArray(rec.embedding))
            if (sim > bestSim) {
              bestSim = sim
              if (sim >= threshold) bestName = rec.name
            }
          }
          RecognizedFace(
            face = face,
            name = bestName,
            similarity = bestSim.coerceAtLeast(0f),
            alignedBitmap = aligned,
            embedding = emb,
          )
        }
      }
      _uiState.update { it.copy(recognizedFaces = results, savedFaces = saved, isProcessing = false) }
    } catch (e: Exception) {
      _uiState.update { it.copy(isProcessing = false, error = e.message) }
    }
  }

  fun saveFace(name: String, alignedBitmap: Bitmap, embedding: FloatArray) {
    if (name.isBlank()) return
    viewModelScope.launch(Dispatchers.IO) {
      val baos = ByteArrayOutputStream()
      alignedBitmap.compress(Bitmap.CompressFormat.JPEG, 85, baos)
      faceDao.insert(
        FaceRecord(
          name = name.trim(),
          embedding = floatArrayToBytes(embedding),
          thumbnail = baos.toByteArray(),
          createdAt = System.currentTimeMillis(),
        )
      )
      refreshFaces()
    }
  }

  fun renameFace(oldName: String, newName: String) {
    if (newName.isBlank()) return
    viewModelScope.launch(Dispatchers.IO) {
      faceDao.rename(oldName, newName.trim())
      refreshFaces()
    }
  }

  fun deleteFace(id: Long) {
    viewModelScope.launch(Dispatchers.IO) {
      faceDao.deleteById(id)
      refreshFaces()
    }
  }

  fun deleteAllFaces() {
    viewModelScope.launch(Dispatchers.IO) {
      faceDao.deleteAll()
      refreshFaces()
    }
  }

  suspend fun prepare(context: Context) = withContext(Dispatchers.Default) {
    ensureInterpreter(context)
    interpreter!!.allocateTensors()
    faceDetector
    Unit
  }

  private fun ensureInterpreter(context: Context) {
    if (interpreter != null) return
    val bytes = context.assets.open("facerec_models/mobilefacenet.tflite").use { it.readBytes() }
    val buffer = ByteBuffer.allocateDirect(bytes.size).order(ByteOrder.nativeOrder())
    buffer.put(bytes)
    buffer.rewind()
    interpreter = Interpreter(buffer, Interpreter.Options().apply { numThreads = 4 })
  }

  private fun alignFace(bitmap: Bitmap, face: Face): Bitmap {
    val leftEye = face.getLandmark(FaceLandmark.LEFT_EYE)?.position
    val rightEye = face.getLandmark(FaceLandmark.RIGHT_EYE)?.position
    val leftMouth = face.getLandmark(FaceLandmark.MOUTH_LEFT)?.position
    val rightMouth = face.getLandmark(FaceLandmark.MOUTH_RIGHT)?.position
    if (leftEye != null && rightEye != null && leftMouth != null && rightMouth != null) {
      val src = floatArrayOf(
        leftEye.x, leftEye.y,
        rightEye.x, rightEye.y,
        (leftMouth.x + rightMouth.x) / 2f, (leftMouth.y + rightMouth.y) / 2f,
      )
      val dst = floatArrayOf(38.2946f, 51.6963f, 73.5318f, 51.5014f, 56.14f, 92.28f)
      val matrix = Matrix()
      if (matrix.setPolyToPoly(src, 0, dst, 0, 3)) {
        val out = Bitmap.createBitmap(112, 112, Bitmap.Config.ARGB_8888)
        Canvas(out).drawBitmap(bitmap, matrix, Paint(Paint.FILTER_BITMAP_FLAG))
        return out
      }
    }
    val box = face.boundingBox
    val left = box.left.coerceIn(0, bitmap.width - 1)
    val top = box.top.coerceIn(0, bitmap.height - 1)
    val w = box.width().coerceIn(1, bitmap.width - left)
    val h = box.height().coerceIn(1, bitmap.height - top)
    val cropped = Bitmap.createBitmap(bitmap, left, top, w, h)
    return Bitmap.createScaledBitmap(cropped, 112, 112, true)
  }

  private fun computeEmbedding(bitmap: Bitmap): FloatArray {
    val interp = interpreter ?: return FloatArray(192)
    val input = Array(1) { Array(112) { Array(112) { FloatArray(3) } } }
    val pixels = IntArray(112 * 112)
    bitmap.getPixels(pixels, 0, 112, 0, 0, 112, 112)
    for (y in 0 until 112) {
      for (x in 0 until 112) {
        val p = pixels[y * 112 + x]
        input[0][y][x][0] = (((p shr 16) and 0xFF) - 127.5f) / 128f
        input[0][y][x][1] = (((p shr 8) and 0xFF) - 127.5f) / 128f
        input[0][y][x][2] = ((p and 0xFF) - 127.5f) / 128f
      }
    }
    val outShape = interp.getOutputTensor(0).shape()
    val dim = outShape.last()
    val output = Array(1) { FloatArray(dim) }
    interp.run(input, output)
    return l2Normalize(output[0])
  }

  private fun l2Normalize(vec: FloatArray): FloatArray {
    var sum = 0f
    for (v in vec) sum += v * v
    val norm = sqrt(sum)
    if (norm > 1e-12f) {
      for (i in vec.indices) vec[i] /= norm
    }
    return vec
  }

  private fun cosineSimilarity(a: FloatArray, b: FloatArray): Float {
    val n = minOf(a.size, b.size)
    var dot = 0f
    for (i in 0 until n) dot += a[i] * b[i]
    return dot
  }

  private fun floatArrayToBytes(arr: FloatArray): ByteArray {
    val buf = ByteBuffer.allocate(arr.size * 4).order(ByteOrder.LITTLE_ENDIAN)
    arr.forEach { buf.putFloat(it) }
    return buf.array()
  }

  private fun bytesToFloatArray(bytes: ByteArray): FloatArray {
    val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
    return FloatArray(bytes.size / 4) { buf.float }
  }

  override fun onCleared() {
    super.onCleared()
    try {
      interpreter?.close()
      faceDetector.close()
    } catch (_: Throwable) {
    }
  }
}
