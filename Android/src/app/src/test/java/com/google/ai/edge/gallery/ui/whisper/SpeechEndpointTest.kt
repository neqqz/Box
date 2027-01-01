package com.google.ai.edge.gallery.ui.whisper

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeechEndpointTest {
  @Test
  fun leadingSilenceDoesNotEndRecording() {
    val endpoint = SpeechEndpoint()
    assertFalse(endpoint.accept(ShortArray(48000), 48000))
    assertFalse(endpoint.accept(ShortArray(24000) { 500 }, 24000))
  }

  @Test
  fun stopsAtExactlyOneAndAHalfSecondsAfterSpeech() {
    val endpoint = SpeechEndpoint()
    assertFalse(endpoint.accept(shortArrayOf(-501), 1))
    assertFalse(endpoint.accept(ShortArray(23999), 23999))
    assertTrue(endpoint.accept(shortArrayOf(500, 30000), 1))
  }

  @Test
  fun resumedSpeechRestartsThePause() {
    val endpoint = SpeechEndpoint()
    repeat(2) {
      assertFalse(endpoint.accept(ShortArray(2048) { Short.MIN_VALUE }, 2048))
      assertFalse(endpoint.accept(ShortArray(20000), 20000))
    }
    assertTrue(endpoint.accept(ShortArray(4000), 4000))
  }
}
