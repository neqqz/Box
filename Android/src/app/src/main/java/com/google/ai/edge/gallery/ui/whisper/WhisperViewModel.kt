package com.google.ai.edge.gallery.ui.whisper

import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.ai.edge.gallery.data.Model
import com.google.ai.edge.gallery.ui.additional.SenseVoiceEngine
import com.google.ai.edge.gallery.whisper.WhisperEngine
import com.google.ai.edge.gallery.whisper.WhisperSegment
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class WhisperUiState(
  val isRecording: Boolean = false,
  val isTranscribing: Boolean = false,
  val transcript: String = "",
  val segments: List<WhisperSegment> = emptyList(),
  val diarizedSegments: List<DiarizedSegment> = emptyList(),
  val diarizationEnabled: Boolean = false,
  val errorMessage: String? = null,
)

@HiltViewModel
class WhisperViewModel @Inject constructor() : ViewModel() {

  private val _uiState = MutableStateFlow(WhisperUiState())
  val uiState: StateFlow<WhisperUiState> = _uiState.asStateFlow()

  private var recordJob: Job? = null
  private var requestedModel: Model? = null

  // Standalone Voice Input keeps manual stop and timestamps. Chat uses one text pass.
  fun startRecording(chatModel: Model? = null) {
    if (recordJob?.isActive == true) return
    requestedModel = chatModel
    _uiState.value = WhisperUiState(isRecording = true)
    recordJob =
      viewModelScope.launch {
        try {
          val samples = withContext(Dispatchers.IO) { capture(chatModel != null) }
          _uiState.value = WhisperUiState(isTranscribing = true)
          check(samples.isNotEmpty()) { "No audio recorded" }
          val engine = requestedModel?.instance
          var segments = emptyList<WhisperSegment>()
          val text =
            when (engine) {
              is WhisperEngine -> {
                if (chatModel == null) segments = engine.transcribeWithSegments(samples)
                if (segments.isEmpty()) engine.transcribe(samples, language = "auto")
                else segments.joinToString(" ") { it.text }
              }
              is SenseVoiceEngine ->
                withContext(Dispatchers.Default) {
                  engine.transcribe(samples, WhisperEngine.SAMPLE_RATE)
                }
              else -> error("Voice model not loaded")
            }.trim()
          check(text.isNotEmpty()) { "Could not transcribe audio" }
          _uiState.value = WhisperUiState(transcript = text, segments = segments)
        } catch (e: CancellationException) {
          throw e
        } catch (e: Exception) {
          _uiState.value = WhisperUiState(errorMessage = e.message ?: "Voice input failed")
        }
      }
  }

  private suspend fun capture(autoStop: Boolean): FloatArray {
    val rate = WhisperEngine.SAMPLE_RATE
    val channel = AudioFormat.CHANNEL_IN_MONO
    val encoding = AudioFormat.ENCODING_PCM_16BIT
    val bufferSize = AudioRecord.getMinBufferSize(rate, channel, encoding).coerceAtLeast(4096)
    val recorder = AudioRecord(MediaRecorder.AudioSource.MIC, rate, channel, encoding, bufferSize)
    val chunks = ArrayList<ShortArray>()
    var length = 0
    try {
      check(recorder.state == AudioRecord.STATE_INITIALIZED) { "Microphone unavailable" }
      val chunk = ShortArray(bufferSize / 2)
      val endpoint = if (autoStop) SpeechEndpoint() else null
      recorder.startRecording()
      check(recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
        "Microphone unavailable"
      }
      while (_uiState.value.isRecording) {
        currentCoroutineContext().ensureActive()
        val count = recorder.read(chunk, 0, chunk.size)
        check(count >= 0) { "Microphone read failed ($count)" }
        if (count == 0) continue
        chunks.add(chunk.copyOf(count))
        length += count
        if (endpoint?.accept(chunk, count) == true) break
      }
    } finally {
      try {
        if (recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING) recorder.stop()
      } finally {
        recorder.release()
      }
    }
    val samples = FloatArray(length)
    var index = 0
    for (chunk in chunks) for (value in chunk) samples[index++] = value / 32768f
    return samples
  }

  fun stopRecordingAndTranscribe(model: Model) {
    if (!_uiState.value.isRecording) return
    requestedModel = model
    _uiState.value = WhisperUiState(isTranscribing = true)
  }

  fun cancelRecording() {
    recordJob?.cancel()
    requestedModel = null
    _uiState.value = WhisperUiState()
  }

  fun clearTranscript() {
    _uiState.value = _uiState.value.copy(transcript = "", errorMessage = null)
  }
}
