package com.google.ai.edge.gallery.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ImageTilesTest {
  @Test
  fun gridIsAnchoredToBothEdges() {
    assertEquals(listOf(0, 112, 224, 225), tileStarts(353, 128))
    assertEquals(listOf(0, 224, 257), tileStarts(513, 256))
  }

  @Test
  fun trimmedTilesCoverEveryPixel() {
    for (size in listOf(128, 256)) for (length in 1..size * 8) {
      val margin = size / 16
      var end = 0
      for (start in tileStarts(length, size)) {
        assertTrue(start >= 0 && start + size <= maxOf(length, size))
        assertTrue(start + (if (start == 0) 0 else margin) <= end)
        end = if (start + size >= length) length else start + size - margin
      }
      assertEquals(length, end)
    }
  }
}
