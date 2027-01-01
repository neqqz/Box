package com.google.ai.edge.gallery.ui.whisper

/** APK 3.5.8 chat endpoint for mono PCM16 at 16 kHz (Oi0OI1iOIIo). */
internal class SpeechEndpoint {
  private var heardSpeech = false
  private var quietSamples = 0

  fun accept(samples: ShortArray, count: Int): Boolean {
    if (count <= 0) return false
    var energy = 0L
    for (i in 0 until count) {
      val sample = samples[i].toLong()
      energy += sample * sample
    }
    // RMS > 500, without a square root. Leading silence never ends dictation.
    if (energy > 500L * 500 * count) {
      heardSpeech = true
      quietSamples = 0
    } else if (heardSpeech) {
      quietSamples += count
    }
    return quietSamples >= 24_000
  }
}
