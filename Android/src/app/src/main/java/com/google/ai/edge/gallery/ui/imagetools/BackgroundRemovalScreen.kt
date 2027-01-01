package com.google.ai.edge.gallery.ui.imagetools

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import kotlinx.coroutines.CancellationException
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddPhotoAlternate
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.ContentCut
import androidx.compose.material.icons.outlined.SaveAlt
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.google.ai.edge.gallery.engine.ImageModel
import com.google.ai.edge.gallery.engine.TfliteImageHelper
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 1:1 reconstruction of Box v3.5.8 Background Removal screen:
 * `Ooii0O0.java`, `I1lOollOi1o.java`, `I1lOlO0ioIl0.java`, `IOOlio0Io0.java`, `I0IiOl0.java`.
 */
@Composable
fun BackgroundRemovalScreen(model: ImageModel) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val snackbarHostState = remember { SnackbarHostState() }
  val bottomBarPadding = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

  var sourceBitmap by remember { mutableStateOf<Bitmap?>(null) }
  var resultBitmap by remember { mutableStateOf<Bitmap?>(null) }
  var isProcessing by remember { mutableStateOf(false) }
  var trimEdges by remember { mutableStateOf(false) }
  var snackbarMessage by remember { mutableStateOf<String?>(null) }

  LaunchedEffect(snackbarMessage) {
    val msg = snackbarMessage ?: return@LaunchedEffect
    snackbarHostState.showSnackbar(msg)
    snackbarMessage = null
  }

  val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
    if (uri != null) {
      scope.launch {
        isProcessing = true
        try {
          sourceBitmap = decodeToolImage(context, uri, maxSide = 2048)
          resultBitmap = null
        } catch (e: CancellationException) {
          throw e
        } catch (e: Exception) {
          snackbarMessage = "Failed to load image: ${e.message}"
        } finally {
          isProcessing = false
        }
      }
    }
  }

  Box(modifier = Modifier.fillMaxSize()) {
    Column(
      modifier = Modifier
        .verticalScroll(rememberScrollState())
        .animateContentSize(animationSpec = tween(250))
        .padding(horizontal = 16.dp)
        .padding(bottom = bottomBarPadding + 16.dp),
      verticalArrangement = Arrangement.spacedBy(16.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      Spacer(modifier = Modifier.height(8.dp))

      AnimatedContent(
        targetState = sourceBitmap,
        transitionSpec = {
          fadeIn(animationSpec = tween(240)) togetherWith fadeOut(animationSpec = tween(180))
        },
        label = "bg_removal_source",
      ) { src ->
      if (src == null) {
        BgPickPlaceholderCard(enabled = !isProcessing, onClick = { picker.launch("image/*") })
      } else {
        Column(
          modifier = Modifier.fillMaxWidth(),
          verticalArrangement = Arrangement.spacedBy(16.dp),
          horizontalAlignment = Alignment.CenterHorizontally,
        ) {
        val res = resultBitmap
        val shown = res ?: src

        Card(modifier = Modifier.fillMaxWidth()) {
          Column(
            modifier = Modifier
              .animateContentSize(animationSpec = tween(220))
              .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
          ) {
            val ratio = (shown.width.toFloat() / shown.height.coerceAtLeast(1).toFloat())
              .coerceAtLeast(0.1f)
            Box(
              modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(ratio)
                .clip(RoundedCornerShape(8.dp)),
            ) {
              if (res != null) {
                Checkerboard(modifier = Modifier.fillMaxSize())
              }
              Crossfade(
                targetState = shown,
                animationSpec = tween(280),
                label = "bg_removal_image",
              ) { bmp ->
                Image(
                  bitmap = bmp.asImageBitmap(),
                  contentDescription = if (res != null) "Result" else "Source",
                  modifier = Modifier.fillMaxSize(),
                )
              }
            }

            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceEvenly,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              IconButton(enabled = !isProcessing, onClick = { picker.launch("image/*") }) {
                Icon(Icons.Outlined.AddPhotoAlternate, contentDescription = "Change image")
              }
              AnimatedVisibility(
                visible = res != null,
                enter = fadeIn(tween(200)),
                exit = fadeOut(tween(150)),
              ) {
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                  IconButton(
                    enabled = !isProcessing,
                    onClick = {
                      val toSave = res ?: return@IconButton
                      scope.launch {
                        val ok = withContext(Dispatchers.IO) {
                          saveBitmapToGallery(context, toSave, "cutout")
                        }
                        snackbarMessage = if (ok) "Saved to Pictures" else "Save failed"
                      }
                    },
                  ) {
                    Icon(Icons.Outlined.SaveAlt, contentDescription = "Save")
                  }
                  IconButton(
                    enabled = !isProcessing,
                    onClick = {
                      val toShare = res ?: return@IconButton
                      scope.launch { shareCutoutBitmap(context, toShare) }
                    },
                  ) {
                    Icon(Icons.Outlined.Share, contentDescription = "Share")
                  }
                }
              }
            }
          }
        }

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
              imageVector = Icons.Outlined.ContentCut,
              contentDescription = null,
              modifier = Modifier.size(18.dp),
              tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
              text = "Trim transparent edges",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          Switch(
            checked = trimEdges,
            onCheckedChange = { trimEdges = it },
            enabled = !isProcessing,
          )
        }

        Button(
          onClick = {
            scope.launch {
              isProcessing = true
              try {
                resultBitmap = withContext(Dispatchers.Default) {
                  val cut = TfliteImageHelper.removeBackground(model, src)
                  if (trimEdges) trimTransparent(cut) else cut
                }
              } catch (e: CancellationException) {
                throw e
              } catch (e: Exception) {
                snackbarMessage = "Failed: ${e.message}"
              } finally {
                isProcessing = false
              }
            }
          },
          modifier = Modifier.fillMaxWidth(),
          enabled = !isProcessing && src === sourceBitmap,
        ) {
          if (isProcessing) {
            CircularProgressIndicator(
              modifier = Modifier.size(18.dp),
              color = MaterialTheme.colorScheme.onPrimary,
              strokeWidth = 2.dp,
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text("Removing background…")
          } else {
            Icon(Icons.Outlined.AutoFixHigh, contentDescription = null)
            Spacer(modifier = Modifier.width(8.dp))
            Text(if (resultBitmap != null) "Remove Again" else "Remove Background")
          }
        }

        AnimatedVisibility(
          visible = resultBitmap != null,
          enter = fadeIn(tween(200)) + expandVertically(),
          exit = fadeOut(tween(150)) + shrinkVertically(),
        ) {
          OutlinedButton(
            enabled = !isProcessing,
            onClick = { resultBitmap = null },
            modifier = Modifier.fillMaxWidth(),
          ) {
            Text("Reset to Original")
          }
        }
        }
      }
      }
    }

    SnackbarHost(
      hostState = snackbarHostState,
      modifier = Modifier
        .align(Alignment.BottomCenter)
        .padding(bottom = bottomBarPadding + 8.dp),
    )
  }
}

