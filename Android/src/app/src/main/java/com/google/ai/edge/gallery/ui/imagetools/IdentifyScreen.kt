package com.google.ai.edge.gallery.ui.imagetools

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.AddPhotoAlternate
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.google.ai.edge.gallery.engine.ClassificationPrediction
import com.google.ai.edge.gallery.engine.TfliteImageHelper
import kotlinx.coroutines.launch

/** Layout reconstructed from APK 3.5.8 (Gallery/Camera row, 300dp outlined preview, centred Identify, "Top results" card). */
@Composable
fun IdentifyScreen(asset: String) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  var bitmap by remember { mutableStateOf<Bitmap?>(null) }
  var results by remember { mutableStateOf<List<ClassificationPrediction>?>(null) }
  var crowd by remember { mutableStateOf<Float?>(null) }
  var busy by remember { mutableStateOf(false) }
  var error by remember { mutableStateOf<String?>(null) }

  fun reset() { results = null; crowd = null; error = null }

  val gallery = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
    if (uri != null) {
      val src = ImageDecoder.createSource(context.contentResolver, uri)
      bitmap = ImageDecoder.decodeBitmap(src).copy(Bitmap.Config.ARGB_8888, false)
      reset()
    }
  }
  val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicturePreview()) { bmp ->
    if (bmp != null) { bitmap = bmp.copy(Bitmap.Config.ARGB_8888, false); reset() }
  }

  Column(
    modifier = Modifier
      .fillMaxSize()
      .verticalScroll(rememberScrollState())
      .animateContentSize(animationSpec = tween(240))
      .padding(horizontal = 24.dp, vertical = 16.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(16.dp),
  ) {
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
      OutlinedButton(onClick = { gallery.launch("image/*") }, enabled = !busy) {
        Icon(Icons.Outlined.AddPhotoAlternate, null, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Text("Gallery")
      }
      OutlinedButton(onClick = { camera.launch(null) }, enabled = !busy) {
        Icon(Icons.Outlined.CameraAlt, null, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Text("Camera")
      }
    }

    AnimatedContent(
      targetState = bitmap,
      transitionSpec = {
        fadeIn(animationSpec = tween(240)) togetherWith fadeOut(animationSpec = tween(180))
      },
      label = "identify_bitmap",
    ) { shown ->
      if (shown != null) {
        Column(
          modifier = Modifier.fillMaxWidth(),
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
          Box(
            modifier = Modifier.fillMaxWidth().height(300.dp),
            contentAlignment = Alignment.Center,
          ) {
            OutlinedCard(modifier = Modifier.fillMaxSize(), shape = RoundedCornerShape(24.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
              Image(
                bitmap = shown.asImageBitmap(),
                contentDescription = null,
                modifier = Modifier.fillMaxSize().padding(8.dp),
                contentScale = ContentScale.Fit,
              )
            }
          }
          Button(
            onClick = {
              scope.launch {
                busy = true; reset()
                try { identify(context, asset, shown, { results = it }, { crowd = it }) }
                catch (e: Throwable) { error = e.message ?: e::class.simpleName }
                busy = false
              }
            },
            enabled = !busy,
            modifier = Modifier.height(56.dp),
          ) {
            if (busy) CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
            else Icon(Icons.Outlined.Search, null, modifier = Modifier.size(24.dp))
            Spacer(Modifier.width(12.dp))
            Text("Identify", style = MaterialTheme.typography.titleLarge)
          }
        }
      } else {
        Text(
          "Choose a photo to identify",
          style = MaterialTheme.typography.bodyLarge,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.padding(top = 48.dp),
        )
      }
    }

    AnimatedVisibility(
      visible = error != null,
      enter = fadeIn(tween(180)) + expandVertically(),
      exit = fadeOut(tween(150)) + shrinkVertically(),
    ) {
      error?.let { Text("Error: $it", color = MaterialTheme.colorScheme.error) }
    }

    AnimatedVisibility(
      visible = crowd != null,
      enter = fadeIn(tween(240)) + expandVertically(),
      exit = fadeOut(tween(160)) + shrinkVertically(),
    ) {
      crowd?.let { c ->
        OutlinedCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
          Column(Modifier.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("${c.toInt()}", style = MaterialTheme.typography.displayMedium)
            Text("estimated people", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
          }
        }
      }
    }

    AnimatedVisibility(
      visible = results != null,
      enter = fadeIn(tween(240)) + expandVertically(),
      exit = fadeOut(tween(160)) + shrinkVertically(),
    ) {
      results?.let { list ->
        OutlinedCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
          Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Top results", style = MaterialTheme.typography.titleLarge)
            list.take(5).forEach { p ->
              val animatedScore by animateFloatAsState(
                targetValue = p.score.coerceIn(0f, 1f),
                animationSpec = tween(durationMillis = 420),
                label = "identify_score_${p.label}",
              )
              Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                  Text(p.label.replaceFirstChar { it.uppercase() }, style = MaterialTheme.typography.bodyLarge)
                  Text("${(animatedScore * 100).toInt()}%", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                LinearProgressIndicator(progress = { animatedScore }, modifier = Modifier.fillMaxWidth())
              }
            }
          }
        }
      }
    }
    Spacer(Modifier.height(16.dp))
  }
}

private suspend fun identify(
  ctx: Context,
  asset: String,
  bmp: Bitmap,
  onResults: (List<ClassificationPrediction>) -> Unit,
  onCrowd: (Float) -> Unit,
) {
  when {
    asset.contains("dmcount") -> onCrowd(TfliteImageHelper.estimateCrowdCount(ctx, bmp))
    asset.contains("plantnet") ->
      onResults(TfliteImageHelper.classifyImage(ctx, asset, "plantrecognise_models/plant_labels.txt", bmp))
    else ->
      onResults(TfliteImageHelper.classifyImage(ctx, asset, "mobilenet_models/imagenet_labels.txt", bmp))
  }
}
