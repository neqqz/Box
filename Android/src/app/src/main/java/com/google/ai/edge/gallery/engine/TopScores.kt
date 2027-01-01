package com.google.ai.edge.gallery.engine

/** Stable descending top-k for classifier output. The staging array can exceed the output size. */
internal fun topScoreIndices(scores: FloatArray, count: Int, k: Int): IntArray {
  require(count in 0..scores.size && k >= 0)
  val best = IntArray(minOf(k, count))
  if (best.isEmpty()) return best
  for (index in 0 until count) {
    var position = minOf(index, best.size)
    val score = scores[index]
    while (position > 0 && score.compareTo(scores[best[position - 1]]) > 0) {
      if (position < best.size) best[position] = best[position - 1]
      position--
    }
    if (position < best.size) best[position] = index
  }
  return best
}
