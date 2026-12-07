package io.github.impostor343.luma.ui.components

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Picks an image with the system photo picker (no permission needed), lets the user crop it to a
 * 2:3 poster, saves the result inside the app and hands back a permanent address.
 * Call the returned function to start picking.
 */
@Composable
fun rememberCoverPicker(onCoverReady: (String) -> Unit): () -> Unit {
    var pendingUri by remember { mutableStateOf<Uri?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) pendingUri = uri
    }
    pendingUri?.let { uri ->
        CoverCropDialog(
            sourceUri = uri,
            onDismiss = { pendingUri = null },
            onCropped = { saved ->
                pendingUri = null
                onCoverReady(saved)
            }
        )
    }
    return remember(launcher) {
        { launcher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
    }
}

@Composable
fun CoverCropDialog(
    sourceUri: Uri,
    onDismiss: () -> Unit,
    onCropped: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var bitmap by remember(sourceUri) { mutableStateOf<Bitmap?>(null) }
    var failed by remember(sourceUri) { mutableStateOf(false) }
    var saving by remember(sourceUri) { mutableStateOf(false) }

    LaunchedEffect(sourceUri) {
        val loaded = withContext(Dispatchers.IO) { CoverImageStore.loadForCrop(context, sourceUri) }
        if (loaded == null) failed = true else bitmap = loaded
    }

    Dialog(
        onDismissRequest = { if (!saving) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false)
    ) {
        Surface(modifier = Modifier.fillMaxSize(), color = Color.Black) {
            val bmp = bitmap
            when {
                failed -> Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text("Could not open this image.", color = Color.White)
                    TextButton(onClick = onDismiss) { Text("Close") }
                }
                bmp == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
                else -> CropContent(
                    bmp = bmp,
                    saving = saving,
                    onCancel = onDismiss,
                    onConfirm = { x, y, w, h ->
                        saving = true
                        scope.launch {
                            val saved = withContext(Dispatchers.IO) { CoverImageStore.saveCropped(context, bmp, x, y, w, h) }
                            saving = false
                            if (saved == null) failed = true else onCropped(saved)
                        }
                    }
                )
            }
        }
    }
}

@Composable
private fun CropContent(
    bmp: Bitmap,
    saving: Boolean,
    onCancel: () -> Unit,
    onConfirm: (x: Float, y: Float, w: Float, h: Float) -> Unit
) {
    val image = remember(bmp) { bmp.asImageBitmap() }
    var area by remember { mutableStateOf(IntSize.Zero) }

    // Fixed 2:3 poster frame in the middle of the available area.
    val frameH = min(area.height * 0.96f, area.width * 0.88f * 1.5f)
    val frameW = frameH / 1.5f
    val minScale = if (frameW > 0f) max(frameW / bmp.width, frameH / bmp.height) else 1f

    var scale by remember(bmp, frameW, frameH) { mutableFloatStateOf(minScale) }
    var offset by remember(bmp, frameW, frameH) { mutableStateOf(Offset.Zero) }

    // Keeps the frame fully inside the picture (never shows empty edges).
    fun clamp(o: Offset, s: Float): Offset {
        val maxX = max(0f, (bmp.width * s - frameW) / 2f)
        val maxY = max(0f, (bmp.height * s - frameH) / 2f)
        return Offset(o.x.coerceIn(-maxX, maxX), o.y.coerceIn(-maxY, maxY))
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Text(
            "Crop poster",
            style = MaterialTheme.typography.titleMedium,
            color = Color.White,
            modifier = Modifier.padding(start = 16.dp, top = 12.dp, end = 16.dp)
        )
        Text(
            "Drag to move, pinch to zoom",
            style = MaterialTheme.typography.bodySmall,
            color = Color.White.copy(alpha = 0.7f),
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp)
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .onSizeChanged { area = it }
        ) {
            if (area.width > 0 && frameW > 0f) {
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .clipToBounds()
                        .pointerInput(bmp, frameW, frameH) {
                            detectTransformGestures { _, pan, zoom, _ ->
                                val newScale = (scale * zoom).coerceIn(minScale, minScale * 6f)
                                scale = newScale
                                offset = clamp(offset + pan, newScale)
                            }
                        }
                ) {
                    val cx = size.width / 2f
                    val cy = size.height / 2f
                    val dispW = bmp.width * scale
                    val dispH = bmp.height * scale
                    drawImage(
                        image = image,
                        dstOffset = IntOffset((cx + offset.x - dispW / 2f).roundToInt(), (cy + offset.y - dispH / 2f).roundToInt()),
                        dstSize = IntSize(dispW.roundToInt(), dispH.roundToInt())
                    )
                    // Dim everything outside the frame, then outline the frame.
                    val fl = cx - frameW / 2f
                    val ft = cy - frameH / 2f
                    val dim = Color.Black.copy(alpha = 0.65f)
                    drawRect(dim, Offset.Zero, Size(size.width, ft))
                    drawRect(dim, Offset(0f, ft + frameH), Size(size.width, size.height - ft - frameH))
                    drawRect(dim, Offset(0f, ft), Size(fl, frameH))
                    drawRect(dim, Offset(fl + frameW, ft), Size(size.width - fl - frameW, frameH))
                    drawRect(Color.White, Offset(fl, ft), Size(frameW, frameH), style = Stroke(width = 3f))
                }
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            OutlinedButton(
                onClick = onCancel,
                enabled = !saving,
                modifier = Modifier.weight(1f)
            ) { Text("Cancel") }
            Button(
                enabled = !saving && frameW > 0f,
                onClick = {
                    val dispW = bmp.width * scale
                    val dispH = bmp.height * scale
                    onConfirm(
                        ((dispW - frameW) / 2f - offset.x) / scale,
                        ((dispH - frameH) / 2f - offset.y) / scale,
                        frameW / scale,
                        frameH / scale
                    )
                },
                modifier = Modifier.weight(1f)
            ) { Text(if (saving) "Saving…" else "Use this crop") }
        }
    }
}
