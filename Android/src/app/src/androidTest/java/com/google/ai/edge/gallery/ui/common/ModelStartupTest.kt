package com.google.ai.edge.gallery.ui.common

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import org.junit.Rule
import org.junit.Test

class ModelStartupTest {
  @get:Rule val compose = createComposeRule()

  private val ready = mutableStateOf(false)

  private fun open() {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      MaterialTheme { ModelStartup(ready = ready.value) { Text("Tool controls") } }
    }
  }

  @Test
  fun fastColdStartFinishesAnimationBeforeShowingControls() {
    open()
    compose.mainClock.advanceTimeBy(80)
    ready.value = true
    compose.mainClock.advanceTimeBy(450)
    compose.onNodeWithText("Initializing model").assertIsDisplayed()
    compose.onNodeWithText("Tool controls").assertDoesNotExist()
    compose.mainClock.advanceTimeBy(1000)
    compose.onNodeWithText("Tool controls").assertIsDisplayed()
    compose.onNodeWithText("Initializing model").assertDoesNotExist()
  }

  @Test
  fun slowModelDoesNotRevealControlsOnTimeout() {
    open()
    compose.mainClock.advanceTimeBy(3000)
    compose.onNodeWithText("Initializing model").assertIsDisplayed()
    compose.onNodeWithText("Tool controls").assertDoesNotExist()
    ready.value = true
    compose.mainClock.advanceTimeBy(500)
    compose.onNodeWithText("Tool controls").assertIsDisplayed()
  }

  @Test
  fun warmEntrySkipsAnimation() {
    ready.value = true
    open()
    compose.mainClock.advanceTimeByFrame()
    compose.onNodeWithText("Initializing model").assertDoesNotExist()
    compose.onNodeWithText("Tool controls").assertIsDisplayed()
  }
}
