package com.google.ai.edge.gallery.engine

import org.junit.Assert.*
import org.junit.Test

class DewarpGridTest {
  @Test fun packsBlueGreenRedPlanes() {
    val input = FloatArray(6)
    DewarpGrid.packBgr(intArrayOf(0xff0000ff.toInt(), 0xffff8000.toInt()), input)
    assertArrayEquals(floatArrayOf(1f, 0f, 0f, 128f / 255, 0f, 1f), input, 0f)
  }

  @Test fun smoothingRepeatsEdgeSamplesAndKeepsPlanesSeparate() {
    val values = FloatArray(2 * 128 * 128)
    values[0] = 9f
    val smooth = DewarpGrid.smooth(values)
    assertEquals(4f, smooth[0], 0f)
    assertEquals(2f, smooth[1], 0f)
    assertEquals(1f, smooth[129], 0f)
    assertEquals(0f, smooth[128 * 128], 0f)
  }

  @Test fun samplesOriginalPixelsBetweenGridNodes() {
    val src = IntArray(255 * 3) { 0xff000000.toInt() or (it and 1) }
    val grid = FloatArray(2 * 128 * 128)
    for (i in 0 until 128 * 128) {
      grid[i] = (i % 128) * 2f / 127 - 1f
      grid[128 * 128 + i] = (i / 128) * 2f / 127 - 1f
    }
    val output = DewarpGrid.remap(src, 255, 3, grid)
    assertEquals(src.size, output.size)
    assertEquals(src[127], output[127])
    assertEquals(src[255 + 127], output[255 + 127])
    assertEquals(src.last(), output.last())
  }

  @Test fun outOfBoundsIsBlack() {
    val result = DewarpGrid.remap(IntArray(4) { -1 }, 2, 2, FloatArray(32768) { 2f })
    assertArrayEquals(IntArray(4) { 0xff000000.toInt() }, result)
  }
}
