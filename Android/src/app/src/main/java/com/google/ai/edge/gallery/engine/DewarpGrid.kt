package com.google.ai.edge.gallery.engine

/** DewarpNet returns two normalized 128² coordinate planes, not a thumbnail. */
internal object DewarpGrid {
  const val SIDE = 128
  private const val AREA = SIDE * SIDE

  fun packBgr(pixels: IntArray, input: FloatArray) {
    for (i in pixels.indices) {
      val p = pixels[i]
      input[i] = (p and 255) / 255f
      input[pixels.size + i] = ((p ushr 8) and 255) / 255f
      input[2 * pixels.size + i] = ((p ushr 16) and 255) / 255f
    }
  }

  fun smooth(raw: FloatArray): FloatArray {
    val result = FloatArray(2 * AREA)
    for (plane in 0..1) for (y in 0 until SIDE) for (x in 0 until SIDE) {
      var sum = 0f
      for (dy in -1..1) {
        val row = plane * AREA + (y + dy).coerceIn(0, SIDE - 1) * SIDE
        for (dx in -1..1) sum += raw[row + (x + dx).coerceIn(0, SIDE - 1)]
      }
      result[plane * AREA + y * SIDE + x] = sum / 9f
    }
    return result
  }

  fun remap(src: IntArray, width: Int, height: Int, grid: FloatArray): IntArray {
    val dst = IntArray(width * height)
    val xCoords = FloatArray(width) { it * 127f / (width - 1).coerceAtLeast(1) }
    for (y in 0 until height) {
      val gy = y * 127f / (height - 1).coerceAtLeast(1)
      val row = gy.toInt() * SIDE
      val next = minOf(row + SIDE, AREA - SIDE)
      val dy = gy - gy.toInt()
      for (x in 0 until width) {
        val gx = xCoords[x]
        val col = gx.toInt()
        val right = minOf(col + 1, SIDE - 1)
        val dx = gx - col
        fun coord(offset: Int): Float {
          val a = grid[offset + row + col]
          val b = grid[offset + next + col]
          val top = a + (grid[offset + row + right] - a) * dx
          val bottom = b + (grid[offset + next + right] - b) * dx
          return (top + (bottom - top) * dy + 1f) * 0.5f
        }
        val fx = coord(0) * (width - 1)
        val fy = coord(AREA) * (height - 1)
        dst[y * width + x] =
          if (fx >= 0f && fx <= width - 1 && fy >= 0f && fy <= height - 1)
            sampleBilinear(src, width, height, fx, fy)
          else 0xff000000.toInt()
      }
    }
    return dst
  }

  private fun sampleBilinear(pixels: IntArray, w: Int, h: Int, fx: Float, fy: Float): Int {
    val x0 = fx.toInt().coerceIn(0, w - 1)
    val y0 = fy.toInt().coerceIn(0, h - 1)
    val x1 = (x0 + 1).coerceAtMost(w - 1)
    val y1 = (y0 + 1).coerceAtMost(h - 1)
    val dx = (fx - x0).coerceIn(0f, 1f)
    val dy = (fy - y0).coerceIn(0f, 1f)

    val p00 = pixels[y0 * w + x0]
    val p10 = pixels[y0 * w + x1]
    val p01 = pixels[y1 * w + x0]
    val p11 = pixels[y1 * w + x1]

    fun interpChannel(shift: Int): Int {
      val c00 = (p00 shr shift) and 0xFF
      val c10 = (p10 shr shift) and 0xFF
      val c01 = (p01 shr shift) and 0xFF
      val c11 = (p11 shr shift) and 0xFF
      val top = c00 + (c10 - c00) * dx
      val bot = c01 + (c11 - c01) * dx
      return (top + (bot - top) * dy).toInt().coerceIn(0, 255)
    }
    return (0xff shl 24) or
      (interpChannel(16) shl 16) or
      (interpChannel(8) shl 8) or
      interpChannel(0)
  }
}
