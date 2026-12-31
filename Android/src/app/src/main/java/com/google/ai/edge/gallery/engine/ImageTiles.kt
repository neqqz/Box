package com.google.ai.edge.gallery.engine

/** 3.5.8 uses 112px steps for upscale and 224px for restore. Anchor the last tile at the edge. */
internal fun tileStarts(length: Int, tile: Int): List<Int> = buildList {
  val last = (length - tile).coerceAtLeast(0)
  for (start in 0 until last step (tile * 7 / 8)) add(start)
  add(last)
}
