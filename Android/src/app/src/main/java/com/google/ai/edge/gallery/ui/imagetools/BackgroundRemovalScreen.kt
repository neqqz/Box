package com.google.ai.edge.gallery.ui.imagetools

import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.google.ai.edge.gallery.engine.TfliteImageHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Layout reconstructed from APK 3.5.8 (pick card 240dp, 16dp gutters/gaps, trim switch row, pill button). */
@Composable
fun BackgroundRemovalScreen() {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  var input by remember { mutableStateOf<Bitmap?>(null) }
  var output by remember { mutableStateOf<Bitmap?>(null) }
  var trim by remember { mutableStateOf(false) }
  var processing by remember { mutableStateOf(false) }
  var saving by remember { mutableStateOf(false) }
  var saved by remember { mutableStateOf(false) }

  val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
    if (uri != null) {
      val src = ImageDecoder.createSource(context.contentResolver, uri)
      input = ImageDecoder.decodeBitmap(src).copy(Bitmap.Config.ARGB_8888, false)
      output = null
      saved = false
    }
  }

  Column(modifier = Modifier.fillMaxSize()) {
    Column(
      modifier = Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(16.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      val shown = output ?: input
      if (shown == null) {
        Surface(
          modifier = Modifier.fillMaxWidth().heightIn(min = 240.dp).clip(RoundedCornerShape(24.dp)).clickable { picker.launch("image/*") },
          color = MaterialTheme.colorScheme.surfaceContainerLow,
          shape = RoundedCornerShape(24.dp),
        ) {
          Column(
            modifier = Modifier.padding(24.dp).fillMaxWidth().heightIn(min = 192.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
          ) {
            Icon(Icons.Outlined.AddPhotoAlternate, null, modifier = Modifier.size(48.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f))
            Spacer(Modifier.size(12.dp))
            Text("Tap to pick an image", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.size(8.dp))
            Text(
              "The subject will be cut out and placed on a transparent background",
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
              textAlign = TextAlign.Center,
            )
          }
        }
      } else {
        Surface(
          modifier = Modifier.fillMaxWidth(),
          color = MaterialTheme.colorScheme.surfaceContainerLow,
          shape = RoundedCornerShape(24.dp),
        ) {
          Box(modifier = Modifier.fillMaxWidth().padding(8.dp)) {
            Box(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)), contentAlignment = Alignment.Center) {
              if (output != null) Checkerboard(Modifier.matchParentSize())
              Image(
                bitmap = shown.asImageBitmap(),
                contentDescription = null,
                modifier = Modifier.fillMaxWidth().heightIn(min = 240.dp, max = 420.dp),
                contentScale = ContentScale.Fit,
              )
              if (processing) CircularProgressIndicator()
            }
            IconButton(onClick = { picker.launch("image/*") }, modifier = Modifier.align(Alignment.BottomEnd)) {
              Icon(Icons.Outlined.AddPhotoAlternate, contentDescription = "Choose image", modifier = Modifier.size(28.dp))
            }
          }
        }
      }
    }

    Column(
      modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Outlined.ContentCut, null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text("Trim transparent edges", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
        Switch(checked = trim, onCheckedChange = { trim = it }, enabled = !processing)
      }
      Button(
        onClick = {
          val src = input ?: return@Button
          scope.launch {
            processing = true
            saved = false
            try {
              output = withContext(Dispatchers.Default) {
                val cut = TfliteImageHelper.removeBackground(context, src)
                if (trim) trimTransparent(cut) else cut
              }
            } catch (e: Throwable) {
              Toast.makeText(context, "Failed: ${e.message}", Toast.LENGTH_LONG).show()
            }
            processing = false
          }
        },
        enabled = input != null && !processing,
        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
      ) {
        Icon(Icons.Outlined.AutoFixHigh, null, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Text(if (processing) "Removing background…" else if (output != null) "Remove Again" else "Remove Background")
      }
      val result = output
      if (result != null) {
        OutlinedButton(
          onClick = {
            scope.launch {
              saving = true
              val ok = withContext(Dispatchers.IO) { saveBitmapToGallery(context, result, "box_bg") }
              saving = false
              saved = ok
              if (!ok) Toast.makeText(context, "Save failed", Toast.LENGTH_SHORT).show()
            }
          },
          enabled = !saving && !processing,
          modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        ) { Text(if (saving) "Saving…" else if (saved) "Saved to Pictures" else "Save to gallery") }
      }
    }
  }
}

@Composable
private fun Checkerboard(modifier: Modifier) {
  Canvas(modifier) {
    val cell = 12.dp.toPx()
    val a = Color(0xFF2A2A2A)
    val b = Color(0xFF1E1E1E)
    var y = 0f
    var row = 0
    while (y < size.height) {
      var x = 0f
      var col = 0
      while (x < size.width) {
        drawRect(if ((row + col) % 2 == 0) a else b, Offset(x, y), Size(cell, cell))
        x += cell; col++
      }
      y += cell; row++
    }
  }
}

private fun trimTransparent(bmp: Bitmap): Bitmap {
  val w = bmp.width
  val h = bmp.height
  val px = IntArray(w * h)
  bmp.getPixels(px, 0, w, 0, 0, w, h)
  var minX = w; var minY = h; var maxX = -1; var maxY = -1
  for (y in 0 until h) for (x in 0 until w) if ((px[y * w + x] ushr 24) != 0) {
    if (x < minX) minX = x; if (x > maxX) maxX = x
    if (y < minY) minY = y; if (y > maxY) maxY = y
  }
  if (maxX < 0) return bmp
  return Bitmap.createBitmap(bmp, minX, minY, maxX - minX + 1, maxY - minY + 1)
}
