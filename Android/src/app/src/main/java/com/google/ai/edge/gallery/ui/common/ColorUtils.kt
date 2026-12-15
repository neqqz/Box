/*
 * Copyright 2025 Google LLC
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.google.ai.edge.gallery.ui.common

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import com.google.ai.edge.gallery.data.Task
import com.google.ai.edge.gallery.ui.theme.customColors

@Composable
fun getTaskBgColor(task: Task): Color {
  val colorIndex: Int = (task.index.coerceAtLeast(0)) % MaterialTheme.customColors.taskBgColors.size
  return MaterialTheme.customColors.taskBgColors[colorIndex]
}

@Composable
fun getTaskBgGradientColors(task: Task): List<Color> {
  val colorIndex: Int = (task.index.coerceAtLeast(0)) % MaterialTheme.customColors.taskBgColors.size
  return MaterialTheme.customColors.taskBgGradientColors[colorIndex]
}

@Composable
fun getTaskIconColor(task: Task): Color {
  val colorIndex: Int =
    (task.index.coerceAtLeast(0)) % MaterialTheme.customColors.taskIconColors.size
  return MaterialTheme.customColors.taskIconColors[colorIndex]
}

@Composable
fun rememberCenterRadialGradientColors(): Triple<Color, Color, Color> {
  val centerColor = lerp(MaterialTheme.colorScheme.surface, MaterialTheme.colorScheme.primary, 0.16f)
  val midColor = lerp(MaterialTheme.colorScheme.surface, MaterialTheme.colorScheme.primary, 0.06f)
  val edgeColor = MaterialTheme.colorScheme.background
  return Triple(centerColor, midColor, edgeColor)
}

fun Modifier.radialGradientBackground(
  colors: Triple<Color, Color, Color>,
): Modifier = this.drawWithCache {
  val radius = maxOf(size.width, size.height).coerceAtLeast(1f) * 0.72f
  val brush = Brush.radialGradient(
    colors = listOf(colors.first, colors.second, colors.third),
    center = Offset(size.width / 2f, size.height * 0.45f),
    radius = radius,
  )
  onDrawBehind {
    drawRect(brush)
  }
}

@Composable
fun lightMaterial3CheckColor(): Color {
  val scheme = MaterialTheme.colorScheme
  return if (scheme.surface.luminance() < 0.5f) scheme.primary else scheme.inversePrimary
}

@Composable
fun getTaskIconColor(index: Int): Color {
  val colorIndex: Int = (index.coerceAtLeast(0)) % MaterialTheme.customColors.taskIconColors.size
  return MaterialTheme.customColors.taskIconColors[colorIndex]
}
