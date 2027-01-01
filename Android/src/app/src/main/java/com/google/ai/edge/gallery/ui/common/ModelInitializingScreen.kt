package com.google.ai.edge.gallery.ui.common

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.ai.edge.gallery.R
import com.google.ai.edge.gallery.ui.theme.PressStart2PFontFamily
import kotlinx.coroutines.delay

private const val DOT_COUNT = 4
private const val DOT_DURATION_MS = 560
private const val DOT_STAGGER_MS = 130
private const val FIRST_WAVE_MS = DOT_DURATION_MS + (DOT_COUNT - 1) * DOT_STAGGER_MS

/** Run the first wave alongside initialization. A warm model can open immediately. */
@Composable
internal fun ModelStartup(
  ready: Boolean,
  waitForFirstWave: Boolean = true,
  content: @Composable () -> Unit,
) {
  var firstWaveComplete by remember { mutableStateOf(ready || !waitForFirstWave) }
  LaunchedEffect(Unit) {
    if (!firstWaveComplete) {
      withFrameNanos {}
      delay(FIRST_WAVE_MS.toLong())
      firstWaveComplete = true
    }
  }
  AnimatedContent(
    targetState = ready && firstWaveComplete,
    transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(160)) },
    label = "model_startup",
  ) { showTool ->
    if (showTool && ready) content() else ModelInitializingScreen()
  }
}

@Composable
internal fun ModelInitializingScreen() {
  Box(
    modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface),
    contentAlignment = Alignment.Center,
  ) {
    Column(
      modifier = Modifier.padding(horizontal = 24.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      InitializingDotsRow()
      InitializingPixelText(
        text = stringResource(R.string.aichat_initializing_title),
        style =
          MaterialTheme.typography.headlineLarge.copy(
            fontSize = 24.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = PressStart2PFontFamily,
          ),
      )
    }
  }
}

@Composable
private fun InitializingDotsRow() {
  val palette = with(MaterialTheme.colorScheme) { listOf(primary, tertiary, secondary) }
  val transition = rememberInfiniteTransition(label = "init_dots")
  val colorPhase by
    transition.animateFloat(
      initialValue = 0f,
      targetValue = 1f,
      animationSpec =
        infiniteRepeatable(
          animation = tween(durationMillis = 2200, easing = LinearEasing),
          repeatMode = RepeatMode.Restart,
        ),
      label = "init_dots_color",
    )

  Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    repeat(DOT_COUNT) { index ->
      val scale by
        transition.animateFloat(
          initialValue = 0.45f,
          targetValue = 1f,
          animationSpec =
            infiniteRepeatable(
              animation =
                tween(
                  durationMillis = DOT_DURATION_MS,
                  delayMillis = index * DOT_STAGGER_MS,
                  easing = FastOutSlowInEasing,
                ),
              repeatMode = RepeatMode.Reverse,
            ),
          label = "init_dot_scale_$index",
        )
      val dotColor = cyclePaletteColor(palette, colorPhase + index * 0.12f)
      Box(
        modifier =
          Modifier.size(12.dp)
            .graphicsLayer {
              scaleX = scale
              scaleY = scale
            }
            .clip(CircleShape)
            .background(dotColor)
      )
    }
  }
}

@Composable
private fun InitializingPixelText(text: String, style: TextStyle) {
  val palette = with(MaterialTheme.colorScheme) { listOf(primary, tertiary, secondary) }
  val transition = rememberInfiniteTransition(label = "init_text")
  val phase by
    transition.animateFloat(
      initialValue = 0f,
      targetValue = 1f,
      animationSpec =
        infiniteRepeatable(
          animation = tween(durationMillis = 2200, easing = LinearEasing),
          repeatMode = RepeatMode.Restart,
        ),
      label = "init_text_color",
    )

  val annotated = buildAnnotatedString {
    text.forEachIndexed { index, ch ->
      withStyle(SpanStyle(color = cyclePaletteColor(palette, phase + index * 0.07f))) { append(ch) }
    }
  }

  BasicText(
    text = annotated,
    style = style.copy(textAlign = TextAlign.Center),
    maxLines = 1,
    softWrap = false,
    autoSize = TextAutoSize.StepBased(minFontSize = 6.sp, maxFontSize = 24.sp, stepSize = 0.5.sp),
  )
}

private fun cyclePaletteColor(palette: List<Color>, rawPhase: Float): Color {
  val size = palette.size
  val normalized = ((rawPhase % 1f) + 1f) % 1f * size
  val idx = normalized.toInt()
  val fraction = normalized - idx
  return lerp(palette[idx % size], palette[(idx + 1) % size], fraction)
}