@Composable
private fun BgPickPlaceholderCard(enabled: Boolean, onClick: () -> Unit) {
  Card(
    enabled = enabled,
    onClick = onClick,
    modifier = Modifier
      .fillMaxWidth()
      .height(240.dp),
  ) {
    Box(
      modifier = Modifier.fillMaxSize(),
      contentAlignment = Alignment.Center,
    ) {
      Column(
        modifier = Modifier.padding(horizontal = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
      ) {
        Icon(
          imageVector = Icons.Outlined.AddPhotoAlternate,
          contentDescription = null,
          modifier = Modifier.size(48.dp),
          tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
        )
        Text(
          text = "Tap to pick an image",
          style = MaterialTheme.typography.titleMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
          text = "The subject will be cut out and placed on a transparent background",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
          textAlign = TextAlign.Center,
        )
      }
    }
  }
}

@Composable
private fun Checkerboard(modifier: Modifier) {
  val colorA = MaterialTheme.colorScheme.surfaceContainerHigh
  val colorB = MaterialTheme.colorScheme.surfaceContainerLowest
  Canvas(modifier) {
    val cell = 24f
    val cols = (size.width / cell).toInt() + 1
    val rows = (size.height / cell).toInt() + 1
    for (row in 0..rows) {
      for (col in 0..cols) {
        drawRect(
          color = if ((row + col) % 2 == 0) colorA else colorB,
          topLeft = Offset(col * cell, row * cell),
          size = Size(cell, cell),
        )
      }
    }
  }
}

private suspend fun shareCutoutBitmap(context: Context, bmp: Bitmap) {
  runCatching {
    val outFile = withContext(Dispatchers.IO) {
      val dir = File(context.cacheDir, "images").apply { mkdirs() }
      File(dir, "box_bg_${System.currentTimeMillis()}.png").also { file ->
        file.outputStream().use { out ->
          bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
      }
    }
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.provider", outFile)
    val intent = Intent(Intent.ACTION_SEND).apply {
      type = "image/png"
      putExtra(Intent.EXTRA_STREAM, uri)
      addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(
      Intent.createChooser(intent, "Share cutout").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    )
  }
}

private fun trimTransparent(bmp: Bitmap): Bitmap {
  val w = bmp.width
  val h = bmp.height
  // Scan strips instead of making a second full-resolution copy of the cutout.
  val rows = minOf(h, 64)
  val px = IntArray(w * rows)
  var minX = w
  var minY = h
  var maxX = -1
  var maxY = -1
  for (start in 0 until h step rows) {
    val count = minOf(rows, h - start)
    bmp.getPixels(px, 0, w, 0, start, w, count)
    for (row in 0 until count) {
      val base = row * w
      var left = 0
      while (left < w && px[base + left] ushr 24 == 0) left++
      if (left == w) continue
      var right = w - 1
      while (right > left && px[base + right] ushr 24 == 0) right--
      minX = minOf(minX, left)
      maxX = maxOf(maxX, right)
      minY = minOf(minY, start + row)
      maxY = start + row
    }
  }
  if (maxX < 0) return bmp
  return Bitmap.createBitmap(bmp, minX, minY, maxX - minX + 1, maxY - minY + 1)
}
